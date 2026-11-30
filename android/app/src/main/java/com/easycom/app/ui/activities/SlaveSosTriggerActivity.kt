package com.easycom.app.ui.activities

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.easycom.app.service.SosDispatchOutcome
import com.easycom.app.service.SosDispatcher
import com.easycom.app.ui.theme.EasyComTheme
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

/**
 * Schermata avviata da Widget Home o Quick Settings Tile sullo Slave:
 * conto alla rovescia di 3 secondi anti-tocco accidentale + invio immediato o fallback SMS.
 */
class SlaveSosTriggerActivity : ComponentActivity() {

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

        setContent {
            EasyComTheme {
                var countdown by remember { mutableIntStateOf(3) }
                var sending by remember { mutableStateOf(false) }
                var statusMessage by remember { mutableStateOf("") }

                LaunchedEffect(sending) {
                    if (!sending) {
                        while (countdown > 0) {
                            delay(1000L)
                            countdown--
                        }
                        sending = true
                    }
                    val (lat, lon) = fetchLastCoordinates()
                    val battery = readBatteryPct()
                    statusMessage = "Invio richiesta di aiuto..."
                    statusMessage = when (val outcome = SosDispatcher.dispatchSos(
                        this@SlaveSosTriggerActivity,
                        lat,
                        lon,
                        battery
                    )) {
                        is SosDispatchOutcome.OnlineConnected ->
                            "SOS INVIATO! Audio bidirezionale attivo con il genitore."
                        is SosDispatchOutcome.OfflineSmsSent ->
                            "Internet assente: inviato SMS di emergenza a ${outcome.summary}."
                        is SosDispatchOutcome.Failed -> outcome.reason
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFB71C1C))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!sending) {
                        Text(
                            text = "INVIO SOS TRA $countdown...",
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Se hai premuto per sbaglio tocca ANNULLA subito.",
                            color = Color(0xFFFFEBEE),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(32.dp))
                        Button(
                            onClick = { sending = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFFB71C1C)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                        ) {
                            Text("INVIA SUBITO", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = { finish() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                        ) {
                            Text("ANNULLA", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text(
                            text = statusMessage,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(32.dp))
                        OutlinedButton(
                            onClick = { finish() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Text("CHIUDI SCHERMATA", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchLastCoordinates(): Pair<Double, Double> {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return 0.0 to 0.0
        }
        val loc = runCatching {
            LocationServices.getFusedLocationProviderClient(this).lastLocation.await()
        }.getOrNull()
        return if (loc != null) loc.latitude to loc.longitude else 0.0 to 0.0
    }

    private fun readBatteryPct(): Int {
        val status = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return if (level >= 0 && scale > 0) (level * 100) / scale else -1
    }
}
