package com.pocketnoc.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pocketnoc.data.NocStorage
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.AppSettings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class QueuedWebhook(
    val id: String,
    val alert: AlertEvent,
    val attempts: Int,
    val lastError: String,
    val createdAtMs: Long,
    val lastAttemptAtMs: Long
)

data class WebhookFailureLog(
    val timestamp: String,
    val endpointName: String,
    val error: String,
    val attempts: Int
)

object WebhookQueue {

    private const val PREFS = "pocket_noc_webhook_queue"
    private const val KEY_QUEUE = "pending_items"
    private const val KEY_FAILURES = "failure_logs"
    private const val WORK_NAME = "pocket_noc_webhook_retry"
    private const val MAX_QUEUE_SIZE = 50
    private const val MAX_LOG_SIZE = 30
    private const val MAX_RETENTION_MS = 24L * 60L * 60L * 1000L

    private val queueMutex = Mutex()
    private val prefsLock = Any()

    fun backoffMsForAttempts(attempts: Int): Long = when {
        attempts <= 0 -> 0L
        attempts == 1 -> 30_000L
        attempts == 2 -> 60_000L
        attempts == 3 -> 120_000L
        attempts == 4 -> 240_000L
        attempts == 5 -> 480_000L
        else -> 900_000L
    }

    fun hasActiveNetwork(context: Context): Boolean {
        return runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && (
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                )
        }.getOrDefault(false)
    }

    private fun sanitizeError(raw: String?): String {
        val clean = raw.orEmpty()
            .replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), "[redacted]")
            .replace(Regex("bot\\d+:[A-Za-z0-9_-]+"), "[redacted]")
            .trim()
        return clean.ifEmpty { "Delivery failed" }.take(80)
    }

    suspend fun sendAlertWithRetry(
        context: Context,
        settings: AppSettings,
        alert: AlertEvent
    ): WebhookSendResult {
        if (!settings.webhookEnabled) {
            return WebhookSendResult(false, error = "Disabled")
        }
        val appCtx = context.applicationContext
        if (!hasActiveNetwork(appCtx)) {
            enqueueInternal(appCtx, alert, attempts = 0, lastAttemptAtMs = 0L, error = "No network", logFailure = false)
            return WebhookSendResult(false, error = "No network")
        }

        val result = WebhookNotifier.sendAlert(settings, alert)
        if (!result.success) {
            val online = hasActiveNetwork(appCtx)
            val now = System.currentTimeMillis()
            val errMsg = if (!online) "No network" else sanitizeError(result.error)
            enqueueInternal(
                appCtx = appCtx,
                alert = alert,
                attempts = if (online) 1 else 0,
                lastAttemptAtMs = if (online) now else 0L,
                error = errMsg,
                logFailure = online
            )
        }
        return result
    }

    private suspend fun enqueueInternal(
        appCtx: Context,
        alert: AlertEvent,
        attempts: Int,
        lastAttemptAtMs: Long,
        error: String,
        logFailure: Boolean
    ) = queueMutex.withLock {
        val now = System.currentTimeMillis()
        val current = loadQueueLocked(appCtx)
            .filter { now - it.createdAtMs < MAX_RETENTION_MS }
            .toMutableList()
        current.add(
            QueuedWebhook(
                id = UUID.randomUUID().toString(),
                alert = alert,
                attempts = attempts,
                lastError = sanitizeError(error),
                createdAtMs = now,
                lastAttemptAtMs = lastAttemptAtMs
            )
        )
        val trimmed = current.takeLast(MAX_QUEUE_SIZE)
        saveQueueLocked(appCtx, trimmed)
        if (logFailure) {
            appendFailureLogLocked(appCtx, alert.endpointName, sanitizeError(error), attempts)
        }
        scheduleNextRetryLocked(appCtx, trimmed, now)
    }

    suspend fun flushQueue(context: Context, forceImmediate: Boolean = false): Boolean = queueMutex.withLock {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val loaded = loadQueueLocked(appCtx)
        val activeItems = loaded.filter { now - it.createdAtMs < MAX_RETENTION_MS }

        if (activeItems.size != loaded.size) {
            saveQueueLocked(appCtx, activeItems)
        }
        if (activeItems.isEmpty()) return@withLock true

        val settings = NocStorage(appCtx).loadSettings()
        if (!settings.webhookEnabled) return@withLock true

        if (!hasActiveNetwork(appCtx)) {
            scheduleNextRetryLocked(appCtx, activeItems, now)
            return@withLock false
        }

        val remaining = mutableListOf<QueuedWebhook>()
        activeItems.forEach { item ->
            val checkNow = System.currentTimeMillis()
            if (checkNow - item.createdAtMs >= MAX_RETENTION_MS) {
                return@forEach
            }
            val requiredDelay = backoffMsForAttempts(item.attempts)
            val isDue = forceImmediate || item.lastAttemptAtMs == 0L || (checkNow - item.lastAttemptAtMs) >= requiredDelay
            if (!isDue) {
                remaining.add(item)
                return@forEach
            }

            if (!hasActiveNetwork(appCtx)) {
                remaining.add(item.copy(lastError = "No network"))
                return@forEach
            }

            val res = WebhookNotifier.sendAlert(settings, item.alert)
            if (!res.success) {
                val afterNow = System.currentTimeMillis()
                val stillOnline = hasActiveNetwork(appCtx)
                if (stillOnline) {
                    val nextAttempts = item.attempts + 1
                    val errMsg = sanitizeError(res.error)
                    appendFailureLogLocked(appCtx, item.alert.endpointName, errMsg, nextAttempts)
                    if (afterNow - item.createdAtMs < MAX_RETENTION_MS) {
                        remaining.add(
                            item.copy(
                                attempts = nextAttempts,
                                lastError = errMsg,
                                lastAttemptAtMs = afterNow
                            )
                        )
                    }
                } else {
                    if (afterNow - item.createdAtMs < MAX_RETENTION_MS) {
                        remaining.add(item.copy(lastError = "No network"))
                    }
                }
            }
        }

        saveQueueLocked(appCtx, remaining)
        if (remaining.isNotEmpty()) {
            scheduleNextRetryLocked(appCtx, remaining, System.currentTimeMillis())
        }
        remaining.isEmpty()
    }

    fun scheduleRetryIfPending(context: Context) {
        val appCtx = context.applicationContext
        val pending = getPendingItems(appCtx)
        if (pending.isNotEmpty()) {
            scheduleNextRetryLocked(appCtx, pending, System.currentTimeMillis())
        }
    }

    fun getPendingItems(context: Context): List<QueuedWebhook> {
        val now = System.currentTimeMillis()
        return loadQueueLocked(context.applicationContext)
            .filter { now - it.createdAtMs < MAX_RETENTION_MS }
    }

    fun getPendingCount(context: Context): Int = getPendingItems(context).size

    fun getFailureLogs(context: Context): List<WebhookFailureLog> = synchronized(prefsLock) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_FAILURES, null) ?: return emptyList()
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        WebhookFailureLog(
                            timestamp = o.optString("timestamp", ""),
                            endpointName = o.optString("endpointName", ""),
                            error = sanitizeError(o.optString("error", "")),
                            attempts = o.optInt("attempts", 1)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun clearQueueAndLogs(context: Context) = queueMutex.withLock {
        val appCtx = context.applicationContext
        synchronized(prefsLock) {
            appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }
        runCatching {
            WorkManager.getInstance(appCtx).cancelUniqueWork(WORK_NAME)
        }
    }

    private fun scheduleNextRetryLocked(context: Context, items: List<QueuedWebhook>, now: Long) {
        if (items.isEmpty()) return
        val minRemainingMs = items.minOfOrNull { item ->
            if (item.lastAttemptAtMs == 0L) {
                15_000L
            } else {
                val target = item.lastAttemptAtMs + backoffMsForAttempts(item.attempts)
                (target - now).coerceAtLeast(15_000L)
            }
        } ?: 30_000L

        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<WebhookRetryWorker>()
                .setConstraints(constraints)
                .setInitialDelay(minRemainingMs, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }

    private fun loadQueueLocked(context: Context): List<QueuedWebhook> = synchronized(prefsLock) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_QUEUE, null) ?: return emptyList()
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val a = o.getJSONObject("alert")
                    add(
                        QueuedWebhook(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            alert = AlertEvent(
                                id = a.optString("id", UUID.randomUUID().toString()),
                                endpointName = a.optString("endpointName", ""),
                                hostInfo = a.optString("hostInfo", ""),
                                message = a.optString("message", ""),
                                timestamp = a.optString("timestamp", ""),
                                isDown = a.optBoolean("isDown", true)
                            ),
                            attempts = o.optInt("attempts", 0),
                            lastError = sanitizeError(o.optString("lastError", "")),
                            createdAtMs = o.optLong("createdAtMs", 0L),
                            lastAttemptAtMs = o.optLong("lastAttemptAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveQueueLocked(context: Context, items: List<QueuedWebhook>) = synchronized(prefsLock) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("attempts", item.attempts)
                    put("lastError", sanitizeError(item.lastError))
                    put("createdAtMs", item.createdAtMs)
                    put("lastAttemptAtMs", item.lastAttemptAtMs)
                    put(
                        "alert",
                        JSONObject().apply {
                            put("id", item.alert.id)
                            put("endpointName", item.alert.endpointName)
                            put("hostInfo", item.alert.hostInfo)
                            put("message", item.alert.message)
                            put("timestamp", item.alert.timestamp)
                            put("isDown", item.alert.isDown)
                        }
                    )
                }
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_QUEUE, arr.toString())
            .apply()
    }

    private fun appendFailureLogLocked(context: Context, endpointName: String, error: String, attempts: Int) = synchronized(prefsLock) {
        val nowStr = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        val updated = (listOf(WebhookFailureLog(nowStr, endpointName, sanitizeError(error), attempts)) + getFailureLogs(context))
            .take(MAX_LOG_SIZE)
        val arr = JSONArray()
        updated.forEach { log ->
            arr.put(
                JSONObject().apply {
                    put("timestamp", log.timestamp)
                    put("endpointName", log.endpointName)
                    put("error", log.error)
                    put("attempts", log.attempts)
                }
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FAILURES, arr.toString())
            .apply()
    }
}

class WebhookRetryWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        WebhookQueue.flushQueue(applicationContext, forceImmediate = false)
        return Result.success()
    }
}
