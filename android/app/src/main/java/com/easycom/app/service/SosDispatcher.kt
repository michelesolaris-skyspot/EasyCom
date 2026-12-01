package com.easycom.app.service

import android.content.Context
import com.easycom.app.EasyComApp
import com.easycom.app.data.CameraFacing
import com.easycom.app.data.SosTriggerResult
import kotlinx.coroutines.withTimeoutOrNull

sealed class SosDispatchOutcome {
    data class OnlineConnected(val result: SosTriggerResult) : SosDispatchOutcome()
    data class OfflineSmsSent(val recipientsCount: Int, val summary: String) : SosDispatchOutcome()
    data class Failed(val reason: String) : SosDispatchOutcome()
}

object SosDispatcher {
    private const val ONLINE_TIMEOUT_MS = 5_500L

    suspend fun dispatchSos(
        context: Context,
        lat: Double,
        lon: Double,
        batteryPct: Int
    ): SosDispatchOutcome {
        val app = context.applicationContext as EasyComApp
        val settings = app.prefs.getCurrent()
        val familyId = settings.familyId

        if (familyId.isBlank()) {
            return SosDispatchOutcome.Failed("App non ancora configurata.")
        }

        val onlineResult = withTimeoutOrNull(ONLINE_TIMEOUT_MS) {
            runCatching {
                app.repository.triggerSos(
                    familyId = familyId,
                    lat = if (lat != 0.0) lat else null,
                    lon = if (lon != 0.0) lon else null,
                    batteryPct = if (batteryPct >= 0) batteryPct else null
                )
            }.getOrNull()
        }

        if (onlineResult != null && onlineResult.livekitToken.isNotBlank()) {
            SilentMonitorService.start(
                context = context,
                familyId = familyId,
                slaveUid = settings.slaveUid,
                livekitUrl = onlineResult.livekitUrl,
                livekitToken = onlineResult.livekitToken,
                cameraEnabled = false,
                cameraFacing = CameraFacing.BACK.name,
                allowIncomingAudio = true
            )
            return SosDispatchOutcome.OnlineConnected(onlineResult)
        }

        val recipients = settings.masterPhones
            .ifEmpty { listOfNotNull(settings.masterPhoneNumber.takeIf { it.isNotBlank() }) }

        val sentList = recipients.filter { phone ->
            SmsFallbackManager.sendEmergencySms(
                context = context,
                phoneNumber = phone,
                lat = lat,
                lon = lon,
                batteryPct = batteryPct
            )
        }

        return if (sentList.isNotEmpty()) {
            SosDispatchOutcome.OfflineSmsSent(
                recipientsCount = sentList.size,
                summary = sentList.joinToString(", ")
            )
        } else {
            SosDispatchOutcome.Failed(
                "Rete assente e SMS non inviabile (verifica permesso SMS o numeri Master)."
            )
        }
    }
}
