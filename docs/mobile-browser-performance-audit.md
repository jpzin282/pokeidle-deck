# Mobile browser performance audit for PokeIdle Deck

Date: 2026-12-07

## Scope and conclusion

This is a source-based comparison of the major Android browser families, not a claim that every regional or niche browser has been exhaustively benchmarked. The objective is to identify transferable engineering ideas for four simultaneously connected PokeIdle accounts while preserving Google sign-in, per-account storage, JavaScript, WebSockets, and automations.

**Important distinction:** Chrome and Brave are full browser products. GeckoView and Android WebView are embeddable browser engines. Comparing Chrome's user experience directly with a bare embedded engine is not an engine-only comparison: Chrome also contributes a mature browser process model, renderer scheduling, compositor integration, caches, startup policy, memory management, and years of device-specific tuning.

## Browser families and observed engineering approaches

| Browser | Android engine/family | Relevant optimization approach | What is transferable |
|---|---|---|---|
| Google Chrome | Chromium: Blink + V8 | Multi-process browser/renderer architecture, GPU-accelerated rendering, V8, canvas acceleration, CSS transforms/transitions, requestAnimationFrame; Android process isolation is adaptive rather than desktop-style site-per-process on every page | Keep input/compositing responsive, use compositor-friendly visual updates, measure renderer work separately, warm startup deliberately |
| Brave | Chromium | Native Shields blocks third-party ads/trackers before requests and scripts run; vendor's Android benchmark attributes lower CPU, network and energy use to this | Selective request blocking can reduce work before it reaches the page; use allowlists and regression tests, not blanket blocking |
| Microsoft Edge | Chromium | Desktop Sleeping Tabs freeze background timers and can discard page state; Microsoft's current policy documentation says this policy is not supported on Android | Freeze/discard is useful for ordinary tabs but cannot be copied to accounts whose WebSocket and automation must remain live |
| Samsung Internet | Chromium/Blink family | Content blockers and anti-tracking controls | Selectively block known third-party tracking resources; preserve identity, game and payment/auth domains |
| Opera | Chromium family | Built-in ad blocker removes requests/scripts that consume network and CPU | Native request filtering can be lighter than injecting an extension into every page |
| Vivaldi | Chromium family | Built-in tracker/ad blocker with selectable levels from light to aggressive | Start with a conservative ruleset and measure compatibility |
| Firefox for Android | GeckoView + Android Components (Fenix) | Same core GeckoView engine family used by this app, integrated into a complete browser product with tab coordination, browser lifecycle and telemetry/performance infrastructure | Compare our embedder's session lifecycle, runtime configuration, threading, startup and content-blocking settings against Mozilla's browser integration |
| DuckDuckGo Privacy Browser | Android WebView-based | Relies on system WebView and adds tracking protection | WebView is not automatically lighter than a full browser; correct WebView lifecycle and destruction matter |
| Kiwi Browser | Chromium fork | Extension support on Android; maintenance/release activity has been irregular and should not be used as the benchmark baseline without verifying the exact build | Useful as an extension compatibility reference, not as a performance target |
| Tor Browser for Android | Gecko-based privacy browser | Strong privacy/isolation defaults and network protections | Security-first settings are not necessarily the fastest configuration for a persistent game client |
| iOS browsers (Safari, Chrome, Brave, Firefox, etc.) | WebKit engine constraint on iOS | Browser shells and privacy features differ, but the engine family is constrained by the platform | Not directly applicable to this Android target |

### What Chrome does that matters

Chrome for Android is not simply a WebView with a different icon. Its documented Android implementation includes:
- V8 JavaScript engine optimized for mobile.
- GPU-accelerated rendering.
- Canvas acceleration.
- Smooth CSS transforms and transitions.
- requestAnimationFrame for coordinated animation.
- A browser/renderer architecture with scheduling and process management.

