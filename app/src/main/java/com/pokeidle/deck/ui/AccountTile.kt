package com.pokeidle.deck.ui
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.session.SessionState
@Composable
fun AccountTile(account: Account, state: SessionState?, onFocus: () -> Unit, onSettings: () -> Unit, onRename: (String) -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    ElevatedCard(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(account.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Ajustes") }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Renomear") }, onClick = { menuOpen = false; renameOpen = true })
                        DropdownMenuItem(text = { Text("Esvaziar espaço") }, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(text = when (state) { is SessionState.Active -> "Em foco"; is SessionState.Background -> "Em segundo plano"; is SessionState.Suspended -> "Suspensa"; is SessionState.Error -> "Erro: ${state.message}"; else -> "Carregada" }, style = MaterialTheme.typography.bodySmall, color = when (state) { is SessionState.Active -> MaterialTheme.colorScheme.primary; is SessionState.Error -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurfaceVariant })
            Spacer(Modifier.weight(1f))
            Button(onClick = onFocus, modifier = Modifier.fillMaxWidth()) { Text("Abrir") }
        }
    }
    if (renameOpen) {
        var text by remember(account.id) { mutableStateOf(account.label) }
        AlertDialog(onDismissRequest = { renameOpen = false }, title = { Text("Renomear conta") }, text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) }, confirmButton = { TextButton(onClick = { renameOpen = false; onRename(text.trim().ifBlank { account.label }) }) { Text("Salvar") } }, dismissButton = { TextButton(onClick = { renameOpen = false }) { Text("Cancelar") } })
    }
}
