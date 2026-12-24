package com.pocketnoc.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.widget.RemoteViews
import com.pocketnoc.MainActivity
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
import com.pocketnoc.data.OpsMetricsCalculator
import com.pocketnoc.data.OpsMetricsSummary
import com.pocketnoc.data.appendLatencySample
import com.pocketnoc.data.ensureDefaultProfiles
import com.pocketnoc.data.getActiveProfileId
import com.pocketnoc.data.hydrateEndpointsHistory
import com.pocketnoc.data.loadLatencySamples
import com.pocketnoc.data.loadLatencyThresholds
import com.pocketnoc.data.saveProfiles
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.NetworkProfile
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.ThemeMode
import com.pocketnoc.model.evaluateSeverity
import com.pocketnoc.network.NetworkMonitor
import com.pocketnoc.network.WebhookNotifier
import com.pocketnoc.ui.wrapLanguageContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class WidgetSnapshot(
    val localizedCtx: Context,
    val isLight: Boolean,
    val profiles: List<NetworkProfile>,
    val activeProfile: NetworkProfile?,
    val endpoints: List<Endpoint>,
    val alerts: List<AlertEvent>,
    val thresholds: LatencyThresholds,
    val ops: OpsMetricsSummary,
    val upCount: Int,
    val downCount: Int,
    val pausedCount: Int,
    val avgLatencyText: String,
    val footerText: String,
    val profileLabel: String
)

object WidgetCoordinator {

    const val ACTION_REFRESH = "com.pocketnoc.widget.ACTION_REFRESH"
    const val ACTION_NEXT_PROFILE = "com.pocketnoc.widget.ACTION_NEXT_PROFILE"

