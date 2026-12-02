package com.easycom.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SpeakerPhone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import com.easycom.app.EasyComApp
import com.easycom.app.data.AppRole
import com.easycom.app.data.AuditEvent
import com.easycom.app.data.CameraFacing
import com.easycom.app.data.CommandResult
import com.easycom.app.data.EasyComSettings
import com.easycom.app.data.GeofenceZone
import com.easycom.app.data.InviteCodeResult
import com.easycom.app.data.MasterMember
import com.easycom.app.data.MasterState
import com.easycom.app.data.PinSecurity
import com.easycom.app.data.SessionType
import com.easycom.app.data.SlaveDevice
import com.easycom.app.data.TrackingMode
import com.easycom.app.data.UsageSnapshot
import com.easycom.app.util.QrCodeGenerator
import com.google.android.gms.location.LocationServices
import io.livekit.android.renderer.TextureViewRenderer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import livekit.org.webrtc.RendererCommon
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MasterHomeScreen(settings: EasyComSettings) {
    val context = LocalContext.current
    val app = context.applicationContext as EasyComApp
    val scope = rememberCoroutineScope()

    val slaves by remember(settings.familyId) {
        app.repository.observeAllSlaves(settings.familyId)
    }.collectAsState(initial = emptyList())

    val masters by remember(settings.familyId) {
        app.repository.observeMasters(settings.familyId)
    }.collectAsState(initial = emptyList())

    val geofences by remember(settings.familyId) {
        app.repository.observeGeofences(settings.familyId)
    }.collectAsState(initial = emptyList())

    val auditLog by remember(settings.familyId) {
        app.repository.observeAuditLog(settings.familyId)
    }.collectAsState(initial = emptyList())

    val usageSnapshot by remember(settings.familyId) {
        app.repository.observeCurrentMonthUsage(settings.familyId)
    }.collectAsState(initial = UsageSnapshot())

    val pinHintRemote by remember(settings.familyId) {
        app.repository.observeParentPinHint(settings.familyId)
    }.collectAsState(initial = settings.parentPinHint)

    val lkState by app.liveKitManager.uiState.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    // null = "Tutti" sulla mappa; se c'è un solo Slave si seleziona automaticamente per i comandi
    var selectedSlaveUid by remember { mutableStateOf<String?>(null) }

    val effectiveSelectedSlave: SlaveDevice? = remember(slaves, selectedSlaveUid) {
        slaves.firstOrNull { it.uid == selectedSlaveUid } ?: slaves.firstOrNull()
    }
    val showAllOnMap = selectedSlaveUid == null && slaves.size > 1

    var liveModeActive by remember { mutableStateOf(false) }
    var cameraFacing by remember { mutableStateOf(CameraFacing.BACK) }
    var masterTalking by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var inFlightCommand by remember { mutableStateOf<String?>(null) }
    var activeMediaMode by remember { mutableStateOf<String?>(null) }
    var showWakeConfirmDialog by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    var pendingQuotaBlocked by remember { mutableStateOf<CommandResult.QuotaBlocked?>(null) }
    var pendingBlockedAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {}

    LaunchedEffect(settings.familyId) {
        runCatching { app.repository.registerFcmToken(settings.familyId, AppRole.MASTER) }
        val permList = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permList.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val perms = permList.toTypedArray()
        val missing = perms.any {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing) {
            permLauncher.launch(perms)
        }
    }

    // Se un qualsiasi Slave è in SOS, pubblica la posizione di questo Master per GPS reciproco
    val anySosActive = slaves.any { it.activeSession.type == SessionType.SOS }
    LaunchedEffect(anySosActive, settings.familyId) {
        val myUid = app.repository.currentUserUid().orEmpty()
        if (anySosActive && settings.familyId.isNotBlank() && myUid.isNotBlank()) {
            val client = LocationServices.getFusedLocationProviderClient(context)
            while (true) {
                @SuppressLint("MissingPermission")
                val hasLoc = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                if (hasLoc) {
                    val loc = runCatching { client.lastLocation.await() }.getOrNull()
                    if (loc != null) {
                        runCatching {
                            app.repository.publishMasterState(
                                settings.familyId,
                                myUid,
                                MasterState(
                                    uid = myUid,
                                    name = settings.deviceName.ifBlank { "Genitore" },
                                    lat = loc.latitude,
                                    lon = loc.longitude,
                                    accuracyM = loc.accuracy,
                                    locationTimestamp = loc.time
                                )
                            )
                        }
                    }
                }
                delay(8_000L)
            }
        }
    }

    fun executeCommand(
        command: String,
        cameraEnabled: Boolean = false,
        facing: CameraFacing = cameraFacing,
        talking: Boolean = masterTalking,
        mode: TrackingMode = if (liveModeActive) TrackingMode.LIVE else TrackingMode.ADAPTIVE,
        connectMedia: Boolean = false
    ) {
        val target = effectiveSelectedSlave
        if (target == null) {
            statusBanner = "Nessuno Slave associato. Aggiungine uno dalla scheda 'Famiglia'."
            return
        }
        scope.launch {
            inFlightCommand = command
            statusBanner = "Invio $command a ${target.name}..."
            try {
                when (
                    val result = app.repository.sendCommand(
                        familyId = settings.familyId,
                        slaveUid = target.uid,
                        command = command,
                        cameraEnabled = cameraEnabled,
                        cameraFacing = facing,
                        masterTalking = talking,
                        trackingMode = mode
                    )
                ) {
                    is CommandResult.Success -> {
                        statusBanner = "$command inviato a ${target.name}."
                        if (connectMedia && result.livekitUrl.isNotBlank() && result.livekitToken.isNotBlank()) {
                            app.liveKitManager.connectMasterMonitor(
                                familyId = settings.familyId,
                                url = result.livekitUrl,
                                token = result.livekitToken,
                                enableMicInitially = talking
                            )
                        } else if (command == "STOP_SESSION") {
                            app.liveKitManager.disconnect()
                            masterTalking = false
                            activeMediaMode = null
                        }
                    }
                    is CommandResult.QuotaBlocked -> {
                        statusBanner = null
                        pendingQuotaBlocked = result
                        pendingBlockedAction = {
                            executeCommand(command, cameraEnabled, facing, talking, mode, connectMedia)
                        }
                    }
                    is CommandResult.Error -> {
                        statusBanner = "Errore: ${result.message}"
                    }
                }
            } finally {
                inFlightCommand = null
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "EasyCom Master",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            showWakeConfirmDialog = true
                        },
                        enabled = effectiveSelectedSlave != null,
                        border = BorderStroke(1.dp, Color(0xFFEF6C00)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = "Risveglio",
                            tint = Color(0xFFEF6C00),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            text = "Risveglio",
                            color = Color(0xFFE65100),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    val badgeColor = when {
                        usageSnapshot.blockedAt90 -> Color(0xFFD32F2F)
                        usageSnapshot.maxPercentUsed >= 75.0 -> Color(0xFFEF6C00)
                        else -> Color(0xFF2E7D32)
                    }
                    Text(
                        text = "Quota ${usageSnapshot.maxPercentUsed}%",
                        color = badgeColor,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.LocationOn, null) },
                    label = { Text("Mappa") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.GpsFixed, null) },
                    label = { Text("Zone") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Group, null) },
                    label = { Text("Famiglia") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.History, null) },
                    label = { Text("Registro") }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.Shield, null) },
                    label = { Text("Consumi") }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedTab) {
                0 -> MasterMapTab(
                    slaves = slaves,
                    selectedSlaveUid = selectedSlaveUid,
                    effectiveSelectedSlave = effectiveSelectedSlave,
                    showAllOnMap = showAllOnMap,
                    onSelectSlaveUid = { selectedSlaveUid = it },
                    geofences = geofences,
                    lkState = lkState,
                    app = app,
                    liveModeActive = liveModeActive,
                    masterTalking = masterTalking,
                    cameraFacing = cameraFacing,
                    statusBanner = statusBanner,
                    inFlightCommand = inFlightCommand,
                    activeMediaMode = activeMediaMode,
                    onToggleLiveMode = {
                        liveModeActive = !liveModeActive
                        val nextMode = if (liveModeActive) TrackingMode.LIVE else TrackingMode.ADAPTIVE
                        executeCommand("SET_TRACKING_MODE", mode = nextMode)
                    },
                    onListenSilent = {
                        masterTalking = false
                        activeMediaMode = "AUDIO"
                        executeCommand(
                            command = "LISTEN_SILENT",
                            cameraEnabled = false,
                            talking = false,
                            connectMedia = true
                        )
                    },
                    onCameraSilent = {
                        masterTalking = false
                        activeMediaMode = "VIDEO"
                        executeCommand(
                            command = "CAMERA_SILENT",
                            cameraEnabled = true,
                            facing = cameraFacing,
                            talking = false,
                            connectMedia = true
                        )
                    },
                    onToggleFacing = {
                        cameraFacing = if (cameraFacing == CameraFacing.BACK) {
                            CameraFacing.FRONT
                        } else {
                            CameraFacing.BACK
                        }
                        if (lkState.connected && activeMediaMode == "VIDEO") {
                            executeCommand(
                                command = "CAMERA_SILENT",
                                cameraEnabled = true,
                                facing = cameraFacing,
                                talking = masterTalking,
                                connectMedia = true
                            )
                        }
                    },
                    onToggleTalk = {
                        val nextTalk = !masterTalking
                        masterTalking = nextTalk
                        scope.launch {
                            app.liveKitManager.setLocalMicrophoneEnabled(nextTalk)
                            executeCommand("SET_MASTER_TALKING", talking = nextTalk)
                        }
                    },
                    onStopSession = { executeCommand("STOP_SESSION") }
                )
                1 -> GeofencesTab(
                    referenceSlave = effectiveSelectedSlave,
                    geofences = geofences,
                    onAddZone = { name, lat, lon, radius ->
                        scope.launch {
                            app.repository.saveGeofence(
                                settings.familyId,
                                GeofenceZone(name = name, lat = lat, lon = lon, radiusM = radius)
                            )
                        }
                    },
                    onDeleteZone = { zoneId ->
                        scope.launch {
                            app.repository.deleteGeofence(settings.familyId, zoneId)
                        }
                    }
                )
                2 -> FamilyManagementTab(
                    familyId = settings.familyId,
                    masters = masters,
                    slaves = slaves,
                    pinHint = pinHintRemote.ifBlank { settings.parentPinHint },
                    app = app
                )
                3 -> AuditLogTab(events = auditLog)
                4 -> QuotaGuardTab(
                    usage = usageSnapshot,
                    onToggleOverride = { allow ->
                        scope.launch {
                            app.repository.setQuotaOverride(settings.familyId, allow)
                        }
                    }
                )
            }
        }
    }

    val blocked = pendingQuotaBlocked
    if (blocked != null) {
        AlertDialog(
            onDismissRequest = { pendingQuotaBlocked = null },
            title = { Text("Soglia gratuita al ${blocked.percentUsed}%") },
            text = {
                Text(
                    "${blocked.message}\n\n" +
                        "Nota: il tasto SOS del bambino resta comunque sempre protetto dalla corsia riservata e dall'SMS fallback."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingQuotaBlocked = null
                        scope.launch {
                            app.repository.setQuotaOverride(settings.familyId, true)
                            pendingBlockedAction?.invoke()
                            pendingBlockedAction = null
                        }
                    }
                ) {
                    Text("Sblocca e procedi comunque")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        pendingQuotaBlocked = null
                        pendingBlockedAction = null
                        scope.launch {
                            app.repository.setQuotaOverride(settings.familyId, false)
                        }
                        statusBanner = "Funzioni ordinarie bloccate fino al 1° del mese."
                    }
                ) {
                    Text("Resta bloccato")
                }
            }
        )
    }

    if (showWakeConfirmDialog && effectiveSelectedSlave != null) {
        val targetName = effectiveSelectedSlave.name
        AlertDialog(
            onDismissRequest = { showWakeConfirmDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    tint = Color(0xFFEF6C00)
                )
            },
            title = { Text("Inviare allarme Risveglio?") },
            text = {
                Text(
                    "Farà suonare forte il telefono di $targetName anche se è in Silenzioso o Non Disturbare.\n\n" +
                        "Vuoi davvero attivare il Risveglio adesso?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showWakeConfirmDialog = false
                        executeCommand("WAKE")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF6C00))
                ) {
                    Text("Suona ora")
                }
            },
            dismissButton = {
                TextButton(onClick = { showWakeConfirmDialog = false }) {
                    Text("Annulla")
                }
            }
        )
    }
}

