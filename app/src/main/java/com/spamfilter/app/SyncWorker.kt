package com.spamfilter.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.SpamRepository
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        val res = SpamRepository.sync(applicationContext, prefs.dbUrl)
        return if (res.isSuccess) {
            val r = res.getOrNull()!!
            prefs.dbCount = r.count
            prefs.dbUpdatedAt = r.date
            Result.success()
        } else {
            Result.retry()
        }
    }
}

object SyncScheduler {
    fun schedule(context: Context, hours: Int) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(
            hours.coerceIn(1, 48).toLong(), TimeUnit.HOURS
        ).setConstraints(
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        ).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "spam_sync", ExistingPeriodicWorkPolicy.UPDATE, request
        )
    }
}
