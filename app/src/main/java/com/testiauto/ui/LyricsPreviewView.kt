package com.testiauto.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import com.testiauto.core.LyricsController
import com.testiauto.render.LyricsFrame
import com.testiauto.render.LyricsPainter

/** Anteprima sul telefono: mostra esattamente ciò che vedrai sullo schermo dell'auto. */
class LyricsPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val painter = LyricsPainter(resources.displayMetrics.density)
    private val area = Rect()

    init {
        val radius = 16f * resources.displayMetrics.density
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        clipToOutline = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        area.set(0, 0, width, height)
        painter.draw(canvas, area, LyricsFrame.current())
        if (!isShown) return
        // Fotogrammi continui solo durante lo scorrimento; altrimenti basta la barra di avanzamento.
        if (painter.isAnimating) {
            postInvalidateOnAnimation()
        } else {
            postInvalidateDelayed((LyricsController.millisToNextLine() ?: IDLE_MS).coerceIn(16L, IDLE_MS))
        }
    }

    private companion object {
        const val IDLE_MS = 500L
    }
}
