package com.easycom.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.easycom.app.EasyComApp
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GeofenceBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return

        val transition = event.geofenceTransition
        val label = when (transition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> "Ingresso in zona sicura"
            Geofence.GEOFENCE_TRANSITION_EXIT -> "Uscita da zona sicura"
            else -> return
        }

        val zoneNames = event.triggeringGeofences?.joinToString(", ") { it.requestId }.orEmpty()
        if (zoneNames.isBlank()) return

        val pendingResult = goAsync()
        val app = context.applicationContext as EasyComApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val familyId = app.prefs.getCurrent().familyId
                if (familyId.isNotBlank()) {
                    app.repository.sendSlaveAlert(
                        familyId = familyId,
                        alertType = "ALERT_GEOFENCE",
                        title = "$label: $zoneNames",
                        body = "Rilevato movimento nella zona '$zoneNames'."
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
