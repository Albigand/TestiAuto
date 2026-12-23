package com.testiauto

import android.app.Activity
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.testiauto.core.LyricsController
import com.testiauto.core.LyricsController.Status
import com.testiauto.lyrics.Lyrics
import com.testiauto.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Simula Spotify con una sessione multimediale e verifica che arrivi il testo sincronizzato da LRCLIB.
 * Serve la rete e l'accesso alle notifiche già concesso (adb shell cmd notification allow_listener ...).
 */
class FakePlayerTest {

    @Test
    fun syncedLyricsAppearForPlayingSong() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        lateinit var session: MediaSession
        instrumentation.runOnMainSync {
            session = MediaSession(context, "fake").apply {
                setMetadata(
                    MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, "Bohemian Rhapsody - Remastered 2011")
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, "Queen")
                        .putString(MediaMetadata.METADATA_KEY_ALBUM, "A Night At The Opera")
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, 354_000L)
                        .build()
                )
                setPlaybackState(
                    PlaybackState.Builder()
                        .setState(PlaybackState.STATE_PLAYING, 60_000L, 1f, SystemClock.elapsedRealtime())
                        .build()
                )
                isActive = true
            }
        }
        val activity: Activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        try {
            val deadline = SystemClock.elapsedRealtime() + 25_000
            while (SystemClock.elapsedRealtime() < deadline && !isSynced()) Thread.sleep(250)
            assertTrue("Stato: ${LyricsController.state.value}", isSynced())
            // Tempo per guardare lo schermo durante le prove manuali: -e hold <ms>
            Thread.sleep(InstrumentationRegistry.getArguments().getString("hold")?.toLong() ?: 0L)
        } finally {
            instrumentation.runOnMainSync { activity.finish(); session.release() }
        }
    }

    private fun isSynced() = (LyricsController.state.value.status as? Status.Ready)?.lyrics is Lyrics.Synced
}
