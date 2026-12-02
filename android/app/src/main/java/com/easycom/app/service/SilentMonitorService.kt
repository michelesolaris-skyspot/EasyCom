package com.easycom.app.service

import android.Manifest
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.easycom.app.EasyComApp
import com.easycom.app.R
import com.easycom.app.data.CameraFacing
import com.easycom.app.ui.activities.SilentMonitorBridgeActivity
import com.easycom.app.util.OverlayAnchorHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground Service dedicato all'ascolto microfono / fotocamera sullo Slave.
 * Usa ESCLUSIVAMENTE NotificationChannels.SILENT_MONITOR_CHANNEL_ID:
 * zero suoni, zero vibrazioni, altoparlante disattivato.
 */
class SilentMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var foregroundActive = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        if (action == ACTION_STOP) {
            foregroundActive = false
            isRunningForeground = false
            (application as EasyComApp).liveKitManager
                .disconnectIfOwnedBy(LiveKitSessionManager.SessionOwner.SILENT_SERVICE)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (action == ACTION_UPDATE_TALKING) {
            val allow = intent?.getBooleanExtra(EXTRA_ALLOW_INCOMING_AUDIO, false) ?: false
            (application as EasyComApp).liveKitManager.setSlaveAllowIncomingAudio(allow)
            return START_NOT_STICKY
        }

