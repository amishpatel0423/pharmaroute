package com.pharmaroute.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pharmaroute.PharmaRouteApp
import java.util.concurrent.TimeUnit

/** Sends queued events (and pulls new stops) once the phone has a network connection. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as PharmaRouteApp).container
        val flushOnly = inputData.getBoolean(KEY_FLUSH_ONLY, false)
        return if (flushOnly) {
            if (container.sync.flushOutbox()) Result.success() else Result.retry()
        } else {
            if (container.sync.sync().error == null) Result.success() else Result.retry()
        }
    }

    companion object {
        private const val KEY_FLUSH_ONLY = "flushOnly"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun scheduleFlush(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(online)
                .setInputData(androidx.work.workDataOf(KEY_FLUSH_ONLY to true))
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("outbox", ExistingWorkPolicy.REPLACE, request)
        }

        /** Background pull every 15 minutes (Android's minimum). While the app is open it polls every 2 min. */
        fun schedulePeriodic(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork("periodic-sync")
                return
            }
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
            wm.enqueueUniquePeriodicWork("periodic-sync", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
