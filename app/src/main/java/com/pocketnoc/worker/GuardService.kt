package com.pocketnoc.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pocketnoc.MainActivity
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
import com.pocketnoc.network.ConnectivityOutageStore
import com.pocketnoc.network.WebhookQueue
import com.pocketnoc.ui.wrapLanguageContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object GuardHeartbeatStore {
    private const val PREFS = "pocket_noc_guard_heartbeat"
    private const val KEY_LAST_HB = "last_heartbeat_ms"
    private const val KEY_STOPPED_NOTIFIED = "stopped_notified"

    fun recordHeartbeat(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_HB, System.currentTimeMillis())
            .putBoolean(KEY_STOPPED_NOTIFIED, false)
            .apply()
    }

    fun getLastHeartbeatMs(context: Context): Long {
        return context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_HB, 0L)
    }

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun wasStoppedNotified(context: Context): Boolean {
        return context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_STOPPED_NOTIFIED, false)
    }

    fun setStoppedNotified(context: Context, notified: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_STOPPED_NOTIFIED, notified)
            .apply()
    }
}

class GuardService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private fun renewWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val lock = wakeLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pocketnoc:guard").apply {
                setReferenceCounted(false)
                wakeLock = this
            }
            lock.acquire(12L * 60L * 60L * 1000L)
        }
    }

    private fun registerConnectivityWatcher() {
        if (networkCallback != null) return
        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (ConnectivityOutageStore.isOutageActive(applicationContext)) {
                        scope.launch {
                            delay(1500L)
                            runCatching {
                                renewWakeLock()
                                MonitorEngine.runOnce(applicationContext)
                                WebhookQueue.flushQueue(applicationContext)
                            }
                        }
                    }
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        explicitStop = false
        renewWakeLock()
        registerConnectivityWatcher()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        renewWakeLock()
        registerConnectivityWatcher()
        GuardHeartbeatStore.recordHeartbeat(applicationContext)
        GuardWatchdogWorker.schedule(applicationContext, enabled = true)

        val localizedCtx = wrapLanguageContext(applicationContext)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                GUARD_CHANNEL_ID,
                localizedCtx.getString(R.string.guard_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            9001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, GUARD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pocket_noc)
            .setContentTitle(localizedCtx.getString(R.string.guard_notif_title))
            .setContentText(localizedCtx.getString(R.string.guard_notif_body))
            .setContentIntent(openPending)
            .setSilent(true)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                GUARD_NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(GUARD_NOTIF_ID, notification)
        }

        if (job == null) {
            job = scope.launch {
                while (isActive) {
                    renewWakeLock()
                    GuardHeartbeatStore.recordHeartbeat(applicationContext)
                    try {
                        MonitorEngine.runOnce(applicationContext)
                        WebhookQueue.flushQueue(applicationContext)
                        Notifier.remindPendingCriticalAlerts(applicationContext)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("GuardService", "Ciclo de guardia falló", e)
                    }
                    GuardHeartbeatStore.recordHeartbeat(applicationContext)
                    val settings = NocStorage(applicationContext).loadSettings()
                    delay(settings.continuousIntervalSeconds.coerceAtLeast(30) * 1000L)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        runCatching {
            networkCallback?.let { cb ->
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            }
        }
        networkCallback = null
        scope.cancel()
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        val wasExplicit = explicitStop
        explicitStop = false
        if (!wasExplicit) {
            val stillEnabled = runCatching {
                NocStorage(applicationContext).loadSettings().continuousMonitoringEnabled
            }.getOrDefault(false)
            if (stillEnabled) {
                val notified = Notifier.showGuardStoppedWarning(applicationContext)
                if (notified) {
                    GuardHeartbeatStore.setStoppedNotified(applicationContext, true)
                }
            }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val GUARD_CHANNEL_ID = "pocket_noc_guard"
        private const val GUARD_NOTIF_ID = 1

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        private var explicitStop: Boolean = false

        fun start(context: Context): Boolean {
            explicitStop = false
            GuardWatchdogWorker.schedule(context.applicationContext, enabled = true)
            return runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, GuardService::class.java)
                )
                true
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            explicitStop = true
            isRunning = false
            GuardHeartbeatStore.clear(context.applicationContext)
            GuardWatchdogWorker.schedule(context.applicationContext, enabled = false)
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, GuardService::class.java)
                )
            }
        }
    }
}
