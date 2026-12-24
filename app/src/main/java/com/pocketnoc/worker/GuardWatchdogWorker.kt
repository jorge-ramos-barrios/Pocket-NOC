package com.pocketnoc.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pocketnoc.data.NocStorage
import java.util.concurrent.TimeUnit

class GuardWatchdogWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val appCtx = applicationContext
        val settings = NocStorage(appCtx).loadSettings()

        Notifier.remindPendingCriticalAlerts(appCtx)

        if (!settings.continuousMonitoringEnabled) {
            schedule(appCtx, enabled = false)
            return Result.success()
        }

        val lastHb = GuardHeartbeatStore.getLastHeartbeatMs(appCtx)
        val cadenceMs = settings.continuousIntervalSeconds.coerceAtLeast(30) * 1000L
        val staleThresholdMs = maxOf(cadenceMs * 3L, 5L * 60L * 1000L)
        val isStale = lastHb <= 0L || (System.currentTimeMillis() - lastHb) > staleThresholdMs

        if (!GuardService.isRunning || isStale) {
            if (!GuardHeartbeatStore.wasStoppedNotified(appCtx)) {
                val notified = Notifier.showGuardStoppedWarning(appCtx)
                if (notified) {
                    GuardHeartbeatStore.setStoppedNotified(appCtx, true)
                }
            }
        } else {
            GuardHeartbeatStore.setStoppedNotified(appCtx, false)
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "pocket_noc_guard_watchdog"

        fun schedule(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<GuardWatchdogWorker>(15L, TimeUnit.MINUTES)
                .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
