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
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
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
                            launchLockIfNeeded = cached.policyStatus == PolicyStatus.LOCKED
                        )
                    }
                    coordinator.enforceOfflineDueDateIfNeeded(launchLockIfNeeded = true)
                    coordinator.syncNow(launchLockIfNeeded = true)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
