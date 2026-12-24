package com.pocketnoc.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.pocketnoc.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PocketNocChartWidgetProvider : AppWidgetProvider() {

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
        internal fun renderAll(context: Context, isRefreshing: Boolean) {
            val pair = WidgetCoordinator.getWidgetIds(context, PocketNocChartWidgetProvider::class.java) ?: return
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
            val views = RemoteViews(context.packageName, R.layout.widget_pocket_noc_chart)
            val subtitle = "${snapshot.localizedCtx.getString(R.string.widget_live_latency_subtitle)} • ${snapshot.profileLabel}"

            WidgetCoordinator.bindCommonChrome(
                context = context,
                views = views,
                snapshot = snapshot,
                widgetId = widgetId,
                receiverClass = PocketNocChartWidgetProvider::class.java,
                requestSeed = 30000,
                customSubtitle = subtitle
            )

            val chartBmp = WidgetCoordinator.renderLatencyChartBitmap(context, snapshot)
            views.setImageViewBitmap(R.id.widget_chart_image, chartBmp)

            val boxBg = if (isLight) R.drawable.widget_stat_box_light else R.drawable.widget_stat_box_dark
            val labelColor = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()

            views.setInt(R.id.widget_stat_avg_box, "setBackgroundResource", boxBg)
            views.setInt(R.id.widget_stat_mttr_box, "setBackgroundResource", boxBg)
            views.setInt(R.id.widget_stat_uptime_box, "setBackgroundResource", boxBg)

            views.setTextViewText(R.id.widget_stat_avg_label, snapshot.localizedCtx.getString(R.string.widget_metric_avg))
            views.setTextColor(R.id.widget_stat_avg_label, labelColor)
            views.setTextViewText(R.id.widget_stat_avg_value, snapshot.ops.formattedAvgLatency)
            views.setTextColor(R.id.widget_stat_avg_value, if (isLight) 0xFF0284C7.toInt() else 0xFF38BDF8.toInt())

            views.setTextViewText(R.id.widget_stat_mttr_label, snapshot.localizedCtx.getString(R.string.widget_metric_mttr))
            views.setTextColor(R.id.widget_stat_mttr_label, labelColor)
            views.setTextViewText(R.id.widget_stat_mttr_value, snapshot.ops.formattedMttr)
            views.setTextColor(R.id.widget_stat_mttr_value, if (isLight) 0xFF6D28D9.toInt() else 0xFFA78BFA.toInt())

            views.setTextViewText(R.id.widget_stat_uptime_label, snapshot.localizedCtx.getString(R.string.widget_metric_uptime))
            views.setTextColor(R.id.widget_stat_uptime_label, labelColor)
            views.setTextViewText(R.id.widget_stat_uptime_value, snapshot.ops.formattedAvailability)
            views.setTextColor(R.id.widget_stat_uptime_value, if (isLight) 0xFF15803D.toInt() else 0xFF22C55E.toInt())

            manager.updateAppWidget(widgetId, views)
        }
    }
}
