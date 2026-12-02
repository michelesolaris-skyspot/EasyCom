package com.easycom.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager

object NotificationChannels {
    const val TRACKING_CHANNEL_ID = "tracking_service_channel"
    const val SILENT_MONITOR_CHANNEL_ID = "silent_monitor_channel_v3"
    const val WAKE_ALARM_CHANNEL_ID = "wake_alarm_channel"
    const val SOS_EMERGENCY_CHANNEL_ID = "sos_emergency_channel"
    const val ALERTS_CHANNEL_ID = "alerts_channel"

    fun createAll(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        // Rimuove il vecchio canale v1 che aveva IMPORTANCE_LOW (bloccava FullScreenIntent)
        runCatching { nm.deleteNotificationChannel("silent_monitor_channel") }
        runCatching { nm.deleteNotificationChannel("silent_monitor_channel_v2") }

        val tracking = NotificationChannel(
            TRACKING_CHANNEL_ID,
            "Protezione Attiva EasyCom",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Mantiene attivo il servizio di localizzazione e protezione"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }

        // IMPORTANCE_HIGH è obbligatorio su Android 10-15 perché FullScreenIntent si attivi a schermo spento,
        // ma rimane RIGOROSAMENTE silenzioso: zero suoni, zero vibrazione, zero luci.
        val silentMonitor = NotificationChannel(
            SILENT_MONITOR_CHANNEL_ID,
            "Connessione Silenziosa",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Canale silenzioso senza suoni o vibrazioni"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
        }

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val wakeAlarm = NotificationChannel(
            WAKE_ALARM_CHANNEL_ID,
            "Risveglio Genitore (Prioritario)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Suono di risveglio che supera Silenzioso e Non Disturbare"
            setSound(alarmSound, alarmAttrs)
            enableVibration(true)
            setBypassDnd(true)
        }

        val sosEmergency = NotificationChannel(
            SOS_EMERGENCY_CHANNEL_ID,
            "Emergenza SOS",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Allarme critico SOS dal telefono del bambino"
            setSound(alarmSound, alarmAttrs)
            enableVibration(true)
            setBypassDnd(true)
        }

        val alerts = NotificationChannel(
            ALERTS_CHANNEL_ID,
            "Avvisi di Stato e Zone Sicure",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifiche batteria scarica, GPS spento, zone sicure e soglia 90%"
            enableVibration(true)
        }

        nm.createNotificationChannels(
            listOf(tracking, silentMonitor, wakeAlarm, sosEmergency, alerts)
        )
    }
}
