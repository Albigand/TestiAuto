package com.testiauto.media

/** Il brano che sta suonando, letto dalla sessione multimediale di Spotify (o di un altro player). */
data class TrackInfo(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val sourcePackage: String,
)

/**
 * Stato di riproduzione così come lo comunica il player.
 * La posizione attuale si ricava da [positionMs] + il tempo trascorso da [updateTimeElapsedMs].
 */
data class PlaybackInfo(
    val isPlaying: Boolean,
    val positionMs: Long,
    val updateTimeElapsedMs: Long,
    val speed: Float,
)
