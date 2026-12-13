package com.rollcalltrack.app.web

import java.net.URI

/**
 * Keeps Google AdSense from rendering inside the in-app WebView.
 * The app does not ship the AdSense or AdMob SDK. These rules only hide and
 * block ad hosts when a rollcalltrack.com page is embedded.
 */
object AdBlock {
    private val blockedHosts = listOf(
        "googlesyndication.com",
        "doubleclick.net",
        "googleadservices.com",
        "adservice.google.com",
        "fundingchoicesmessages.google.com",
        "googleads.g.doubleclick.net",
        "adtrafficquality.google",
        "pagead2.googlesyndication.com",
    )

    const val STYLE = """
        ins.adsbygoogle,.adsbygoogle,iframe[src*="googlesyndication"],iframe[src*="doubleclick"],
        iframe[src*="googleads"],[id^="google_ads"],[id^="div-gpt-ad"],[data-ad-client],[data-ad-slot],
        .google-auto-placed,#google_ads_iframe{display:none!important;height:0!important;max-height:0!important;
        visibility:hidden!important;pointer-events:none!important;}
    """

    val injectionJs: String = """
        (function(){
          if (window.__rctAdsHidden) return;
          window.__rctAdsHidden = true;
          var css = ${jsString(STYLE)};
          var style = document.createElement('style');
          style.setAttribute('data-rct','ads');
          style.textContent = css;
          (document.head || document.documentElement).appendChild(style);
          function sweep(){
            var nodes = document.querySelectorAll('ins.adsbygoogle,.adsbygoogle,iframe[src*="googlesyndication"],iframe[src*="doubleclick"],[data-ad-client],[data-ad-slot]');
            for (var i = 0; i < nodes.length; i++) nodes[i].remove();
            var scripts = document.querySelectorAll('script[src*="adsbygoogle"],script[src*="googlesyndication"],script[src*="doubleclick"]');
            for (var j = 0; j < scripts.length; j++) scripts[j].remove();
          }
          sweep();
          try { window.adsbygoogle = window.adsbygoogle || []; window.adsbygoogle.push = function(){}; } catch (e) {}
          try {
            var obs = new MutationObserver(function(){ sweep(); });
            obs.observe(document.documentElement || document, {childList:true, subtree:true});
          } catch (e) {}
        })();
    """.trimIndent()

    fun isAdUrl(raw: String): Boolean {
        val uri = try {
            URI(raw)
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase()?.trim('.') ?: return false
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) return true
        val path = (uri.path ?: "").lowercase()
        return "adsbygoogle" in path
    }

    fun isSiteUrl(raw: String): Boolean {
        val uri = try {
            URI(raw)
        } catch (_: Exception) {
            return false
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "rollcalltrack.com" || host.endsWith(".rollcalltrack.com")
    }

    private fun jsString(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "")
            .replace("\r", "")
        return "\"$escaped\""
    }
}
