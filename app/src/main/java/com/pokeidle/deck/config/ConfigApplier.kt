package com.pokeidle.deck.config

import com.pokeidle.deck.data.AccountConfig
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession

class ConfigApplier {

    fun apply(session: GeckoSession, config: AccountConfig) {
        val css = buildCss(config)
        injectOrRemoveCss(session, css)
        injectRestockConfig(session, config)
    }

    /**
     * Sends account-scoped restock preferences to the built-in MAIN-world content script.
     * GeckoSession context IDs isolate localStorage between Deck accounts.
     */
    private fun injectRestockConfig(session: GeckoSession, config: AccountConfig) {
        val payload = JSONObject()
            .put("enabled", config.restockEnabled)
            .put(
                "balls",
                JSONObject()
                    .put("enabled", config.restockBalls)
                    .put("min", config.minBallStock.coerceIn(0, 100000))
                    .put("qty", config.buyBallQty.coerceIn(1, 100000))
            )
            .put(
                "potions",
                JSONObject()
                    .put("enabled", config.restockPotions)
                    .put("min", config.minPotionStock.coerceIn(0, 100000))
                    .put("qty", config.buyPotionQty.coerceIn(1, 100000))
            )
            .put(
                "revives",
                JSONObject()
                    .put("enabled", config.restockRevives)
                    .put("min", config.minReviveStock.coerceIn(0, 100000))
                    .put("qty", config.buyReviveQty.coerceIn(1, 100000))
            )
            .put("goldReserve", config.minGold.coerceAtLeast(0))

        val script = """
            (function() {
              try {
                if (location.hostname !== 'pokeidle.io' && location.hostname !== 'www.pokeidle.io') return false;
                var config = $payload;
                localStorage.setItem('__pideck_restock_config_v1', JSON.stringify(config));
                window.postMessage({ __pideckRestockConfig: 1, config: config }, '*');
                return true;
              } catch (_) {
                return false;
              }
            })();
        """.trimIndent().replace("\n", " ")
        session.loadUri("javascript:$script")
    }

    /**
     * Uses PokeIdle's own Ultra mode only while an account is in the background.
     * The page stores whether the app changed the preference so the user's original
     * per-account choice is restored when the account returns to the foreground.
     */
    fun setBackgroundUltra(session: GeckoSession, enabled: Boolean) {
        val script = (if (enabled) BACKGROUND_ULTRA_ENABLE_JS else BACKGROUND_ULTRA_RESTORE_JS)
            .trimIndent()
            .replace("\n", " ")
        session.loadUri("javascript:$script")
    }

    private fun buildCss(config: AccountConfig): String {
        val sb = StringBuilder()
        if (config.ultraMode) sb.append(ULTRA_CSS) else if (config.reduceAnimations) sb.append(REDUCE_MOTION_CSS)
        val z = config.zoomPercent.coerceIn(50, 200)
        if (z != 100) sb.append("html { zoom: ").append(z / 100.0).append(" !important; }\n")
        return sb.toString()
    }

    private fun injectOrRemoveCss(session: GeckoSession, css: String) {
        val js = if (css.isBlank()) {
            "(function(){var el=document.getElementById('__deck_style__');if(el){el.remove();}return true;})();"
        } else {
            "(function(){var id='__deck_style__';var el=document.getElementById(id);if(!el){el=document.createElement('style');el.id=id;(document.head||document.documentElement).appendChild(el);}el.textContent=${jsString(css)};return true;})();"
        }
        session.loadUri("javascript:$js")
    }

    private fun jsString(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "").replace("\n", "\\n") + "\""

