package com.khmer.carbrowser

import android.content.Context
import android.net.Uri

/** Shared state between the phone screen and the car screen (same app process). */
object BrowserState {

    val SITES = linkedMapOf(
        "YouTube" to "https://m.youtube.com",
        "TikTok" to "https://www.tiktok.com",
        "Facebook" to "https://m.facebook.com",
        "Telegram" to "https://web.telegram.org/k/",
        "Google" to "https://www.google.com"
    )

    private const val PREFS = "browser"
    private const val KEY_URL = "last_url"
    private const val KEY_BOOKMARKS = "bookmarks"

    /** Set by the car renderer while it is showing; receives URLs sent from the phone. */
    var carListener: ((String) -> Unit)? = null
        set(value) {
            field = value
            onCarConnectionChanged?.invoke(value != null)
        }

    /** The phone screen listens to this to show "car connected". */
    var onCarConnectionChanged: ((Boolean) -> Unit)? = null

    val isCarConnected: Boolean get() = carListener != null

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastUrl(context: Context): String =
        prefs(context).getString(KEY_URL, null) ?: SITES.getValue("YouTube")

    fun saveUrl(context: Context, url: String?) {
        if (url.isNullOrBlank() || url == "about:blank") return
        prefs(context).edit().putString(KEY_URL, url).apply()
    }

    // ---- Page size on the car screen (100 = normal) ----

    private const val KEY_CAR_ZOOM = "car_zoom"

    fun carZoom(context: Context): Int = prefs(context).getInt(KEY_CAR_ZOOM, 125)

    fun setCarZoom(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_CAR_ZOOM, percent.coerceIn(75, 200)).apply()
    }

    // ---- Bookmarks saved from the phone, shown in the car's site list ----

    fun bookmarks(context: Context): List<Pair<String, String>> =
        prefs(context).getString(KEY_BOOKMARKS, "")!!
            .lines()
            .filter { it.contains('\t') }
            .map { it.substringBefore('\t') to it.substringAfter('\t') }

    fun addBookmark(context: Context, title: String, url: String) {
        val clean = title.replace('\t', ' ').replace('\n', ' ').trim().take(40)
            .ifEmpty { Uri.parse(url).host ?: url }
        val list = bookmarks(context).filter { it.second != url } + (clean to url)
        prefs(context).edit()
            .putString(KEY_BOOKMARKS, list.joinToString("\n") { "${it.first}\t${it.second}" })
            .apply()
    }

    fun removeBookmark(context: Context, url: String) {
        val list = bookmarks(context).filter { it.second != url }
        prefs(context).edit()
            .putString(KEY_BOOKMARKS, list.joinToString("\n") { "${it.first}\t${it.second}" })
            .apply()
    }

    fun clearBookmarks(context: Context) {
        prefs(context).edit().remove(KEY_BOOKMARKS).apply()
    }

    /** Built-in sites followed by the user's bookmarks. */
    fun allSites(context: Context): List<Pair<String, String>> =
        SITES.map { it.key to it.value } + bookmarks(context)

    /** Send a URL (or search words) to the car screen. Returns false if the car is not connected. */
    fun openOnCar(context: Context, input: String): Boolean {
        val url = normalize(input)
        saveUrl(context, url)
        val l = carListener ?: return false
        l(url)
        return true
    }

    /** "youtube.com" -> https://youtube.com, "khmer news" -> Google search. */
    fun normalize(input: String): String {
        val text = input.trim()
        if (text.isEmpty()) return SITES.getValue("Google")
        if (text.startsWith("http://") || text.startsWith("https://")) return text
        val looksLikeDomain = !text.contains(' ') && text.contains('.')
        return if (looksLikeDomain) "https://$text"
        else "https://www.google.com/search?q=" + Uri.encode(text)
    }
}
