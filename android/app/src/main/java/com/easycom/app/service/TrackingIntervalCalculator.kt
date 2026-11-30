package com.easycom.app.service

import com.easycom.app.data.SessionType
import com.easycom.app.data.TrackingMode

object TrackingIntervalCalculator {
    const val INTERVAL_LIVE_MS = 8_000L
    const val INTERVAL_MOVING_MS = 20_000L
    const val INTERVAL_STATIONARY_MS = 240_000L // 4 minuti

    fun computeIntervalMs(
        trackingMode: TrackingMode,
        sessionType: SessionType,
        isMoving: Boolean
    ): Long {
        if (sessionType == SessionType.SOS || trackingMode == TrackingMode.LIVE) {
            return INTERVAL_LIVE_MS
        }
        return if (isMoving) INTERVAL_MOVING_MS else INTERVAL_STATIONARY_MS
    }
}
