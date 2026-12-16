package com.example.dpc

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.example.data.KistGuardDefaults
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class OfflineLockCheckJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            try {
                PolicySyncCoordinator(applicationContext).enforceOfflineDueDateIfNeeded(
                    launchLockIfNeeded = true
                )
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        return true
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val OFFLINE_JOB_ID = 4402

        fun scheduleOfflineWatchdog(context: Context): Boolean {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                ?: return false
            val component = ComponentName(context.applicationContext, OfflineLockCheckJobService::class.java)
            val jobInfo = JobInfo.Builder(OFFLINE_JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_NONE)
                .setPeriodic(KistGuardDefaults.BACKGROUND_JOB_INTERVAL_MS)
                .setPersisted(true)
                .build()
            return scheduler.schedule(jobInfo) == JobScheduler.RESULT_SUCCESS
        }

        fun cancelOfflineWatchdog(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
            scheduler?.cancel(OFFLINE_JOB_ID)
        }

        fun isScheduled(context: Context): Boolean {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                ?: return false
            return scheduler.getPendingJob(OFFLINE_JOB_ID) != null
        }
    }
}
