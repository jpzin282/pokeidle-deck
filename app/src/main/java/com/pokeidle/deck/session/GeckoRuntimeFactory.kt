package com.pokeidle.deck.session

import android.content.Context
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import java.io.File

/**
 * Experimental low-memory GeckoView profile.
 *
 * Fission is disabled only in this test build so same-site account sessions can use the shared
 * web-content process pool. The pool is capped at two processes. Android isolated-process
 * execution remains enabled; only site isolation is relaxed.
 *
 * This is a benchmark profile, not a production default: sharing a content process weakens
 * process-level site isolation and may increase main-thread contention between accounts.
 */
internal object GeckoRuntimeFactory {
    const val PROFILE_NAME = "gecko-shared-content-2"
    const val FISSION_ENABLED = false
    const val CONTENT_PROCESS_LIMIT = 2
    const val APP_ZYGOTE_ENABLED = false
    const val ANTI_TRACKING_PROFILE = "DEFAULT"

    fun create(context: Context): GeckoRuntime {
        val appContext = context.applicationContext
        val configFile = File(appContext.filesDir, "geckoview-performance.yaml")
        val config = """
            prefs:
              dom.ipc.processCount: $CONTENT_PROCESS_LIMIT
        """.trimIndent() + "\n"

        if (!configFile.isFile || configFile.readText() != config) {
            configFile.writeText(config)
        }

        val contentBlocking = ContentBlocking.Settings.Builder()
            .antiTracking(ContentBlocking.AntiTracking.DEFAULT)
            .build()

        val settings = GeckoRuntimeSettings.Builder()
            .fissionEnabled(FISSION_ENABLED)
            .isolatedProcessEnabled(true)
            .appZygoteProcessEnabled(APP_ZYGOTE_ENABLED)
            .contentBlocking(contentBlocking)
            .configFilePath(configFile.absolutePath)
            .build()

        return GeckoRuntime.create(appContext, settings)
    }
}
