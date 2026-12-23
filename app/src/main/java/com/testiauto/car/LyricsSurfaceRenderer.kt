package com.testiauto.car

import android.graphics.Canvas
import android.graphics.Rect
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import com.testiauto.render.LyricsFrame
import com.testiauto.render.LyricsPainter

/**
 * Disegna il testo direttamente sulla superficie che Android Auto riserva alla "mappa".
 * Così lo scorrimento è fluido come su Spotify, senza i limiti dei modelli standard.
 */
class LyricsSurfaceRenderer : SurfaceCallback {

    private var surface: Surface? = null
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private val visibleArea = Rect()
    private val fullArea = Rect()
    private var painter: LyricsPainter? = null
    private var useSoftwareCanvas = false
    private var running = false
    private var forceDraw = false
    private var lastDrawNanos = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val animating = painter?.isAnimating == true
            // Durante lo scorrimento disegna ogni fotogramma, altrimenti 10 volte al secondo.
            if (forceDraw || animating || frameTimeNanos - lastDrawNanos >= IDLE_FRAME_NANOS) {
                forceDraw = false
                lastDrawNanos = frameTimeNanos
                drawFrame()
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        val newSurface = surfaceContainer.surface
        if (newSurface !== surface) surface?.release()
        surface = newSurface
        surfaceWidth = surfaceContainer.width
        surfaceHeight = surfaceContainer.height
        fullArea.set(0, 0, surfaceWidth, surfaceHeight)
        val dpi = if (surfaceContainer.dpi > 0) surfaceContainer.dpi else 160
        painter = LyricsPainter(dpi / 160f)
        useSoftwareCanvas = false
        forceDraw = true
        startLoop()
    }

    override fun onVisibleAreaChanged(area: Rect) {
        visibleArea.set(area)
        forceDraw = true
    }

    override fun onStableAreaChanged(area: Rect) {
        forceDraw = true
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        release()
    }

    fun release() {
        stopLoop()
        surface?.release()
        surface = null
    }

    private fun startLoop() {
        if (running) return
        running = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopLoop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    private fun drawFrame() {
        val target = surface ?: return
        val p = painter ?: return
        if (!target.isValid || surfaceWidth <= 0 || surfaceHeight <= 0) return
        val canvas = lockCanvas(target) ?: return
        try {
            val area = if (visibleArea.isEmpty) fullArea else visibleArea
            p.draw(canvas, area, LyricsFrame.current())
        } catch (e: RuntimeException) {
            Log.w(TAG, "Errore durante il disegno", e)
        } finally {
            try {
                target.unlockCanvasAndPost(canvas)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Impossibile pubblicare il fotogramma", e)
            }
        }
    }

    private fun lockCanvas(target: Surface): Canvas? {
        if (!useSoftwareCanvas) {
            try {
                return target.lockHardwareCanvas()
            } catch (e: RuntimeException) {
                Log.i(TAG, "Canvas hardware non disponibile, uso quello software", e)
                useSoftwareCanvas = true
            }
        }
        return try {
            target.lockCanvas(null)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Impossibile bloccare la superficie", e)
            null
        }
    }

    private companion object {
        const val TAG = "LyricsSurface"
        const val IDLE_FRAME_NANOS = 100_000_000L
    }
}
