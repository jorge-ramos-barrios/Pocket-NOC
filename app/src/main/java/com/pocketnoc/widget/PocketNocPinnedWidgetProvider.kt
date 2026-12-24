package com.pocketnoc.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.pocketnoc.R
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.evaluateSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

class PocketNocPinnedWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val snapshot = WidgetCoordinator.loadSnapshot(context, isRefreshing = false)
        appWidgetIds.forEach { widgetId ->
            updateWidget(context, appWidgetManager, widgetId, snapshot)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            WidgetCoordinator.ACTION_REFRESH -> {
                WidgetCoordinator.updateAllWidgets(context, isRefreshing = true)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        WidgetCoordinator.runQuickWidgetScan(context.applicationContext)
                    } finally {
                        WidgetCoordinator.updateAllWidgets(context.applicationContext, isRefreshing = false)
                        pendingResult.finish()
                    }
                }
            }

            WidgetCoordinator.ACTION_NEXT_PROFILE -> {
                WidgetCoordinator.switchToNextProfile(context.applicationContext)
                WidgetCoordinator.updateAllWidgets(context.applicationContext, isRefreshing = false)
            }
        }
    }

    companion object {
        private data class RowIds(
            val row: Int,
            val dot: Int,
            val name: Int,
            val host: Int,
            val spark: Int,
            val metric: Int,
            val sub: Int
        )

        private val rows = listOf(
            RowIds(
                R.id.widget_node_row_1, R.id.widget_node_dot_1, R.id.widget_node_name_1,
                R.id.widget_node_host_1, R.id.widget_node_spark_1, R.id.widget_node_metric_1, R.id.widget_node_sub_1
            ),
            RowIds(
                R.id.widget_node_row_2, R.id.widget_node_dot_2, R.id.widget_node_name_2,
                R.id.widget_node_host_2, R.id.widget_node_spark_2, R.id.widget_node_metric_2, R.id.widget_node_sub_2
            ),
            RowIds(
                R.id.widget_node_row_3, R.id.widget_node_dot_3, R.id.widget_node_name_3,
                R.id.widget_node_host_3, R.id.widget_node_spark_3, R.id.widget_node_metric_3, R.id.widget_node_sub_3
            )
        )

        internal fun renderAll(context: Context, isRefreshing: Boolean) {
            val pair = WidgetCoordinator.getWidgetIds(context, PocketNocPinnedWidgetProvider::class.java) ?: return
            val (manager, ids) = pair
            if (ids.isEmpty()) return
            val snapshot = WidgetCoordinator.loadSnapshot(context, isRefreshing)
            ids.forEach { widgetId ->
                updateWidget(context, manager, widgetId, snapshot)
            }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            snapshot: WidgetSnapshot
        ) {
            val isLight = snapshot.isLight
            val views = RemoteViews(context.packageName, R.layout.widget_pocket_noc_pinned)

            WidgetCoordinator.bindCommonChrome(
                context = context,
                views = views,
                snapshot = snapshot,
                widgetId = widgetId,
                receiverClass = PocketNocPinnedWidgetProvider::class.java,
                requestSeed = 20000
            )

            val prioritized = snapshot.endpoints
                .filterNot { it.isPaused }
                .sortedWith(
                    compareByDescending<com.pocketnoc.model.Endpoint> { it.isPinned }
                        .thenByDescending { it.status == ServiceStatus.DOWN }
                        .thenByDescending { it.latencyMs ?: -1L }
                )
                .take(3)

            if (prioritized.isEmpty()) {
                views.setViewVisibility(R.id.widget_pinned_empty, View.VISIBLE)
                views.setTextViewText(R.id.widget_pinned_empty, snapshot.localizedCtx.getString(R.string.widget_empty_nodes))
                rows.forEach { views.setViewVisibility(it.row, View.GONE) }
            } else {
                views.setViewVisibility(R.id.widget_pinned_empty, View.GONE)
                rows.forEachIndexed { idx, rowIds ->
                    val ep = prioritized.getOrNull(idx)
                    if (ep == null) {
                        views.setViewVisibility(rowIds.row, View.GONE)
                    } else {
                        views.setViewVisibility(rowIds.row, View.VISIBLE)
                        val sev = evaluateSeverity(ep.status, ep.latencyMs, snapshot.thresholds)
                        val rowBg = when {
                            ep.status == ServiceStatus.DOWN || sev == HealthSeverity.CRITICAL ->
                                if (isLight) R.drawable.widget_row_red_light else R.drawable.widget_row_red
                            sev == HealthSeverity.WARNING ->
                                if (isLight) R.drawable.widget_row_amber_light else R.drawable.widget_row_amber
                            ep.status == ServiceStatus.UP ->
                                if (isLight) R.drawable.widget_row_green_light else R.drawable.widget_row_green
                            else ->
                                if (isLight) R.drawable.widget_row_neutral_light else R.drawable.widget_row_neutral
                        }
                        val dotRes = when {
                            ep.status == ServiceStatus.DOWN || sev == HealthSeverity.CRITICAL -> R.drawable.widget_dot_red
                            sev == HealthSeverity.WARNING -> R.drawable.widget_dot_amber
                            ep.status == ServiceStatus.UP -> R.drawable.widget_dot_green
                            else -> R.drawable.widget_dot_gray
                        }
                        val metricColor = when {
                            ep.status == ServiceStatus.DOWN || sev == HealthSeverity.CRITICAL ->
                                if (isLight) 0xFFDC2626.toInt() else 0xFFEF4444.toInt()
                            sev == HealthSeverity.WARNING ->
                                if (isLight) 0xFFD97706.toInt() else 0xFFF59E0B.toInt()
                            ep.status == ServiceStatus.UP ->
                                if (isLight) 0xFF15803D.toInt() else 0xFF22C55E.toInt()
                            else -> 0xFF64748B.toInt()
                        }

                        val measured = ep.history.filter { it.status == ServiceStatus.UP || it.status == ServiceStatus.DOWN }
                        val uptimeStr = if (measured.isNotEmpty()) {
                            val pct = (measured.count { it.status == ServiceStatus.UP } * 100.0) / measured.size
                            String.format(Locale.US, "%.0f%%", pct)
                        } else {
                            "--%"
                        }
                        val metricText = if (ep.status == ServiceStatus.DOWN) {
                            snapshot.localizedCtx.getString(R.string.widget_offline_label)
                        } else {
                            "${ep.latencyMs?.let { "${it}ms" } ?: "--"} | $uptimeStr"
                        }
                        val tagSuffix = if (ep.isPinned) " • ${snapshot.localizedCtx.getString(R.string.widget_pinned_badge)}" else ""

                        views.setInt(rowIds.row, "setBackgroundResource", rowBg)
                        views.setImageViewResource(rowIds.dot, dotRes)
                        views.setTextViewText(rowIds.name, ep.name)
                        views.setTextColor(rowIds.name, if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt())
                        views.setTextViewText(rowIds.host, "${ep.host}:${ep.port}$tagSuffix")
                        views.setTextColor(rowIds.host, if (isLight) 0xFF475569.toInt() else 0xFF94A3B8.toInt())
                        views.setTextViewText(rowIds.metric, metricText)
                        views.setTextColor(rowIds.metric, metricColor)
                        views.setTextViewText(rowIds.sub, ep.lastChecked)
                        views.setTextColor(rowIds.sub, if (isLight) 0xFF64748B.toInt() else 0xFF64748B.toInt())

                        val sparkBmp = WidgetCoordinator.renderSparklineBitmap(ep, snapshot.thresholds, isLight)
                        views.setImageViewBitmap(rowIds.spark, sparkBmp)
                    }
                }
            }

            manager.updateAppWidget(widgetId, views)
        }
    }
}
