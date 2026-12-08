package com.pokeidle.deck.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.data.AccountConfig
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.session.RestockExtensionStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    account: Account,
    config: AccountConfig,
    memorySaverEnabled: Boolean,
    autoBackgroundUltraEnabled: Boolean,
    restockExtensionStatus: RestockExtensionStatus,
    diagnostics: PerformanceDiagnostics,
    onMemorySaverChange: (Boolean) -> Unit,
    onAutoBackgroundUltraChange: (Boolean) -> Unit,
    onSave: (AccountConfig) -> Unit,
    onBack: () -> Unit,
    onClearData: () -> Unit
) {
    var draft by remember(config) { mutableStateOf(config) }
    var confirmClear by remember { mutableStateOf(false) }
    val diagnosticsState by diagnostics.state.collectAsStateWithLifecycle()
    val diagnosticsMessage by diagnostics.message.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajustes — ${account.label}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            SectionHeader("Reposição automática")
            Text(
                when (restockExtensionStatus) {
                    RestockExtensionStatus.INSTALLING -> "Preparando a extensão de reposição…"
                    RestockExtensionStatus.READY -> "Extensão pronta. As regras podem ser ativadas nesta conta."
                    RestockExtensionStatus.FAILED -> "A extensão não foi carregada. As compras automáticas não funcionarão até corrigir esse erro."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (restockExtensionStatus == RestockExtensionStatus.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            SwitchRow("Ativar compras automáticas nesta conta", draft.restockEnabled) {
                draft = draft.copy(restockEnabled = it)
            }
            Text(
                "Desativada por padrão para evitar gastos inesperados. Ao ativar, a conta repõe itens sozinha quando o estoque ficar abaixo dos mínimos definidos.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            SwitchRow("Pokébolas", draft.restockBalls) { draft = draft.copy(restockBalls = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Estoque mínimo", draft.minBallStock, 0, 100000, Modifier.weight(1f)) {
                    draft = draft.copy(minBallStock = it)
                }
                NumberField("Quantidade por compra", draft.buyBallQty, 1, 100000, Modifier.weight(1f)) {
                    draft = draft.copy(buyBallQty = it)
                }
            }

            Spacer(Modifier.height(8.dp))
            SwitchRow("Poções", draft.restockPotions) { draft = draft.copy(restockPotions = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Estoque mínimo", draft.minPotionStock, 0, 100000, Modifier.weight(1f)) {
                    draft = draft.copy(minPotionStock = it)
                }
                NumberField("Quantidade por compra", draft.buyPotionQty, 1, 100000, Modifier.weight(1f)) {
                    draft = draft.copy(buyPotionQty = it)
                }
            }

            Spacer(Modifier.height(8.dp))
            SwitchRow("Revives", draft.restockRevives) { draft = draft.copy(restockRevives = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Estoque mínimo", draft.minReviveStock, 0, 100000, Modifier.weight(1f)) {
                    draft = draft.copy(minReviveStock = it)
                }
                NumberField("Quantidade por compra", draft.buyReviveQty, 1, 100000, Modifier.weight(1f)) {
                    draft = draft.copy(buyReviveQty = it)
                }
            }

            Spacer(Modifier.height(8.dp))
            NumberField("Reserva mínima de ouro", draft.minGold, 0, Int.MAX_VALUE) {
                draft = draft.copy(minGold = it)
            }
            Text(
                "A reposição usa apenas Coins do jogo. O Deck escolhe a Pokébola comprável mais barata, a poção de cura mais barata e o revive mais barato disponíveis no catálogo do servidor. Nunca compra se isso deixar o ouro abaixo da reserva. Uma compra sem confirmação pausa aquela regra por 10 minutos.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(24.dp))
            SectionHeader("Diagnóstico avançado")
            Button(
                onClick = {
                    if (diagnosticsState == PerformanceDiagnostics.State.RECORDING) {
                        diagnostics.stop()
                    } else if (diagnosticsState == PerformanceDiagnostics.State.IDLE) {
                        diagnostics.start()
                    }
                },
                enabled = diagnosticsState != PerformanceDiagnostics.State.EXPORTING,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    when (diagnosticsState) {
                        PerformanceDiagnostics.State.IDLE -> "Iniciar monitoramento"
                        PerformanceDiagnostics.State.RECORDING -> "Parar e baixar relatório"
                        PerformanceDiagnostics.State.EXPORTING -> "Preparando relatório…"
                    }
                )
            }
            if (diagnosticsState == PerformanceDiagnostics.State.EXPORTING) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Text(
                diagnosticsMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Quando iniciar, o app registra amostras de memória e CPU a cada segundo, processos Gecko visíveis, memória gráfica reportada pelo Android, temperatura/pressão de memória, quadros, tempos de renderização, eventos de toque e um perfil interno do Gecko. Ao parar, salva um ZIP em Downloads/PokeIdleDeck. A captura só funciona enquanto estiver ligada e não exige Acessibilidade ou root.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(24.dp))
            SectionHeader("Desempenho")
            SwitchRow(
                "Economia de memória (pausar contas em segundo plano)",
                memorySaverEnabled,
                onMemorySaverChange
            )
            Text(
                "Quando ativada, contas fora de foco ficam inativas no GeckoView para reduzir o uso de RAM. O JavaScript do jogo e o farming dessas contas ficam pausados até você abri-las novamente. Desativada, as contas continuam executando em segundo plano.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            SwitchRow(
                "ULTRA automático nas contas em segundo plano",
                autoBackgroundUltraEnabled,
                onAutoBackgroundUltraChange
            )
            Text(
                "Ativa o modo ULTRA nativo do PokeIdle somente nas contas fora de foco e restaura a preferência original ao voltar para a conta. O WebSocket e o estado do jogo continuam sendo processados; mensagens de chat ficam armazenadas e são redesenhadas ao retornar. As atualizações visuais e timers de interface são reduzidos. As automações do servidor continuam ativas. Funciona com o Memory Saver desligado.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            SwitchRow("Efeitos visuais ULTRA (CSS)", draft.ultraMode) { draft = draft.copy(ultraMode = it) }
            Text(
                "Reduz animações, sombras e filtros por CSS. É diferente do modo ULTRA nativo do site e não interrompe os timers de animação JavaScript.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SwitchRow("Reduzir animações (CSS)", draft.reduceAnimations) { draft = draft.copy(reduceAnimations = it) }

            Spacer(Modifier.height(24.dp))
            SectionHeader("Visualização")
            Text("Zoom: ${draft.zoomPercent}%", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = draft.zoomPercent.toFloat(),
                onValueChange = { draft = draft.copy(zoomPercent = it.toInt()) },
                valueRange = 50f..150f,
                steps = 19,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(24.dp))
            SectionHeader("Votação")
            SwitchRow("Habilitar voto no IdleHub", draft.voteEnabled) {
                draft = draft.copy(voteEnabled = it)
            }

            Spacer(Modifier.height(32.dp))
            Button(onClick = { onSave(draft); onBack() }, modifier = Modifier.fillMaxWidth()) {
                Text("Salvar")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { confirmClear = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) { Text("Limpar dados da conta") }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Limpar dados?") },
            text = { Text("Cookies e configurações desta conta serão apagados.") },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClearData(); onBack() }) {
                    Text("Limpar")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancelar") }
            }
        )
    }
}


@Composable
private fun NumberField(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onValueChange: (Int) -> Unit
) {
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { text -> text.toIntOrNull()?.let { onValueChange(it.coerceIn(min, max)) } },
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = modifier
    )
}

@Composable
private fun SectionHeader(text: String) = Text(
    text,
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(bottom = 8.dp)
)

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
