package com.pocketnoc.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pocketnoc.MainActivity
import com.pocketnoc.R
import com.pocketnoc.ui.wrapLanguageContext

object AckStore {
    private const val PREFS = "pocket_noc_ack"

    fun markAck(context: Context, alertId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(alertId, System.currentTimeMillis())
            .apply()
    }

    fun getAllAcked(context: Context): Map<String, Long> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.all.mapNotNull { (k, v) ->
            (v as? Long)?.let { k to it }
        }.toMap()
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}

object Notifier {
    private const val CHANNEL_ID = "pocket_noc_alerts"

    fun show(
        context: Context,
        id: Int,
        title: String,
        body: String,
        alertId: String? = null
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        runCatching {
            val localizedCtx = wrapLanguageContext(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    localizedCtx.getString(R.string.notif_bg_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                )
                nm.createNotificationChannel(channel)
            }

            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openIntent = Intent(context, MainActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPending = PendingIntent.getActivity(context, id, openIntent, pendingFlags)

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_pocket_noc)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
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

            nm.notify(id, builder.build())
        }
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
