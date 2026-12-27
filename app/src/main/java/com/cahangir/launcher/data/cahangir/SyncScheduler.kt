package com.cahangir.launcher.data.cahangir

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.core.cahangir.Backoff
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Deferred sync through the platform JobScheduler (no WorkManager: it would add a dependency and
 * initialise at every launcher cold start). Jobs need a network connection, respect Doze and battery
 * saver, and are never a running service:
 *  - SOON: after a local edit (3 s; re-scheduling the same id debounces bursts of edits);
 *  - RETRY: after a failure, exponential backoff with full jitter (or the server's Retry-After);
 *  - PERIODIC: every 6 hours while paired, so remote changes to reminders this phone owns arrive.
 */
object SyncScheduler {
    private const val JOB_SOON = 4201
    private const val JOB_RETRY = 4202
    private const val JOB_PERIODIC = 4203
    private const val DEBOUNCE_MS = 3_000L
    private const val PERIODIC_MS = 6 * 3600_000L

    private fun js(context: Context) = context.getSystemService(JobScheduler::class.java)
    private fun component(context: Context) = ComponentName(context, SyncJobService::class.java)

    fun requestSoon(context: Context, delayMs: Long = DEBOUNCE_MS) {
        js(context).cancel(JOB_RETRY)
        js(context).schedule(
            JobInfo.Builder(JOB_SOON, component(context))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(delayMs)
                .build()
        )
    }

    fun scheduleRetry(context: Context, attempt: Int, retryAfterSeconds: Long?) {
        val delay = Backoff.withRetryAfter(Backoff.delayMs(attempt), retryAfterSeconds)
        js(context).schedule(
            JobInfo.Builder(JOB_RETRY, component(context))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(delay)
                .setPersisted(true)
                .build()
        )
        Log.i("CahangirSync", "Retry in ${delay / 1000} s")
    }

    fun schedulePeriodic(context: Context) {
        if (js(context).getPendingJob(JOB_PERIODIC) != null) return
        js(context).schedule(
            JobInfo.Builder(JOB_PERIODIC, component(context))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(PERIODIC_MS, 3600_000L)
                .setPersisted(true)
                .build()
        )
    }

    fun cancelAll(context: Context) {
        for (id in listOf(JOB_SOON, JOB_RETRY, JOB_PERIODIC)) js(context).cancel(id)
    }
}

/** Runs one sync in the application's scope; the system may stop it at any time (the store stays consistent). */
class SyncJobService : JobService() {
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val container = (application as CahangirApplication).container
        job = container.appScopeForJobs.launch {
            container.cahangir.ensureLoaded()
            com.cahangir.launcher.core.system.UseLog.add(com.cahangir.launcher.core.system.UseLog.What.SYNCS)
            container.cahangir.syncNow()
            jobFinished(params, false) // failures schedule their own jittered retry
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true // the system reschedules it
    }
}
