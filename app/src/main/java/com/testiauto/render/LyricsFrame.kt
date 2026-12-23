package com.testiauto.render

import com.testiauto.core.LyricsController
import com.testiauto.media.MediaTracker

/** Tutto ciò che serve per disegnare un fotogramma. */
data class LyricsFrame(
    val state: LyricsController.State,
    val lyricsPositionMs: Long,
    val playbackPositionMs: Long,
    val durationMs: Long,
    val background: Int,
) {
    companion object {
        const val DEFAULT_BACKGROUND = 0xFF121212.toInt()

        fun current(): LyricsFrame {
            val position = MediaTracker.currentPositionMs()
            return LyricsFrame(
                state = LyricsController.state.value,
                lyricsPositionMs = position + LyricsController.offsetMs.value,
                playbackPositionMs = position,
                durationMs = MediaTracker.track.value?.durationMs ?: 0L,
                background = MediaTracker.artColor.value ?: DEFAULT_BACKGROUND,
            )
        }
    }
}
