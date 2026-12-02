package com.easycom.app.ui.screens

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.easycom.app.EasyComApp
import com.easycom.app.data.EasyComSettings
import com.easycom.app.data.MasterState
import com.easycom.app.data.PinSecurity
import com.easycom.app.data.SessionType
import com.easycom.app.data.SlaveDevice
import com.easycom.app.service.LocationTrackingService
import com.easycom.app.service.SilentMonitorCoordinator
import com.easycom.app.service.SosDispatchOutcome
import com.easycom.app.service.SosDispatcher
import com.easycom.app.util.PermissionHealthChecker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlaveHomeScreen(
    settings: EasyComSettings,
    onOpenHelp: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as EasyComApp
    val effectiveSlaveUid = remember(settings.slaveUid) {
        settings.slaveUid.ifBlank { app.repository.currentUserUid().orEmpty() }
    }

    LaunchedEffect(settings.familyId) {
        if (settings.familyId.isNotBlank()) {
            LocationTrackingService.start(context)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settings.familyId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                settings.familyId.isNotBlank() &&
                (!LocationTrackingService.isMicrophoneFgsActive || !LocationTrackingService.isCameraFgsActive)
            ) {
                LocationTrackingService.start(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val slaveDevice by remember(settings.familyId, effectiveSlaveUid) {
        if (settings.familyId.isNotBlank() && effectiveSlaveUid.isNotBlank()) {
            app.repository.observeSingleSlave(settings.familyId, effectiveSlaveUid)
        } else {
            emptyFlow()
        }
    }.collectAsState(initial = SlaveDevice(uid = effectiveSlaveUid, name = settings.deviceName))

    val masterStates by remember(settings.familyId) {
        app.repository.observeMasterStates(settings.familyId)
    }.collectAsState(initial = emptyList<MasterState>())

    var isHoldingSos by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var sosStatusMessage by remember { mutableStateOf<String?>(null) }

    var showPinDialog by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    val health = remember { PermissionHealthChecker.check(context) }

    LaunchedEffect(isHoldingSos) {
        if (!isHoldingSos) {
            holdProgress = 0f
            return@LaunchedEffect
        }
        val steps = 20
        for (i in 1..steps) {
            if (!isHoldingSos) return@LaunchedEffect
            holdProgress = i / steps.toFloat()
            delay(100L) // 2 secondi totali
        }
        isHoldingSos = false
        holdProgress = 0f

        val batteryStatus = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val battery = if (level >= 0 && scale > 0) (level * 100) / scale else slaveDevice.state.batteryPct

        sosStatusMessage = "Invio SOS in corso..."
        sosStatusMessage = when (
            val outcome = SosDispatcher.dispatchSos(
                context = context,
                lat = slaveDevice.state.lat,
                lon = slaveDevice.state.lon,
                batteryPct = battery
            )
        ) {
            is SosDispatchOutcome.OnlineConnected ->
                "SOS ATTIVO! Parla pure, i genitori ti stanno ascoltando in vivavoce."
            is SosDispatchOutcome.OfflineSmsSent ->
                "Rete dati assente: inviato SMS di emergenza (${outcome.summary})."
            is SosDispatchOutcome.Failed -> outcome.reason
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val label = settings.deviceName.ifBlank { "Telefono Protetto" }
                    Text("EasyCom — $label")
                },
                actions = {
                    IconButton(onClick = {
                        pinInput = ""
                        pinError = null
                        showPinDialog = true
                    }) {
                        Icon(Icons.Default.Settings, contentDescription = "Impostazioni e Help Genitore")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            if (!health.allCriticalForSlaveGranted) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFE65100))
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "Alcuni permessi non sono completi. Il genitore deve aprire l'ingranaggio in alto (con PIN).",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            } else {
                Text(
                    text = "Protezione attiva — Se hai bisogno di aiuto tieni premuto il pulsante rosso",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(240.dp)
                        .clip(CircleShape)
                        .background(if (isHoldingSos) Color(0xFFB71C1C) else Color(0xFFD32F2F))
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    isHoldingSos = true
                                    tryAwaitRelease()
                                    isHoldingSos = false
                                }
                            )
                        }
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "SOS",
                            color = Color.White,
                            fontSize = 56.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (isHoldingSos) "CONTINUA A TENERE..." else "TIENI PREMUTO 2 SEC",
                            color = Color(0xFFFFEBEE),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                if (holdProgress > 0f) {
                    LinearProgressIndicator(
                        progress = { holdProgress },
                        color = Color(0xFFD32F2F),
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(10.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (sosStatusMessage != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = sosStatusMessage.orEmpty(),
                            color = Color(0xFFB71C1C),
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                val validMasters = masterStates.filter { it.hasValidLocation }
                if (slaveDevice.activeSession.type == SessionType.SOS && validMasters.isNotEmpty()) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = "Genitori in arrivo:",
                                fontWeight = FontWeight.Bold
                            )
                            validMasters.forEach { m ->
                                Text(
                                    text = "• ${m.name}: ${"%.5f".format(m.lat)}, ${"%.5f".format(m.lon)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            SilentMonitorCoordinator.handleStopCommand(context, settings.familyId, effectiveSlaveUid)
                            sosStatusMessage = null
                        }
                    ) {
                        Text("Chiudi audio SOS")
                    }
                }

                Text(
                    text = "Ricorda: puoi aggiungere il Widget gigante SOS direttamente sulla schermata Home del telefono.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Area Genitore Protetta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Inserisci il PIN genitore per aprire Help, permessi Redmi e impostazioni.")
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it.filter(Char::isDigit).take(8) },
                        label = { Text("PIN Genitore") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (pinError != null) {
                        Text(pinError.orEmpty(), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val valid = settings.parentPinHash.isBlank() ||
                            PinSecurity.verifyPin(pinInput, settings.parentPinHash)
                        if (valid) {
                            showPinDialog = false
                            onOpenHelp()
                        } else {
                            pinError = "PIN errato."
                        }
                    }
                ) {
                    Text("Sblocca")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) {
                    Text("Annulla")
                }
            }
        )
    }
}
