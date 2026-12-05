package com.pokeidle.deck.automation
sealed interface ScriptUpdateStatus {
    data object Idle : ScriptUpdateStatus
    data object Checking : ScriptUpdateStatus
    data class Updated(val version: String) : ScriptUpdateStatus
    data class UpToDate(val version: String) : ScriptUpdateStatus
    data class Failed(val message: String) : ScriptUpdateStatus
}
