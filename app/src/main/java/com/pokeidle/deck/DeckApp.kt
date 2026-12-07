package com.pokeidle.deck

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import com.pokeidle.deck.automation.RemoteScriptRepository
import com.pokeidle.deck.config.ConfigApplier
import com.pokeidle.deck.data.DeckDatabase
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.session.SessionManager
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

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
    val runtime: GeckoRuntime by lazy {
        val useAppZygote = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val settings = GeckoRuntimeSettings.Builder().apply {
            // Reuse preloaded Gecko native libraries across isolated content processes.
            // This is an A/B experiment: net memory savings depend on the workload and
            // the extra app-zygote process, so compare total PSS on the target device.
            if (useAppZygote) appZygoteProcessEnabled(true)
        }.build()
        Log.i("PokeIdleDeck", "Gecko App Zygote requested: $useAppZygote")
        GeckoRuntime.create(ctx, settings)
    }
    val scriptRepo: RemoteScriptRepository by lazy { RemoteScriptRepository(ctx) }
    val configApplier: ConfigApplier by lazy { ConfigApplier() }
    val diagnostics: PerformanceDiagnostics by lazy { PerformanceDiagnostics(ctx) }
    val sessionManager: SessionManager by lazy {
        SessionManager(runtime, configApplier, ctx, diagnostics)
    }
}
