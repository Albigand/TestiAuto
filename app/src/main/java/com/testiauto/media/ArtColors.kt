package com.testiauto.media

import android.graphics.Bitmap
import android.graphics.Color

/** Ricava un colore di sfondo scuro dalla copertina dell'album, come fa Spotify. */
object ArtColors {

    fun backgroundFrom(bitmap: Bitmap): Int? = try {
        val source = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val small = Bitmap.createScaledBitmap(source, 8, 8, true)
        var red = 0L
        var green = 0L
        var blue = 0L
        for (x in 0 until small.width) {
            for (y in 0 until small.height) {
                val pixel = small.getPixel(x, y)
                red += Color.red(pixel)
                green += Color.green(pixel)
                blue += Color.blue(pixel)
            }
        }
        val count = (small.width * small.height).coerceAtLeast(1)
        val hsv = FloatArray(3)
        Color.RGBToHSV((red / count).toInt(), (green / count).toInt(), (blue / count).toInt(), hsv)
        // Colore pieno ma scuro, così il testo bianco si legge sempre bene.
        hsv[1] = (hsv[1] * 1.15f).coerceAtMost(0.85f)
        hsv[2] = hsv[2].coerceIn(0.20f, 0.40f)
        Color.HSVToColor(hsv)
    } catch (e: RuntimeException) {
        null
    }
}
