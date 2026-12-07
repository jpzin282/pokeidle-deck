package com.pokeidle.deck

import android.app.Application
import android.content.Context
import com.pokeidle.deck.automation.RemoteScriptRepository
import com.pokeidle.deck.config.ConfigApplier
import com.pokeidle.deck.data.DeckDatabase
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.session.GeckoRuntimeFactory
import com.pokeidle.deck.session.SessionManager
import org.mozilla.geckoview.GeckoRuntime

class DeckApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized) {
            container.diagnostics.recordEvent("app_trim_memory", detail="level=$level")
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::container.isInitialized) {
            container.diagnostics.recordEvent("app_low_memory")
        }
    }
}

class AppContainer(private val ctx: Context) {
    val db: DeckDatabase by lazy { DeckDatabase.get(ctx) }
    val runtime: GeckoRuntime by lazy { GeckoRuntimeFactory.create(ctx) }
    val scriptRepo: RemoteScriptRepository by lazy { RemoteScriptRepository(ctx) }
    val configApplier: ConfigApplier by lazy { ConfigApplier() }
    val diagnostics: PerformanceDiagnostics by lazy { PerformanceDiagnostics(ctx) }
    val sessionManager: SessionManager by lazy {
        SessionManager(runtime, configApplier, ctx, diagnostics)
    }
}
