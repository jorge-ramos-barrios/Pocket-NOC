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

class PocketNocCompactWidgetProvider : AppWidgetProvider() {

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
            val pair = WidgetCoordinator.getWidgetIds(context, PocketNocCompactWidgetProvider::class.java) ?: return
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
            val views = RemoteViews(context.packageName, R.layout.widget_pocket_noc_compact)

            WidgetCoordinator.bindCommonChrome(
                context = context,
                views = views,
                snapshot = snapshot,
                widgetId = widgetId,
                receiverClass = PocketNocCompactWidgetProvider::class.java,
                requestSeed = 10000
            )

            val availPct = snapshot.ops.availabilityPct
            val availColor = when {
                availPct == null -> if (isLight) 0xFF475569.toInt() else 0xFF94A3B8.toInt()
                availPct >= 99.0 -> if (isLight) 0xFF15803D.toInt() else 0xFF22C55E.toInt()
                availPct >= 95.0 -> if (isLight) 0xFFD97706.toInt() else 0xFFF59E0B.toInt()
                else -> if (isLight) 0xFFDC2626.toInt() else 0xFFEF4444.toInt()
            }
            val availDisplay = if (availPct != null) {
                "${snapshot.ops.formattedAvailability} ${snapshot.localizedCtx.getString(R.string.widget_up_suffix)}"
            } else {
                "--%"
            }

            views.setTextViewText(R.id.widget_avail_label, snapshot.localizedCtx.getString(R.string.widget_availability_label))
            views.setTextColor(R.id.widget_avail_label, if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt())
            views.setTextViewText(R.id.widget_avail_value, availDisplay)
            views.setTextColor(R.id.widget_avail_value, availColor)

            views.setInt(
                R.id.widget_chip_up,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_chip_green_light else R.drawable.widget_chip_green
            )
            views.setInt(
                R.id.widget_chip_down,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_chip_red_light else R.drawable.widget_chip_red
            )
            views.setInt(
                R.id.widget_chip_lat,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_chip_blue_light else R.drawable.widget_chip_blue
            )

            views.setTextViewText(R.id.widget_chip_up, "● ${snapshot.upCount} UP")
            views.setTextColor(R.id.widget_chip_up, if (isLight) 0xFF15803D.toInt() else 0xFF22C55E.toInt())

            views.setTextViewText(R.id.widget_chip_down, "● ${snapshot.downCount} DN")
            views.setTextColor(R.id.widget_chip_down, if (isLight) 0xFFDC2626.toInt() else 0xFFEF4444.toInt())

            views.setTextViewText(R.id.widget_chip_lat, snapshot.avgLatencyText)
            views.setTextColor(R.id.widget_chip_lat, if (isLight) 0xFF0284C7.toInt() else 0xFF38BDF8.toInt())

            manager.updateAppWidget(widgetId, views)
        }
    }
}