@Composable
private fun MasterMapTab(
    slaves: List<SlaveDevice>,
    selectedSlaveUid: String?,
    effectiveSelectedSlave: SlaveDevice?,
    showAllOnMap: Boolean,
    onSelectSlaveUid: (String?) -> Unit,
    geofences: List<GeofenceZone>,
    lkState: com.easycom.app.service.LiveKitUiState,
    app: EasyComApp,
    liveModeActive: Boolean,
    masterTalking: Boolean,
    cameraFacing: CameraFacing,
    statusBanner: String?,
    inFlightCommand: String?,
    activeMediaMode: String?,
    onToggleLiveMode: () -> Unit,
    onListenSilent: () -> Unit,
    onCameraSilent: () -> Unit,
    onToggleFacing: () -> Unit,
    onToggleTalk: () -> Unit,
    onStopSession: () -> Unit
) {
    var videoExpanded by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        if (slaves.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(2f)
                    .background(MaterialTheme.colorScheme.background)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedSlaveUid == null,
                    onClick = { onSelectSlaveUid(null) },
                    label = { Text("Tutti (${slaves.size})") }
                )
                slaves.forEach { slave ->
                    val pct = if (slave.state.batteryPct >= 0) " ${slave.state.batteryPct}%" else ""
                    FilterChip(
                        selected = selectedSlaveUid == slave.uid,
                        onClick = { onSelectSlaveUid(slave.uid) },
                        label = { Text("${slave.name}$pct") }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f)
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (effectiveSelectedSlave != null) {
                SlaveHealthBanner(slave = effectiveSelectedSlave)
            } else {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))
                ) {
                    Text(
                        text = "Nessuno Slave associato: apri la scheda 'Famiglia' in basso per generare il codice per il Redmi.",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (statusBanner != null) {
                Text(
                    text = statusBanner,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFE3F2FD))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clipToBounds()
                .zIndex(0f)
        ) {
            val visibleSlaves = if (showAllOnMap) slaves else listOfNotNull(effectiveSelectedSlave)
            OsmMapContainer(
                slavesToShow = visibleSlaves,
                geofences = geofences,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            )

            val videoTrack = lkState.remoteVideoTrack
            if (videoTrack != null) {
                val boxModifier = if (videoExpanded) {
                    Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                } else {
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(width = 180.dp, height = 240.dp)
                }
                Box(
                    modifier = boxModifier
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .clickable { videoExpanded = !videoExpanded }
                ) {
                    key(videoTrack) {
                        AndroidView(
                            factory = { ctx ->
                                TextureViewRenderer(ctx).apply {
                                    app.liveKitManager.currentRoom?.initVideoRenderer(this)
                                    setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                                    setEnableHardwareScaler(true)
                                    videoTrack.addRenderer(this)
                                }
                            },
                            onRelease = { renderer ->
                                runCatching {
                                    videoTrack.removeRenderer(renderer)
                                    renderer.release()
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    IconButton(
                        onClick = { videoExpanded = !videoExpanded },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(32.dp)
                            .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    ) {
                        Icon(
                            imageVector = if (videoExpanded) {
                                Icons.Default.FullscreenExit
                            } else {
                                Icons.Default.Fullscreen
                            },
                            contentDescription = if (videoExpanded) "Riduci video" else "Espandi video",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            val haptic = LocalHapticFeedback.current
            val listenBusy = inFlightCommand == "LISTEN_SILENT" ||
                (lkState.connected && activeMediaMode == "AUDIO" && !lkState.remoteAudioActive)
            val listenActive = lkState.connected && lkState.remoteAudioActive && activeMediaMode == "AUDIO"
            val videoBusy = inFlightCommand == "CAMERA_SILENT" ||
                (lkState.connected && activeMediaMode == "VIDEO" && lkState.remoteVideoTrack == null)
            val videoActive = lkState.connected && lkState.remoteVideoTrack != null

            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EasyComActionButton(
                        label = if (liveModeActive) "Live 8s: ON" else "Live 8s: OFF",
                        icon = Icons.Default.GpsFixed,
                        enabled = effectiveSelectedSlave != null,
                        loading = inFlightCommand == "SET_TRACKING_MODE",
                        outlined = !liveModeActive,
                        containerColor = if (liveModeActive) Color(0xFF00897B) else Color.White,
                        contentColor = if (liveModeActive) Color.White else Color(0xFF1565C0),
                        borderColor = if (liveModeActive) Color(0xFF00695C) else Color(0xFF90CAF9),
                        onClick = onToggleLiveMode,
                        modifier = Modifier.weight(1f)
                    )
                    EasyComActionButton(
                        label = if (cameraFacing == CameraFacing.BACK) "Cam: Post." else "Cam: Ant.",
                        icon = Icons.Default.Cameraswitch,
                        enabled = effectiveSelectedSlave != null,
                        outlined = true,
                        containerColor = Color(0xFFF3F6FA),
                        contentColor = Color(0xFF1E293B),
                        borderColor = Color(0xFFCBD5E1),
                        onClick = onToggleFacing,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EasyComActionButton(
                        label = when {
                            listenActive -> "Ascolto ON"
                            listenBusy -> "Attendo mic..."
                            else -> "Ascolta"
                        },
                        icon = Icons.Default.Mic,
                        enabled = effectiveSelectedSlave != null,
                        loading = listenBusy,
                        containerColor = when {
                            listenActive -> Color(0xFF2E7D32)
                            listenBusy -> Color(0xFF0D47A1)
                            else -> Color(0xFF1565C0)
                        },
                        onClick = onListenSilent,
                        modifier = Modifier.weight(1f)
                    )
                    EasyComActionButton(
                        label = when {
                            videoActive -> "Video ON"
                            videoBusy -> "Attendo cam..."
                            else -> "Video Live"
                        },
                        icon = Icons.Default.Videocam,
                        enabled = effectiveSelectedSlave != null,
                        loading = videoBusy,
                        containerColor = when {
                            videoActive -> Color(0xFF2E7D32)
                            videoBusy -> Color(0xFF0D47A1)
                            else -> Color(0xFF1565C0)
                        },
                        onClick = onCameraSilent,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (lkState.connected) {
                    val slaveName = effectiveSelectedSlave?.name ?: "Slave"
                    val liveStatus = effectiveSelectedSlave?.state?.monitorStatus.orEmpty()
                    val expectingVideo = activeMediaMode == "VIDEO"
                    val waitingMedia = !lkState.remoteAudioActive ||
                        (expectingVideo && lkState.remoteVideoTrack == null)
                    val isWarningStatus = liveStatus.startsWith("ERR") || liveStatus.startsWith("ATTENZIONE")
                    val bannerBg = when {
                        expectingVideo && lkState.remoteVideoTrack != null -> Color(0xFFE8F5E9)
                        !expectingVideo && lkState.remoteAudioActive -> Color(0xFFE8F5E9)
                        else -> Color(0xFFFFF3E0)
                    }
                    val bannerText = when {
                        expectingVideo && lkState.remoteVideoTrack != null && lkState.remoteAudioActive ->
                            "VIDEO ATTIVO — Stai vedendo e ascoltando $slaveName"
                        expectingVideo && lkState.remoteVideoTrack != null ->
                            "VIDEO ATTIVO — Stai vedendo $slaveName"
                        expectingVideo ->
                            "Connesso — in attesa della fotocamera di $slaveName..."
                        lkState.remoteAudioActive ->
                            "AUDIO ATTIVO — Stai ascoltando $slaveName"
                        else ->
                            "Connesso — in attesa del microfono di $slaveName..."
                    }
                    val bannerColor = if (bannerBg == Color(0xFFE8F5E9)) Color(0xFF1B5E20) else Color(0xFFE65100)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bannerBg, shape = RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = bannerText,
                            color = bannerColor,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (lkState.remoteAudioActive && lkState.masterCallVolumeZero) {
                            Text(
                                text = "Volume chiamata a 0 — alza il volume del telefono con i tasti laterali!",
                                color = Color(0xFFE65100),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (waitingMedia || isWarningStatus) {
                            Text(
                                text = "Stato Slave: ${liveStatus.ifBlank { "in attesa risposta..." }}",
                                color = if (isWarningStatus) Color(0xFFC62828) else Color(0xFFBF360C),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EasyComActionButton(
                            label = if (masterTalking) "Parla: ON" else "Parla: OFF",
                            icon = if (masterTalking) Icons.Default.RecordVoiceOver else Icons.Default.MicOff,
                            enabled = true,
                            loading = inFlightCommand == "SET_MASTER_TALKING",
                            containerColor = if (masterTalking) Color(0xFF2E7D32) else Color(0xFF546E7A),
                            onClick = onToggleTalk,
                            modifier = Modifier.weight(1.1f)
                        )
                        EasyComActionButton(
                            label = if (lkState.speakerOn) "Vivavoce" else "Capsula",
                            icon = Icons.Default.SpeakerPhone,
                            enabled = true,
                            outlined = !lkState.speakerOn,
                            containerColor = if (lkState.speakerOn) Color(0xFF0277BD) else Color.White,
                            contentColor = if (lkState.speakerOn) Color.White else Color(0xFF1565C0),
                            borderColor = Color(0xFF90CAF9),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                app.liveKitManager.setMasterSpeakerphone(!lkState.speakerOn)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        EasyComActionButton(
                            label = "Chiudi",
                            icon = Icons.Default.Stop,
                            enabled = true,
                            loading = inFlightCommand == "STOP_SESSION",
                            containerColor = Color(0xFFD32F2F),
                            onClick = onStopSession,
                            modifier = Modifier.weight(0.9f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EasyComActionButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    outlined: Boolean = false,
    containerColor: Color = Color(0xFF1565C0),
    contentColor: Color = Color.White,
    borderColor: Color = containerColor
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        label = "button_press_scale"
    )
    val effectiveContainer = if (isPressed) {
        if (outlined) Color(0xFFE3F2FD) else containerColor.copy(alpha = 0.85f)
    } else {
        containerColor
    }
    val shape = RoundedCornerShape(14.dp)

    val content: @Composable () -> Unit = {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = contentColor
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelLarge
        )
    }

    val scaledModifier = modifier
        .height(44.dp)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }

    if (outlined) {
        OutlinedButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
            enabled = enabled,
            interactionSource = interactionSource,
            shape = shape,
            border = BorderStroke(1.5.dp, borderColor),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = effectiveContainer,
                contentColor = contentColor
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = scaledModifier
        ) {
            content()
        }
    } else {
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
            enabled = enabled,
            interactionSource = interactionSource,
            shape = shape,
            colors = ButtonDefaults.buttonColors(
                containerColor = effectiveContainer,
                contentColor = contentColor
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = scaledModifier
        ) {
            content()
        }
    }
}

@Composable
private fun SlaveHealthBanner(slave: SlaveDevice) {
    val state = slave.state
    val now = System.currentTimeMillis()
    val ageMinutes = if (state.lastHeartbeat > 0L) {
        ((now - state.lastHeartbeat) / 60_000L).coerceAtLeast(0L)
    } else -1L
    val isOnline = ageMinutes in 0L..10L
    val timeLabel = if (state.locationTimestamp > 0L) {
        SimpleDateFormat("HH:mm:ss", Locale.ITALY).format(Date(state.locationTimestamp))
    } else "N/D"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isOnline) Color(0xFFE8F5E9) else Color(0xFFFFEBEE)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (isOnline) "${slave.name}: ONLINE (${state.networkType})"
                    else "${slave.name}: OFFLINE / ultimo segnale $timeLabel",
                    fontWeight = FontWeight.Bold,
                    color = if (isOnline) Color(0xFF1B5E20) else Color(0xFFB71C1C)
                )
                Text(
                    text = "Posizione delle $timeLabel • Precisione ±${state.accuracyM.toInt()} m" +
                        if (!state.gpsEnabled) " • GPS SPENTO!" else "",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!state.appPermissionsOk || state.missingPermissions.isNotBlank()) {
                    Text(
                        text = "Permessi incompleti: ${state.missingPermissions.ifBlank { "controlla Help sullo Slave" }}",
                        color = Color(0xFFD32F2F),
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (state.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                    contentDescription = null,
                    tint = if (state.batteryPct in 0..15) Color(0xFFD32F2F) else Color(0xFF2E7D32)
                )
                Text(
                    text = if (state.batteryPct >= 0) "${state.batteryPct}%" else "--%",
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun OsmMapContainer(
    slavesToShow: List<SlaveDevice>,
    geofences: List<GeofenceZone>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mapView = remember {
        MapView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            clipToOutline = true
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(45.4642, 9.1900))
        }
    }

    DisposableEffect(Unit) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }

    AndroidView(
        factory = { mapView },
        update = { map ->
            map.overlays.clear()

            geofences.filter { it.enabled }.forEach { zone ->
                val zoneCircle = Polygon().apply {
                    points = Polygon.pointsAsCircle(GeoPoint(zone.lat, zone.lon), zone.radiusM.toDouble())
                    fillPaint.color = AndroidColor.argb(35, 0, 137, 123)
                    outlinePaint.color = AndroidColor.rgb(0, 137, 123)
                    outlinePaint.strokeWidth = 3f
                    title = "Zona Sicura: ${zone.name}"
                }
                map.overlays.add(zoneCircle)
            }

            var lastCenteredPoint: GeoPoint? = null
            slavesToShow.filter { it.state.hasValidLocation }.forEach { slave ->
                val point = GeoPoint(slave.state.lat, slave.state.lon)
                val accuracyRadius = slave.state.accuracyM.coerceAtLeast(10f).toDouble()
                val accuracyCircle = Polygon().apply {
                    points = Polygon.pointsAsCircle(point, accuracyRadius)
                    fillPaint.color = AndroidColor.argb(45, 21, 101, 192)
                    outlinePaint.color = AndroidColor.rgb(21, 101, 192)
                    outlinePaint.strokeWidth = 2f
                }
                val marker = Marker(map).apply {
                    position = point
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    title = "${slave.name} (Batteria ${slave.state.batteryPct}%)"
                }
                map.overlays.add(accuracyCircle)
                map.overlays.add(marker)
                lastCenteredPoint = point
            }

            if (slavesToShow.size == 1 && lastCenteredPoint != null) {
                map.controller.animateTo(lastCenteredPoint)
            } else if (lastCenteredPoint != null && map.overlays.isNotEmpty()) {
                map.controller.animateTo(lastCenteredPoint)
            }
            map.invalidate()
        },
        modifier = modifier
    )
}

@Composable
private fun FamilyManagementTab(
    familyId: String,
    masters: List<MasterMember>,
    slaves: List<SlaveDevice>,
    pinHint: String,
    app: EasyComApp
) {
    val scope = rememberCoroutineScope()
    var showPin by remember { mutableStateOf(false) }

    var inviteDialogRole by remember { mutableStateOf<AppRole?>(null) }
    var inviteLabelInput by remember { mutableStateOf("") }
    var generatedInvite by remember { mutableStateOf<InviteCodeResult?>(null) }

    var showResetPinDialog by remember { mutableStateOf(false) }
    var newPinInput by remember { mutableStateOf("") }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Gestione Famiglia e Recupero Codici",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        // Card Recupero & Reset PIN Genitore
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFF0D47A1))
                    Spacer(Modifier.size(8.dp))
                    Text("PIN Genitore (per sbloccare gli Slave)", fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (showPin) {
                            "PIN attuale: ${pinHint.ifBlank { "Non salvato" }}"
                        } else {
                            "PIN attuale: ••••••"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = { showPin = !showPin }) {
                        Icon(
                            if (showPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Mostra o nascondi PIN"
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        newPinInput = ""
                        showResetPinDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cambia / Reimposta PIN su tutti gli Slave")
                }
            }
        }

        // Pulsanti aggiunta nuovo Slave o nuovo Master
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    inviteLabelInput = ""
                    inviteDialogRole = AppRole.SLAVE
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.ChildCare, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("+ Aggiungi Slave")
            }
            OutlinedButton(
                onClick = {
                    inviteLabelInput = ""
                    inviteDialogRole = AppRole.MASTER
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.PersonAdd, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("+ 2° Genitore")
            }
        }

        if (feedbackMsg != null) {
            Text(feedbackMsg.orEmpty(), color = Color(0xFF2E7D32), fontWeight = FontWeight.SemiBold)
        }

        Text("Genitori (Master) collegati (${masters.size})", fontWeight = FontWeight.Bold)
        masters.forEach { m ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        text = "${m.name}${if (m.isOwner) " (Principale)" else ""}",
                        fontWeight = FontWeight.Bold
                    )
                    if (m.email.isNotBlank()) Text("Email: ${m.email}", style = MaterialTheme.typography.bodySmall)
                    if (m.phone.isNotBlank()) Text("SMS Fallback: ${m.phone}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Text("Protetti (Slave) collegati (${slaves.size})", fontWeight = FontWeight.Bold)
        if (slaves.isEmpty()) {
            Text("Nessuno Slave associato ancora.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        } else {
            slaves.forEach { s ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(s.name, fontWeight = FontWeight.Bold)
                            Text("Modalità GPS: ${s.trackingMode.name}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            text = if (s.state.batteryPct >= 0) "${s.state.batteryPct}%" else "--%",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    val roleToInvite = inviteDialogRole
    if (roleToInvite != null) {
        AlertDialog(
            onDismissRequest = { inviteDialogRole = null },
            title = {
                Text(
                    if (roleToInvite == AppRole.SLAVE) "Aggiungi Telefono Slave"
                    else "Invita Altro Genitore (Master)"
                )
            },
            text = {
                OutlinedTextField(
                    value = inviteLabelInput,
                    onValueChange = { inviteLabelInput = it },
                    label = {
                        Text(
                            if (roleToInvite == AppRole.SLAVE) "Nome (es. Luca, Sofia, Nonna)"
                            else "Nome genitore (es. Mamma)"
                        )
                    },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val label = inviteLabelInput.trim()
                        inviteDialogRole = null
                        scope.launch {
                            runCatching {
                                app.repository.createInviteCode(familyId, roleToInvite, label)
                            }.onSuccess { res ->
                                generatedInvite = res
                            }.onFailure { err ->
                                feedbackMsg = "Errore creazione codice: ${err.localizedMessage}"
                            }
                        }
                    }
                ) {
                    Text("Genera Codice")
                }
            },
            dismissButton = {
                TextButton(onClick = { inviteDialogRole = null }) {
                    Text("Annulla")
                }
            }
        )
    }

    val invite = generatedInvite
    if (invite != null) {
        AlertDialog(
            onDismissRequest = { generatedInvite = null },
            title = { Text("Codice Invito (${invite.label})") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Valido 10 minuti sul telefono ${invite.targetRole.name}:")
                    Text(
                        text = invite.pairingCode,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val qr = remember(invite.pairingCode) { QrCodeGenerator.generate(invite.pairingCode) }
                    if (qr != null) {
                        Image(
                            bitmap = qr.asImageBitmap(),
                            contentDescription = "QR Invito",
                            modifier = Modifier.size(160.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { generatedInvite = null }) {
                    Text("Chiudi")
                }
            }
        )
    }

    if (showResetPinDialog) {
        AlertDialog(
            onDismissRequest = { showResetPinDialog = false },
            title = { Text("Cambia PIN Genitore") },
            text = {
                OutlinedTextField(
                    value = newPinInput,
                    onValueChange = { newPinInput = it.filter(Char::isDigit).take(8) },
                    label = { Text("Nuovo PIN (4-8 cifre)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!PinSecurity.isValidPinFormat(newPinInput)) {
                            feedbackMsg = "PIN non valido (serve tra 4 e 8 cifre)."
                            return@Button
                        }
                        showResetPinDialog = false
                        scope.launch {
                            runCatching {
                                val hash = PinSecurity.hashPin(newPinInput)
                                app.repository.resetParentPin(familyId, hash, newPinInput)
                                app.prefs.updateParentPin(hash, newPinInput)
                            }.onSuccess {
                                feedbackMsg = "PIN Genitore aggiornato su tutti gli Slave!"
                            }.onFailure { err ->
                                feedbackMsg = "Errore cambio PIN: ${err.localizedMessage}"
                            }
                        }
                    }
                ) {
                    Text("Salva PIN")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetPinDialog = false }) {
                    Text("Annulla")
                }
            }
        )
    }
}

@Composable
private fun GeofencesTab(
    referenceSlave: SlaveDevice?,
    geofences: List<GeofenceZone>,
    onAddZone: (String, Double, Double, Float) -> Unit,
    onDeleteZone: (String) -> Unit
) {
    var zoneName by remember { mutableStateOf("") }
    var radiusText by remember { mutableStateOf("120") }
    val hasValidPos = referenceSlave?.state?.hasValidLocation == true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Zone Sicure (Geofencing)",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Valgono automaticamente per tutti gli Slave della famiglia.",
            style = MaterialTheme.typography.bodySmall
        )

        Card(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = zoneName,
                    onValueChange = { zoneName = it },
                    label = { Text("Nome zona (es. Casa, Scuola)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = radiusText,
                    onValueChange = { radiusText = it.filter(Char::isDigit) },
                    label = { Text("Raggio in metri (min 50 m)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(
                    enabled = zoneName.isNotBlank() && hasValidPos,
                    onClick = {
                        val s = referenceSlave ?: return@Button
                        val r = (radiusText.toFloatOrNull() ?: 120f).coerceAtLeast(50f)
                        onAddZone(zoneName.trim(), s.state.lat, s.state.lon, r)
                        zoneName = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (hasValidPos) "Crea Zona su posizione di ${referenceSlave?.name}"
                        else "In attesa della posizione di uno Slave"
                    )
                }
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(geofences, key = { it.id }) { zone ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(zone.name, fontWeight = FontWeight.Bold)
                            Text(
                                "Raggio ${zone.radiusM.toInt()} m • (${"%.4f".format(zone.lat)}, ${"%.4f".format(zone.lon)})",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        IconButton(onClick = { onDeleteZone(zone.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Elimina zona")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditLogTab(events: List<AuditEvent>) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                text = "Cronologia Attività e Soccorso",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
        }
        items(events, key = { it.id }) { evt ->
            val ts = SimpleDateFormat("dd/MM HH:mm:ss", Locale.ITALY).format(Date(evt.timestamp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("${evt.type} (${evt.actor}) • $ts", fontWeight = FontWeight.Bold)
                    Text(evt.detail, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun QuotaGuardTab(
    usage: UsageSnapshot,
    onToggleOverride: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Protezione Soglia Gratuita (90%)",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Controllo mensile (${usage.month}) per evitare di superare il piano gratuito. Al 90% le funzioni ordinarie si fermano e chiedono conferma.",
            style = MaterialTheme.typography.bodySmall
        )

        Card(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Utilizzo massimo mensile: ${usage.maxPercentUsed}%",
                    fontWeight = FontWeight.ExtraBold
                )
                LinearProgressIndicator(
                    progress = { (usage.maxPercentUsed / 100.0).toFloat().coerceIn(0f, 1f) },
                    color = if (usage.maxPercentUsed >= 90.0) Color(0xFFD32F2F) else Color(0xFF1565C0),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                )
                Text("• Chiamate Functions: ${usage.functionCalls} / 2.000.000")
                Text("• Traffico stimato Database: ${usage.dbDownloadMb} MB / 10.000 MB")
                Text("• Minuti audio/video LiveKit: ${usage.livekitMinutes} / 5.000 min")
                Text(
                    text = if (usage.overrideActive) "Stato: Sblocco manuale attivo per questo mese"
                    else if (usage.blockedAt90) "Stato: BLOCCATO al 90% (SOS sempre attivo)"
                    else "Stato: Protezione attiva (sotto il 90%)",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onToggleOverride(false) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Mantieni blocco 90%")
            }
            Button(
                onClick = { onToggleOverride(true) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Sblocca mese corrente")
            }
        }
    }
}
