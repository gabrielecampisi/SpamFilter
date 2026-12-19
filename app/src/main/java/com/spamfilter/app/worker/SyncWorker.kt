package com.spamfilter.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.SpamRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        val sourceId = inputData.getString(KEY_SOURCE_ID)?.takeIf { it.isNotBlank() }
        setProgress(Data.Builder().putString(KEY_PROGRESS, "Avvio aggiornamento").build())
        val res = coroutineScope {
            val feed = async { SpamRepository.sync(
                applicationContext, prefs.dbUrl, onlySourceId = sourceId,
                onProgress = { name -> setProgress(Data.Builder().putString(KEY_PROGRESS, "Aggiornamento: $name").build()) }
            ) }
            // Solo la richiesta completa manuale aggiorna entrambi gli archivi;
            // per gli aggiornamenti periodici esiste già il worker dedicato.
            val archives = if (inputData.getBoolean("include_archives", false) && sourceId == null &&
                prefs.isServiceEnabled(com.spamfilter.app.data.OnlineService.CALLFILTER)) async(Dispatchers.IO) {
                com.spamfilter.app.data.providers.CallFilterOfflineDb.updatePair(applicationContext)
            } else null
            val result = feed.await()
            archives?.await()?.let {
                prefs.callfilterOfflineCheckedAt = System.currentTimeMillis()
                prefs.callfilterOfflineLastError = (it.error ?: it.deltaError).orEmpty()
            }
            result
        }
        return if (res.isSuccess) {
            val r = res.getOrNull()!!
            prefs.dbCount = r.count
            prefs.dbUpdatedAt = r.date
            Result.success()
        } else if (isStopped) {
            Result.failure()
        } else {
            // Successo parziale o rete assente: riprova più tardi senza perdere dati.
            Result.retry()
        }
    }

    companion object {
        const val KEY_SOURCE_ID = "source_id"
        const val KEY_PROGRESS = "progress"
    }
}

object SyncScheduler {
    private const val PERIODIC_NAME = "spam_sync"
    const val MANUAL_NAME = "spam_sync_now"

    private fun constraints(prefs: Prefs): Constraints = Constraints.Builder()
        .setRequiredNetworkType(
            if (prefs.wifiOnlySync) NetworkType.UNMETERED else NetworkType.CONNECTED
        )
        .build()

    fun schedule(context: Context, hours: Int) {
        val prefs = Prefs(context)
        val request = PeriodicWorkRequestBuilder<SyncWorker>(
            hours.coerceIn(1, 48).toLong(), TimeUnit.HOURS
        ).setConstraints(constraints(prefs)).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
        )
    }

    /** Un solo aggiornamento manuale alla volta; annullabile in modo sicuro. */
    fun enqueueNow(context: Context, sourceId: String? = null) {
        val prefs = Prefs(context)
        val data = Data.Builder().apply {
            putBoolean("include_archives", sourceId.isNullOrBlank())
            if (!sourceId.isNullOrBlank()) putString(SyncWorker.KEY_SOURCE_ID, sourceId)
        }.build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints(prefs))
            .setInputData(data)
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            MANUAL_NAME, ExistingWorkPolicy.KEEP, request
        )
    }

    fun cancelNow(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(MANUAL_NAME)
    }
}
