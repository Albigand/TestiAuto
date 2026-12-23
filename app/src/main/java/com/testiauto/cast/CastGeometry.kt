package com.testiauto.cast

import android.util.Size
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object CastGeometry {

    /** Oltre questa misura gli schermi delle auto non guadagnano nulla e il telefono scalda di più. */
    private const val MAX_SIDE = 1920

    fun captureSize(source: Size): Size {
        val (w, h) = limit(source.width, source.height)
        return Size(w, h)
    }

    /** Riduce le dimensioni mantenendo le proporzioni; lati sempre pari. */
    fun limit(width: Int, height: Int, maxSide: Int = MAX_SIDE): Pair<Int, Int> {
        val scale = min(1f, maxSide.toFloat() / max(width, height))
        fun even(value: Int) = ((value * scale).roundToInt() / 2 * 2).coerceAtLeast(2)
        return even(width) to even(height)
    }

    /** Il rettangolo più grande con quelle proporzioni che sta nello spazio disponibile. */
    fun fit(width: Int, height: Int, maxWidth: Int, maxHeight: Int): Pair<Int, Int> {
        val scale = min(maxWidth.toFloat() / width, maxHeight.toFloat() / height)
        return (width * scale).roundToInt() to (height * scale).roundToInt()
    }
}
