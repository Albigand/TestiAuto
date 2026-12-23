package com.testiauto.media

import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import android.service.media.MediaBrowserService
import com.testiauto.R
import com.testiauto.core.LyricsController
import com.testiauto.core.LyricsController.Status
import com.testiauto.lyrics.LyricLine
import com.testiauto.lyrics.Lyrics
import com.testiauto.render.LyricsCard
import com.testiauto.render.LyricsFrame
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * «Testi in Auto» come app musicale di Android Auto. Non riproduce nulla: segue il brano di Spotify,
 * ne mostra il testo e gli gira i comandi premuti sull'auto.
 */
class LyricsMediaService : MediaBrowserService() {

    private val scope = MainScope()
    private var job: Job? = null
    private lateinit var session: MediaSession
    private val card = LyricsCard()
    private var lines: List<LyricLine> = emptyList()
    private var listRows: List<MediaDescription> = emptyList()
    private var lastPlayer: Any? = null
    private var lastList: Any? = null

    override fun onCreate() {
        super.onCreate()
        session = MediaSession(this, "TestiAuto").apply { setCallback(callback) }
        // Senza questo l'app seguirebbe sé stessa invece di Spotify.
        MediaTracker.ownSession = session.sessionToken
        sessionToken = session.sessionToken
        LyricsController.start(this)
        session.isActive = true
        job = scope.launch {
            combine(
                LyricsController.state, LyricsController.offsetMs, MediaTracker.playback, MediaTracker.artColor,
            ) { _, _, _, _ -> }.collectLatest { followSong() }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        LyricsController.stop()
        MediaTracker.ownSession = null
        session.release()
        super.onDestroy()
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot? =
        if (clientPackageName in ALLOWED_CLIENTS || clientPackageName == packageName) BrowserRoot(ROOT, null) else null

    /** La prima schermata dell'app sull'auto: le righe del testo, grandi e a tutta larghezza. */
    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowser.MediaItem>>) {
        val rows = if (parentId == ROOT) listRows else emptyList()
        result.sendResult(rows.mapTo(mutableListOf()) { MediaBrowser.MediaItem(it, MediaBrowser.MediaItem.FLAG_PLAYABLE) })
    }

    /** Pubblica la situazione attuale e poi si risveglia solo quando cambia il testo da mostrare. */
    private suspend fun followSong() {
        while (true) {
            publish()
            if (MediaTracker.playback.value?.isPlaying != true) awaitCancellation()
            // Senza righe in arrivo resta da muovere solo la barra di avanzamento.
            val wait = LyricsController.millisToNextLine() ?: MAX_WAIT_MS
            delay(wait.coerceIn(MIN_UPDATE_MS, MAX_WAIT_MS))
        }
    }

    private fun publish() {
        val state = LyricsController.state.value
        lines = ((state.status as? Status.Ready)?.lyrics as? Lyrics.Synced)?.lines.orEmpty()
        publishPlayback()
        publishList(state)
        publishPlayer(state)
    }

    /** Il player: titolo e artista restano quelli della canzone, il testo sta solo nel riquadro. */
    private fun publishPlayer(state: LyricsController.State) {
        val index = LyricsController.currentLine()
        val background = MediaTracker.artColor.value ?: LyricsFrame.DEFAULT_BACKGROUND
        // Spotify ripete spesso gli stessi dati: immagine e invio all'auto solo se cambia qualcosa.
        val shown = listOf(state, index, background)
        if (shown == lastPlayer) return
        lastPlayer = shown

        val title = state.track?.title?.ifBlank { null } ?: getString(R.string.app_name)
        val now = if (lines.isEmpty()) message(state.status) else lines.getOrNull(index)?.text?.ifBlank { null } ?: "♪"
        val next = lines.getOrNull(index + 1)?.text?.ifBlank { null }
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, SONG)
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, state.track?.artist.orEmpty())
                .putString(LINE_KEY, now)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, state.track?.durationMs?.takeIf { it > 0 } ?: -1L)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, card.render(now, next, title, background))
                .build()
        )
    }

    /**
     * Il testo a tutto schermo. Android Auto non fa scorrere gli elenchi da solo: si invia solo
     * la parte attuale, così a ogni riga il testo sale e quella cantata resta in cima.
     */
    private fun publishList(state: LyricsController.State) {
        val index = LyricsController.currentLine()
        val shown = listOf(state, index, progressStep(state))
        if (shown == lastList) return
        lastList = shown

        val from = index.coerceAtLeast(0)
        val rows = (from until (from + LIST_LINES).coerceAtMost(lines.size)).mapTo(mutableListOf()) { i ->
            val prefix = if (i == index) "▶  " else ""
            MediaDescription.Builder().setMediaId("$i").setTitle(prefix + lines[i].text.ifBlank { "♪" }).build()
        }
        if (rows.isEmpty()) rows += MediaDescription.Builder().setMediaId(SONG).setTitle(message(state.status)).build()
        songName(state)?.let { rows += songRow(it, state) }
        listRows = rows
        notifyChildrenChanged(ROOT)
    }

    /** Canzone e barra di avanzamento sotto il testo: negli elenchi l'auto accetta solo testo. */
    private fun songRow(name: String, state: LyricsController.State): MediaDescription {
        val duration = state.track?.durationMs ?: 0L
        val row = MediaDescription.Builder().setMediaId(SONG).setTitle(name)
        if (duration > 0) {
            val done = progressStep(state)
            val time = "${clock(MediaTracker.currentPositionMs())} / ${clock(duration)}"
            row.setSubtitle("━".repeat(done) + "●" + "─".repeat(BAR_STEPS - done) + "   " + time)
        }
        return row.build()
    }

    private fun progressStep(state: LyricsController.State): Int {
        val duration = state.track?.durationMs?.takeIf { it > 0 } ?: return 0
        return (MediaTracker.currentPositionMs() * BAR_STEPS / duration).toInt().coerceIn(0, BAR_STEPS)
    }

    private fun clock(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1_000 % 60)

    private fun songName(state: LyricsController.State): String? = state.track?.let { track ->
        listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString("  ·  ")
    }

    private fun message(status: Status): String = when (status) {
        Status.Loading -> "Cerco il testo…"
        Status.NotFound -> "Testo non trovato"
        Status.NetworkError -> "Nessuna connessione"
        Status.NoPlayer -> getString(R.string.car_no_player)
        Status.NoPermission -> getString(R.string.car_need_permission)
        is Status.Ready -> if (status.lyrics is Lyrics.Plain) "Testo non sincronizzato" else "♪ Brano strumentale"
    }

    private fun publishPlayback() {
        val playback = MediaTracker.playback.value
        val state = when {
            playback == null -> PlaybackState.STATE_PAUSED
            playback.isPlaying -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        session.setPlaybackState(
            PlaybackState.Builder()
                .setState(
                    state, MediaTracker.currentPositionMs(),
                    if (playback?.isPlaying == true) playback.speed else 0f, SystemClock.elapsedRealtime(),
                )
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_PLAY_FROM_MEDIA_ID
                )
                .addCustomAction(LATER, getString(R.string.action_later), R.drawable.ic_later)
                .addCustomAction(EARLIER, getString(R.string.action_earlier), R.drawable.ic_earlier)
                .build()
        )
    }

    /** Toccare una riga porta la canzone a quel punto, come su Spotify. */
    private fun seekToLine(index: Int) {
        val line = lines.getOrNull(index) ?: return
        MediaTracker.controls?.seekTo((line.timeMs - LyricsController.offsetMs.value).coerceAtLeast(0L))
    }

    /** I comandi premuti sull'auto vengono girati a Spotify. */
    private val callback = object : MediaSession.Callback() {
        override fun onPlay() { MediaTracker.controls?.play() }
        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            mediaId?.toIntOrNull()?.let { seekToLine(it) }
            onPlay()
        }
        override fun onPause() { MediaTracker.controls?.pause() }
        override fun onSkipToNext() { MediaTracker.controls?.skipToNext() }
        override fun onSkipToPrevious() { MediaTracker.controls?.skipToPrevious() }
        override fun onSeekTo(pos: Long) { MediaTracker.controls?.seekTo(pos) }
        override fun onCustomAction(action: String, extras: Bundle?) {
            when (action) {
                LATER -> LyricsController.adjustOffset(-500L)
                EARLIER -> LyricsController.adjustOffset(500L)
            }
        }
    }

    companion object {
        /** La riga nel riquadro, in forma di testo: l'auto la ignora, serve ai test. */
        const val LINE_KEY = "com.testiauto.LINE"

        private const val ROOT = "root"
        private const val SONG = "song"
        private const val LATER = "later"
        private const val EARLIER = "earlier"
        private const val LIST_LINES = 2
        private const val BAR_STEPS = 16
        private const val MAX_WAIT_MS = 10_000L
        private const val MIN_UPDATE_MS = 700L
        private val ALLOWED_CLIENTS = setOf("com.google.android.projection.gearhead")
    }
}
