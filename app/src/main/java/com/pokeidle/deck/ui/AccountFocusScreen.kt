package com.pokeidle.deck.ui

import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import com.pokeidle.deck.BuildConfig
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.data.AccountConfig
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.session.SessionManager
import com.pokeidle.deck.session.RestockExtensionStatus
import org.mozilla.geckoview.GeckoView

@Composable
fun AccountFocusScreen(
    account: Account,
    config: AccountConfig?,
    sessionManager: SessionManager,
    restockExtensionStatus: RestockExtensionStatus,
    diagnostics: PerformanceDiagnostics,
    onBack: () -> Unit
) {
    val session = remember(account.id) { sessionManager.getOrCreate(account.id) }
    val navigationStates by sessionManager.navigationStates.collectAsState()
    val canGoBack = navigationStates[account.id]?.canGoBack == true
    val canGoForward = navigationStates[account.id]?.canGoForward == true

    DisposableEffect(account.id) {
        if (BuildConfig.DEBUG) Log.i(
            TAG,
            "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                "[session=${System.identityHashCode(session)}] DisposableEffect: enter"
        )
        diagnostics.recordEvent("account_focus_enter", account.id)
        sessionManager.activate(account.id)
        onDispose {
            if (BuildConfig.DEBUG) Log.i(
                TAG,
                "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                    "[session=${System.identityHashCode(session)}] DisposableEffect: dispose"
            )
            diagnostics.recordEvent("account_focus_exit", account.id)
            sessionManager.suspend(account.id)
        }
    }

    LaunchedEffect(account.id, config) {
        config?.let { sessionManager.setConfig(account.id, it) }
    }

    BackHandler(onBack = {
        if (canGoBack) session.goBack() else onBack()
    })

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Voltar às contas")
            }
            Text(
                account.label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1
            )
            IconButton(
                onClick = { session.goBack() },
                enabled = canGoBack
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Voltar página")
            }
            IconButton(
                onClick = { session.goForward() },
                enabled = canGoForward
            ) {
                Icon(Icons.Default.ArrowForward, contentDescription = "Avançar página")
            }
            IconButton(onClick = { session.reload() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Recarregar página")
            }
        }

        if (restockExtensionStatus == RestockExtensionStatus.INSTALLING) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Preparando o navegador e a automação…")
                }
            }
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                GeckoView(ctx).apply {
                    val viewId = System.identityHashCode(this)
                    setOnTouchListener { _, event ->
                        diagnostics.recordTouch(account.id, event.actionMasked, event.eventTime)
                        false
                    }
                    if (BuildConfig.DEBUG) Log.i(
                        TAG,
                        "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                            "[session=${System.identityHashCode(session)}][view=$viewId] factory: antes de setSession; isOpen=${session.isOpen()}"
                    )
                    setSession(session)
                    if (BuildConfig.DEBUG) Log.i(
                        TAG,
                        "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                            "[session=${System.identityHashCode(session)}][view=$viewId] factory: setSession concluído"
                    )

                    if (sessionManager.claimInitialLoad(account.id)) {
                        if (BuildConfig.DEBUG) Log.i(
                            TAG,
                            "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                                "[session=${System.identityHashCode(session)}][view=$viewId] factory: primeira navegação após extensão pronta"
                        )
                        try {
                            session.loadUri("https://pokeidle.io/")
                        } catch (error: Exception) {
                            sessionManager.resetInitialLoad(account.id)
                            Log.e(TAG, "Falha ao iniciar navegação da conta ${account.id}", error)
                        }
                    } else if (BuildConfig.DEBUG) {
                        Log.i(
                            TAG,
                            "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                                "[session=${System.identityHashCode(session)}][view=$viewId] factory: navegação preservada; não recarregar"
                        )
                    }
                }
            },
            onRelease = { view ->
                val viewId = System.identityHashCode(view)
                if (BuildConfig.DEBUG) Log.i(
                    TAG,
                    "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                        "[session=${System.identityHashCode(session)}][view=$viewId] onRelease: antes de releaseSession"
                )
                view.setOnTouchListener(null)
                val releasedSession = view.releaseSession()
                if (BuildConfig.DEBUG) Log.i(
                    TAG,
                    "[t=${SystemClock.elapsedRealtime()}ms][account=${account.id}]" +
                        "[session=${System.identityHashCode(session)}][view=$viewId] onRelease: releaseSession concluído; sameSession=${releasedSession === session}"
                )
            }
            )
        }
    }
}

private const val TAG = "PokeIdleDeck"
