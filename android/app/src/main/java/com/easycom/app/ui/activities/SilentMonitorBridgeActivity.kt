package com.easycom.app.ui.activities

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationCompat
import androidx.lifecycle.lifecycleScope
import com.easycom.app.EasyComApp
import com.easycom.app.R
import com.easycom.app.data.CameraFacing
import com.easycom.app.service.LiveKitSessionManager
import com.easycom.app.service.NotificationChannels
import com.easycom.app.service.SilentMonitorCoordinator
import com.easycom.app.service.SilentMonitorService
import com.easycom.app.util.OverlayAnchorHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference

/**
 * Ponte silenzioso multi-livello per Android 14/15 e HyperOS:
 * 1) Porta l'app in primo piano con focus/luminosità minima (0.01f).
 * 2) Tenta l'avvio di SilentMonitorService con retry (per dare tempo a Activity/WindowManager).
 * 3) Se HyperOS/Android nega ancora lo startForeground(MICROPHONE), avvia LiveKit direttamente
 *    dentro l'Activity in foreground (Tier 3) finché la sessione non viene chiusa dal Master.
 */
class SilentMonitorBridgeActivity : ComponentActivity() {

    private var startedFlow = false
    private var familyId: String = ""
    private var slaveUid: String = ""
    private var livekitUrl: String = ""
    private var livekitToken: String = ""
    private var cameraEnabled: Boolean = false
    private var cameraFacing: String = "BACK"
    private var allowIncomingAudio: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = WeakReference(this)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            screenBrightness = 0.01f
        }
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

        familyId = intent.getStringExtra(SilentMonitorService.EXTRA_FAMILY_ID).orEmpty()
        slaveUid = intent.getStringExtra(SilentMonitorService.EXTRA_SLAVE_UID).orEmpty()
        livekitUrl = intent.getStringExtra(SilentMonitorService.EXTRA_LIVEKIT_URL).orEmpty()
        livekitToken = intent.getStringExtra(SilentMonitorService.EXTRA_LIVEKIT_TOKEN).orEmpty()
        cameraEnabled = intent.getBooleanExtra(SilentMonitorService.EXTRA_CAMERA_ENABLED, false)
        cameraFacing = intent.getStringExtra(SilentMonitorService.EXTRA_CAMERA_FACING) ?: "BACK"
        allowIncomingAudio = intent.getBooleanExtra(SilentMonitorService.EXTRA_ALLOW_INCOMING_AUDIO, false)

        SilentMonitorCoordinator.reportStatus(this, familyId, slaveUid, "BRIDGE_OPENED")
        getSystemService(NotificationManager::class.java)?.cancel(BRIDGE_NOTIFICATION_ID)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            delay(700L)
            triggerBridgeStart()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            triggerBridgeStart()
        }
    }

    private fun triggerBridgeStart() {
        if (startedFlow || livekitUrl.isBlank() || livekitToken.isBlank()) return
        startedFlow = true

        val liveKitManager = (application as EasyComApp).liveKitManager
        lifecycleScope.launch {
            SilentMonitorCoordinator.reportStatus(
                this@SilentMonitorBridgeActivity,
                familyId,
                slaveUid,
                "BRIDGE: finestra visibile -> avvio FGS"
            )

            SilentMonitorService.start(
                context = this@SilentMonitorBridgeActivity,
                familyId = familyId,
                slaveUid = slaveUid,
                livekitUrl = livekitUrl,
                livekitToken = livekitToken,
                cameraEnabled = cameraEnabled,
                cameraFacing = cameraFacing,
                allowIncomingAudio = allowIncomingAudio,
                fromBridge = true
            )
            delay(500L)

            if (!SilentMonitorService.isRunningForeground) {
                SilentMonitorService.start(
                    context = this@SilentMonitorBridgeActivity,
                    familyId = familyId,
                    slaveUid = slaveUid,
                    livekitUrl = livekitUrl,
                    livekitToken = livekitToken,
                    cameraEnabled = cameraEnabled,
                    cameraFacing = cameraFacing,
                    allowIncomingAudio = allowIncomingAudio,
                    fromBridge = true
                )
                delay(500L)
            }

            if (SilentMonitorService.isRunningForeground) {
                withTimeoutOrNull(6_000L) {
                    liveKitManager.uiState.first {
                        (it.connected && (it.micEnabled || cameraEnabled) && (!cameraEnabled || it.cameraEnabled)) ||
                            it.error != null
                    }
                }
                delay(300L)
                finish()
                return@launch
            }

            // Tier 3 Fallback: FGS bloccato anche in primo piano -> collega microfono direttamente dall'Activity
            SilentMonitorCoordinator.reportStatus(
                this@SilentMonitorBridgeActivity,
                familyId,
                slaveUid,
                "BRIDGE: FGS negato -> avvio diretto in Activity..."
            )
            val facing = runCatching { CameraFacing.valueOf(cameraFacing) }.getOrDefault(CameraFacing.BACK)
            liveKitManager.connectSlaveMonitor(
                familyId = familyId,
                slaveUid = slaveUid,
                url = livekitUrl,
                token = livekitToken,
                enableCamera = cameraEnabled,
                cameraFacing = facing,
                allowIncomingAudio = allowIncomingAudio,
                owner = LiveKitSessionManager.SessionOwner.BRIDGE_ACTIVITY
            )
            // Mantieni aperta l'Activity finché la sessione è gestita da BRIDGE_ACTIVITY
            liveKitManager.uiState.first {
                !it.connected && liveKitManager.currentOwner != LiveKitSessionManager.SessionOwner.BRIDGE_ACTIVITY
            }
            if (!isFinishing) {
                finish()
            }
        }
    }

    override fun onDestroy() {
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        OverlayAnchorHelper.detach(this)
        (application as EasyComApp).liveKitManager
            .disconnectIfOwnedBy(LiveKitSessionManager.SessionOwner.BRIDGE_ACTIVITY)
        super.onDestroy()
    }

    companion object {
        private const val BRIDGE_NOTIFICATION_ID = 2002

        @Volatile
        private var activeInstance: WeakReference<SilentMonitorBridgeActivity>? = null

        fun finishIfOpen() {
            activeInstance?.get()?.let { activity ->
                activity.runOnUiThread {
                    if (!activity.isFinishing) {
                        activity.finish()
                    }
                }
            }
        }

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

            // Sveglia brevemente schermo e SystemUI su HyperOS per garantire il dispatch di FullScreenIntent
            runCatching {
                val pm = context.getSystemService(PowerManager::class.java)
                @Suppress("DEPRECATION")
                pm?.newWakeLock(
                    PowerManager.SCREEN_DIM_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                    "EasyCom:BridgeScreenWake"
                )?.acquire(6_000L)
            }

            // Il canale silent_monitor_channel_v3 ha già IMPORTANCE_HIGH senza suono né vibrazione;
            // non chiamare .setSilent(true) altrimenti Android/HyperOS blocca FullScreenIntent.
            val silentNotification = NotificationCompat.Builder(
                context,
                NotificationChannels.SILENT_MONITOR_CHANNEL_ID
            )
                .setSmallIcon(R.drawable.ic_sos_tile)
                .setContentTitle("EasyCom")
                .setContentText("Servizio attivo")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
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