Chromium's Android process model is adaptive. On Android devices with at least 2 GB RAM it uses partial site isolation for selected sensitive sites, including sites where users log in or complete OAuth. It does not blindly create one isolated process for every page. Chromium also documents spare renderer processes to reduce navigation startup latency. This matters for first-open responsiveness, but keeping spare processes has a memory cost and should not be copied blindly to a 4 GB device.

### What Brave contributes

Brave's main differentiator for performance is not a different JavaScript engine: it is Chromium plus native ad/tracker blocking. Its July 2025 Android benchmark on a Pixel 6a (6 GB RAM, Android 13) reported, versus the tested browsers, average reductions of 9% CPU, 4% battery and 14% bandwidth, and 21% faster page loads. Its own results also reported Brave memory 4.6% higher than Chrome because the blocker has a memory cost, while lower than the other tested browsers. These are vendor-run results on a different device and workload; they are not a prediction for Redmi 10 or PokeIdle.

The lesson is to remove unnecessary third-party work early, but to account for the memory cost of the filtering engine itself. Brave's January 2026 engineering post gives a deeper example: it moved its default filter data into FlatBuffers/zero-copy structures, reporting a 75% reduction in the ad-block engine's own memory use (about 45 MB), plus fewer allocations and faster matching. The transferable lesson is not simply 'add a blocker'; it is to integrate request filtering close to the network layer, use compact immutable rule storage, share rule data, and measure the blocker overhead. A JavaScript content script injected into every tab would not have the same architecture or overhead.

## Why Android WebView is not automatically the Chrome solution

Android's current memory guidance describes WebView as a Chromium engine embedded in the app:
- The app process contains the WebView browser-side code and integrates GPU rendering with Android HWUI.
- Unlike Chrome, WebView does not have a separate GPU process.
- Most apps get one renderer process shared by their WebViews, unlike Chrome's more flexible renderer allocation.
- Renderer memory is separate from the app process and must be included in measurements.
- Multiple WebViews do not imply multiple independent Chrome-like browser processes.

AndroidX WebKit's `Profile` API (available from 1.9.0) allows multiple independent WebView browsing profiles, each with its own data. This is promising for cookie/local-storage separation, but it does not turn WebView into full Chrome's process architecture.

For four busy PokeIdle pages, one shared renderer could reduce duplicated process overhead but also put four JavaScript workloads on a shared renderer main thread. It may worsen input lag. It must be benchmarked; it is not a safe assumed replacement.

### Google authentication constraint

Google blocks OAuth authorization in embedded WebViews. The documented compliant path is an external user-agent, normally the user's browser or a Custom Tab, with an OAuth redirect back to the app. A WebView prototype must not attempt to enter Google credentials inside the embedded WebView.

A further architectural issue is that Chrome Custom Tabs and Android WebView do not share the same cookie jar as a normal browser profile. Therefore, an external Google login does not automatically place the resulting PokeIdle website session into a separate embedded WebView profile. Before any Chromium migration, we must verify whether PokeIdle supports an external OAuth callback/deep-link flow that can establish the website session in the embedded profile without copying browser cookies or weakening security.

## Why Firefox can be faster than our GeckoView embedder

Firefox for Android uses GeckoView too. Therefore, if Firefox handles a single PokeIdle page more smoothly than our app, that is evidence that the engine alone is not the complete explanation.

The Mozilla GeckoView architecture documentation describes:
- GeckoView as a minimal embedder library, not a complete browser UI.
- The embedder owns app-level behavior and lifecycle integration.
- Runtime, session and view are separate concepts.
- A GeckoSession's active state and its association with GeckoView affect whether it can receive events and fire timers.
- GeckoView has its own main thread; calls crossing the Android UI thread and Gecko thread can introduce bridge overhead.
- SurfaceView is the default rendering path; TextureView uses triple buffering and more memory.

Mozilla's Android performance notes also warn that remote debugging can seriously degrade performance. Diagnostic captures must therefore distinguish normal runtime performance from profiling overhead.

