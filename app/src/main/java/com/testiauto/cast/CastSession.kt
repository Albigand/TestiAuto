package com.testiauto.cast

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size
import android.view.Display
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * La trasmissione in corso: copia lo schermo (o una sola app) del telefono sulla superficie
 * della schermata dell'auto. Tutto gira sul thread principale.
 */
object CastSession {

    private const val TAG = "CastSession"

    private val handler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var surface: Surface? = null
    private var onEnded: (() -> Unit)? = null
    private var phoneDensity = 320

    /** Dimensioni del video trasmesso, oppure null se non si sta trasmettendo. */
    private val _contentSize = MutableStateFlow<Size?>(null)
    val contentSize: StateFlow<Size?> = _contentSize.asStateFlow()

    private val projectionCallback = object : MediaProjection.Callback() {
        // Chiamata anche quando è l'utente a fermare la condivisione dalla barra di stato.
        override fun onStop() = stop()

        override fun onCapturedContentResize(width: Int, height: Int) = resize(width, height)
    }

    fun start(context: Context, newProjection: MediaProjection, ended: () -> Unit) {
        stop()
        projection = newProjection
        onEnded = ended
        newProjection.registerCallback(projectionCallback, handler)
        val size = CastGeometry.captureSize(phoneScreenSize(context))
        // Android 14+ permette una sola createVirtualDisplay per consenso: la creiamo subito
        // e poi cambiamo soltanto superficie e dimensioni.
        virtualDisplay = newProjection.createVirtualDisplay(
            "TestiAutoCast", size.width, size.height, context.resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, handler,
        )
        _contentSize.value = size
    }

    fun stop() {
        val current = projection ?: return
        projection = null
        _contentSize.value = null
        virtualDisplay?.release()
        virtualDisplay = null
        current.unregisterCallback(projectionCallback)
        try {
            current.stop()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Trasmissione già terminata", e)
        }
        onEnded?.invoke()
        onEnded = null
    }

    /** La schermata dell'auto è pronta a ricevere il video. */
    fun attach(newSurface: Surface) {
        surface = newSurface
        // Se la superficie è la stessa ma ha cambiato misura, solo ricollegandola si ottiene un nuovo fotogramma.
        virtualDisplay?.surface = null
        virtualDisplay?.surface = newSurface
    }

    /** Ignora la superficie se nel frattempo ne è arrivata un'altra. */
    fun detach(oldSurface: Surface) {
        if (surface !== oldSurface) return
        surface = null
        virtualDisplay?.surface = null
    }

    /** Prima di Android 14 il sistema non avvisa quando il telefono viene ruotato. */
    fun onPhoneRotated(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val size = phoneScreenSize(context)
        resize(size.width, size.height)
    }

    private fun resize(width: Int, height: Int) {
        val display = virtualDisplay ?: return
        if (width <= 0 || height <= 0) return
        val size = CastGeometry.captureSize(Size(width, height))
        if (size == _contentSize.value) return
        display.resize(size.width, size.height, phoneDensity)
        _contentSize.value = size
    }

    @Suppress("DEPRECATION")
    private fun phoneScreenSize(context: Context): Size {
        val metrics = android.util.DisplayMetrics()
        context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
            .getRealMetrics(metrics)
        phoneDensity = metrics.densityDpi
        return Size(metrics.widthPixels, metrics.heightPixels)
    }
}
