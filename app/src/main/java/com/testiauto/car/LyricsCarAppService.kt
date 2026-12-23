package com.testiauto.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/** Punto d'ingresso per Android Auto: viene avviato quando apri «Testi in Auto» sullo schermo dell'auto. */
class LyricsCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        // In debug (installazione da Android Studio) accetta qualsiasi host, come consiglia Google.
        return if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }
    }

    override fun onCreateSession(): Session = LyricsSession()
}

class LyricsSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = LyricsScreen(carContext)
}
