package com.example.data

import org.json.JSONObject

object KistGuardDefaults {
    const val DEFAULT_FIREBASE_PROJECT_ID = "silicon-fx-6pz3c"
    const val DEFAULT_FIRESTORE_DATABASE_ID = "ai-studio-android-kistguar-f8e1e1ea-6692-4642-99a3-6fd31634d21e"
    const val POLL_INTERVAL_MS = 15_000L
    const val BACKGROUND_JOB_INTERVAL_MS = 15L * 60L * 1000L
}

enum class PolicyStatus(val rawValue: String) {
    ACTIVE("active"),
    WARNING("warning"),
    LOCKED("locked"),
    RELEASED("released");

    companion object {
        fun fromRaw(raw: String?): PolicyStatus {
            return entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) }
                ?: ACTIVE
        }
    }
}

data class DevicePolicy(
    val ownerId: String = "",
    val deviceId: String = "",
    val activationKey: String = "",
    val policyStatus: PolicyStatus = PolicyStatus.ACTIVE,
    val lockTitle: String = "",
    val lockMessage: String = "",
    val shopName: String = "",
    val supportPhone: String = "",
    val upiId: String = "",
    val overdueAmount: Double = 0.0,
    val nextDueDate: String = "",
    val disableFactoryReset: Boolean = false,
    val disableSafeBoot: Boolean = false,
    val disableUsbTransfer: Boolean = false,
    val disableUninstall: Boolean = false,
    val commandVersion: Int = 1,
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("ownerId", ownerId)
            put("deviceId", deviceId)
            put("activationKey", activationKey)
            put("policyStatus", policyStatus.rawValue)
            put("lockTitle", lockTitle)
            put("lockMessage", lockMessage)
            put("shopName", shopName)
            put("supportPhone", supportPhone)
            put("upiId", upiId)
            put("overdueAmount", overdueAmount)
            put("nextDueDate", nextDueDate)
            put("disableFactoryReset", disableFactoryReset)
            put("disableSafeBoot", disableSafeBoot)
            put("disableUsbTransfer", disableUsbTransfer)
            put("disableUninstall", disableUninstall)
            put("commandVersion", commandVersion)
            put("createdAt", createdAt)
            put("updatedAt", updatedAt)
        }.toString()
    }

    companion object {
        fun fromJsonString(json: String): DevicePolicy? {
            return runCatching {
                val obj = JSONObject(json)
                DevicePolicy(
                    ownerId = obj.optString("ownerId"),
                    deviceId = obj.optString("deviceId"),
                    activationKey = obj.optString("activationKey"),
                    policyStatus = PolicyStatus.fromRaw(obj.optString("policyStatus")),
                    lockTitle = obj.optString("lockTitle"),
                    lockMessage = obj.optString("lockMessage"),
                    shopName = obj.optString("shopName"),
                    supportPhone = obj.optString("supportPhone"),
                    upiId = obj.optString("upiId"),
                    overdueAmount = obj.optDouble("overdueAmount", 0.0),
                    nextDueDate = obj.optString("nextDueDate"),
                    disableFactoryReset = obj.optBoolean("disableFactoryReset", false),
                    disableSafeBoot = obj.optBoolean("disableSafeBoot", false),
                    disableUsbTransfer = obj.optBoolean("disableUsbTransfer", false),
                    disableUninstall = obj.optBoolean("disableUninstall", false),
                    commandVersion = obj.optInt("commandVersion", 1),
                    createdAt = obj.optString("createdAt"),
                    updatedAt = obj.optString("updatedAt")
                )
            }.getOrNull()
        }
    }
}

data class DpcConnectionConfig(
    val projectId: String = KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID,
    val databaseId: String = KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID,
    val policyToken: String = "",
    val enrolledAtMillis: Long = 0L,
    val frpAccountIds: String = ""
) {
    val isConfigured: Boolean
        get() = KistGuardValidators.isValidPolicyToken(policyToken) &&
            KistGuardValidators.isValidFirebaseId(projectId) &&
            KistGuardValidators.isValidFirebaseId(databaseId)

    val parsedFrpIds: List<String>
        get() = KistGuardValidators.parseFrpAccountIds(frpAccountIds)
}

data class SyncAuditEntry(
    val timestampMillis: Long,
    val eventType: String,
    val summary: String,
    val commandVersion: Int,
    val policyStatus: String
)

