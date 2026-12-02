package com.easycom.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.easycom.app.EasyComApp
import com.easycom.app.data.AppRole
import com.easycom.app.data.EasyComSettings
import com.easycom.app.service.LocationTrackingService
import com.easycom.app.util.HyperOsIntentHelper
import com.easycom.app.util.PermissionHealthChecker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSetupScreen(
    settings: EasyComSettings,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as EasyComApp
    val scope = rememberCoroutineScope()

    var health by remember { mutableStateOf(PermissionHealthChecker.check(context)) }
    var diagnosticResult by remember { mutableStateOf<String?>(null) }

    val runtimePermissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        health = PermissionHealthChecker.check(context)
    }

    val bgLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        health = PermissionHealthChecker.check(context)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Help & Configurazione Redmi") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Checklist Semaforo Permessi Android
            Card(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "1. Permessi Android Standard (Semaforo)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    PermissionRow("Posizione precisa (GPS)", health.fineLocation)
                    PermissionRow("Posizione 'Consenti sempre' (Background)", health.backgroundLocation)
                    PermissionRow("Microfono e Fotocamera", health.recordAudio && health.camera)
                    PermissionRow("Notifiche", health.notifications)
                    PermissionRow("Accesso Non Disturbare (Risveglio)", health.dndPolicyAccess)
                    PermissionRow("Schermo intero sopra blocco (FullScreen)", health.fullScreenIntent)
                    PermissionRow("Mostra sopra altre app (Overlay screen-off)", health.drawOverlays)
                    PermissionRow("Esclusione risparmio batteria Android", health.ignoreBatteryOptimization)
                    PermissionRow("Invio SMS (Fallback offline)", health.sendSms)

                    Spacer(Modifier.height(4.dp))

                    Button(
                        onClick = {
                            val perms = mutableListOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.RECORD_AUDIO,
                                Manifest.permission.CAMERA,
                                Manifest.permission.SEND_SMS
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                perms.add(Manifest.permission.ACTIVITY_RECOGNITION)
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                perms.add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            runtimePermissionsLauncher.launch(perms.toTypedArray())
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Concedi Permessi Base (GPS, Audio, SMS, Notifiche)")
                    }

                    if (!health.backgroundLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        OutlinedButton(
                            onClick = {
                                bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Imposta Posizione su 'Consenti sempre'")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { HyperOsIntentHelper.openDndAccessSettings(context) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Non Disturbare")
                        }
                        OutlinedButton(
                            onClick = { HyperOsIntentHelper.openFullScreenIntentSettings(context) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Full-Screen")
                        }
                    }

                    OutlinedButton(
                        onClick = { HyperOsIntentHelper.openOverlaySettings(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Mostra sopra altre app (Sovrapposizione)")
                    }

                    OutlinedButton(
                        onClick = { HyperOsIntentHelper.openIgnoreBatteryOptimizations(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Escludi da Ottimizzazione Batteria Android")
                    }

                    OutlinedButton(
                        onClick = { health = PermissionHealthChecker.check(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Aggiorna stato semafori")
                    }
                }
            }

            // 2. Sezione Xiaomi / Redmi HyperOS con Link Rapidi
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "2. Configurazione Obbligatoria Xiaomi / Redmi (HyperOS)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0D47A1)
                    )
                    Text(
                        text = "HyperOS chiude le app in standby per risparmiare batteria. Configura queste 4 voci sul Redmi (se un link rapido non si apre direttamente, si apriranno le Info App di EasyCom):",
                        style = MaterialTheme.typography.bodySmall
                    )

                    HyperOsStepCard(
                        title = "A) Avvio automatico in background (Autostart)",
                        description = "Permette a EasyCom di ripartire subito dopo ogni riavvio del telefono e rimanere attiva in background.",
                        buttonLabel = "Apri Autostart Xiaomi",
                        onClick = { HyperOsIntentHelper.openXiaomiAutostart(context) }
                    )

                    HyperOsStepCard(
                        title = "B) Risparmio batteria: 'Nessuna restrizione'",
                        description = "Imposta la voce su 'Nessuna restrizione' (NON lasciare 'Risparmio energetico MIUI').",
                        buttonLabel = "Apri Risparmio Batteria Xiaomi",
                        onClick = { HyperOsIntentHelper.openXiaomiBatteryNoRestrictions(context) }
                    )

                    HyperOsStepCard(
                        title = "C) Permessi speciali Xiaomi (Altre autorizzazioni)",
                        description = "Metti su 'Consenti sempre' queste 2 voci:\n• Mostra finestre pop-up durante l'esecuzione in background\n• Mostra sulla schermata di blocco",
                        buttonLabel = "Apri Permessi Speciali Xiaomi",
                        onClick = { HyperOsIntentHelper.openXiaomiSpecialPermissions(context) }
                    )

                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF1565C0))
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = "D) Lucchetto nelle App Recenti (Manuale)",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "1. Apri la schermata delle app recenti sul Redmi (gesto dal basso o tasto quadrato).\n" +
                                    "2. Tieni premuto sulla scheda di EasyCom.\n" +
                                    "3. Tocca l'icona del LUCCHETTO.\n" +
                                    "Così, se il bambino preme 'Pulisci tutto' (la X), EasyCom non verrà chiusa.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // 3. Guida Google Family Link
            Card(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = Color(0xFF00897B))
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "3. Google Family Link (Installazione / Aggiornamenti APK)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Con Family Link attivo, segui questi 2 passaggi dal tuo Pixel 8 Pro:\n" +
                            "A) Per installare o aggiornare l'APK:\n" +
                            "1. Apri Family Link → dispositivo del bambino → Controlli dispositivo.\n" +
                            "2. Attiva temporaneamente 'App da origini sconosciute', installa l'APK sul Redmi e poi richiudi subito l'opzione.\n\n" +
                            "B) Per non far sospendere EasyCom (obbligatorio):\n" +
                            "1. Family Link → Limiti per le app → EasyCom → attiva 'Consentita' e scegli 'Tempo illimitato'.\n" +
                            "2. In 'Pianificazioni' (Tempo senza schermo e Orario scolastico), verifica che in 'App consentite' sia attivo 'Le app senza limiti sono attivate'.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // 4. Test diagnostico completo
            Card(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.BatteryChargingFull, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "4. Verifica Finale e Avvio Protezione",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = {
                            health = PermissionHealthChecker.check(context)
                            LocationTrackingService.start(context)
                            scope.launch {
                                delay(300L)
                                val fcmOk = runCatching {
                                    app.repository.registerFcmToken(settings.familyId, AppRole.SLAVE)
                                    true
                                }.getOrDefault(false)
                                diagnosticResult = buildString {
                                    append("Permessi critici: ")
                                    if (health.allCriticalForSlaveGranted) {
                                        append("OK (Tutti attivi)")
                                    } else {
                                        append("INCOMPLETI (Mancano: ")
                                        append(health.missingCriticalSlaveLabels.joinToString(", "))
                                        append(")")
                                    }
                                    append("\nHardware GPS: ")
                                    append(if (health.gpsHardwareEnabled) "Acceso" else "SPENTO")
                                    append("\nMicrofono Screen-Off (Mic-FGS): ")
                                    append(
                                        if (LocationTrackingService.isMicrophoneFgsActive) {
                                            "PRONTO (attivo)"
                                        } else {
                                            "Modalità Bridge"
                                        }
                                    )
                                    append("\nFotocamera Screen-Off (Cam-FGS): ")
                                    append(
                                        if (LocationTrackingService.isCameraFgsActive) {
                                            "PRONTA (attiva)"
                                        } else {
                                            "Modalità Bridge"
                                        }
                                    )
                                    append("\nConnessione Firebase/FCM: ")
                                    append(if (fcmOk) "OK" else "Errore rete o google-services.json")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("ESEGUI TEST COMPLETO E AVVIA SERVIZIO")
                    }

                    if (diagnosticResult != null) {
                        Text(
                            text = diagnosticResult.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Icon(
            imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Error,
            contentDescription = if (granted) "Attivo" else "Mancante",
            tint = if (granted) Color(0xFF2E7D32) else Color(0xFFD32F2F)
        )
    }
}

@Composable
private fun HyperOsStepCard(
    title: String,
    description: String,
    buttonLabel: String,
    onClick: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = title, fontWeight = FontWeight.Bold)
            Text(text = description, style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(buttonLabel)
            }
        }
    }
}
