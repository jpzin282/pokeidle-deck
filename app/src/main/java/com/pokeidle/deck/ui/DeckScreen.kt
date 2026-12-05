package com.pokeidle.deck.ui
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.session.SessionState
@Composable
fun DeckScreen(accounts: List<Account>, states: Map<Long, SessionState>, onFocus: (Long) -> Unit, onSettings: (Long) -> Unit, onRename: (Long, String) -> Unit, onDelete: (Long) -> Unit) {
    Column(Modifier.fillMaxSize().padding(4.dp)) {
        for (row in 0 until 2) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                for (col in 0 until 2) {
                    val acc = accounts.getOrNull(row * 2 + col)
                    Box(Modifier.weight(1f).fillMaxHeight().padding(4.dp)) {
                        if (acc != null) AccountTile(acc, states[acc.id], { onFocus(acc.id) }, { onSettings(acc.id) }, { onRename(acc.id, it) }, { onDelete(acc.id) })
                    }
                }
            }
        }
    }
}
