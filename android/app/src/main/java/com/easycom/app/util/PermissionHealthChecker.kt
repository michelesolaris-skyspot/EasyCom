package com.easycom.app.util

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

data class PermissionHealth(
    val fineLocation: Boolean,
    val backgroundLocation: Boolean,
    val activityRecognition: Boolean,
    val recordAudio: Boolean,
    val camera: Boolean,
    val notifications: Boolean,
    val dndPolicyAccess: Boolean,
    val fullScreenIntent: Boolean,
    val drawOverlays: Boolean,
    val ignoreBatteryOptimization: Boolean,
    val sendSms: Boolean,
    val gpsHardwareEnabled: Boolean
) {
    val allCriticalForSlaveGranted: Boolean
        get() = missingCriticalSlaveLabels.isEmpty()

    val missingCriticalSlaveLabels: List<String>
        get() = buildList {
            if (!fineLocation) add("GPS")
            if (!backgroundLocation) add("GPS Sempre")
            if (!recordAudio) add("Microfono")
            if (!camera) add("Fotocamera")
            if (!notifications) add("Notifiche")
            if (!dndPolicyAccess) add("Non Disturbare")
            if (!fullScreenIntent) add("Full-Screen")
            if (!drawOverlays) add("Sovrapposizione")
            if (!ignoreBatteryOptimization) add("Batteria")
            if (!sendSms) add("SMS")
        }

    val allCriticalForMasterGranted: Boolean
        get() = fineLocation &&
            recordAudio &&
            notifications &&
            dndPolicyAccess &&
            fullScreenIntent
}

object PermissionHealthChecker {

    fun check(context: Context): PermissionHealth {
        val nm = context.getSystemService(NotificationManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)
        val lm = context.getSystemService(LocationManager::class.java)

        val bgLoc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hasPerm(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else true

        val actRec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hasPerm(context, Manifest.permission.ACTIVITY_RECOGNITION)
        } else true

        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPerm(context, Manifest.permission.POST_NOTIFICATIONS)
        } else true

        val fsi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            nm?.canUseFullScreenIntent() ?: false
        } else true

        val gpsEnabled = runCatching {
            lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true ||
                lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true
        }.getOrDefault(false)

        return PermissionHealth(
            fineLocation = hasPerm(context, Manifest.permission.ACCESS_FINE_LOCATION),
            backgroundLocation = bgLoc,
            activityRecognition = actRec,
            recordAudio = hasPerm(context, Manifest.permission.RECORD_AUDIO),
            camera = hasPerm(context, Manifest.permission.CAMERA),
            notifications = notif,
            dndPolicyAccess = nm?.isNotificationPolicyAccessGranted == true,
            fullScreenIntent = fsi,
            drawOverlays = Settings.canDrawOverlays(context),
            ignoreBatteryOptimization = pm?.isIgnoringBatteryOptimizations(context.packageName) == true,
            sendSms = hasPerm(context, Manifest.permission.SEND_SMS),
            gpsHardwareEnabled = gpsEnabled
        )
    }

    private fun hasPerm(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
