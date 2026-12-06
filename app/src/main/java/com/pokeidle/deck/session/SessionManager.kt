package com.pokeidle.deck.session

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import com.pokeidle.deck.config.ConfigApplier
import com.pokeidle.deck.data.AccountConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings

class SessionManager(
    private val runtime: GeckoRuntime,
    private val configApplier: ConfigApplier
) {
    private val sessions = mutableMapOf<Long, GeckoSession>()
    private val configs = mutableMapOf<Long, AccountConfig>()
    private val _states = MutableStateFlow<Map<Long, SessionState>>(emptyMap())
    val states: StateFlow<Map<Long, SessionState>> = _states.asStateFlow()

    private fun logLifecycle(accountId: Long, session: GeckoSession?, event: String) {
        val sessionId = session?.let { System.identityHashCode(it).toString() } ?: "none"
        Log.i(
            TAG,
            "[t=${SystemClock.elapsedRealtime()}ms][thread=${Thread.currentThread().name}]" +
                "[account=$accountId][session=$sessionId] $event"
        )
    }

    @Synchronized
    fun setConfig(accountId: Long, config: AccountConfig) {
        configs[accountId] = config
        logLifecycle(accountId, sessions[accountId], "setConfig()")
        // sessions[accountId]?.let { configApplier.apply(it, config) } // DESATIVADO PARA TESTE
    }

    @Synchronized
    fun getOrCreate(accountId: Long): GeckoSession {
        sessions[accountId]?.let { cached ->
            logLifecycle(
                accountId,
                cached,
                "getOrCreate(): cache hit; isOpen=${cached.isOpen()}; state=${_states.value[accountId]}"
            )
            return cached
        }

        val settings = GeckoSessionSettings.Builder()
            .contextId("acct-$accountId")
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
            .suspendMediaWhenInactive(true)
            .build()

        val session = GeckoSession(settings)
        logLifecycle(accountId, session, "getOrCreate(): nova sessão criada; isOpen=${session.isOpen()}")

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                val host = runCatching { Uri.parse(url).host }.getOrNull() ?: "unknown"
                logLifecycle(accountId, session, "onPageStart(): host=$host")
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                logLifecycle(accountId, session, "onPageStop(): success=$success")
                if (success) {
                    // configs[accountId]?.let { configApplier.apply(session, it) }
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
            override fun onCrash(session: GeckoSession) {
                logLifecycle(accountId, session, "ContentDelegate.onCrash(): sessão sofreu crash")
            }

            override fun onKill(session: GeckoSession) {
                logLifecycle(accountId, session, "ContentDelegate.onKill(): sessão encerrada pelo sistema/engine")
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

        session.open(runtime)
        sessions[accountId] = session
        logLifecycle(accountId, session, "getOrCreate(): open(runtime) chamado; isOpen=${session.isOpen()}")
        _states.update { it + (accountId to SessionState.Suspended) }
        return session
    }

    @Synchronized
    fun activate(accountId: Long) {
        logLifecycle(accountId, sessions[accountId], "activate(): início; state=${_states.value[accountId]}")
        sessions.forEach { (id, session) ->
            if (id != accountId) {
                logLifecycle(id, session, "activate($accountId): desfocando outra sessão; isOpen=${session.isOpen()}")
                session.setFocused(false)
            }
        }

        sessions[accountId]?.let { session ->
            logLifecycle(accountId, session, "activate(): antes; isOpen=${session.isOpen()}")
            session.setActive(true)
            session.setFocused(true)
            logLifecycle(accountId, session, "activate(): setActive(true) e setFocused(true) enviados")
        } ?: logLifecycle(accountId, null, "activate(): sessão ainda não existe")

        _states.update { it + (accountId to SessionState.Active) }
        logLifecycle(accountId, sessions[accountId], "activate(): fim; state=${_states.value[accountId]}")
    }

    @Synchronized
    fun suspend(accountId: Long) {
        val session = sessions[accountId]
        logLifecycle(accountId, session, "suspend(): início; state=${_states.value[accountId]}")
        session?.let {
            logLifecycle(accountId, it, "suspend(): antes; isOpen=${it.isOpen()}")
            it.setFocused(false)
            it.setActive(false)
            logLifecycle(accountId, it, "suspend(): setFocused(false) e setActive(false) enviados")
        }
        if (_states.value[accountId] is SessionState.Active) {
            _states.update { it + (accountId to SessionState.Suspended) }
        }
        logLifecycle(accountId, session, "suspend(): fim; state=${_states.value[accountId]}")
    }

    @Synchronized
    fun close(accountId: Long) {
        val session = sessions.remove(accountId)
        logLifecycle(accountId, session, "close(): removendo e fechando sessão")
        session?.close()
        configs.remove(accountId)
        _states.update { it + (accountId to SessionState.Loaded) }
    }

    @Synchronized
    fun clearSessionData(accountId: Long) {
        val contextId = "acct-$accountId"
        logLifecycle(accountId, sessions[accountId], "clearSessionData(): limpando contexto $contextId")
        runtime.storageController.clearDataForSessionContext(contextId)
        sessions.remove(accountId)?.close()
        configs.remove(accountId)
        _states.update { it + (accountId to SessionState.Loaded) }
    }

    private companion object {
        const val TAG = "PokeIdleDeck"
    }
}
