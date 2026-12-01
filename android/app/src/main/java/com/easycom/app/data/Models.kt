package com.easycom.app.data

enum class AppRole {
    UNSET,
    MASTER,
    SLAVE
}

enum class TrackingMode {
    ADAPTIVE,
    LIVE
}

enum class SessionType {
    NONE,
    WAKE,
    LISTEN_SILENT,
    CAMERA_SILENT,
    SOS
}

enum class CameraFacing {
    FRONT,
    BACK
}

data class SlaveState(
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val accuracyM: Float = 0f,
    val speedMps: Float = 0f,
    val locationTimestamp: Long = 0L,
    val batteryPct: Int = -1,
    val isCharging: Boolean = false,
    val gpsEnabled: Boolean = true,
    val networkType: String = "UNKNOWN",
    val lastHeartbeat: Long = 0L,
    val appPermissionsOk: Boolean = false,
    val missingPermissions: String = "",
    val monitorStatus: String = ""
) {
    val hasValidLocation: Boolean
        get() = locationTimestamp > 0L && (lat != 0.0 || lon != 0.0)
}

data class SlaveDevice(
    val uid: String = "",
    val name: String = "Protetto",
    val trackingMode: TrackingMode = TrackingMode.ADAPTIVE,
    val state: SlaveState = SlaveState(),
    val activeSession: ActiveSession = ActiveSession()
)

data class MasterMember(
    val uid: String = "",
    val name: String = "Genitore",
    val email: String = "",
    val phone: String = "",
    val isOwner: Boolean = false,
    val joinedAt: Long = 0L
)

data class MasterState(
    val uid: String = "",
    val name: String = "Genitore",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val accuracyM: Float = 0f,
    val locationTimestamp: Long = 0L
) {
    val hasValidLocation: Boolean
        get() = locationTimestamp > 0L && (lat != 0.0 || lon != 0.0)
}

data class GeofenceZone(
    val id: String = "",
    val name: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val radiusM: Float = 120f,
    val enabled: Boolean = true
)

data class ActiveSession(
    val type: SessionType = SessionType.NONE,
    val roomId: String = "",
    val startedBy: String = "",
    val startedByName: String = "",
    val startedAt: Long = 0L,
    val masterTalking: Boolean = false,
    val cameraEnabled: Boolean = false,
    val cameraFacing: CameraFacing = CameraFacing.BACK,
    val slaveLivekitUrl: String = "",
    val slaveLivekitToken: String = ""
)

data class AuditEvent(
    val id: String = "",
    val type: String = "",
    val actor: String = "",
    val timestamp: Long = 0L,
    val detail: String = ""
)

data class UsageSnapshot(
    val month: String = "",
    val functionCalls: Long = 0L,
    val dbDownloadMb: Double = 0.0,
    val livekitMinutes: Long = 0L,
    val maxPercentUsed: Double = 0.0,
    val overrideActive: Boolean = false,
    val blockedAt90: Boolean = false
)

sealed class CommandResult {
    data class Success(
        val roomId: String = "",
        val livekitUrl: String = "",
        val livekitToken: String = "",
        val usage: UsageSnapshot? = null
    ) : CommandResult()

    data class QuotaBlocked(
        val code: String,
        val metric: String,
        val percentUsed: Double,
        val message: String,
        val usage: UsageSnapshot?
    ) : CommandResult()

    data class Error(val message: String) : CommandResult()
}

data class MasterRecoveryResult(
    val hasFamily: Boolean,
    val familyId: String = "",
    val masterName: String = "",
    val masterPhone: String = "",
    val parentPinHash: String = "",
    val parentPinHint: String = ""
)

data class InviteCodeResult(
    val pairingCode: String,
    val targetRole: AppRole,
    val label: String,
    val expiresAt: Long
)

data class PairingJoinedResult(
    val role: AppRole,
    val familyId: String,
    val slaveUid: String,
    val deviceName: String,
    val masterPhone: String,
    val parentPinHash: String,
    val parentPinHint: String,
    val masterPhones: List<String>
)

data class SosTriggerResult(
    val roomId: String,
    val livekitUrl: String,
    val livekitToken: String
)
