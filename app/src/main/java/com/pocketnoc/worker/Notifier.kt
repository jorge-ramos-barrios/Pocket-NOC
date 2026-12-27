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
import com.pocketnoc.data.NocStorage
import com.pocketnoc.model.isWithinQuietHours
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
    val lastRemindedAtMs: Long,
    val isPinned: Boolean = false,
    val notifiedAtMs: Long = 0L
)

object AckStore {
    private const val PREFS = "pocket_noc_ack"
    private const val META_PREFS = "pocket_noc_ack_meta"
    private const val PENDING_PREFS = "pocket_noc_critical_pending"
    private const val KEY_PENDING = "items"

    fun resolveOperatorName(context: Context, explicitOperator: String? = null): String {
        val explicit = explicitOperator?.trim().orEmpty()
        if (explicit.isNotEmpty()) return explicit
        val saved = runCatching {
            NocStorage(context.applicationContext).loadSettings().operatorName.trim()
        }.getOrDefault("")
        if (saved.isNotEmpty()) return saved
        return wrapLanguageContext(context.applicationContext).getString(R.string.ack_default_operator)
    }

    fun markAck(context: Context, alertId: String, operator: String? = null) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val resolvedOperator = resolveOperatorName(appCtx, operator)
        appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(alertId, now)
            .apply()
        appCtx.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(alertId, "$now|$resolvedOperator")
            .apply()
        resolvePendingByAlertId(appCtx, alertId)
        EscalationManager.cancelByAlertId(appCtx, alertId)
    }

    fun getAllAckRecords(context: Context): Map<String, AckRecord> {
        val appCtx = context.applicationContext
        val ids = getAllAcked(appCtx).keys
        return ids.mapNotNull { id -> getAckRecord(appCtx, id)?.let { id to it } }.toMap()
    }

    fun getAllAcked(context: Context): Map<String, Long> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.all.mapNotNull { (k, v) ->
            (v as? Long)?.let { k to it }
        }.toMap()
    }

    fun getAckRecord(context: Context, alertId: String): AckRecord? {
        val appCtx = context.applicationContext
        val fallbackOp = wrapLanguageContext(appCtx).getString(R.string.ack_default_operator)
        val raw = appCtx.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
            .getString(alertId, null)
        if (raw != null) {
            val parts = raw.split("|", limit = 2)
            val ts = parts.getOrNull(0)?.toLongOrNull() ?: return null
            val op = parts.getOrNull(1)?.trim().orEmpty().ifEmpty { fallbackOp }
            return AckRecord(alertId, ts, op)
        }
        val legacyTs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(alertId, -1L)
        return if (legacyTs > 0L) AckRecord(alertId, legacyTs, fallbackOp) else null
    }

    fun clearAll(context: Context) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        appCtx.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        appCtx.getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        EscalationManager.clearAll(appCtx)
    }

    @Synchronized
    fun registerPendingCritical(
        context: Context,
        alertId: String,
        nodeKey: String,
        notifId: Int,
        title: String,
        body: String,
        isPinned: Boolean = false,
        notifiedAtMs: Long = 0L
    ) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val current = loadPendingCritical(appCtx)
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
                lastRemindedAtMs = notifiedAtMs,
                isPinned = isPinned,
                notifiedAtMs = notifiedAtMs
            )
        )
        savePendingCritical(appCtx, current.takeLast(30))
    }

    @Synchronized
    fun resolvePendingByAlertId(context: Context, alertId: String) {
        val appCtx = context.applicationContext
        val remaining = loadPendingCritical(appCtx).filterNot { it.alertId == alertId }
        savePendingCritical(appCtx, remaining)
    }

    @Synchronized
    fun resolvePendingByNodeKey(context: Context, nodeKey: String) {
        val appCtx = context.applicationContext
        val existing = loadPendingCritical(appCtx)
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        existing.filter { it.nodeKey == nodeKey }.forEach { nm?.cancel(it.notifId) }
        savePendingCritical(appCtx, existing.filterNot { it.nodeKey == nodeKey })
        EscalationManager.cancelByEndpointId(appCtx, nodeKey)
    }

    @Synchronized
    fun prunePendingForActiveNodes(context: Context, activeNodeIds: Set<String>) {
        val appCtx = context.applicationContext
        val existing = loadPendingCritical(appCtx)
        val stale = existing.filter { it.nodeKey !in activeNodeIds }
        if (stale.isEmpty()) return
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        stale.forEach { item ->
            nm?.cancel(item.notifId)
            nm?.cancel(item.nodeKey.hashCode())
            nm?.cancel("ssl_${item.nodeKey}".hashCode())
            nm?.cancel("lat_${item.nodeKey}".hashCode())
        }
        savePendingCritical(appCtx, existing.filter { it.nodeKey in activeNodeIds })
    }

    @Synchronized
    fun loadPendingCritical(context: Context): List<PendingCriticalAlert> {
        val raw = context.applicationContext.getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PENDING, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val created = o.optLong("createdAtMs", 0L)
                    val notifiedAt = if (o.has("notifiedAtMs")) o.optLong("notifiedAtMs", 0L) else created
                    add(
                        PendingCriticalAlert(
                            alertId = o.optString("alertId", ""),
                            nodeKey = o.optString("nodeKey", ""),
                            notifId = o.optInt("notifId", 0),
                            title = o.optString("title", ""),
                            body = o.optString("body", ""),
                            createdAtMs = created,
                            lastRemindedAtMs = o.optLong("lastRemindedAtMs", notifiedAt),
                            isPinned = o.optBoolean("isPinned", false),
                            notifiedAtMs = notifiedAt
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun markPendingNotified(context: Context, alertId: String, tsMs: Long) {
        val appCtx = context.applicationContext
        val updated = loadPendingCritical(appCtx).map {
            if (it.alertId == alertId) {
                it.copy(notifiedAtMs = tsMs, lastRemindedAtMs = tsMs)
            } else {
                it
            }
        }
        savePendingCritical(appCtx, updated)
    }

    @Synchronized
    fun updateLastReminded(context: Context, alertId: String, tsMs: Long) {
        val appCtx = context.applicationContext
        val updated = loadPendingCritical(appCtx).map {
            if (it.alertId == alertId) it.copy(lastRemindedAtMs = tsMs) else it
        }
        savePendingCritical(appCtx, updated)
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
                    put("isPinned", item.isPinned)
                    put("notifiedAtMs", item.notifiedAtMs)
                }
            )
        }
        context.applicationContext.getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING, arr.toString())
            .apply()
    }
}

