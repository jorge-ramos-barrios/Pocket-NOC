package com.pocketnoc.worker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pocketnoc.MainActivity
import com.pocketnoc.R
import com.pocketnoc.ui.wrapLanguageContext
import org.json.JSONArray
import org.json.JSONObject

data class AckRecord(
    val alertId: String,
    val ackedAtMs: Long,
    val operator: String
)

data class PendingCriticalAlert(
    val alertId: String,
    val nodeKey: String,
    val notifId: Int,
    val title: String,
    val body: String,
    val createdAtMs: Long,
    val lastRemindedAtMs: Long
)

object AckStore {
    private const val PREFS = "pocket_noc_ack"
    private const val META_PREFS = "pocket_noc_ack_meta"
    private const val PENDING_PREFS = "pocket_noc_critical_pending"
    private const val KEY_PENDING = "items"

    fun markAck(context: Context, alertId: String, operator: String = "Local") {
        val now = System.currentTimeMillis()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(alertId, now)
            .apply()
        context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(alertId, "$now|$operator")
            .apply()
        resolvePendingByAlertId(context, alertId)
    }

    fun getAllAcked(context: Context): Map<String, Long> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.all.mapNotNull { (k, v) ->
            (v as? Long)?.let { k to it }
        }.toMap()
    }

    fun getAckRecord(context: Context, alertId: String): AckRecord? {
        val raw = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
            .getString(alertId, null)
        if (raw != null) {
            val parts = raw.split("|", limit = 2)
            val ts = parts.getOrNull(0)?.toLongOrNull() ?: return null
            val op = parts.getOrNull(1)?.ifBlank { "Local" } ?: "Local"
            return AckRecord(alertId, ts, op)
        }
        val legacyTs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(alertId, -1L)
        return if (legacyTs > 0L) AckRecord(alertId, legacyTs, "Local") else null
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    @Synchronized
    fun registerPendingCritical(
        context: Context,
        alertId: String,
        nodeKey: String,
        notifId: Int,
        title: String,
        body: String
    ) {
        val now = System.currentTimeMillis()
        val current = loadPendingCritical(context)
            .filterNot { it.nodeKey == nodeKey || it.alertId == alertId }
            .toMutableList()
        current.add(
            PendingCriticalAlert(
                alertId = alertId,
                nodeKey = nodeKey,
                notifId = notifId,
                title = title,
                body = body,
                createdAtMs = now,
                lastRemindedAtMs = now
            )
        )
        savePendingCritical(context, current.takeLast(30))
    }

    @Synchronized
    fun resolvePendingByAlertId(context: Context, alertId: String) {
        val remaining = loadPendingCritical(context).filterNot { it.alertId == alertId }
        savePendingCritical(context, remaining)
    }

    @Synchronized
    fun resolvePendingByNodeKey(context: Context, nodeKey: String) {
        val existing = loadPendingCritical(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        existing.filter { it.nodeKey == nodeKey }.forEach { nm?.cancel(it.notifId) }
        savePendingCritical(context, existing.filterNot { it.nodeKey == nodeKey })
    }

    @Synchronized
    fun loadPendingCritical(context: Context): List<PendingCriticalAlert> {
        val raw = context.getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PENDING, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        PendingCriticalAlert(
                            alertId = o.optString("alertId", ""),
                            nodeKey = o.optString("nodeKey", ""),
                            notifId = o.optInt("notifId", 0),
                            title = o.optString("title", ""),
                            body = o.optString("body", ""),
                            createdAtMs = o.optLong("createdAtMs", 0L),
                            lastRemindedAtMs = o.optLong("lastRemindedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun updateLastReminded(context: Context, alertId: String, tsMs: Long) {
        val updated = loadPendingCritical(context).map {
            if (it.alertId == alertId) it.copy(lastRemindedAtMs = tsMs) else it
        }
        savePendingCritical(context, updated)
    }

    @Synchronized
    private fun savePendingCritical(context: Context, items: List<PendingCriticalAlert>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("alertId", item.alertId)
                    put("nodeKey", item.nodeKey)
                    put("notifId", item.notifId)
                    put("title", item.title)
                    put("body", item.body)
                    put("createdAtMs", item.createdAtMs)
                    put("lastRemindedAtMs", item.lastRemindedAtMs)
                }
            )
        }
        context.getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING, arr.toString())
            .apply()
    }
}

