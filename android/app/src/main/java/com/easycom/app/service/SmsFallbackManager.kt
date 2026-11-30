package com.easycom.app.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SmsFallbackManager {

    fun formatEmergencySms(
        lat: Double,
        lon: Double,
        batteryPct: Int,
        timestampMs: Long
    ): String {
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.ITALY).format(Date(timestampMs))
        val hasCoords = lat != 0.0 || lon != 0.0
        val batteryStr = if (batteryPct in 0..100) "$batteryPct%" else "N/D"
        return if (hasCoords) {
            val formattedLat = String.format(Locale.US, "%.6f", lat)
            val formattedLon = String.format(Locale.US, "%.6f", lon)
            "SOS EASYCOM! Rete dati assente. Batteria: $batteryStr alle $timeStr. Posizione: https://maps.google.com/?q=$formattedLat,$formattedLon"
        } else {
            "SOS EASYCOM! Rete dati assente. Batteria: $batteryStr alle $timeStr. Posizione GPS non ancora disponibile."
        }
    }

    fun sendEmergencySms(
        context: Context,
        phoneNumber: String,
        lat: Double,
        lon: Double,
        batteryPct: Int,
        timestampMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (phoneNumber.isBlank()) return false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val message = formatEmergencySms(lat, lon, batteryPct, timestampMs)
        return runCatching {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val parts = smsManager.divideMessage(message)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(phoneNumber, null, message, null, null)
            }
            true
        }.getOrDefault(false)
    }
}
