package com.pocketnoc.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pocketnoc.MainActivity
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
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

class GuardService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        explicitStop = false
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pocketnoc:guard").apply {
                setReferenceCounted(false)
                acquire(12L * 60L * 60L * 1000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        val localizedCtx = wrapLanguageContext(applicationContext)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    GUARD_CHANNEL_ID,
                    localizedCtx.getString(R.string.guard_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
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
                    try {
                        MonitorEngine.runOnce(applicationContext)
                        WebhookQueue.flushQueue(applicationContext)
                        Notifier.remindPendingCriticalAlerts(applicationContext)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("GuardService", "Ciclo de guardia falló", e)
                    }
                    val settings = NocStorage(applicationContext).loadSettings()
                    delay(settings.continuousIntervalSeconds.coerceAtLeast(30) * 1000L)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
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
                Notifier.showGuardStoppedWarning(applicationContext)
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
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, GuardService::class.java)
                )
            }
        }
    }
}
