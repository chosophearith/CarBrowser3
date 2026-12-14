package com.khmer.carbrowser

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

/**
 * The car screen: a full-screen browser with a slim button bar on the right.
 *
 *   🎤 voice search (English / Khmer)
 *   ◀  back      ⌂  sites      ⟳  reload
 *   ⛶  video fills the screen
 *   +  bigger    −  smaller
 *
 * Android Auto shows this activity only while the car is parked and closes it
 * when you drive. For listening while driving, use Khmer Radio.
 * Extra safety: if the phone GPS says the car is moving, the page is paused and covered.
 */
class BrowserCarActivity : AppCompatActivity() {

    private var isDriving = false
    private var videoFill = false

    private lateinit var webPane: FrameLayout
    private lateinit var fullscreenHost: FrameLayout
    private lateinit var drivingOverlay: TextView
    private lateinit var sitesPanel: LinearLayout
    private lateinit var sitesList: LinearLayout
    private lateinit var zoomBadge: TextView
    private lateinit var fillButton: ImageButton
    private lateinit var webView: WebView
    private lateinit var drive: DriveDetector

    // Voice search
    private lateinit var voicePanel: LinearLayout
    private lateinit var voiceText: TextView
    private lateinit var voiceLang: TextView
    private lateinit var voice: VoiceSearch

    private val handler = Handler(Looper.getMainLooper())
    private val hideBadge = Runnable { zoomBadge.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val match = ViewGroup.LayoutParams.MATCH_PARENT

        // ---- Browser (fills the screen) ----
        webPane = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        fullscreenHost = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        webView = WebViewFactory.create(
            this, fullscreenHost,
            zoomPercent = { BrowserState.carZoom(this) }
        ) { url ->
            BrowserState.saveUrl(this, url)
            videoFill = false
            updateFillButton()
        }
        drivingOverlay = TextView(this).apply {
            setTextColor(Color.parseColor("#E6E6E6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setLineSpacing(0f, 1.3f)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            isClickable = true
            visibility = View.GONE
        }
        zoomBadge = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#CC222222"))
            }
            visibility = View.GONE
        }
        webPane.addView(webView, FrameLayout.LayoutParams(match, match))
        webPane.addView(fullscreenHost, FrameLayout.LayoutParams(match, match))
        webPane.addView(zoomBadge, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = dp(16) })
        webPane.addView(drivingOverlay, FrameLayout.LayoutParams(match, match))

