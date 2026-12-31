package io.github.ducanhdz208.glassenger.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import io.github.ducanhdz208.glassenger.glassenger
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Looks for a new version a few times a day while the phone lies unused, so that nobody has to think of it. */
class UpdateJob : JobService() {

    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = glassenger.scope.launch {
            glassenger.updates.updateQuietly()
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    companion object {
        private const val ID = 1

        fun follow(context: Context, on: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!on) return jobs.cancel(ID)
            if (jobs.getPendingJob(ID) != null) return // planning it anew would start the wait over
            jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, UpdateJob::class.java))
                    .setPeriodic(8 * 60 * 60_000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setRequiresDeviceIdle(true)
                    .build(),
            )
        }
    }
}
