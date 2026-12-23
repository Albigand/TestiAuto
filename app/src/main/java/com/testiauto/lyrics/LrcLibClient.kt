package com.testiauto.lyrics

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Client minimale per LRCLIB (https://lrclib.net): servizio gratuito di testi sincronizzati,
 * senza chiave API. Le chiamate sono bloccanti: vanno fatte fuori dal thread principale.
 */
class LrcLibClient(private val userAgent: String) {

    data class Record(
        val trackName: String,
        val artistName: String,
        val durationSec: Double,
        val instrumental: Boolean,
        val plainLyrics: String?,
        val syncedLyrics: String?,
    ) {
        val hasContent: Boolean
            get() = instrumental || syncedLyrics != null || plainLyrics != null
    }

    /** Ricerca esatta per titolo, artista, album e durata. Restituisce null se non c'è. */
    fun get(title: String, artist: String, album: String, durationSec: Long): Record? {
        val url = "$BASE_URL/api/get?" + query(
            "track_name" to title,
            "artist_name" to artist,
            "album_name" to album,
            "duration" to durationSec.toString(),
        )
        val (code, body) = request(url)
        return when {
            code == 200 -> parseRecord(JSONObject(body))
            code in 400..499 -> null
            else -> throw IOException("LRCLIB ha risposto $code")
        }
    }

    /** Ricerca per titolo (e artista, se c'è). */
    fun search(title: String, artist: String?): List<Record> {
        val params = mutableListOf("track_name" to title)
        if (!artist.isNullOrBlank()) params += "artist_name" to artist
        return searchWith(params)
    }

    /** Ricerca libera, es. "titolo artista". */
    fun searchFreeText(text: String): List<Record> = searchWith(listOf("q" to text))

    private fun searchWith(params: List<Pair<String, String>>): List<Record> {
        val (code, body) = request("$BASE_URL/api/search?" + query(*params.toTypedArray()))
        if (code in 400..499) return emptyList()
        if (code != 200) throw IOException("LRCLIB ha risposto $code")
        val array = JSONArray(body)
        return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { parseRecord(it) } }
    }

    private fun request(url: String): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 12_000
        connection.setRequestProperty("User-Agent", userAgent)
        connection.setRequestProperty("Accept", "application/json")
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to body
        } finally {
            connection.disconnect()
        }
    }

    private fun query(vararg params: Pair<String, String>): String =
        params.joinToString("&") { (key, value) -> key + "=" + URLEncoder.encode(value, "UTF-8") }

    private fun parseRecord(json: JSONObject) = Record(
        trackName = json.stringOrNull("trackName").orEmpty(),
        artistName = json.stringOrNull("artistName").orEmpty(),
        durationSec = json.optDouble("duration", 0.0),
        instrumental = json.optBoolean("instrumental", false),
        plainLyrics = json.stringOrNull("plainLyrics"),
        syncedLyrics = json.stringOrNull("syncedLyrics"),
    )

    companion object {
        const val BASE_URL = "https://lrclib.net"

        /** Nel JSON di LRCLIB i campi mancanti valgono null: optString restituirebbe "null". */
        fun JSONObject.stringOrNull(key: String): String? =
            if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    }
}