        // ---- Button bar ----
        fillButton = toolButton(R.drawable.ic_fullscreen) { toggleVideoFill() }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
            addView(toolButton(R.drawable.ic_mic, filled = true) { startVoice() })
            addView(toolButton(R.drawable.ic_back) { goBack() })
            addView(toolButton(R.drawable.ic_home) { toggleSites() })
            addView(toolButton(R.drawable.ic_reload) { webView.reload() })
            addView(fillButton)
            addView(toolButton(R.drawable.ic_zoom_in) { changeZoom(+10) })
            addView(toolButton(R.drawable.ic_zoom_out) { changeZoom(-10) })
        }
        // Scrolls if the car screen is short
        val toolbar = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(LinearLayout(this@BrowserCarActivity).apply {
                gravity = Gravity.CENTER
                addView(buttons)
            })
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(webPane, LinearLayout.LayoutParams(0, match, 1f))
            addView(toolbar, LinearLayout.LayoutParams(dp(60), match))
        }

        sitesPanel = buildSitesPanel()
        voicePanel = buildVoicePanel()

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(content, FrameLayout.LayoutParams(match, match))
            addView(sitesPanel, FrameLayout.LayoutParams(dp(300), match, Gravity.END).apply {
                rightMargin = dp(60)
            })
            addView(voicePanel, FrameLayout.LayoutParams(match, match))
        }
        setContentView(root)
        hideSystemBars()

        drive = DriveDetector(this) { moving -> setDriving(moving) }
        voice = VoiceSearch(this, voiceListener)
        onBackPressedDispatcher.addCallback(this, backHandler)

        webView.loadUrl(BrowserState.lastUrl(this))
    }

    override fun onStart() {
        super.onStart()
        webView.onResume()
        drive.start()
        BrowserState.carListener = { url -> open(url) }
    }

    override fun onStop() {
        BrowserState.carListener = null
        drive.stop()
        voice.stop()
        voicePanel.visibility = View.GONE
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        BrowserState.saveUrl(this, webView.url)
        webView.destroy()
        super.onDestroy()
    }

    private val backHandler = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            when {
                voicePanel.visibility == View.VISIBLE -> closeVoice()
                sitesPanel.visibility == View.VISIBLE -> sitesPanel.visibility = View.GONE
                fullscreenHost.visibility == View.VISIBLE -> webView.webChromeClient?.onHideCustomView()
                videoFill -> toggleVideoFill()
                webView.canGoBack() -> webView.goBack()
                else -> {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        }
    }

    // ---- Browser -----------------------------------------------------------------

    private fun open(url: String) {
        BrowserState.saveUrl(this, url)
        webView.loadUrl(url)
        sitesPanel.visibility = View.GONE
    }

    private fun goBack() {
        when {
            videoFill -> toggleVideoFill()
            webView.canGoBack() -> webView.goBack()
        }
    }

    /** Bigger / smaller page, remembered for next time. */
    private fun changeZoom(delta: Int) {
        BrowserState.setCarZoom(this, BrowserState.carZoom(this) + delta)
        val z = BrowserState.carZoom(this)
        webView.evaluateJavascript(WebViewFactory.pageZoomJs(z), null)
        zoomBadge.text = getString(R.string.zoom_level, z)
        zoomBadge.visibility = View.VISIBLE
        handler.removeCallbacks(hideBadge)
        handler.postDelayed(hideBadge, 1200)
    }

    /** The playing video fills the browser area (tap again to undo). */
    private fun toggleVideoFill() {
        webView.evaluateJavascript(WebViewFactory.VIDEO_FILL_JS) { result ->
            videoFill = result?.contains("on") == true
            updateFillButton()
        }
    }

    private fun updateFillButton() {
        (fillButton.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (videoFill) "#1E9E4A" else "#262626")
        )
    }

    // ---- Sites panel -----------------------------------------------------------------

    private fun toggleSites() {
        if (sitesPanel.visibility == View.VISIBLE) {
            sitesPanel.visibility = View.GONE
        } else {
            refreshSites()
            sitesPanel.visibility = View.VISIBLE
        }
    }

    private fun buildSitesPanel(): LinearLayout {
        sitesList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F0181818"))
            visibility = View.GONE
            isClickable = true
            addView(TextView(this@BrowserCarActivity).apply {
                text = getString(R.string.sites_title)
                setTextColor(Color.parseColor("#9E9E9E"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(dp(20), dp(16), dp(20), dp(8))
            })
            addView(
                ScrollView(this@BrowserCarActivity).apply { addView(sitesList) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            )
        }
    }

    private fun refreshSites() {
        sitesList.removeAllViews()
        BrowserState.allSites(this).forEach { (name, url) ->
            sitesList.addView(TextView(this).apply {
                text = name
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                setSingleLine(true)
                setPadding(dp(20), dp(16), dp(20), dp(16))
                setOnClickListener { open(url) }
            })
        }
    }

    // ---- Voice search (English / Khmer) ------------------------------------------------

    private val voiceListener = object : VoiceSearch.Listener {
        override fun onListening() {
            voiceText.text = getString(R.string.voice_listening)
        }

        override fun onPartial(text: String) {
            voiceText.text = text
        }

        override fun onResult(text: String) {
            voiceText.text = text
            closeVoice()
            open(VoiceSearch.searchUrl(text, webView.url))
        }

        override fun onError(messageRes: Int) {
            voiceText.text = getString(messageRes)
        }
    }

    private fun startVoice() {
        if (isDriving) return
        sitesPanel.visibility = View.GONE
        voiceLang.text = VoiceSearch.label(VoiceSearch.language(this))
        voiceText.text = getString(R.string.voice_listening)
        voicePanel.visibility = View.VISIBLE
        voice.start()
    }

    private fun closeVoice() {
        voice.stop()
        voicePanel.visibility = View.GONE
    }

    private fun buildVoicePanel(): LinearLayout {
        voiceText = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }
        voiceLang = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(12), dp(28), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(2), Color.parseColor("#1E9E4A"))
            }
            // Tap to switch English <-> Khmer and listen again
            setOnClickListener {
                text = VoiceSearch.label(VoiceSearch.toggleLanguage(this@BrowserCarActivity))
                voice.start()
            }
        }
        val mic = toolButton(R.drawable.ic_mic, filled = true) { voice.start() }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(88), dp(88))
            scaleX = 1.2f
            scaleY = 1.2f
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F2101010"))
            visibility = View.GONE
            isClickable = true
            addView(mic)
            addView(voiceText, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            addView(voiceLang)
            addView(TextView(this@BrowserCarActivity).apply {
                text = getString(R.string.voice_tap_lang)
                setTextColor(Color.parseColor("#9E9E9E"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(0, dp(8), 0, dp(16))
            })
            addView(toolButton(R.drawable.ic_close) { closeVoice() })
        }
    }

    // ---- Safety ----------------------------------------------------------------------

    private fun setDriving(driving: Boolean) {
        isDriving = driving
        if (!driving) {
            drivingOverlay.visibility = View.GONE
            webView.onResume()
            return
        }
        sitesPanel.visibility = View.GONE
        closeVoice()
        if (videoFill) toggleVideoFill()
        if (fullscreenHost.visibility == View.VISIBLE) webView.webChromeClient?.onHideCustomView()
        drivingOverlay.text = getString(R.string.driving_lock)
        drivingOverlay.visibility = View.VISIBLE
        webView.evaluateJavascript(
            "document.querySelectorAll('video,audio').forEach(function(m){m.pause();});", null
        )
        webView.onPause()
    }

    // ---- Helpers -----------------------------------------------------------------------

    private fun hideSystemBars() {
        try {
            window.insetsController?.apply {
                hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } catch (_: Exception) {
        }
    }

    private fun toolButton(icon: Int, filled: Boolean = false, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(icon)
        scaleType = ImageView.ScaleType.CENTER
        elevation = if (filled) dp(4).toFloat() else 0f
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(if (filled) "#1E9E4A" else "#262626"))
        }
        layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
            topMargin = dp(4)
            bottomMargin = dp(4)
        }
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()
}
