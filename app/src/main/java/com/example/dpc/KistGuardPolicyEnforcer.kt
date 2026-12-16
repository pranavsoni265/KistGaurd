package com.example.dpc

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.app.admin.FactoryResetProtectionPolicy
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings
import android.util.Base64
import com.example.data.DevicePolicy
import com.example.data.PolicyStatus
import java.security.MessageDigest
import kotlin.math.roundToInt

data class DpcSystemStatus(
    val isDeviceOwner: Boolean,
    val isDeviceAdmin: Boolean,
    val packageName: String,
    val adminComponentFlattened: String,
    val apkSignatureSha256UrlSafe: String,
    val adbSetDeviceOwnerCommand: String,
    val isBackgroundSyncScheduled: Boolean,
    val androidVersionLabel: String,
    val deviceModelLabel: String,
    val isFrpActive: Boolean = false,
    val frpAccountCount: Int = 0
)

class KistGuardPolicyEnforcer(private val context: Context) {
    private val appContext = context.applicationContext
    private val dpm: DevicePolicyManager? =
        appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    private val adminComponent = KistGuardDeviceAdminReceiver.getComponentName(appContext)

    fun getSystemStatus(): DpcSystemStatus {
        val pkg = appContext.packageName
        val isOwner = runCatching { dpm?.isDeviceOwnerApp(pkg) == true }.getOrDefault(false)
        val isAdmin = runCatching { dpm?.isAdminActive(adminComponent) == true }.getOrDefault(false)
        val flattened = adminComponent.flattenToShortString()
        val checksum = computeSigningChecksumUrlSafeBase64()
        val model = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .replaceFirstChar { it.uppercase() }

        val frpInfo = readFrpStatus(isOwner)

        return DpcSystemStatus(
            isDeviceOwner = isOwner,
            isDeviceAdmin = isAdmin,
            packageName = pkg,
            adminComponentFlattened = flattened,
            apkSignatureSha256UrlSafe = checksum,
            adbSetDeviceOwnerCommand = "adb shell dpm set-device-owner $flattened",
            isBackgroundSyncScheduled = PolicySyncJobService.isScheduled(appContext),
            androidVersionLabel = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            deviceModelLabel = model.ifBlank { "Android Device" },
            isFrpActive = frpInfo.first,
            frpAccountCount = frpInfo.second
        )
    }

    fun isDeviceOwner(): Boolean {
        return runCatching { dpm?.isDeviceOwnerApp(appContext.packageName) == true }
            .getOrDefault(false)
    }

