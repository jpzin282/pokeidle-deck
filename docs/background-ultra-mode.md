# Automatic PokeIdle Ultra mode for background accounts

## Why
The PokeIdle client already implements a native Ultra mode. In the inspected client version it:
- Pauses sprite animation timers through `pausarSpritesAnimados(true)`.
- Skips the expensive `pintarEstado` UI refresh path while still applying incoming state messages.
- Keeps the WebSocket message handler and `conferirCapturasAguardando` active.
- Keeps session accounting in `tiqueSessao`.
- Stores incoming chat messages but skips painting them while Ultra is active; `voltarDoUltra()` repaints chat when the account returns.
- Skips visual-only timer functions such as sacrifice/prey UI countdown painting.

## App behavior
- The focused account is restored to its original per-account Ultra preference.
- Non-focused accounts use native Ultra only if the global app setting is enabled.
- The app records the original `cfg-ultra` preference in a namespaced localStorage marker and restores that exact value when focus returns.
- The controller waits for the PokeIdle session UI to become ready before clicking the native `cfg-ultra` control. This avoids enabling Ultra before the first state paint and its initial team-selection side effect.
- The script is restricted to `pokeidle.io` and `www.pokeidle.io`; it does not run on Google/Discord authentication pages.
- The setting can be disabled in app Settings. It defaults to enabled in this experiment.

## Known trade-offs
- Chat messages are retained by the page but are not drawn until the account is focused again.
- Visual-only timers/panels are not updated in the background.
- PokeIdle's Ultra mode also signals its Economy/scene mode to the server. This is the site's native behavior and must be validated with the user's account/automation configuration.
- This is not the same as Android Memory Saver: JavaScript and WebSockets are not intentionally paused.

## Validation required
1. Four accounts remain connected while switching focus.
2. Server-side auto actions continue on background accounts.
3. Pending captures are still processed.
4. Chat history appears after returning to a background account.
5. The focused account returns to its original Ultra preference.
6. No page reload or WebSocket reconnect is caused by the toggle.
7. Compare PSS, private dirty, GeckoMain CPU, long tasks, frames and thermal status against 0.2.0-diagnostics.
