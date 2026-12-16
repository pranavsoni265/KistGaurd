package com.example.dpc

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object OfflineUnlockCodec {

    private val dateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun currentLocalDateString(nowMillis: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
    }

    fun previousLocalDateString(nowMillis: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis - 24L * 60L * 60L * 1000L))
    }

    fun isDatePastDue(nextDueDate: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val clean = nextDueDate.trim()
        if (!dateRegex.matches(clean)) return false
        val today = currentLocalDateString(nowMillis)
        return today > clean
    }

    fun generateOfflineUnlockCode(
        policyToken: String,
        activationKey: String,
        commandVersion: Int,
        dateString: String = currentLocalDateString()
    ): String {
        return computeEightDigitCode(
            prefix = "KISTGUARD_OFFLINE_UNLOCK",
            policyToken = policyToken,
            activationKey = activationKey,
            commandVersion = commandVersion,
            dateString = dateString
        )
    }

    fun generateOfflineLockCode(
        policyToken: String,
        activationKey: String,
        commandVersion: Int,
        dateString: String = currentLocalDateString()
    ): String {
        return computeEightDigitCode(
            prefix = "KISTGUARD_OFFLINE_LOCK",
            policyToken = policyToken,
            activationKey = activationKey,
            commandVersion = commandVersion,
            dateString = dateString
        )
    }

    fun verifyOfflineUnlockCode(
        policyToken: String,
        activationKey: String,
        commandVersion: Int,
        enteredCode: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val digits = normalizePinDigits(enteredCode)
        if (digits.length != 8 || policyToken.isBlank()) return false
        val minVersion = commandVersion.coerceAtLeast(1)
        val maxVersion = minVersion + 25
        val todayStr = currentLocalDateString(nowMillis)
        val yesterdayStr = previousLocalDateString(nowMillis)
        return (minVersion..maxVersion).any { version ->
            val today = generateOfflineUnlockCode(
                policyToken = policyToken,
                activationKey = activationKey,
                commandVersion = version,
                dateString = todayStr
            )
            val yesterday = generateOfflineUnlockCode(
                policyToken = policyToken,
                activationKey = activationKey,
                commandVersion = version,
                dateString = yesterdayStr
            )
            digits == today || digits == yesterday
        }
    }

    fun verifyOfflineLockCode(
        policyToken: String,
        activationKey: String,
        commandVersion: Int,
        enteredCode: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val digits = normalizePinDigits(enteredCode)
        if (digits.length != 8 || policyToken.isBlank()) return false
        val minVersion = commandVersion.coerceAtLeast(1)
        val maxVersion = minVersion + 25
        val todayStr = currentLocalDateString(nowMillis)
        val yesterdayStr = previousLocalDateString(nowMillis)
        return (minVersion..maxVersion).any { version ->
            val today = generateOfflineLockCode(
                policyToken = policyToken,
                activationKey = activationKey,
                commandVersion = version,
                dateString = todayStr
            )
            val yesterday = generateOfflineLockCode(
                policyToken = policyToken,
                activationKey = activationKey,
                commandVersion = version,
                dateString = yesterdayStr
            )
            digits == today || digits == yesterday
        }
    }

    fun normalizePinDigits(input: String): String = input.filter(Char::isDigit)

    fun formatPinDisplay(eightDigits: String): String {
        val d = normalizePinDigits(eightDigits)
        return if (d.length == 8) "${d.substring(0, 4)}-${d.substring(4, 8)}" else d
    }

    private fun computeEightDigitCode(
        prefix: String,
        policyToken: String,
        activationKey: String,
        commandVersion: Int,
        dateString: String
    ): String {
        val cleanToken = policyToken.trim()
        if (cleanToken.isBlank()) return "00000000"
        val message = "$prefix|${activationKey.trim()}|${commandVersion.coerceAtLeast(1)}|$dateString"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(cleanToken.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal(message.toByteArray(Charsets.UTF_8))
        val value = ((bytes[0].toInt() and 0x7F) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)
        val pin = value % 100_000_000
        return String.format(Locale.US, "%08d", pin)
    }
}
