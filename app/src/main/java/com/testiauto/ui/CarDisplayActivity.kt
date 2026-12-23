package com.testiauto.ui

import android.graphics.Color
import android.os.Bundle
import android.util.Size
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.testiauto.cast.CastGeometry
import com.testiauto.cast.CastSession
import com.testiauto.core.LyricsController
import com.testiauto.media.MediaTracker
import kotlinx.coroutines.launch

/**
 * Schermata a tutto schermo sul monitor dell'auto, solo ad auto ferma ("parked app"):
 * è Android Auto stesso a chiuderla appena l'auto si muove.
 * Mostra lo schermo trasmesso dal telefono oppure, se non si trasmette nulla, il testo della canzone.
 */
class CarDisplayActivity : ComponentActivity(), SurfaceHolder.Callback {

    private lateinit var root: FrameLayout
    private lateinit var video: SurfaceView
    private lateinit var lyrics: LyricsPreviewView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        lyrics = LyricsPreviewView(this)
        video = SurfaceView(this).apply { visibility = View.GONE }
        video.holder.addCallback(this)
        root.addView(lyrics)
        root.addView(video, FrameLayout.LayoutParams(1, 1, Gravity.CENTER))
        setContentView(root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, root).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) root.post { show(CastSession.contentSize.value) }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { CastSession.contentSize.collect { show(it) } }
        }
    }

    override fun onStart() {
        super.onStart()
        LyricsController.start(this)
        MediaTracker.retryIfNeeded()
    }

    override fun onStop() {
        LyricsController.stop()
        super.onStop()
    }

    private fun show(size: Size?) {
        lyrics.visibility = if (size != null) View.GONE else View.VISIBLE
        if (size == null) video.visibility = View.GONE
        if (size == null || root.width == 0 || root.height == 0) return
        val (width, height) = CastGeometry.fit(size.width, size.height, root.width, root.height)
        video.layoutParams = FrameLayout.LayoutParams(width, height, Gravity.CENTER)
        video.holder.setFixedSize(size.width, size.height)
        video.visibility = View.VISIBLE
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        // Collegare una superficie con misure ancora provvisorie lascia il monitor nero
        // finché sul telefono non si muove qualcosa.
        if (CastSession.contentSize.value == Size(width, height)) CastSession.attach(holder.surface)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) = CastSession.detach(holder.surface)
}