    companion object {
        private const val BACKGROUND_ULTRA_ENABLE_JS = """
            (function(){
              try {
                if (location.hostname !== 'pokeidle.io' && location.hostname !== 'www.pokeidle.io') return;
                var pref = 'cfg-ultra';
                var marker = '__pokeidle_deck_auto_ultra_v1';
                var state = null;
                try { state = JSON.parse(localStorage.getItem(marker) || 'null'); } catch (_) {}
                var current = localStorage.getItem(pref) === '1';
                var report = function(status) {
                  var oldTitle = document.title;
                  var nextTitle = '__PIDECK_BG_ULTRA__:' + status;
                  document.title = nextTitle;
                  setTimeout(function() {
                    if (document.title === nextTitle) document.title = oldTitle;
                  }, 350);
                };

                if (!state) {
                  state = {
                    original: localStorage.getItem(pref),
                    changed: !current,
                    token: String(Date.now()) + ':' + Math.random().toString(36).slice(2),
                    pending: false
                  };
                }
                if (!state.changed || current) {
                  localStorage.setItem(marker, JSON.stringify(state));
                  report(current ? 'already-on' : 'unchanged');
                  return;
                }
                if (state.pending) return;

                state.pending = true;
                if (!state.token) state.token = String(Date.now()) + ':' + Math.random().toString(36).slice(2);
                var token = state.token;
                localStorage.setItem(marker, JSON.stringify(state));

                var tries = 0;
                var openedSettings = false;
                var activate = function() {
                  var latest = null;
                  try { latest = JSON.parse(localStorage.getItem(marker) || 'null'); } catch (_) {}
                  if (!latest || latest.token !== token || !latest.changed) return;
                  if (localStorage.getItem(pref) === '1') {
                    latest.pending = false;
                    localStorage.setItem(marker, JSON.stringify(latest));
                    report('already-on');
                    return;
                  }

                  var scene = document.getElementById('cena-sessao');
                  var onboarding = document.getElementById('onboarding');
                  var starter = document.getElementById('starter');
                  var ready = !!scene && !scene.classList.contains('hidden') &&
                    (!onboarding || onboarding.classList.contains('hidden')) &&
                    (!starter || starter.classList.contains('hidden'));
                  if (!ready) {
                    if (tries++ < 300) { setTimeout(activate, 100); return; }
                    latest.pending = false;
                    localStorage.setItem(marker, JSON.stringify(latest));
                    report('not-ready');
                    return;
                  }

                  var control = document.getElementById('cfg-ultra');
                  if (!control && !openedSettings) {
                    var opener = document.getElementById('btn-config');
                    if (opener) {
                      opener.click();
                      openedSettings = true;
                    }
                  }
                  if (!control) {
                    if (tries++ < 100) { setTimeout(activate, 50); return; }
                    latest.pending = false;
                    localStorage.setItem(marker, JSON.stringify(latest));
                    report('control-not-found');
                    return;
                  }

                  if (localStorage.getItem(pref) !== '1') control.click();
                  setTimeout(function() {
                    var currentState = null;
                    try { currentState = JSON.parse(localStorage.getItem(marker) || 'null'); } catch (_) {}
                    if (!currentState || currentState.token !== token) return;
                    currentState.pending = false;
                    var enabled = localStorage.getItem(pref) === '1' &&
                      !!document.getElementById('ultra-sair');
                    if (!enabled) {
                      if (currentState.original === null) localStorage.removeItem(pref);
                      else localStorage.setItem(pref, currentState.original);
                      localStorage.removeItem(marker);
                      report('not-ready');
                    } else {
                      localStorage.setItem(marker, JSON.stringify(currentState));
                      report('enabled');
                    }
                  }, 120);
                };
                activate();
              } catch (error) {
                document.title = '__PIDECK_BG_ULTRA__:error';
              }
            })();
        """

        private const val BACKGROUND_ULTRA_RESTORE_JS = """
            (function(){
              try {
                if (location.hostname !== 'pokeidle.io' && location.hostname !== 'www.pokeidle.io') return;
                var pref = 'cfg-ultra';
                var marker = '__pokeidle_deck_auto_ultra_v1';
                var state = null;
                try { state = JSON.parse(localStorage.getItem(marker) || 'null'); } catch (_) {}
                if (!state) return;

                if (state.changed && localStorage.getItem(pref) === '1') {
                  var exit = document.getElementById('ultra-sair');
                  if (exit) {
                    exit.click();
                  }
                  if (state.original === null) localStorage.removeItem(pref);
                  else localStorage.setItem(pref, state.original);
                }
                localStorage.removeItem(marker);

                var oldTitle = document.title;
                var nextTitle = '__PIDECK_BG_ULTRA__:restored';
                document.title = nextTitle;
                setTimeout(function() {
                  if (document.title === nextTitle) document.title = oldTitle;
                }, 350);
              } catch (error) {
                document.title = '__PIDECK_BG_ULTRA__:restore-error';
              }
            })();
        """

        private val REDUCE_MOTION_CSS = "*, *::before, *::after { animation-duration: 0.001ms !important; animation-iteration-count: 1 !important; transition-duration: 0.001ms !important; scroll-behavior: auto !important; }\n"
        private val ULTRA_CSS = "*, *::before, *::after { animation: none !important; transition: none !important; box-shadow: none !important; text-shadow: none !important; filter: none !important; backdrop-filter: none !important; } video, .ad, .ads, [class*=\\\"banner\\\"], [id*=\\\"banner\\\"] { display: none !important; }\\n"
    }
}
