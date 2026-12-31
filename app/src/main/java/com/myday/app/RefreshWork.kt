package com.myday.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = DayRepository(applicationContext)
        repository.refresh()
        // The last widget may have been removed during this refresh; then nothing more should run.
        if (repository.needsBackgroundRefresh()) {
            RefreshWork.scheduleMidnight(applicationContext, ExistingWorkPolicy.KEEP)
        }
        return Result.success()
    }
}

object RefreshWork {
    const val PERIODIC = "refresh-every-15-min"
    const val MIDNIGHT = "refresh-at-midnight"

    /** Safe to call often: running schedules are kept. */
    fun start(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(Duration.ofMinutes(15)).build(),
        )
        scheduleMidnight(context, ExistingWorkPolicy.KEEP)
    }

    /** Starts or stops to match what the user has switched on. */
    suspend fun sync(context: Context) {
        if (DayRepository(context).needsBackgroundRefresh()) start(context) else stop(context)
    }

    /** Redraws the widget soon after midnight rather than up to 15 minutes later. */
    fun scheduleMidnight(context: Context, policy: ExistingWorkPolicy) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            MIDNIGHT,
            policy,
            OneTimeWorkRequestBuilder<RefreshWorker>()
                .setInitialDelay(untilMidnight(ZonedDateTime.now()))
                .build(),
        )
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context).run {
            cancelUniqueWork(PERIODIC)
            cancelUniqueWork(MIDNIGHT)
        }
    }

    fun untilMidnight(now: ZonedDateTime): Duration =
        Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(now.zone)).plusSeconds(5)
}

class ClockChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIME_CHANGED && intent.action != Intent.ACTION_TIMEZONE_CHANGED) return
        if (!runBlocking { DayRepository(context).needsBackgroundRefresh() }) return
        RefreshWork.scheduleMidnight(context, ExistingWorkPolicy.REPLACE)
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<RefreshWorker>().build())
    }
}