This points to several app-side areas worth testing: session/view association, thread crossings, repeated script injections, runtime startup, profiler overhead and memory-pressure response. Mozilla's Fenix startup overview shows GeckoEngine warm-up as part of browser initialization, with Gecko and GPU thread work continuing afterward; this supports testing an early warm-up but does not prove it reduces total startup time in our app. GeckoView's architecture documentation also explains that some content-originated navigation callbacks synchronously wait for the Android UI thread, so a busy host UI thread can add delay before Gecko continues navigation.

## Changes already prepared for controlled tests

Existing experimental PRs remain separate:
- PR #4: Gecko App Zygote. Tests whether preloaded native libraries reduce aggregate memory across isolated Gecko content processes. The extra zygote process may offset savings.
- PR #5: Fission disabled and content-process pool limited to two. Tests process-count overhead but carries a security-isolation trade-off and may increase main-thread contention.
- PR #6: Native PokeIdle Ultra mode on background accounts. Reduces visual work while leaving the WebSocket/state-processing path intended to continue. Server-side economy behavior and automation compatibility must be validated.

Do not combine these three experiments and then infer which one helped. Each needs its own build and run.

## Changes in this branch

1. **Idempotent account configuration:** repeated delivery of the same AccountConfig is skipped. This removes duplicate CSS/config application during focus changes and settings persistence.
2. **Idempotent background Ultra requests:** the app remembers the last requested background Ultra state per session and avoids injecting the same JavaScript repeatedly on every account switch. The state is invalidated on page navigation/session replacement so a new document can receive the request.
3. **Post-first-frame Gecko warm-up:** MainActivity schedules GeckoRuntime creation after the first native UI frame. SessionManager now receives a runtime provider instead of eagerly evaluating the runtime during ViewModel construction, so the warm-up can actually happen after the first Compose frame. This should move cold engine startup before the first account tap without putting it inside Application.onCreate or the initial composition. It shifts work earlier and can increase RAM sooner; it is a startup-latency experiment, not a memory optimization.
4. **Isolated build identity:** this branch uses version 0.4.0-browser-performance and a distinct application ID suffix so it can be installed beside previous test builds without overwriting their data.
5. **Research and benchmark plan:** this document records the architecture comparison and test constraints.

These changes reduce redundant host-to-Gecko work. They do not claim to reduce the page's retained JavaScript heap or prove a memory improvement.

## Benchmark protocol

Use the same Redmi 10, Android version, network, brightness, battery mode, PokeIdle state and account set. Let thermal status return to the same starting level between runs.

### Separate engine cost from four-session cost

Run two distinct workloads before comparing architectures:

- **Single-account workload:** only one account/session exists in PokeIdle Deck. Compare that same account and game state in Deck, Chrome, Brave and (if useful) Firefox. This isolates engine/embedder differences from the cost of the other three pages.
- **Four-account workload:** all four accounts are loaded and connected in Deck. Compare only against browser workflows that actually maintain the same four independent authenticated sessions; a single Chrome tab is not an equivalent workload. Record the foreground account's responsiveness while the other three remain connected.

For each browser, distinguish cold start from warm start. Reuse comparable logged-in website state where possible, but do not copy cookies between browser profiles or weaken authentication. A browser comparison is only valid if the same game state, map/area, party state and server activity are present.

For each build:
1. Force-stop the previous test app and start from a comparable cold state.
2. Measure app process start, first native frame, Gecko warm-up request duration, first page start, first contentful paint and first composite. The warm-up call returning is not necessarily the same as the Gecko engine becoming fully ready.
3. Authenticate using the existing supported Google flow. Never change or bypass OAuth for a benchmark.
4. Load all four accounts, confirm independent cookies/local storage, and wait until all four WebSockets are connected.
5. Capture 3–5 minutes with Memory Saver disabled; repeat without touching the UI.
6. Run a separate 3–5 minute interaction capture while switching accounts and interacting with the focused account.
7. Repeat each profile at least three times and alternate test order to reduce thermal/order bias.

