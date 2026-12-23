package com.testiauto.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.testiauto.R
import com.testiauto.cast.CastService
import com.testiauto.cast.CastSession
import com.testiauto.core.LyricsController
import com.testiauto.core.LyricsController.Status
import com.testiauto.lyrics.Lyrics
import com.testiauto.media.MediaTracker
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Schermata sul telefono: concede il permesso, mostra un'anteprima del testo
 * e permette di correggere la sincronia.
 */
class MainActivity : ComponentActivity() {

    private lateinit var statusText: TextView
    private lateinit var permissionButton: Button
    private lateinit var offsetText: TextView

    private val captureRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) CastService.start(this, result.resultCode, data)
        }

    // La notifica serve solo per il pulsante "Interrompi": si trasmette anche se viene rifiutata.
    private val notificationRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { askForCapture() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.root)
        val basePadding = root.paddingLeft
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                basePadding + bars.left,
                basePadding + bars.top,
                basePadding + bars.right,
                basePadding + bars.bottom,
            )
            insets
        }

        statusText = findViewById<TextView>(R.id.status_text)
        permissionButton = findViewById<Button>(R.id.permission_button)
        offsetText = findViewById<TextView>(R.id.offset_text)

        permissionButton.setOnClickListener { openNotificationAccessSettings() }
        findViewById<Button>(R.id.later_button).setOnClickListener { LyricsController.adjustOffset(-500L) }
        findViewById<Button>(R.id.earlier_button).setOnClickListener { LyricsController.adjustOffset(500L) }

        val castButton = findViewById<Button>(R.id.cast_button)
        castButton.setOnClickListener { toggleCast() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { LyricsController.state.collect { render(it) } }
                launch {
                    CastSession.contentSize.collect {
                        castButton.setText(if (it == null) R.string.cast_start else R.string.cast_stop)
                    }
                }
                launch { LyricsController.offsetMs.collect { offsetText.text = formatOffset(it) } }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        LyricsController.start(this)
    }

    override fun onResume() {
        super.onResume()
        // L'utente potrebbe essere appena tornato dalle impostazioni dopo aver dato il permesso.
        MediaTracker.retryIfNeeded()
    }

    override fun onStop() {
        LyricsController.stop()
        super.onStop()
    }

    private fun render(state: LyricsController.State) {
        val status = state.status
        permissionButton.visibility = if (status == Status.NoPermission) View.VISIBLE else View.GONE
        statusText.text = when (status) {
            Status.NoPermission -> getString(R.string.status_no_permission)
            Status.NoPlayer -> getString(R.string.status_no_player)
            Status.Loading -> getString(R.string.status_loading, state.track?.title.orEmpty())
            Status.NotFound -> getString(R.string.status_not_found)
            Status.NetworkError -> getString(R.string.status_network)
            is Status.Ready -> when (status.lyrics) {
                is Lyrics.Synced -> getString(R.string.status_synced)
                is Lyrics.Plain -> getString(R.string.status_plain)
                Lyrics.Instrumental -> getString(R.string.status_instrumental)
            }
        }
    }

    private fun formatOffset(offsetMs: Long): String {
        if (offsetMs == 0L) return getString(R.string.offset_zero)
        val seconds = String.format(Locale.ITALY, "%.1f", abs(offsetMs) / 1000.0)
        return if (offsetMs > 0) {
            getString(R.string.offset_earlier, seconds)
        } else {
            getString(R.string.offset_later, seconds)
        }
    }

    private fun toggleCast() {
        when {
            CastSession.contentSize.value != null -> CastSession.stop()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> askForCapture()
        }
    }

    private fun askForCapture() {
        captureRequest.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }

    private fun openNotificationAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}
