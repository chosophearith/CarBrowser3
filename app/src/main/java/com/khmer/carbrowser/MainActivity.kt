package com.khmer.carbrowser

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Phone screen (Material 3, minimal).
 *
 *  Header  : app name + car connection status, voice language (ខ្មែរ / EN)
 *  Search  : type a URL or words, or tap 🎤 (English / Khmer) -> opens here AND on the car
 *  Chips   : quick sites + saved pages (long-press a saved page to remove it)
 *  Preview : the page (log in to Facebook / Telegram here)
 *  Bottom  : Back · Reload · Save · Send to car
 */
class MainActivity : AppCompatActivity() {

    private lateinit var root: View
    private lateinit var urlInput: TextInputEditText
    private lateinit var carStatus: TextView
    private lateinit var chips: ChipGroup
    private lateinit var fullscreen: FrameLayout
    private lateinit var webView: WebView
    private lateinit var voice: VoiceSearch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        root = findViewById(R.id.root)
        urlInput = findViewById(R.id.url_input)
        carStatus = findViewById(R.id.car_status)
        chips = findViewById(R.id.chips)
        fullscreen = findViewById(R.id.fullscreen_host)

        webView = WebViewFactory.create(this, fullscreen) { url ->
            if (!urlInput.hasFocus()) urlInput.setText(url)
        }
        findViewById<FrameLayout>(R.id.web_container).addView(webView)

        // Search / URL: Enter opens the page here and on the car
        urlInput.setOnEditorActionListener { _, actionId, event ->
            val enter = actionId == EditorInfo.IME_ACTION_GO ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (enter) open(urlInput.text.toString())
            enter
        }

        // Voice search: tap 🎤 in the search box; EN/ខ្មែរ button switches language
        voice = VoiceSearch(this, object : VoiceSearch.Listener {
            override fun onListening() {
                urlInput.setText("")
                urlInput.hint = getString(R.string.voice_listening)
            }
            override fun onPartial(text: String) = urlInput.setText(text)
            override fun onResult(text: String) {
                urlInput.hint = getString(R.string.url_hint)
                urlInput.setText(text)
                open(VoiceSearch.searchUrl(text, webView.url))
            }
            override fun onError(messageRes: Int) {
                urlInput.hint = getString(R.string.url_hint)
                snack(getString(messageRes))
            }
        })
        findViewById<TextInputLayout>(R.id.url_layout).setStartIconOnClickListener {
            hideKeyboard()
            voice.start()
        }
        findViewById<Button>(R.id.btn_lang).apply {
            text = VoiceSearch.label(VoiceSearch.language(this@MainActivity))
            setOnClickListener {
                text = VoiceSearch.label(VoiceSearch.toggleLanguage(this@MainActivity))
            }
        }

        // Bottom bar
        findViewById<Button>(R.id.btn_back).setOnClickListener { if (webView.canGoBack()) webView.goBack() }
        findViewById<Button>(R.id.btn_reload).setOnClickListener { webView.reload() }
        findViewById<Button>(R.id.btn_bookmark).setOnClickListener { saveCurrentPage() }
        findViewById<Button>(R.id.btn_car).setOnClickListener { sendCurrentToCar() }

        buildChips()

        // Back: leave full-screen video, then go back in the page, then close
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    fullscreen.visibility == View.VISIBLE -> webView.webChromeClient?.onHideCustomView()
                    webView.canGoBack() -> webView.goBack()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        // Location (driving check), microphone (voice search), notifications (Khmer Radio controls)
        val wanted = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.RECORD_AUDIO
        )
        if (android.os.Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)

        val last = BrowserState.lastUrl(this)
        urlInput.setText(last)
        webView.loadUrl(last)
    }

    // ---- Actions -------------------------------------------------------------

    /** Open a URL or search words here, and on the car if it is connected. */
    private fun open(input: String) {
        hideKeyboard()
        val url = BrowserState.normalize(input)
        webView.loadUrl(url)
        if (BrowserState.openOnCar(this, url)) snack(getString(R.string.sent_to_car))
    }

    private fun sendCurrentToCar() {
        val url = webView.url ?: BrowserState.normalize(urlInput.text.toString())
        if (BrowserState.openOnCar(this, url)) snack(getString(R.string.sent_to_car))
        else snack(getString(R.string.not_connected_hint))
    }

    private fun saveCurrentPage() {
        val url = webView.url ?: return
        if (url == "about:blank") return
        BrowserState.addBookmark(this, webView.title ?: "", url)
        buildChips()
        snack(getString(R.string.saved))
    }

    // ---- Chips ---------------------------------------------------------------

    private fun buildChips() {
        chips.removeAllViews()
        BrowserState.SITES.forEach { (name, url) -> chips.addView(chip(name, url, saved = false)) }
        BrowserState.bookmarks(this).forEach { (name, url) -> chips.addView(chip(name, url, saved = true)) }
    }

    private fun chip(name: String, url: String, saved: Boolean) = Chip(this).apply {
        text = name.take(24)
        isCheckable = false
        if (saved) {
            chipIcon = ContextCompat.getDrawable(context, R.drawable.ic_star)
            chipIconTint = textColors
            isChipIconVisible = true
            setOnLongClickListener {
                BrowserState.removeBookmark(context, url)
                buildChips()
                Snackbar.make(root, getString(R.string.removed), Snackbar.LENGTH_LONG)
                    .setAction(R.string.undo) {
                        BrowserState.addBookmark(context, name, url)
                        buildChips()
                    }
                    .show()
                true
            }
        }
        setOnClickListener {
            urlInput.setText(url)
            open(url)
        }
    }

    // ---- Car connection status ------------------------------------------------

    private fun showCarStatus(connected: Boolean) {
        carStatus.text = getString(if (connected) R.string.car_connected else R.string.car_disconnected)
        carStatus.setTextColor(
            ContextCompat.getColor(this, if (connected) R.color.status_on else R.color.status_off)
        )
        carStatus.text = (if (connected) "● " else "○ ") + carStatus.text
    }

    // ---- Helpers ---------------------------------------------------------------

    private fun snack(message: String) {
        Snackbar.make(root, message, Snackbar.LENGTH_SHORT).show()
    }

    private fun hideKeyboard() {
        urlInput.clearFocus()
        getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(urlInput.windowToken, 0)
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        BrowserState.onCarConnectionChanged = { connected -> runOnUiThread { showCarStatus(connected) } }
        showCarStatus(BrowserState.isCarConnected)
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
        BrowserState.onCarConnectionChanged = null
    }

    override fun onDestroy() {
        voice.stop()
        webView.destroy()
        super.onDestroy()
    }
}
