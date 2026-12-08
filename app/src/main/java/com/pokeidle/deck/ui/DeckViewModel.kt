package com.pokeidle.deck.ui

import android.os.SystemClock
import android.util.Log
import com.pokeidle.deck.BuildConfig
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pokeidle.deck.AppContainer
import com.pokeidle.deck.automation.ScriptUpdateStatus
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.data.AccountConfig
import com.pokeidle.deck.data.AccountRepository
import com.pokeidle.deck.session.SessionManager
import com.pokeidle.deck.session.RestockExtensionStatus
import com.pokeidle.deck.session.SessionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class DeckViewModel(
    private val repo: AccountRepository,
    val sessionManager: SessionManager
) : ViewModel() {
    val accounts: StateFlow<List<Account>> =
        repo.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val sessionStates: StateFlow<Map<Long, SessionState>> = sessionManager.states
    val memorySaverEnabled: StateFlow<Boolean> = sessionManager.memorySaverEnabled
    val autoBackgroundUltraEnabled: StateFlow<Boolean> = sessionManager.autoBackgroundUltraEnabled
    val restockExtensionStatus: StateFlow<RestockExtensionStatus> = sessionManager.restockExtensionStatus

    private val _focused = MutableStateFlow<Long?>(null)
    val focused: StateFlow<Long?> = _focused.asStateFlow()

    private val _settingsFor = MutableStateFlow<Long?>(null)
    val settingsFor: StateFlow<Long?> = _settingsFor.asStateFlow()

    val focusedConfig: StateFlow<AccountConfig?> =
        _focused.flatMapLatest { id ->
            if (id == null) flowOf(null) else repo.observeConfig(id)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settingsConfig: StateFlow<AccountConfig?> =
        _settingsFor.flatMapLatest { id ->
            if (id == null) flowOf(null) else repo.observeConfig(id)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Script updates remain available for a future real, verified endpoint.
    // The current repository URL is a placeholder, so never perform a network
    // request during app startup.
    private val _scriptStatus = MutableStateFlow<ScriptUpdateStatus>(ScriptUpdateStatus.Idle)
    val scriptStatus: StateFlow<ScriptUpdateStatus> = _scriptStatus.asStateFlow()

    init {
        viewModelScope.launch {
            if (repo.accountsOnce().isEmpty()) repeat(4) { i -> repo.create(label = "Conta ${i + 1}") }
        }
    }

    fun focus(accountId: Long) = viewModelScope.launch {
        if (BuildConfig.DEBUG) Log.i(TAG, "[t=${SystemClock.elapsedRealtime()}ms] ViewModel.focus($accountId): início")
        // AccountFocusScreen applies the observed config once it is available.
        // Keeping config application here duplicated the LaunchedEffect work on focus.
        _focused.value = accountId
    }

    fun unfocus() {
        // AccountFocusScreen owns the session lifecycle through DisposableEffect.
        // Avoid applying suspend() here and again from onDispose.
        _focused.value = null
    }

    fun setMemorySaverEnabled(enabled: Boolean) = sessionManager.setMemorySaverEnabled(enabled)

    fun setAutoBackgroundUltraEnabled(enabled: Boolean) =
        sessionManager.setAutoBackgroundUltraEnabled(enabled)

    fun openSettings(accountId: Long) {
        _settingsFor.value = accountId
    }

    fun closeSettings() {
        _settingsFor.value = null
    }

    fun rename(accountId: Long, newLabel: String) = viewModelScope.launch {
        repo.rename(accountId, newLabel)
    }

    fun saveConfig(config: AccountConfig) = viewModelScope.launch {
        repo.updateConfig(config)
        sessionManager.setConfig(config.accountId, config)
        repo.log(config.accountId, "config_update", "Configuração atualizada")
    }

    fun deleteAccount(accountId: Long) = viewModelScope.launch {
        sessionManager.close(accountId)
        repo.delete(accountId)
        repo.log(accountId, "delete", "Conta excluída")
    }

    fun clearAccountData(accountId: Long) = viewModelScope.launch {
        sessionManager.clearSessionData(accountId)
        repo.resetConfig(accountId)
        repo.log(accountId, "clear_data", "Dados da conta limpos")
    }

    companion object {
        private const val TAG = "PokeIdleDeck"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                DeckViewModel(
                    AccountRepository(container.db),
                    container.sessionManager
                )
            }
        }
    }
}
