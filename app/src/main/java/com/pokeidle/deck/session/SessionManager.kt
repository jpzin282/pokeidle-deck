package com.pokeidle.deck.session

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.pokeidle.deck.BuildConfig
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.config.ConfigApplier
import com.pokeidle.deck.data.AccountConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import java.util.ArrayDeque

enum class RestockExtensionStatus { INSTALLING, READY, FAILED }

data class BrowserNavigationState(
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false
)

class SessionManager(
    private val runtimeProvider: () -> GeckoRuntime,
    private val configApplier: ConfigApplier,
    context: Context,
    private val diagnostics: PerformanceDiagnostics
) {
    private val sessions = mutableMapOf<Long, GeckoSession>()
    private val configs = mutableMapOf<Long, AccountConfig>()
    private val recoveryHandler = Handler(Looper.getMainLooper())
    private val recoveryTasks = mutableMapOf<Long, Runnable>()
    private val recoveryDueAt = mutableMapOf<Long, Long>()
    private val recoveryAttempts = mutableMapOf<Long, ArrayDeque<Long>>()
    private val pageLoadedAccounts = mutableSetOf<Long>()
    // Last requested native Ultra state; avoids reinjecting the same script on every tab switch.
    private val backgroundUltraRequested = mutableMapOf<Long, Boolean>()
    private val memoryPreferences = context.getSharedPreferences("memory_policy", Context.MODE_PRIVATE)
    private val performancePreferences = context.getSharedPreferences("performance_policy", Context.MODE_PRIVATE)
    private val _memorySaverEnabled = MutableStateFlow(memoryPreferences.getBoolean(KEY_MEMORY_SAVER, false))
    val memorySaverEnabled: StateFlow<Boolean> = _memorySaverEnabled.asStateFlow()
    private val _autoBackgroundUltraEnabled = MutableStateFlow(
        performancePreferences.getBoolean(KEY_AUTO_BACKGROUND_ULTRA, true)
    )
    val autoBackgroundUltraEnabled: StateFlow<Boolean> = _autoBackgroundUltraEnabled.asStateFlow()
    private val _restockExtensionStatus = MutableStateFlow(RestockExtensionStatus.INSTALLING)
    val restockExtensionStatus: StateFlow<RestockExtensionStatus> = _restockExtensionStatus.asStateFlow()
    private var focusedAccountId: Long? = null
    // Persiste entre recriações de AccountFocusScreen enquanto a mesma GeckoSession existir.
    private val initialLoadRequested = mutableSetOf<Long>()
    private val initialLoadPending = mutableSetOf<Long>()
    private val _states = MutableStateFlow<Map<Long, SessionState>>(emptyMap())
    val states: StateFlow<Map<Long, SessionState>> = _states.asStateFlow()
    private val _navigationStates = MutableStateFlow<Map<Long, BrowserNavigationState>>(emptyMap())
    val navigationStates: StateFlow<Map<Long, BrowserNavigationState>> = _navigationStates.asStateFlow()

    @Synchronized
    fun setRestockExtensionStatus(status: RestockExtensionStatus) {
        if (_restockExtensionStatus.value == status) return
        _restockExtensionStatus.value = status
        diagnostics.recordEvent("restock_extension_status", detail="status=" + status.name.lowercase())
    }

    @Synchronized
    private fun cancelGameConnectionRecovery(accountId: Long) {
        recoveryTasks.remove(accountId)?.let(recoveryHandler::removeCallbacks)
        recoveryDueAt.remove(accountId)
    }

    @Synchronized
    private fun scheduleGameConnectionRecovery(
        accountId: Long,
        session: GeckoSession,
        delayMs: Long,
        reason: String
    ) {
        val dueAt = SystemClock.elapsedRealtime() + delayMs
        val existingDueAt = recoveryDueAt[accountId]
        if (existingDueAt != null && existingDueAt <= dueAt) return
        cancelGameConnectionRecovery(accountId)

        val task = Runnable {
            recoveryTasks.remove(accountId)
            recoveryDueAt.remove(accountId)
            if (sessions[accountId] !== session || !session.isOpen() ||
                !pageLoadedAccounts.contains(accountId)
            ) {
                diagnostics.recordEvent("game_connection_recovery_skipped", accountId, "reason=session_changed")
                return@Runnable
            }

            val now = SystemClock.elapsedRealtime()
            val attempts = recoveryAttempts.getOrPut(accountId) { ArrayDeque() }
            while (attempts.peekFirst()?.let { now - it > RECOVERY_WINDOW_MS } == true) {
                attempts.removeFirst()
            }
            if (attempts.size >= MAX_RECOVERY_RELOADS) {
                diagnostics.recordEvent(
                    "game_connection_recovery_limited",
                    accountId,
                    "reason=$reason attempts=${attempts.size}"
                )
                return@Runnable
            }

            attempts.addLast(now)
            diagnostics.recordEvent(
                "game_connection_recovery_reload",
                accountId,
                "reason=$reason attempt=${attempts.size}"
            )
            runCatching { session.reload() }
                .onFailure {
                    diagnostics.recordEvent(
                        "game_connection_recovery_failed",
                        accountId,
                        "error=${it.javaClass.simpleName}"
                    )
                }
        }
        recoveryTasks[accountId] = task
        recoveryDueAt[accountId] = dueAt
        recoveryHandler.postDelayed(task, delayMs)
        diagnostics.recordEvent(
            "game_connection_recovery_scheduled",
            accountId,
            "reason=$reason delay_ms=$delayMs"
        )
    }

    private fun handleGameConnectionEvent(accountId: Long, session: GeckoSession, event: String) {
        when {
            event == "game_connected" -> {
                cancelGameConnectionRecovery(accountId)
                recoveryAttempts.remove(accountId)
                diagnostics.recordEvent("game_connection_healthy", accountId)
            }
            event.startsWith("socket_closed") -> {
                val code = event.substringAfter("code=", "0").substringBefore(':').toIntOrNull() ?: 0
                if (code == 4001 || code == 4003) {
                    cancelGameConnectionRecovery(accountId)
                    diagnostics.recordEvent(
                        "game_connection_terminal",
                        accountId,
                        "close_code=$code; automatic_reload=false"
                    )
                } else {
                    scheduleGameConnectionRecovery(
                        accountId,
                        session,
                        SOCKET_RECONNECT_GRACE_MS,
                        "socket_closed_code_$code"
                    )
                }
            }
            event == "heartbeat_timeout" || event == "heartbeat_probe_error" -> {
                scheduleGameConnectionRecovery(
                    accountId,
                    session,
                    HEARTBEAT_RECOVERY_DELAY_MS,
                    event
                )
            }
        }
    }

    private fun logLifecycle(accountId: Long, session: GeckoSession?, event: String) {
        if (!BuildConfig.DEBUG) return
        val sessionId = session?.let { System.identityHashCode(it).toString() } ?: "none"
        Log.i(
            TAG,
            "[t=${SystemClock.elapsedRealtime()}ms][thread=${Thread.currentThread().name}]" +
                "[account=$accountId][session=$sessionId] $event"
        )
    }

    @Synchronized
    fun setConfig(accountId: Long, config: AccountConfig) {
        val previous = configs[accountId]
        configs[accountId] = config
        val session = sessions[accountId]
        if (previous == config) {
            diagnostics.recordEvent("account_config_apply_skipped", accountId, "reason=unchanged")
            return
        }
        logLifecycle(accountId, session, "setConfig(): pageLoaded=${pageLoadedAccounts.contains(accountId)}")
        if (session != null && pageLoadedAccounts.contains(accountId)) {
            configApplier.apply(session, config)
            diagnostics.recordEvent("account_config_apply_requested", accountId, "source=setConfig")
        }
    }

    @Synchronized
    fun getOrCreate(accountId: Long): GeckoSession {
        sessions[accountId]?.let { cached ->
            val isOpen = cached.isOpen()
            if (isOpen) {
                logLifecycle(
                    accountId,
                    cached,
                    "getOrCreate(): reutilizando sessão em cache; isOpen=true; state=${_states.value[accountId]}"
                )
                return cached
            }

            // Uma sessão fechada não pode ser reassociada a uma GeckoView.
            // Removemos apenas a referência em memória; o contextId e os dados persistentes
            // da conta permanecem intactos para a nova GeckoSession.
            sessions.remove(accountId)
            pageLoadedAccounts.remove(accountId)
            backgroundUltraRequested.remove(accountId)
            initialLoadRequested.remove(accountId)
            initialLoadPending.remove(accountId)
            _states.update { it + (accountId to SessionState.Loaded) }
            logLifecycle(
                accountId,
                cached,
                "getOrCreate(): descartando referência em cache porque isOpen=false"
            )
        }

        val settings = GeckoSessionSettings.Builder()
            .contextId("acct-$accountId")
            // Experimento: solicitar a versão móvel do site para comparar carga e fluidez.
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .suspendMediaWhenInactive(true)
            .build()

        pageLoadedAccounts.remove(accountId)
        initialLoadRequested.remove(accountId)
        initialLoadPending.remove(accountId)
        val session = GeckoSession(settings)
        logLifecycle(accountId, session, "getOrCreate(): nova sessão criada; isOpen=${session.isOpen()}")

        _navigationStates.update { it + (accountId to BrowserNavigationState()) }
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                _navigationStates.update { current ->
                    val state = current[accountId] ?: BrowserNavigationState()
                    current + (accountId to state.copy(canGoBack = canGoBack))
                }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                _navigationStates.update { current ->
                    val state = current[accountId] ?: BrowserNavigationState()
                    current + (accountId to state.copy(canGoForward = canGoForward))
                }
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                val host = runCatching { Uri.parse(url).host }.getOrNull() ?: "unknown"
                logLifecycle(accountId, session, "onPageStart(): host=$host")
                pageLoadedAccounts.remove(accountId)
                backgroundUltraRequested.remove(accountId)
                cancelGameConnectionRecovery(accountId)
                diagnostics.recordEvent("gecko_page_start", accountId, "host=$host")
                // Keep all game sessions important while background execution is required.
                // Only Memory Saver may demote non-focused sessions.
                applySessionPriority(
                    accountId,
                    session,
                    highPriority = accountId == focusedAccountId || !_memorySaverEnabled.value,
                    source = "page_start"
                )
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                logLifecycle(accountId, session, "onPageStop(): success=$success")
                if (initialLoadPending.remove(accountId) && !success) {
                    initialLoadRequested.remove(accountId)
                    Log.w(TAG, "Falha no carregamento inicial da conta $accountId; nova tentativa permitida")
                }
                if (success) {
                    pageLoadedAccounts.add(accountId)
                    configs[accountId]?.let { config ->
                        configApplier.apply(session, config)
                        diagnostics.recordEvent("account_config_apply_requested", accountId, "source=page_stop")
                    }
                    val shouldUseBackgroundUltra =
                        accountId != focusedAccountId &&
                            !_memorySaverEnabled.value &&
                            _autoBackgroundUltraEnabled.value
                    applyBackgroundUltra(accountId, session, shouldUseBackgroundUltra, "page_stop")
                }
            }

            override fun onSessionStateChange(
                session: GeckoSession,
                sessionState: GeckoSession.SessionState
            ) {
                logLifecycle(
                    accountId,
                    session,
                    "onSessionStateChange(): historyItems=${sessionState.size}"
                )
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                val prefix = BG_ULTRA_TITLE_PREFIX
                if (title?.startsWith(prefix) == true) {
                    val result = title.removePrefix(prefix)
                    if (result in BG_ULTRA_RETRY_RESULTS) {
                        // Allow a later focus transition to retry when the page was not ready.
                        backgroundUltraRequested.remove(accountId)
                    }
                    diagnostics.recordEvent(
                        "background_ultra_result",
                        accountId,
                        result
                    )
                } else if (title?.startsWith(RESTOCK_TITLE_PREFIX) == true) {
                    val event = title.removePrefix(RESTOCK_TITLE_PREFIX)
                    diagnostics.recordEvent("restock_event", accountId, event)
                    handleGameConnectionEvent(accountId, session, event)
                }
            }

            override fun onCrash(session: GeckoSession) {
                logLifecycle(accountId, session, "ContentDelegate.onCrash(): sessão sofreu crash")
                diagnostics.recordEvent("gecko_content_crash", accountId)
            }

            override fun onKill(session: GeckoSession) {
                logLifecycle(
                    accountId,
                    session,
                    "ContentDelegate.onKill(): sessão encerrada pelo sistema/engine; isOpen=${session.isOpen()}"
                )
                diagnostics.recordEvent("gecko_content_kill", accountId, "is_open=${session.isOpen()}")
                invalidateClosedSession(accountId, session, "onKill")
            }

            override fun onFirstComposite(session: GeckoSession) {
                logLifecycle(accountId, session, "ContentDelegate.onFirstComposite(): primeiro frame composto")
            }

            override fun onFirstContentfulPaint(session: GeckoSession) {
                logLifecycle(accountId, session, "ContentDelegate.onFirstContentfulPaint(): primeiro conteúdo pintado")
            }

            override fun onPaintStatusReset(session: GeckoSession) {
                logLifecycle(accountId, session, "ContentDelegate.onPaintStatusReset(): estado de pintura reiniciado")
            }
        }

        session.open(runtimeProvider())
        sessions[accountId] = session
        logLifecycle(accountId, session, "getOrCreate(): open(runtime) chamado; isOpen=${session.isOpen()}")
        _states.update { it + (accountId to SessionState.Suspended) }
        return session
    }

    @Synchronized
    private fun invalidateClosedSession(
        accountId: Long,
        session: GeckoSession,
        reason: String
    ) {
        // Um callback atrasado de uma sessão antiga nunca deve remover uma sessão nova.
        if (sessions[accountId] !== session) {
            logLifecycle(
                accountId,
                session,
                "$reason: ignorando invalidação porque a sessão já não é a referência atual"
            )
            return
        }

        // onKill pode ocorrer mesmo quando GeckoSession ainda reporta isOpen=true.
        // A próxima associação deverá carregar a página novamente.
        pageLoadedAccounts.remove(accountId)
        backgroundUltraRequested.remove(accountId)
        initialLoadRequested.remove(accountId)
        initialLoadPending.remove(accountId)

        if (!session.isOpen()) {
            sessions.remove(accountId)
            _navigationStates.update { it + (accountId to BrowserNavigationState()) }
            _states.update { it + (accountId to SessionState.Loaded) }
            logLifecycle(
                accountId,
                session,
                "$reason: referência da sessão fechada removida do cache; dados da conta preservados"
            )
        } else {
            logLifecycle(
                accountId,
                session,
                "$reason: sessão ainda reporta isOpen=true; mantendo referência"
            )
        }
    }

    /** Retorna true somente na primeira associação que precisa iniciar a navegação desta sessão. */
    @Synchronized
    fun claimInitialLoad(accountId: Long): Boolean {
        val claimed = initialLoadRequested.add(accountId)
        if (claimed) initialLoadPending.add(accountId)
        logLifecycle(accountId, sessions[accountId], "claimInitialLoad(): claimed=$claimed")
        return claimed
    }

    /** Permite tentar novamente se loadUri falhar sincronamente. */
    @Synchronized
    fun resetInitialLoad(accountId: Long) {
        initialLoadRequested.remove(accountId)
        initialLoadPending.remove(accountId)
        logLifecycle(accountId, sessions[accountId], "resetInitialLoad(): solicitação inicial liberada")
    }

    @Synchronized
    fun setMemorySaverEnabled(enabled: Boolean) {
        if (_memorySaverEnabled.value == enabled) return
        memoryPreferences.edit().putBoolean(KEY_MEMORY_SAVER, enabled).apply()
        _memorySaverEnabled.value = enabled
        logLifecycle(focusedAccountId ?: -1L, null, "setMemorySaverEnabled($enabled)")
        val nextStates = _states.value.toMutableMap()
        sessions.forEach { (id, session) ->
            if (id != focusedAccountId) {
                // Inactive GeckoSessions flush state and significantly reduce their
                // memory footprint, but page JavaScript is paused. This is opt-in.
                // All non-focused sessions have already had focus cleared by activate/suspend.
                session.setActive(!enabled)
                applySessionPriority(
                    id,
                    session,
                    highPriority = !enabled,
                    source = "memory_saver"
                )
                nextStates[id] = if (enabled) SessionState.Suspended else SessionState.Background
                if (!enabled && pageLoadedAccounts.contains(id)) {
                    applyBackgroundUltra(id, session, _autoBackgroundUltraEnabled.value, "memory_saver_disabled")
                }
            }
        }
        if (nextStates != _states.value) _states.value = nextStates
    }

    @Synchronized
    fun setAutoBackgroundUltraEnabled(enabled: Boolean) {
        if (_autoBackgroundUltraEnabled.value == enabled) return
        performancePreferences.edit().putBoolean(KEY_AUTO_BACKGROUND_ULTRA, enabled).apply()
        _autoBackgroundUltraEnabled.value = enabled
        diagnostics.recordEvent("background_ultra_setting_changed", detail="enabled=" + enabled)
        sessions.forEach { (id, session) ->
            if (id != focusedAccountId && pageLoadedAccounts.contains(id) && !_memorySaverEnabled.value) {
                applyBackgroundUltra(id, session, enabled, "setting_changed")
            }
        }
    }

    private fun applySessionPriority(
        accountId: Long,
        session: GeckoSession,
        highPriority: Boolean,
        source: String
    ) {
        session.setPriorityHint(
            if (highPriority) GeckoSession.PRIORITY_HIGH else GeckoSession.PRIORITY_DEFAULT
        )
        diagnostics.recordEvent(
            "session_priority_applied",
            accountId,
            "priority=${if (highPriority) "high" else "default"} source=$source"
        )
    }

    private fun applyBackgroundUltra(
        accountId: Long,
        session: GeckoSession,
        enabled: Boolean,
        source: String
    ) {
        if (backgroundUltraRequested[accountId] == enabled) {
            diagnostics.recordEvent(
                "background_ultra_request_skipped",
                accountId,
                "enabled=$enabled source=$source reason=unchanged"
            )
            return
        }
        runCatching { configApplier.setBackgroundUltra(session, enabled) }
            .onSuccess {
                backgroundUltraRequested[accountId] = enabled
                diagnostics.recordEvent(
                    "background_ultra_requested",
                    accountId,
                    "enabled=" + enabled + " source=" + source
                )
            }
            .onFailure {
                backgroundUltraRequested.remove(accountId)
                diagnostics.recordEvent(
                    "background_ultra_request_failed",
                    accountId,
                    "enabled=" + enabled + " source=" + source + " error=" + it.javaClass.simpleName
                )
            }
    }

    @Synchronized
    fun activate(accountId: Long) {
        val previousFocusedAccountId = focusedAccountId
        focusedAccountId = accountId
        logLifecycle(accountId, sessions[accountId], "activate(): início; state=${_states.value[accountId]}")
        diagnostics.recordEvent("session_activate", accountId)

        // Apply only real activity transitions. Repeated setActive calls can cross the
        // GeckoView process boundary; avoid them when our lifecycle state is already correct.
        val nextStates = _states.value.toMutableMap()
        sessions.forEach { (id, session) ->
            if (id != accountId) {
                val keepRunning = !_memorySaverEnabled.value
                val currentState = nextStates[id]
                val currentlyActive = currentState == SessionState.Active ||
                    currentState == SessionState.Background
                logLifecycle(id, session, "activate($accountId): background active=$keepRunning; isOpen=${session.isOpen()}")
                if (currentlyActive != keepRunning) session.setActive(keepRunning)
                applySessionPriority(
                    id,
                    session,
                    highPriority = keepRunning,
                    source = "activate_background"
                )
                if (previousFocusedAccountId == id || currentState == SessionState.Active) {
                    session.setFocused(false)
                }
                if (keepRunning && pageLoadedAccounts.contains(id)) {
                    applyBackgroundUltra(id, session, _autoBackgroundUltraEnabled.value, "activate_background")
                }
                val targetState = if (keepRunning) SessionState.Background else SessionState.Suspended
                if (currentState != targetState) nextStates[id] = targetState
            }
        }

        sessions[accountId]?.let { session ->
            val currentState = nextStates[accountId]
            logLifecycle(accountId, session, "activate(): antes; isOpen=${session.isOpen()}")
            if (currentState != SessionState.Active && currentState != SessionState.Background) {
                session.setActive(true)
            }
            if (previousFocusedAccountId != accountId || currentState != SessionState.Active) {
                session.setFocused(true)
            }
            applySessionPriority(
                accountId,
                session,
                highPriority = true,
                source = "activate_foreground"
            )
            if (pageLoadedAccounts.contains(accountId)) {
                applyBackgroundUltra(accountId, session, false, "activate_foreground")
            }
            logLifecycle(accountId, session, "activate(): estado ativo, foco e prioridade alta aplicados quando necessário")
        } ?: logLifecycle(accountId, null, "activate(): sessão ainda não existe")

        nextStates[accountId] = SessionState.Active
        if (nextStates != _states.value) _states.value = nextStates
        logLifecycle(accountId, sessions[accountId], "activate(): fim; state=${_states.value[accountId]}")
    }

    @Synchronized
    fun suspend(accountId: Long) {
        val session = sessions[accountId]
        logLifecycle(accountId, session, "suspend(): início; state=${_states.value[accountId]}")
        diagnostics.recordEvent("session_suspend", accountId)
        val keepRunning = !_memorySaverEnabled.value
        val currentState = _states.value[accountId]
        session?.let {
            logLifecycle(accountId, it, "suspend(): active=$keepRunning; isOpen=${it.isOpen()}")
            val currentlyActive = currentState == SessionState.Active ||
                currentState == SessionState.Background
            if (currentlyActive != keepRunning) it.setActive(keepRunning)
            applySessionPriority(
                accountId,
                it,
                highPriority = keepRunning,
                source = "suspend"
            )
            if (focusedAccountId == accountId || currentState == SessionState.Active) {
                it.setFocused(false)
            }
            if (keepRunning && pageLoadedAccounts.contains(accountId)) {
                applyBackgroundUltra(accountId, it, _autoBackgroundUltraEnabled.value, "suspend")
            }
            logLifecycle(accountId, it, "suspend(): estado de segundo plano aplicado")
        }
        if (focusedAccountId == accountId) focusedAccountId = null
        if (session != null && currentState !is SessionState.Error) {
            val targetState = if (keepRunning) SessionState.Background else SessionState.Suspended
            if (currentState != targetState) {
                _states.update { it + (accountId to targetState) }
            }
        }
        logLifecycle(accountId, session, "suspend(): fim; state=${_states.value[accountId]}")
    }

    @Synchronized
    fun close(accountId: Long) {
        cancelGameConnectionRecovery(accountId)
        recoveryAttempts.remove(accountId)
        val session = sessions.remove(accountId)
        logLifecycle(accountId, session, "close(): removendo e fechando sessão")
        diagnostics.recordEvent("session_close", accountId)
        session?.close()
        pageLoadedAccounts.remove(accountId)
        backgroundUltraRequested.remove(accountId)
        _navigationStates.update { it + (accountId to BrowserNavigationState()) }
        initialLoadRequested.remove(accountId)
        initialLoadPending.remove(accountId)
        configs.remove(accountId)
        _states.update { it + (accountId to SessionState.Loaded) }
    }

    @Synchronized
    fun clearSessionData(accountId: Long) {
        val contextId = "acct-$accountId"
        logLifecycle(accountId, sessions[accountId], "clearSessionData(): limpando contexto $contextId")
        // Close the GeckoSession before deleting its storage context.
        cancelGameConnectionRecovery(accountId)
        recoveryAttempts.remove(accountId)
        sessions.remove(accountId)?.close()
        pageLoadedAccounts.remove(accountId)
        backgroundUltraRequested.remove(accountId)
        _navigationStates.update { it + (accountId to BrowserNavigationState()) }
        runtimeProvider().storageController.clearDataForSessionContext(contextId)
        initialLoadRequested.remove(accountId)
        initialLoadPending.remove(accountId)
        configs.remove(accountId)
        _states.update { it + (accountId to SessionState.Loaded) }
    }

    private companion object {
        const val TAG = "PokeIdleDeck"
        const val KEY_MEMORY_SAVER = "pause_background_sessions"
        const val KEY_AUTO_BACKGROUND_ULTRA = "auto_background_ultra"
        const val SOCKET_RECONNECT_GRACE_MS = 45_000L
        const val HEARTBEAT_RECOVERY_DELAY_MS = 5_000L
        const val RECOVERY_WINDOW_MS = 5 * 60_000L
        const val MAX_RECOVERY_RELOADS = 3
        const val BG_ULTRA_TITLE_PREFIX = "__PIDECK_BG_ULTRA__:"
        const val RESTOCK_TITLE_PREFIX = "__PIDECK_RESTOCK__:"
        val BG_ULTRA_RETRY_RESULTS = setOf("not-ready", "control-not-found", "error", "restore-error")
    }
}
