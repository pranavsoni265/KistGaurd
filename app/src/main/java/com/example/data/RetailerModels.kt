package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Calendar
import java.util.Locale

enum class EnrollmentStatus(val rawValue: String) {
    PENDING("pending"),
    ENROLLED("enrolled"),
    RELEASED("released");

    companion object {
        fun fromRaw(raw: String?): EnrollmentStatus {
            return entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) }
                ?: PENDING
        }
    }
}

enum class PaymentMethod(val label: String) {
    UPI("UPI"),
    CASH("Cash"),
    BANK_TRANSFER("Bank Transfer"),
    CARD("Card")
}

enum class RetailerCommandType(val label: String) {
    ENROLL_KEY_CREATED("ENROLL_KEY_CREATED"),
    DEVICE_ENROLLED("DEVICE_ENROLLED"),
    LOCK_DEVICE("LOCK_DEVICE"),
    UNLOCK_DEVICE("UNLOCK_DEVICE"),
    SEND_REMINDER("SEND_REMINDER"),
    UPDATE_RESTRICTIONS("UPDATE_RESTRICTIONS"),
    RELEASE_NOC("RELEASE_NOC")
}

data class RetailerProfile(
    val shopName: String = "Parth Telecom & Mobiles",
    val ownerName: String = "Retailer Admin",
    val supportPhone: String = "+91 98765 43210",
    val upiId: String = "parthtele@upi",
    val dpcPackageName: String = "com.aistudio.kistguard.dpcxqm",
    val dpcApkUrl: String = DEFAULT_DPC_APK_URL,
    val dpcChecksumSha256: String = "",
    val defaultLockTitle: String = "EMI Payment Overdue — Device Locked",
    val defaultLockMessage: String = "Your monthly handset EMI installment is overdue. Please pay via UPI or contact your retailer to unlock this phone immediately.",
    val frpAccountIds: String = "",
    val wifiSsid: String = "",
    val wifiPassword: String = "",
    val wifiSecurityType: String = "WPA",
    val useMobileData: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("shopName", shopName)
        put("ownerName", ownerName)
        put("supportPhone", supportPhone)
        put("upiId", upiId)
        put("dpcPackageName", dpcPackageName)
        put("dpcApkUrl", dpcApkUrl)
        put("dpcChecksumSha256", dpcChecksumSha256)
        put("defaultLockTitle", defaultLockTitle)
        put("defaultLockMessage", defaultLockMessage)
        put("frpAccountIds", frpAccountIds)
        put("wifiSsid", wifiSsid)
        put("wifiPassword", wifiPassword)
        put("wifiSecurityType", wifiSecurityType)
        put("useMobileData", useMobileData)
    }

    companion object {
        const val DEFAULT_DPC_APK_URL =
            "https://raw.githubusercontent.com/pranavsoni265/KistGaurd/apk-dist/kistguard-dpc.apk"

        fun fromJson(obj: JSONObject, fallbackPkg: String, fallbackChecksum: String): RetailerProfile {
            val savedApkUrl = obj.optString("dpcApkUrl").trim()
            val resolvedApkUrl = if (
                savedApkUrl.isBlank() ||
                savedApkUrl.contains("kistguard.app", ignoreCase = true) ||
                savedApkUrl.contains("/releases/download/latest-dpc/kistguard-dpc.apk", ignoreCase = true)
            ) {
                DEFAULT_DPC_APK_URL
            } else {
                savedApkUrl
            }
            return RetailerProfile(
                shopName = obj.optString("shopName").ifBlank { "Parth Telecom & Mobiles" },
                ownerName = obj.optString("ownerName").ifBlank { "Retailer Admin" },
                supportPhone = obj.optString("supportPhone").ifBlank { "+91 98765 43210" },
                upiId = obj.optString("upiId").ifBlank { "parthtele@upi" },
                dpcPackageName = obj.optString("dpcPackageName").ifBlank { fallbackPkg },
                dpcApkUrl = resolvedApkUrl,
                dpcChecksumSha256 = obj.optString("dpcChecksumSha256").ifBlank { fallbackChecksum },
                defaultLockTitle = obj.optString("defaultLockTitle")
                    .ifBlank { "EMI Payment Overdue — Device Locked" },
                defaultLockMessage = obj.optString("defaultLockMessage")
                    .ifBlank { "Your monthly handset EMI installment is overdue. Please pay via UPI or contact your retailer to unlock this phone immediately." },
                frpAccountIds = obj.optString("frpAccountIds").trim(),
                wifiSsid = obj.optString("wifiSsid").trim(),
                wifiPassword = obj.optString("wifiPassword"),
                wifiSecurityType = obj.optString("wifiSecurityType").ifBlank { "WPA" },
                useMobileData = obj.optBoolean("useMobileData", false)
            )
        }
    }
}

