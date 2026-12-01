package com.easycom.app.ui.activities

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationCompat
import androidx.lifecycle.lifecycleScope
import com.easycom.app.EasyComApp
import com.easycom.app.R
import com.easycom.app.service.NotificationChannels
import com.easycom.app.service.SilentMonitorCoordinator
import com.easycom.app.service.SilentMonitorService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Ponte silenzioso per la Strategia Ibrida quando lo schermo del Redmi è spento
 * o quando Android 14/15 blocca l'avvio del microfono dal background.
 * Non emette alcun suono o vibrazione: porta l'app in foreground finché LiveKit
 * non ha connesso la stanza e aperto il microfono, poi si chiude subito.
 */
class SilentMonitorBridgeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        val familyId = intent.getStringExtra(SilentMonitorService.EXTRA_FAMILY_ID).orEmpty()
        val slaveUid = intent.getStringExtra(SilentMonitorService.EXTRA_SLAVE_UID).orEmpty()
        val livekitUrl = intent.getStringExtra(SilentMonitorService.EXTRA_LIVEKIT_URL).orEmpty()
        val livekitToken = intent.getStringExtra(SilentMonitorService.EXTRA_LIVEKIT_TOKEN).orEmpty()
        val cameraEnabled = intent.getBooleanExtra(SilentMonitorService.EXTRA_CAMERA_ENABLED, false)
        val cameraFacing = intent.getStringExtra(SilentMonitorService.EXTRA_CAMERA_FACING) ?: "BACK"
        val allowIncomingAudio = intent.getBooleanExtra(SilentMonitorService.EXTRA_ALLOW_INCOMING_AUDIO, false)

        SilentMonitorCoordinator.reportStatus(this, familyId, slaveUid, "BRIDGE_OPENED")

        if (livekitUrl.isNotBlank() && livekitToken.isNotBlank()) {
            SilentMonitorService.start(
                context = this,
                familyId = familyId,
                slaveUid = slaveUid,
                livekitUrl = livekitUrl,
                livekitToken = livekitToken,
                cameraEnabled = cameraEnabled,
                cameraFacing = cameraFacing,
                allowIncomingAudio = allowIncomingAudio,
                fromBridge = true
            )
        }

        getSystemService(NotificationManager::class.java)?.cancel(BRIDGE_NOTIFICATION_ID)

        val liveKitManager = (application as EasyComApp).liveKitManager
        lifecycleScope.launch {
            withTimeoutOrNull(6_000L) {
                liveKitManager.uiState.first { (it.connected && it.micEnabled) || it.error != null }
            }
            delay(250L)
            finish()
        }
    }

    companion object {
        private const val BRIDGE_NOTIFICATION_ID = 2002

        fun launch(
            context: Context,
            familyId: String,
            slaveUid: String = "",
            livekitUrl: String,
            livekitToken: String,
            cameraEnabled: Boolean,
            cameraFacing: String,
            allowIncomingAudio: Boolean
        ) {
            val bridgeIntent = Intent(context, SilentMonitorBridgeActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(SilentMonitorService.EXTRA_FAMILY_ID, familyId)
                putExtra(SilentMonitorService.EXTRA_SLAVE_UID, slaveUid)
                putExtra(SilentMonitorService.EXTRA_LIVEKIT_URL, livekitUrl)
                putExtra(SilentMonitorService.EXTRA_LIVEKIT_TOKEN, livekitToken)
                putExtra(SilentMonitorService.EXTRA_CAMERA_ENABLED, cameraEnabled)
                putExtra(SilentMonitorService.EXTRA_CAMERA_FACING, cameraFacing)
                putExtra(SilentMonitorService.EXTRA_ALLOW_INCOMING_AUDIO, allowIncomingAudio)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                202,
                bridgeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val silentNotification = NotificationCompat.Builder(
                context,
                NotificationChannels.SILENT_MONITOR_CHANNEL_ID
            )
                .setSmallIcon(R.drawable.ic_sos_tile)
                .setContentTitle("EasyCom")
                .setContentText("Servizio attivo")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setSilent(true)
                .setSound(null)
                .setVibrate(null)
                .setFullScreenIntent(pendingIntent, true)
                .setAutoCancel(true)
                .build()

            context.getSystemService(NotificationManager::class.java)
                ?.notify(BRIDGE_NOTIFICATION_ID, silentNotification)
            runCatching { context.startActivity(bridgeIntent) }
        }
    }
}
