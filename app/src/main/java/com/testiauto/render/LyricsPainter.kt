package com.testiauto.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.testiauto.core.LyricsController.Status
import com.testiauto.lyrics.LrcParser
import com.testiauto.lyrics.Lyrics
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Disegna il testo in stile Spotify: sfondo col colore della copertina, riga cantata in bianco
 * pieno, le altre più tenui, scorrimento morbido verso la riga corrente.
 * Lo usano sia lo schermo dell'auto sia l'anteprima sul telefono.
 *
 * @param density pixel per dp della superficie su cui si disegna
 */
class LyricsPainter(private val density: Float) {

    private val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = Color.WHITE
    }
    private val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val messagePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = Color.WHITE
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Impaginazione delle righe, ricalcolata solo quando cambiano testo, larghezza o dimensione.
    private var cachedSource: Any? = null
    private var cachedWidth = -1
    private var cachedTextSize = -1f
    private var layouts: List<StaticLayout> = emptyList()
    private var tops = FloatArray(0)
    private var contentHeight = 0f

    private var messageLayout: StaticLayout? = null
    private var messageKey: String? = null

    private var scrollY = Float.NaN
    private var lastFrameNanos = 0L

    /** true mentre lo scorrimento è in corso: chi disegna deve chiedere subito un altro fotogramma. */
    var isAnimating = false
        private set

    fun draw(canvas: Canvas, area: Rect, frame: LyricsFrame) {
        canvas.drawColor(frame.background)
        isAnimating = false
        if (area.width() <= 0 || area.height() <= 0) return

        val pad = min(24f * density, area.width() * 0.06f)
        val left = area.left + pad
        val width = (area.width() - 2 * pad).toInt()
        if (width <= 0) return

        val lyricSize = min(area.height() / 8.5f, width / 12f).coerceAtLeast(16f * density)
        val headerSize = (lyricSize * 0.5f).coerceAtLeast(12f * density)

        // Intestazione: titolo · artista
        var top = area.top + pad * 0.75f
        val track = frame.state.track
        if (track != null) {
            headerPaint.textSize = headerSize
            headerPaint.color = Color.argb(200, 255, 255, 255)
            val label = buildString {
                append(track.title)
                if (track.artist.isNotBlank()) append("  ·  ").append(track.artist)
                if (isPlain(frame)) append("  ·  testo non sincronizzato")
            }
            val text = TextUtils.ellipsize(label, headerPaint, width.toFloat(), TextUtils.TruncateAt.END)
            canvas.drawText(text, 0, text.length, left, top - headerPaint.ascent(), headerPaint)
            top += headerPaint.descent() - headerPaint.ascent() + pad * 0.5f
        }

        // Barra di avanzamento in basso
        val barHeight = max(3f * density, 2f)
        val barY = area.bottom - pad * 0.75f - barHeight
        if (track != null && frame.durationMs > 0) {
            val radius = barHeight / 2f
            barPaint.color = Color.argb(70, 255, 255, 255)
            canvas.drawRoundRect(left, barY, left + width, barY + barHeight, radius, radius, barPaint)
            val fraction = (frame.playbackPositionMs.toFloat() / frame.durationMs).coerceIn(0f, 1f)
            barPaint.color = Color.argb(230, 255, 255, 255)
            canvas.drawRoundRect(left, barY, left + width * fraction, barY + barHeight, radius, radius, barPaint)
        }

        val region = RectF(left, top, left + width, barY - pad * 0.5f)
        if (region.height() <= lyricSize) return

        when (val status = frame.state.status) {
            is Status.Ready -> when (val lyrics = status.lyrics) {
                is Lyrics.Synced -> drawSynced(canvas, region, lyrics, frame.lyricsPositionMs, lyricSize)
                is Lyrics.Plain -> drawPlain(canvas, region, lyrics, frame, lyricSize)
                Lyrics.Instrumental -> drawMessage(canvas, region, "♪  Brano strumentale", lyricSize)
            }
            Status.Loading -> drawMessage(canvas, region, "Cerco il testo…", lyricSize)
            Status.NotFound -> drawMessage(canvas, region, "Testo non trovato per questo brano", lyricSize)
            Status.NetworkError -> drawMessage(canvas, region, "Nessuna connessione.\nRiprovo tra poco…", lyricSize)
            Status.NoPlayer -> drawMessage(canvas, region, "Fai partire una canzone su Spotify ▶", lyricSize)
            Status.NoPermission -> drawMessage(
                canvas, region,
                "Apri «Testi in Auto» sul telefono e consenti l'accesso alle notifiche",
                lyricSize,
            )
        }
    }

    private fun isPlain(frame: LyricsFrame): Boolean =
        (frame.state.status as? Status.Ready)?.lyrics is Lyrics.Plain

    private fun drawSynced(
        canvas: Canvas,
        region: RectF,
        lyrics: Lyrics.Synced,
        positionMs: Long,
        textSize: Float,
    ) {
        ensureLayouts(lyrics, lyrics.lines.map { it.text.ifBlank { "♪" } }, region.width().toInt(), textSize)
        if (layouts.isEmpty()) return

        val current = LrcParser.indexAt(lyrics.lines, positionMs)
        animateScroll(tops[current.coerceAtLeast(0)], region.height())

        // La riga cantata sta a circa un terzo dall'alto, come su Spotify.
        val anchor = region.top + region.height() * 0.30f
        canvas.save()
        canvas.clipRect(region)
        for (i in layouts.indices) {
            val layout = layouts[i]
            val y = anchor + tops[i] - scrollY
            if (y + layout.height < region.top) continue
            if (y > region.bottom) break
            val base = when {
                i == current -> 255
                i < current -> 90
                else -> 150
            }
            val alpha = (base * edgeFade(y, y + layout.height, region, fadeTop = true)).toInt().coerceIn(0, 255)
            if (alpha == 0) continue
            lyricPaint.color = Color.argb(alpha, 255, 255, 255)
            canvas.save()
            canvas.translate(region.left, y)
            layout.draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }

    private fun drawPlain(
        canvas: Canvas,
        region: RectF,
        lyrics: Lyrics.Plain,
        frame: LyricsFrame,
        textSize: Float,
    ) {
        ensureLayouts(lyrics, lyrics.lines, region.width().toInt(), textSize * 0.85f)
        if (layouts.isEmpty()) return

        // Senza tempi: scorre in proporzione a quanto brano è passato.
        val maxScroll = max(0f, contentHeight - region.height() * 0.5f)
        val fraction = if (frame.durationMs > 0) {
            (frame.playbackPositionMs.toFloat() / frame.durationMs).coerceIn(0f, 1f)
        } else {
            0f
        }
        animateScroll(maxScroll * fraction, region.height())

        canvas.save()
        canvas.clipRect(region)
        for (i in layouts.indices) {
            val layout = layouts[i]
            val y = region.top + tops[i] - scrollY
            if (y + layout.height < region.top) continue
            if (y > region.bottom) break
            val alpha = (210 * edgeFade(y, y + layout.height, region, fadeTop = scrollY > 1f)).toInt().coerceIn(0, 255)
            if (alpha == 0) continue
            lyricPaint.color = Color.argb(alpha, 255, 255, 255)
            canvas.save()
            canvas.translate(region.left, y)
            layout.draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }

    private fun drawMessage(canvas: Canvas, region: RectF, text: String, lyricSize: Float) {
        val size = lyricSize * 0.8f
        val width = region.width().toInt().coerceAtLeast(1)
        val key = "$text|$width|$size"
        if (key != messageKey) {
            messagePaint.textSize = size
            messageLayout = StaticLayout.Builder.obtain(text, 0, text.length, messagePaint, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .build()
            messageKey = key
        }
        val layout = messageLayout ?: return
        messagePaint.color = Color.argb(225, 255, 255, 255)
        canvas.save()
        canvas.translate(region.left, region.top + (region.height() - layout.height) / 2f)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun ensureLayouts(source: Any, texts: List<String>, width: Int, textSize: Float) {
        if (source === cachedSource && width == cachedWidth && textSize == cachedTextSize) return
        if (source !== cachedSource) scrollY = Float.NaN
        cachedSource = source
        cachedWidth = width
        cachedTextSize = textSize

        lyricPaint.textSize = textSize
        val gap = textSize * 0.55f
        val built = ArrayList<StaticLayout>(texts.size)
        val newTops = FloatArray(texts.size)
        var y = 0f
        texts.forEachIndexed { i, text ->
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, lyricPaint, width.coerceAtLeast(1))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.05f)
                .build()
            built += layout
            newTops[i] = y
            y += layout.height + gap
        }
        layouts = built
        tops = newTops
        contentHeight = y
    }

    private fun animateScroll(target: Float, viewport: Float) {
        val now = System.nanoTime()
        val dt = if (lastFrameNanos == 0L) 0f else ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
        lastFrameNanos = now
        if (scrollY.isNaN() || abs(target - scrollY) > viewport * 2f) {
            // Primo disegno o salto (l'utente ha spostato il brano): niente animazione.
            scrollY = target
        } else {
            val k = 1f - exp(-dt * 9f)
            scrollY += (target - scrollY) * k
            if (abs(target - scrollY) < 0.5f) scrollY = target
        }
        isAnimating = scrollY != target
    }

    /** Sfuma le righe vicino ai bordi della zona di testo. */
    private fun edgeFade(top: Float, bottom: Float, region: RectF, fadeTop: Boolean): Float {
        val zone = region.height() * 0.15f
        if (zone <= 0f) return 1f
        val center = (top + bottom) / 2f
        val fromTop = if (fadeTop) ((center - region.top) / zone).coerceIn(0f, 1f) else 1f
        val fromBottom = ((region.bottom - center) / zone).coerceIn(0f, 1f)
        return min(fromTop, fromBottom)
    }
}
