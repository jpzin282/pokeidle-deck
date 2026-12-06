package com.pokeidle.deck.session
sealed interface SessionState {
    data object Loaded : SessionState
    data object Suspended : SessionState
    data object Background : SessionState
    data object Active : SessionState
    data class Error(val message: String) : SessionState
}