data class StoredDpcState(
    val config: DpcConnectionConfig = DpcConnectionConfig(),
    val cachedPolicy: DevicePolicy? = null,
    val lastSyncMillis: Long = 0L,
    val lastSyncError: String? = null,
    val lastRawJson: String = "",
    val auditEntries: List<SyncAuditEntry> = emptyList(),
    val offlineUnlockedVersion: Int = 0,
    val usedOfflineCodes: List<String> = emptyList()
)

sealed class PolicyFetchResult {
    data class Success(val policy: DevicePolicy, val rawJson: String) : PolicyFetchResult()
    data class NotFound(val message: String) : PolicyFetchResult()
    data class Error(val message: String) : PolicyFetchResult()
}

data class ParsedProvisioningInput(
    val policyToken: String,
    val projectId: String? = null,
    val databaseId: String? = null,
    val frpAccountIds: String? = null
)

object KistGuardValidators {
    private val policyTokenRegex = Regex("^[a-zA-Z0-9_\\-]{24,64}$")
    private val firebaseIdRegex = Regex("^[a-zA-Z0-9_\\-()]{1,128}$")
    private val frpAccountIdRegex = Regex("^[0-9]{15,25}$")

    fun isValidPolicyToken(token: String): Boolean = policyTokenRegex.matches(token.trim())

    fun isValidFirebaseId(id: String): Boolean = firebaseIdRegex.matches(id.trim())

    fun parseFrpAccountIds(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(',', ';', '\n', ' ')
            .map { it.trim() }
            .filter { frpAccountIdRegex.matches(it) }
            .distinct()
    }

    fun hasInvalidFrpEntries(raw: String): Boolean {
        if (raw.isBlank()) return false
        return raw.split(',', ';', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .any { !frpAccountIdRegex.matches(it) }
    }

    fun parseProvisioningInput(raw: String): ParsedProvisioningInput? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // Case 1: Plain policy token
        if (isValidPolicyToken(trimmed)) {
            return ParsedProvisioningInput(policyToken = trimmed)
        }

        // Case 2: Firestore REST URL containing /devicePolicies/<token>
        if (trimmed.startsWith("https://") && trimmed.contains("/devicePolicies/")) {
            val tokenPart = trimmed.substringAfter("/devicePolicies/")
                .substringBefore("?")
                .substringBefore("/")
                .trim()
            val projectMatch = Regex("/projects/([^/]+)/").find(trimmed)?.groupValues?.getOrNull(1)
            val dbMatch = Regex("/databases/([^/]+)/").find(trimmed)?.groupValues?.getOrNull(1)
            if (isValidPolicyToken(tokenPart)) {
                return ParsedProvisioningInput(
                    policyToken = tokenPart,
                    projectId = projectMatch,
                    databaseId = dbMatch
                )
            }
        }

        // Case 3: Android Enterprise QR Provisioning JSON or direct JSON payload
        if (trimmed.startsWith("{")) {
            return runCatching {
                val root = JSONObject(trimmed)
                val extras = root.optJSONObject("android.app.extra.PROVISIONING_ADMIN_EXTRAS_BUNDLE")
                    ?: root.optJSONObject("extras")
                    ?: root
                val token = extras.optString("policyToken")
                    .ifBlank { extras.optString("policy_token") }
                    .ifBlank { root.optString("policyToken") }
                    .trim()
                val projectId = extras.optString("projectId")
                    .ifBlank { extras.optString("firebaseProjectId") }
                    .ifBlank { root.optString("projectId") }
                    .trim()
                    .ifBlank { null }
                val databaseId = extras.optString("firestoreDatabaseId")
                    .ifBlank { extras.optString("databaseId") }
                    .ifBlank { root.optString("firestoreDatabaseId") }
                    .ifBlank { root.optString("databaseId") }
                    .trim()
                    .ifBlank { null }
                val frpIds = extras.optString("frpAccountIds")
                    .ifBlank { root.optString("frpAccountIds") }
                    .trim()
                    .ifBlank { null }

                if (token.isNotBlank()) {
                    ParsedProvisioningInput(
                        policyToken = token,
                        projectId = projectId,
                        databaseId = databaseId,
                        frpAccountIds = frpIds
                    )
                } else {
                    null
                }
            }.getOrNull()
        }

        return null
    }
}
