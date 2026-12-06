package com.pokeidle.deck.session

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

    // This state belongs to the session manager, not to a Composable. Compose
    // screens are recreated when the user switches accounts.
    private val loadedAccounts = mutableSetOf<Long>()

    private val _states = MutableStateFlow<Map<Long, SessionState>>(emptyMap())
    val states: StateFlow<Map<Long, SessionState>> = _states.asStateFlow()

    @Synchronized
    fun setConfig(accountId: Long, config: AccountConfig) {
        configs[accountId] = config
        // Keep the current automation/config application behavior unchanged.
        // The actual ConfigApplier calls remain disabled in this test baseline.
    }

    @Synchronized
    fun getOrCreate(accountId: Long): GeckoSession {
        sessions[accountId]?.let {
            Log.d(
                "PokeIdleDeck",
                "[Conta $accountId][Sessão ${System.identityHashCode(it)}] Recuperada do cache"
            )
            return it
        }

        val settings = GeckoSessionSettings.Builder()
            .contextId("acct-$accountId")
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
            .suspendMediaWhenInactive(true)
            .build()

        val session = GeckoSession(settings)
        Log.d(
            "PokeIdleDeck",
            "[Conta $accountId][Sessão ${System.identityHashCode(session)}] Nova sessão criada"
        )

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                Log.d(
                    "PokeIdleDeck",
                    "[Conta $accountId][Sessão ${System.identityHashCode(session)}] onPageStart: $url"
                )
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                Log.d(
                    "PokeIdleDeck",
                    "[Conta $accountId][Sessão ${System.identityHashCode(session)}] onPageStop: success=$success"
                )
                if (!success) {
                    // Permit a retry if the initial navigation failed.
                    synchronized(this@SessionManager) {
                        loadedAccounts.remove(accountId)
                    }
                    _states.update {
                        it + (accountId to SessionState.Error("Falha ao carregar a página"))
                    }
                }
            }

            override fun onSessionStateChange(
                session: GeckoSession,
                sessionState: GeckoSession.SessionState
            ) {
                Log.d(
                    "PokeIdleDeck",
                    "[Conta $accountId][Sessão ${System.identityHashCode(session)}] Histórico com ${sessionState.size} itens"
                )
            }
        }

        session.open(runtime)
        sessions[accountId] = session
        _states.update { it + (accountId to SessionState.Suspended) }

        Log.d(
            "PokeIdleDeck",
            "[Conta $accountId][Sessão ${System.identityHashCode(session)}] open() concluído e sessão armazenada"
        )
        return session
    }

    /**
     * Requests the first navigation only once for this in-memory session.
     *
     * AccountFocusScreen is destroyed/recreated during navigation. Keeping
     * this flag here prevents returning to an account from reloading the game.
     */
    @Synchronized
    fun loadInitialPageIfNeeded(accountId: Long) {
        val session = sessions[accountId] ?: run {
            Log.w("PokeIdleDeck", "[Conta $accountId] Não há sessão para carregar")
            return
        }
        if (accountId in loadedAccounts) {
            Log.d("PokeIdleDeck", "[Conta $accountId] Página inicial já solicitada; ignorando reload")
            return
        }

        try {
            session.loadUri("https://pokeidle.io/")
            loadedAccounts.add(accountId)
            Log.d("PokeIdleDeck", "[Conta $accountId] Carregamento inicial solicitado")
        } catch (error: Exception) {
            loadedAccounts.remove(accountId)
            Log.e("PokeIdleDeck", "[Conta $accountId] Falha ao solicitar carregamento inicial", error)
            _states.update {
                it + (accountId to SessionState.Error(error.message ?: "Falha ao carregar"))
            }
        }
    }

    @Synchronized
    fun activate(accountId: Long) {
        // Keep the existing multi-account behavior: do not mark other sessions
        // inactive here. setActive(false) can suspend page JavaScript/timers,
        // which may interrupt game automation in background accounts.
        sessions.forEach { (id, otherSession) ->
            if (id != accountId) {
                otherSession.setFocused(false)
            }
        }

        val session = sessions[accountId]
        if (session == null) {
            Log.w("PokeIdleDeck", "[Conta $accountId] Ativação ignorada: sessão inexistente")
            return
        }

        session.setActive(true)
        session.setFocused(true)
        _states.update { it + (accountId to SessionState.Active) }

        Log.d(
            "PokeIdleDeck",
            "[Conta $accountId][Sessão ${System.identityHashCode(session)}] Ativada"
        )
    }

    @Synchronized
    fun suspend(accountId: Long) {
        sessions[accountId]?.let { session ->
            session.setFocused(false)
            session.setActive(false)
            _states.update { it + (accountId to SessionState.Suspended) }
            Log.d(
                "PokeIdleDeck",
                "[Conta $accountId][Sessão ${System.identityHashCode(session)}] Suspensa"
            )
        }
    }

    @Synchronized
    fun close(accountId: Long) {
        sessions.remove(accountId)?.let { session ->
            session.setFocused(false)
            session.setActive(false)
            session.close()
        }
        loadedAccounts.remove(accountId)
        configs.remove(accountId)
        _states.update { it + (accountId to SessionState.Loaded) }
    }

    @Synchronized
    fun clearSessionData(accountId: Long) {
        val contextId = "acct-$accountId"

        // Close the GeckoSession before clearing its context data so the
        // browser is not still using the account's storage while it is erased.
        sessions.remove(accountId)?.let { session ->
            session.setFocused(false)
            session.setActive(false)
            session.close()
        }

        loadedAccounts.remove(accountId)
        configs.remove(accountId)
        runtime.storageController.clearDataForSessionContext(contextId)
        _states.update { it + (accountId to SessionState.Loaded) }
    }
}
