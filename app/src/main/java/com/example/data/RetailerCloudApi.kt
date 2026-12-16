package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

sealed class CloudResult<out T> {
    data class Success<T>(val data: T) : CloudResult<T>()
    data class Error(val message: String) : CloudResult<Nothing>()
}

class RetailerCloudApi(
    private val projectId: String = KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID,
    private val databaseId: String = KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val dbRoot = "projects/$projectId/databases/$databaseId/documents"

    // --- Firebase Auth REST API ---

    suspend fun signInWithEmailPassword(
        apiKey: String,
        email: String,
        password: String
    ): CloudResult<RetailerCloudSession> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext CloudResult.Error("Firebase Web API Key is required.")
        }
        val payload = JSONObject().apply {
            put("email", email.trim())
            put("password", password)
            put("returnSecureToken", true)
        }
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$cleanKey"
        when (val authRes = postJson(url, payload, bearerToken = null)) {
            is CloudResult.Error -> authRes
            is CloudResult.Success -> {
                val obj = authRes.data
                val idToken = obj.optString("idToken")
                val refreshToken = obj.optString("refreshToken")
                val uid = obj.optString("localId")
                val expiresInSec = obj.optString("expiresIn", "3600").toLongOrNull() ?: 3600L
                val verified = fetchEmailVerified(cleanKey, idToken)
                CloudResult.Success(
                    RetailerCloudSession(
                        webApiKey = cleanKey,
                        uid = uid,
                        email = obj.optString("email", email.trim()),
                        emailVerified = verified,
                        idToken = idToken,
                        refreshToken = refreshToken,
                        expiresAtMillis = System.currentTimeMillis() + (expiresInSec * 1000L) - 60_000L
                    )
                )
            }
        }
    }

    suspend fun signUpWithEmailPassword(
        apiKey: String,
        email: String,
        password: String
    ): CloudResult<RetailerCloudSession> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext CloudResult.Error("Firebase Web API Key is required.")
        }
        val payload = JSONObject().apply {
            put("email", email.trim())
            put("password", password)
            put("returnSecureToken", true)
        }
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$cleanKey"
        when (val authRes = postJson(url, payload, bearerToken = null)) {
            is CloudResult.Error -> authRes
            is CloudResult.Success -> {
                val obj = authRes.data
                val idToken = obj.optString("idToken")
                val refreshToken = obj.optString("refreshToken")
                val uid = obj.optString("localId")
                val expiresInSec = obj.optString("expiresIn", "3600").toLongOrNull() ?: 3600L
                sendVerificationEmail(cleanKey, idToken)
                CloudResult.Success(
                    RetailerCloudSession(
                        webApiKey = cleanKey,
                        uid = uid,
                        email = obj.optString("email", email.trim()),
                        emailVerified = false,
                        idToken = idToken,
                        refreshToken = refreshToken,
                        expiresAtMillis = System.currentTimeMillis() + (expiresInSec * 1000L) - 60_000L
                    )
                )
            }
        }
    }

    suspend fun sendVerificationEmail(apiKey: String, idToken: String): CloudResult<Unit> =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("requestType", "VERIFY_EMAIL")
                put("idToken", idToken)
            }
            val url = "https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=${apiKey.trim()}"
            when (val res = postJson(url, payload, bearerToken = null)) {
                is CloudResult.Error -> res
                is CloudResult.Success -> CloudResult.Success(Unit)
            }
        }

    suspend fun ensureFreshSession(session: RetailerCloudSession): CloudResult<RetailerCloudSession> =
        withContext(Dispatchers.IO) {
            if (!session.isSignedIn || session.webApiKey.isBlank()) {
                return@withContext CloudResult.Error("Not signed in to Firebase Cloud.")
            }
            val now = System.currentTimeMillis()
            val updatedSession = if (session.idToken.isBlank() || now >= session.expiresAtMillis) {
                when (val refreshed = refreshToken(session.webApiKey, session.refreshToken)) {
                    is CloudResult.Error -> return@withContext refreshed
                    is CloudResult.Success -> refreshed.data.copy(
                        email = session.email,
                        profileSyncedToCloud = session.profileSyncedToCloud
                    )
                }
            } else {
                session
            }
            if (!updatedSession.emailVerified) {
                val verifiedNow = fetchEmailVerified(updatedSession.webApiKey, updatedSession.idToken)
                CloudResult.Success(updatedSession.copy(emailVerified = verifiedNow))
            } else {
                CloudResult.Success(updatedSession)
            }
        }

    private fun refreshToken(apiKey: String, refreshToken: String): CloudResult<RetailerCloudSession> {
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build()
        val request = Request.Builder()
            .url("https://securetoken.googleapis.com/v1/token?key=${apiKey.trim()}")
            .post(form)
            .build()
        return try {
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return CloudResult.Error(parseFirebaseError(body, "Session refresh failed (${resp.code})."))
                }
                val obj = JSONObject(body)
                val idToken = obj.optString("id_token")
                val newRefresh = obj.optString("refresh_token", refreshToken)
                val uid = obj.optString("user_id")
                val expiresIn = obj.optString("expires_in", "3600").toLongOrNull() ?: 3600L
                val verified = fetchEmailVerified(apiKey, idToken)
                CloudResult.Success(
                    RetailerCloudSession(
                        webApiKey = apiKey,
                        uid = uid,
                        emailVerified = verified,
                        idToken = idToken,
                        refreshToken = newRefresh,
                        expiresAtMillis = System.currentTimeMillis() + (expiresIn * 1000L) - 60_000L
                    )
                )
            }
        } catch (e: IOException) {
            CloudResult.Error("Network unavailable while refreshing session.")
        }
    }

    private fun fetchEmailVerified(apiKey: String, idToken: String): Boolean {
        val payload = JSONObject().apply { put("idToken", idToken) }
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${apiKey.trim()}"
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        return runCatching {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val obj = JSONObject(resp.body?.string().orEmpty())
                val users = obj.optJSONArray("users") ?: return false
                users.optJSONObject(0)?.optBoolean("emailVerified", false) ?: false
            }
        }.getOrDefault(false)
    }

    // --- Firestore REST API (Retailers, Devices, Payments, Commands, DevicePolicies) ---

    suspend fun fetchRetailerProfile(
        session: RetailerCloudSession,
        fallbackPkg: String,
        fallbackChecksum: String
    ): CloudResult<RetailerProfile?> = withContext(Dispatchers.IO) {
        val url = "https://firestore.googleapis.com/v1/$dbRoot/retailers/${session.uid}"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${session.idToken}")
            .get()
            .build()
        try {
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                when (resp.code) {
                    200 -> {
                        val fields = JSONObject(body).optJSONObject("fields") ?: return@use CloudResult.Success(null)
                        CloudResult.Success(
                            RetailerProfile(
                                shopName = fields.str("shopName").ifBlank { "Parth Telecom & Mobiles" },
                                ownerName = fields.str("ownerName").ifBlank { "Retailer Admin" },
                                supportPhone = fields.str("supportPhone").ifBlank { "+91 98765 43210" },
                                upiId = fields.str("upiId"),
                                dpcPackageName = fields.str("dpcPackageName").ifBlank { fallbackPkg },
                                dpcApkUrl = fields.str("dpcApkUrl").ifBlank { RetailerProfile.DEFAULT_DPC_APK_URL },
                                dpcChecksumSha256 = fields.str("dpcChecksumSha256").ifBlank { fallbackChecksum },
                                defaultLockMessage = fields.str("defaultLockMessage")
                                    .ifBlank { "Your monthly handset EMI installment is overdue. Please pay via UPI or contact your retailer to unlock this phone immediately." }
                            )
                        )
                    }

                    404 -> CloudResult.Success(null)
                    else -> CloudResult.Error(parseFirebaseError(body, "Failed to load retailer profile (${resp.code})."))
                }
            }
        } catch (e: IOException) {
            CloudResult.Error("Network unavailable while loading retailer profile.")
        }
    }

    suspend fun upsertRetailerProfile(
        session: RetailerCloudSession,
        profile: RetailerProfile,
        isCreate: Boolean
    ): CloudResult<Unit> = withContext(Dispatchers.IO) {
        val docName = "$dbRoot/retailers/${session.uid}"
        val cleanPhone = sanitizePhone(profile.supportPhone)
        val cleanPkg = profile.dpcPackageName.ifBlank { "com.aistudio.kistguard.dpcxqm" }.take(100)
        val cleanMsg = profile.defaultLockMessage.trim().let {
            if (it.length < 5) "EMI payment overdue. Contact retailer." else it.take(280)
        }

        val fields = JSONObject().apply {
            put("uid", strVal(session.uid))
            put("shopName", strVal(profile.shopName.trim().padEnd(2, ' ').take(80)))
            put("ownerName", strVal(profile.ownerName.trim().padEnd(2, ' ').take(80)))
            put("supportPhone", strVal(cleanPhone))
            put("upiId", strVal(profile.upiId.trim().take(80)))
            put("dpcPackageName", strVal(cleanPkg))
            put("dpcApkUrl", strVal(profile.dpcApkUrl.trim().take(300)))
            put("dpcChecksumSha256", strVal(profile.dpcChecksumSha256.trim().take(128)))
            put("defaultLockMessage", strVal(cleanMsg))
        }

        val writeObj = JSONObject().apply {
            put("update", JSONObject().apply {
                put("name", docName)
                put("fields", fields)
            })
            if (isCreate) {
                put("currentDocument", JSONObject().put("exists", false))
                put("updateTransforms", JSONArray().apply {
                    put(serverTimeTransform("createdAt"))
                    put(serverTimeTransform("updatedAt"))
                })
            } else {
                put("currentDocument", JSONObject().put("exists", true))
                put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf(
                    "shopName", "ownerName", "supportPhone", "upiId",
                    "dpcPackageName", "dpcApkUrl", "dpcChecksumSha256", "defaultLockMessage"
                ))))
                put("updateTransforms", JSONArray().apply {
                    put(serverTimeTransform("updatedAt"))
                })
            }
        }

        commitWrites(session.idToken, JSONArray().put(writeObj))
    }

    suspend fun fetchDevicesByOwner(session: RetailerCloudSession): CloudResult<List<FinancedDeviceRecord>> =
        withContext(Dispatchers.IO) {
            val queryPayload = JSONObject().apply {
                put("structuredQuery", JSONObject().apply {
                    put("from", JSONArray().put(JSONObject().put("collectionId", "devices")))
                    put("where", ownerFilter(session.uid))
                })
            }
            val url = "https://firestore.googleapis.com/v1/$dbRoot:runQuery"
            when (val res = postJsonArray(url, queryPayload, session.idToken)) {
                is CloudResult.Error -> res
                is CloudResult.Success -> {
                    val records = mutableListOf<FinancedDeviceRecord>()
                    val array = res.data
                    for (i in 0 until array.length()) {
                        val doc = array.optJSONObject(i)?.optJSONObject("document") ?: continue
                        val fields = doc.optJSONObject("fields") ?: continue
                        val deviceId = fields.str("id")
                        if (deviceId.isBlank()) continue
                        val payments = fetchPayments(session, deviceId)
                        val commands = fetchCommands(session, deviceId)
                        records.add(
                            FinancedDeviceRecord(
                                id = deviceId,
                                activationKey = fields.str("activationKey"),
                                policyToken = fields.str("policyToken"),
                                customerName = fields.str("customerName"),
                                customerPhone = fields.str("customerPhone"),
                                deviceBrand = fields.str("deviceBrand"),
                                deviceModel = fields.str("deviceModel"),
                                imei1 = fields.str("imei1"),
                                imei2 = fields.str("imei2"),
                                totalPrice = fields.num("totalPrice"),
                                downPayment = fields.num("downPayment"),
                                loanAmount = fields.num("loanAmount"),
                                tenureMonths = fields.intVal("tenureMonths", 6),
                                monthlyEmi = fields.num("monthlyEmi"),
                                paidInstallments = fields.intVal("paidInstallments", 0),
                                remainingAmount = fields.num("remainingAmount"),
                                nextDueDate = fields.str("nextDueDate"),
                                policyStatus = PolicyStatus.fromRaw(fields.str("policyStatus")),
                                enrollmentStatus = EnrollmentStatus.fromRaw(fields.str("enrollmentStatus")),
                                lockTitle = "EMI Payment Overdue — Device Locked",
                                lockMessage = fields.str("lockMessage"),
                                disableFactoryReset = fields.boolVal("disableFactoryReset", true),
                                disableSafeBoot = fields.boolVal("disableSafeBoot", true),
                                disableUsbTransfer = fields.boolVal("disableUsbTransfer", true),
                                disableUninstall = fields.boolVal("disableUninstall", true),
                                commandVersion = fields.intVal("commandVersion", 1),
                                createdAtMillis = parseIsoTimestamp(fields.str("createdAt")),
                                updatedAtMillis = parseIsoTimestamp(fields.str("updatedAt")),
                                payments = payments,
                                commands = commands
                            )
                        )
                    }
                    CloudResult.Success(records.sortedByDescending { it.updatedAtMillis })
                }
            }
        }

    private fun fetchPayments(session: RetailerCloudSession, deviceId: String): List<EmiPaymentRecord> {
        val queryPayload = JSONObject().apply {
            put("structuredQuery", JSONObject().apply {
                put("from", JSONArray().put(JSONObject().put("collectionId", "payments")))
                put("where", ownerFilter(session.uid))
            })
        }
        val url = "https://firestore.googleapis.com/v1/$dbRoot/devices/$deviceId:runQuery"
        val res = runCatching { postJsonArraySync(url, queryPayload, session.idToken) }.getOrNull()
            ?: return emptyList()
        return buildList {
            for (i in 0 until res.length()) {
                val doc = res.optJSONObject(i)?.optJSONObject("document") ?: continue
                val f = doc.optJSONObject("fields") ?: continue
                val docId = doc.optString("name").substringAfterLast("/")
                val method = PaymentMethod.entries.firstOrNull {
                    it.label.equals(f.str("paymentMethod"), ignoreCase = true)
                } ?: PaymentMethod.UPI
                add(
                    EmiPaymentRecord(
                        id = docId,
                        installmentNumber = f.intVal("installmentNumber", 1),
                        amount = f.num("amount"),
                        paymentMethod = method,
                        referenceNo = f.str("referenceNo"),
                        notes = f.str("notes"),
                        paidAtMillis = parseIsoTimestamp(f.str("paidAt"))
                    )
                )
            }
        }.sortedByDescending { it.installmentNumber }
    }

    private fun fetchCommands(session: RetailerCloudSession, deviceId: String): List<RetailerDeviceCommandRecord> {
        val queryPayload = JSONObject().apply {
            put("structuredQuery", JSONObject().apply {
                put("from", JSONArray().put(JSONObject().put("collectionId", "commands")))
                put("where", ownerFilter(session.uid))
            })
        }
        val url = "https://firestore.googleapis.com/v1/$dbRoot/devices/$deviceId:runQuery"
        val res = runCatching { postJsonArraySync(url, queryPayload, session.idToken) }.getOrNull()
            ?: return emptyList()
        return buildList {
            for (i in 0 until res.length()) {
                val doc = res.optJSONObject(i)?.optJSONObject("document") ?: continue
                val f = doc.optJSONObject("fields") ?: continue
                val docId = doc.optString("name").substringAfterLast("/")
                val type = RetailerCommandType.entries.firstOrNull {
                    it.label == f.str("commandType")
                } ?: RetailerCommandType.ENROLL_KEY_CREATED
                add(
                    RetailerDeviceCommandRecord(
                        id = docId,
                        commandType = type,
                        message = f.str("message"),
                        issuedAtMillis = parseIsoTimestamp(f.str("issuedAt"))
                    )
                )
            }
        }.sortedByDescending { it.issuedAtMillis }
    }

    suspend fun createDeviceAtomic(
        session: RetailerCloudSession,
        profile: RetailerProfile,
        device: FinancedDeviceRecord
    ): CloudResult<Unit> = withContext(Dispatchers.IO) {
        val deviceFields = JSONObject().apply {
            put("id", strVal(device.id))
            put("ownerId", strVal(session.uid))
            put("activationKey", strVal(device.activationKey))
            put("policyToken", strVal(device.policyToken))
            put("customerName", strVal(device.customerName.take(80)))
            put("customerPhone", strVal(sanitizePhone(device.customerPhone)))
            put("deviceBrand", strVal(device.deviceBrand.take(40)))
            put("deviceModel", strVal(device.deviceModel.take(80)))
            put("imei1", strVal(device.imei1))
            put("imei2", strVal(device.imei2))
            put("totalPrice", numVal(device.totalPrice))
            put("downPayment", numVal(device.downPayment))
            put("loanAmount", numVal(device.loanAmount))
            put("tenureMonths", intVal(device.tenureMonths))
            put("monthlyEmi", numVal(device.monthlyEmi))
            put("paidInstallments", intVal(device.paidInstallments))
            put("remainingAmount", numVal(device.remainingAmount))
            put("nextDueDate", strVal(device.nextDueDate))
            put("policyStatus", strVal(device.policyStatus.rawValue))
            put("enrollmentStatus", strVal(device.enrollmentStatus.rawValue))
            put("lockMessage", strVal(sanitizeLockMessage(device.lockMessage)))
            put("disableFactoryReset", boolVal(device.disableFactoryReset))
            put("disableSafeBoot", boolVal(device.disableSafeBoot))
            put("disableUsbTransfer", boolVal(device.disableUsbTransfer))
            put("disableUninstall", boolVal(device.disableUninstall))
            put("commandVersion", intVal(1))
        }

        val policyFields = buildPolicyFields(session.uid, profile, device)
        val initialCmd = device.commands.firstOrNull() ?: RetailerDeviceCommandRecord(
            id = RetailerGenerators.generateId("cmd"),
            commandType = RetailerCommandType.ENROLL_KEY_CREATED,
            message = "Generated Activation Key ${device.activationKey}.",
            issuedAtMillis = System.currentTimeMillis()
        )

        val writes = JSONArray().apply {
            put(JSONObject().apply {
                put("update", JSONObject().apply {
                    put("name", "$dbRoot/devices/${device.id}")
                    put("fields", deviceFields)
                })
                put("currentDocument", JSONObject().put("exists", false))
                put("updateTransforms", JSONArray().apply {
                    put(serverTimeTransform("createdAt"))
                    put(serverTimeTransform("updatedAt"))
                })
            })
            put(JSONObject().apply {
                put("update", JSONObject().apply {
                    put("name", "$dbRoot/devicePolicies/${device.policyToken}")
                    put("fields", policyFields)
                })
                put("currentDocument", JSONObject().put("exists", false))
                put("updateTransforms", JSONArray().apply {
                    put(serverTimeTransform("createdAt"))
                    put(serverTimeTransform("updatedAt"))
                })
            })
            put(buildCommandCreateWrite(session.uid, device.id, initialCmd))
        }

        commitWrites(session.idToken, writes)
    }

    suspend fun updateDeviceStatusAtomic(
        session: RetailerCloudSession,
        profile: RetailerProfile,
        device: FinancedDeviceRecord,
        command: RetailerDeviceCommandRecord
    ): CloudResult<Unit> = withContext(Dispatchers.IO) {
        val writes = JSONArray().apply {
            // Action 1 exact fieldPaths: policyStatus, enrollmentStatus, lockMessage, commandVersion, updatedAt
            put(JSONObject().apply {
                put("update", JSONObject().apply {
                    put("name", "$dbRoot/devices/${device.id}")
                    put("fields", JSONObject().apply {
                        put("policyStatus", strVal(device.policyStatus.rawValue))
                        put("enrollmentStatus", strVal(device.enrollmentStatus.rawValue))
                        put("lockMessage", strVal(sanitizeLockMessage(device.lockMessage)))
                        put("commandVersion", intVal(device.commandVersion))
                    })
                })
                put("currentDocument", JSONObject().put("exists", true))
                put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf(
                    "policyStatus", "enrollmentStatus", "lockMessage", "commandVersion"
                ))))
                put("updateTransforms", JSONArray().put(serverTimeTransform("updatedAt")))
            })
            put(buildPolicyUpdateWrite(session.uid, profile, device))
            put(buildCommandCreateWrite(session.uid, device.id, command))
        }
        commitWrites(session.idToken, writes)
    }

    suspend fun updateRestrictionsAtomic(
        session: RetailerCloudSession,
        profile: RetailerProfile,
        device: FinancedDeviceRecord,
        command: RetailerDeviceCommandRecord
    ): CloudResult<Unit> = withContext(Dispatchers.IO) {
        val writes = JSONArray().apply {
            // Action 3 exact fieldPaths
            put(JSONObject().apply {
                put("update", JSONObject().apply {
                    put("name", "$dbRoot/devices/${device.id}")
                    put("fields", JSONObject().apply {
                        put("disableFactoryReset", boolVal(device.disableFactoryReset))
                        put("disableSafeBoot", boolVal(device.disableSafeBoot))
                        put("disableUsbTransfer", boolVal(device.disableUsbTransfer))
                        put("disableUninstall", boolVal(device.disableUninstall))
                        put("commandVersion", intVal(device.commandVersion))
                    })
                })
                put("currentDocument", JSONObject().put("exists", true))
                put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf(
                    "disableFactoryReset", "disableSafeBoot", "disableUsbTransfer", "disableUninstall", "commandVersion"
                ))))
                put("updateTransforms", JSONArray().put(serverTimeTransform("updatedAt")))
            })
            put(buildPolicyUpdateWrite(session.uid, profile, device))
            put(buildCommandCreateWrite(session.uid, device.id, command))
        }
        commitWrites(session.idToken, writes)
    }

    suspend fun recordPaymentAtomic(
        session: RetailerCloudSession,
        profile: RetailerProfile,
        device: FinancedDeviceRecord,
        payment: EmiPaymentRecord,
        unlockCommand: RetailerDeviceCommandRecord?
    ): CloudResult<Unit> = withContext(Dispatchers.IO) {
        val writes = JSONArray().apply {
            // Action 2 exact fieldPaths: paidInstallments, remainingAmount, nextDueDate, policyStatus, commandVersion, updatedAt
            put(JSONObject().apply {
                put("update", JSONObject().apply {
                    put("name", "$dbRoot/devices/${device.id}")
                    put("fields", JSONObject().apply {
                        put("paidInstallments", intVal(device.paidInstallments))
                        put("remainingAmount", numVal(device.remainingAmount))
                        put("nextDueDate", strVal(device.nextDueDate))
                        put("policyStatus", strVal(device.policyStatus.rawValue))
                        put("commandVersion", intVal(device.commandVersion))
                    })
                })
                put("currentDocument", JSONObject().put("exists", true))
                put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf(
                    "paidInstallments", "remainingAmount", "nextDueDate", "policyStatus", "commandVersion"
                ))))
                put("updateTransforms", JSONArray().put(serverTimeTransform("updatedAt")))
            })
            put(JSONObject().apply {
                put("update", JSONObject().apply {
                    put("name", "$dbRoot/devices/${device.id}/payments/${payment.id}")
                    put("fields", JSONObject().apply {
                        put("ownerId", strVal(session.uid))
                        put("deviceId", strVal(device.id))
                        put("installmentNumber", intVal(payment.installmentNumber))
                        put("amount", numVal(payment.amount))
                        put("paymentMethod", strVal(payment.paymentMethod.label))
                        put("referenceNo", strVal(payment.referenceNo.take(64)))
                        put("notes", strVal(payment.notes.take(200)))
                    })
                })
                put("currentDocument", JSONObject().put("exists", false))
                put("updateTransforms", JSONArray().put(serverTimeTransform("paidAt")))
            })
            put(buildPolicyUpdateWrite(session.uid, profile, device))
            if (unlockCommand != null) {
                put(buildCommandCreateWrite(session.uid, device.id, unlockCommand))
            }
        }
        commitWrites(session.idToken, writes)
    }

    suspend fun releaseNocAtomic(
        session: RetailerCloudSession,
        profile: RetailerProfile,
        device: FinancedDeviceRecord,
        command: RetailerDeviceCommandRecord
    ): CloudResult<Unit> = withContext(Dispatchers.IO) {
        val writes = JSONArray().apply {
            // Action 4 exact fieldPaths
            put(JSONObject().apply {
                put("update", JSONObject().apply {
                    put("name", "$dbRoot/devices/${device.id}")
                    put("fields", JSONObject().apply {
                        put("policyStatus", strVal("released"))
                        put("enrollmentStatus", strVal("released"))
                        put("remainingAmount", numVal(0.0))
                        put("paidInstallments", intVal(device.tenureMonths))
                        put("disableFactoryReset", boolVal(false))
                        put("disableSafeBoot", boolVal(false))
                        put("disableUsbTransfer", boolVal(false))
                        put("disableUninstall", boolVal(false))
                        put("commandVersion", intVal(device.commandVersion))
                    })
                })
                put("currentDocument", JSONObject().put("exists", true))
                put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf(
                    "policyStatus", "enrollmentStatus", "remainingAmount", "paidInstallments",
                    "disableFactoryReset", "disableSafeBoot", "disableUsbTransfer", "disableUninstall",
                    "commandVersion"
                ))))
                put("updateTransforms", JSONArray().put(serverTimeTransform("updatedAt")))
            })
            put(buildPolicyUpdateWrite(session.uid, profile, device))
            put(buildCommandCreateWrite(session.uid, device.id, command))
        }
        commitWrites(session.idToken, writes)
    }

    suspend fun deleteReleasedDeviceAtomic(
        session: RetailerCloudSession,
        device: FinancedDeviceRecord
    ): CloudResult<Unit> = withContext(Dispatchers.IO) {
        val writes = JSONArray().apply {
            put(JSONObject().put("delete", "$dbRoot/devices/${device.id}"))
            put(JSONObject().put("delete", "$dbRoot/devicePolicies/${device.policyToken}"))
        }
        commitWrites(session.idToken, writes)
    }

    // --- Helpers ---

    private fun buildPolicyFields(
        uid: String,
        profile: RetailerProfile,
        device: FinancedDeviceRecord
    ): JSONObject {
        val policyView = device.toDevicePolicy(profile)
        return JSONObject().apply {
            put("ownerId", strVal(uid))
            put("deviceId", strVal(device.id))
            put("activationKey", strVal(device.activationKey))
            put("policyStatus", strVal(device.policyStatus.rawValue))
            put("lockTitle", strVal(device.lockTitle.trim().ifBlank { "EMI Status" }.take(100)))
            put("lockMessage", strVal(sanitizeLockMessage(device.lockMessage)))
            put("shopName", strVal(profile.shopName.trim().padEnd(2, ' ').take(80)))
            put("supportPhone", strVal(sanitizePhone(profile.supportPhone)))
            put("upiId", strVal(profile.upiId.trim().take(80)))
            put("overdueAmount", numVal(policyView.overdueAmount.coerceIn(0.0, 500_000.0)))
            put("nextDueDate", strVal(device.nextDueDate))
            put("disableFactoryReset", boolVal(device.disableFactoryReset))
            put("disableSafeBoot", boolVal(device.disableSafeBoot))
            put("disableUsbTransfer", boolVal(device.disableUsbTransfer))
            put("disableUninstall", boolVal(device.disableUninstall))
            put("commandVersion", intVal(device.commandVersion))
        }
    }

    private fun buildPolicyUpdateWrite(
        uid: String,
        profile: RetailerProfile,
        device: FinancedDeviceRecord
    ): JSONObject {
        val policyView = device.toDevicePolicy(profile)
        return JSONObject().apply {
            put("update", JSONObject().apply {
                put("name", "$dbRoot/devicePolicies/${device.policyToken}")
                put("fields", JSONObject().apply {
                    put("ownerId", strVal(uid))
                    put("deviceId", strVal(device.id))
                    put("activationKey", strVal(device.activationKey))
                    put("policyStatus", strVal(device.policyStatus.rawValue))
                    put("lockTitle", strVal(device.lockTitle.trim().ifBlank { "EMI Status" }.take(100)))
                    put("lockMessage", strVal(sanitizeLockMessage(device.lockMessage)))
                    put("shopName", strVal(profile.shopName.trim().padEnd(2, ' ').take(80)))
                    put("supportPhone", strVal(sanitizePhone(profile.supportPhone)))
                    put("upiId", strVal(profile.upiId.trim().take(80)))
                    put("overdueAmount", numVal(policyView.overdueAmount.coerceIn(0.0, 500_000.0)))
                    put("nextDueDate", strVal(device.nextDueDate))
                    put("disableFactoryReset", boolVal(device.disableFactoryReset))
                    put("disableSafeBoot", boolVal(device.disableSafeBoot))
                    put("disableUsbTransfer", boolVal(device.disableUsbTransfer))
                    put("disableUninstall", boolVal(device.disableUninstall))
                    put("commandVersion", intVal(device.commandVersion))
                })
            })
            put("currentDocument", JSONObject().put("exists", true))
            put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf(
                "policyStatus", "lockTitle", "lockMessage", "shopName", "supportPhone", "upiId",
                "overdueAmount", "nextDueDate", "disableFactoryReset", "disableSafeBoot",
                "disableUsbTransfer", "disableUninstall", "commandVersion"
            ))))
            put("updateTransforms", JSONArray().put(serverTimeTransform("updatedAt")))
        }
    }

    private fun buildCommandCreateWrite(
        uid: String,
        deviceId: String,
        cmd: RetailerDeviceCommandRecord
    ): JSONObject {
        return JSONObject().apply {
            put("update", JSONObject().apply {
                put("name", "$dbRoot/devices/$deviceId/commands/${cmd.id}")
                put("fields", JSONObject().apply {
                    put("ownerId", strVal(uid))
                    put("deviceId", strVal(deviceId))
                    put("commandType", strVal(cmd.commandType.label))
                    put("message", strVal(cmd.message.trim().ifBlank { "Command issued" }.take(280)))
                })
            })
            put("currentDocument", JSONObject().put("exists", false))
            put("updateTransforms", JSONArray().put(serverTimeTransform("issuedAt")))
        }
    }

    private fun commitWrites(idToken: String, writes: JSONArray): CloudResult<Unit> {
        val url = "https://firestore.googleapis.com/v1/$dbRoot:commit"
        val body = JSONObject().put("writes", writes)
        return when (val res = postJson(url, body, idToken)) {
            is CloudResult.Error -> res
            is CloudResult.Success -> CloudResult.Success(Unit)
        }
    }

    private fun postJson(url: String, payload: JSONObject, bearerToken: String?): CloudResult<JSONObject> {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        return try {
            client.newCall(builder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    CloudResult.Success(if (text.isBlank()) JSONObject() else JSONObject(text))
                } else {
                    CloudResult.Error(parseFirebaseError(text, "Cloud request failed (${resp.code})."))
                }
            }
        } catch (e: IOException) {
            CloudResult.Error("Network unavailable: ${e.localizedMessage ?: "Connection failed"}")
        }
    }

    private fun postJsonArray(url: String, payload: JSONObject, bearerToken: String): CloudResult<JSONArray> {
        return try {
            val arr = postJsonArraySync(url, payload, bearerToken)
            CloudResult.Success(arr)
        } catch (e: CloudApiException) {
            CloudResult.Error(e.message ?: "Query failed")
        } catch (e: IOException) {
            CloudResult.Error("Network unavailable: ${e.localizedMessage ?: "Connection failed"}")
        }
    }

    private fun postJsonArraySync(url: String, payload: JSONObject, bearerToken: String): JSONArray {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearerToken")
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw CloudApiException(parseFirebaseError(text, "Firestore query failed (${resp.code})."))
            }
            return JSONArray(text.ifBlank { "[]" })
        }
    }

    private fun parseFirebaseError(body: String, fallback: String): String {
        return runCatching {
            val root = JSONObject(body)
            val err = root.optJSONObject("error") ?: return fallback
            val msg = err.optString("message", "").trim()
            when {
                msg.contains("EMAIL_EXISTS", ignoreCase = true) -> "This email is already registered. Please Sign In."
                msg.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true) -> "Invalid email or password."
                msg.contains("INVALID_PASSWORD", ignoreCase = true) -> "Invalid password."
                msg.contains("EMAIL_NOT_FOUND", ignoreCase = true) -> "No account found for this email."
                msg.contains("WEAK_PASSWORD", ignoreCase = true) -> "Password must be at least 6 characters."
                msg.contains("PERMISSION_DENIED", ignoreCase = true) -> "Permission denied — ensure your email is verified."
                msg.isNotBlank() -> msg
                else -> fallback
            }
        }.getOrDefault(fallback)
    }

    private fun ownerFilter(uid: String) = JSONObject().apply {
        put("fieldFilter", JSONObject().apply {
            put("field", JSONObject().put("fieldPath", "ownerId"))
            put("op", "EQUAL")
            put("value", strVal(uid))
        })
    }

    private fun serverTimeTransform(fieldPath: String) = JSONObject().apply {
        put("fieldPath", fieldPath)
        put("setToServerValue", "REQUEST_TIME")
    }

    private fun strVal(v: String) = JSONObject().put("stringValue", v)
    private fun numVal(v: Double) = JSONObject().put("doubleValue", v)
    private fun intVal(v: Int) = JSONObject().put("integerValue", v.toString())
    private fun boolVal(v: Boolean) = JSONObject().put("booleanValue", v)

    private fun JSONObject.str(key: String): String {
        val f = optJSONObject(key) ?: return ""
        return f.optString("stringValue").ifBlank { f.optString("timestampValue") }
    }

    private fun JSONObject.num(key: String): Double {
        val f = optJSONObject(key) ?: return 0.0
        return when {
            f.has("doubleValue") -> f.optDouble("doubleValue", 0.0)
            f.has("integerValue") -> f.optString("integerValue").toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
    }

    private fun JSONObject.intVal(key: String, default: Int): Int {
        val f = optJSONObject(key) ?: return default
        return when {
            f.has("integerValue") -> f.optString("integerValue").toIntOrNull() ?: default
            f.has("doubleValue") -> f.optDouble("doubleValue", default.toDouble()).toInt()
            else -> default
        }
    }

    private fun JSONObject.boolVal(key: String, default: Boolean): Boolean {
        val f = optJSONObject(key) ?: return default
        return f.optBoolean("booleanValue", default)
    }

    private fun sanitizePhone(phone: String): String {
        val cleaned = phone.trim().filter { it.isDigit() || it == '+' || it == '-' || it == ' ' }
        return if (cleaned.length >= 7) cleaned.take(20) else "+91 9876543210"
    }

    private fun sanitizeLockMessage(msg: String): String {
        val trimmed = msg.trim()
        return if (trimmed.length >= 5) trimmed.take(280) else "EMI payment overdue."
    }

    private fun parseIsoTimestamp(iso: String): Long {
        if (iso.isBlank()) return System.currentTimeMillis()
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in formats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return System.currentTimeMillis()
    }

    private class CloudApiException(message: String) : Exception(message)
}