    fun isLightMode(context: Context, mode: ThemeMode): Boolean {
        return when (mode) {
            ThemeMode.LIGHT -> true
            ThemeMode.DARK -> false
            ThemeMode.SYSTEM -> {
                val mask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                mask != Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    fun updateAllWidgets(context: Context, isRefreshing: Boolean = false) {
        PocketNocWidgetProvider.renderAll(context, isRefreshing)
        PocketNocCompactWidgetProvider.renderAll(context, isRefreshing)
        PocketNocPinnedWidgetProvider.renderAll(context, isRefreshing)
        PocketNocChartWidgetProvider.renderAll(context, isRefreshing)
    }

    fun loadSnapshot(context: Context, isRefreshing: Boolean): WidgetSnapshot {
        val localizedCtx = wrapLanguageContext(context)
        val storage = NocStorage(context)
        val settings = storage.loadSettings()
        val isLight = isLightMode(context, settings.themeMode)

        val profiles = storage.ensureDefaultProfiles(
            context = context,
            defaultHomeName = localizedCtx.getString(R.string.profile_default_home),
            defaultTestsName = localizedCtx.getString(R.string.profile_default_tests)
        )
        val activeProfileId = storage.getActiveProfileId(context)
        val activeProfile = profiles.find { it.id == activeProfileId } ?: profiles.firstOrNull()
        val rawEndpoints = activeProfile?.endpoints?.ifEmpty { storage.loadEndpoints() }
            ?: storage.loadEndpoints()
        val endpoints = storage.hydrateEndpointsHistory(context, rawEndpoints)
        val alerts = storage.loadAlerts()
        val thresholds = storage.loadLatencyThresholds(context)
        val ops = OpsMetricsCalculator.compute(endpoints, alerts)

        val activeNodes = endpoints.filterNot { it.isPaused }
        val pausedCount = endpoints.count { it.isPaused }
        val upCount = activeNodes.count { it.status == ServiceStatus.UP }
        val downCount = activeNodes.count { it.status == ServiceStatus.DOWN }
        val latencies = activeNodes.mapNotNull { it.latencyMs }
        val avgLatencyText = if (latencies.isNotEmpty()) "${latencies.average().toLong()} ms" else "-- ms"
        val lastCheckTime = activeNodes
            .map { it.lastChecked }
            .lastOrNull { it.isNotBlank() && it != "--" && it != "--:--:--" }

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

        val baseProfileName = activeProfile?.name ?: localizedCtx.getString(R.string.profile_default_home)
        val profileLabel = if (profiles.size > 1) "$baseProfileName ⇄" else baseProfileName

        return WidgetSnapshot(
            localizedCtx = localizedCtx,
            isLight = isLight,
            profiles = profiles,
            activeProfile = activeProfile,
            endpoints = endpoints,
            alerts = alerts,
            thresholds = thresholds,
            ops = ops,
            upCount = upCount,
            downCount = downCount,
            pausedCount = pausedCount,
            avgLatencyText = avgLatencyText,
            footerText = footerText,
            profileLabel = profileLabel
        )
    }

    fun switchToNextProfile(context: Context) {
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

    suspend fun runQuickWidgetScan(context: Context) {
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

    fun bindCommonChrome(
        context: Context,
        views: RemoteViews,
        snapshot: WidgetSnapshot,
        widgetId: Int,
        receiverClass: Class<*>,
        requestSeed: Int,
        customSubtitle: String? = null
    ) {
        val isLight = snapshot.isLight
        views.setInt(
            R.id.widget_root,
            "setBackgroundResource",
            if (isLight) R.drawable.widget_bg_light else R.drawable.widget_bg
        )
        views.setTextViewText(R.id.widget_title, snapshot.localizedCtx.getString(R.string.app_name))
        views.setTextColor(R.id.widget_title, if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt())

        views.setTextViewText(R.id.widget_profile, customSubtitle ?: snapshot.profileLabel)
        views.setTextColor(R.id.widget_profile, if (isLight) 0xFF4F46E5.toInt() else 0xFFA78BFA.toInt())

        views.setInt(
            R.id.widget_refresh_btn,
            "setBackgroundResource",
            if (isLight) R.drawable.widget_btn_bg_light else R.drawable.widget_btn_bg
        )
        views.setImageViewResource(
            R.id.widget_refresh_btn,
            if (isLight) R.drawable.ic_widget_refresh_dark else R.drawable.ic_widget_refresh
        )

        views.setTextViewText(R.id.widget_footer, snapshot.footerText)
        views.setTextColor(R.id.widget_footer, if (isLight) 0xFF64748B.toInt() else 0xFF64748B.toInt())

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val launchPending = PendingIntent.getActivity(
            context,
            requestSeed + widgetId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, launchPending)

        if (snapshot.profiles.size > 1) {
            val nextProfileIntent = Intent(context, receiverClass).apply {
                action = ACTION_NEXT_PROFILE
            }
            val nextProfilePending = PendingIntent.getBroadcast(
                context,
                requestSeed + 2000 + widgetId,
                nextProfileIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_profile, nextProfilePending)
        } else {
            views.setOnClickPendingIntent(R.id.widget_profile, launchPending)
        }

        val refreshIntent = Intent(context, receiverClass).apply {
            action = ACTION_REFRESH
        }
        val refreshPending = PendingIntent.getBroadcast(
            context,
            requestSeed + 1000 + widgetId,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)
    }

    fun renderSparklineBitmap(
        endpoint: Endpoint,
        thresholds: LatencyThresholds,
        isLight: Boolean
    ): Bitmap {
        val width = 168
        val height = 66
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bars = 10
        val recent = endpoint.history.takeLast(bars)
        val maxMs = (recent.mapNotNull { it.latencyMs }.maxOrNull() ?: 60L).coerceAtLeast(30L)
        val gap = 5f
        val barWidth = (width - gap * (bars - 1)) / bars.toFloat()
        val trackColor = if (isLight) 0xFFE2E8F0.toInt() else 0xFF23293E.toInt()

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        val offset = (bars - recent.size).coerceAtLeast(0)
        for (i in 0 until bars) {
            val left = i * (barWidth + gap)
            val right = left + barWidth
            canvas.drawRoundRect(RectF(left, 6f, right, height - 6f), 4f, 4f, trackPaint)

            val recIdx = i - offset
            if (recIdx in recent.indices) {
                val rec = recent[recIdx]
                val sev = evaluateSeverity(rec.status, rec.latencyMs, thresholds)
                barPaint.color = when {
                    rec.status == ServiceStatus.DOWN -> 0xFFEF4444.toInt()
                    sev == HealthSeverity.CRITICAL -> 0xFFEF4444.toInt()
                    sev == HealthSeverity.WARNING -> 0xFFF59E0B.toInt()
                    rec.status == ServiceStatus.UP -> if (isLight) 0xFF16A34A.toInt() else 0xFF22C55E.toInt()
                    else -> 0xFF64748B.toInt()
                }
                val ratio = if (rec.status == ServiceStatus.DOWN) {
                    0.22f
                } else {
                    ((rec.latencyMs ?: 10L).toFloat() / maxMs.toFloat()).coerceIn(0.24f, 1f)
                }
                val barHeight = (height - 12f) * ratio
                val top = (height - 6f) - barHeight
                canvas.drawRoundRect(RectF(left, top, right, height - 6f), 4f, 4f, barPaint)
            }
        }
        return bmp
    }

    fun renderLatencyChartBitmap(
        context: Context,
        snapshot: WidgetSnapshot
    ): Bitmap {
        val width = 720
        val height = 220
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val isLight = snapshot.isLight
        val storage = NocStorage(context)

        val activeEndpoints = snapshot.endpoints.filterNot { it.isPaused }
        val timelineSamples: List<Pair<Long?, Boolean>> = run {
            val allTimed = activeEndpoints
                .flatMap { ep -> storage.loadLatencySamples(context, ep.id) }
                .sortedBy { it.timestampEpochMs }
                .takeLast(24)

            if (allTimed.size >= 2) {
                allTimed.map { it.latencyMs to (it.status == ServiceStatus.UP) }
            } else {
                val fallback = activeEndpoints
                    .flatMap { it.history }
                    .takeLast(20)
                    .map { it.latencyMs to (it.status == ServiceStatus.UP) }
                if (fallback.isNotEmpty()) fallback else emptyList()
            }
        }

        val padLeft = 64f
        val padRight = 20f
        val padTop = 18f
        val padBottom = 26f
        val plotW = width - padLeft - padRight
        val plotH = height - padTop - padBottom

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) 0xFFCBD5E1.toInt() else 0xFF283047.toInt()
            strokeWidth = 2f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) 0xFF64748B.toInt() else 0xFF8392AD.toInt()
            textSize = 20f
        }

        val maxMs = (timelineSamples.mapNotNull { it.first }.maxOrNull() ?: 50L).coerceAtLeast(30L)
        val scaleMax = (maxMs * 1.25f).coerceAtLeast(40f)

        for (step in 0..2) {
            val y = padTop + plotH * (step / 2f)
            val valMs = ((1f - step / 2f) * scaleMax).toInt()
            canvas.drawLine(padLeft, y, width - padRight, y, gridPaint)
            canvas.drawText("${valMs}ms", 4f, y + 7f, labelPaint)
        }

        val validPoints = timelineSamples.mapIndexedNotNull { idx, (ms, ok) ->
            if (ok && ms != null) {
                val x = if (timelineSamples.size > 1) {
                    padLeft + (idx.toFloat() / (timelineSamples.size - 1)) * plotW
                } else {
                    padLeft + plotW / 2f
                }
                val ratio = (ms.toFloat() / scaleMax).coerceIn(0f, 1f)
                val y = padTop + plotH - (ratio * plotH)
                Triple(x, y, ms)
            } else {
                null
            }
        }

        if (validPoints.size < 2) {
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
                textSize = 24f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(
                snapshot.localizedCtx.getString(R.string.widget_no_chart_data),
                padLeft + plotW / 2f,
                padTop + plotH / 2f + 8f,
                emptyPaint
            )
            return bmp
        }

        val linePath = Path()
        val areaPath = Path()
        linePath.moveTo(validPoints.first().first, validPoints.first().second)
        areaPath.moveTo(validPoints.first().first, validPoints.first().second)

        for (i in 0 until validPoints.lastIndex) {
            val p0 = validPoints[i]
            val p1 = validPoints[i + 1]
            val ctrlX = (p0.first + p1.first) / 2f
            linePath.cubicTo(ctrlX, p0.second, ctrlX, p1.second, p1.first, p1.second)
            areaPath.cubicTo(ctrlX, p0.second, ctrlX, p1.second, p1.first, p1.second)
        }

        val lastPt = validPoints.last()
        val baselineY = padTop + plotH
        areaPath.lineTo(lastPt.first, baselineY)
        areaPath.lineTo(validPoints.first().first, baselineY)
        areaPath.close()

        val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, padTop, 0f, baselineY,
                intArrayOf(
                    if (isLight) 0x5538BDF8.toInt() else 0x5522C55E.toInt(),
                    if (isLight) 0x188B5CF6.toInt() else 0x1A38BDF8.toInt(),
                    0x00000000
                ),
                floatArrayOf(0f, 0.6f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(areaPath, areaPaint)

        val peakExceeded = maxMs >= snapshot.thresholds.warningMs
        val strokeColors = if (peakExceeded) {
            intArrayOf(0xFF22C55E.toInt(), 0xFF38BDF8.toInt(), 0xFFF59E0B.toInt(), 0xFFEF4444.toInt(), 0xFF22C55E.toInt())
        } else {
            intArrayOf(0xFF8B5CF6.toInt(), 0xFF38BDF8.toInt(), 0xFF22C55E.toInt())
        }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = LinearGradient(
                padLeft, 0f, width - padRight, 0f,
                strokeColors,
                null,
                Shader.TileMode.CLAMP
            )
            if (!isLight) {
                setShadowLayer(12f, 0f, 0f, 0x9938BDF8.toInt())
            }
        }
        canvas.drawPath(linePath, linePaint)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) 0xFF16A34A.toInt() else 0xFF22C55E.toInt()
            if (!isLight) {
                setShadowLayer(14f, 0f, 0f, 0xCC22C55E.toInt())
            }
        }
        canvas.drawCircle(lastPt.first, lastPt.second, 8f, dotPaint)

        return bmp
    }

    fun getWidgetIds(context: Context, providerClass: Class<*>): Pair<AppWidgetManager, IntArray>? {
        return runCatching {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, providerClass)
            manager to manager.getAppWidgetIds(component)
        }.getOrNull()
    }
}
