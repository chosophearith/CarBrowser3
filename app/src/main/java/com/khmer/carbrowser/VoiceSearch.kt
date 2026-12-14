package com.khmer.carbrowser

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Voice search in English or Khmer, without any pop-up window
 * (so it also works on the car screen).
 */
class VoiceSearch(
    private val activity: Activity,
    private val listener: Listener
) {
    interface Listener {
        fun onListening()
        fun onPartial(text: String)
        fun onResult(text: String)
        fun onError(messageRes: Int)
    }

    private var recognizer: SpeechRecognizer? = null

    fun start() {
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            listener.onError(R.string.voice_need_mic)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            listener.onError(R.string.voice_unavailable)
            return
        }
        stop()
        val r = createRecognizer(activity)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = listener.onListening()
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                firstText(partialResults)?.let { listener.onPartial(it) }
            }

            override fun onResults(results: Bundle?) {
                val text = firstText(results)
                if (text.isNullOrBlank()) listener.onError(R.string.voice_no_match)
                else listener.onResult(text)
                stop()
            }

            override fun onError(error: Int) {
                listener.onError(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_no_match
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_SERVER -> R.string.voice_network
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.voice_language
                        else -> R.string.voice_unavailable
                    }
                )
                stop()
            }
        })

        val lang = language(activity)
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        })
    }

    fun stop() {
        recognizer?.let {
            try {
                it.cancel()
                it.destroy()
            } catch (_: Exception) {
            }
        }
        recognizer = null
    }

    private fun firstText(b: Bundle?): String? =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()

    companion object {
        const val REQUEST_MIC = 42
        const val ENGLISH = "en-US"
        const val KHMER = "km-KH"

        private const val PREFS = "browser"
        private const val KEY_LANG = "voice_lang"

        fun language(context: Context): String =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LANG, KHMER) ?: KHMER

        fun setLanguage(context: Context, lang: String) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LANG, lang).apply()
        }

        fun toggleLanguage(context: Context): String {
            val next = if (language(context) == KHMER) ENGLISH else KHMER
            setLanguage(context, next)
            return next
        }

        fun label(lang: String) = if (lang == KHMER) "ខ្មែរ" else "EN"

        /** Google's recognizer understands Khmer; use it when installed. */
        private fun createRecognizer(context: Context): SpeechRecognizer {
            val google = ComponentName(
                "com.google.android.googlequicksearchbox",
                "com.google.android.voicesearch.serviceapi.GoogleRecognitionService"
            )
            val hasGoogle = try {
                context.packageManager.getServiceInfo(google, 0); true
            } catch (_: Exception) {
                false
            }
            return if (hasGoogle) SpeechRecognizer.createSpeechRecognizer(context, google)
            else SpeechRecognizer.createSpeechRecognizer(context)
        }

        /**
         * Turns spoken words into a URL:
         * on YouTube -> YouTube search, on TikTok -> TikTok search, otherwise Google search.
         */
        fun searchUrl(spoken: String, currentUrl: String?): String {
            val q = Uri.encode(spoken)
            val host = currentUrl?.let { Uri.parse(it).host } ?: ""
            return when {
                host.contains("youtube.com") -> "https://m.youtube.com/results?search_query=$q"
                host.contains("tiktok.com") -> "https://www.tiktok.com/search?q=$q"
                host.contains("facebook.com") -> "https://m.facebook.com/search/top/?q=$q"
                else -> BrowserState.normalize(spoken)
            }
        }
    }
}
