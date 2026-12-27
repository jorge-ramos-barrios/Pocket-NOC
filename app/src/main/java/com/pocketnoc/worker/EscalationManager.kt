package com.pocketnoc.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
import com.pocketnoc.data.ensureDefaultProfiles
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.AppSettings
import com.pocketnoc.model.NodeDependencies
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.network.WebhookQueue
import com.pocketnoc.network.WebhookUrlValidator
import com.pocketnoc.ui.wrapLanguageContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class PendingEscalation(
    val alertId: String,
    val endpointId: String,
    val endpointName: String,
    val hostInfo: String,
    val message: String,
    val createdAtMs: Long,
    val dueAtMs: Long,
    val delayMinutes: Int
)

object EscalationStore {
    private const val PREFS = "pocket_noc_escalations"
    private const val KEY_ITEMS = "pending_items"

    @Synchronized
    fun loadAll(context: Context): List<PendingEscalation> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val alertId = o.optString("alertId", "")
                    val epId = o.optString("endpointId", "")
                    if (alertId.isBlank() || epId.isBlank()) continue
                    add(
                        PendingEscalation(
                            alertId = alertId,
                            endpointId = epId,
                            endpointName = o.optString("endpointName", ""),
                            hostInfo = o.optString("hostInfo", ""),
                            message = o.optString("message", ""),
                            createdAtMs = o.optLong("createdAtMs", 0L),
                            dueAtMs = o.optLong("dueAtMs", 0L),
                            delayMinutes = o.optInt("delayMinutes", 10).coerceAtLeast(1)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveAll(context: Context, items: List<PendingEscalation>) {
        val arr = JSONArray()
        items.takeLast(50).forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("alertId", item.alertId)
                    put("endpointId", item.endpointId)
                    put("endpointName", item.endpointName)
                    put("hostInfo", item.hostInfo)
                    put("message", item.message)
                    put("createdAtMs", item.createdAtMs)
                    put("dueAtMs", item.dueAtMs)
                    put("delayMinutes", item.delayMinutes)
                }
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, arr.toString())
            .commit()
    }

    @Synchronized
    fun upsert(context: Context, item: PendingEscalation) {
        val updated = loadAll(context)
            .filterNot { it.endpointId == item.endpointId || it.alertId == item.alertId } + item
        saveAll(context, updated)
    }

    @Synchronized
    fun removeByAlertId(context: Context, alertId: String): Boolean {
        val current = loadAll(context)
        val filtered = current.filterNot { it.alertId == alertId }
        if (filtered.size == current.size) return false
        saveAll(context, filtered)
        return true
    }

    @Synchronized
    fun removeByEndpointId(context: Context, endpointId: String): Boolean {
        val current = loadAll(context)
        val filtered = current.filterNot { it.endpointId == endpointId }
        if (filtered.size == current.size) return false
        saveAll(context, filtered)
        return true
    }

    @Synchronized
    fun clearAll(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }
}

object EscalationManager {
    private const val WORK_NAME = "pocket_noc_escalation_check"
    private val mutex = Mutex()

    fun scheduleForCriticalAlert(
        context: Context,
        settings: AppSettings,
        alert: AlertEvent,
        endpointId: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val appCtx = context.applicationContext
        if (!settings.escalationEnabled) return
        if (!WebhookUrlValidator.validate(settings.escalationWebhookProvider, settings.escalationWebhookUrl).isValid) {
            return
        }
        val delayMin = settings.escalationDelayMinutes.coerceIn(1, 1440)
        val dueAtMs = nowMs + delayMin * 60_000L
        EscalationStore.upsert(
            appCtx,
            PendingEscalation(
                alertId = alert.id,
                endpointId = endpointId,
                endpointName = alert.endpointName,
                hostInfo = alert.hostInfo,
                message = alert.message,
                createdAtMs = nowMs,
                dueAtMs = dueAtMs,
                delayMinutes = delayMin
            )
        )
        scheduleNextIfNeeded(appCtx)
    }

