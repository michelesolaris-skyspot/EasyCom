package com.easycom.app.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.easycom.app.EasyComApp
import com.easycom.app.R
import com.easycom.app.data.TrackingMode
import com.easycom.app.ui.activities.MasterSosActivity
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class EasyComMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = applicationContext as EasyComApp
        CoroutineScope(Dispatchers.IO).launch {
            val settings = app.prefs.getCurrent()
            if (settings.familyId.isNotBlank()) {
                runCatching { app.repository.registerFcmToken(settings.familyId, settings.role) }
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val command = data["command"] ?: return

        when (command) {
            "WAKE" -> {
                val ts = data["timestamp"]?.toLongOrNull() ?: System.currentTimeMillis()
                SilentMonitorCoordinator.handleWakeCommand(this, ts)
            }
            "LISTEN_SILENT", "CAMERA_SILENT" -> handleSilentMonitorCommand(data)
            "STOP_SESSION" -> {
                val familyId = data["familyId"].orEmpty()
                val slaveUid = data["slaveUid"].orEmpty()
                SilentMonitorCoordinator.handleStopCommand(this, familyId, slaveUid)
            }
            "SET_MASTER_TALKING" -> {
                val talking = data["masterTalking"]?.toBoolean() ?: false
                (applicationContext as? EasyComApp)?.liveKitManager?.setSlaveAllowIncomingAudio(talking)
            }
            "SET_TRACKING_MODE" -> {
                val modeStr = data["trackingMode"] ?: "ADAPTIVE"
                val mode = runCatching { TrackingMode.valueOf(modeStr) }.getOrDefault(TrackingMode.ADAPTIVE)
                val app = applicationContext as EasyComApp
                CoroutineScope(Dispatchers.IO).launch {
                    app.prefs.setTrackingMode(mode)
                }
            }
            "PING_TEST" -> showSimpleAlertNotification(
                "Test EasyCom Riuscito",
                "Il collegamento push prioritario con il Master funziona correttamente."
            )
            "SOS" -> handleMasterSos(data)
            "ALERT_BATTERY", "ALERT_GEOFENCE", "ALERT_GPS_OFF" -> {
                showSimpleAlertNotification(
                    data["title"] ?: "Avviso EasyCom",
                    data["body"] ?: ""
                )
            }
        }
    }

    private fun handleSilentMonitorCommand(data: Map<String, String>) {
        val familyId = data["familyId"].orEmpty()
        val slaveUid = data["slaveUid"].orEmpty()
        val roomId = data["roomId"].orEmpty()
        val livekitUrl = data["livekitUrl"].orEmpty()
        val livekitToken = data["livekitToken"].orEmpty()
        val cameraEnabled = data["cameraEnabled"]?.toBoolean() ?: false
        val cameraFacing = data["cameraFacing"] ?: "BACK"
        val masterTalking = data["masterTalking"]?.toBoolean() ?: false

        SilentMonitorCoordinator.handleMonitorCommand(
            context = this,
            familyId = familyId,
            slaveUid = slaveUid,
            roomId = roomId,
            livekitUrl = livekitUrl,
            livekitToken = livekitToken,
            cameraEnabled = cameraEnabled,
            cameraFacing = cameraFacing,
            masterTalking = masterTalking,
            source = "FCM"
        )
    }

    private fun handleMasterSos(data: Map<String, String>) {
        val slaveName = data["slaveName"].orEmpty().ifBlank { "Protetto" }
        val sosIntent = Intent(this, MasterSosActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(SilentMonitorService.EXTRA_FAMILY_ID, data["familyId"].orEmpty())
            putExtra(SilentMonitorService.EXTRA_LIVEKIT_URL, data["livekitUrl"].orEmpty())
            putExtra(SilentMonitorService.EXTRA_LIVEKIT_TOKEN, data["livekitToken"].orEmpty())
            putExtra("slaveName", slaveName)
            putExtra("lat", data["lat"].orEmpty())
            putExtra("lon", data["lon"].orEmpty())
            putExtra("batteryPct", data["batteryPct"].orEmpty())
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            203,
            sosIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, NotificationChannels.SOS_EMERGENCY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sos_tile)
            .setContentTitle("EMERGENZA SOS DA ${slaveName.uppercase()}!")
            .setContentText("Tocca subito per aprire audio bidirezionale e mappa")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setAutoCancel(true)
            .build()

        getSystemService(NotificationManager::class.java)?.notify(2003, notification)
        runCatching { startActivity(sosIntent) }
    }

    private fun showSimpleAlertNotification(title: String, body: String) {
        val notification = NotificationCompat.Builder(this, NotificationChannels.ALERTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sos_tile)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        getSystemService(NotificationManager::class.java)
            ?.notify((System.currentTimeMillis() % 10000).toInt() + 3000, notification)
    }
}
