# PokeIdle Deck Android performance benchmark matrix

## Baseline
- Build: 0.2.0-diagnostics
- GeckoView 161
- Fission default
- Android isolated content processes
- Four account contexts

## Experiment A: App Zygote
Branch: `perf/gecko-app-zygote-memory-2026-12-07`
- Fission remains enabled.
- Android isolated content processes remain enabled.
- App Zygote preloading enabled on Android 10+.

## Experiment B: shared Gecko content-process pool
Branch: `experiment/gecko-shared-process-2026-12-07`
- Fission disabled (experimental security trade-off).
- `dom.ipc.processCount=2`.
- Android isolated content processes remain enabled.
- Default anti-tracking categories enabled.

## Device test protocol
Use the same device, network, game state, account set, screen brightness, battery mode, and thermal starting condition for each run.

1. Restart the phone or allow thermal status to return to the same baseline.
2. Open all four accounts and wait until each is fully loaded and connected.
3. Keep Memory Saver disabled.
4. Run a 3–5 minute diagnostic capture while switching accounts and interacting with the focused account.
5. Repeat once without interacting, to separate background workload from UI input workload.
6. Record whether all four accounts retain WebSocket connectivity and automation behavior.

## Compare
- Aggregate PSS for every app and Gecko process (include App Zygote when testing it).
- Aggregate private dirty, available system RAM, swap, and process count.
- GeckoMain/process CPU, JS long-task count and duration.
- Frame deadlines and touch-to-app-window callback proxy.
- Thermal status and any process exits.
- Login, cookies, local storage, account separation, game UI, WebSockets, and automation.

Do not choose a winner from a single PSS value. A profile is acceptable only if memory falls without a meaningful regression in responsiveness or account functionality. FrameMetrics is an app-window proxy, not a direct Gecko compositor presentation measurement.
