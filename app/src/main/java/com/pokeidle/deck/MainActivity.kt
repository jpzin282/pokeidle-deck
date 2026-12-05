package com.pokeidle.deck
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pokeidle.deck.ui.DeckRoot
import com.pokeidle.deck.ui.DeckViewModel
import com.pokeidle.deck.ui.theme.PokeIdleDeckTheme
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DeckApp
        setContent {
            PokeIdleDeckTheme {
                val vm: DeckViewModel = viewModel(factory = DeckViewModel.factory(app.container))
                DeckRoot(vm = vm, sessionManager = app.container.sessionManager)
            }
        }
    }
}
