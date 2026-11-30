package com.easycom.app.util

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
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
    val ignoreBatteryOptimization: Boolean,
    val sendSms: Boolean,
    val gpsHardwareEnabled: Boolean
) {
    val allCriticalForSlaveGranted: Boolean
        get() = fineLocation &&
            backgroundLocation &&
            recordAudio &&
            notifications &&
            dndPolicyAccess &&
            fullScreenIntent &&
            ignoreBatteryOptimization &&
            sendSms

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
            ignoreBatteryOptimization = pm?.isIgnoringBatteryOptimizations(context.packageName) == true,
            sendSms = hasPerm(context, Manifest.permission.SEND_SMS),
            gpsHardwareEnabled = gpsEnabled
        )
    }

    private fun hasPerm(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