object Notifier {
    private const val CHANNEL_ID = "pocket_noc_alerts"
    private const val CRITICAL_CHANNEL_ID = "pocket_noc_critical_alerts_v2"
    private const val REPEAT_INTERVAL_MS = 2L * 60L * 1000L
    private const val MAX_REMIND_AGE_MS = 2L * 60L * 60L * 1000L

    fun show(
        context: Context,
        id: Int,
        title: String,
        body: String,
        alertId: String? = null,
        critical: Boolean = false
    ) {
        if (!hasNotificationPermission(context)) return

        runCatching {
            val localizedCtx = wrapLanguageContext(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            ensureChannels(localizedCtx, nm)

            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openIntent = Intent(context, MainActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPending = PendingIntent.getActivity(context, id, openIntent, pendingFlags)

            val targetChannel = if (critical) CRITICAL_CHANNEL_ID else CHANNEL_ID
            val builder = NotificationCompat.Builder(context, targetChannel)
                .setSmallIcon(R.drawable.ic_stat_pocket_noc)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(if (critical) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
                .setCategory(if (critical) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(openPending)
                .setAutoCancel(true)

            if (alertId != null) {
                val ackIntent = Intent(context, AckReceiver::class.java).apply {
                    putExtra(AckReceiver.EXTRA_ALERT_ID, alertId)
                    putExtra(AckReceiver.EXTRA_NOTIF_ID, id)
                }
                val ackPending = PendingIntent.getBroadcast(
                    context,
                    id xor 0x5A5A,
                    ackIntent,
                    pendingFlags
                )
                builder.addAction(
                    0,
                    localizedCtx.getString(R.string.notif_action_ack),
                    ackPending
                )
            }

            val notification = builder.build()
            if (critical) {
                notification.flags = notification.flags or Notification.FLAG_INSISTENT
            }
            nm.notify(id, notification)
        }
    }

    fun remindPendingCriticalAlerts(context: Context) {
        val now = System.currentTimeMillis()
        val localizedCtx = wrapLanguageContext(context)
        val pending = AckStore.loadPendingCritical(context)
        pending.forEach { item ->
            if (now - item.createdAtMs > MAX_REMIND_AGE_MS) {
                AckStore.resolvePendingByAlertId(context, item.alertId)
            } else if (now - item.lastRemindedAtMs >= REPEAT_INTERVAL_MS) {
                show(
                    context = context,
                    id = item.notifId,
                    title = localizedCtx.getString(R.string.notif_critical_repeat_prefix, item.title),
                    body = item.body,
                    alertId = item.alertId,
                    critical = true
                )
                AckStore.updateLastReminded(context, item.alertId, now)
            }
        }
    }

    fun showGuardStoppedWarning(context: Context) {
        val localizedCtx = wrapLanguageContext(context)
        show(
            context = context,
            id = 9002,
            title = localizedCtx.getString(R.string.guard_stopped_title),
            body = localizedCtx.getString(R.string.guard_stopped_body),
            critical = false
        )
    }

    fun showGuardBootResumeNotice(context: Context) {
        val localizedCtx = wrapLanguageContext(context)
        show(
            context = context,
            id = 9003,
            title = localizedCtx.getString(R.string.guard_boot_resume_title),
            body = localizedCtx.getString(R.string.guard_boot_resume_body),
            critical = false
        )
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannels(localizedCtx: Context, nm: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                localizedCtx.getString(R.string.notif_bg_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
        )
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val criticalChannel = NotificationChannel(
            CRITICAL_CHANNEL_ID,
            localizedCtx.getString(R.string.notif_critical_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(alarmUri, audioAttrs)
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 500L, 250L, 500L, 250L, 700L)
            setBypassDnd(true)
        }
        nm.createNotificationChannel(criticalChannel)
    }
}

class AckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alertId = intent.getStringExtra(EXTRA_ALERT_ID) ?: return
        AckStore.markAck(context, alertId)
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(notifId)
    }

    companion object {
        const val EXTRA_ALERT_ID = "alertId"
        const val EXTRA_NOTIF_ID = "notifId"
    }
}
