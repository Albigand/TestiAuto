package com.testiauto.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint

/**
 * L'immagine che Android Auto mostra come copertina: un riquadro con la riga cantata e la successiva.
 *
 * Nella vista a finestra l'auto taglia i lati dell'immagine, ne copre la parte bassa con titolo e
 * comandi e la cima con l'icona, e ci stende sopra un velo che lascia passare solo un quarto del
 * contrasto: il riquadro sta nella zona visibile, bianco su nero e col testo più grande possibile.
 */
class LyricsCard {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = Color.WHITE
    }

    /** [songTitle] serve solo a sapere quanto spazio lascia: su due righe copre più immagine. */
    fun render(now: String, next: String?, songTitle: String, background: Int): Bitmap {
        // RGB_565: metà memoria da spedire all'auto, e su tinte piatte non si nota.
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.drawColor(background)
        textPaint.textSize = CAR_TITLE_TEXT
        val bottom = if (textPaint.measureText(songTitle) <= CAR_TITLE_WIDTH) BOTTOM else BOTTOM_LONG_TITLE
        val box = RectF(SIZE * 0.125f, SIZE * 0.145f, SIZE * 0.875f, SIZE * bottom)
        paint.color = Color.BLACK
        canvas.drawRoundRect(box, RADIUS, RADIUS, paint)

        val width = (box.width() - 2 * PADDING).toInt()
        val height = box.height() - 2 * PADDING
        val first = fit(now, width, height)
        val second = next
            ?.let { layout(it, width, NEXT_TEXT) }
            ?.takeIf { first.height + GAP + it.height <= height }
        val total = first.height + (second?.let { it.height + GAP } ?: 0f)
        canvas.translate(box.left + PADDING, box.centerY() - total / 2f)
        first.draw(canvas)
        if (second != null) {
            canvas.translate(0f, first.height + GAP)
            second.draw(canvas)
        }
        return bitmap
    }

    /** Il carattere più grande con cui il testo sta nel riquadro senza spezzare parole. */
    private fun fit(text: String, width: Int, height: Float): StaticLayout {
        val longestWord = text.split(' ').maxBy { it.length }
        var size = MAX_TEXT
        while (true) {
            val result = layout(text, width, size)
            val fits = result.height <= height && result.paint.measureText(longestWord) <= width
            if (fits || size <= MIN_TEXT) return result
            size -= 2f
        }
    }

    /** Ogni testo ha il suo pennello: StaticLayout lo rilegge quando disegna. */
    private fun layout(text: String, width: Int, size: Float) =
        StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(textPaint).apply { textSize = size }, width)
            .setIncludePad(false)
            .build()

    private companion object {
        const val SIZE = 400
        /** Su uno schermo 800x480 il titolo della canzone inizia al 53% dell'immagine, al 45% se va a capo. */
        const val BOTTOM = 0.52f
        const val BOTTOM_LONG_TITLE = 0.435f
        const val CAR_TITLE_TEXT = 28f
        const val CAR_TITLE_WIDTH = 285f
        const val RADIUS = 14f
        const val PADDING = 10f
        const val GAP = 10f
        const val MAX_TEXT = 42f
        const val NEXT_TEXT = 22f
        const val MIN_TEXT = 14f
    }
}
