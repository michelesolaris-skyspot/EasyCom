package com.easycom.app.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class FirebaseRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseDatabase = FirebaseDatabase.getInstance(),
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance("europe-west1"),
    private val messaging: FirebaseMessaging = FirebaseMessaging.getInstance()
) {

    fun currentUserUid(): String? = auth.currentUser?.uid
    fun currentUserEmail(): String? = auth.currentUser?.email

    suspend fun ensureAnonymousSignedIn(): String {
        val current = auth.currentUser
        if (current != null) return current.uid
        val result = auth.signInAnonymously().await()
        return result.user?.uid ?: error("Accesso anonimo Firebase fallito")
    }

    suspend fun signUpMasterWithEmail(email: String, password: String): String {
        val res = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        return res.user?.uid ?: error("Registrazione Master fallita")
    }

    suspend fun signInMasterWithEmail(email: String, password: String): String {
        val res = auth.signInWithEmailAndPassword(email.trim(), password).await()
        return res.user?.uid ?: error("Accesso Master fallito")
    }

    suspend fun sendPasswordResetEmail(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    fun signOut() {
        auth.signOut()
    }

    suspend fun getFcmToken(): String = messaging.token.await()

    suspend fun createFamily(
        masterName: String,
        masterPhone: String,
        parentPinHash: String,
        parentPinPlain: String
    ): MasterRecoveryResult {
        val res = functions.getHttpsCallable("createFamily").call(
            hashMapOf(
                "masterName" to masterName,
                "masterPhone" to masterPhone,
                "parentPinHash" to parentPinHash,
                "parentPinPlain" to parentPinPlain
            )
        ).await()
        val map = res.getData() as? Map<*, *> ?: error("Risposta non valida")
        return MasterRecoveryResult(
            hasFamily = true,
            familyId = (map["familyId"] as? String).orEmpty(),
            masterName = (map["masterName"] as? String).orEmpty(),
            masterPhone = (map["masterPhone"] as? String).orEmpty(),
            parentPinHash = (map["parentPinHash"] as? String).orEmpty(),
            parentPinHint = (map["parentPinHint"] as? String).orEmpty()
        )
    }

    suspend fun getMyFamily(): MasterRecoveryResult {
        val res = functions.getHttpsCallable("getMyFamily").call(emptyMap<String, Any>()).await()
        val map = res.getData() as? Map<*, *> ?: return MasterRecoveryResult(hasFamily = false)
        val hasFamily = map["hasFamily"] as? Boolean ?: false
        if (!hasFamily) return MasterRecoveryResult(hasFamily = false)
        return MasterRecoveryResult(
            hasFamily = true,
            familyId = (map["familyId"] as? String).orEmpty(),
            masterName = (map["masterName"] as? String).orEmpty(),
            masterPhone = (map["masterPhone"] as? String).orEmpty(),
            parentPinHash = (map["parentPinHash"] as? String).orEmpty(),
            parentPinHint = (map["parentPinHint"] as? String).orEmpty()
        )
    }

    suspend fun createInviteCode(
        familyId: String,
        targetRole: AppRole,
        label: String
    ): InviteCodeResult {
        val res = functions.getHttpsCallable("createInviteCode").call(
            hashMapOf(
                "familyId" to familyId,
                "targetRole" to targetRole.name,
                "label" to label
            )
        ).await()
        val map = res.getData() as? Map<*, *> ?: error("Risposta invito non valida")
        val roleStr = (map["targetRole"] as? String) ?: targetRole.name
        return InviteCodeResult(
            pairingCode = (map["pairingCode"] as? String).orEmpty(),
            targetRole = runCatching { AppRole.valueOf(roleStr) }.getOrDefault(targetRole),
            label = (map["label"] as? String).orEmpty(),
            expiresAt = (map["expiresAt"] as? Number)?.toLong() ?: 0L
        )
    }

    suspend fun joinWithPairingCode(
        pairingCode: String,
        deviceName: String = "",
        phone: String = "",
        requireAnonymousIfUnauthenticated: Boolean = false
    ): PairingJoinedResult {
        if (requireAnonymousIfUnauthenticated && auth.currentUser == null) {
            ensureAnonymousSignedIn()
        }
        val res = functions.getHttpsCallable("joinWithPairingCode").call(
            hashMapOf(
                "pairingCode" to pairingCode.trim(),
                "deviceName" to deviceName.trim(),
                "phone" to phone.trim()
            )
        ).await()
        val map = res.getData() as? Map<*, *> ?: error("Risposta associazione non valida")
        val roleStr = (map["role"] as? String) ?: AppRole.SLAVE.name
        val phonesRaw = map["masterPhones"] as? List<*> ?: emptyList<Any>()
        return PairingJoinedResult(
            role = runCatching { AppRole.valueOf(roleStr) }.getOrDefault(AppRole.SLAVE),
            familyId = (map["familyId"] as? String).orEmpty(),
            slaveUid = (map["slaveUid"] as? String).orEmpty(),
            deviceName = (map["deviceName"] as? String).orEmpty(),
            masterPhone = (map["masterPhone"] as? String).orEmpty(),
            parentPinHash = (map["parentPinHash"] as? String).orEmpty(),
            parentPinHint = (map["parentPinHint"] as? String).orEmpty(),
            masterPhones = phonesRaw.mapNotNull { it as? String }
        )
    }

    suspend fun resetParentPin(familyId: String, newPinHash: String, newPinPlain: String) {
        functions.getHttpsCallable("resetParentPin").call(
            hashMapOf(
                "familyId" to familyId,
                "newPinHash" to newPinHash,
                "newPinPlain" to newPinPlain
            )
        ).await()
    }

    suspend fun registerFcmToken(familyId: String, role: AppRole) {
        if (familyId.isBlank() || role == AppRole.UNSET) return
        if (auth.currentUser == null) return
        val token = getFcmToken()
        functions.getHttpsCallable("registerFcmToken").call(
            hashMapOf(
                "familyId" to familyId,
                "role" to role.name,
                "token" to token
            )
        ).await()
    }

    suspend fun sendCommand(
        familyId: String,
        slaveUid: String,
        command: String,
        cameraEnabled: Boolean = false,
        cameraFacing: CameraFacing = CameraFacing.BACK,
        masterTalking: Boolean = false,
        trackingMode: TrackingMode = TrackingMode.ADAPTIVE
    ): CommandResult {
        return try {
            val payload = hashMapOf(
                "familyId" to familyId,
                "slaveUid" to slaveUid,
                "command" to command,
                "cameraEnabled" to cameraEnabled,
                "cameraFacing" to cameraFacing.name,
                "masterTalking" to masterTalking,
                "trackingMode" to trackingMode.name
            )
            val res = functions.getHttpsCallable("sendCommand").call(payload).await()
            val map = res.getData() as? Map<*, *> ?: return CommandResult.Error("Risposta vuota")
            val blocked = map["blocked"] as? Boolean ?: false
            val usage = parseUsageSnapshot(map["usage"] as? Map<*, *>)

            if (blocked) {
                CommandResult.QuotaBlocked(
                    code = (map["code"] as? String) ?: "QUOTA_90_BLOCKED",
                    metric = (map["metric"] as? String).orEmpty(),
                    percentUsed = (map["percentUsed"] as? Number)?.toDouble() ?: 90.0,
                    message = (map["message"] as? String) ?: "Soglia gratuita al 90%.",
                    usage = usage
                )
            } else {
                CommandResult.Success(
                    roomId = (map["roomId"] as? String).orEmpty(),
                    livekitUrl = (map["livekitUrl"] as? String).orEmpty(),
                    livekitToken = (map["livekitToken"] as? String).orEmpty(),
                    usage = usage
                )
            }
        } catch (t: Throwable) {
            CommandResult.Error(t.localizedMessage ?: "Errore invio comando")
        }
    }

    suspend fun setQuotaOverride(familyId: String, allowOverride: Boolean): UsageSnapshot? {
        val res = functions.getHttpsCallable("setQuotaOverride").call(
            hashMapOf("familyId" to familyId, "allowOverride" to allowOverride)
        ).await()
        val map = res.getData() as? Map<*, *> ?: return null
        return parseUsageSnapshot(map["usage"] as? Map<*, *>)
    }

    suspend fun triggerSos(
        familyId: String,
        lat: Double?,
        lon: Double?,
        batteryPct: Int?
    ): SosTriggerResult {
        if (auth.currentUser == null) ensureAnonymousSignedIn()
        val res = functions.getHttpsCallable("triggerSos").call(
            hashMapOf(
                "familyId" to familyId,
                "lat" to lat,
                "lon" to lon,
                "batteryPct" to batteryPct
            )
        ).await()
        val map = res.getData() as? Map<*, *> ?: error("Risposta SOS non valida")
        return SosTriggerResult(
            roomId = (map["roomId"] as? String).orEmpty(),
            livekitUrl = (map["livekitUrl"] as? String).orEmpty(),
            livekitToken = (map["livekitToken"] as? String).orEmpty()
        )
    }

    suspend fun reportLiveKitMinutes(familyId: String, minutes: Int) {
        if (familyId.isBlank() || auth.currentUser == null) return
        runCatching {
            functions.getHttpsCallable("reportLiveKitMinutes").call(
                hashMapOf("familyId" to familyId, "minutes" to minutes)
            ).await()
        }
    }

    suspend fun sendSlaveAlert(familyId: String, alertType: String, title: String, body: String) {
        if (familyId.isBlank() || auth.currentUser == null) return
        runCatching {
            functions.getHttpsCallable("sendSlaveAlert").call(
                hashMapOf(
                    "familyId" to familyId,
                    "alertType" to alertType,
                    "title" to title,
                    "body" to body
                )
            ).await()
        }
    }

    suspend fun publishSlaveState(familyId: String, slaveUid: String, state: SlaveState) {
        if (familyId.isBlank() || slaveUid.isBlank()) return
        db.getReference("families/$familyId/slaves/$slaveUid/state").updateChildren(
            mapOf(
                "lat" to state.lat,
                "lon" to state.lon,
                "accuracyM" to state.accuracyM,
                "speedMps" to state.speedMps,
                "locationTimestamp" to state.locationTimestamp,
                "batteryPct" to state.batteryPct,
                "isCharging" to state.isCharging,
                "gpsEnabled" to state.gpsEnabled,
                "networkType" to state.networkType,
                "lastHeartbeat" to state.lastHeartbeat,
                "appPermissionsOk" to state.appPermissionsOk,
                "missingPermissions" to state.missingPermissions
            )
        ).await()
    }

    suspend fun updateSlaveMonitorStatus(familyId: String, slaveUid: String, status: String) {
        if (familyId.isBlank() || slaveUid.isBlank()) return
        runCatching {
            db.getReference("families/$familyId/slaves/$slaveUid/state/monitorStatus")
                .setValue(status)
                .await()
        }
    }

    suspend fun publishMasterState(familyId: String, masterUid: String, state: MasterState) {
        if (familyId.isBlank() || masterUid.isBlank()) return
        db.getReference("families/$familyId/masterState/$masterUid").setValue(
            mapOf(
                "name" to state.name,
                "lat" to state.lat,
                "lon" to state.lon,
                "accuracyM" to state.accuracyM,
                "locationTimestamp" to state.locationTimestamp
            )
        ).await()
    }

    suspend fun saveGeofence(familyId: String, zone: GeofenceZone) {
        if (familyId.isBlank()) return
        val ref = if (zone.id.isBlank()) {
            db.getReference("families/$familyId/config/geofences").push()
        } else {
            db.getReference("families/$familyId/config/geofences/${zone.id}")
        }
        ref.setValue(
            mapOf(
                "name" to zone.name,
                "lat" to zone.lat,
                "lon" to zone.lon,
                "radiusM" to zone.radiusM,
                "enabled" to zone.enabled
            )
        ).await()
    }

    suspend fun deleteGeofence(familyId: String, zoneId: String) {
        if (familyId.isBlank() || zoneId.isBlank()) return
        db.getReference("families/$familyId/config/geofences/$zoneId").removeValue().await()
    }

    fun observeAllSlaves(familyId: String): Flow<List<SlaveDevice>> = callbackFlow {
        val ref = db.getReference("families/$familyId/slaves")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.map { child -> parseSlaveDevice(child) }
                trySend(list)
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeSingleSlave(familyId: String, slaveUid: String): Flow<SlaveDevice> = callbackFlow {
        val ref = db.getReference("families/$familyId/slaves/$slaveUid")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.exists()) {
                    trySend(parseSlaveDevice(snapshot))
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeMasters(familyId: String): Flow<List<MasterMember>> = callbackFlow {
        val ref = db.getReference("families/$familyId/masters")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.map { child ->
                    MasterMember(
                        uid = child.key.orEmpty(),
                        name = child.child("name").getValue(String::class.java) ?: "Genitore",
                        email = child.child("email").getValue(String::class.java).orEmpty(),
                        phone = child.child("phone").getValue(String::class.java).orEmpty(),
                        isOwner = child.child("isOwner").getValue(Boolean::class.java) ?: false,
                        joinedAt = child.child("joinedAt").getValue(Long::class.java) ?: 0L
                    )
                }.sortedByDescending { it.isOwner }
                trySend(list)
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeMasterStates(familyId: String): Flow<List<MasterState>> = callbackFlow {
        val ref = db.getReference("families/$familyId/masterState")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.map { child ->
                    MasterState(
                        uid = child.key.orEmpty(),
                        name = child.child("name").getValue(String::class.java) ?: "Genitore",
                        lat = child.child("lat").getValue(Double::class.java) ?: 0.0,
                        lon = child.child("lon").getValue(Double::class.java) ?: 0.0,
                        accuracyM = child.child("accuracyM").getValue(Double::class.java)?.toFloat() ?: 0f,
                        locationTimestamp = child.child("locationTimestamp").getValue(Long::class.java) ?: 0L
                    )
                }
                trySend(list)
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeParentPinHint(familyId: String): Flow<String> = callbackFlow {
        val ref = db.getReference("families/$familyId/masterSecrets/parentPinHint")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.getValue(String::class.java).orEmpty())
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeParentPinHash(familyId: String): Flow<String> = callbackFlow {
        val ref = db.getReference("families/$familyId/config/parentPinHash")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val hash = snapshot.getValue(String::class.java).orEmpty()
                if (hash.isNotBlank()) trySend(hash)
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeMasterPhones(familyId: String): Flow<List<String>> = callbackFlow {
        val ref = db.getReference("families/$familyId/config/masterPhones")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val phones = snapshot.children.mapNotNull { it.getValue(String::class.java) }
                trySend(phones)
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeGeofences(familyId: String): Flow<List<GeofenceZone>> = callbackFlow {
        val ref = db.getReference("families/$familyId/config/geofences")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { child ->
                    val name = child.child("name").getValue(String::class.java) ?: return@mapNotNull null
                    GeofenceZone(
                        id = child.key.orEmpty(),
                        name = name,
                        lat = child.child("lat").getValue(Double::class.java) ?: 0.0,
                        lon = child.child("lon").getValue(Double::class.java) ?: 0.0,
                        radiusM = child.child("radiusM").getValue(Double::class.java)?.toFloat() ?: 120f,
                        enabled = child.child("enabled").getValue(Boolean::class.java) ?: true
                    )
                }
                trySend(list)
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeAuditLog(familyId: String): Flow<List<AuditEvent>> = callbackFlow {
        val ref = db.getReference("families/$familyId/auditLog").limitToLast(40)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.map { child ->
                    AuditEvent(
                        id = child.key.orEmpty(),
                        type = child.child("type").getValue(String::class.java).orEmpty(),
                        actor = child.child("actor").getValue(String::class.java).orEmpty(),
                        timestamp = child.child("timestamp").getValue(Long::class.java) ?: 0L,
                        detail = child.child("detail").getValue(String::class.java).orEmpty()
                    )
                }.sortedByDescending { it.timestamp }
                trySend(list)
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeCurrentMonthUsage(familyId: String): Flow<UsageSnapshot> = callbackFlow {
        val monthKey = currentUtcMonthKey()
        val ref = db.getReference("families/$familyId/usage/$monthKey")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val calls = snapshot.child("functionCalls").getValue(Long::class.java) ?: 0L
                val dbKb = snapshot.child("dbDownloadKb").getValue(Long::class.java) ?: 0L
                val lkMin = snapshot.child("livekitMinutes").getValue(Long::class.java) ?: 0L
                val overrideMonth = snapshot.child("overrideMonth").getValue(String::class.java).orEmpty()
                val dbMb = (dbKb / 1024.0)
                val maxPct = maxOf(
                    calls * 100.0 / 2_000_000.0,
                    dbMb * 100.0 / 10_000.0,
                    lkMin * 100.0 / 5_000.0
                )
                val overrideActive = overrideMonth == monthKey
                trySend(
                    UsageSnapshot(
                        month = monthKey,
                        functionCalls = calls,
                        dbDownloadMb = String.format(Locale.US, "%.2f", dbMb).toDouble(),
                        livekitMinutes = lkMin,
                        maxPercentUsed = String.format(Locale.US, "%.1f", maxPct).toDouble(),
                        overrideActive = overrideActive,
                        blockedAt90 = maxPct >= 90.0 && !overrideActive
                    )
                )
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    private fun parseSlaveDevice(snapshot: DataSnapshot): SlaveDevice {
        val info = snapshot.child("info")
        val stateSnap = snapshot.child("state")
        val sessionSnap = snapshot.child("activeSession")

        val modeStr = info.child("trackingMode").getValue(String::class.java) ?: "ADAPTIVE"
        val typeStr = sessionSnap.child("type").getValue(String::class.java) ?: "NONE"
        val facingStr = sessionSnap.child("cameraFacing").getValue(String::class.java) ?: "BACK"

        return SlaveDevice(
            uid = snapshot.key.orEmpty(),
            name = info.child("name").getValue(String::class.java) ?: "Protetto",
            trackingMode = runCatching { TrackingMode.valueOf(modeStr) }.getOrDefault(TrackingMode.ADAPTIVE),
            state = SlaveState(
                lat = stateSnap.child("lat").getValue(Double::class.java) ?: 0.0,
                lon = stateSnap.child("lon").getValue(Double::class.java) ?: 0.0,
                accuracyM = stateSnap.child("accuracyM").getValue(Double::class.java)?.toFloat() ?: 0f,
                speedMps = stateSnap.child("speedMps").getValue(Double::class.java)?.toFloat() ?: 0f,
                locationTimestamp = stateSnap.child("locationTimestamp").getValue(Long::class.java) ?: 0L,
                batteryPct = stateSnap.child("batteryPct").getValue(Int::class.java) ?: -1,
                isCharging = stateSnap.child("isCharging").getValue(Boolean::class.java) ?: false,
                gpsEnabled = stateSnap.child("gpsEnabled").getValue(Boolean::class.java) ?: true,
                networkType = stateSnap.child("networkType").getValue(String::class.java) ?: "UNKNOWN",
                lastHeartbeat = stateSnap.child("lastHeartbeat").getValue(Long::class.java) ?: 0L,
                appPermissionsOk = stateSnap.child("appPermissionsOk").getValue(Boolean::class.java) ?: false,
                missingPermissions = stateSnap.child("missingPermissions").getValue(String::class.java).orEmpty(),
                monitorStatus = stateSnap.child("monitorStatus").getValue(String::class.java).orEmpty()
            ),
            activeSession = ActiveSession(
                type = runCatching { SessionType.valueOf(typeStr) }.getOrDefault(SessionType.NONE),
                roomId = sessionSnap.child("roomId").getValue(String::class.java).orEmpty(),
                startedBy = sessionSnap.child("startedBy").getValue(String::class.java).orEmpty(),
                startedByName = sessionSnap.child("startedByName").getValue(String::class.java).orEmpty(),
                startedAt = sessionSnap.child("startedAt").getValue(Long::class.java) ?: 0L,
                masterTalking = sessionSnap.child("masterTalking").getValue(Boolean::class.java) ?: false,
                cameraEnabled = sessionSnap.child("cameraEnabled").getValue(Boolean::class.java) ?: false,
                cameraFacing = runCatching { CameraFacing.valueOf(facingStr) }.getOrDefault(CameraFacing.BACK),
                slaveLivekitUrl = sessionSnap.child("slaveLivekitUrl").getValue(String::class.java).orEmpty(),
                slaveLivekitToken = sessionSnap.child("slaveLivekitToken").getValue(String::class.java).orEmpty()
            )
        )
    }

    private fun currentUtcMonthKey(): String {
        val sdf = SimpleDateFormat("yyyy-MM", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun parseUsageSnapshot(map: Map<*, *>?): UsageSnapshot? {
        if (map == null) return null
        return UsageSnapshot(
            month = (map["month"] as? String).orEmpty(),
            functionCalls = (map["functionCalls"] as? Number)?.toLong() ?: 0L,
            dbDownloadMb = (map["dbDownloadMb"] as? Number)?.toDouble() ?: 0.0,
            livekitMinutes = (map["livekitMinutes"] as? Number)?.toLong() ?: 0L,
            maxPercentUsed = (map["maxPercentUsed"] as? Number)?.toDouble() ?: 0.0,
            overrideActive = (map["overrideActive"] as? Boolean) ?: false,
            blockedAt90 = (map["blockedAt90"] as? Boolean) ?: false
        )
    }
}
