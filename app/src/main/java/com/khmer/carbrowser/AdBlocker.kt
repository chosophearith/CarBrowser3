package com.khmer.carbrowser

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Small Brave-style ad/tracker blocker: requests to these hosts get an empty response.
 * Add more hosts to the list if you see ads that get through.
 */
object AdBlocker {

    private val BLOCKED_HOSTS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "imasdk.googleapis.com",
        "ads.youtube.com",
        "adnxs.com",
        "adsrvr.org",
        "amazon-adsystem.com",
        "criteo.com",
        "criteo.net",
        "taboola.com",
        "outbrain.com",
        "scorecardresearch.com",
        "moatads.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "casalemedia.com",
        "an.facebook.com",
        "ads-api.tiktok.com",
        "analytics.tiktok.com",
        "mon.tiktokv.com",
        "hotjar.com",
        "mixpanel.com"
    )

    /** YouTube's video ads come from YouTube itself, so we also skip them in the page. */
    const val YOUTUBE_AD_SKIPPER = """
        (function () {
          if (window.__carBrowserAds) return;
          window.__carBrowserAds = true;
          setInterval(function () {
            try {
              var skip = document.querySelector(
                '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button');
              if (skip) skip.click();
              var adVideo = document.querySelector('.ad-showing video');
              if (adVideo && isFinite(adVideo.duration)) {
                adVideo.muted = true;
                adVideo.currentTime = adVideo.duration;
              }
              document.querySelectorAll(
                'ytm-promoted-sparkles-web-renderer, ytm-companion-ad-renderer, ad-slot-renderer'
              ).forEach(function (e) { e.remove(); });
            } catch (e) {}
          }, 500);
        })();
    """

    fun isBlocked(uri: Uri?): Boolean {
        val host = uri?.host?.lowercase() ?: return false
        return BLOCKED_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    fun emptyResponse() =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
}
