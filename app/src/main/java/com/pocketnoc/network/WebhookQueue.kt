package com.pocketnoc.network

import android.content.Context
import androidx.work.BackoffPolicy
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
    val maxAttempts: Int,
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
    private const val MAX_LOG_SIZE = 25
    private const val DEFAULT_MAX_ATTEMPTS = 6

    suspend fun sendAlertWithRetry(
        context: Context,
        settings: AppSettings,
        alert: AlertEvent
    ): WebhookSendResult {
        if (!settings.webhookEnabled) {
            return WebhookSendResult(false, error = "Disabled")
        }
        val result = WebhookNotifier.sendAlert(settings, alert)
        if (!result.success) {
            enqueue(context, alert, result.error ?: "Delivery failed")
        }
        return result
    }

    @Synchronized
    fun enqueue(context: Context, alert: AlertEvent, error: String) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val current = loadQueue(appCtx).toMutableList()
        current.add(
            QueuedWebhook(
                id = UUID.randomUUID().toString(),
                alert = alert,
                attempts = 1,
                maxAttempts = DEFAULT_MAX_ATTEMPTS,
                lastError = error,
                createdAtMs = now,
                lastAttemptAtMs = now
            )
        )
        saveQueue(appCtx, current.takeLast(MAX_QUEUE_SIZE))
        appendFailureLog(appCtx, alert.endpointName, error, 1)
        scheduleRetryWorker(appCtx)
    }

    suspend fun flushQueue(context: Context): Boolean {
        val appCtx = context.applicationContext
        val pending = loadQueue(appCtx)
        if (pending.isEmpty()) return true

        val settings = NocStorage(appCtx).loadSettings()
        if (!settings.webhookEnabled) return true

        val remaining = mutableListOf<QueuedWebhook>()
        pending.forEach { item ->
            val res = WebhookNotifier.sendAlert(settings, item.alert)
            if (!res.success) {
                val nextAttempts = item.attempts + 1
                val errMsg = res.error ?: "Delivery failed"
                appendFailureLog(appCtx, item.alert.endpointName, errMsg, nextAttempts)
                if (nextAttempts < item.maxAttempts) {
                    remaining.add(
                        item.copy(
                            attempts = nextAttempts,
                            lastError = errMsg,
                            lastAttemptAtMs = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
        saveQueue(appCtx, remaining)
        if (remaining.isNotEmpty()) {
            scheduleRetryWorker(appCtx)
        }
        return remaining.isEmpty()
    }

    fun scheduleRetryIfPending(context: Context) {
        if (loadQueue(context.applicationContext).isNotEmpty()) {
            scheduleRetryWorker(context.applicationContext)
        }
    }

    fun getPendingCount(context: Context): Int = loadQueue(context.applicationContext).size

    fun getFailureLogs(context: Context): List<WebhookFailureLog> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_FAILURES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        WebhookFailureLog(
                            timestamp = o.optString("timestamp", ""),
                            endpointName = o.optString("endpointName", ""),
                            error = o.optString("error", ""),
                            attempts = o.optInt("attempts", 1)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun clearQueueAndLogs(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        }
    }

    private fun scheduleRetryWorker(context: Context) {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<WebhookRetryWorker>()
                .setConstraints(constraints)
                .setInitialDelay(30L, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                req
            )
        }
    }

    @Synchronized
    private fun loadQueue(context: Context): List<QueuedWebhook> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_QUEUE, null) ?: return emptyList()
        return runCatching {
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
                            attempts = o.optInt("attempts", 1),
                            maxAttempts = o.optInt("maxAttempts", DEFAULT_MAX_ATTEMPTS),
                            lastError = o.optString("lastError", ""),
                            createdAtMs = o.optLong("createdAtMs", 0L),
                            lastAttemptAtMs = o.optLong("lastAttemptAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun saveQueue(context: Context, items: List<QueuedWebhook>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("attempts", item.attempts)
                    put("maxAttempts", item.maxAttempts)
                    put("lastError", item.lastError)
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

    @Synchronized
    private fun appendFailureLog(context: Context, endpointName: String, error: String, attempts: Int) {
        val nowStr = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        val updated = (listOf(WebhookFailureLog(nowStr, endpointName, error, attempts)) + getFailureLogs(context))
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
        val drained = WebhookQueue.flushQueue(applicationContext)
        return if (drained) Result.success() else Result.retry()
    }
}