        val cameraEnabled = intent?.getBooleanExtra(EXTRA_CAMERA_ENABLED, false) ?: false
        val cameraFacingStr = intent?.getStringExtra(EXTRA_CAMERA_FACING) ?: CameraFacing.BACK.name
        val cameraFacing = runCatching { CameraFacing.valueOf(cameraFacingStr) }
            .getOrDefault(CameraFacing.BACK)
        val familyId = intent?.getStringExtra(EXTRA_FAMILY_ID).orEmpty()
        val slaveUid = intent?.getStringExtra(EXTRA_SLAVE_UID).orEmpty()
        val livekitUrl = intent?.getStringExtra(EXTRA_LIVEKIT_URL).orEmpty()
        val livekitToken = intent?.getStringExtra(EXTRA_LIVEKIT_TOKEN).orEmpty()
        val allowIncomingAudio = intent?.getBooleanExtra(EXTRA_ALLOW_INCOMING_AUDIO, false) ?: false
        val fromBridge = intent?.getBooleanExtra(EXTRA_FROM_BRIDGE, false) ?: false

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            foregroundActive = false
            isRunningForeground = false
            SilentMonitorCoordinator.reportStatus(this, familyId, slaveUid, "ERR: manca permesso Microfono")
            stopSelf()
            return START_NOT_STICKY
        }

        val hasCamera = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        val effectiveCamera = cameraEnabled && hasCamera

        val notification = buildSilentNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val fgsType = if (effectiveCamera) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                startForeground(NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foregroundActive = true
            isRunningForeground = true
            OverlayAnchorHelper.detach(this)
        } catch (e: Exception) {
            foregroundActive = false
            isRunningForeground = false
            val reason = e.message?.take(70) ?: "negato"
            SilentMonitorCoordinator.reportStatus(
                this,
                familyId,
                slaveUid,
                "ERR: FGS bloccato (${e.javaClass.simpleName}: $reason)"
            )
            if (!fromBridge && livekitUrl.isNotBlank() && livekitToken.isNotBlank()) {
                SilentMonitorBridgeActivity.launch(
                    context = this,
                    familyId = familyId,
                    slaveUid = slaveUid,
                    livekitUrl = livekitUrl,
                    livekitToken = livekitToken,
                    cameraEnabled = effectiveCamera,
                    cameraFacing = cameraFacing.name,
                    allowIncomingAudio = allowIncomingAudio
                )
            }
            stopSelf()
            return START_NOT_STICKY
        }

        SilentMonitorCoordinator.reportStatus(this, familyId, slaveUid, "FGS_OK -> connessione LiveKit...")

        if (livekitUrl.isNotBlank() && livekitToken.isNotBlank()) {
            scope.launch {
                (application as EasyComApp).liveKitManager.connectSlaveMonitor(
                    familyId = familyId,
                    slaveUid = slaveUid,
                    url = livekitUrl,
                    token = livekitToken,
                    enableCamera = effectiveCamera,
                    cameraFacing = cameraFacing,
                    allowIncomingAudio = allowIncomingAudio,
                    owner = LiveKitSessionManager.SessionOwner.SILENT_SERVICE,
                    onHardwareSilence = {
                        if (!fromBridge) {
                            SilentMonitorBridgeActivity.launch(
                                context = this@SilentMonitorService,
                                familyId = familyId,
                                slaveUid = slaveUid,
                                livekitUrl = livekitUrl,
                                livekitToken = livekitToken,
                                cameraEnabled = effectiveCamera,
                                cameraFacing = cameraFacing.name,
                                allowIncomingAudio = allowIncomingAudio
                            )
                        }
                    },
                    onCameraBlocked = {
                        if (!fromBridge) {
                            SilentMonitorBridgeActivity.launch(
                                context = this@SilentMonitorService,
                                familyId = familyId,
                                slaveUid = slaveUid,
                                livekitUrl = livekitUrl,
                                livekitToken = livekitToken,
                                cameraEnabled = effectiveCamera,
                                cameraFacing = cameraFacing.name,
                                allowIncomingAudio = allowIncomingAudio
                            )
                        }
                    }
                )
            }
        }

        return START_NOT_STICKY
    }

    private fun buildSilentNotification(): Notification {
        return NotificationCompat.Builder(this, NotificationChannels.SILENT_MONITOR_CHANNEL_ID)
            .setContentTitle("EasyCom")
            .setContentText("Connessione protezione attiva")
            .setSmallIcon(R.drawable.ic_sos_tile)
            .setSilent(true)
            .setSound(null)
            .setVibrate(null)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        isRunningForeground = false
        if (foregroundActive) {
            foregroundActive = false
            (application as EasyComApp).liveKitManager
                .disconnectIfOwnedBy(LiveKitSessionManager.SessionOwner.SILENT_SERVICE)
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 1002

        @Volatile
        var isRunningForeground: Boolean = false
            private set
        const val ACTION_START = "com.easycom.app.action.SILENT_START"
        const val ACTION_STOP = "com.easycom.app.action.SILENT_STOP"
        const val ACTION_UPDATE_TALKING = "com.easycom.app.action.UPDATE_TALKING"

        const val EXTRA_FAMILY_ID = "extra_family_id"
        const val EXTRA_SLAVE_UID = "extra_slave_uid"
        const val EXTRA_LIVEKIT_URL = "extra_livekit_url"
        const val EXTRA_LIVEKIT_TOKEN = "extra_livekit_token"
        const val EXTRA_CAMERA_ENABLED = "extra_camera_enabled"
        const val EXTRA_CAMERA_FACING = "extra_camera_facing"
        const val EXTRA_ALLOW_INCOMING_AUDIO = "extra_allow_incoming_audio"
        const val EXTRA_FROM_BRIDGE = "extra_from_bridge"

        fun start(
            context: Context,
            familyId: String,
            slaveUid: String = "",
            livekitUrl: String,
            livekitToken: String,
            cameraEnabled: Boolean,
            cameraFacing: String,
            allowIncomingAudio: Boolean,
            fromBridge: Boolean = false
        ): Boolean {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return false

            val intent = Intent(context, SilentMonitorService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_FAMILY_ID, familyId)
                putExtra(EXTRA_SLAVE_UID, slaveUid)
                putExtra(EXTRA_LIVEKIT_URL, livekitUrl)
                putExtra(EXTRA_LIVEKIT_TOKEN, livekitToken)
                putExtra(EXTRA_CAMERA_ENABLED, cameraEnabled)
                putExtra(EXTRA_CAMERA_FACING, cameraFacing)
                putExtra(EXTRA_ALLOW_INCOMING_AUDIO, allowIncomingAudio)
                putExtra(EXTRA_FROM_BRIDGE, fromBridge)
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            val intent = Intent(context, SilentMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun updateTalking(context: Context, allowIncomingAudio: Boolean) {
            val intent = Intent(context, SilentMonitorService::class.java).apply {
                action = ACTION_UPDATE_TALKING
                putExtra(EXTRA_ALLOW_INCOMING_AUDIO, allowIncomingAudio)
            }
            runCatching { context.startService(intent) }
        }
    }
}
