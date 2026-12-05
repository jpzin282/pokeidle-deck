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

class SessionManager(private val runtime: GeckoRuntime, private val configApplier: ConfigApplier) {

    private val sessions = mutableMapOf<Long, GeckoSession>()
    private val configs = mutableMapOf<Long, AccountConfig>()
    private val _states = MutableStateFlow<Map<Long, SessionState>>(emptyMap())
    val states: StateFlow<Map<Long, SessionState>> = _states.asStateFlow()

    @Synchronized
    fun setConfig(accountId: Long, config: AccountConfig) {
        configs[accountId] = config
        sessions[accountId]?.let { configApplier.apply(it, config) }
    }

    @Synchronized
    fun getOrCreate(accountId: Long): GeckoSession {
        sessions[accountId]?.let { return it }
        val settings = GeckoSessionSettings.Builder()
            .contextId("acct-$accountId")
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
            .suspendMediaWhenInactive(true)
            .build()
        val session = GeckoSession(settings)
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
    override fun onPageStop(session: GeckoSession, success: Boolean) {
        if (success) {
            // ConfigApplier desativado temporariamente para teste.
            // configs[accountId]?.let { configApplier.apply(session, it) }
        }
    }
        }
        session.open(runtime)
        sessions[accountId] = session
        _states.update { it + (accountId to SessionState.Suspended) }
        return session
    }

    @Synchronized
fun activate(accountId: Long) {
    sessions.forEach { (id, session) ->
        if (id != accountId) {
            session.setFocused(false)
        }
    }

    sessions[accountId]?.let {
        it.setActive(true)
        it.setFocused(true)
    }

    _states.update {
        it + (accountId to SessionState.Active)
    }
}
    @Synchronized
fun suspend(accountId: Long) {
    sessions[accountId]?.let {
        it.setFocused(false)
        it.setActive(false)
    }

    if (_states.value[accountId] is SessionState.Active) {
        _states.update {
            it + (accountId to SessionState.Suspended)
        }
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
