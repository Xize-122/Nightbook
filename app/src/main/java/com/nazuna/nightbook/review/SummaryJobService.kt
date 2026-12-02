package com.nazuna.nightbook.review

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Runs delayed alarms even if Android disallows starting a foreground service from the background. */
class SummaryJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val traceId = params.extras.getLong(EXTRA_TRACE_ID, -1L).takeIf { it > 0L }
        running = scope.launch(Dispatchers.IO) {
            var reschedule = false
            try {
                SummaryScheduler.runDue(applicationContext, traceId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("SummaryJob", "Summary job failed", failure)
                ScheduleTraceLog(applicationContext).outcome(traceId, "JOB_FAILED")
                SummaryScheduler.scheduleNext(applicationContext, startFailed = true, traceId = traceId)
                reschedule = true
            }
            jobFinished(params, reschedule)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ID = 7503
        private const val EXTRA_TRACE_ID = "trace_id"

        fun enqueue(context: Context, traceId: Long? = null): Boolean {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return false
            if (scheduler.getPendingJob(ID) != null) return true
            val service = ComponentName(context, SummaryJobService::class.java)
            val extras = PersistableBundle().apply {
                if (traceId != null) putLong(EXTRA_TRACE_ID, traceId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    val expedited = JobInfo.Builder(ID, service)
                        .setExpedited(true)
                        .setExtras(extras)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setBackoffCriteria(30_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                        .build()
                    if (scheduler.schedule(expedited) == JobScheduler.RESULT_SUCCESS) return true
                } catch (failure: IllegalArgumentException) {
                    Log.w("SummaryJob", "Expedited summary job unavailable", failure)
                }
            }
            val job = JobInfo.Builder(ID, service)
                .setExtras(extras)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(1L)
                .setOverrideDeadline(30_000L)
                .build()
            return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
        }
    }
}
