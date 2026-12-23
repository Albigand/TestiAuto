package com.testiauto

import android.content.ComponentName
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.testiauto.media.LyricsMediaService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Collections

/** Si collega al servizio come fa Android Auto. Stessi requisiti di FakePlayerTest. */
class LyricsMediaServiceTest {

    @Test
    fun mirrorsSongShowsLyricsAndForwardsCommands() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val commands = Collections.synchronizedList(mutableListOf<String>())
        lateinit var player: MediaSession
        lateinit var browser: MediaBrowser
        instrumentation.runOnMainSync {
            player = MediaSession(context, "fake").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPause() { commands += "pause" }
                    override fun onSkipToNext() { commands += "next" }
                    override fun onSeekTo(pos: Long) { commands += "seek $pos" }
                })
                setMetadata(
                    MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, "Bohemian Rhapsody")
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, "Queen")
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, 354_000L)
                        .build()
                )
                setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(
                            PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
                                PlaybackState.ACTION_SEEK_TO
                        )
                        .setState(PlaybackState.STATE_PLAYING, 60_000L, 1f, SystemClock.elapsedRealtime())
                        .build()
                )
                isActive = true
            }
            browser = MediaBrowser(
                context, ComponentName(context, LyricsMediaService::class.java),
                object : MediaBrowser.ConnectionCallback() {}, null,
            )
            browser.connect()
        }
        try {
            waitFor("collegamento") { browser.isConnected }
            val car = MediaController(context, browser.sessionToken)
            waitFor("testo") { car.line()?.let { it != "Cerco il testo…" && it != context.getString(R.string.car_no_player) } == true }

            assertEquals("Bohemian Rhapsody", car.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE))
            assertEquals("Queen", car.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST))
            assertEquals(354_000L, car.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION))
            assertEquals(PlaybackState.STATE_PLAYING, car.playbackState?.state)
            assertTrue(car.playbackState!!.position >= 60_000L)
            val art = car.metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            assertNotNull(art)
            File(context.getExternalFilesDir(null), "art.png").outputStream().use {
                art!!.copy(Bitmap.Config.ARGB_8888, false).compress(Bitmap.CompressFormat.PNG, 100, it)
            }

            val first = car.line()
            waitFor("riga successiva") { car.line() != first }

            car.transportControls.skipToNext()
            car.transportControls.seekTo(5_000L)
            car.transportControls.pause()
            waitFor("comandi") { commands.size == 3 }
            assertEquals(listOf("next", "seek 5000", "pause"), commands.toList())
        } finally {
            instrumentation.runOnMainSync { browser.disconnect(); player.release() }
        }
    }

    private fun MediaController.line() = metadata?.getString(LyricsMediaService.LINE_KEY)

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 20_000
        while (!condition()) {
            assertTrue("Tempo scaduto: $what", SystemClock.elapsedRealtime() < deadline)
            Thread.sleep(100)
        }
    }
}
