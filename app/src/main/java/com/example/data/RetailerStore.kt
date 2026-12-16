package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.retailerDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kistguard_retailer_store"
)

data class RetailerCloudSession(
    val webApiKey: String = defaultBuildConfigApiKey(),
    val uid: String = "",
    val email: String = "",
    val emailVerified: Boolean = false,
    val idToken: String = "",
    val refreshToken: String = "",
    val expiresAtMillis: Long = 0L,
    val profileSyncedToCloud: Boolean = false
) {
    val isSignedIn: Boolean get() = uid.isNotBlank() && refreshToken.isNotBlank()
    val isVerifiedCloudReady: Boolean get() = isSignedIn && emailVerified
}

private fun defaultBuildConfigApiKey(): String {
    val raw = BuildConfig.FIREBASE_WEB_API_KEY.trim()
    return if (raw == "FIREBASE_WEB_API_KEY_DEFAULT_VALUE") "" else raw
}

data class StoredRetailerState(
    val profile: RetailerProfile = RetailerProfile(),
    val devices: List<FinancedDeviceRecord> = emptyList(),
    val activeMode: String = "RETAILER",
    val cloudSession: RetailerCloudSession = RetailerCloudSession()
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
        val CLOUD_WEB_API_KEY = stringPreferencesKey("cloud_web_api_key")
        val CLOUD_UID = stringPreferencesKey("cloud_uid")
        val CLOUD_EMAIL = stringPreferencesKey("cloud_email")
        val CLOUD_EMAIL_VERIFIED = booleanPreferencesKey("cloud_email_verified")
        val CLOUD_ID_TOKEN = stringPreferencesKey("cloud_id_token")
        val CLOUD_REFRESH_TOKEN = stringPreferencesKey("cloud_refresh_token")
        val CLOUD_EXPIRES_AT = longPreferencesKey("cloud_expires_at")
        val CLOUD_PROFILE_SYNCED = booleanPreferencesKey("cloud_profile_synced")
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
        val storedApiKey = prefs[Keys.CLOUD_WEB_API_KEY].orEmpty()
        val resolvedApiKey = storedApiKey.ifBlank { defaultBuildConfigApiKey() }

        val session = RetailerCloudSession(
            webApiKey = resolvedApiKey,
            uid = prefs[Keys.CLOUD_UID].orEmpty(),
            email = prefs[Keys.CLOUD_EMAIL].orEmpty(),
            emailVerified = prefs[Keys.CLOUD_EMAIL_VERIFIED] ?: false,
            idToken = prefs[Keys.CLOUD_ID_TOKEN].orEmpty(),
            refreshToken = prefs[Keys.CLOUD_REFRESH_TOKEN].orEmpty(),
            expiresAtMillis = prefs[Keys.CLOUD_EXPIRES_AT] ?: 0L,
            profileSyncedToCloud = prefs[Keys.CLOUD_PROFILE_SYNCED] ?: false
        )

        StoredRetailerState(
            profile = profile,
            devices = devices,
            activeMode = mode,
            cloudSession = session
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

    suspend fun saveCloudSession(session: RetailerCloudSession) {
        dataStore.edit { prefs ->
            prefs[Keys.CLOUD_WEB_API_KEY] = session.webApiKey.trim()
            prefs[Keys.CLOUD_UID] = session.uid
            prefs[Keys.CLOUD_EMAIL] = session.email
            prefs[Keys.CLOUD_EMAIL_VERIFIED] = session.emailVerified
            prefs[Keys.CLOUD_ID_TOKEN] = session.idToken
            prefs[Keys.CLOUD_REFRESH_TOKEN] = session.refreshToken
            prefs[Keys.CLOUD_EXPIRES_AT] = session.expiresAtMillis
            prefs[Keys.CLOUD_PROFILE_SYNCED] = session.profileSyncedToCloud
        }
    }

    suspend fun clearCloudSession(keepApiKey: Boolean = true) {
        dataStore.edit { prefs ->
            if (!keepApiKey) {
                prefs[Keys.CLOUD_WEB_API_KEY] = ""
            }
            prefs[Keys.CLOUD_UID] = ""
            prefs[Keys.CLOUD_EMAIL] = ""
            prefs[Keys.CLOUD_EMAIL_VERIFIED] = false
            prefs[Keys.CLOUD_ID_TOKEN] = ""
            prefs[Keys.CLOUD_REFRESH_TOKEN] = ""
            prefs[Keys.CLOUD_EXPIRES_AT] = 0L
            prefs[Keys.CLOUD_PROFILE_SYNCED] = false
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
