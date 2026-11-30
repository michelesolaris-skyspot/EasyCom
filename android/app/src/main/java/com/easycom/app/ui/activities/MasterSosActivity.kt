package com.easycom.app.ui.activities

import android.app.NotificationManager
import android.content.Intent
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
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.easycom.app.EasyComApp
import com.easycom.app.service.AlarmAudioController
import com.easycom.app.service.SilentMonitorService
import com.easycom.app.ui.MainActivity
import com.easycom.app.ui.theme.EasyComTheme
import kotlinx.coroutines.launch

class MasterSosActivity : ComponentActivity() {

    private lateinit var alarmController: AlarmAudioController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        alarmController = AlarmAudioController(this)
        alarmController.startLoudAlarm()

        val app = application as EasyComApp
        val familyId = intent.getStringExtra(SilentMonitorService.EXTRA_FAMILY_ID).orEmpty()
        val livekitUrl = intent.getStringExtra(SilentMonitorService.EXTRA_LIVEKIT_URL).orEmpty()
        val livekitToken = intent.getStringExtra(SilentMonitorService.EXTRA_LIVEKIT_TOKEN).orEmpty()
        val slaveName = intent.getStringExtra("slaveName").orEmpty().ifBlank { "Protetto" }
        val lat = intent.getStringExtra("lat").orEmpty()
        val lon = intent.getStringExtra("lon").orEmpty()
        val battery = intent.getStringExtra("batteryPct").orEmpty()

        if (livekitUrl.isNotBlank() && livekitToken.isNotBlank()) {
            lifecycleScope.launch {
                app.liveKitManager.connectMasterMonitor(
                    familyId = familyId,
                    url = livekitUrl,
                    token = livekitToken,
                    enableMicInitially = true
                )
            }
        }

        setContent {
            EasyComTheme {
                val lkState by app.liveKitManager.uiState.collectAsState()

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFB71C1C))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(88.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "ALLARME SOS DA ${slaveName.uppercase()}!",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (lat.isNotBlank() && lon.isNotBlank()) {
                            "Posizione: $lat, $lon • Batteria: $battery%"
                        } else {
                            "Audio bidirezionale aperto automaticamente"
                        },
                        color = Color(0xFFFFEBEE),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (lkState.connected) "Audio bidirezionale ATTIVO in vivavoce"
                        else "Connessione audio in corso...",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(32.dp))

                    Button(
                        onClick = {
                            alarmController.stop()
                            getSystemService(NotificationManager::class.java)?.cancel(2003)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFFB71C1C)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                    ) {
                        Text("SILENZIA SIRENA (MANTIENI AUDIO)", fontWeight = FontWeight.Bold)
                    }

                    Spacer(Modifier.height(12.dp))

                    OutlinedButton(
                        onClick = {
                            alarmController.stop()
                            getSystemService(NotificationManager::class.java)?.cancel(2003)
                            startActivity(Intent(this@MasterSosActivity, MainActivity::class.java))
                            finish()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Text("APRI MAPPA LIVE", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        alarmController.stop()
        super.onDestroy()
    }
}
