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
    // Recover/create the long-lived session before the activation effect runs.
    val session = remember(account.id) { sessionManager.getOrCreate(account.id) }

    DisposableEffect(account.id) {
        sessionManager.activate(account.id)
        onDispose {
            sessionManager.suspend(account.id)
        }
    }

    LaunchedEffect(account.id, config) {
        config?.let { sessionManager.setConfig(account.id, it) }
    }

    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize()) {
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

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                GeckoView(ctx).apply {
                    setSession(session)
                    Log.d(
                        "PokeIdleDeck",
                        "[Conta ${account.id}][Sessão ${System.identityHashCode(session)}] GeckoView conectado"
                    )

                    // This is owned by SessionManager so a recreated Composable
                    // cannot trigger a second initial navigation.
                    sessionManager.loadInitialPageIfNeeded(account.id)
                }
            },
            onRelease = { view ->
                Log.d("PokeIdleDeck", "[Conta ${account.id}] GeckoView liberado")
                view.releaseSession()
            }
        )
    }
}
