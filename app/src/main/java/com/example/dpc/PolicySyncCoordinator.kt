package com.example.dpc

import android.content.Context
import com.example.data.DevicePolicy
import com.example.data.DpcConnectionConfig
import com.example.data.FirestorePolicyApi
import com.example.data.KistGuardStore
import com.example.data.PolicyFetchResult
import com.example.data.PolicyStatus

class PolicySyncCoordinator(
    context: Context,
    private val store: KistGuardStore = KistGuardStore(context),
    private val api: FirestorePolicyApi = FirestorePolicyApi(),
    private val enforcer: KistGuardPolicyEnforcer = KistGuardPolicyEnforcer(context)
) {
    private val appContext = context.applicationContext

    suspend fun verifyAndEnroll(config: DpcConnectionConfig): PolicyFetchResult {
        val result = api.fetchDevicePolicy(config)
        if (result is PolicyFetchResult.Success) {
            store.saveConfig(config.copy(enrolledAtMillis = System.currentTimeMillis()))
            store.saveSyncSuccess(
                policy = result.policy,
                rawJson = result.rawJson,
                eventType = "ENROLLED",
                summary = "Linked ${result.policy.activationKey} (${result.policy.shopName}) · status=${result.policy.policyStatus.rawValue} v${result.policy.commandVersion}"
            )
            PolicySyncJobService.schedulePeriodicSync(appContext)
            enforcer.enforcePolicy(result.policy, launchLockIfNeeded = true)
        }
        return result
    }

    suspend fun syncNow(launchLockIfNeeded: Boolean = true): PolicyFetchResult {
        val currentState = store.getCurrentState()
        if (!currentState.config.isConfigured) {
            return PolicyFetchResult.Error("Device is not linked to a KistGuard policy token yet.")
        }

        val previous = currentState.cachedPolicy
        val result = api.fetchDevicePolicy(currentState.config)
        when (result) {
            is PolicyFetchResult.Success -> {
                val (eventType, summary) = describePolicyTransition(previous, result.policy)
                store.saveSyncSuccess(
                    policy = result.policy,
                    rawJson = result.rawJson,
                    eventType = eventType,
                    summary = summary
                )
                enforcer.enforcePolicy(result.policy, launchLockIfNeeded = launchLockIfNeeded)
                val statusChanged = previous?.policyStatus != result.policy.policyStatus
                val versionBumped = previous != null && previous.commandVersion != result.policy.commandVersion
                if (statusChanged || versionBumped || result.policy.policyStatus == PolicyStatus.WARNING) {
                    KistGuardNotificationHelper(appContext).showPolicyNotification(
                        policy = result.policy,
                        previousStatus = previous?.policyStatus
                    )
                }
            }

            is PolicyFetchResult.NotFound -> {
                store.saveSyncError(result.message)
            }

            is PolicyFetchResult.Error -> {
                store.saveSyncError(result.message)
            }
        }
        return result
    }

    private fun describePolicyTransition(
        previous: DevicePolicy?,
        next: DevicePolicy
    ): Pair<String, String> {
        if (previous == null) {
            return "POLICY_SYNC" to "Initial sync v${next.commandVersion}: status ${next.policyStatus.rawValue}"
        }
        if (previous.policyStatus != next.policyStatus) {
            return when (next.policyStatus) {
                PolicyStatus.LOCKED -> "LOCK_ENFORCED" to "Remote LOCK received (v${next.commandVersion}): ${next.lockTitle}"
                PolicyStatus.WARNING -> "WARNING_ACTIVE" to "EMI payment reminder active (v${next.commandVersion})"
                PolicyStatus.RELEASED -> "NOC_RELEASED" to "NOC Released (v${next.commandVersion}) — all restrictions cleared."
                PolicyStatus.ACTIVE -> "UNLOCKED" to "Device unlocked & active (v${next.commandVersion})"
            }
        }
        val restrictionsChanged =
            previous.disableFactoryReset != next.disableFactoryReset ||
                previous.disableSafeBoot != next.disableSafeBoot ||
                previous.disableUsbTransfer != next.disableUsbTransfer ||
                previous.disableUninstall != next.disableUninstall
        if (restrictionsChanged) {
            return "RESTRICTIONS_APPLIED" to "Updated DPC hardware restrictions (v${next.commandVersion})"
        }
        if (previous.commandVersion != next.commandVersion) {
            return "POLICY_SYNC" to "Policy updated to v${next.commandVersion} (${next.policyStatus.rawValue})"
        }
        return "POLICY_SYNC" to "Verified policy v${next.commandVersion} (${next.policyStatus.rawValue})"
    }
}
