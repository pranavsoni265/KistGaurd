package com.example.dpc

import android.content.Context
import com.example.data.DevicePolicy
import com.example.data.DpcConnectionConfig
import com.example.data.FirestorePolicyApi
import com.example.data.KistGuardStore
import com.example.data.KistGuardValidators
import com.example.data.PolicyFetchResult
import com.example.data.PolicyStatus
import com.example.data.RetailerGenerators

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
            OfflineLockCheckJobService.scheduleOfflineWatchdog(appContext)
            enforcer.enforcePolicy(
                policy = result.policy,
                launchLockIfNeeded = true,
                frpAccountIds = config.parsedFrpIds
            )
            api.reportDeviceHeartbeat(
                config = config,
                status = enforcer.getSystemStatus(),
                policyStatus = result.policy.policyStatus,
                commandVersion = result.policy.commandVersion
            )
            enforceOfflineDueDateIfNeeded(launchLockIfNeeded = true)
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
                val remote = result.policy
                // Preserve local offline unlock until retailer issues a newer commandVersion
                val isStaleLockedAfterOfflineUnlock =
                    currentState.offlineUnlockedVersion > 0 &&
                        remote.policyStatus == PolicyStatus.LOCKED &&
                        remote.commandVersion <= currentState.offlineUnlockedVersion

                if (isStaleLockedAfterOfflineUnlock) {
                    val preservedNextDue = previous?.nextDueDate?.takeIf { it.isNotBlank() }
                        ?: RetailerGenerators.defaultNextMonthDate()
                    val preserved = remote.copy(
                        policyStatus = PolicyStatus.ACTIVE,
                        nextDueDate = preservedNextDue,
                        lockTitle = "Device Active (Offline Unlock)",
                        lockMessage = "Unlocked offline. Waiting for retailer console update."
                    )
                    store.saveSyncSuccess(
                        policy = preserved,
                        rawJson = result.rawJson,
                        eventType = "POLICY_SYNC",
                        summary = "Synced cloud v${remote.commandVersion}; kept offline unlock active."
                    )
                    enforcer.enforcePolicy(
                        policy = preserved,
                        launchLockIfNeeded = false,
                        frpAccountIds = currentState.config.parsedFrpIds
                    )
                    enforceOfflineDueDateIfNeeded(launchLockIfNeeded = launchLockIfNeeded)
                    return PolicyFetchResult.Success(preserved, result.rawJson)
                }

                if (currentState.offlineUnlockedVersion > 0 &&
                    remote.commandVersion > currentState.offlineUnlockedVersion
                ) {
                    store.clearOfflineUnlockGuard()
                }

                val (eventType, summary) = describePolicyTransition(previous, remote)
                store.saveSyncSuccess(
                    policy = remote,
                    rawJson = result.rawJson,
                    eventType = eventType,
                    summary = summary
                )
                enforcer.enforcePolicy(
                    policy = remote,
                    launchLockIfNeeded = launchLockIfNeeded,
                    frpAccountIds = currentState.config.parsedFrpIds
                )
                val statusChanged = previous?.policyStatus != remote.policyStatus
                val versionBumped = previous != null && previous.commandVersion != remote.commandVersion
                if (statusChanged || versionBumped || remote.policyStatus == PolicyStatus.WARNING) {
                    KistGuardNotificationHelper(appContext).showPolicyNotification(
                        policy = remote,
                        previousStatus = previous?.policyStatus
                    )
                }
                api.reportDeviceHeartbeat(
                    config = currentState.config,
                    status = enforcer.getSystemStatus(),
                    policyStatus = remote.policyStatus,
                    commandVersion = remote.commandVersion
                )
                enforceOfflineDueDateIfNeeded(launchLockIfNeeded = launchLockIfNeeded)
            }

            is PolicyFetchResult.NotFound -> {
                store.saveSyncError(result.message)
                enforceOfflineDueDateIfNeeded(launchLockIfNeeded = launchLockIfNeeded)
            }

            is PolicyFetchResult.Error -> {
                store.saveSyncError(result.message)
                enforceOfflineDueDateIfNeeded(launchLockIfNeeded = launchLockIfNeeded)
            }
        }
        return result
    }

    suspend fun enforceOfflineDueDateIfNeeded(launchLockIfNeeded: Boolean = true): Boolean {
        val state = store.getCurrentState()
        if (!state.config.isConfigured) return false
        val cached = state.cachedPolicy ?: return false
        if (cached.policyStatus == PolicyStatus.RELEASED || cached.policyStatus == PolicyStatus.LOCKED) {
            return false
        }
        if (!OfflineUnlockCodec.isDatePastDue(cached.nextDueDate)) {
            return false
        }

        val shopLabel = cached.shopName.ifBlank { "your retailer" }
        val locked = store.applyOfflineLock(
            reasonTitle = "EMI Due Date Passed (Offline Lock)",
            reasonMessage = "Your EMI due date (${cached.nextDueDate}) has passed while offline. Connect to Internet after paying or enter an Offline Unlock PIN from $shopLabel.",
            eventType = "OFFLINE_AUTO_LOCKED"
        ) ?: return false

        enforcer.enforcePolicy(
            policy = locked,
            launchLockIfNeeded = launchLockIfNeeded,
            frpAccountIds = state.config.parsedFrpIds
        )
        KistGuardNotificationHelper(appContext).showPolicyNotification(
            policy = locked,
            previousStatus = cached.policyStatus
        )
        return true
    }

    suspend fun unlockWithOfflineCode(enteredCode: String): Result<DevicePolicy> {
        val state = store.getCurrentState()
        if (!state.config.isConfigured) {
            return Result.failure(IllegalStateException("Device is not enrolled with KistGuard."))
        }
        val cached = state.cachedPolicy
            ?: return Result.failure(IllegalStateException("No cached policy found on device."))
        val digits = OfflineUnlockCodec.normalizePinDigits(enteredCode)
        if (digits.length != 8) {
            return Result.failure(IllegalArgumentException("Enter the 8-digit Offline Unlock PIN."))
        }
        if (state.usedOfflineCodes.contains(digits)) {
            return Result.failure(IllegalStateException("This Offline Unlock PIN was already used."))
        }

        val valid = OfflineUnlockCodec.verifyOfflineUnlockCode(
            policyToken = state.config.policyToken,
            activationKey = cached.activationKey,
            commandVersion = cached.commandVersion,
            enteredCode = digits
        )
        if (!valid) {
            return Result.failure(IllegalArgumentException("Invalid Offline Unlock PIN for this device today."))
        }

        val advancedFromDue = RetailerGenerators.formatDatePlusMonths(cached.nextDueDate, 1)
        val defaultNext = RetailerGenerators.defaultNextMonthDate()
        val safeNextDue = if (advancedFromDue > defaultNext) advancedFromDue else defaultNext

        val unlocked = store.applyOfflineUnlock(
            enteredCodeDigits = digits,
            nextDueDateAfterUnlock = safeNextDue
        ) ?: return Result.failure(IllegalStateException("Unable to update offline unlock state."))

        enforcer.enforcePolicy(
            policy = unlocked,
            launchLockIfNeeded = false,
            frpAccountIds = state.config.parsedFrpIds
        )
        KistGuardNotificationHelper(appContext).showPolicyNotification(
            policy = unlocked,
            previousStatus = cached.policyStatus
        )
        return Result.success(unlocked)
    }

    suspend fun lockWithOfflineCode(enteredCode: String): Result<DevicePolicy> {
        val state = store.getCurrentState()
        if (!state.config.isConfigured) {
            return Result.failure(IllegalStateException("Device is not enrolled with KistGuard."))
        }
        val cached = state.cachedPolicy
            ?: return Result.failure(IllegalStateException("No cached policy found on device."))
        if (cached.policyStatus == PolicyStatus.RELEASED) {
            return Result.failure(IllegalStateException("Device already has NOC released."))
        }
        val digits = OfflineUnlockCodec.normalizePinDigits(enteredCode)
        if (digits.length != 8) {
            return Result.failure(IllegalArgumentException("Enter the 8-digit Offline Lock PIN."))
        }
        if (state.usedOfflineCodes.contains(digits)) {
            return Result.failure(IllegalStateException("This Offline Lock PIN was already used."))
        }

        val valid = OfflineUnlockCodec.verifyOfflineLockCode(
            policyToken = state.config.policyToken,
            activationKey = cached.activationKey,
            commandVersion = cached.commandVersion,
            enteredCode = digits
        )
        if (!valid) {
            return Result.failure(IllegalArgumentException("Invalid Offline Lock PIN for this device today."))
        }

        val shopLabel = cached.shopName.ifBlank { "KistGuard Retailer" }
        val locked = store.applyOfflineLock(
            reasonTitle = "Device Locked Offline",
            reasonMessage = "Locked via $shopLabel Offline Lock PIN. Clear pending EMI and enter Offline Unlock PIN or sync online.",
            eventType = "OFFLINE_PIN_LOCKED",
            consumedCodeDigits = digits
        ) ?: return Result.failure(IllegalStateException("Unable to apply offline lock."))

        enforcer.enforcePolicy(
            policy = locked,
            launchLockIfNeeded = true,
            frpAccountIds = state.config.parsedFrpIds
        )
        KistGuardNotificationHelper(appContext).showPolicyNotification(
            policy = locked,
            previousStatus = cached.policyStatus
        )
        return Result.success(locked)
    }

    suspend fun updateAndApplyFrp(frpAccountIdsRaw: String): Result<Int> {
        if (KistGuardValidators.hasInvalidFrpEntries(frpAccountIdsRaw)) {
            return Result.failure(
                IllegalArgumentException("Enter numeric 15–25 digit Google Account User IDs only (not @gmail.com email).")
            )
        }
        val parsed = KistGuardValidators.parseFrpAccountIds(frpAccountIdsRaw)
        val normalized = parsed.joinToString(",")
        store.saveFrpAccountIds(normalized)

        return if (enforcer.isDeviceOwner()) {
            val res = enforcer.applyFactoryResetProtection(parsed)
            if (res.isSuccess) {
                store.appendAuditEntry(
                    eventType = if (parsed.isEmpty()) "FRP_CLEARED" else "FRP_APPLIED",
                    summary = if (parsed.isEmpty()) {
                        "Enterprise Factory Reset Protection cleared."
                    } else {
                        "Enterprise FRP enabled for ${parsed.size} Google Account ID(s)."
                    }
                )
                Result.success(parsed.size)
            } else {
                Result.failure(res.exceptionOrNull() ?: IllegalStateException("Failed to update FRP policy."))
            }
        } else {
            Result.success(parsed.size)
        }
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
