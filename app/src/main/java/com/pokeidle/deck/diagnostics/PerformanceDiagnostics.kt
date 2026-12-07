package com.pokeidle.deck.diagnostics

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.ProfilerController
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Opt-in performance recorder. No sampling, profiler or disk activity occurs while idle.
 *
 * Android exposes per-process PSS and a graphics-memory estimate, not a universally accurate
 * per-process VRAM counter. Gecko's profiler complements these measurements with Gecko threads.
 */
class PerformanceDiagnostics(context: Context) {
    enum class State { IDLE, RECORDING, EXPORTING }

    private data class PendingInput(val accountId: Long, val eventTimeMs: Long)

    private val appContext = context.applicationContext
    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager =
        appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sampler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "PokeIdleDiagnosticsSampler").apply { isDaemon = true }
    }
    private val exporter = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "PokeIdleDiagnosticsExport").apply { isDaemon = true }
    }

    private val samples = ConcurrentLinkedQueue<String>()
    private val frames = ConcurrentLinkedQueue<String>()
    private val events = ConcurrentLinkedQueue<String>()
    private val pendingInputLock = Any()
    // Keep only the latest touch: app-window frame callbacks are not one-to-one with Gecko events.
    private var pendingInput: PendingInput? = null
    private val lastMoveByAccount = ConcurrentHashMap<Long, Long>()

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _message = MutableStateFlow("Nenhuma captura realizada.")
    val message: StateFlow<String> = _message.asStateFlow()

    @Volatile private var sampleTask: ScheduledFuture<*>? = null
    @Volatile private var captureStartedElapsedMs = 0L
    @Volatile private var captureStartedWallMs = 0L
    @Volatile private var previousCpuMs = -1L
    @Volatile private var previousSampleElapsedMs = -1L
    @Volatile private var previousSystemCpu: Pair<Long, Long>? = null
    @Volatile private var lastPssAttemptElapsedMs = -1L
    @Volatile private var lastSuccessfulPssElapsedMs = -1L

    @Synchronized
    fun start() {
        if (_state.value != State.IDLE) return

        samples.clear()
        frames.clear()
        events.clear()
        synchronized(pendingInputLock) { pendingInput = null }
        lastMoveByAccount.clear()
        previousCpuMs = -1L
        previousSampleElapsedMs = -1L
        previousSystemCpu = null
        lastPssAttemptElapsedMs = -1L
        lastSuccessfulPssElapsedMs = -1L
        captureStartedElapsedMs = SystemClock.elapsedRealtime()
        captureStartedWallMs = System.currentTimeMillis()
        _state.value = State.RECORDING
        _message.value = "Captura em andamento. Use as quatro contas e reproduza a lentidão."

        recordEvent("capture_started")
        runCatching {
            ProfilerController.startProfiler(
                arrayOf("GeckoMain", "Compositor", "Renderer", "StyleThread", "TaskController"),
                arrayOf("js", "stackwalk", "processcpu", "java", "ipcmessages")
            )
        }.onSuccess {
            recordEvent("gecko_profiler_started")
        }.onFailure {
            recordEvent("gecko_profiler_start_failed", detail = it.javaClass.simpleName + ": " + it.message)
        }

        sampleTask = sampler.scheduleAtFixedRate(
            { captureSample(force = false) },
            0L,
            SAMPLE_INTERVAL_MS,
            TimeUnit.MILLISECONDS
        )
    }

    @Synchronized
    fun stop() {
        if (_state.value != State.RECORDING) return

        sampleTask?.cancel(false)
        sampleTask = null
        recordEvent("capture_stop_requested")
        _state.value = State.EXPORTING
        _message.value = "Finalizando perfil Gecko e preparando o relatório…"

        sampler.execute {
            captureSample(force = true)
            mainHandler.post { stopProfilerAndExport() }
        }
    }

    fun recordEvent(type: String, accountId: Long? = null, detail: String? = null) {
        if (_state.value != State.RECORDING) return
        val item = JSONObject()
            .put("elapsed_ms", SystemClock.elapsedRealtime() - captureStartedElapsedMs)
            .put("wall_time_ms", System.currentTimeMillis())
            .put("type", type)
        if (accountId != null) item.put("account_id", accountId)
        if (!detail.isNullOrBlank()) item.put("detail", detail.take(240))
        events.add(item.toString())
    }

    /** Called from the non-consuming GeckoView touch listener. */
    fun recordTouch(accountId: Long, action: Int, eventTimeMs: Long) {
        if (_state.value != State.RECORDING) return
        val now = SystemClock.uptimeMillis()
        val shouldRecord = when (action) {
            android.view.MotionEvent.ACTION_DOWN,
            android.view.MotionEvent.ACTION_UP,
            android.view.MotionEvent.ACTION_CANCEL,
            android.view.MotionEvent.ACTION_POINTER_DOWN,
            android.view.MotionEvent.ACTION_POINTER_UP -> true
            android.view.MotionEvent.ACTION_MOVE -> {
                val previous = lastMoveByAccount.put(accountId, now) ?: 0L
                now - previous >= TOUCH_MOVE_SAMPLE_MS
            }
            else -> false
        }
        if (!shouldRecord) return

        synchronized(pendingInputLock) {
            pendingInput = PendingInput(accountId, eventTimeMs)
        }
        recordEvent("touch", accountId, "action=$action")
        runCatching {
            if (ProfilerController.isProfilerActive()) {
                ProfilerController.addMarker("PokeIdleDeck touch", "account=$accountId action=$action")
            }
        }
    }

    /**
     * The input-to-frame value approximates the next app-window frame. It is not a direct
     * Gecko compositor presentation timestamp; Gecko profiler markers provide the browser timeline.
     */
    fun recordFrame(
        totalNs: Long,
        inputNs: Long,
        animationNs: Long,
        layoutNs: Long,
        drawNs: Long,
        syncNs: Long,
        commandNs: Long,
        swapNs: Long,
        gpuNs: Long,
        deadlineNs: Long,
        droppedReports: Int
    ) {
        if (_state.value != State.RECORDING) return
        val now = SystemClock.uptimeMillis()
        val frame = JSONObject()
            .put("elapsed_ms", SystemClock.elapsedRealtime() - captureStartedElapsedMs)
            .put("total_ms", nsToMs(totalNs))
            .put("input_handling_ms", nsToMs(inputNs))
            .put("animation_ms", nsToMs(animationNs))
            .put("layout_measure_ms", nsToMs(layoutNs))
            .put("draw_ms", nsToMs(drawNs))
            .put("sync_ms", nsToMs(syncNs))
            .put("command_issue_ms", nsToMs(commandNs))
            .put("swap_buffers_ms", nsToMs(swapNs))
            .put("gpu_ms", nsToMs(gpuNs))
            .put("deadline_ms", nsToMs(deadlineNs))
            .put("missed_deadline", deadlineNs > 0L && totalNs > deadlineNs)
            .put("dropped_frame_reports", droppedReports)

        val input = synchronized(pendingInputLock) {
            pendingInput.also { pendingInput = null }
        }
        input?.let {
            val latency = now - it.eventTimeMs
            // Discard stale input instead of reporting a multi-second queue delay as input lag.
            if (latency in 0L..1_000L) {
                frame.put("touch_to_app_window_frame_callback_ms", latency)
                frame.put("touch_account_id", it.accountId)
                recordEvent("touch_app_window_frame_callback", it.accountId, "delay_ms=$latency")
            } else {
                recordEvent("touch_frame_sample_discarded", it.accountId, "age_ms=$latency")
            }
        }
        frames.add(frame.toString())
    }

    private fun stopProfilerAndExport() {
        val profilerActive = runCatching { ProfilerController.isProfilerActive() }.getOrDefault(false)
        if (!profilerActive) {
            recordExportEvent("gecko_profiler_unavailable_or_inactive")
            exportReport(null)
            return
        }

        runCatching { ProfilerController.stopProfiler() }
            .onSuccess { result ->
                result.accept(
                    { profileBytes -> exportReport(profileBytes) },
                    { error ->
                        val description = (error?.javaClass?.simpleName ?: "Unknown") +
                            ": " + (error?.message ?: "sem detalhes")
                        recordExportEvent("gecko_profiler_stop_failed", description)
                        exportReport(null)
                    }
                )
            }
            .onFailure {
                recordExportEvent("gecko_profiler_stop_failed", it.javaClass.simpleName + ": " + it.message)
                exportReport(null)
            }
    }

    private fun recordExportEvent(type: String, detail: String? = null) {
        val item = JSONObject()
            .put("elapsed_ms", SystemClock.elapsedRealtime() - captureStartedElapsedMs)
            .put("wall_time_ms", System.currentTimeMillis())
            .put("type", type)
        if (!detail.isNullOrBlank()) item.put("detail", detail.take(240))
        events.add(item.toString())
    }

    private fun captureSample(force: Boolean) {
        if (!force && _state.value != State.RECORDING) return
        runCatching {
            val elapsed = SystemClock.elapsedRealtime()
            val cpuMs = Process.getElapsedCpuTime()
            val wallDelta = if (previousSampleElapsedMs >= 0L) elapsed - previousSampleElapsedMs else 0L
            val cpuDelta = if (previousCpuMs >= 0L) cpuMs - previousCpuMs else 0L
            val appCpuPercent = if (wallDelta > 0L) cpuDelta * 100.0 / wallDelta else -1.0
            previousCpuMs = cpuMs
            previousSampleElapsedMs = elapsed

            val systemCpuPercent = readSystemCpuPercent()
            val systemMemory = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(systemMemory)
            val processState = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(processState)

            val processList = activityManager.runningAppProcesses.orEmpty()
                .filter {
                    it.processName == appContext.packageName ||
                        it.processName.startsWith(appContext.packageName + ":")
                }
                .associateBy { it.pid }
            val pids = (processList.keys + Process.myPid()).distinct().toIntArray()

            // Android rate-limits cross-process memory queries. Keep CPU/system samples at 1s,
            // but request process PSS no more often than every 10s. Never repeat an old PSS
            // value as if it were a fresh measurement.
            val shouldAttemptPss = lastPssAttemptElapsedMs < 0L ||
                elapsed - lastPssAttemptElapsedMs >= PSS_SAMPLE_INTERVAL_MS || force
            var pssSampledThisRecord = false
            var aggregatePssKb = -1L
            var aggregatePrivateDirtyKb = -1L
            var aggregateGraphicsKb = -1L
            var aggregateSwapKb = -1L
            val processArray = JSONArray()

            if (shouldAttemptPss) {
                lastPssAttemptElapsedMs = elapsed
                val memoryInfos = runCatching {
                    activityManager.getProcessMemoryInfo(pids)
                }.getOrDefault(emptyArray())

                if (memoryInfos.isNotEmpty()) {
                    var pssTotal = 0L
                    var privateDirtyTotal = 0L
                    var graphicsTotal = 0L
                    var swapTotal = 0L
                    var graphicsKnown = false
                    var swapKnown = false

                    pids.forEachIndexed { index, pid ->
                        val info = memoryInfos.getOrNull(index) ?: return@forEachIndexed
                        val processName = processList[pid]?.processName
                            ?: if (pid == Process.myPid()) appContext.packageName else "gecko_or_child_process"
                        val graphicsKb = info.getMemoryStat("summary.graphics")?.toLongOrNull() ?: -1L
                        val swapKb = info.getMemoryStat("summary.total-swap")?.toLongOrNull() ?: -1L
                        pssTotal += info.totalPss.toLong()
                        privateDirtyTotal += info.totalPrivateDirty.toLong()
                        if (graphicsKb >= 0L) {
                            graphicsTotal += graphicsKb
                            graphicsKnown = true
                        }
                        if (swapKb >= 0L) {
                            swapTotal += swapKb
                            swapKnown = true
                        }

                        processArray.put(
                            JSONObject()
                                .put("pid", pid)
                                .put("process_name", processName)
                                .put("pss_kb", info.totalPss)
                                .put("private_dirty_kb", info.totalPrivateDirty)
                                .put("private_clean_kb", info.totalPrivateClean)
                                .put("shared_dirty_kb", info.totalSharedDirty)
                                .put("java_heap_kb", info.getMemoryStat("summary.java-heap")?.toLongOrNull() ?: -1L)
                                .put("native_heap_kb", info.getMemoryStat("summary.native-heap")?.toLongOrNull() ?: -1L)
                                .put("graphics_memory_kb", graphicsKb)
                                .put("swap_kb", swapKb)
                        )
                    }

                    aggregatePssKb = pssTotal
                    aggregatePrivateDirtyKb = privateDirtyTotal
                    aggregateGraphicsKb = if (graphicsKnown) graphicsTotal else -1L
                    aggregateSwapKb = if (swapKnown) swapTotal else -1L
                    lastSuccessfulPssElapsedMs = elapsed
                    pssSampledThisRecord = true
                } else {
                    recordEvent("pss_sample_empty")
                }
            }

            val runtime = Runtime.getRuntime()
            val sample = JSONObject()
                .put("elapsed_ms", elapsed - captureStartedElapsedMs)
                .put("wall_time_ms", System.currentTimeMillis())
                .put("app_process_cpu_percent", appCpuPercent)
                .put("system_cpu_percent", systemCpuPercent)
                .put("available_processors", runtime.availableProcessors())
                .put("app_process_count", pids.size)
                .put("app_processes", processArray)
                .put("pss_sampled_this_record", pssSampledThisRecord)
                .put("pss_sample_elapsed_ms", if (lastSuccessfulPssElapsedMs >= 0L) lastSuccessfulPssElapsedMs - captureStartedElapsedMs else -1L)
                .put("pss_sample_age_ms", if (lastSuccessfulPssElapsedMs >= 0L) elapsed - lastSuccessfulPssElapsedMs else -1L)
                .put("aggregate_process_pss_kb", aggregatePssKb)
                .put("aggregate_private_dirty_kb", aggregatePrivateDirtyKb)
                .put("aggregate_graphics_memory_kb", aggregateGraphicsKb)
                .put("aggregate_swap_kb", aggregateSwapKb)
                .put("java_heap_used_bytes", runtime.totalMemory() - runtime.freeMemory())
                .put("java_heap_committed_bytes", runtime.totalMemory())
                .put("java_heap_max_bytes", runtime.maxMemory())
                .put("native_heap_allocated_bytes", Debug.getNativeHeapAllocatedSize())
                .put("native_heap_size_bytes", Debug.getNativeHeapSize())
                .put("native_heap_free_bytes", Debug.getNativeHeapFreeSize())
                .put("process_importance", processState.importance)
                .put("process_last_trim_level", processState.lastTrimLevel)
                .put("process_importance_reason_code", processState.importanceReasonCode)
                .put("system_ram_total_bytes", systemMemory.totalMem)
                .put("system_ram_available_bytes", systemMemory.availMem)
                .put("system_ram_threshold_bytes", systemMemory.threshold)
                .put("system_low_memory", systemMemory.lowMemory)
                .put("thermal_status", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    powerManager.currentThermalStatus
                } else -1)
            samples.add(sample.toString())
        }.onFailure {
            recordExportEvent("sample_error", it.javaClass.simpleName + ": " + it.message)
        }
    }

    private fun readSystemCpuPercent(): Double {
        return runCatching {
            val fields = File("/proc/stat").useLines { lines ->
                lines.first().trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            }
            if (fields.size < 5) return -1.0
            val total = fields.sum()
            val idle = fields[3] + fields[4]
            val previous = previousSystemCpu
            previousSystemCpu = total to idle
            if (previous == null) -1.0 else {
                val totalDelta = total - previous.first
                val idleDelta = idle - previous.second
                if (totalDelta <= 0L) -1.0
                else ((totalDelta - idleDelta).coerceAtLeast(0L) * 100.0 / totalDelta)
            }
        }.getOrDefault(-1.0)
    }

    private fun exportReport(profileBytes: ByteArray?) {
        exporter.execute {
            try {
                val directory = File(appContext.cacheDir, "diagnostics").apply { mkdirs() }
                val report = File(directory, "PokeIdleDeck-diagnostics-$captureStartedWallMs.zip")
                ZipOutputStream(report.outputStream().buffered()).use { zip ->
                    addZipEntry(zip, "metadata.json", buildMetadata(profileBytes != null).toString(2))
                    addZipEntry(zip, "samples.jsonl", samples.joinToString("\n", postfix = if (samples.isEmpty()) "" else "\n"))
                    addZipEntry(zip, "frames.jsonl", frames.joinToString("\n", postfix = if (frames.isEmpty()) "" else "\n"))
                    addZipEntry(zip, "events.jsonl", events.joinToString("\n", postfix = if (events.isEmpty()) "" else "\n"))
                    addZipEntry(zip, "process-exit-history.json", buildProcessExitHistory().toString(2))
                    if (profileBytes != null && profileBytes.isNotEmpty()) {
                        zip.putNextEntry(ZipEntry("gecko-profile.json.gz"))
                        zip.write(profileBytes)
                        zip.closeEntry()
                    }
                }

                val destination = publishReport(report)
                report.delete()
                mainHandler.post {
                    _message.value = destination
                    _state.value = State.IDLE
                }
            } catch (error: Throwable) {
                mainHandler.post {
                    _message.value = "Falha ao exportar relatório: ${error.javaClass.simpleName}: ${error.message}"
                    _state.value = State.IDLE
                }
            }
        }
    }

    private fun buildMetadata(profileIncluded: Boolean): JSONObject {
        val packageInfo = runCatching {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        }.getOrNull()
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo?.longVersionCode ?: -1L
        } else {
            @Suppress("DEPRECATION")
            packageInfo?.versionCode?.toLong() ?: -1L
        }
        return JSONObject()
            .put("app_package", appContext.packageName)
            .put("app_version", packageInfo?.versionName ?: "unknown")
            .put("app_version_code", versionCode)
            .put("device_manufacturer", Build.MANUFACTURER)
            .put("device_model", Build.MODEL)
            .put("android_release", Build.VERSION.RELEASE)
            .put("android_sdk", Build.VERSION.SDK_INT)
            .put("cpu_cores", Runtime.getRuntime().availableProcessors())
            .put("device_low_ram", activityManager.isLowRamDevice)
            .put("capture_started_wall_time_ms", captureStartedWallMs)
            .put("capture_duration_ms", SystemClock.elapsedRealtime() - captureStartedElapsedMs)
            .put("sample_interval_ms", SAMPLE_INTERVAL_MS)
            .put("pss_sample_interval_ms", PSS_SAMPLE_INTERVAL_MS)
            .put("pss_sampling_note", "CPU and system memory are sampled every second. Cross-process PSS is requested every 10 seconds; app_processes and aggregate PSS fields are empty/-1 between fresh PSS samples so stale values are never presented as new measurements.")
            .put("sample_count", samples.size)
            .put("frame_count", frames.size)
            .put("event_count", events.size)
            .put("gecko_profile_included", profileIncluded)
            .put("gecko_app_zygote_requested", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            .put("graphics_memory_note", "summary.graphics is Android's process graphics-memory estimate; it is not a guaranteed VRAM measurement.")
            .put("input_latency_note", "touch_to_app_window_frame_callback_ms uses only the latest pending touch and the next app-window FrameMetrics callback within 1000 ms; it is a coarse host-window proxy, not a Gecko compositor presentation timestamp or end-to-end input latency.")
            .put("cpu_note", "app_process_cpu_percent is the host app process; Gecko child-process CPU activity is captured separately by Gecko Profiler when available.")
    }

    private fun buildProcessExitHistory(): JSONArray {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return JSONArray().put(JSONObject().put("available", false).put("reason", "requires Android 11+"))
        }
        return runCatching {
            val history = JSONArray()
            activityManager.getHistoricalProcessExitReasons(appContext.packageName, 0, 30)
                .forEach { exit ->
                    history.put(
                        JSONObject()
                            .put("process_name", exit.processName)
                            .put("pid", exit.pid)
                            .put("reason_code", exit.reason)
                            .put("status", exit.status)
                            .put("importance", exit.importance)
                            .put("timestamp_ms", exit.timestamp)
                            .put("pss_kb", exit.pss)
                            .put("rss_kb", exit.rss)
                            .put("description", exit.description ?: "")
                    )
                }
            history
        }.getOrElse {
            JSONArray().put(
                JSONObject().put("available", false)
                    .put("error", it.javaClass.simpleName + ": " + it.message)
            )
        }
    }

    private fun publishReport(report: File): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, report.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/PokeIdleDeck"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = appContext.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                values
            ) ?: error("Não foi possível criar o arquivo em Downloads.")
            try {
                appContext.contentResolver.openOutputStream(uri)?.use { output ->
                    FileInputStream(report).use { input -> input.copyTo(output) }
                } ?: error("Não foi possível gravar o relatório.")
                val completed = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                appContext.contentResolver.update(uri, completed, null, null)
                return "Relatório salvo em Downloads/PokeIdleDeck: ${report.name}"
            } catch (error: Throwable) {
                appContext.contentResolver.delete(uri, null, null)
                throw error
            }
        }

        val uri: Uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            report
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "PokeIdle Deck performance diagnostics")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        mainHandler.post {
            appContext.startActivity(Intent.createChooser(intent, "Salvar relatório de diagnóstico").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
        return "Relatório preparado para compartilhamento."
    }

    private fun addZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun nsToMs(value: Long): Double =
        if (value < 0L) -1.0 else value / 1_000_000.0

    private companion object {
        const val SAMPLE_INTERVAL_MS = 1_000L
        const val PSS_SAMPLE_INTERVAL_MS = 10_000L
        const val TOUCH_MOVE_SAMPLE_MS = 120L
    }
}