data class EmiPaymentRecord(
    val id: String,
    val installmentNumber: Int,
    val amount: Double,
    val paymentMethod: PaymentMethod,
    val referenceNo: String,
    val notes: String,
    val paidAtMillis: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("installmentNumber", installmentNumber)
        put("amount", amount)
        put("paymentMethod", paymentMethod.label)
        put("referenceNo", referenceNo)
        put("notes", notes)
        put("paidAtMillis", paidAtMillis)
    }

    companion object {
        fun fromJson(obj: JSONObject): EmiPaymentRecord {
            val methodStr = obj.optString("paymentMethod", "UPI")
            val method = PaymentMethod.entries.firstOrNull {
                it.label.equals(methodStr, ignoreCase = true)
            } ?: PaymentMethod.UPI
            return EmiPaymentRecord(
                id = obj.optString("id"),
                installmentNumber = obj.optInt("installmentNumber", 1),
                amount = obj.optDouble("amount", 0.0),
                paymentMethod = method,
                referenceNo = obj.optString("referenceNo"),
                notes = obj.optString("notes"),
                paidAtMillis = obj.optLong("paidAtMillis", 0L)
            )
        }
    }
}

data class RetailerDeviceCommandRecord(
    val id: String,
    val commandType: RetailerCommandType,
    val message: String,
    val issuedAtMillis: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("commandType", commandType.label)
        put("message", message)
        put("issuedAtMillis", issuedAtMillis)
    }

    companion object {
        fun fromJson(obj: JSONObject): RetailerDeviceCommandRecord {
            val typeStr = obj.optString("commandType", "ENROLL_KEY_CREATED")
            val type = RetailerCommandType.entries.firstOrNull {
                it.label == typeStr
            } ?: RetailerCommandType.ENROLL_KEY_CREATED
            return RetailerDeviceCommandRecord(
                id = obj.optString("id"),
                commandType = type,
                message = obj.optString("message"),
                issuedAtMillis = obj.optLong("issuedAtMillis", 0L)
            )
        }
    }
}

