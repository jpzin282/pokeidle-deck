package com.pokeidle.deck.diagnostics

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.FileProvider
import com.pokeidle.deck.BuildConfig
import org.mozilla.geckoview.ProfilerController
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Temporary Debug-only Gecko profiler capture.
 * Captures 30 seconds and opens the Android share sheet with the compressed profile.
 */
object GeckoProfilerCapture {
    private const val CAPTURE_DURATION_MS = 30_000L
    private val capturing = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun captureAndShare(context: Context) {
        if (!BuildConfig.DEBUG) return
        val appContext = context.applicationContext
        if (!capturing.compareAndSet(false, true)) {
            Toast.makeText(appContext, "Já existe uma captura em andamento.", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            ProfilerController.startProfiler(
                arrayOf("GeckoMain", "Compositor", "Renderer", "StyleThread", "TaskController"),
                arrayOf("js", "stackwalk", "processcpu", "java", "ipcmessages")
            )
            Toast.makeText(
                appContext,
                "Perfil iniciado. Use o PokeIdle normalmente por 30 segundos.",
                Toast.LENGTH_LONG
            ).show()

            mainHandler.postDelayed({
                runCatching { ProfilerController.stopProfiler() }
                    .onSuccess { result ->
                        result.accept(
                            { compressedProfile ->
                                val profileBytes = compressedProfile
                                if (profileBytes == null) {
                                    capturing.set(false)
                                    Toast.makeText(appContext, "O profiler não retornou dados.", Toast.LENGTH_LONG).show()
                                    return@accept
                                }
                                Thread({
                                    runCatching {
                                        val directory = File(appContext.cacheDir, "profiles").apply { mkdirs() }
                                        val profile = File(
                                            directory,
                                            "pokeidle-gecko-profile-${System.currentTimeMillis()}.json.gz"
                                        )
                                        profile.writeBytes(profileBytes)
                                        val uri = FileProvider.getUriForFile(
                                            appContext,
                                            "${appContext.packageName}.fileprovider",
                                            profile
                                        )
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/gzip"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            putExtra(Intent.EXTRA_SUBJECT, "PokeIdle Deck Gecko profile")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        mainHandler.post {
                                            appContext.startActivity(
                                                Intent.createChooser(shareIntent, "Compartilhar perfil Gecko").apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                            Toast.makeText(
                                                appContext,
                                                "Perfil capturado. Envie o arquivo .json.gz para análise.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }.onFailure { error ->
                                        mainHandler.post {
                                            Toast.makeText(
                                                appContext,
                                                "Falha ao salvar perfil: ${error?.message ?: "erro desconhecido"}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                    capturing.set(false)
                                }, "GeckoProfilerExport").start()
                            },
                            { error ->
                                capturing.set(false)
                                Toast.makeText(
                                    appContext,
                                    "Falha na captura Gecko: ${error?.message ?: "erro desconhecido"}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        )
                    }
                    .onFailure { error ->
                        capturing.set(false)
                        Toast.makeText(
                            appContext,
                            "Falha ao encerrar profiler: ${error.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }, CAPTURE_DURATION_MS)
        } catch (error: Throwable) {
            capturing.set(false)
            Toast.makeText(
                appContext,
                "Não foi possível iniciar o profiler: ${error.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
