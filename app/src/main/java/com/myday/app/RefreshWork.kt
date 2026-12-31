package com.myday.app

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.ZonedDateTime

/** WorkManager remembers this name between runs and app versions, so it must not change. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.myDay
        app.usage.refresh()
        // Normally the alarm has done this already.
        app.focus.settle()
        // The last widget may have been removed during this refresh; then nothing more should run.
        if (app.needsBackgroundRefresh()) {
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
    suspend fun sync(context: Context, app: AppContainer = context.myDay) {
        if (app.needsBackgroundRefresh()) start(context) else stop(context)
    }

    /** Redraws the widgets soon after midnight rather than up to 15 minutes later. */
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
