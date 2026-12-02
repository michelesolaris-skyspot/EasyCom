package com.easycom.app.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.easycom.app.EasyComApp
import com.easycom.app.R
import com.easycom.app.data.AppRole
import com.easycom.app.data.CameraFacing
import com.easycom.app.data.GeofenceZone
import com.easycom.app.data.SessionType
import com.easycom.app.data.SlaveState
import com.easycom.app.data.TrackingMode
import com.easycom.app.ui.MainActivity
import com.easycom.app.util.PermissionHealthChecker
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class LocationTrackingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var geofencingClient: GeofencingClient

    private var currentMode = TrackingMode.ADAPTIVE
    private var currentSessionType = SessionType.NONE
    private var currentIntervalMs = TrackingIntervalCalculator.INTERVAL_STATIONARY_MS
    private var familyId = ""
    private var slaveUid = ""
    private var lastLocation: Location? = null
    private var alertedBattery15 = false
    private var alertedBattery5 = false
    private var alertedGpsOff = false
    private var observeJob: Job? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            lastLocation = location
            publishUpdate(location)
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        geofencingClient = LocationServices.getGeofencingClient(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!hasLocationPermission(this)) {
            isMicrophoneFgsActive = false
            isCameraFgsActive = false
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        val hasMic = hasMicPermission(this)
        val hasCam = hasCameraPermission(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val camMicStarted = if (hasMic && hasCam) {
                try {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                    )
                    true
                } catch (_: Exception) {
                    false
                }
            } else {
                false
            }

            if (camMicStarted) {
                isMicrophoneFgsActive = true
                isCameraFgsActive = true
            } else {
                isCameraFgsActive = false
                val micStarted = if (hasMic) {
                    try {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                        )
                        true
                    } catch (_: Exception) {
                        false
                    }
                } else {
                    false
                }
                isMicrophoneFgsActive = micStarted
                if (!micStarted) {
                    try {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                        )
                    } catch (_: Exception) {
                        stopSelf()
                        return START_NOT_STICKY
                    }
                }
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
                isMicrophoneFgsActive = hasMic
                isCameraFgsActive = hasCam
            } catch (_: Exception) {
                isMicrophoneFgsActive = false
                isCameraFgsActive = false
                stopSelf()
                return START_NOT_STICKY
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
            isMicrophoneFgsActive = hasMic
            isCameraFgsActive = hasCam
        }

        startObservingAndTracking()
        return START_STICKY
    }

    private fun startObservingAndTracking() {
        observeJob?.cancel()
        val app = application as EasyComApp
        val prefs = app.prefs
        val repo = app.repository

        observeJob = scope.launch {
            val settings = prefs.getCurrent()
            if (settings.role != AppRole.SLAVE || settings.familyId.isBlank()) {
                stopSelf()
                return@launch
            }
            familyId = settings.familyId
            slaveUid = settings.slaveUid.ifBlank { repo.currentUserUid().orEmpty() }
            if (slaveUid.isBlank()) {
                slaveUid = runCatching { repo.ensureAnonymousSignedIn() }.getOrDefault("")
            }
            if (slaveUid.isBlank()) {
                stopSelf()
                return@launch
            }

            currentMode = settings.trackingMode
            runCatching { repo.registerFcmToken(familyId, AppRole.SLAVE) }

            restartLocationUpdates(
                TrackingIntervalCalculator.computeIntervalMs(currentMode, currentSessionType, false)
            )

            launch {
                var lastMasterTalking: Boolean? = null
                repo.observeSingleSlave(familyId, slaveUid).collect { device ->
                    val session = device.activeSession
                    currentSessionType = session.type
                    currentMode = device.trackingMode
                    val desired = TrackingIntervalCalculator.computeIntervalMs(
                        currentMode,
                        currentSessionType,
                        (lastLocation?.speed ?: 0f) > 0.8f
                    )
                    if (desired != currentIntervalMs) {
                        restartLocationUpdates(desired)
                    }

                    // Canale 2 (RTDB live): attiva Ascolto / Video / Risveglio anche se FCM ritarda
                    val now = System.currentTimeMillis()
                    val ageMs = now - session.startedAt
                    if ((session.type == SessionType.LISTEN_SILENT || session.type == SessionType.CAMERA_SILENT) &&
                        session.slaveLivekitUrl.isNotBlank() &&
                        session.slaveLivekitToken.isNotBlank() &&
                        ageMs in 0..120_000L
                    ) {
                        SilentMonitorCoordinator.handleMonitorCommand(
                            context = this@LocationTrackingService,
                            familyId = familyId,
                            slaveUid = slaveUid,
                            roomId = session.roomId,
                            livekitUrl = session.slaveLivekitUrl,
                            livekitToken = session.slaveLivekitToken,
                            cameraEnabled = session.cameraEnabled,
                            cameraFacing = session.cameraFacing.name,
                            masterTalking = session.masterTalking,
                            source = "RTDB"
                        )
                    } else if (session.type == SessionType.WAKE && ageMs in 0..45_000L) {
                        SilentMonitorCoordinator.handleWakeCommand(
                            this@LocationTrackingService,
                            session.startedAt
                        )
                    } else if (session.type == SessionType.NONE && SilentMonitorCoordinator.hasActiveMonitor()) {
                        SilentMonitorCoordinator.handleStopCommand(
                            this@LocationTrackingService,
                            familyId,
                            slaveUid
                        )
                    }

                    if (lastMasterTalking != null && lastMasterTalking != session.masterTalking) {
                        (application as EasyComApp).liveKitManager
                            .setSlaveAllowIncomingAudio(session.masterTalking)
                    }
                    lastMasterTalking = session.masterTalking
                }
            }

            launch {
                repo.observeGeofences(familyId).collectLatest { zones ->
                    registerGeofences(zones)
                }
            }

            // Sincronizza automaticamente eventuali cambi di PIN Genitore o nuovi numeri Master
            launch {
                repo.observeParentPinHash(familyId).collectLatest { pinHash ->
                    prefs.updateParentPin(pinHash)
                }
            }

            launch {
                repo.observeMasterPhones(familyId).collectLatest { phones ->
                    prefs.updateMasterPhones(phones)
                }
            }

            launch {
                prefs.settingsFlow.collectLatest { updated ->
                    if (updated.trackingMode != currentMode) {
                        currentMode = updated.trackingMode
                        val desired = TrackingIntervalCalculator.computeIntervalMs(
                            currentMode,
                            currentSessionType,
                            (lastLocation?.speed ?: 0f) > 0.8f
                        )
                        restartLocationUpdates(desired)
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun restartLocationUpdates(intervalMs: Long) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        currentIntervalMs = intervalMs
        fusedClient.removeLocationUpdates(locationCallback)

        val priority = if (intervalMs <= TrackingIntervalCalculator.INTERVAL_MOVING_MS) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        val request = LocationRequest.Builder(priority, intervalMs)
            .setMinUpdateIntervalMillis((intervalMs / 2).coerceAtLeast(5_000L))
            .build()

        fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
    }

    private fun publishUpdate(location: Location) {
        val fId = familyId
        val sUid = slaveUid
        if (fId.isBlank() || sUid.isBlank()) return
        val app = application as EasyComApp
        val repo = app.repository

        val (batteryPct, isCharging) = readBatteryStatus()
        val gpsEnabled = isGpsEnabled()
        val health = PermissionHealthChecker.check(this)

        val state = SlaveState(
            lat = location.latitude,
            lon = location.longitude,
            accuracyM = location.accuracy,
            speedMps = location.speed,
            locationTimestamp = location.time,
            batteryPct = batteryPct,
            isCharging = isCharging,
            gpsEnabled = gpsEnabled,
            networkType = readNetworkType(),
            lastHeartbeat = System.currentTimeMillis(),
            appPermissionsOk = health.allCriticalForSlaveGranted,
            missingPermissions = health.missingCriticalSlaveLabels.joinToString(", ")
        )

        val isMoving = location.speed > 0.8f
        val desiredInterval = TrackingIntervalCalculator.computeIntervalMs(
            currentMode,
            currentSessionType,
            isMoving
        )
        if (desiredInterval != currentIntervalMs) {
            restartLocationUpdates(desiredInterval)
        }

        scope.launch {
            runCatching { repo.publishSlaveState(fId, sUid, state) }

            if (batteryPct in 0..15 && !isCharging && !alertedBattery15) {
                alertedBattery15 = true
                repo.sendSlaveAlert(
                    fId,
                    "ALERT_BATTERY",
                    "Batteria al $batteryPct%",
                    "Il telefono è sceso sotto il 15% di carica."
                )
            } else if (batteryPct in 0..5 && !isCharging && !alertedBattery5) {
                alertedBattery5 = true
                repo.sendSlaveAlert(
                    fId,
                    "ALERT_BATTERY",
                    "Batteria CRITICA: $batteryPct%",
                    "Il telefono sta per spegnersi."
                )
            } else if (batteryPct > 20) {
                alertedBattery15 = false
                alertedBattery5 = false
            }

            if (!gpsEnabled && !alertedGpsOff) {
                alertedGpsOff = true
                repo.sendSlaveAlert(
                    fId,
                    "ALERT_GPS_OFF",
                    "GPS disattivato sullo Slave",
                    "La geolocalizzazione sul telefono protetto è stata disattivata."
                )
            } else if (gpsEnabled) {
                alertedGpsOff = false
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerGeofences(zones: List<GeofenceZone>) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val activeZones = zones.filter { it.enabled && it.name.isNotBlank() }
        val pendingIntent = geofencePendingIntent()
        geofencingClient.removeGeofences(pendingIntent)

        if (activeZones.isEmpty()) return

        val geofences = activeZones.map { zone ->
            Geofence.Builder()
                .setRequestId(zone.name)
                .setCircularRegion(zone.lat, zone.lon, zone.radiusM.coerceAtLeast(50f))
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                .build()
        }

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofences(geofences)
            .build()

        geofencingClient.addGeofences(request, pendingIntent)
    }

    private fun geofencePendingIntent(): PendingIntent {
        val intent = Intent(this, GeofenceBroadcastReceiver::class.java)
        return PendingIntent.getBroadcast(
            this,
            55,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }

    private fun readBatteryStatus(): Pair<Int, Boolean> {
        val status = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val plugged = status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return pct to (plugged != 0)
    }

    private fun isGpsEnabled(): Boolean {
        val lm = getSystemService(LocationManager::class.java) ?: return false
        return runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
    }

    private fun readNetworkType(): String {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return "OFFLINE"
        val network = cm.activeNetwork ?: return "OFFLINE"
        val caps = cm.getNetworkCapabilities(network) ?: return "OFFLINE"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "MOBILE"
            else -> "ONLINE"
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, NotificationChannels.TRACKING_CHANNEL_ID)
            .setContentTitle("EasyCom Protezione Attiva")
            .setContentText("Servizio di sicurezza e SOS pronto")
            .setSmallIcon(R.drawable.ic_sos_tile)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .build()
    }

    override fun onDestroy() {
        stopAudioMonitor()
        isMicrophoneFgsActive = false
        isCameraFgsActive = false
        activeInstance = null
        runCatching { fusedClient.removeLocationUpdates(locationCallback) }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 1001

        @Volatile
        var isMicrophoneFgsActive: Boolean = false
            private set

        @Volatile
        var isCameraFgsActive: Boolean = false
            private set

        @Volatile
        private var activeInstance: LocationTrackingService? = null

        fun hasMicPermission(context: Context): Boolean {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        }

        fun hasCameraPermission(context: Context): Boolean {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        }

        fun startMonitorIfReady(
            familyId: String,
            slaveUid: String,
            livekitUrl: String,
            livekitToken: String,
            cameraEnabled: Boolean,
            cameraFacing: CameraFacing,
            allowIncomingAudio: Boolean,
            onHardwareBlocked: () -> Unit
        ): Boolean {
            val service = activeInstance ?: return false
            if (!isMicrophoneFgsActive) return false
            if (cameraEnabled && !isCameraFgsActive) return false
            val app = service.application as EasyComApp
            service.scope.launch {
                app.liveKitManager.connectSlaveMonitor(
                    familyId = familyId,
                    slaveUid = slaveUid,
                    url = livekitUrl,
                    token = livekitToken,
                    enableCamera = cameraEnabled,
                    cameraFacing = cameraFacing,
                    allowIncomingAudio = allowIncomingAudio,
                    owner = LiveKitSessionManager.SessionOwner.LOCATION_SERVICE,
                    onHardwareSilence = onHardwareBlocked,
                    onCameraBlocked = onHardwareBlocked
                )
            }
            return true
        }

        fun stopAudioMonitor() {
            val service = activeInstance ?: return
            val app = service.application as EasyComApp
            app.liveKitManager.disconnectIfOwnedBy(LiveKitSessionManager.SessionOwner.LOCATION_SERVICE)
        }

        fun hasLocationPermission(context: Context): Boolean {
            val fine = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            return fine || coarse
        }

        fun start(context: Context): Boolean {
            if (!hasLocationPermission(context)) {
                return false
            }
            val intent = Intent(context, LocationTrackingService::class.java)
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }
    }
}
