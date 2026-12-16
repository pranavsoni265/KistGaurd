package com.example.dpc

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import com.example.MainActivity
import com.example.data.DpcConnectionConfig
import com.example.data.KistGuardDefaults
import com.example.data.KistGuardStore
import com.example.data.KistGuardValidators
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class KistGuardDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val store = KistGuardStore(context)
                store.appendAuditEntry(
                    eventType = "ADMIN_ENABLED",
                    summary = "KistGuard Device Admin privileges activated on handset."
                )
                PolicySyncJobService.schedulePeriodicSync(context)
                OfflineLockCheckJobService.scheduleOfflineWatchdog(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Disabling KistGuard Device Policy will interrupt EMI protection sync. Complete your EMI and receive NOC release from your retailer."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                KistGuardStore(context).appendAuditEntry(
                    eventType = "ADMIN_DISABLED",
                    summary = "Device Admin privileges were deactivated."
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val admin = getComponentName(context)

        val extras: PersistableBundle? =
            intent.getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)

        val token = extras?.getString("policyToken")
            ?: extras?.getString("policy_token")
            ?: ""
        val projectId = extras?.getString("projectId")
            ?: extras?.getString("firebaseProjectId")
            ?: KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID
        val databaseId = extras?.getString("firestoreDatabaseId")
            ?: extras?.getString("databaseId")
            ?: KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID
        val frpAccountIds = extras?.getString("frpAccountIds")?.trim().orEmpty()

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val store = KistGuardStore(context)
                val enforcer = KistGuardPolicyEnforcer(context)
                var syncedStatus: com.example.data.PolicyStatus? = null
                if (KistGuardValidators.isValidPolicyToken(token)) {
                    store.saveConfig(
                        DpcConnectionConfig(
                            projectId = projectId.ifBlank { KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID },
                            databaseId = databaseId.ifBlank { KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID },
                            policyToken = token.trim(),
                            enrolledAtMillis = System.currentTimeMillis(),
                            frpAccountIds = frpAccountIds
                        )
                    )
                    store.appendAuditEntry(
                        eventType = "QR_PROVISIONED",
                        summary = "Device provisioned via Android Enterprise QR extras bundle."
                    )
                    PolicySyncJobService.schedulePeriodicSync(context)
                    OfflineLockCheckJobService.scheduleOfflineWatchdog(context)
                    val res = PolicySyncCoordinator(context, store = store, enforcer = enforcer)
                        .syncNow(launchLockIfNeeded = true)
                    syncedStatus = (res as? com.example.data.PolicyFetchResult.Success)?.policy?.policyStatus
                } else if (frpAccountIds.isNotBlank()) {
                    store.saveFrpAccountIds(frpAccountIds)
                }

                val parsedFrp = KistGuardValidators.parseFrpAccountIds(frpAccountIds)
                if (parsedFrp.isNotEmpty()) {
                    enforcer.applyFactoryResetProtection(parsedFrp)
                }

                if (dpm != null && dpm.isProfileOwnerApp(context.packageName)) {
                    dpm.setProfileName(admin, "KistGuard Protected")
                    dpm.setProfileEnabled(admin)
                } else if (dpm != null && dpm.isDeviceOwnerApp(context.packageName)) {
                    runCatching { dpm.setOrganizationName(admin, "KistGuard EMI Protection") }
                }

                val isLocked = syncedStatus == com.example.data.PolicyStatus.LOCKED ||
                    store.getCurrentState().cachedPolicy?.policyStatus == com.example.data.PolicyStatus.LOCKED
                if (isLocked) {
                    enforcer.launchLockScreen(isPreview = false)
                } else {
                    val launchIntent = Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(launchIntent)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onLockTaskModeEntering(context: Context, intent: Intent, pkg: String) {
        super.onLockTaskModeEntering(context, intent, pkg)
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val admin = getComponentName(context)
        if (dpm != null && dpm.isDeviceOwnerApp(context.packageName)) {
            runCatching { dpm.addUserRestriction(admin, android.os.UserManager.DISALLOW_CREATE_WINDOWS) }
            runCatching { dpm.setStatusBarDisabled(admin, true) }
        }
    }

    override fun onLockTaskModeExiting(context: Context, intent: Intent) {
        super.onLockTaskModeExiting(context, intent)
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val state = KistGuardStore(context).getCurrentState()
                if (state.cachedPolicy?.policyStatus == com.example.data.PolicyStatus.LOCKED) {
                    KistGuardPolicyEnforcer(context).launchLockScreen(isPreview = false)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun getComponentName(context: Context): ComponentName {
            return ComponentName(context.applicationContext, KistGuardDeviceAdminReceiver::class.java)
        }
    }
}
