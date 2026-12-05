package com.pokeidle.deck.config

import com.pokeidle.deck.data.AccountConfig
import org.mozilla.geckoview.GeckoSession

class ConfigApplier {

    fun apply(session: GeckoSession, config: AccountConfig) {
        val css = buildCss(config)
        injectOrRemoveCss(session, css)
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
        private val REDUCE_MOTION_CSS = "*, *::before, *::after { animation-duration: 0.001ms !important; animation-iteration-count: 1 !important; transition-duration: 0.001ms !important; scroll-behavior: auto !important; }\n"
        private val ULTRA_CSS = "*, *::before, *::after { animation: none !important; transition: none !important; box-shadow: none !important; text-shadow: none !important; filter: none !important; backdrop-filter: none !important; } video, .ad, .ads, [class*=\"banner\"], [id*=\"banner\"] { display: none !important; }\n"
    }
}
