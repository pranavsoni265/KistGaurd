package com.example.dpc

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.FinancedDeviceRecord
import com.example.data.KistGuardDefaults
import com.example.data.KistGuardValidators
import com.example.data.RetailerProfile
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject

object QrProvisioningUtils {

    fun buildAndroidEnterpriseProvisioningJson(
        profile: RetailerProfile,
        device: FinancedDeviceRecord,
        projectId: String = KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID,
        databaseId: String = KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID
    ): String {
        val adminComponent = "${profile.dpcPackageName}/com.example.dpc.KistGuardDeviceAdminReceiver"
        val frpIds = KistGuardValidators.parseFrpAccountIds(profile.frpAccountIds)
        val extras = JSONObject().apply {
            put("policyToken", device.policyToken)
            put("activationKey", device.activationKey)
            put("projectId", projectId)
            put("firestoreDatabaseId", databaseId)
            put("shopName", profile.shopName)
            put("supportPhone", profile.supportPhone)
            if (frpIds.isNotEmpty()) {
                put("frpAccountIds", frpIds.joinToString(","))
            }
        }
        return JSONObject().apply {
            put("android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME", adminComponent)
            put("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION", profile.dpcApkUrl)
            val checksum = profile.dpcChecksumSha256.trim().trimEnd('=')
            if (checksum.isNotBlank() && !checksum.equals("Unavailable", ignoreCase = true)) {
                put(
                    "android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM",
                    checksum
                )
            }
            val ssid = profile.wifiSsid.trim()
            if (ssid.isNotBlank()) {
                put("android.app.extra.PROVISIONING_WIFI_SSID", ssid)
                if (profile.wifiPassword.isNotBlank()) {
                    put(
                        "android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE",
                        profile.wifiSecurityType.ifBlank { "WPA" }
                    )
                    put("android.app.extra.PROVISIONING_WIFI_PASSWORD", profile.wifiPassword)
                } else {
                    put("android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE", "NONE")
                }
            } else if (profile.useMobileData) {
                put("android.app.extra.PROVISIONING_USE_MOBILE_DATA", true)
            }
            put("android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED", true)
            put("android.app.extra.PROVISIONING_SKIP_ENCRYPTION", true)
            put("android.app.extra.PROVISIONING_ADMIN_EXTRAS_BUNDLE", extras)
        }.toString()
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        if (content.isBlank()) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                sizePx,
                sizePx,
                hints
            )
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val rowOffset = y * width
                for (x in 0 until width) {
                    pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    }
}
