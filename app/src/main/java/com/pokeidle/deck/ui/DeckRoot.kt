package com.pokeidle.deck.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.session.SessionManager

@Composable
fun DeckRoot(
    vm: DeckViewModel,
    sessionManager: SessionManager,
    diagnostics: PerformanceDiagnostics
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val states by vm.sessionStates.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()
    val settingsFor by vm.settingsFor.collectAsStateWithLifecycle()
    val focusedConfig by vm.focusedConfig.collectAsStateWithLifecycle()
    val settingsConfig by vm.settingsConfig.collectAsStateWithLifecycle()
    val memorySaverEnabled by vm.memorySaverEnabled.collectAsStateWithLifecycle()
    val autoBackgroundUltraEnabled by vm.autoBackgroundUltraEnabled.collectAsStateWithLifecycle()
    val restockExtensionStatus by vm.restockExtensionStatus.collectAsStateWithLifecycle()
    val focusedAccount = focused?.let { id -> accounts.find { it.id == id } }
    val settingsAccount = settingsFor?.let { id -> accounts.find { it.id == id } }

    when {
        settingsAccount != null && settingsConfig != null -> SettingsScreen(
            settingsAccount,
            settingsConfig!!,
            memorySaverEnabled,
            autoBackgroundUltraEnabled,
            restockExtensionStatus,
            diagnostics,
            { vm.setMemorySaverEnabled(it) },
            { vm.setAutoBackgroundUltraEnabled(it) },
            { vm.saveConfig(it) },
            { vm.closeSettings() },
            { vm.clearAccountData(settingsAccount.id) }
        )
        focusedAccount != null -> AccountFocusScreen(
            focusedAccount,
            focusedConfig,
            sessionManager,
            restockExtensionStatus,
            diagnostics
        ) { vm.unfocus() }
        else -> DeckScreen(
            accounts,
            states,
            { vm.focus(it) },
            { vm.openSettings(it) },
            { id, name -> vm.rename(id, name) },
            { vm.deleteAccount(it) }
        )
    }
}
