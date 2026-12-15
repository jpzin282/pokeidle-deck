# PokeIdle Deck 0.5.2 — background process priority

## Evidence from the Redmi 10 0.5.1 diagnostic capture

- Device: Xiaomi 22011119UY, Android 12, 8 CPU cores reported by the runtime, about 3.89 GB total RAM.
- Capture duration: 42.0 seconds; 38 system samples and 60 app-window frame samples.
- Eight app processes were visible: host app, four Gecko content processes, GPU, utility and crash helper.
- Aggregate process PSS reported: 1,102,657 KB (about 1,077 MiB). Private dirty: 449 MiB. Android-reported graphics memory: about 16 MiB (not a guaranteed VRAM measurement). Swap: about 839 MiB; swap is not physical RAM and must not be added to PSS.
- The four Gecko content processes reported about 174–191 MiB PSS each. Host process: about 228 MiB; GPU: about 107 MiB; utility: about 17 MiB; crash helper: about 6 MiB.
- Available system RAM fell from about 758 MiB to a low near 478 MiB. The system reported low-memory state in four of the five PSS snapshots; Android trim callbacks with levels 10 and 15 occurred during the capture.
- The five PSS snapshots reported identical per-process and aggregate values. System available RAM changed, so treat PSS as a useful but coarse snapshot; a follow-up capture should verify whether the platform is returning fresh process measurements.
- No `gecko_content_crash` or `gecko_content_kill` events occurred during the 42-second capture. The historical process-exit records predate the capture and are not evidence of a crash during it.
- 18 of 60 app-window FrameMetrics samples missed their reported deadline; the maximum was about 86.6 ms. These are host-window metrics, not Gecko compositor presentation timings. One touch-to-host-frame proxy reached 560 ms; the other recorded values were 11–28 ms. The proxy is coarse and must not be read as end-to-end touch latency.

## Change in 0.5.2

- The focused account keeps `GeckoSession.PRIORITY_HIGH`.
- Background accounts use `GeckoSession.PRIORITY_DEFAULT`, instead of all four sessions being marked HIGH.
- Background sessions remain active when Memory Saver is off. The change does not call `setActive(false)`, so it does not intentionally pause page JavaScript or WebSockets.
- Background Ultra behavior, account context IDs, cookies, storage isolation, runtime initialization and GeckoView version remain unchanged.

## Why this is a conservative first optimization

The diagnostic capture shows that all four accounts have separate Gecko content processes and that each contributes substantial retained memory. However, the available safe GeckoView control that can be changed without suspending a background session is process/session priority. This change lets the focused account receive the high-priority hint while background accounts stay active at the default priority. It is intended to reduce contention and improve foreground responsiveness under pressure; it is not claimed to directly reclaim a fixed amount of RAM.

The following higher-impact experiments are deliberately not included:
- Disabling Fission or sharing content processes: may reduce duplicated process overhead, but changes isolation and increases the blast radius of a renderer crash.
- App Zygote: previously correlated with a serious loading/session regression on this device and remains disabled.
- Setting background sessions inactive: GeckoView documents a significant memory reduction, but JavaScript is paused, which conflicts with the requirement to keep background farming and WebSockets alive.
- Enabling broad content blocking or stripping page images: could break game resources, automation or login and has not been measured on PokeIdle.

## Resolution slider

The existing `zoomPercent` option changes CSS page zoom; it is not a hardware render-resolution control and should not be represented as a RAM optimization. A true render-scale control needs a verified GeckoView/Android surface strategy. It is deferred until the priority change is measured, so the app does not ship a misleading slider that only changes page size or breaks input coordinates.

## Redmi 10 validation required

1. Install 0.5.2 as an update over 0.5.1; do not clear data or uninstall.
2. Connect all four accounts and confirm independent cookies, WebSockets and automations.
3. Switch between all accounts, then leave the app in the background and verify the sessions continue.
4. Capture diagnostics under the same conditions as 0.5.1. Compare aggregate PSS, per-process PSS, available RAM, low-memory/trim events, CPU, missed frames and process exits.
5. Keep this change only if foreground responsiveness improves or remains stable and no background session is lost. A reduction in PSS must be demonstrated by the new capture, not assumed from the priority hint.
