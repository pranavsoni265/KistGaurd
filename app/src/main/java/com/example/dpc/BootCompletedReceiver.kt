package com.example.dpc

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.KistGuardStore
import com.example.data.PolicyStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val supportedActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
        if (action !in supportedActions) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val store = KistGuardStore(context)
                val state = store.getCurrentState()
                if (state.config.isConfigured) {
                    PolicySyncJobService.schedulePeriodicSync(context)
                    OfflineLockCheckJobService.scheduleOfflineWatchdog(context)
                    val enforcer = KistGuardPolicyEnforcer(context)
                    val coordinator = PolicySyncCoordinator(context, store = store, enforcer = enforcer)
                    val cached = state.cachedPolicy
                    if (cached != null) {
                        enforcer.enforcePolicy(
                            policy = cached,
                            launchLockIfNeeded = cached.policyStatus == PolicyStatus.LOCKED,
                            frpAccountIds = state.config.parsedFrpIds
                        )
                    }
                    coordinator.enforceOfflineDueDateIfNeeded(launchLockIfNeeded = true)
                    if (action != Intent.ACTION_USER_PRESENT) {
                        coordinator.syncNow(launchLockIfNeeded = true)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
