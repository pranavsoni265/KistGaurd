package com.example.data

import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

data class RetailerSecurityConfig(
    val pinHash: String = "",
    val pinSalt: String = "",
    val lockOnAppOpen: Boolean = true,
    val requirePinForSensitiveActions: Boolean = true
) {
    val hasPin: Boolean
        get() = pinHash.isNotBlank() && pinSalt.isNotBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("pinHash", pinHash)
        put("pinSalt", pinSalt)
        put("lockOnAppOpen", lockOnAppOpen)
        put("requirePinForSensitiveActions", requirePinForSensitiveActions)
    }

    companion object {
        fun fromJson(obj: JSONObject): RetailerSecurityConfig {
            return RetailerSecurityConfig(
                pinHash = obj.optString("pinHash").trim(),
                pinSalt = obj.optString("pinSalt").trim(),
                lockOnAppOpen = obj.optBoolean("lockOnAppOpen", true),
                requirePinForSensitiveActions = obj.optBoolean("requirePinForSensitiveActions", true)
            )
        }
    }
}

object SecurityPinHelper {
    private val random = SecureRandom()
    private val pinRegex = Regex("^\\d{4,6}$")

    fun isValidPin(pin: String): Boolean = pinRegex.matches(pin.trim())

    fun createPinCredentials(pin: String): Pair<String, String> {
        val clean = pin.trim()
        require(isValidPin(clean)) { "Security PIN must be 4 to 6 digits." }
        val saltBytes = ByteArray(16)
        random.nextBytes(saltBytes)
        val saltBase64 = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
        val hash = computeSaltedHash(clean, saltBase64)
        return saltBase64 to hash
    }

    fun verifyPin(pin: String, salt: String, expectedHash: String): Boolean {
        val clean = pin.trim()
        if (clean.isEmpty() || salt.isBlank() || expectedHash.isBlank()) return false
        val actual = computeSaltedHash(clean, salt)
        return MessageDigest.isEqual(
            actual.toByteArray(Charsets.UTF_8),
            expectedHash.toByteArray(Charsets.UTF_8)
        )
    }

    private fun computeSaltedHash(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var current = "$salt:$pin:KISTGUARD_SEC_V1".toByteArray(Charsets.UTF_8)
        repeat(2048) {
            digest.reset()
            current = digest.digest(current)
        }
        return current.joinToString("") { "%02x".format(it) }
    }
}
