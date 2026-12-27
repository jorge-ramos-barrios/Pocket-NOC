package com.pocketnoc.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pocketnoc.data.NocStorage
import com.pocketnoc.network.WebhookQueue

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val appCtx = context.applicationContext
        val settings = NocStorage(appCtx).loadSettings()

        if (settings.backgroundAlertsEnabled) {
            MonitorWorker.schedule(appCtx, true, settings.backgroundIntervalMinutes)
        }

        if (settings.continuousMonitoringEnabled) {
            GuardWatchdogWorker.schedule(appCtx, enabled = true)
            val started = GuardService.start(appCtx)
            if (!started) {
                Notifier.showGuardBootResumeNotice(appCtx)
            }
        }

        EscalationManager.scheduleNextIfNeeded(appCtx)
        WebhookQueue.scheduleRetryIfPending(appCtx)
    }
}
