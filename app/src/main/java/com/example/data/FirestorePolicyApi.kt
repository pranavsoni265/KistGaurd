package com.example.data

import com.example.dpc.DpcSystemStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class FirestorePolicyApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetchDevicePolicy(config: DpcConnectionConfig): PolicyFetchResult =
        withContext(Dispatchers.IO) {
            val projectId = config.projectId.trim()
            val databaseId = config.databaseId.trim()
            val policyToken = config.policyToken.trim()

            if (!KistGuardValidators.isValidFirebaseId(projectId) ||
                !KistGuardValidators.isValidFirebaseId(databaseId)
            ) {
                return@withContext PolicyFetchResult.Error(
                    "Invalid Firebase Project ID or Database ID format."
                )
            }
            if (!KistGuardValidators.isValidPolicyToken(policyToken)) {
                return@withContext PolicyFetchResult.Error(
                    "Invalid policyToken format (requires 24–64 alphanumeric, underscore, or hyphen characters)."
                )
            }

            val url = "https://firestore.googleapis.com/v1/projects/$projectId" +
                "/databases/$databaseId/documents/devicePolicies/$policyToken"

            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    when (response.code) {
                        200 -> {
                            val parsed = parseFirestoreDocument(bodyString)
                            if (parsed != null) {
                                PolicyFetchResult.Success(parsed, bodyString)
                            } else {
                                PolicyFetchResult.Error(
                                    "Received malformed policy document from Firestore."
                                )
                            }
                        }

                        404 -> PolicyFetchResult.NotFound(
                            "No policy found for this token. Verify the token in your KistGuard Retailer Console."
                        )

                        403 -> PolicyFetchResult.Error(
                            "Access denied by Firestore rules. Confirm the policy token length (24–64 chars) and database ID."
                        )

                        else -> PolicyFetchResult.Error(
                            "Firestore sync failed (HTTP ${response.code})."
                        )
                    }
                }
            } catch (e: IOException) {
                PolicyFetchResult.Error(
                    "Network unavailable: ${e.localizedMessage ?: "Unable to reach Firestore"}"
                )
            } catch (e: Exception) {
                PolicyFetchResult.Error(
                    "Unexpected sync error: ${e.localizedMessage ?: "Unknown failure"}"
                )
            }
        }

    suspend fun reportDeviceHeartbeat(
        config: DpcConnectionConfig,
        status: DpcSystemStatus,
        policyStatus: PolicyStatus,
        commandVersion: Int
    ): Boolean = withContext(Dispatchers.IO) {
        val projectId = config.projectId.trim()
        val databaseId = config.databaseId.trim()
        val policyToken = config.policyToken.trim()

        if (!KistGuardValidators.isValidFirebaseId(projectId) ||
            !KistGuardValidators.isValidFirebaseId(databaseId) ||
            !KistGuardValidators.isValidPolicyToken(policyToken)
        ) {
            return@withContext false
        }

        val url = "https://firestore.googleapis.com/v1/projects/$projectId" +
            "/databases/$databaseId/documents/deviceHeartbeats/$policyToken"

        val nowMillis = System.currentTimeMillis()
        val fieldsJson = JSONObject().apply {
            put("policyToken", JSONObject().put("stringValue", policyToken))
            put("isDeviceOwner", JSONObject().put("booleanValue", status.isDeviceOwner))
            put("isDeviceAdmin", JSONObject().put("booleanValue", status.isDeviceAdmin))
            put("frpEnabled", JSONObject().put("booleanValue", status.isFrpActive))
            put("frpAccountCount", JSONObject().put("integerValue", status.frpAccountCount.coerceIn(0, 10).toString()))
            put("deviceModel", JSONObject().put("stringValue", status.deviceModelLabel.take(80)))
            put("androidVersion", JSONObject().put("stringValue", status.androidVersionLabel.take(40)))
            put("policyStatus", JSONObject().put("stringValue", policyStatus.rawValue))
            put("commandVersion", JSONObject().put("integerValue", commandVersion.coerceAtLeast(1).toString()))
            put("lastSeenAtMillis", JSONObject().put("integerValue", nowMillis.toString()))
        }
        val payload = JSONObject().put("fields", fieldsJson).toString()
        val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .patch(body)
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        }.getOrDefault(false)
    }

    internal fun parseFirestoreDocument(rawJson: String): DevicePolicy? {
        return runCatching {
            val root = JSONObject(rawJson)
            val fields = root.optJSONObject("fields") ?: return null

            DevicePolicy(
                ownerId = fields.readString("ownerId"),
                deviceId = fields.readString("deviceId"),
                activationKey = fields.readString("activationKey"),
                policyStatus = PolicyStatus.fromRaw(fields.readString("policyStatus")),
                lockTitle = fields.readString("lockTitle"),
                lockMessage = fields.readString("lockMessage"),
                shopName = fields.readString("shopName"),
                supportPhone = fields.readString("supportPhone"),
                upiId = fields.readString("upiId"),
                overdueAmount = fields.readNumber("overdueAmount"),
                nextDueDate = fields.readString("nextDueDate"),
                disableFactoryReset = fields.readBoolean("disableFactoryReset"),
                disableSafeBoot = fields.readBoolean("disableSafeBoot"),
                disableUsbTransfer = fields.readBoolean("disableUsbTransfer"),
                disableUninstall = fields.readBoolean("disableUninstall"),
                commandVersion = fields.readInt("commandVersion", default = 1),
                createdAt = fields.readTimestamp("createdAt", root.optString("createTime")),
                updatedAt = fields.readTimestamp("updatedAt", root.optString("updateTime"))
            )
        }.getOrNull()
    }

    private fun JSONObject.readString(key: String): String {
        val fieldObj = optJSONObject(key) ?: return ""
        return fieldObj.optString("stringValue", "")
    }

    private fun JSONObject.readBoolean(key: String): Boolean {
        val fieldObj = optJSONObject(key) ?: return false
        return fieldObj.optBoolean("booleanValue", false)
    }

    private fun JSONObject.readNumber(key: String): Double {
        val fieldObj = optJSONObject(key) ?: return 0.0
        return when {
            fieldObj.has("doubleValue") -> fieldObj.optDouble("doubleValue", 0.0)
            fieldObj.has("integerValue") -> fieldObj.optString("integerValue").toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
    }

    private fun JSONObject.readInt(key: String, default: Int = 0): Int {
        val fieldObj = optJSONObject(key) ?: return default
        return when {
            fieldObj.has("integerValue") -> fieldObj.optString("integerValue").toIntOrNull() ?: default
            fieldObj.has("doubleValue") -> fieldObj.optDouble("doubleValue", default.toDouble()).toInt()
            else -> default
        }
    }

    private fun JSONObject.readTimestamp(key: String, fallback: String): String {
        val fieldObj = optJSONObject(key) ?: return fallback
        return fieldObj.optString("timestampValue")
            .ifBlank { fieldObj.optString("stringValue") }
            .ifBlank { fallback }
    }
}
