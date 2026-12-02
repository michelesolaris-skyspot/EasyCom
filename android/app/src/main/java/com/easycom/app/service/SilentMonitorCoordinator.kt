package com.easycom.app.service

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.easycom.app.EasyComApp
import com.easycom.app.R
import com.easycom.app.data.CameraFacing
import com.easycom.app.ui.activities.SilentMonitorBridgeActivity
import com.easycom.app.ui.activities.WakeAlarmActivity
import com.easycom.app.util.OverlayAnchorHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Coordina in modo deduplicato i comandi in arrivo su doppio canale (FCM + Realtime Database),
 * garantendo che ogni richiesta venga eseguita una sola volta e riportando lo stato al Master.
 */
object SilentMonitorCoordinator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastHandledRoomId: String = ""

    @Volatile
    private var lastHandledWakeTs: Long = 0L

    fun hasActiveMonitor(): Boolean = lastHandledRoomId.isNotBlank()

    fun reportStatus(context: Context, familyId: String, slaveUid: String, status: String) {
        if (familyId.isBlank() || slaveUid.isBlank()) return
        val app = context.applicationContext as? EasyComApp ?: return
        scope.launch {
            app.repository.updateSlaveMonitorStatus(familyId, slaveUid, status)
        }
    }

    @Synchronized
    fun handleMonitorCommand(
        context: Context,
        familyId: String,
        slaveUid: String,
        roomId: String,
        livekitUrl: String,
        livekitToken: String,
        cameraEnabled: Boolean,
        cameraFacing: String,
        masterTalking: Boolean,
        source: String
    ) {
        if (roomId.isBlank() || livekitUrl.isBlank() || livekitToken.isBlank()) return
        if (roomId == lastHandledRoomId) return
        lastHandledRoomId = roomId

        reportStatus(context, familyId, slaveUid, "$source: comando ricevuto")

        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            reportStatus(context, familyId, slaveUid, "ERR: manca permesso Microfono")
            return
        }

        val pm = context.getSystemService(PowerManager::class.java)
        val isScreenOn = pm?.isInteractive ?: false
        val canOverlay = Settings.canDrawOverlays(context)

        // Mantieni sveglia la CPU per 8s affinché Mic-FGS/Overlay/Bridge completino l'avvio
        runCatching {
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "EasyCom:MonitorWake")
                ?.acquire(8_000L)
        }

        // Tier 1: LocationTrackingService ha già il permesso MICROPHONE (e CAMERA) FGS attivo in foreground
        val tier1Ready = if (cameraEnabled) {
            LocationTrackingService.isCameraFgsActive
        } else {
            LocationTrackingService.isMicrophoneFgsActive
        }
        if (tier1Ready) {
            val facingEnum = runCatching { CameraFacing.valueOf(cameraFacing) }.getOrDefault(CameraFacing.BACK)
            reportStatus(
                context,
                familyId,
                slaveUid,
                "$source: avvio diretto via ${if (cameraEnabled) "Cam+Mic-FGS" else "Mic-FGS"}..."
            )
            val started = LocationTrackingService.startMonitorIfReady(
                familyId = familyId,
                slaveUid = slaveUid,
                livekitUrl = livekitUrl,
                livekitToken = livekitToken,
                cameraEnabled = cameraEnabled,
                cameraFacing = facingEnum,
                allowIncomingAudio = masterTalking,
                onHardwareBlocked = {
                    SilentMonitorBridgeActivity.launch(
                        context = context,
                        familyId = familyId,
                        slaveUid = slaveUid,
                        livekitUrl = livekitUrl,
                        livekitToken = livekitToken,
                        cameraEnabled = cameraEnabled,
                        cameraFacing = cameraFacing,
                        allowIncomingAudio = masterTalking
                    )
                }
            )
            if (started) return
        }

        // Tier 2A: finestra Overlay 1x1 visibile per soddisfare il controllo Android 15 prima di startForeground
        if (canOverlay) {
            reportStatus(context, familyId, slaveUid, "$source: ancoraggio Overlay -> avvio FGS...")
            OverlayAnchorHelper.attachAndRun(context) {
                val started = SilentMonitorService.start(
                    context = context,
                    familyId = familyId,
                    slaveUid = slaveUid,
                    livekitUrl = livekitUrl,
                    livekitToken = livekitToken,
                    cameraEnabled = cameraEnabled,
                    cameraFacing = cameraFacing,
                    allowIncomingAudio = masterTalking,
                    fromBridge = false
                )
                if (!started) {
                    SilentMonitorBridgeActivity.launch(
                        context = context,
                        familyId = familyId,
                        slaveUid = slaveUid,
                        livekitUrl = livekitUrl,
                        livekitToken = livekitToken,
                        cameraEnabled = cameraEnabled,
                        cameraFacing = cameraFacing,
                        allowIncomingAudio = masterTalking
                    )
                }
            }
            return
        }

        // Tier 2B: schermo acceso senza overlay o fallback completo tramite BridgeActivity
        if (isScreenOn) {
            val startedDirectly = SilentMonitorService.start(
                context = context,
                familyId = familyId,
                slaveUid = slaveUid,
                livekitUrl = livekitUrl,
                livekitToken = livekitToken,
                cameraEnabled = cameraEnabled,
                cameraFacing = cameraFacing,
                allowIncomingAudio = masterTalking,
                fromBridge = false
            )
            if (!startedDirectly) {
                SilentMonitorBridgeActivity.launch(
                    context = context,
                    familyId = familyId,
                    slaveUid = slaveUid,
                    livekitUrl = livekitUrl,
                    livekitToken = livekitToken,
                    cameraEnabled = cameraEnabled,
                    cameraFacing = cameraFacing,
                    allowIncomingAudio = masterTalking
                )
            }
        } else {
            reportStatus(context, familyId, slaveUid, "$source: avvio Bridge screen-off...")
            SilentMonitorBridgeActivity.launch(
                context = context,
                familyId = familyId,
                slaveUid = slaveUid,
                livekitUrl = livekitUrl,
                livekitToken = livekitToken,
                cameraEnabled = cameraEnabled,
                cameraFacing = cameraFacing,
                allowIncomingAudio = masterTalking
            )
        }
    }

    @Synchronized
    fun handleStopCommand(context: Context, familyId: String, slaveUid: String) {
        lastHandledRoomId = ""
        LocationTrackingService.stopAudioMonitor()
        SilentMonitorService.stop(context)
        SilentMonitorBridgeActivity.finishIfOpen()
        OverlayAnchorHelper.detach(context)
        (context.applicationContext as? EasyComApp)?.liveKitManager?.disconnect()
        reportStatus(context, familyId, slaveUid, "STOPPED")
    }

    @Synchronized
    fun handleWakeCommand(context: Context, startedAt: Long) {
        if (startedAt > 0L && startedAt == lastHandledWakeTs) return
        if (startedAt > 0L) lastHandledWakeTs = startedAt

        val intent = Intent(context, WakeAlarmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            201,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, NotificationChannels.WAKE_ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sos_tile)
            .setContentTitle("Richiesta di contatto dal Genitore")
            .setContentText("Tocca per rispondere subito")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setAutoCancel(true)
            .build()

        context.getSystemService(NotificationManager::class.java)?.notify(2001, notification)
        runCatching { context.startActivity(intent) }
    }
}
