package com.pocketnoc.worker

import android.content.Context
import com.pocketnoc.R
import com.pocketnoc.data.NocDb
import com.pocketnoc.data.NocStorage
import com.pocketnoc.data.SampleEntity
import com.pocketnoc.data.appendLatencySample
import com.pocketnoc.data.ensureDefaultProfiles
import com.pocketnoc.data.getActiveProfileId
import com.pocketnoc.data.hydrateEndpointsHistory
import com.pocketnoc.data.loadLatencyThresholds
import com.pocketnoc.data.saveProfiles
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.evaluateSeverity
import com.pocketnoc.network.NetworkMonitor
import com.pocketnoc.network.WebhookQueue
import com.pocketnoc.ui.wrapLanguageContext
import com.pocketnoc.widget.PocketNocWidgetProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object MonitorEngine {

    private val mutex = Mutex()
    private const val RETENTION_MS = 90L * 24L * 60L * 60L * 1000L

    suspend fun runOnce(app: Context) = mutex.withLock {
        val appCtx = app.applicationContext
        val ctx = wrapLanguageContext(appCtx)
        val storage = NocStorage(appCtx)
        val settings = storage.loadSettings()
        val thresholds = storage.loadLatencyThresholds(appCtx)
        val profiles = storage.ensureDefaultProfiles(
            context = appCtx,
            defaultHomeName = ctx.getString(R.string.profile_default_home),
            defaultTestsName = ctx.getString(R.string.profile_default_tests)
        )

        val activeNodeIds = profiles
            .flatMap { it.endpoints }
            .filterNot { it.isPaused }
            .map { it.id }
            .toSet()
        AckStore.prunePendingForActiveNodes(appCtx, activeNodeIds)

        if (activeNodeIds.isEmpty()) {
            Notifier.remindPendingCriticalAlerts(appCtx)
            WebhookQueue.flushQueue(appCtx)
            return@withLock
        }

        val activeId = storage.getActiveProfileId(appCtx)
        val alerts = storage.loadAlerts().toMutableList()
        val sampleDao = NocDb.get(appCtx).samples()
        val limit = Semaphore(6)

        val updatedProfiles = profiles.map { profile ->
            val before = storage.hydrateEndpointsHistory(appCtx, profile.endpoints)
            val after = coroutineScope {
                before.map { ep ->
                    async {
                        if (ep.isPaused) {
                            ep
                        } else {
                            limit.withPermit {
                                NetworkMonitor.checkEndpoint(
                                    endpoint = ep,
                                    timeoutMs = settings.timeoutMs,
                                    retriesOnFailure = 1,
                                    failureThreshold = settings.failureThreshold
                                )
                            }
                        }
                    }
                }.awaitAll()
            }

            val timeFmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())

            before.zip(after)
                .filterNot { (_, newEp) -> newEp.isPaused }
                .forEach { (old, new) ->
                    val nowMs = System.currentTimeMillis()
                    runCatching {
                        sampleDao.insert(
                            SampleEntity(
                                endpointId = new.id,
                                ts = nowMs,
                                latencyMs = new.latencyMs,
                                status = new.status.name,
                                httpCode = new.httpCode
                            )
                        )
                    }
                    storage.appendLatencySample(
                        context = appCtx,
                        endpointId = new.id,
                        sample = LatencySample(
                            timestampEpochMs = nowMs,
                            latencyMs = new.latencyMs,
                            status = new.status,
                            httpCode = new.httpCode
                        ),
                        maxSamples = 200
                    )

                    val node = "[${profile.name}] ${new.name}"
                    val target = "${new.host}:${new.port}"
                    val down = old.status != ServiceStatus.DOWN && new.status == ServiceStatus.DOWN
                    val up = old.status == ServiceStatus.DOWN && new.status == ServiceStatus.UP

                    if (down || up) {
                        val msg = when {
                            up -> ctx.getString(R.string.alert_recovered, new.latencyMs ?: 0L)
                            new.keywordMatched == false && new.expectedKeyword.isNotBlank() ->
                                ctx.getString(R.string.alert_down_keyword, new.expectedKeyword)
                            new.httpCode != null ->
                                ctx.getString(R.string.alert_down_http, new.httpCode)
                            else ->
                                ctx.getString(R.string.alert_down_timeout)
                        }
                        val event = AlertEvent(
                            id = UUID.randomUUID().toString(),
                            endpointName = new.name,
                            hostInfo = target,
                            message = msg,
                            timestamp = timeFmt.format(Date(nowMs)),
                            isDown = down
                        )
                        alerts.add(0, event)
                        if (settings.webhookEnabled) {
                            WebhookQueue.sendAlertWithRetry(appCtx, settings, event)
                        }
                        val notifId = new.id.hashCode()
                        val notifTitle = ctx.getString(
                            if (down) R.string.notif_bg_down_title else R.string.notif_bg_recovered_title,
                            node
                        )
                        val notifBody = "$target • $msg"
                        if (down) {
                            val shown = Notifier.show(
                                context = appCtx,
                                id = notifId,
                                title = notifTitle,
                                body = notifBody,
                                alertId = event.id,
                                critical = true,
                                isPinned = new.isPinned
                            )
                            AckStore.registerPendingCritical(
                                context = appCtx,
                                alertId = event.id,
                                nodeKey = new.id,
                                notifId = notifId,
                                title = notifTitle,
                                body = notifBody,
                                isPinned = new.isPinned,
                                notifiedAtMs = if (shown) nowMs else 0L
                            )
                        } else {
                            AckStore.resolvePendingByNodeKey(appCtx, new.id)
                            Notifier.show(
                                context = appCtx,
                                id = notifId,
                                title = notifTitle,
                                body = notifBody,
                                alertId = null,
                                critical = false,
                                isPinned = new.isPinned
                            )
                        }
                    }

                    val days = new.sslDaysRemaining
                    val oldDays = old.sslDaysRemaining
                    if (days != null && days <= 14L && (oldDays == null || oldDays > 14L)) {
                        Notifier.show(
                            context = appCtx,
                            id = "ssl_${new.id}".hashCode(),
                            title = ctx.getString(R.string.notif_ssl_expiring_title, node),
                            body = ctx.getString(R.string.notif_ssl_expiring_body, days.toInt()),
                            critical = false,
                            isPinned = new.isPinned
                        )
                    }

                    val slowNow = new.status == ServiceStatus.UP &&
                        evaluateSeverity(new.status, new.latencyMs, thresholds) == HealthSeverity.CRITICAL &&
                        evaluateSeverity(old.status, old.latencyMs, thresholds) != HealthSeverity.CRITICAL
                    if (slowNow) {
                        Notifier.show(
                            context = appCtx,
                            id = "lat_${new.id}".hashCode(),
                            title = ctx.getString(R.string.notif_latency_crit_title, node),
                            body = ctx.getString(R.string.notif_latency_crit_body, (new.latencyMs ?: 0L).toInt()),
                            critical = false,
                            isPinned = new.isPinned
                        )
                    }
                }

            profile.copy(endpoints = after)
        }

        runCatching {
            sampleDao.purge(System.currentTimeMillis() - RETENTION_MS)
        }

        storage.saveProfiles(appCtx, updatedProfiles, activeId)
        updatedProfiles.firstOrNull { it.id == activeId }?.let {
            storage.saveEndpoints(it.endpoints)
        }
        storage.saveAlerts(alerts.take(500))
        Notifier.remindPendingCriticalAlerts(appCtx)
        WebhookQueue.flushQueue(appCtx)
        PocketNocWidgetProvider.updateAllWidgets(appCtx)
    }
}
