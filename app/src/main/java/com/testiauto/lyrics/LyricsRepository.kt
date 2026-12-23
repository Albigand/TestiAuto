package com.testiauto.lyrics

import android.content.Context
import android.util.Log
import com.testiauto.lyrics.LrcLibClient.Companion.stringOrNull
import com.testiauto.media.TrackInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Trova il testo di un brano: prima nella memoria, poi nei file già salvati sul telefono
 * (così funziona anche in galleria), infine su LRCLIB.
 */
class LyricsRepository(context: Context) {

    private val directory = File(context.filesDir, "lyrics").apply { mkdirs() }
    private val client = LrcLibClient("TestiAuto/1.0 (app personale per Android Auto)")
    private val memory = object : LinkedHashMap<String, Lyrics>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Lyrics>?): Boolean =
            size > 50
    }

    /** Restituisce il testo, oppure null se non esiste. Lancia un'eccezione se manca la rete. */
    suspend fun load(track: TrackInfo): Lyrics? = withContext(Dispatchers.IO) {
        val key = keyFor(track)
        synchronized(memory) { memory[key] }?.let { return@withContext it }

        val cached = readFromDisk(key)
        val record = cached ?: fetch(track)?.also { writeToDisk(key, it) }
        val lyrics = record?.let { toLyrics(it) }
        if (lyrics != null) synchronized(memory) { memory[key] = lyrics }
        lyrics
    }

    private fun fetch(track: TrackInfo): LrcLibClient.Record? {
        val durationSec = track.durationMs / 1000
        if (track.album.isNotBlank() && track.artist.isNotBlank() && durationSec > 0) {
            client.get(track.title, track.artist, track.album, durationSec)
                ?.takeIf { it.hasContent }
                ?.let { return it }
        }
        val title = TitleCleaner.clean(track.title)
        val artist = TitleCleaner.mainArtist(track.artist)
        var candidates = client.search(title, artist.ifBlank { null })
        if (candidates.none { it.hasContent }) {
            candidates = client.searchFreeText(listOf(title, artist).filter { it.isNotBlank() }.joinToString(" "))
        }
        return bestMatch(candidates, durationSec)
    }

    private fun toLyrics(record: LrcLibClient.Record): Lyrics? {
        record.syncedLyrics?.let { synced ->
            val lines = LrcParser.parse(synced)
            if (lines.isNotEmpty()) return Lyrics.Synced(lines)
        }
        record.plainLyrics?.let { plain ->
            val lines = plain.lines().map { it.trim() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
            if (lines.isNotEmpty()) return Lyrics.Plain(lines)
        }
        return if (record.instrumental) Lyrics.Instrumental else null
    }

    private fun readFromDisk(key: String): LrcLibClient.Record? = try {
        val file = File(directory, "$key.json")
        if (!file.exists()) {
            null
        } else {
            val json = JSONObject(file.readText())
            LrcLibClient.Record(
                trackName = json.stringOrNull("trackName").orEmpty(),
                artistName = json.stringOrNull("artistName").orEmpty(),
                durationSec = json.optDouble("duration", 0.0),
                instrumental = json.optBoolean("instrumental", false),
                plainLyrics = json.stringOrNull("plainLyrics"),
                syncedLyrics = json.stringOrNull("syncedLyrics"),
            )
        }
    } catch (e: Exception) {
        Log.w(TAG, "Cache illeggibile per $key", e)
        null
    }

    private fun writeToDisk(key: String, record: LrcLibClient.Record) {
        try {
            val json = JSONObject()
                .put("trackName", record.trackName)
                .put("artistName", record.artistName)
                .put("duration", record.durationSec)
                .put("instrumental", record.instrumental)
                .put("plainLyrics", record.plainLyrics ?: JSONObject.NULL)
                .put("syncedLyrics", record.syncedLyrics ?: JSONObject.NULL)
            File(directory, "$key.json").writeText(json.toString())
        } catch (e: Exception) {
            Log.w(TAG, "Impossibile salvare la cache", e)
        }
    }

    companion object {
        private const val TAG = "LyricsRepository"

        fun keyFor(track: TrackInfo): String {
            val raw = listOf(track.title, track.artist, track.album, (track.durationMs / 1000).toString())
                .joinToString("|") { it.lowercase() }
            val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        /**
         * Sceglie il risultato migliore: durata vicina a quella del brano, meglio se sincronizzato.
         * Se nessun risultato ha una durata plausibile restituisce null (meglio nessun testo che quello sbagliato).
         */
        fun bestMatch(candidates: List<LrcLibClient.Record>, durationSec: Long): LrcLibClient.Record? {
            val usable = candidates.filter { it.hasContent }
            if (usable.isEmpty()) return null
            if (durationSec <= 0) return usable.firstOrNull { it.syncedLyrics != null } ?: usable.first()
            fun within(record: LrcLibClient.Record, seconds: Double) =
                abs(record.durationSec - durationSec) <= seconds
            return usable.firstOrNull { within(it, 4.0) && it.syncedLyrics != null }
                ?: usable.firstOrNull { within(it, 4.0) }
                ?: usable.firstOrNull { within(it, 15.0) && it.syncedLyrics != null }
        }
    }
}