Record:
- Aggregate PSS, private dirty, anonymous RSS where available, swap/zRAM, available RAM and process count.
- Gecko/renderer process CPU and per-thread CPU.
- JavaScript long tasks, event delay, GC pauses and retained JS heap.
- Frame deadlines, compositor/GPU timing and touch-to-present latency if the engine exposes it.
- Cold start to first content, warm start to first content, navigation time.
- Thermal state and process exits.
- Four WebSocket states, reconnect count, account isolation, OAuth, automations and extension compatibility.

Do not compare only the host app process. Include every renderer/content process and any app-zygote process. Do not add PSS and swap together and call it physical RAM. Treat the existing app-window FrameMetrics touch callback as a proxy, not end-to-end input latency.

## Decision gates

- **Gecko App Zygote:** keep only if aggregate PSS falls reproducibly without increased startup latency, extra RAM pressure or lost sessions.
- **Shared Gecko content pool:** keep only if PSS and responsiveness both improve and security implications are accepted; otherwise reject.
- **Background Ultra:** keep only if all four WebSockets, server-side automations and captures continue and switching accounts restores the user's original visual preference.
- **WebView/Chromium:** do not replace production GeckoView until a prototype proves four isolated profiles, Google OAuth handoff, persistent website sessions, WebSocket background behavior, automation and superior interaction latency on the actual device.
- **Native background agents:** pursue only after the PokeIdle WebSocket protocol and all required server/client automation messages are fully mapped and tested.

## Source references

- Chrome for Android performance overview: https://developer.chrome.com/docs/android/overview
- Chromium multi-process architecture: https://www.chromium.org/developers/design-documents/multi-process-architecture/
- Chromium process model and Android partial site isolation: https://chromium.googlesource.com/chromium/src/+/main/docs/process_model_and_site_isolation.md
- Chromium RenderingNG architecture: https://developer.chrome.com/docs/chromium/renderingng-architecture
- Android WebView memory architecture: https://developer.android.com/topic/performance/memory/guide/webview-memory
- Android WebView memory management: https://developer.android.com/develop/ui/views/layout/webapps/manage-webview-memory
- AndroidX WebView Profile API: https://developer.android.com/reference/androidx/webkit/Profile
- Android WebView startup optimization: https://developer.android.com/develop/ui/views/layout/webapps/optimize-webview-startup
- Brave Android performance benchmark (vendor-run, Pixel 6a): https://brave.com/blog/brave-android-one-eight-zero-plus-performance/
- Brave Shields: https://brave.com/shields/
- Brave adblock engine memory optimization (FlatBuffers, zero-copy rules): https://brave.com/privacy-updates/36-adblock-memory-reduction/
- Opera built-in ad blocker: https://www.opera.com/features/ad-blocker
- Vivaldi Android tracker/ad blocker: https://help.vivaldi.com/android/android-privacy/android-tracker-and-ad-blocker/
- Microsoft Edge Sleeping Tabs: https://support.microsoft.com/en-us/edge/learn-about-performance-features-in-microsoft-edge
- Firefox for Android (Fenix): https://firefox-source-docs.mozilla.org/mobile/android/fenix/Home.html
- GeckoView architecture and UI-thread bridging: https://firefox-source-docs.mozilla.org/mobile/android/geckoview/contributor/geckoview-architecture.html
- Fenix startup performance and Gecko warm-up: https://firefox-source-docs.mozilla.org/mobile/android/fenix/startup-performance.html
- Mozilla Android performance notes: https://wiki.mozilla.org/Performance/Android
- Google embedded WebView OAuth policy: https://developers.googleblog.com/upcoming-security-changes-to-googles-oauth-20-authorization-endpoint-in-embedded-webviews/
- OAuth 2.0 for Native Apps (RFC 8252): https://www.rfc-editor.org/rfc/rfc8252
