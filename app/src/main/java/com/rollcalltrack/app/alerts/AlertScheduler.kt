package com.rollcalltrack.app.alerts

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object AlertScheduler {
    private const val PERIODIC = "rollcalltrack_alerts"
    private const val SOON = "rollcalltrack_alerts_soon"

    /** Keeps an existing schedule. Used on launch so opening the app does not reset the period. */
    fun ensure(context: Context) = enqueue(context, reset = false)

    /** Starts or replaces the schedule and queues a check soon. Used when alerts are turned on. */
    fun enable(context: Context) = enqueue(context, reset = true)

    fun disable(context: Context) {
        val work = WorkManager.getInstance(context.applicationContext)
        work.cancelUniqueWork(PERIODIC)
        work.cancelUniqueWork(SOON)
    }

    private fun enqueue(context: Context, reset: Boolean) {
        val work = WorkManager.getInstance(context.applicationContext)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val periodic = PeriodicWorkRequestBuilder<AlertWorker>(3, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        val policy = if (reset) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP
        work.enqueueUniquePeriodicWork(PERIODIC, policy, periodic)
        if (reset) {
            val soon = OneTimeWorkRequestBuilder<AlertWorker>()
                .setConstraints(constraints)
                .setInitialDelay(15, TimeUnit.MINUTES)
                .build()
            work.enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, soon)
        }
    }
}
