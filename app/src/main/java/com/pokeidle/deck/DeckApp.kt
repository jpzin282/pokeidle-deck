package com.pokeidle.deck

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.SystemClock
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
            // Keep Gecko's site-isolation feature explicit for the multi-account workload.
            fissionEnabled(true)

            // App Zygote preloading is a separate process-model experiment on Android 10+.
            // GeckoView documents that it takes precedence over isolatedProcessEnabled(),
            // so the effective sandbox/process model must be validated on-device.
            if (useAppZygote) appZygoteProcessEnabled(true)
        }.build()
        Log.i("PokeIdleDeck", "Gecko App Zygote requested: $useAppZygote; Fission requested: true")
        GeckoRuntime.create(ctx, settings)
    }

    /**
     * Starts Gecko before the first account is opened. The call is intentionally
     * scheduled after the native UI's first frame by MainActivity so the first
     * screen can appear before browser-engine startup work begins.
     */
    fun warmUpRuntime() {
        val startedAt = SystemClock.elapsedRealtime()
        runCatching { runtime }
            .onSuccess {
                Log.i(TAG, "Gecko runtime warm-up requested in ${SystemClock.elapsedRealtime() - startedAt} ms")
            }
            .onFailure {
                Log.e(TAG, "Gecko runtime warm-up failed; lazy initialization will retry", it)
            }
    }

    private companion object {
        const val TAG = "PokeIdleDeck"
    }
    val scriptRepo: RemoteScriptRepository by lazy { RemoteScriptRepository(ctx) }
    val configApplier: ConfigApplier by lazy { ConfigApplier() }
    val diagnostics: PerformanceDiagnostics by lazy { PerformanceDiagnostics(ctx) }
    val sessionManager: SessionManager by lazy {
        SessionManager({ runtime }, configApplier, ctx, diagnostics)
    }
}
