package com.pokeidle.deck.ui

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.data.AccountConfig
import com.pokeidle.deck.session.SessionManager
import org.mozilla.geckoview.GeckoView

@Composable
fun AccountFocusScreen(
    account: Account,
    config: AccountConfig?,
    sessionManager: SessionManager,
    onBack: () -> Unit
) {
    // Recupera ou cria a sessão no SessionManager
    val session = remember(account.id) { sessionManager.getOrCreate(account.id) }
    
    // Variável local para controlar o carregamento inicial da URL
    var isLoaded by remember { mutableStateOf(false) }

    // Dispara a ativação da sessão ao entrar na tela e suspensão ao sair
    DisposableEffect(account.id) {
        sessionManager.activate(account.id)
        onDispose {
            sessionManager.suspend(account.id)
        }
    }

    // Aplica configurações (no momento, a chamada no SessionManager está comentada)
    LaunchedEffect(account.id, config) {
        config?.let { sessionManager.setConfig(account.id, it) }
    }

    // Trata o botão físico "Voltar" do Android
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize()) {
        // Barra superior (Header)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
            }
            Text(account.label, style = MaterialTheme.typography.titleMedium)
        }

        // Área do Navegador GeckoView com os Logs de Diagnóstico
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                GeckoView(ctx).apply {
                    setSession(session)
                    Log.d("PokeIdleDeck", "[Conta ${account.id}][Sessão ${System.identityHashCode(session)}] View criada e setSession() chamado")
                    
                    if (!isLoaded) {
                        Log.d("PokeIdleDeck", "[Conta ${account.id}][Sessão ${System.identityHashCode(session)}] loadUri inicial disparado")
                        session.loadUri("https://pokeidle.io/")
                        isLoaded = true
                    }
                }
            },
            onRelease = { view ->
                Log.d("PokeIdleDeck", "[Conta ${account.id}] onRelease: releaseSession() chamado")
                view.releaseSession()
            }
        )
    }
}
