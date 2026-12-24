package com.pocketnoc.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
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
import com.pocketnoc.network.WebhookNotifier
import com.pocketnoc.ui.wrapLanguageContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class PocketNocWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            updateWidget(context, appWidgetManager, widgetId, isRefreshing = false)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> {
                updateAllWidgets(context, isRefreshing = true)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        runQuickWidgetScan(context.applicationContext)
                    } finally {
                        updateAllWidgets(context.applicationContext, isRefreshing = false)
                        pendingResult.finish()
                    }
                }
            }

            ACTION_NEXT_PROFILE -> {
                switchToNextProfile(context.applicationContext)
                updateAllWidgets(context.applicationContext, isRefreshing = false)
            }
        }
    }

    private fun switchToNextProfile(context: Context) {
        val localizedCtx = wrapLanguageContext(context)
        val storage = NocStorage(context)
        val profiles = storage.ensureDefaultProfiles(
            context = context,
            defaultHomeName = localizedCtx.getString(R.string.profile_default_home),
            defaultTestsName = localizedCtx.getString(R.string.profile_default_tests)
        )
        if (profiles.size <= 1) return

        val currentId = storage.getActiveProfileId(context)
        val currentIndex = profiles.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
        val nextProfile = profiles[(currentIndex + 1) % profiles.size]

        storage.saveProfiles(context, profiles, nextProfile.id)
        storage.saveEndpoints(nextProfile.endpoints)
    }

    private suspend fun runQuickWidgetScan(context: Context) {
        val localizedCtx = wrapLanguageContext(context)
        val storage = NocStorage(context)
        val settings = storage.loadSettings()

        val profiles = storage.ensureDefaultProfiles(
            context = context,
            defaultHomeName = localizedCtx.getString(R.string.profile_default_home),
            defaultTestsName = localizedCtx.getString(R.string.profile_default_tests)
        )
        val activeProfileId = storage.getActiveProfileId(context)
        val activeProfile = profiles.find { it.id == activeProfileId } ?: profiles.firstOrNull()
        val rawEndpoints = activeProfile?.endpoints?.ifEmpty { storage.loadEndpoints() }
            ?: storage.loadEndpoints()
        if (rawEndpoints.none { !it.isPaused }) return

        val hydrated = storage.hydrateEndpointsHistory(context, rawEndpoints)
        val widgetTimeout = settings.timeoutMs.coerceAtMost(2500)
        val checkedList = coroutineScope {
            hydrated.map { ep ->
                async {
                    if (ep.isPaused) {
                        ep
                    } else {
                        NetworkMonitor.checkEndpoint(
                            endpoint = ep,
                            timeoutMs = widgetTimeout,
                            retriesOnFailure = 0,
                            failureThreshold = settings.failureThreshold
                        )
                    }
                }
            }.awaitAll()
        }

        val alerts = storage.loadAlerts().toMutableList()
        val nowAlert = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())

        hydrated.zip(checkedList).forEach { (prev, updated) ->
            if (prev.isPaused) return@forEach
            storage.appendLatencySample(
                context = context,
                endpointId = updated.id,
                sample = LatencySample(
                    timestampEpochMs = System.currentTimeMillis(),
                    latencyMs = updated.latencyMs,
                    status = updated.status,
                    httpCode = updated.httpCode
                ),
                maxSamples = 200
            )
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
                    timestamp = nowAlert,
                    isDown = true
                )
                alerts.add(0, alertEvent)
                if (settings.webhookEnabled) {
                    WebhookNotifier.sendAlert(settings, alertEvent)
                }
            } else if (prev.status == ServiceStatus.DOWN && updated.status == ServiceStatus.UP) {
                val alertEvent = AlertEvent(
                    id = UUID.randomUUID().toString(),
                    endpointName = updated.name,
                    hostInfo = "${updated.host}:${updated.port}",
                    message = localizedCtx.getString(R.string.alert_recovered, updated.latencyMs ?: 0L),
                    timestamp = nowAlert,
                    isDown = false
                )
                alerts.add(0, alertEvent)
                if (settings.webhookEnabled) {
                    WebhookNotifier.sendAlert(settings, alertEvent)
                }
            }
        }

        storage.saveEndpoints(checkedList)
        if (activeProfile != null) {
            val updatedProfiles = profiles.map { profile ->
                if (profile.id == activeProfile.id) profile.copy(endpoints = checkedList) else profile
            }
            storage.saveProfiles(context, updatedProfiles, activeProfile.id)
        }
        storage.saveAlerts(alerts.take(50))
    }

    companion object {
        const val ACTION_REFRESH = "com.pocketnoc.widget.ACTION_REFRESH"
        const val ACTION_NEXT_PROFILE = "com.pocketnoc.widget.ACTION_NEXT_PROFILE"

        fun updateAllWidgets(context: Context, isRefreshing: Boolean = false) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val component = ComponentName(context, PocketNocWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                ids.forEach { widgetId ->
                    updateWidget(context, manager, widgetId, isRefreshing)
                }
            }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            isRefreshing: Boolean
        ) {
            val localizedCtx = wrapLanguageContext(context)
            val storage = NocStorage(context)

            val profiles = storage.ensureDefaultProfiles(
                context = context,
                defaultHomeName = localizedCtx.getString(R.string.profile_default_home),
                defaultTestsName = localizedCtx.getString(R.string.profile_default_tests)
            )
            val activeProfileId = storage.getActiveProfileId(context)
            val activeProfile = profiles.find { it.id == activeProfileId } ?: profiles.firstOrNull()
            val endpoints = activeProfile?.endpoints?.ifEmpty { storage.loadEndpoints() }
                ?: storage.loadEndpoints()

            val activeNodes = endpoints.filterNot { it.isPaused }
            val pausedCount = endpoints.count { it.isPaused }
            val upCount = activeNodes.count { it.status == ServiceStatus.UP }
            val downCount = activeNodes.count { it.status == ServiceStatus.DOWN }
            val latencies = activeNodes.mapNotNull { it.latencyMs }
            val avgLatency = if (latencies.isNotEmpty()) "${latencies.average().toLong()} ms" else "-- ms"
            val lastCheckTime = activeNodes
                .map { it.lastChecked }
                .lastOrNull { it.isNotBlank() && it != "--" && it != "--:--:--" }

            val baseProfileName = activeProfile?.name ?: localizedCtx.getString(R.string.profile_default_home)
            val profileLabel = if (profiles.size > 1) "$baseProfileName ⇄" else baseProfileName

            val views = RemoteViews(context.packageName, R.layout.widget_pocket_noc)
            views.setTextViewText(R.id.widget_title, localizedCtx.getString(R.string.app_name))
            views.setTextViewText(R.id.widget_profile, profileLabel)
            views.setTextViewText(R.id.widget_up_value, upCount.toString())
            views.setTextViewText(R.id.widget_up_label, localizedCtx.getString(R.string.status_active))
            views.setTextViewText(R.id.widget_down_value, downCount.toString())
            views.setTextViewText(
                R.id.widget_down_label,
                localizedCtx.getString(if (downCount == 1) R.string.status_down else R.string.status_downs)
            )
            views.setTextViewText(R.id.widget_latency_value, avgLatency)
            views.setTextViewText(R.id.widget_latency_label, localizedCtx.getString(R.string.status_latency))

            val footerText = when {
                isRefreshing -> localizedCtx.getString(R.string.action_scanning)
                lastCheckTime != null -> {
                    val base = localizedCtx.getString(R.string.widget_updated_at, lastCheckTime)
                    if (pausedCount > 0) {
                        base + " • " + localizedCtx.getString(R.string.widget_paused_count, pausedCount)
                    } else {
                        base
                    }
                }
                else -> localizedCtx.getString(R.string.widget_no_checks)
            }
            views.setTextViewText(R.id.widget_footer, footerText)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val launchPending = PendingIntent.getActivity(
                context,
                widgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, launchPending)

            if (profiles.size > 1) {
                val nextProfileIntent = Intent(context, PocketNocWidgetProvider::class.java).apply {
                    action = ACTION_NEXT_PROFILE
                }
                val nextProfilePending = PendingIntent.getBroadcast(
                    context,
                    2000 + widgetId,
                    nextProfileIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_profile, nextProfilePending)
            } else {
                views.setOnClickPendingIntent(R.id.widget_profile, launchPending)
            }

            val refreshIntent = Intent(context, PocketNocWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                1000 + widgetId,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

            manager.updateAppWidget(widgetId, views)
        }
    }
}