    fun buildActivateAdminIntent(): Intent {
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "KistGuard DPC uses Device Admin permissions to enforce EMI payment lock policies and prevent unauthorized tampering."
            )
        }
    }

    fun enforcePolicy(
        policy: DevicePolicy,
        launchLockIfNeeded: Boolean,
        frpAccountIds: List<String> = emptyList()
    ) {
        val manager = dpm
        if (manager != null && isDeviceOwner()) {
            when (policy.policyStatus) {
                PolicyStatus.RELEASED -> {
                    clearAllOwnerRestrictions(manager)
                }

                PolicyStatus.ACTIVE, PolicyStatus.WARNING, PolicyStatus.LOCKED -> {
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_FACTORY_RESET,
                        policy.disableFactoryReset
                    )
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_SAFE_BOOT,
                        policy.disableSafeBoot
                    )
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_USB_FILE_TRANSFER,
                        policy.disableUsbTransfer
                    )
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_DEBUGGING_FEATURES,
                        policy.disableUsbTransfer
                    )
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_APPS_CONTROL,
                        policy.disableUninstall
                    )
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_CONFIG_DATE_TIME,
                        policy.disableFactoryReset || policy.disableUninstall
                    )
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_ADD_USER,
                        policy.disableUninstall
                    )
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_REMOVE_USER,
                        policy.disableUninstall
                    )
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA,
                        policy.disableUsbTransfer
                    )
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
                        policy.disableUninstall
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        applyRestriction(
                            manager,
                            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY,
                            policy.disableUninstall
                        )
                    }
                    applyRestriction(
                        manager,
                        UserManager.DISALLOW_CONFIG_CREDENTIALS,
                        policy.disableUninstall || policy.disableFactoryReset
                    )
                    if (policy.disableUsbTransfer) {
                        runCatching {
                            manager.setGlobalSetting(adminComponent, Settings.Global.ADB_ENABLED, "0")
                        }
                    }
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            manager.setAutoTimeEnabled(adminComponent, true)
                        } else {
                            @Suppress("DEPRECATION")
                            manager.setAutoTimeRequired(adminComponent, true)
                        }
                    }
                    runCatching {
                        manager.setUninstallBlocked(
                            adminComponent,
                            appContext.packageName,
                            policy.disableUninstall
                        )
                    }
                    if (frpAccountIds.isNotEmpty()) {
                        applyFactoryResetProtection(frpAccountIds)
                    }

                    if (policy.policyStatus == PolicyStatus.LOCKED) {
                        applyRestriction(manager, UserManager.DISALLOW_CREATE_WINDOWS, true)
                        applyRestriction(manager, UserManager.DISALLOW_MODIFY_ACCOUNTS, true)
                        runCatching {
                            manager.setStatusBarDisabled(adminComponent, true)
                        }
                        runCatching {
                            manager.setLockTaskPackages(
                                adminComponent,
                                arrayOf(appContext.packageName)
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                manager.setLockTaskFeatures(
                                    adminComponent,
                                    DevicePolicyManager.LOCK_TASK_FEATURE_NONE
                                )
                            }
                        }
                    } else {
                        applyRestriction(manager, UserManager.DISALLOW_CREATE_WINDOWS, false)
                        applyRestriction(manager, UserManager.DISALLOW_MODIFY_ACCOUNTS, false)
                        runCatching {
                            manager.setStatusBarDisabled(adminComponent, false)
                        }
                        runCatching {
                            manager.setLockTaskPackages(adminComponent, emptyArray())
                        }
                    }
                }
            }
        }

        if (policy.policyStatus == PolicyStatus.LOCKED && launchLockIfNeeded) {
            launchLockScreen(isPreview = false)
        }
    }

    fun launchLockScreen(isPreview: Boolean, previewPolicy: DevicePolicy? = null) {
        val intent = Intent(appContext, LockScreenActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(LockScreenActivity.EXTRA_PREVIEW_MODE, isPreview)
            if (previewPolicy != null) {
                putExtra(LockScreenActivity.EXTRA_PREVIEW_POLICY_JSON, previewPolicy.toJsonString())
            }
        }
        appContext.startActivity(intent)
    }

    fun startKioskLockIfOwner(activity: Activity) {
        val manager = dpm ?: return
        if (isDeviceOwner()) {
            applyRestriction(manager, UserManager.DISALLOW_CREATE_WINDOWS, true)
            applyRestriction(manager, UserManager.DISALLOW_MODIFY_ACCOUNTS, true)
            runCatching {
                manager.setStatusBarDisabled(adminComponent, true)
            }
            runCatching {
                manager.setLockTaskPackages(adminComponent, arrayOf(appContext.packageName))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    manager.setLockTaskFeatures(
                        adminComponent,
                        DevicePolicyManager.LOCK_TASK_FEATURE_NONE
                    )
                }
                activity.startLockTask()
            }
        }
    }

    fun stopKioskLockIfPossible(activity: Activity) {
        val manager = dpm
        if (manager != null && isDeviceOwner()) {
            applyRestriction(manager, UserManager.DISALLOW_CREATE_WINDOWS, false)
            applyRestriction(manager, UserManager.DISALLOW_MODIFY_ACCOUNTS, false)
            runCatching {
                manager.setStatusBarDisabled(adminComponent, false)
            }
        }
        runCatching {
            activity.stopLockTask()
        }
    }

    @Suppress("DEPRECATION")
    fun releaseDeviceOwnerNoc(): Result<String> {
        val manager = dpm ?: return Result.failure(IllegalStateException("DevicePolicyManager unavailable."))
        return runCatching {
            if (isDeviceOwner()) {
                clearAllOwnerRestrictions(manager)
                manager.clearDeviceOwnerApp(appContext.packageName)
                "Device Owner released cleanly (NOC complete). All hardware restrictions removed."
            } else {
                "Device is not currently Device Owner. Local KistGuard enrollment cleared."
            }
        }
    }

    private fun clearAllOwnerRestrictions(manager: DevicePolicyManager) {
        val restrictions = mutableListOf(
            UserManager.DISALLOW_FACTORY_RESET,
            UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_USB_FILE_TRANSFER,
            UserManager.DISALLOW_DEBUGGING_FEATURES,
            UserManager.DISALLOW_APPS_CONTROL,
            UserManager.DISALLOW_CONFIG_DATE_TIME,
            UserManager.DISALLOW_ADD_USER,
            UserManager.DISALLOW_REMOVE_USER,
            UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_CONFIG_CREDENTIALS,
            UserManager.DISALLOW_CREATE_WINDOWS,
            UserManager.DISALLOW_MODIFY_ACCOUNTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            restrictions.add(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY)
        }
        restrictions.forEach { key ->
            runCatching { manager.clearUserRestriction(adminComponent, key) }
        }
        runCatching {
            manager.setStatusBarDisabled(adminComponent, false)
        }
        runCatching {
            manager.setUninstallBlocked(adminComponent, appContext.packageName, false)
        }
        runCatching {
            manager.setLockTaskPackages(adminComponent, emptyArray())
        }
        clearFactoryResetProtection(manager)
    }

    fun applyFactoryResetProtection(accountIds: List<String>): Result<Boolean> {
        val manager = dpm ?: return Result.failure(IllegalStateException("DevicePolicyManager unavailable."))
        if (!isDeviceOwner()) {
            return Result.failure(IllegalStateException("Device Owner required for Enterprise FRP."))
        }
        val cleanIds = accountIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return runCatching {
            if (cleanIds.isEmpty()) {
                clearFactoryResetProtection(manager)
                return@runCatching false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val existing = runCatching {
                    manager.getFactoryResetProtectionPolicy(adminComponent)
                }.getOrNull()
                if (existing != null &&
                    existing.isFactoryResetProtectionEnabled &&
                    existing.factoryResetProtectionAccounts == cleanIds
                ) {
                    return@runCatching true
                }
                val policy = FactoryResetProtectionPolicy.Builder()
                    .setFactoryResetProtectionAccounts(cleanIds)
                    .setFactoryResetProtectionEnabled(true)
                    .build()
                manager.setFactoryResetProtectionPolicy(adminComponent, policy)
            } else {
                val existingConfig = runCatching {
                    manager.getApplicationRestrictions(adminComponent, PLAY_STORE_PACKAGE)
                }.getOrDefault(Bundle())
                val newConfig = Bundle(existingConfig).apply {
                    putBoolean(KEY_DISABLE_FRP_ADMIN, false)
                    putStringArray(KEY_FRP_ADMIN, cleanIds.toTypedArray())
                }
                manager.setApplicationRestrictions(adminComponent, PLAY_STORE_PACKAGE, newConfig)
            }
            sendFrpConfigChangedBroadcast()
            true
        }
    }

    fun clearFactoryResetProtection(manager: DevicePolicyManager? = dpm) {
        val activeManager = manager ?: return
        if (!isDeviceOwner()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val existing = runCatching {
                    activeManager.getFactoryResetProtectionPolicy(adminComponent)
                }.getOrNull() ?: return@runCatching
                activeManager.setFactoryResetProtectionPolicy(adminComponent, null)
            } else {
                val existingConfig = runCatching {
                    activeManager.getApplicationRestrictions(adminComponent, PLAY_STORE_PACKAGE)
                }.getOrDefault(Bundle())
                if (!existingConfig.containsKey(KEY_FRP_ADMIN)) return@runCatching
                val newConfig = Bundle(existingConfig).apply {
                    putBoolean(KEY_DISABLE_FRP_ADMIN, true)
                    remove(KEY_FRP_ADMIN)
                }
                activeManager.setApplicationRestrictions(adminComponent, PLAY_STORE_PACKAGE, newConfig)
            }
            sendFrpConfigChangedBroadcast()
        }
    }

    private fun readFrpStatus(isOwner: Boolean): Pair<Boolean, Int> {
        if (!isOwner) return false to 0
        val manager = dpm ?: return false to 0
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val frp = manager.getFactoryResetProtectionPolicy(adminComponent)
                if (frp != null && frp.isFactoryResetProtectionEnabled) {
                    true to frp.factoryResetProtectionAccounts.size
                } else {
                    false to 0
                }
            } else {
                val bundle = manager.getApplicationRestrictions(adminComponent, PLAY_STORE_PACKAGE)
                val disabled = bundle.getBoolean(KEY_DISABLE_FRP_ADMIN, false)
                val accounts = bundle.getStringArray(KEY_FRP_ADMIN)?.toList().orEmpty()
                (!disabled && accounts.isNotEmpty()) to accounts.size
            }
        }.getOrDefault(false to 0)
    }

    private fun sendFrpConfigChangedBroadcast() {
        runCatching {
            val intent = Intent(ACTION_FRP_CONFIG_CHANGED).apply {
                setPackage(GMS_CORE_PACKAGE)
            }
            appContext.sendBroadcast(intent)
        }
    }

    private fun applyRestriction(
        manager: DevicePolicyManager,
        restriction: String,
        enabled: Boolean
    ) {
        runCatching {
            if (enabled) {
                manager.addUserRestriction(adminComponent, restriction)
            } else {
                manager.clearUserRestriction(adminComponent, restriction)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun computeSigningChecksumUrlSafeBase64(): String {
        return runCatching {
            val pm = appContext.packageManager
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(
                    appContext.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = info.signingInfo
                val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                val info = pm.getPackageInfo(
                    appContext.packageName,
                    PackageManager.GET_SIGNATURES
                )
                info.signatures?.firstOrNull()?.toByteArray()
            }

            if (certBytes == null) {
                "Unavailable"
            } else {
                val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
                Base64.encodeToString(
                    digest,
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                )
            }
        }.getOrDefault("Unavailable")
    }

    companion object {
        private const val ACTION_FRP_CONFIG_CHANGED = "com.google.android.gms.auth.FRP_CONFIG_CHANGED"
        private const val GMS_CORE_PACKAGE = "com.google.android.gms"
        private const val PLAY_STORE_PACKAGE = "com.android.vending"
        private const val KEY_FRP_ADMIN = "factoryResetProtectionAdmin"
        private const val KEY_DISABLE_FRP_ADMIN = "disableFactoryResetProtectionAdmin"

        fun openUpiPayment(context: Context, policy: DevicePolicy): Boolean {
            if (policy.upiId.isBlank()) return false
            val amountStr = if (policy.overdueAmount > 0.0) {
                val rounded = (policy.overdueAmount * 100.0).roundToInt() / 100.0
                if (rounded == rounded.toLong().toDouble()) {
                    rounded.toLong().toString()
                } else {
                    rounded.toString()
                }
            } else {
                ""
            }

            val uriBuilder = Uri.Builder()
                .scheme("upi")
                .authority("pay")
                .appendQueryParameter("pa", policy.upiId.trim())
                .appendQueryParameter("pn", policy.shopName.ifBlank { "KistGuard Retailer" })
                .appendQueryParameter("cu", "INR")
                .appendQueryParameter(
                    "tn",
                    "EMI Payment ${policy.activationKey.ifBlank { policy.deviceId }}"
                )
            if (amountStr.isNotEmpty()) {
                uriBuilder.appendQueryParameter("am", amountStr)
            }

            val intent = Intent(Intent.ACTION_VIEW, uriBuilder.build()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(Intent.createChooser(intent, "Pay EMI with UPI").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
        }

        fun dialSupport(context: Context, phone: String): Boolean {
            val cleaned = phone.trim()
            if (cleaned.isBlank()) return false
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleaned")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }
}
