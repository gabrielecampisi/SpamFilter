package com.spamfilter.app.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.spamfilter.app.data.OnlineService
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.providers.CallFilterOfflineDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Scarica e aggiorna il database offline di CallFilter (iidata6-ww.zip). */
class CallFilterOfflineWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = Prefs(applicationContext)
        if (!prefs.isServiceEnabled(OnlineService.CALLFILTER)) {
            return@withContext Result.success()
        }
        val pair = CallFilterOfflineDb.updatePair(applicationContext)
        val res = CallFilterOfflineDb.UpdateResult(pair.mainUpdated, pair.error)
        prefs.callfilterOfflineCheckedAt = System.currentTimeMillis()
        if (res.ok) {
            prefs.callfilterOfflineLastError = pair.deltaError.orEmpty()
            CallFilterOfflineDb.recordCount(applicationContext)
            com.spamfilter.app.service.OfflineDbNotifier.cancel(applicationContext)
            Result.success()
        } else {
            val error = res.error ?: "Errore sconosciuto"
            prefs.callfilterOfflineLastError = error
            com.spamfilter.app.service.OfflineDbNotifier.notifyUpdateFailed(applicationContext, error)
            Result.retry()
        }
    }
}

/** Scarica e aggiorna il file delta di CallFilter (dddata-ww.zip, circa 190 KB). */
class CallFilterDeltaWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = Prefs(applicationContext)
        if (!prefs.isServiceEnabled(OnlineService.CALLFILTER)) {
            return@withContext Result.success()
        }
        if (!CallFilterOfflineDb.isReady(applicationContext) || CallFilterOfflineDb.deltaUrl(applicationContext) == null) return@withContext Result.success()
        val res = CallFilterOfflineDb.updateDelta(applicationContext)
        if (res.ok) {
            prefs.callfilterOfflineCheckedAt = System.currentTimeMillis()
            Result.success()
        } else {
            Result.retry()
        }
    }
}

object CallFilterOfflineScheduler {
    private const val PERIODIC_NAME = "callfilter_offline_db"
    private const val NOW_NAME = "callfilter_offline_db_now"
    private const val DELTA_PERIODIC_NAME = "callfilter_delta_db"
    private const val DELTA_NOW_NAME = "callfilter_delta_db_now"
    private const val INTERVAL_HOURS = 24L
    private const val DELTA_INTERVAL_HOURS = 1L
    private const val STALE_MS = 24L * 3600 * 1000

    private fun constraints(prefs: Prefs): Constraints = Constraints.Builder()
        .setRequiredNetworkType(
            if (prefs.wifiOnlySync) NetworkType.UNMETERED else NetworkType.CONNECTED
        )
        .build()

    fun schedule(context: Context) {
        val prefs = Prefs(context)
        val request = PeriodicWorkRequestBuilder<CallFilterOfflineWorker>(
            INTERVAL_HOURS, TimeUnit.HOURS
        )
            .setConstraints(constraints(prefs))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
        )
        val delta = PeriodicWorkRequestBuilder<CallFilterDeltaWorker>(
            DELTA_INTERVAL_HOURS, TimeUnit.HOURS
        )
            .setConstraints(constraints(prefs))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DELTA_PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, delta
        )
    }

    /** Avvia subito un aggiornamento (per esempio dopo aver cambiato URL). */
    fun refresh(context: Context) {
        val prefs = Prefs(context)
        if (!prefs.isServiceEnabled(OnlineService.CALLFILTER)) return
        val request = OneTimeWorkRequestBuilder<CallFilterOfflineWorker>()
            .setConstraints(constraints(prefs))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW_NAME, ExistingWorkPolicy.REPLACE, request
        )

    }

    /** Avvia subito un aggiornamento se il database manca o è vecchio. */
    fun updateIfNeeded(context: Context) {
        val prefs = Prefs(context)
        if (!prefs.isServiceEnabled(OnlineService.CALLFILTER)) return
        val now = System.currentTimeMillis()
        val updated = CallFilterOfflineDb.updatedAt(context)
        if (CallFilterOfflineDb.isReady(context) && now - updated < STALE_MS) {
            // Il file completo è recente: basta aggiornare il delta.
            val delta = OneTimeWorkRequestBuilder<CallFilterDeltaWorker>()
                .setConstraints(constraints(prefs))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                DELTA_NOW_NAME, ExistingWorkPolicy.KEEP, delta
            )
            return
        }
        val request = OneTimeWorkRequestBuilder<CallFilterOfflineWorker>()
            .setConstraints(constraints(prefs))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW_NAME, ExistingWorkPolicy.KEEP, request
        )
    }
}