    fun cancelByAlertId(context: Context, alertId: String) {
        val appCtx = context.applicationContext
        if (EscalationStore.removeByAlertId(appCtx, alertId)) {
            scheduleNextIfNeeded(appCtx)
        }
    }

    fun cancelByEndpointId(context: Context, endpointId: String) {
        val appCtx = context.applicationContext
        if (EscalationStore.removeByEndpointId(appCtx, endpointId)) {
            scheduleNextIfNeeded(appCtx)
        }
    }

    fun clearAll(context: Context) {
        val appCtx = context.applicationContext
        EscalationStore.clearAll(appCtx)
        runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(WORK_NAME) }
    }

    fun scheduleNextIfNeeded(context: Context) {
        val appCtx = context.applicationContext
        val pending = EscalationStore.loadAll(appCtx)
        if (pending.isEmpty()) {
            runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(WORK_NAME) }
            return
        }
        val nowMs = System.currentTimeMillis()
        val earliestDue = pending.minOf { it.dueAtMs }
        val delayMs = (earliestDue - nowMs).coerceAtLeast(2_000L)
        runCatching {
            val req = OneTimeWorkRequestBuilder<EscalationWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(appCtx).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }

    suspend fun processDueEscalations(context: Context) = mutex.withLock {
        val appCtx = context.applicationContext
        val pending = EscalationStore.loadAll(appCtx)
        if (pending.isEmpty()) return@withLock

        val localizedCtx = wrapLanguageContext(appCtx)
        val storage = NocStorage(appCtx)
        val settings = storage.loadSettings()
        val ackedIds = AckStore.getAllAcked(appCtx).keys
        val profiles = storage.ensureDefaultProfiles(
            context = appCtx,
            defaultHomeName = localizedCtx.getString(R.string.profile_default_home),
            defaultTestsName = localizedCtx.getString(R.string.profile_default_tests)
        )
        val endpointToProfileMap = mutableMapOf<String, Map<String, com.pocketnoc.model.Endpoint>>()
        val allEndpointsById = mutableMapOf<String, com.pocketnoc.model.Endpoint>()
        profiles.forEach { profile ->
            val pMap = profile.endpoints.associateBy { it.id }
            profile.endpoints.forEach { ep ->
                allEndpointsById[ep.id] = ep
                endpointToProfileMap[ep.id] = pMap
            }
        }

        val nowMs = System.currentTimeMillis()
        val timeFmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
        val stillPending = mutableListOf<PendingEscalation>()
        val dueToSend = mutableListOf<PendingEscalation>()

        pending.forEach { item ->
            if (item.alertId in ackedIds) return@forEach
            val ep = allEndpointsById[item.endpointId] ?: return@forEach
            if (ep.isPaused || ep.status != ServiceStatus.DOWN) return@forEach
            val profileMap = endpointToProfileMap[item.endpointId].orEmpty()
            if (NodeDependencies.findRootDownParent(ep, profileMap) != null) return@forEach

            if (nowMs >= item.dueAtMs) {
                if (settings.escalationEnabled &&
                    WebhookUrlValidator.validate(settings.escalationWebhookProvider, settings.escalationWebhookUrl).isValid
                ) {
                    dueToSend.add(item)
                }
            } else {
                stillPending.add(item)
            }
        }

        EscalationStore.saveAll(appCtx, stillPending)

        dueToSend.forEach { item ->
            val escalatedMsg = localizedCtx.getString(
                R.string.escalation_webhook_message,
                item.delayMinutes,
                item.message
            )
            val escalationEvent = AlertEvent(
                id = "esc_${item.alertId}",
                endpointName = item.endpointName,
                hostInfo = item.hostInfo,
                message = escalatedMsg,
                timestamp = timeFmt.format(Date(nowMs)),
                isDown = true
            )
            WebhookQueue.sendEscalationWithRetry(appCtx, settings, escalationEvent)
        }

        scheduleNextIfNeeded(appCtx)
    }
}

class EscalationWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        EscalationManager.processDueEscalations(applicationContext)
        return Result.success()
    }
}
