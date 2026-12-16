package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.retailerDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kistguard_retailer_store"
)

data class CloudAccountState(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val profileSyncedToCloud: Boolean = false
) {
    val isSignedIn: Boolean get() = uid.isNotBlank()
}

data class StoredRetailerState(
    val profile: RetailerProfile = RetailerProfile(),
    val devices: List<FinancedDeviceRecord> = emptyList(),
    val activeMode: String = "RETAILER",
    val securityConfig: RetailerSecurityConfig = RetailerSecurityConfig()
)

class RetailerStore(
    context: Context,
    private val defaultPackageName: String,
    private val defaultChecksum: String
) {
    private val dataStore = context.applicationContext.retailerDataStore

    private object Keys {
        val RETAILER_PROFILE_JSON = stringPreferencesKey("retailer_profile_json")
        val FINANCED_DEVICES_JSON = stringPreferencesKey("financed_devices_json")
        val ACTIVE_APP_MODE = stringPreferencesKey("active_app_mode")
        val RETAILER_SECURITY_JSON = stringPreferencesKey("retailer_security_json")
    }

    val stateFlow: Flow<StoredRetailerState> = dataStore.data.map { prefs ->
        val profileJson = prefs[Keys.RETAILER_PROFILE_JSON].orEmpty()
        val profile = if (profileJson.isNotBlank()) {
            runCatching {
                RetailerProfile.fromJson(
                    JSONObject(profileJson),
                    fallbackPkg = defaultPackageName,
                    fallbackChecksum = defaultChecksum
                )
            }.getOrDefault(
                RetailerProfile(
                    dpcPackageName = defaultPackageName,
                    dpcChecksumSha256 = defaultChecksum
                )
            )
        } else {
            RetailerProfile(
                dpcPackageName = defaultPackageName,
                dpcChecksumSha256 = defaultChecksum
            )
        }

        val devicesJson = prefs[Keys.FINANCED_DEVICES_JSON].orEmpty()
        val devices = parseDevices(devicesJson)
        val mode = prefs[Keys.ACTIVE_APP_MODE].orEmpty().ifBlank { "RETAILER" }
        val securityJson = prefs[Keys.RETAILER_SECURITY_JSON].orEmpty()
        val securityConfig = if (securityJson.isNotBlank()) {
            runCatching { RetailerSecurityConfig.fromJson(JSONObject(securityJson)) }
                .getOrDefault(RetailerSecurityConfig())
        } else {
            RetailerSecurityConfig()
        }

        StoredRetailerState(
            profile = profile,
            devices = devices,
            activeMode = mode,
            securityConfig = securityConfig
        )
    }

    suspend fun getCurrentState(): StoredRetailerState = stateFlow.first()

    suspend fun saveProfile(profile: RetailerProfile) {
        dataStore.edit { prefs ->
            prefs[Keys.RETAILER_PROFILE_JSON] = profile.toJson().toString()
        }
    }

    suspend fun saveDevices(devices: List<FinancedDeviceRecord>) {
        dataStore.edit { prefs ->
            val arr = JSONArray()
            devices.forEach { arr.put(it.toJson()) }
            prefs[Keys.FINANCED_DEVICES_JSON] = arr.toString()
        }
    }

    suspend fun setActiveMode(mode: String) {
        dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_APP_MODE] = mode
        }
    }

    suspend fun saveSecurityConfig(config: RetailerSecurityConfig) {
        dataStore.edit { prefs ->
            prefs[Keys.RETAILER_SECURITY_JSON] = config.toJson().toString()
        }
    }

    private fun parseDevices(json: String): List<FinancedDeviceRecord> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(FinancedDeviceRecord.fromJson(it)) }
                }
            }
        }.getOrDefault(emptyList())
    }
}