data class FinancedDeviceRecord(
    val id: String,
    val activationKey: String,
    val policyToken: String,
    val customerName: String,
    val customerPhone: String,
    val deviceBrand: String,
    val deviceModel: String,
    val imei1: String,
    val imei2: String = "",
    val totalPrice: Double,
    val downPayment: Double,
    val loanAmount: Double,
    val tenureMonths: Int,
    val monthlyEmi: Double,
    val paidInstallments: Int,
    val remainingAmount: Double,
    val nextDueDate: String,
    val policyStatus: PolicyStatus,
    val enrollmentStatus: EnrollmentStatus,
    val lockTitle: String,
    val lockMessage: String,
    val disableFactoryReset: Boolean = true,
    val disableSafeBoot: Boolean = true,
    val disableUsbTransfer: Boolean = true,
    val disableUninstall: Boolean = true,
    val commandVersion: Int = 1,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val payments: List<EmiPaymentRecord> = emptyList(),
    val commands: List<RetailerDeviceCommandRecord> = emptyList()
) {
    fun toDevicePolicy(profile: RetailerProfile): DevicePolicy {
        val overdueAmt = when (policyStatus) {
            PolicyStatus.LOCKED, PolicyStatus.WARNING -> minOf(monthlyEmi, remainingAmount.coerceAtLeast(monthlyEmi))
            PolicyStatus.ACTIVE -> if (remainingAmount > 0) minOf(monthlyEmi, remainingAmount) else 0.0
            PolicyStatus.RELEASED -> 0.0
        }
        return DevicePolicy(
            ownerId = "local_retailer",
            deviceId = id,
            activationKey = activationKey,
            policyStatus = policyStatus,
            lockTitle = lockTitle,
            lockMessage = lockMessage,
            shopName = profile.shopName,
            supportPhone = profile.supportPhone,
            upiId = profile.upiId,
            overdueAmount = overdueAmt,
            nextDueDate = nextDueDate,
            disableFactoryReset = disableFactoryReset,
            disableSafeBoot = disableSafeBoot,
            disableUsbTransfer = disableUsbTransfer,
            disableUninstall = disableUninstall,
            commandVersion = commandVersion
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("activationKey", activationKey)
        put("policyToken", policyToken)
        put("customerName", customerName)
        put("customerPhone", customerPhone)
        put("deviceBrand", deviceBrand)
        put("deviceModel", deviceModel)
        put("imei1", imei1)
        put("imei2", imei2)
        put("totalPrice", totalPrice)
        put("downPayment", downPayment)
        put("loanAmount", loanAmount)
        put("tenureMonths", tenureMonths)
        put("monthlyEmi", monthlyEmi)
        put("paidInstallments", paidInstallments)
        put("remainingAmount", remainingAmount)
        put("nextDueDate", nextDueDate)
        put("policyStatus", policyStatus.rawValue)
        put("enrollmentStatus", enrollmentStatus.rawValue)
        put("lockTitle", lockTitle)
        put("lockMessage", lockMessage)
        put("disableFactoryReset", disableFactoryReset)
        put("disableSafeBoot", disableSafeBoot)
        put("disableUsbTransfer", disableUsbTransfer)
        put("disableUninstall", disableUninstall)
        put("commandVersion", commandVersion)
        put("createdAtMillis", createdAtMillis)
        put("updatedAtMillis", updatedAtMillis)
        put("payments", JSONArray().apply { payments.forEach { put(it.toJson()) } })
        put("commands", JSONArray().apply { commands.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): FinancedDeviceRecord {
            val paymentsArr = obj.optJSONArray("payments") ?: JSONArray()
            val payments = buildList {
                for (i in 0 until paymentsArr.length()) {
                    paymentsArr.optJSONObject(i)?.let { add(EmiPaymentRecord.fromJson(it)) }
                }
            }
            val commandsArr = obj.optJSONArray("commands") ?: JSONArray()
            val commands = buildList {
                for (i in 0 until commandsArr.length()) {
                    commandsArr.optJSONObject(i)?.let { add(RetailerDeviceCommandRecord.fromJson(it)) }
                }
            }
            return FinancedDeviceRecord(
                id = obj.optString("id"),
                activationKey = obj.optString("activationKey"),
                policyToken = obj.optString("policyToken"),
                customerName = obj.optString("customerName"),
                customerPhone = obj.optString("customerPhone"),
                deviceBrand = obj.optString("deviceBrand"),
                deviceModel = obj.optString("deviceModel"),
                imei1 = obj.optString("imei1"),
                imei2 = obj.optString("imei2"),
                totalPrice = obj.optDouble("totalPrice", 0.0),
                downPayment = obj.optDouble("downPayment", 0.0),
                loanAmount = obj.optDouble("loanAmount", 0.0),
                tenureMonths = obj.optInt("tenureMonths", 6),
                monthlyEmi = obj.optDouble("monthlyEmi", 0.0),
                paidInstallments = obj.optInt("paidInstallments", 0),
                remainingAmount = obj.optDouble("remainingAmount", 0.0),
                nextDueDate = obj.optString("nextDueDate"),
                policyStatus = PolicyStatus.fromRaw(obj.optString("policyStatus")),
                enrollmentStatus = EnrollmentStatus.fromRaw(obj.optString("enrollmentStatus")),
                lockTitle = obj.optString("lockTitle"),
                lockMessage = obj.optString("lockMessage"),
                disableFactoryReset = obj.optBoolean("disableFactoryReset", true),
                disableSafeBoot = obj.optBoolean("disableSafeBoot", true),
                disableUsbTransfer = obj.optBoolean("disableUsbTransfer", true),
                disableUninstall = obj.optBoolean("disableUninstall", true),
                commandVersion = obj.optInt("commandVersion", 1),
                createdAtMillis = obj.optLong("createdAtMillis", 0L),
                updatedAtMillis = obj.optLong("updatedAtMillis", 0L),
                payments = payments,
                commands = commands
            )
        }
    }
}

data class DeviceHeartbeatRecord(
    val policyToken: String,
    val isDeviceOwner: Boolean,
    val isDeviceAdmin: Boolean,
    val frpEnabled: Boolean,
    val frpAccountCount: Int,
    val deviceModel: String,
    val androidVersion: String,
    val policyStatus: PolicyStatus,
    val commandVersion: Int,
    val lastSeenAtMillis: Long
)

object RetailerGenerators {
    private val random = SecureRandom()
    private const val KEY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val TOKEN_ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-"

    fun generateActivationKey(): String {
        fun chunk(len: Int) = buildString {
            repeat(len) { append(KEY_ALPHABET[random.nextInt(KEY_ALPHABET.length)]) }
        }
        return "KG-${chunk(4)}-${chunk(4)}"
    }

    fun generatePolicyToken(length: Int = 32): String = buildString {
        append("tok_")
        repeat((length - 4).coerceAtLeast(20)) {
            append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)])
        }
    }

    fun generateId(prefix: String): String {
        val tail = buildString {
            repeat(8) { append(KEY_ALPHABET[random.nextInt(KEY_ALPHABET.length)]) }
        }
        return "${prefix}_$tail"
    }

    fun isValidImei15(imei: String): Boolean {
        val clean = imei.trim()
        return clean.length == 15 && clean.all { it.isDigit() }
    }

    fun formatDatePlusMonths(baseDate: String, monthsToAdd: Int): String {
        val parts = baseDate.split("-")
        val cal = Calendar.getInstance()
        if (parts.size == 3) {
            val y = parts[0].toIntOrNull()
            val m = parts[1].toIntOrNull()
            val d = parts[2].toIntOrNull()
            if (y != null && m != null && d != null) {
                cal.set(y, (m - 1).coerceIn(0, 11), d.coerceIn(1, 28))
            }
        }
        cal.add(Calendar.MONTH, monthsToAdd)
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun defaultNextMonthDate(): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.MONTH, 1)
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }
}