object Notifier {
    private const val CHANNEL_ID = "pocket_noc_alerts"
    private const val LEGACY_CRITICAL_CHANNEL_ID = "pocket_noc_critical_alerts_v2"
    private const val CRITICAL_CHANNEL_ID = "pocket_noc_critical_alerts_v3"
    private const val CRITICAL_DND_CHANNEL_ID = "pocket_noc_critical_alerts_dnd_v3"
    private const val REPEAT_INTERVAL_MS = 2L * 60L * 1000L
    private const val MAX_REMIND_AGE_MS = 2L * 60L * 60L * 1000L

    fun isDndAccessGranted(context: Context): Boolean {
        val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        return nm?.isNotificationPolicyAccessGranted == true
    }

    fun isSuppressedByQuietHours(context: Context, isPinned: Boolean = false): Boolean {
        val settings = runCatching {
            NocStorage(context.applicationContext).loadSettings()
        }.getOrNull() ?: return false
        if (!isWithinQuietHours(settings)) return false
        return !(settings.quietAllowPinned && isPinned)
    }

    fun syncCriticalChannel(context: Context) {
        runCatching {
            val appCtx = context.applicationContext
            val localizedCtx = wrapLanguageContext(appCtx)
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            ensureChannels(appCtx, localizedCtx, nm)
        }
    }

