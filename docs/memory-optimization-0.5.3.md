# PokeIdle Deck 0.5.3 — four-account background retention hotfix

## Evidence from the two Redmi 10 diagnostic captures (2026-12-08)

- Device: Xiaomi 22011119UY, Android 12.
- Captures lasted about 38.5 seconds and 31.2 seconds.
- Both captures recorded Android memory-trim callbacks at levels 10 and 15. One also recorded `app_low_memory`.
- The app recorded `gecko_content_kill` for account 3 and account 1. The corresponding Android process-exit history contains Gecko sandboxed child processes with reason code 3 (`REASON_LOW_MEMORY`), including a process with about 267 MiB PSS at exit.
- Fresh PSS samples showed roughly 746–869 MiB of aggregate app-process PSS in one capture and about 615–809 MiB in the other. These are sampled process totals, not the full device memory budget.
- In 0.5.2, background GeckoSessions remained active while Memory Saver was off, but their priority was DEFAULT during lifecycle transitions. This left active background renderers less protected while Android was already reporting memory pressure.

## Change in 0.5.3

- Every GeckoSession that must keep running while Memory Saver is off now receives `GeckoSession.PRIORITY_HIGH`, including non-focused accounts.
- The focused account always receives HIGH.
- Non-focused sessions receive DEFAULT only when the user explicitly enables Memory Saver, which pauses those sessions.
- A new `session_priority_applied` diagnostic event records each priority decision and its lifecycle source.
- Account context IDs, cookies, storage isolation, GeckoRuntime configuration, GeckoView version, background ULTRA behavior and automation configuration are unchanged.

## Expected behavior and limits

GeckoView documents HIGH as a hint that a session is important and says it will keep the session state as long as possible. It is not an absolute guarantee against Android killing processes under severe device-wide memory pressure. This change intentionally prioritizes keeping all four game sessions alive over the previous foreground-only memory optimization; it may therefore retain more RAM.

## Redmi 10 validation required

1. Install 0.5.3 as an update over 0.5.2; do not uninstall the app or clear data.
2. Open all four accounts and check that each continues farming while another account is focused.
3. Switch through all four accounts, then background the app and check that the accounts keep working.
4. Capture diagnostics under the same conditions. Confirm that each active account receives `session_priority_applied priority=high`, and compare `gecko_content_kill`, Android LOW_MEMORY exits, trim callbacks, available RAM and aggregate/per-process PSS.
5. Keep this change only after the four-account behavior is confirmed on-device. CI compilation alone does not prove runtime stability.
