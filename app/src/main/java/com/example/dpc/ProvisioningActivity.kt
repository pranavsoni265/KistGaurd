package com.example.dpc

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import com.example.data.DpcConnectionConfig
import com.example.data.KistGuardDefaults
import com.example.data.KistGuardStore
import com.example.data.KistGuardValidators
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles Android 10–16 Managed Provisioning lifecycle intents required by Setup Wizard
 * when a factory-reset handset scans the KistGuard QR code:
 * - ACTION_GET_PROVISIONING_MODE -> returns PROVISIONING_MODE_FULLY_MANAGED_DEVICE
 * - ACTION_ADMIN_POLICY_COMPLIANCE -> enrolls policyToken from QR extras & completes setup
 */
class ProvisioningActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val action = intent?.action.orEmpty()
        val extras: PersistableBundle? =
            intent?.getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)

        val syncAfterSave = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            action == DevicePolicyManager.ACTION_ADMIN_POLICY_COMPLIANCE

        saveProvisioningExtrasIfPresent(
            extras = extras,
            sourceAction = action,
            runInitialSync = syncAfterSave
        )

        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                action == DevicePolicyManager.ACTION_GET_PROVISIONING_MODE -> {
                val resultIntent = Intent().apply {
                    putExtra(
                        DevicePolicyManager.EXTRA_PROVISIONING_MODE,
                        DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE
                    )
                    if (extras != null) {
                        putExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE, extras)
                    }
                }
                setResult(RESULT_OK, resultIntent)
                finish()
            }

            syncAfterSave -> {
                PolicySyncJobService.schedulePeriodicSync(applicationContext)
                OfflineLockCheckJobService.scheduleOfflineWatchdog(applicationContext)
                if (extras == null) {
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        runCatching {
                            PolicySyncCoordinator(applicationContext).syncNow(launchLockIfNeeded = false)
                        }
                    }
                }
                setResult(RESULT_OK)
                finish()
            }

            else -> {
                setResult(RESULT_OK)
                finish()
            }
        }
    }

    private fun saveProvisioningExtrasIfPresent(
        extras: PersistableBundle?,
        sourceAction: String,
        runInitialSync: Boolean
    ) {
        if (extras == null) return
        val token = extras.getString("policyToken")
            ?: extras.getString("policy_token")
            ?: ""
        if (!KistGuardValidators.isValidPolicyToken(token)) return

        val projectId = (extras.getString("projectId")
            ?: extras.getString("firebaseProjectId")
            ?: KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID).trim()
        val databaseId = (extras.getString("firestoreDatabaseId")
            ?: extras.getString("databaseId")
            ?: KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID).trim()
        val frpAccountIds = extras.getString("frpAccountIds")?.trim().orEmpty()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val store = KistGuardStore(applicationContext)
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
                summary = "Setup Wizard provisioned Device Owner ($sourceAction)."
            )
            if (runInitialSync) {
                runCatching {
                    PolicySyncCoordinator(applicationContext).syncNow(launchLockIfNeeded = false)
                }
            }
        }
    }
}
