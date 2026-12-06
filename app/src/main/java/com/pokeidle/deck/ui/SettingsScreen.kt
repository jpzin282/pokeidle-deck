package com.pokeidle.deck.ui
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.pokeidle.deck.BuildConfig
import com.pokeidle.deck.diagnostics.GeckoProfilerCapture
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.data.AccountConfig
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(account: Account, config: AccountConfig, memorySaverEnabled: Boolean, onMemorySaverChange: (Boolean) -> Unit, onSave: (AccountConfig) -> Unit, onBack: () -> Unit, onClearData: () -> Unit) {
    var draft by remember(config) { mutableStateOf(config) }
    var confirmClear by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Scaffold(topBar = { TopAppBar(title = { Text("Ajustes — ${account.label}") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") } }) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            SectionHeader("Recompra automática")
            SwitchRow("Pokébolas", draft.restockBalls) { draft = draft.copy(restockBalls = it) }
            SwitchRow("Revives", draft.restockRevives) { draft = draft.copy(restockRevives = it) }
            SwitchRow("Poções", draft.restockPotions) { draft = draft.copy(restockPotions = it) }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = draft.minGold.toString(), onValueChange = { txt -> txt.toIntOrNull()?.let { v -> draft = draft.copy(minGold = v.coerceAtLeast(0)) } }, label = { Text("Ouro mínimo") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            SectionHeader("Desempenho")
            if (BuildConfig.DEBUG) {
                OutlinedButton(
                    onClick = { GeckoProfilerCapture.captureAndShare(context) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Capturar perfil Gecko (30 segundos)") }
                Text(
                    "Abra o jogo, reproduza a lentidão durante a captura e compartilhe o arquivo .json.gz gerado. A captura é apenas de diagnóstico e existe somente na build Debug.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
            }
            SwitchRow("Economia de memória (pausar contas em segundo plano)", memorySaverEnabled, onMemorySaverChange)
            Text(
                "Quando ativada, contas fora de foco ficam inativas no GeckoView para reduzir o uso de RAM. O JavaScript do jogo e o farming dessas contas ficam pausados até você abri-las novamente. Desativada, as contas continuam executando em segundo plano.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            SwitchRow("Modo ULTRA", draft.ultraMode) { draft = draft.copy(ultraMode = it) }
            SwitchRow("Reduzir animações", draft.reduceAnimations) { draft = draft.copy(reduceAnimations = it) }
            Spacer(Modifier.height(24.dp))
            SectionHeader("Visualização")
            Text("Zoom: ${draft.zoomPercent}%", style = MaterialTheme.typography.bodyMedium)
            Slider(value = draft.zoomPercent.toFloat(), onValueChange = { draft = draft.copy(zoomPercent = it.toInt()) }, valueRange = 50f..150f, steps = 19, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            SectionHeader("Votação")
            SwitchRow("Habilitar voto no IdleHub", draft.voteEnabled) { draft = draft.copy(voteEnabled = it) }
            Spacer(Modifier.height(32.dp))
            Button(onClick = { onSave(draft); onBack() }, modifier = Modifier.fillMaxWidth()) { Text("Salvar") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Limpar dados da conta") }
        }
    }
    if (confirmClear) {
        AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Limpar dados?") }, text = { Text("Cookies e configurações desta conta serão apagados.") }, confirmButton = { TextButton(onClick = { confirmClear = false; onClearData(); onBack() }) { Text("Limpar") } }, dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } })
    }
}
@Composable private fun SectionHeader(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp))
@Composable private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
