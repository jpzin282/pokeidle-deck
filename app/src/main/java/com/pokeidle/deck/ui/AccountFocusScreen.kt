package com.pokeidle.deck.ui

import android.os.SystemClock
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
    val session = remember(account.id) { sessionManager.getOrCreate(account.id) }
    var isLoaded by remember { mutableStateOf(false) }

    DisposableEffect(account.id) {
        Log.i(
            TAG,
            "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                "[session=${System.identityHashCode(session)}] DisposableEffect: enter"
        )
        sessionManager.activate(account.id)
        onDispose {
            Log.i(
                TAG,
                "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                    "[session=${System.identityHashCode(session)}] DisposableEffect: dispose"
            )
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
                    val viewId = System.identityHashCode(this)
                    Log.i(
                        TAG,
                        "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                            "[session=${System.identityHashCode(session)}][view=$viewId] factory: antes de setSession; isOpen=${session.isOpen()}; isLoaded=$isLoaded"
                    )
                    setSession(session)
                    Log.i(
                        TAG,
                        "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                            "[session=${System.identityHashCode(session)}][view=$viewId] factory: setSession concluído"
                    )

                    if (!isLoaded) {
                        Log.i(
                            TAG,
                            "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                                "[session=${System.identityHashCode(session)}][view=$viewId] factory: loadUri inicial"
                        )
                        session.loadUri("https://pokeidle.io/")
                        isLoaded = true
                    } else {
                        Log.i(
                            TAG,
                            "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                                "[session=${System.identityHashCode(session)}][view=$viewId] factory: loadUri ignorado; isLoaded=true"
                        )
                    }
                }
            },
            onRelease = { view ->
                val viewId = System.identityHashCode(view)
                Log.i(
                    TAG,
                    "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                        "[session=${System.identityHashCode(session)}][view=$viewId] onRelease: antes de releaseSession"
                )
                val releasedSession = view.releaseSession()
                Log.i(
                    TAG,
                    "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                        "[session=${System.identityHashCode(session)}][view=$viewId] onRelease: releaseSession concluído; sameSession=${releasedSession === session}"
                )
            }
        )
    }
}

private const val TAG = "PokeIdleDeck"