    fun show(
        context: Context,
        id: Int,
        title: String,
        body: String,
        alertId: String? = null,
        critical: Boolean = false,
        isPinned: Boolean = false,
        bypassQuietHours: Boolean = false
    ): Boolean {
        val appCtx = context.applicationContext
        if (!bypassQuietHours && isSuppressedByQuietHours(appCtx, isPinned)) return false
        if (!hasNotificationPermission(appCtx)) return false

        return runCatching {
            val localizedCtx = wrapLanguageContext(appCtx)
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val targetCriticalChannel = ensureChannels(appCtx, localizedCtx, nm)

            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openIntent = Intent(appCtx, MainActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPending = PendingIntent.getActivity(appCtx, id, openIntent, pendingFlags)

            val targetChannel = if (critical) targetCriticalChannel else CHANNEL_ID
            val builder = NotificationCompat.Builder(appCtx, targetChannel)
                .setSmallIcon(R.drawable.ic_stat_pocket_noc)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(if (critical) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
                .setCategory(if (critical) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(openPending)
                .setAutoCancel(true)

            if (alertId != null) {
                val ackIntent = Intent(appCtx, AckReceiver::class.java).apply {
                    putExtra(AckReceiver.EXTRA_ALERT_ID, alertId)
                    putExtra(AckReceiver.EXTRA_NOTIF_ID, id)
                }
                val ackPending = PendingIntent.getBroadcast(
                    appCtx,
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
            true
        }.getOrDefault(false)
    }

    fun remindPendingCriticalAlerts(context: Context) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val localizedCtx = wrapLanguageContext(appCtx)
        val pending = AckStore.loadPendingCritical(appCtx)
        pending.forEach { item ->
            if (isSuppressedByQuietHours(appCtx, item.isPinned)) {
                if (item.notifiedAtMs > 0L && now - item.notifiedAtMs > MAX_REMIND_AGE_MS) {
                    AckStore.resolvePendingByAlertId(appCtx, item.alertId)
                }
                return@forEach
            }

            if (item.notifiedAtMs == 0L) {
                val shown = show(
                    context = appCtx,
                    id = item.notifId,
                    title = item.title,
                    body = item.body,
                    alertId = item.alertId,
                    critical = true,
                    isPinned = item.isPinned
                )
                if (shown) {
                    AckStore.markPendingNotified(appCtx, item.alertId, now)
                }
            } else if (now - item.notifiedAtMs > MAX_REMIND_AGE_MS) {
                AckStore.resolvePendingByAlertId(appCtx, item.alertId)
            } else if (now - item.lastRemindedAtMs >= REPEAT_INTERVAL_MS) {
                val shown = show(
                    context = appCtx,
                    id = item.notifId,
                    title = localizedCtx.getString(R.string.notif_critical_repeat_prefix, item.title),
                    body = item.body,
                    alertId = item.alertId,
                    critical = true,
                    isPinned = item.isPinned
                )
                if (shown) {
                    AckStore.updateLastReminded(appCtx, item.alertId, now)
                }
            }
        }
    }

    fun cancelNodeNotifications(context: Context, endpointId: String) {
        val appCtx = context.applicationContext
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(endpointId.hashCode())
            nm?.cancel("ssl_$endpointId".hashCode())
            nm?.cancel("lat_$endpointId".hashCode())
        }
        AckStore.resolvePendingByNodeKey(appCtx, endpointId)
        EscalationManager.cancelByEndpointId(appCtx, endpointId)
    }

    fun cancelNodesNotifications(context: Context, endpointIds: Collection<String>) {
        endpointIds.forEach { cancelNodeNotifications(context, it) }
    }

    fun showGuardStoppedWarning(context: Context): Boolean {
        val localizedCtx = wrapLanguageContext(context.applicationContext)
        return show(
            context = context,
            id = 9002,
            title = localizedCtx.getString(R.string.guard_stopped_title),
            body = localizedCtx.getString(R.string.guard_stopped_body),
            critical = false,
            isPinned = false,
            bypassQuietHours = true
        )
    }

    fun showGuardBootResumeNotice(context: Context): Boolean {
        val localizedCtx = wrapLanguageContext(context.applicationContext)
        return show(
            context = context,
            id = 9003,
            title = localizedCtx.getString(R.string.guard_boot_resume_title),
            body = localizedCtx.getString(R.string.guard_boot_resume_body),
            critical = false,
            isPinned = false
        )
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannels(
        appCtx: Context,
        localizedCtx: Context,
        nm: NotificationManager
    ): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return CRITICAL_CHANNEL_ID

        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                localizedCtx.getString(R.string.notif_bg_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
        )

        runCatching { nm.deleteNotificationChannel(LEGACY_CRITICAL_CHANNEL_ID) }

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val dndGranted = isDndAccessGranted(appCtx)
        val activeCriticalId = if (dndGranted) CRITICAL_DND_CHANNEL_ID else CRITICAL_CHANNEL_ID
        val channelName = localizedCtx.getString(
            if (dndGranted) R.string.notif_critical_channel_dnd_name
            else R.string.notif_critical_channel_name
        )

        val criticalChannel = NotificationChannel(
            activeCriticalId,
            channelName,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(alarmUri, audioAttrs)
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 500L, 250L, 500L, 250L, 700L)
            setBypassDnd(true)
        }
        nm.createNotificationChannel(criticalChannel)
        return activeCriticalId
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
