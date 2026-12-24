package com.pocketnoc.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pocketnoc.MainActivity
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
import com.pocketnoc.data.appendLatencySample
import com.pocketnoc.data.ensureDefaultProfiles
import com.pocketnoc.data.getActiveProfileId
import com.pocketnoc.data.hydrateEndpointsHistory
import com.pocketnoc.data.saveProfiles
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.isWithinQuietHours
import com.pocketnoc.network.NetworkMonitor
import com.pocketnoc.network.WebhookNotifier
import com.pocketnoc.ui.wrapLanguageContext
import com.pocketnoc.widget.PocketNocWidgetProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class MonitorWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val localizedCtx = wrapLanguageContext(applicationContext)
        val storage = NocStorage(applicationContext)
        val settings = storage.loadSettings()

        val profiles = storage.ensureDefaultProfiles(
            context = applicationContext,
            defaultHomeName = localizedCtx.getString(R.string.profile_default_home),
            defaultTestsName = localizedCtx.getString(R.string.profile_default_tests)
        )
        val activeProfileId = storage.getActiveProfileId(applicationContext)
        val activeProfile = profiles.find { it.id == activeProfileId } ?: profiles.firstOrNull()
        val rawEndpoints = activeProfile?.endpoints?.ifEmpty { storage.loadEndpoints() }
            ?: storage.loadEndpoints()
        if (rawEndpoints.none { !it.isPaused }) return Result.success()

        val currentEndpoints = storage.hydrateEndpointsHistory(applicationContext, rawEndpoints)
        val semaphore = Semaphore(6)
        val updatedEndpoints = coroutineScope {
            currentEndpoints.map { ep ->
                async {
                    if (ep.isPaused) {
                        ep
                    } else {
                        semaphore.withPermit {
                            val checked = NetworkMonitor.checkEndpoint(ep, settings.timeoutMs, failureThreshold = settings.failureThreshold)
                            storage.appendLatencySample(
                                context = applicationContext,
                                endpointId = checked.id,
                                sample = LatencySample(
                                    timestampEpochMs = System.currentTimeMillis(),
                                    latencyMs = checked.latencyMs,
                                    status = checked.status,
                                    httpCode = checked.httpCode
                                ),
                                maxSamples = 200
                            )
                            checked
                        }
                    }
                }
            }.awaitAll()
        }

        val alerts = storage.loadAlerts().toMutableList()
        val now = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        val inQuietHours = isWithinQuietHours(settings)

        currentEndpoints.zip(updatedEndpoints).forEach { (prev, updated) ->
            if (prev.isPaused) return@forEach
            val allowNotification = !inQuietHours || (settings.quietAllowPinned && updated.isPinned)

            if (prev.status != ServiceStatus.DOWN && updated.status == ServiceStatus.DOWN) {
                val msg = when {
                    updated.keywordMatched == false && updated.expectedKeyword.isNotBlank() ->
                        localizedCtx.getString(R.string.alert_down_keyword, updated.expectedKeyword)
                    updated.httpCode != null ->
                        localizedCtx.getString(R.string.alert_down_http, updated.httpCode)
                    else ->
                        localizedCtx.getString(R.string.alert_down_timeout)
                }
                val alertEvent = AlertEvent(
                    id = UUID.randomUUID().toString(),
                    endpointName = updated.name,
                    hostInfo = "${updated.host}:${updated.port}",
                    message = msg,
                    timestamp = now,
                    isDown = true
                )
                alerts.add(0, alertEvent)
                if (settings.webhookEnabled) {
                    WebhookNotifier.sendAlert(settings, alertEvent)
                }
                if (allowNotification) {
                    sendNotification(
                        localizedCtx = localizedCtx,
                        id = updated.id.hashCode(),
                        title = localizedCtx.getString(R.string.notif_bg_down_title, updated.name),
                        body = "${updated.host}:${updated.port} •$msg"
                    )
                }
            } else if (prev.status == ServiceStatus.DOWN && updated.status == ServiceStatus.UP) {
                val msg = localizedCtx.getString(R.string.alert_recovered, updated.latencyMs ?: 0L)
                val alertEvent = AlertEvent(
                    id = UUID.randomUUID().toString(),
                    endpointName = updated.name,
                    hostInfo = "${updated.host}:${updated.port}",
                    message = msg,
                    timestamp = now,
                    isDown = false
                )
                alerts.add(0, alertEvent)
                if (settings.webhookEnabled) {
                    WebhookNotifier.sendAlert(settings, alertEvent)
                }
                if (allowNotification) {
                    sendNotification(
                        localizedCtx = localizedCtx,
                        id = updated.id.hashCode(),
                        title = localizedCtx.getString(R.string.notif_bg_recovered_title, updated.name),
                        body = "${updated.host}:${updated.port} •$msg"
                    )
                }
            }
        }

        storage.saveEndpoints(updatedEndpoints)
        if (activeProfile != null) {
            val updatedProfiles = profiles.map { profile ->
                if (profile.id == activeProfile.id) profile.copy(endpoints = updatedEndpoints) else profile
            }
            storage.saveProfiles(applicationContext, updatedProfiles, activeProfile.id)
        }
        storage.saveAlerts(alerts.take(50))
        PocketNocWidgetProvider.updateAllWidgets(applicationContext)
        return Result.success()
    }

    private fun sendNotification(localizedCtx: Context, id: Int, title: String, body: String) {
        runCatching {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    localizedCtx.getString(R.string.notif_bg_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                )
                nm.createNotificationChannel(channel)
            }

            val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                applicationContext,
                id,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_pocket_noc)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            nm.notify(id, notification)
        }
    }

    companion object {
        private const val WORK_NAME = "pocket_noc_monitor_work"
        private const val CHANNEL_ID = "pocket_noc_alerts"

        fun schedule(context: Context, enabled: Boolean, intervalMinutes: Int = 15) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }

            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<MonitorWorker>(safeMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
