package com.easycom.app.test

import com.easycom.app.data.PhoneListCodec
import com.easycom.app.data.PinSecurity
import com.easycom.app.data.SessionType
import com.easycom.app.data.TrackingMode
import com.easycom.app.service.SmsFallbackManager
import com.easycom.app.service.TrackingIntervalCalculator
import com.easycom.app.util.PermissionHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EasyComCoreUnitTest {

    @Test
    fun pinSecurity_hashesAndVerifiesCorrectly() {
        val hash = PinSecurity.hashPin("4829")
        assertTrue(PinSecurity.verifyPin("4829", hash))
        assertFalse(PinSecurity.verifyPin("0000", hash))
        assertTrue(PinSecurity.isValidPinFormat("4829"))
        assertFalse(PinSecurity.isValidPinFormat("12"))
        assertFalse(PinSecurity.isValidPinFormat("abcd"))
    }

    @Test
    fun phoneListCodec_serializesAndDeduplicatesCleanly() {
        val raw = PhoneListCodec.serialize(listOf(" +39333111222 ", "", "+39333444555", "+39333111222"))
        assertEquals("+39333111222|+39333444555", raw)
        assertEquals(listOf("+39333111222", "+39333444555"), PhoneListCodec.parse(raw))
        assertEquals(emptyList<String>(), PhoneListCodec.parse(""))
    }

    @Test
    fun trackingIntervalCalculator_adaptsToMotionAndLiveMode() {
        assertEquals(
            TrackingIntervalCalculator.INTERVAL_STATIONARY_MS,
            TrackingIntervalCalculator.computeIntervalMs(TrackingMode.ADAPTIVE, SessionType.NONE, false)
        )
        assertEquals(
            TrackingIntervalCalculator.INTERVAL_MOVING_MS,
            TrackingIntervalCalculator.computeIntervalMs(TrackingMode.ADAPTIVE, SessionType.NONE, true)
        )
        assertEquals(
            TrackingIntervalCalculator.INTERVAL_LIVE_MS,
            TrackingIntervalCalculator.computeIntervalMs(TrackingMode.LIVE, SessionType.NONE, false)
        )
        assertEquals(
            TrackingIntervalCalculator.INTERVAL_LIVE_MS,
            TrackingIntervalCalculator.computeIntervalMs(TrackingMode.ADAPTIVE, SessionType.SOS, false)
        )
    }

    @Test
    fun smsFallbackManager_formatsMapsLinkAndBattery() {
        val msg = SmsFallbackManager.formatEmergencySms(
            lat = 45.464211,
            lon = 9.190012,
            batteryPct = 27,
            timestampMs = 1_796_040_000_000L
        )
        assertTrue(msg.contains("https://maps.google.com/?q=45.464211,9.190012"))
        assertTrue(msg.contains("27%"))
    }

    @Test
    fun permissionHealth_reportsExactMissingSlaveLabels() {
        val health = PermissionHealth(
            fineLocation = true,
            backgroundLocation = true,
            activityRecognition = true,
            recordAudio = false,
            camera = true,
            notifications = true,
            dndPolicyAccess = true,
            fullScreenIntent = false,
            drawOverlays = false,
            ignoreBatteryOptimization = true,
            sendSms = true,
            gpsHardwareEnabled = true
        )
        assertFalse(health.allCriticalForSlaveGranted)
        assertEquals(listOf("Microfono", "Full-Screen", "Sovrapposizione"), health.missingCriticalSlaveLabels)

        val missingCam = health.copy(camera = false)
        assertTrue(missingCam.missingCriticalSlaveLabels.contains("Fotocamera"))
    }
}
