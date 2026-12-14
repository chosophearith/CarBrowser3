package com.khmer.carbrowser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/** Builds a WebView set up like a normal mobile browser, with ad blocking. */
object WebViewFactory {

    /** Scales the whole page (text, buttons, thumbnails) - works on sites that block pinch-zoom. */
    fun pageZoomJs(percent: Int) =
        "document.documentElement.style.zoom='$percent%';"

    /** Makes the playing video fill the screen; run again to undo. */
    const val VIDEO_FILL_JS = """
        (function () {
          var s = document.getElementById('cb-video-fill');
          if (s) { s.remove(); return 'off'; }
          s = document.createElement('style');
          s.id = 'cb-video-fill';
          s.textContent = 'video{position:fixed!important;inset:0!important;width:100vw!important;' +
            'height:100vh!important;z-index:2147483647!important;background:#000!important;' +
            'object-fit:contain!important}';
          document.head.appendChild(s);
          return 'on';
        })();
    """

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        context: Context,
        fullscreenHost: FrameLayout? = null,
        allowLocation: Boolean = false,
        zoomPercent: (() -> Int)? = null,
        onUrlChanged: (String) -> Unit = {}
    ): WebView {
        val webView = WebView(context)
        webView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            @Suppress("DEPRECATION")
            setGeolocationEnabled(allowLocation)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // Remove the "wv" WebView marker so sites (and Google login) treat us like Chrome.
            userAgentString = userAgentString
                .replace("; wv", "")
                .replace(Regex("Version/\\d+\\.\\d+ "), "")
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView, request: WebResourceRequest
            ): WebResourceResponse? =
                if (AdBlocker.isBlocked(request.url)) AdBlocker.emptyResponse() else null

            override fun shouldOverrideUrlLoading(
                view: WebView, request: WebResourceRequest
            ): Boolean {
                // Stay inside the browser: ignore "open in app" links (intent://, fb://, market://...)
                val scheme = request.url.scheme ?: return true
                return scheme != "http" && scheme != "https"
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                onUrlChanged(url)
            }

            override fun onPageFinished(view: WebView, url: String) {
                onUrlChanged(url)
                zoomPercent?.let { z -> view.evaluateJavascript(pageZoomJs(z()), null) }
                if (url.contains("youtube.com")) {
                    view.evaluateJavascript(AdBlocker.YOUTUBE_AD_SKIPPER, null)
                }
                CookieManager.getInstance().flush()
            }
        }

        // Full-screen video (YouTube's fullscreen button)
        webView.webChromeClient = object : WebChromeClient() {
            private var customView: View? = null
            private var callback: CustomViewCallback? = null

            override fun onShowCustomView(view: View, cb: CustomViewCallback) {
                val host = fullscreenHost ?: run { cb.onCustomViewHidden(); return }
                customView?.let { host.removeView(it) }
                customView = view
                callback = cb
                host.addView(
                    view, FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                host.visibility = View.VISIBLE
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String, callback: GeolocationPermissions.Callback
            ) {
                // Only the Maps view may use location (the app asks for it on the phone).
                callback.invoke(origin, allowLocation, false)
            }

            override fun onHideCustomView() {
                customView?.let { fullscreenHost?.removeView(it) }
                customView = null
                fullscreenHost?.visibility = View.GONE
                callback?.onCustomViewHidden()
                callback = null
            }
        }
        return webView
    }
}
