package com.easycom.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import com.easycom.app.EasyComApp
import com.easycom.app.data.AppRole
import com.easycom.app.service.LocationTrackingService
import com.easycom.app.ui.screens.HelpSetupScreen
import com.easycom.app.ui.screens.MasterHomeScreen
import com.easycom.app.ui.screens.OnboardingScreen
import com.easycom.app.ui.screens.SlaveHomeScreen
import com.easycom.app.ui.theme.EasyComTheme
import com.easycom.app.util.PermissionHealthChecker

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        val app = application as EasyComApp

        setContent {
            EasyComTheme {
                val settings by app.prefs.settingsFlow.collectAsState(initial = null)
                var showSlaveHelp by remember {
                    mutableStateOf(!PermissionHealthChecker.check(this@MainActivity).fineLocation)
                }

                when (val current = settings) {
                    null -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    else -> {
                        when (current.role) {
                            AppRole.UNSET -> {
                                OnboardingScreen(
                                    onSetupComplete = { role ->
                                        if (role == AppRole.SLAVE) {
                                            LocationTrackingService.start(this@MainActivity)
                                            showSlaveHelp = true
                                        }
                                    }
                                )
                            }
                            AppRole.MASTER -> {
                                MasterHomeScreen(settings = current)
                            }
                            AppRole.SLAVE -> {
                                if (showSlaveHelp) {
                                    HelpSetupScreen(
                                        settings = current,
                                        onBack = { showSlaveHelp = false }
                                    )
                                } else {
                                    SlaveHomeScreen(
                                        settings = current,
                                        onOpenHelp = { showSlaveHelp = true }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
