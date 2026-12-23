package com.testiauto.media

import android.service.notification.NotificationListenerService

/**
 * Non legge né mostra nessuna notifica.
 * Android permette di vedere le sessioni multimediali degli altri player (Spotify, YouTube Music…)
 * solo alle app che hanno l'"accesso alle notifiche": questo servizio esiste solo per quel permesso.
 */
class MediaListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        MediaTracker.retryIfNeeded()
        // Basta che il permesso sia attivo: restare collegati terrebbe l'app sempre in memoria
        // e la sveglierebbe a ogni notifica del telefono.
        requestUnbind()
    }
}
