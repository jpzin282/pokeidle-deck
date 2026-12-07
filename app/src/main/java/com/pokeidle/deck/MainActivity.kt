package com.pokeidle.deck

import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.Choreographer
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.ui.DeckRoot
import com.pokeidle.deck.ui.DeckViewModel
import com.pokeidle.deck.ui.theme.PokeIdleDeckTheme

class MainActivity : ComponentActivity() {
    private lateinit var diagnostics: PerformanceDiagnostics
    private lateinit var frameThread: HandlerThread
    private lateinit var frameHandler: Handler

    private val frameMetricsListener = Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
        diagnostics.recordFrame(
            totalNs = metrics.getMetric(FrameMetrics.TOTAL_DURATION),
            inputNs = metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION),
            animationNs = metrics.getMetric(FrameMetrics.ANIMATION_DURATION),
            layoutNs = metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),
            drawNs = metrics.getMetric(FrameMetrics.DRAW_DURATION),
            syncNs = metrics.getMetric(FrameMetrics.SYNC_DURATION),
            commandNs = metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION),
            swapNs = metrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION),
            gpuNs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                metrics.getMetric(FrameMetrics.GPU_DURATION)
            } else -1L,
            deadlineNs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                metrics.getMetric(FrameMetrics.DEADLINE)
            } else -1L,
            droppedReports = dropped
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DeckApp
        diagnostics = app.container.diagnostics
        frameThread = HandlerThread("PokeIdleFrameMetrics").apply { start() }
        frameHandler = Handler(frameThread.looper)

        setContent {
            PokeIdleDeckTheme {
                val vm: DeckViewModel = viewModel(factory = DeckViewModel.factory(app.container))
                DeckRoot(
                    vm = vm,
                    sessionManager = app.container.sessionManager,
                    diagnostics = diagnostics
                )
            }
        }

        // Wait through one Choreographer frame before initializing Gecko.
        // This gives Compose a chance to present the native shell first, then starts
        // the engine before the user is likely to open the first account.
        val choreographer = Choreographer.getInstance()
        choreographer.postFrameCallback {
            choreographer.postFrameCallback {
                app.container.warmUpRuntime()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        window.addOnFrameMetricsAvailableListener(frameMetricsListener, frameHandler)
    }

    override fun onStop() {
        window.removeOnFrameMetricsAvailableListener(frameMetricsListener)
        super.onStop()
    }

    override fun onDestroy() {
        if (::frameThread.isInitialized) frameThread.quitSafely()
        super.onDestroy()
    }
}
