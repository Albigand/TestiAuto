package com.testiauto.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Segue il player musicale attivo (di preferenza Spotify) e ne espone brano, posizione e colore
 * della copertina. Tutto gira sul thread principale.
 */
object MediaTracker {

    private const val TAG = "MediaTracker"

    /** Player preferiti quando più app hanno una sessione aperta. */
    private val PREFERRED_PACKAGES = setOf("com.spotify.music")

    private val _track = MutableStateFlow<TrackInfo?>(null)
    val track: StateFlow<TrackInfo?> = _track.asStateFlow()

    private val _playback = MutableStateFlow<PlaybackInfo?>(null)
    val playback: StateFlow<PlaybackInfo?> = _playback.asStateFlow()

    private val _artColor = MutableStateFlow<Int?>(null)
    val artColor: StateFlow<Int?> = _artColor.asStateFlow()

    private val _hasPermission = MutableStateFlow(true)
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var sessionManager: MediaSessionManager? = null
    private var listenerRegistered = false
    private var controller: MediaController? = null
    private var active = false
    private var artTrack: TrackInfo? = null

    /** La sessione creata da questa stessa app, da non scambiare per un player. */
    var ownSession: MediaSession.Token? = null

    /** Comandi del player seguito. */
    val controls: MediaController.TransportControls? get() = controller?.transportControls

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            chooseController(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            readMetadata(metadata)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            readPlayback(state)
            // Se questo player si ferma e un altro sta suonando, passa all'altro.
            if (state?.state != PlaybackState.STATE_PLAYING) rescan()
        }

        override fun onSessionDestroyed() {
            attach(null)
            rescan()
        }
    }

    fun start(context: Context) {
        if (active) return
        active = true
        appContext = context.applicationContext
        connect()
    }

    fun stop() {
        if (!active) return
        active = false
        disconnect()
    }

    /** Da chiamare quando l'utente potrebbe aver appena concesso il permesso. */
    fun retryIfNeeded() {
        if (active && !listenerRegistered) connect()
    }

    fun isPermissionGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** Posizione stimata del brano adesso, in millisecondi. */
    fun currentPositionMs(): Long {
        val p = _playback.value ?: return 0L
        var position = p.positionMs
        if (p.isPlaying) {
            position += ((SystemClock.elapsedRealtime() - p.updateTimeElapsedMs) * p.speed).toLong()
        }
        val duration = _track.value?.durationMs ?: 0L
        if (duration > 0) position = position.coerceAtMost(duration)
        return position.coerceAtLeast(0L)
    }

    private fun listenerComponent(context: Context) =
        ComponentName(context, MediaListenerService::class.java)

    private fun connect() {
        val context = appContext ?: return
        val granted = isPermissionGranted(context)
        _hasPermission.value = granted
        if (!granted) return
        val manager = context.getSystemService(MediaSessionManager::class.java) ?: return
        sessionManager = manager
        try {
            manager.addOnActiveSessionsChangedListener(
                sessionsListener, listenerComponent(context), handler
            )
            listenerRegistered = true
            chooseController(manager.getActiveSessions(listenerComponent(context)))
        } catch (e: SecurityException) {
            Log.w(TAG, "Accesso alle notifiche non concesso", e)
            _hasPermission.value = false
        }
    }

    private fun disconnect() {
        if (listenerRegistered) {
            try {
                sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Errore nel rimuovere il listener", e)
            }
        }
        listenerRegistered = false
        attach(null)
        sessionManager = null
    }

    private fun rescan() {
        val context = appContext ?: return
        val manager = sessionManager ?: return
        if (!listenerRegistered) return
        try {
            chooseController(manager.getActiveSessions(listenerComponent(context)))
        } catch (e: SecurityException) {
            _hasPermission.value = false
            listenerRegistered = false
            attach(null)
        }
    }

    private fun chooseController(all: List<MediaController>) {
        val controllers = all.filter { it.sessionToken != ownSession }
        val playing = controllers.filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        val currentToken = controller?.sessionToken
        val chosen = playing.firstOrNull { it.packageName in PREFERRED_PACKAGES }
            ?: playing.firstOrNull()
            ?: controllers.firstOrNull { currentToken != null && it.sessionToken == currentToken }
            ?: controllers.firstOrNull { it.packageName in PREFERRED_PACKAGES }
            ?: controllers.firstOrNull()
        attach(chosen)
    }

    private fun attach(newController: MediaController?) {
        val old = controller
        if (old != null && newController != null && old.sessionToken == newController.sessionToken) {
            return
        }
        old?.unregisterCallback(controllerCallback)
        controller = newController
        if (newController == null) {
            _track.value = null
            _playback.value = null
            _artColor.value = null
            artTrack = null
            return
        }
        newController.registerCallback(controllerCallback, handler)
        readMetadata(newController.metadata)
        readPlayback(newController.playbackState)
    }

    private fun readMetadata(metadata: MediaMetadata?) {
        val current = controller
        if (metadata == null || current == null) {
            _track.value = null
            return
        }
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        if (title.isNullOrBlank()) {
            _track.value = null
            return
        }
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.takeIf { it.isNotBlank() }
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val info = TrackInfo(
            title = title.trim(),
            artist = artist.trim(),
            album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty(),
            durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION),
            sourcePackage = current.packageName,
        )
        _track.value = info

        if (info != artTrack || _artColor.value == null) {
            val art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            if (art != null) {
                _artColor.value = ArtColors.backgroundFrom(art)
                artTrack = info
            } else if (info != artTrack) {
                _artColor.value = null
            }
        }
    }

    private fun readPlayback(state: PlaybackState?) {
        if (state == null) {
            _playback.value = null
            return
        }
        val updateTime = state.lastPositionUpdateTime.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
        _playback.value = PlaybackInfo(
            isPlaying = state.state == PlaybackState.STATE_PLAYING,
            positionMs = state.position,
            updateTimeElapsedMs = updateTime,
            speed = if (state.playbackSpeed == 0f) 1f else state.playbackSpeed,
        )
    }
}
