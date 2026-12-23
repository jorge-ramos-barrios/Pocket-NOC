package com.pocketnoc.worker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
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
import com.pocketnoc.network.NetworkMonitor
import com.pocketnoc.ui.wrapLanguageContext
import com.pocketnoc.widget.PocketNocWidgetProvider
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
        val rawEndpoints = activeProfile?.endpoints?.ifEmpty { storage.loadEndpoints() } ?: storage.loadEndpoints()
        if (rawEndpoints.isEmpty()) return Result.success()

        val currentEndpoints = storage.hydrateEndpointsHistory(applicationContext, rawEndpoints)
        val alerts = storage.loadAlerts().toMutableList()
        val now = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())

        val updatedEndpoints = currentEndpoints.map { ep ->
            if (ep.isPaused) return@map ep
            val checked = NetworkMonitor.checkEndpoint(ep, settings.timeoutMs)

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

            if (ep.status != ServiceStatus.DOWN && checked.status == ServiceStatus.DOWN) {
                val msg = checked.httpCode?.let {
                    localizedCtx.getString(R.string.alert_down_http, it)
                } ?: localizedCtx.getString(R.string.alert_down_timeout)
                alerts.add(
                    0,
                    AlertEvent(
                        id = UUID.randomUUID().toString(),
                        endpointName = checked.name,
                        hostInfo = "${checked.host}:${checked.port}",
                        message = msg,
                        timestamp = now,
                        isDown = true
                    )
                )
                sendNotification(
                    localizedCtx,
                    localizedCtx.getString(R.string.notif_node_down, checked.name),
                    "${checked.host}:${checked.port} — $msg"
                )
            } else if (ep.status == ServiceStatus.DOWN && checked.status == ServiceStatus.UP) {
                val msg = localizedCtx.getString(R.string.alert_recovered, checked.latencyMs ?: 0L)
                alerts.add(
                    0,
                    AlertEvent(
                        id = UUID.randomUUID().toString(),
                        endpointName = checked.name,
                        hostInfo = "${checked.host}:${checked.port}",
                        message = msg,
                        timestamp = now,
                        isDown = false
                    )
                )
                sendNotification(
                    localizedCtx,
                    localizedCtx.getString(R.string.notif_node_recovered, checked.name),
                    "${checked.host}:${checked.port} — $msg"
                )
            }

            checked
        }

        storage.saveEndpoints(updatedEndpoints)
        if (activeProfile != null) {
            val updatedProfiles = profiles.map { profile ->
                if (profile.id == activeProfile.id) profile.copy(endpoints = updatedEndpoints) else profile
            }
            storage.saveProfiles(applicationContext, updatedProfiles, activeProfile.id)
        }
        storage.saveAlerts(alerts)
        PocketNocWidgetProvider.updateAllWidgets(applicationContext)
        return Result.success()
    }

    private fun sendNotification(localizedCtx: Context, title: String, content: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            localizedCtx.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        )
        manager.createNotificationChannel(channel)

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = Notification.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pocket_noc)
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    companion object {
        private const val CHANNEL_ID = "pocket_noc_alerts"
        private const val WORK_NAME = "pocket_noc_periodic_monitor"

        fun schedule(context: Context, enabled: Boolean, intervalMinutes: Int) {
            val workManager = WorkManager.getInstance(context)
            if (!enabled) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }
            val safeInterval = intervalMinutes.coerceAtLeast(15).toLong()
            val request = PeriodicWorkRequestBuilder<MonitorWorker>(safeInterval, TimeUnit.MINUTES).build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
