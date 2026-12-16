package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.kistGuardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kistguard_dpc_store"
)

class KistGuardStore(context: Context) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.kistGuardDataStore

    private object Keys {
        val PROJECT_ID = stringPreferencesKey("project_id")
        val DATABASE_ID = stringPreferencesKey("database_id")
        val POLICY_TOKEN = stringPreferencesKey("policy_token")
        val ENROLLED_AT = longPreferencesKey("enrolled_at")
        val CACHED_POLICY_JSON = stringPreferencesKey("cached_policy_json")
        val LAST_SYNC_MILLIS = longPreferencesKey("last_sync_millis")
        val LAST_SYNC_ERROR = stringPreferencesKey("last_sync_error")
        val LAST_RAW_JSON = stringPreferencesKey("last_raw_json")
        val AUDIT_LOG_JSON = stringPreferencesKey("audit_log_json")
        val OFFLINE_UNLOCKED_VERSION = intPreferencesKey("offline_unlocked_version")
        val USED_OFFLINE_CODES_JSON = stringPreferencesKey("used_offline_codes_json")
        val FRP_ACCOUNT_IDS = stringPreferencesKey("frp_account_ids")
    }

    val stateFlow: Flow<StoredDpcState> = dataStore.data.map { prefs ->
        val config = DpcConnectionConfig(
            projectId = prefs[Keys.PROJECT_ID].orEmpty()
                .ifBlank { KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID },
            databaseId = prefs[Keys.DATABASE_ID].orEmpty()
                .ifBlank { KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID },
            policyToken = prefs[Keys.POLICY_TOKEN].orEmpty(),
            enrolledAtMillis = prefs[Keys.ENROLLED_AT] ?: 0L,
            frpAccountIds = prefs[Keys.FRP_ACCOUNT_IDS].orEmpty()
        )
        val cachedPolicy = prefs[Keys.CACHED_POLICY_JSON]?.let { DevicePolicy.fromJsonString(it) }
        val auditEntries = parseAuditLog(prefs[Keys.AUDIT_LOG_JSON].orEmpty())
        val usedCodes = parseStringArray(prefs[Keys.USED_OFFLINE_CODES_JSON].orEmpty())
        StoredDpcState(
            config = config,
            cachedPolicy = cachedPolicy,
            lastSyncMillis = prefs[Keys.LAST_SYNC_MILLIS] ?: 0L,
            lastSyncError = prefs[Keys.LAST_SYNC_ERROR]?.ifBlank { null },
            lastRawJson = prefs[Keys.LAST_RAW_JSON].orEmpty(),
            auditEntries = auditEntries,
            offlineUnlockedVersion = prefs[Keys.OFFLINE_UNLOCKED_VERSION] ?: 0,
            usedOfflineCodes = usedCodes
        )
    }

    suspend fun getCurrentState(): StoredDpcState = stateFlow.first()

    suspend fun saveConfig(config: DpcConnectionConfig) {
        dataStore.edit { prefs ->
            prefs[Keys.PROJECT_ID] = config.projectId.trim()
            prefs[Keys.DATABASE_ID] = config.databaseId.trim()
            prefs[Keys.POLICY_TOKEN] = config.policyToken.trim()
            prefs[Keys.ENROLLED_AT] = if (config.enrolledAtMillis > 0L) {
                config.enrolledAtMillis
            } else {
                System.currentTimeMillis()
            }
            if (config.frpAccountIds.isNotBlank()) {
                prefs[Keys.FRP_ACCOUNT_IDS] = config.frpAccountIds.trim()
            }
            prefs[Keys.LAST_SYNC_ERROR] = ""
        }
    }

    suspend fun saveFrpAccountIds(frpAccountIds: String) {
        dataStore.edit { prefs ->
            prefs[Keys.FRP_ACCOUNT_IDS] = frpAccountIds.trim()
        }
    }

    suspend fun saveSyncSuccess(
        policy: DevicePolicy,
        rawJson: String,
        eventType: String,
        summary: String
    ) {
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            prefs[Keys.CACHED_POLICY_JSON] = policy.toJsonString()
            prefs[Keys.LAST_SYNC_MILLIS] = now
            prefs[Keys.LAST_SYNC_ERROR] = ""
            prefs[Keys.LAST_RAW_JSON] = rawJson

            val existing = parseAuditLog(prefs[Keys.AUDIT_LOG_JSON].orEmpty()).toMutableList()
            val shouldAppend = existing.firstOrNull()?.let { latest ->
                latest.eventType != eventType ||
                    latest.commandVersion != policy.commandVersion ||
                    latest.policyStatus != policy.policyStatus.rawValue ||
                    latest.summary != summary
            } ?: true

            if (shouldAppend) {
                existing.add(
                    0,
                    SyncAuditEntry(
                        timestampMillis = now,
                        eventType = eventType,
                        summary = summary,
                        commandVersion = policy.commandVersion,
                        policyStatus = policy.policyStatus.rawValue
                    )
                )
                prefs[Keys.AUDIT_LOG_JSON] = serializeAuditLog(existing.take(40))
            }
        }
    }

    suspend fun saveSyncError(errorMessage: String) {
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_ERROR] = errorMessage
            val existing = parseAuditLog(prefs[Keys.AUDIT_LOG_JSON].orEmpty()).toMutableList()
            val latest = existing.firstOrNull()
            if (latest == null || latest.eventType != "SYNC_ERROR" || latest.summary != errorMessage) {
                existing.add(
                    0,
                    SyncAuditEntry(
                        timestampMillis = now,
                        eventType = "SYNC_ERROR",
                        summary = errorMessage,
                        commandVersion = latest?.commandVersion ?: 0,
                        policyStatus = latest?.policyStatus ?: "unknown"
                    )
                )
                prefs[Keys.AUDIT_LOG_JSON] = serializeAuditLog(existing.take(40))
            }
        }
    }

    suspend fun appendAuditEntry(
        eventType: String,
        summary: String,
        commandVersion: Int = 0,
        policyStatus: String = "active"
    ) {
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            val existing = parseAuditLog(prefs[Keys.AUDIT_LOG_JSON].orEmpty()).toMutableList()
            existing.add(
                0,
                SyncAuditEntry(
                    timestampMillis = now,
                    eventType = eventType,
                    summary = summary,
                    commandVersion = commandVersion,
                    policyStatus = policyStatus
                )
            )
            prefs[Keys.AUDIT_LOG_JSON] = serializeAuditLog(existing.take(40))
        }
    }

    suspend fun applyOfflineUnlock(
        enteredCodeDigits: String,
        nextDueDateAfterUnlock: String
    ): DevicePolicy? {
        var updatedPolicy: DevicePolicy? = null
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            val current = prefs[Keys.CACHED_POLICY_JSON]?.let { DevicePolicy.fromJsonString(it) } ?: return@edit
            val unlocked = current.copy(
                policyStatus = PolicyStatus.ACTIVE,
                nextDueDate = nextDueDateAfterUnlock,
                lockTitle = "Device Active (Offline Unlock)",
                lockMessage = "Unlocked offline via Retailer PIN. Next due date $nextDueDateAfterUnlock."
            )
            updatedPolicy = unlocked
            prefs[Keys.CACHED_POLICY_JSON] = unlocked.toJsonString()
            prefs[Keys.OFFLINE_UNLOCKED_VERSION] = current.commandVersion
            prefs[Keys.LAST_SYNC_ERROR] = ""

            val used = parseStringArray(prefs[Keys.USED_OFFLINE_CODES_JSON].orEmpty()).toMutableList()
            if (enteredCodeDigits.isNotBlank() && !used.contains(enteredCodeDigits)) {
                used.add(0, enteredCodeDigits)
            }
            prefs[Keys.USED_OFFLINE_CODES_JSON] = JSONArray(used.take(20)).toString()

            val existing = parseAuditLog(prefs[Keys.AUDIT_LOG_JSON].orEmpty()).toMutableList()
            existing.add(
                0,
                SyncAuditEntry(
                    timestampMillis = now,
                    eventType = "OFFLINE_UNLOCKED",
                    summary = "Unlocked offline via Retailer 8-digit PIN (next due $nextDueDateAfterUnlock).",
                    commandVersion = current.commandVersion,
                    policyStatus = PolicyStatus.ACTIVE.rawValue
                )
            )
            prefs[Keys.AUDIT_LOG_JSON] = serializeAuditLog(existing.take(40))
        }
        return updatedPolicy
    }

    suspend fun applyOfflineLock(
        reasonTitle: String,
        reasonMessage: String,
        eventType: String = "OFFLINE_AUTO_LOCKED",
        consumedCodeDigits: String = ""
    ): DevicePolicy? {
        var updatedPolicy: DevicePolicy? = null
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            val current = prefs[Keys.CACHED_POLICY_JSON]?.let { DevicePolicy.fromJsonString(it) } ?: return@edit
            val locked = current.copy(
                policyStatus = PolicyStatus.LOCKED,
                lockTitle = reasonTitle,
                lockMessage = reasonMessage
            )
            updatedPolicy = locked
            prefs[Keys.CACHED_POLICY_JSON] = locked.toJsonString()
            if (consumedCodeDigits.isNotBlank()) {
                val used = parseStringArray(prefs[Keys.USED_OFFLINE_CODES_JSON].orEmpty()).toMutableList()
                if (!used.contains(consumedCodeDigits)) {
                    used.add(0, consumedCodeDigits)
                }
                prefs[Keys.USED_OFFLINE_CODES_JSON] = JSONArray(used.take(20)).toString()
            }

            val existing = parseAuditLog(prefs[Keys.AUDIT_LOG_JSON].orEmpty()).toMutableList()
            existing.add(
                0,
                SyncAuditEntry(
                    timestampMillis = now,
                    eventType = eventType,
                    summary = reasonMessage,
                    commandVersion = current.commandVersion,
                    policyStatus = PolicyStatus.LOCKED.rawValue
                )
            )
            prefs[Keys.AUDIT_LOG_JSON] = serializeAuditLog(existing.take(40))
        }
        return updatedPolicy
    }

    suspend fun clearOfflineUnlockGuard() {
        dataStore.edit { prefs ->
            prefs[Keys.OFFLINE_UNLOCKED_VERSION] = 0
        }
    }

    suspend fun clearEnrollment() {
        dataStore.edit { prefs ->
            prefs[Keys.POLICY_TOKEN] = ""
            prefs[Keys.ENROLLED_AT] = 0L
            prefs[Keys.CACHED_POLICY_JSON] = ""
            prefs[Keys.LAST_SYNC_MILLIS] = 0L
            prefs[Keys.LAST_SYNC_ERROR] = ""
            prefs[Keys.LAST_RAW_JSON] = ""
            prefs[Keys.OFFLINE_UNLOCKED_VERSION] = 0
            prefs[Keys.USED_OFFLINE_CODES_JSON] = ""
            prefs[Keys.FRP_ACCOUNT_IDS] = ""
        }
    }

    private fun parseStringArray(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseAuditLog(json: String): List<SyncAuditEntry> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        SyncAuditEntry(
                            timestampMillis = obj.optLong("timestampMillis", 0L),
                            eventType = obj.optString("eventType", "INFO"),
                            summary = obj.optString("summary", ""),
                            commandVersion = obj.optInt("commandVersion", 0),
                            policyStatus = obj.optString("policyStatus", "active")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeAuditLog(entries: List<SyncAuditEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("timestampMillis", entry.timestampMillis)
                    put("eventType", entry.eventType)
                    put("summary", entry.summary)
                    put("commandVersion", entry.commandVersion)
                    put("policyStatus", entry.policyStatus)
                }
            )
        }
        return array.toString()
    }
}
