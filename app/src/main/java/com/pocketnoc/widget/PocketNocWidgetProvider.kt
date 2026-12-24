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

class PocketNocWidgetProvider : AppWidgetProvider() {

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
            ACTION_REFRESH -> {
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

            ACTION_NEXT_PROFILE -> {
                WidgetCoordinator.switchToNextProfile(context.applicationContext)
                WidgetCoordinator.updateAllWidgets(context.applicationContext, isRefreshing = false)
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = WidgetCoordinator.ACTION_REFRESH
        const val ACTION_NEXT_PROFILE = WidgetCoordinator.ACTION_NEXT_PROFILE

        fun updateAllWidgets(context: Context, isRefreshing: Boolean = false) {
            WidgetCoordinator.updateAllWidgets(context, isRefreshing)
        }

        internal fun renderAll(context: Context, isRefreshing: Boolean) {
            val pair = WidgetCoordinator.getWidgetIds(context, PocketNocWidgetProvider::class.java) ?: return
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
            val views = RemoteViews(context.packageName, R.layout.widget_pocket_noc)

            WidgetCoordinator.bindCommonChrome(
                context = context,
                views = views,
                snapshot = snapshot,
                widgetId = widgetId,
                receiverClass = PocketNocWidgetProvider::class.java,
                requestSeed = 0
            )

            views.setInt(
                R.id.widget_up_pill,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_pill_green_light else R.drawable.widget_pill_green
            )
            views.setInt(
                R.id.widget_down_pill,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_pill_red_light else R.drawable.widget_pill_red
            )
            views.setInt(
                R.id.widget_latency_pill,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_pill_blue_light else R.drawable.widget_pill_purple
            )

            views.setTextViewText(R.id.widget_up_value, snapshot.upCount.toString())
            views.setTextColor(R.id.widget_up_value, if (isLight) 0xFF15803D.toInt() else 0xFF22C55E.toInt())
            views.setTextViewText(R.id.widget_up_label, snapshot.localizedCtx.getString(R.string.status_active))
            views.setTextColor(R.id.widget_up_label, if (isLight) 0xFF166534.toInt() else 0xFFCBD5E1.toInt())

            views.setTextViewText(R.id.widget_down_value, snapshot.downCount.toString())
            views.setTextColor(R.id.widget_down_value, if (isLight) 0xFFDC2626.toInt() else 0xFFEF4444.toInt())
            views.setTextViewText(
                R.id.widget_down_label,
                snapshot.localizedCtx.getString(if (snapshot.downCount == 1) R.string.status_down else R.string.status_downs)
            )
            views.setTextColor(R.id.widget_down_label, if (isLight) 0xFF991B1B.toInt() else 0xFFCBD5E1.toInt())

            views.setTextViewText(R.id.widget_latency_value, snapshot.avgLatencyText)
            views.setTextColor(R.id.widget_latency_value, if (isLight) 0xFF0284C7.toInt() else 0xFF38BDF8.toInt())
            views.setTextViewText(R.id.widget_latency_label, snapshot.localizedCtx.getString(R.string.status_latency))
            views.setTextColor(R.id.widget_latency_label, if (isLight) 0xFF075985.toInt() else 0xFFCBD5E1.toInt())

            manager.updateAppWidget(widgetId, views)
        }
    }
}
