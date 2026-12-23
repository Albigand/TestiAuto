package com.testiauto.car

import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.testiauto.R
import com.testiauto.core.LyricsController
import com.testiauto.core.LyricsController.State
import com.testiauto.core.LyricsController.Status
import com.testiauto.lyrics.LrcParser
import com.testiauto.lyrics.Lyrics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * La schermata sull'auto.
 *
 * Con Android Auto recente (API auto 7+) usa MapWithContentTemplate: un piccolo riquadro a sinistra
 * con brano e pulsanti di sincronia, e tutto il resto dello schermo (la "mappa") disegnato da noi
 * con il testo che scorre. Con versioni più vecchie mostra una schermata semplice con riga attuale e successiva.
 */
class LyricsScreen(carContext: CarContext) : Screen(carContext) {

    private val useSurface = carContext.carAppApiLevel >= 7
    private val renderer = LyricsSurfaceRenderer()
    private var fallbackLine = Int.MIN_VALUE

    init {
        LyricsController.start(carContext)
        if (useSurface) {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(renderer)
        }

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                renderer.release()
                LyricsController.stop()
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Il riquadro si aggiorna solo quando cambia brano, stato o correzione:
                // il testo che scorre è disegnato a parte e non consuma aggiornamenti del modello.
                launch {
                    combine(LyricsController.state, LyricsController.offsetMs) { state, offset ->
                        paneKey(state, offset)
                    }
                        .distinctUntilChanged()
                        .collect { invalidate() }
                }
                if (!useSurface) {
                    launch {
                        while (true) {
                            val line = currentLineIndex()
                            if (line != fallbackLine) {
                                fallbackLine = line
                                invalidate()
                            }
                            delay(250)
                        }
                    }
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val state = LyricsController.state.value
        val offset = LyricsController.offsetMs.value
        return if (useSurface) mapTemplate(state, offset) else simpleTemplate(state, offset)
    }

    /**
     * Le righe hanno titoli fissi e cambia solo il testo sotto: per Android Auto è un "aggiornamento"
     * dello stesso modello e non conta nel limite di schermate.
     */
    private fun mapTemplate(state: State, offset: Long): Template {
        val pane = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_row_track))
                    .addText(trackDescription(state))
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_row_sync))
                    .addText(offsetDescription(offset))
                    .build()
            )
            .addAction(laterAction())
            .addAction(earlierAction())
            .build()

        val content = PaneTemplate.Builder(pane)
            .setHeader(
                Header.Builder()
                    .setTitle(carContext.getString(R.string.app_name))
                    .setStartHeaderAction(Action.APP_ICON)
                    .build()
            )
            .build()

        return MapWithContentTemplate.Builder()
            .setContentTemplate(content)
            .build()
    }

    @Suppress("DEPRECATION")
    private fun simpleTemplate(state: State, offset: Long): Template {
        val (now, next) = simpleLines(state)
        val pane = Pane.Builder()
            .addRow(Row.Builder().setTitle(carContext.getString(R.string.car_row_now)).addText(now).build())
            .addRow(Row.Builder().setTitle(carContext.getString(R.string.car_row_next)).addText(next).build())
            .addRow(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_row_track))
                    .addText(trackDescription(state) + " · " + offsetDescription(offset))
                    .build()
            )
            .addAction(laterAction())
            .addAction(earlierAction())
            .build()
        return PaneTemplate.Builder(pane)
            .setTitle(carContext.getString(R.string.app_name))
            .setHeaderAction(Action.APP_ICON)
            .build()
    }

    private fun laterAction(): Action = Action.Builder()
        .setTitle(carContext.getString(R.string.action_later))
        .setOnClickListener { LyricsController.adjustOffset(-OFFSET_STEP_MS) }
        .build()

    private fun earlierAction(): Action = Action.Builder()
        .setTitle(carContext.getString(R.string.action_earlier))
        .setOnClickListener { LyricsController.adjustOffset(OFFSET_STEP_MS) }
        .build()

    private fun trackDescription(state: State): String = when (state.status) {
        Status.NoPermission -> carContext.getString(R.string.car_need_permission)
        Status.NoPlayer -> carContext.getString(R.string.car_no_player)
        else -> state.track
            ?.let { listOf(it.title, it.artist).filter { s -> s.isNotBlank() }.joinToString(" — ") }
            ?.ifBlank { null }
            ?: "—"
    }

    private fun offsetDescription(offset: Long): String {
        if (offset == 0L) return carContext.getString(R.string.offset_zero)
        val seconds = String.format(Locale.ITALY, "%.1f", abs(offset) / 1000.0)
        return if (offset > 0) {
            carContext.getString(R.string.offset_earlier, seconds)
        } else {
            carContext.getString(R.string.offset_later, seconds)
        }
    }

    private fun paneKey(state: State, offset: Long): String =
        trackDescription(state) + "|" + state.status::class.java.simpleName + "|" + offset

    private fun currentLineIndex(): Int {
        val lyrics = (LyricsController.state.value.status as? Status.Ready)?.lyrics as? Lyrics.Synced
            ?: return -2
        return LrcParser.indexAt(lyrics.lines, LyricsController.lyricsPositionMs())
    }

    private fun simpleLines(state: State): Pair<String, String> {
        val status = state.status
        if (status !is Status.Ready) {
            val message = when (status) {
                Status.Loading -> "Cerco il testo…"
                Status.NotFound -> "Testo non trovato"
                Status.NetworkError -> "Nessuna connessione"
                Status.NoPermission -> carContext.getString(R.string.car_need_permission)
                else -> carContext.getString(R.string.car_no_player)
            }
            return message to "♪"
        }
        return when (val lyrics = status.lyrics) {
            is Lyrics.Synced -> {
                val index = LrcParser.indexAt(lyrics.lines, LyricsController.lyricsPositionMs())
                val now = lyrics.lines.getOrNull(index)?.text?.ifBlank { null } ?: "♪"
                val next = lyrics.lines.getOrNull(index + 1)?.text?.ifBlank { null } ?: "♪"
                now to next
            }
            is Lyrics.Plain -> (lyrics.lines.firstOrNull() ?: "♪") to "(testo non sincronizzato)"
            Lyrics.Instrumental -> "♪ Brano strumentale" to "♪"
        }
    }

    private companion object {
        const val OFFSET_STEP_MS = 500L
    }
}
