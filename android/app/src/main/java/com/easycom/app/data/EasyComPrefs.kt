package com.easycom.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "easycom_prefs")

data class EasyComSettings(
    val role: AppRole = AppRole.UNSET,
    val familyId: String = "",
    val slaveUid: String = "",
    val deviceName: String = "",
    val parentPinHash: String = "",
    val parentPinHint: String = "",
    val masterPhoneNumber: String = "",
    val masterPhones: List<String> = emptyList(),
    val trackingMode: TrackingMode = TrackingMode.ADAPTIVE
)

object PhoneListCodec {
    private const val SEP = "|"

    fun serialize(phones: List<String>): String =
        phones.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(SEP)

    fun parse(raw: String?): List<String> =
        raw.orEmpty().split(SEP).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

class EasyComPrefs(private val context: Context) {

    private object Keys {
        val ROLE = stringPreferencesKey("role")
        val FAMILY_ID = stringPreferencesKey("family_id")
        val SLAVE_UID = stringPreferencesKey("slave_uid")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val PARENT_PIN_HASH = stringPreferencesKey("parent_pin_hash")
        val PARENT_PIN_HINT = stringPreferencesKey("parent_pin_hint")
        val MASTER_PHONE = stringPreferencesKey("master_phone")
        val MASTER_PHONES = stringPreferencesKey("master_phones")
        val TRACKING_MODE = stringPreferencesKey("tracking_mode")
    }

    val settingsFlow: Flow<EasyComSettings> = context.dataStore.data.map { prefs ->
        val singlePhone = prefs[Keys.MASTER_PHONE].orEmpty()
        val parsedPhones = PhoneListCodec.parse(prefs[Keys.MASTER_PHONES])
        val effectivePhones = if (parsedPhones.isNotEmpty()) {
            parsedPhones
        } else if (singlePhone.isNotBlank()) {
            listOf(singlePhone)
        } else {
            emptyList()
        }

        EasyComSettings(
            role = prefs[Keys.ROLE]?.let { runCatching { AppRole.valueOf(it) }.getOrNull() } ?: AppRole.UNSET,
            familyId = prefs[Keys.FAMILY_ID].orEmpty(),
            slaveUid = prefs[Keys.SLAVE_UID].orEmpty(),
            deviceName = prefs[Keys.DEVICE_NAME].orEmpty(),
            parentPinHash = prefs[Keys.PARENT_PIN_HASH].orEmpty(),
            parentPinHint = prefs[Keys.PARENT_PIN_HINT].orEmpty(),
            masterPhoneNumber = singlePhone,
            masterPhones = effectivePhones,
            trackingMode = prefs[Keys.TRACKING_MODE]?.let {
                runCatching { TrackingMode.valueOf(it) }.getOrNull()
            } ?: TrackingMode.ADAPTIVE
        )
    }

    suspend fun getCurrent(): EasyComSettings = settingsFlow.first()

    suspend fun saveMasterSetup(
        familyId: String,
        deviceName: String,
        parentPinHash: String,
        parentPinHint: String,
        masterPhoneNumber: String
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ROLE] = AppRole.MASTER.name
            prefs[Keys.FAMILY_ID] = familyId
            prefs[Keys.SLAVE_UID] = ""
            prefs[Keys.DEVICE_NAME] = deviceName
            prefs[Keys.PARENT_PIN_HASH] = parentPinHash
            prefs[Keys.PARENT_PIN_HINT] = parentPinHint
            prefs[Keys.MASTER_PHONE] = masterPhoneNumber
            prefs[Keys.TRACKING_MODE] = TrackingMode.ADAPTIVE.name
        }
    }

    suspend fun saveSlaveSetup(
        familyId: String,
        slaveUid: String,
        deviceName: String,
        parentPinHash: String,
        masterPhones: List<String>
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ROLE] = AppRole.SLAVE.name
            prefs[Keys.FAMILY_ID] = familyId
            prefs[Keys.SLAVE_UID] = slaveUid
            prefs[Keys.DEVICE_NAME] = deviceName
            prefs[Keys.PARENT_PIN_HASH] = parentPinHash
            prefs[Keys.PARENT_PIN_HINT] = ""
            prefs[Keys.MASTER_PHONE] = masterPhones.firstOrNull().orEmpty()
            prefs[Keys.MASTER_PHONES] = PhoneListCodec.serialize(masterPhones)
            prefs[Keys.TRACKING_MODE] = TrackingMode.ADAPTIVE.name
        }
    }

    suspend fun setTrackingMode(mode: TrackingMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TRACKING_MODE] = mode.name
        }
    }

    suspend fun updateParentPin(pinHash: String, pinHint: String = "") {
        context.dataStore.edit { prefs ->
            prefs[Keys.PARENT_PIN_HASH] = pinHash
            if (pinHint.isNotBlank()) {
                prefs[Keys.PARENT_PIN_HINT] = pinHint
            }
        }
    }

    suspend fun updateMasterPhones(phones: List<String>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.MASTER_PHONES] = PhoneListCodec.serialize(phones)
            prefs[Keys.MASTER_PHONE] = phones.firstOrNull().orEmpty()
        }
    }

    suspend fun clearAll() {
        context.dataStore.edit { it.clear() }
    }
}
