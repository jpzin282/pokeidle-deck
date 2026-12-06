package com.pokeidle.deck.ui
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
import android.util.Log

@Composable
fun AccountFocusScreen(account: Account, config: AccountConfig?, sessionManager: SessionManager, onBack: () -> Unit) {
    val session = remember(account.id) { sessionManager.getOrCreate(account.id) }
    var isLoaded by remember { mutableStateOf(false) }
    
    LaunchedEffect(account.id, config) { config?.let { sessionManager.setConfig(account.id, it) } }
    DisposableEffect(account.id) { 
        sessionManager.activate(account.id)
        onDispose { sessionManager.suspend(account.id) } 
    }
    BackHandler(onBack = onBack)
    
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") }
            Text(account.label, style = MaterialTheme.typography.titleMedium)
        }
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
