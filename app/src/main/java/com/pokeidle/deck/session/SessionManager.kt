package com.pokeidle.deck.session

import com.pokeidle.deck.config.ConfigApplier
import com.pokeidle.deck.data.AccountConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import android.util.Log

class SessionManager(private val runtime: GeckoRuntime, private val configApplier: ConfigApplier) {

    private val sessions = mutableMapOf<Long, GeckoSession>()
    private val configs = mutableMapOf<Long, AccountConfig>()
    private val _states = MutableStateFlow<Map<Long, SessionState>>(emptyMap())
    val states: StateFlow<Map<Long, SessionState>> = _states.asStateFlow()

    @Synchronized
fun setConfig(accountId: Long, config: AccountConfig) {
    configs[accountId] = config
    // sessions[accountId]?.let { configApplier.apply(it, config) } // DESATIVADO PARA TESTE
}

    @Synchronized
fun getOrCreate(accountId: Long): GeckoSession {
    sessions[accountId]?.let { 
        Log.d("PokeIdleDeck", "[Conta $accountId][Sessão ${System.identityHashCode(it)}] Recuperada do cache")
        return it 
    }

    val settings = GeckoSessionSettings.Builder()
        .contextId("acct-$accountId")
        .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
        .suspendMediaWhenInactive(true)
        .build()

    val session = GeckoSession(settings)
    Log.d("PokeIdleDeck", "[Conta $accountId][Sessão ${System.identityHashCode(session)}] NOVA sessão criada")

    session.progressDelegate = object : GeckoSession.ProgressDelegate {
        override fun onPageStart(session: GeckoSession, url: String) {
            Log.d("PokeIdleDeck", "[Conta $accountId][Sessão ${System.identityHashCode(session)}] onPageStart: $url")
        }

        override fun onPageStop(session: GeckoSession, success: Boolean) {
            Log.d("PokeIdleDeck", "[Conta $accountId][Sessão ${System.identityHashCode(session)}] onPageStop: success=$success")
            if (success) {
                // configs[accountId]?.let { configApplier.apply(session, it) }
            }
        }

        override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) {
            Log.d("PokeIdleDeck", "[Conta $accountId][Sessão ${System.identityHashCode(session)}] onSessionStateChange: histórico com ${sessionState.size} itens")
        }
    }

    session.open(runtime)
    sessions[accountId] = session
    Log.d("PokeIdleDeck", "[Conta $accountId][Sessão ${System.identityHashCode(session)}] open() e armazenada")
    _states.update { it + (accountId to SessionState.Suspended) }
    return session
}
        
        session.open(runtime)
        sessions[accountId] = session
        _states.update { it + (accountId to SessionState.Suspended) }
        return session
    }

    @Synchronized
fun activate(accountId: Long) {
    sessions.forEach { (id, session) ->
        if (id != accountId) session.setFocused(false)
    }
    
    sessions[accountId]?.let { session ->
        session.setActive(true)
        session.setFocused(true)
        Log.d("PokeIdleDeck", "[Conta $accountId][Sessão ${System.identityHashCode(session)}] activate(): setActive(true) e setFocused(true)")
    }
    _states.update { it + (accountId to SessionState.Active) }
}

@Synchronized
fun suspend(accountId: Long) {
    sessions[accountId]?.let { session ->
        session.setFocused(false)
        session.setActive(false)
        Log.d("PokeIdleDeck", "[Conta $accountId][Sessão ${System.identityHashCode(session)}] suspend(): setActive(false) e setFocused(false)")
    }
    if (_states.value[accountId] is SessionState.Active) {
        _states.update { it + (accountId to SessionState.Suspended) }
    }
}
    @Synchronized fun close(accountId: Long) { sessions.remove(accountId)?.close(); _states.update { it + (accountId to SessionState.Loaded) } }

    @Synchronized
    fun clearSessionData(accountId: Long) {
        val contextId = "acct-$accountId"
        runtime.storageController.clearDataForSessionContext(contextId)
        sessions.remove(accountId)?.close()
        _states.update { it + (accountId to SessionState.Loaded) }
    }
}
