package com.testiauto.core

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.testiauto.lyrics.LrcParser
import com.testiauto.lyrics.Lyrics
import com.testiauto.lyrics.LyricsRepository
import com.testiauto.media.MediaTracker
import com.testiauto.media.TrackInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Il "cervello" dell'app: quando cambia il brano cerca il testo e tiene lo stato
 * che mostrano sia lo schermo dell'auto sia il telefono.
 */
object LyricsController {

    sealed interface Status {
        data object NoPermission : Status
        data object NoPlayer : Status
        data object Loading : Status
        data class Ready(val lyrics: Lyrics) : Status
        data object NotFound : Status
        data object NetworkError : Status
    }

    data class State(val track: TrackInfo?, val status: Status)

    private const val TAG = "LyricsController"
    private const val PREFS = "testiauto"
    private const val KEY_OFFSET = "offset_ms"
    private const val MAX_OFFSET_MS = 10_000L

    private val _state = MutableStateFlow(State(null, Status.NoPlayer))
    val state: StateFlow<State> = _state.asStateFlow()

    /** Correzione manuale della sincronia: positivo = il testo arriva prima. */
    private val _offsetMs = MutableStateFlow(0L)
    val offsetMs: StateFlow<Long> = _offsetMs.asStateFlow()

    private val scope = MainScope()
    private var users = 0
    private var job: Job? = null
    private var repository: LyricsRepository? = null
    private var prefs: SharedPreferences? = null

    /** Ogni schermata che mostra i testi chiama start() quando appare e stop() quando sparisce. */
    fun start(context: Context) {
        val app = context.applicationContext
        if (repository == null) repository = LyricsRepository(app)
        if (prefs == null) {
            val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs = p
            _offsetMs.value = p.getLong(KEY_OFFSET, 0L)
        }
        users++
        if (users == 1) {
            MediaTracker.start(app)
            job = scope.launch { observe() }
        }
    }

    fun stop() {
        if (users == 0) return
        users--
        if (users == 0) {
            job?.cancel()
            job = null
            MediaTracker.stop()
        }
    }

    fun adjustOffset(deltaMs: Long) {
        val value = (_offsetMs.value + deltaMs).coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)
        _offsetMs.value = value
        prefs?.edit()?.putLong(KEY_OFFSET, value)?.apply()
    }

    /** Posizione da usare per il testo (posizione del brano + correzione). */
    fun lyricsPositionMs(): Long = MediaTracker.currentPositionMs() + _offsetMs.value

    /** Indice della riga cantata adesso, oppure -1 se il testo non è sincronizzato o non è ancora iniziato. */
    fun currentLine(): Int = syncedLines()?.let { LrcParser.indexAt(it, lyricsPositionMs()) } ?: -1

    /** Quanto manca alla prossima riga, oppure null se non cambierà da sola. */
    fun millisToNextLine(): Long? {
        val lines = syncedLines() ?: return null
        val playback = MediaTracker.playback.value?.takeIf { it.isPlaying } ?: return null
        val position = lyricsPositionMs()
        val next = lines.getOrNull(LrcParser.indexAt(lines, position) + 1) ?: return null
        return ((next.timeMs - position) / playback.speed).toLong().coerceAtLeast(0L)
    }

    private fun syncedLines() = ((_state.value.status as? Status.Ready)?.lyrics as? Lyrics.Synced)?.lines

    private suspend fun observe() {
        combine(MediaTracker.hasPermission, MediaTracker.track) { permission, track -> permission to track }
            .distinctUntilChanged()
            .collectLatest { (permission, track) ->
                when {
                    !permission -> _state.value = State(null, Status.NoPermission)
                    track == null -> _state.value = State(null, Status.NoPlayer)
                    else -> loadLyrics(track)
                }
            }
    }

    private suspend fun loadLyrics(track: TrackInfo) {
        val repo = repository ?: return
        // Se è lo stesso brano (Spotify a volte ripete i metadati) non far lampeggiare "Cerco il testo".
        val previous = _state.value
        val sameSong = previous.track?.let { it.title == track.title && it.artist == track.artist } == true
        if (!sameSong || previous.status !is Status.Ready) _state.value = State(track, Status.Loading)
        var attempts = 0
        while (true) {
            try {
                val lyrics = repo.load(track)
                _state.value = State(track, if (lyrics != null) Status.Ready(lyrics) else Status.NotFound)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Errore nello scaricare il testo", e)
                _state.value = State(track, Status.NetworkError)
                attempts++
                delay(if (attempts < 3) 10_000L else 30_000L)
            }
        }
    }
}
