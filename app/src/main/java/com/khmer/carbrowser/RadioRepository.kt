package com.khmer.carbrowser

import android.content.Context
import android.net.Uri
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** One internet radio station from the Radio Browser directory (radio-browser.info). */
data class Station(
    val id: String,
    val name: String,
    val url: String,
    val favicon: String,
    val tags: String,
    val country: String,
    val bitrate: Int
) {
    fun toJson(): JSONObject = JSONObject()
        .put("stationuuid", id).put("name", name).put("url_resolved", url)
        .put("favicon", favicon).put("tags", tags).put("country", country).put("bitrate", bitrate)

    /** Second line shown under the name, e.g. "news, khmer · 128 kbps". */
    val subtitle: String
        get() = listOf(
            tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(", "),
            if (bitrate > 0) "$bitrate kbps" else ""
        ).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { country }

    companion object {
        fun fromJson(o: JSONObject): Station? {
            val url = o.optString("url_resolved").ifEmpty { o.optString("url") }
            val id = o.optString("stationuuid")
            if (url.isEmpty() || id.isEmpty()) return null
            return Station(
                id = id,
                name = o.optString("name").trim().ifEmpty { "Radio" },
                url = url,
                favicon = o.optString("favicon"),
                tags = o.optString("tags"),
                country = o.optString("country"),
                bitrate = o.optInt("bitrate")
            )
        }
    }
}

/**
 * Loads stations from the free Radio Browser API and keeps a copy on the phone,
 * so the lists still show when the internet is slow.
 */
object RadioRepository {

    private const val TAG = "RadioRepository"
    private const val PREFS = "radio"
    private const val KEY_RECENT = "recent"
    private const val MAX_RECENT = 15

    private val servers = listOf("de1", "nl1", "at1", "fi1").map { "https://$it.api.radio-browser.info" }
    private val known = ConcurrentHashMap<String, Station>()

    private const val COMMON = "hidebroken=true&order=clickcount&reverse=true"

    /** Cambodian stations + Khmer-language stations, most popular first. */
    fun khmer(context: Context): List<Station> = cached(context, "khmer") {
        (fetch("/json/stations/search?countrycode=KH&$COMMON&limit=100") +
            fetch("/json/stations/search?language=khmer&$COMMON&limit=50"))
            .distinctBy { it.id }
    }

    /** Most popular stations in the world. */
    fun world(context: Context): List<Station> = cached(context, "world") {
        fetch("/json/stations/search?$COMMON&limit=60")
    }

    fun search(query: String): List<Station> =
        fetch("/json/stations/search?name=${Uri.encode(query)}&$COMMON&limit=40")

    fun recent(context: Context): List<Station> =
        parse(prefs(context).getString(KEY_RECENT, "[]") ?: "[]")

    fun addRecent(context: Context, station: Station) {
        val list = listOf(station) + recent(context).filter { it.id != station.id }
        val arr = JSONArray()
        list.take(MAX_RECENT).forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_RECENT, arr.toString()).apply()
    }

    /** Finds a station we have already loaded (or played before). */
    fun byId(context: Context, id: String): Station? =
        known[id] ?: recent(context).firstOrNull { it.id == id }

    // ---- internals ----------------------------------------------------------------

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun cached(context: Context, key: String, load: () -> List<Station>): List<Station> {
        val fresh = load()
        if (fresh.isNotEmpty()) {
            val arr = JSONArray()
            fresh.forEach { arr.put(it.toJson()) }
            prefs(context).edit().putString("list_$key", arr.toString()).apply()
            return fresh
        }
        return parse(prefs(context).getString("list_$key", "[]") ?: "[]")
    }

    private fun fetch(path: String): List<Station> {
        for (server in servers) {
            try {
                val conn = URL(server + path).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 10000
                conn.setRequestProperty("User-Agent", "CarBrowser/6.0 (Android)")
                try {
                    if (conn.responseCode != 200) continue
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    return parse(body)
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Radio server $server failed: ${e.message}")
            }
        }
        return emptyList()
    }

    private fun parse(json: String): List<Station> {
        val out = ArrayList<Station>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                Station.fromJson(arr.getJSONObject(i))?.let {
                    known[it.id] = it
                    out.add(it)
                }
            }
        } catch (_: Exception) {
        }
        return out
    }
}
