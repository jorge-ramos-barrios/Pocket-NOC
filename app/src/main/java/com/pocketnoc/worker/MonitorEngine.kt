package com.pocketnoc.worker

import android.app.NotificationManager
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
import com.pocketnoc.model.AppSettings
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.NetworkProfile
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.evaluateSeverity
import com.pocketnoc.network.ConnectivityGuard
import com.pocketnoc.network.ConnectivityOutageStore
import com.pocketnoc.network.NetworkMonitor
import com.pocketnoc.network.WebhookQueue
import com.pocketnoc.ui.MaintenanceWindowStore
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
    private const val OFFLINE_NOTIF_ID = 9010
    private const val RESTORED_NOTIF_ID = 9011

    private data class ProfileEvaluation(
        val profile: NetworkProfile,
        val before: List<Endpoint>,
        val after: List<Endpoint>,
        val localFlags: List<Boolean>
    )

    suspend fun runOnce(app: Context) = mutex.withLock {
        val appCtx = app.applicationContext
        val ctx = wrapLanguageContext(appCtx)
        val storage = NocStorage(appCtx)
        val settings = storage.loadSettings()
        val thresholds = storage.loadLatencyThresholds(appCtx)
        val rawProfiles = storage.ensureDefaultProfiles(
            context = appCtx,
            defaultHomeName = ctx.getString(R.string.profile_default_home),
            defaultTestsName = ctx.getString(R.string.profile_default_tests)
        )
        val resumeNowMs = System.currentTimeMillis()
        var resumedAny = false
        val profiles = rawProfiles.map { profile ->
            val updatedEps = profile.endpoints.map { ep ->
                if (ep.isPaused && MaintenanceWindowStore.isExpired(appCtx, ep.id, resumeNowMs)) {
                    MaintenanceWindowStore.clear(appCtx, ep.id)
                    resumedAny = true
                    ep.copy(isPaused = false)
                } else {
                    ep
                }
            }
            profile.copy(endpoints = updatedEps)
        }
        if (resumedAny) {
            val curActiveId = storage.getActiveProfileId(appCtx)
            storage.saveProfiles(appCtx, profiles, curActiveId)
            profiles.firstOrNull { it.id == curActiveId }?.let {
                storage.saveEndpoints(it.endpoints)
            }
        }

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
        val nowMs = System.currentTimeMillis()
        val timeFmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
        val conn = ConnectivityGuard.inspect(appCtx)

        // 1) Dispositivo sin ninguna red: no marcar nodos como DOWN -> "Sin verificar" + 1 alerta local
        if (!conn.hasAnyNetwork) {
            val unverifiedProfiles = profiles.map { profile ->
                val hydrated = storage.hydrateEndpointsHistory(appCtx, profile.endpoints)
                profile.copy(
                    endpoints = hydrated.map { ep ->
                        if (ep.isPaused) ep else ep.copy(
                            status = ServiceStatus.UNKNOWN,
                            latencyMs = null,
                            httpCode = null
                        )
                    }
                )
            }
            if (ConnectivityOutageStore.startOutageIfNeeded(appCtx, ConnectivityOutageStore.MODE_NO_NETWORK, nowMs)) {
                val title = ctx.getString(R.string.conn_offline_title)
                val body = ctx.getString(R.string.conn_offline_body)
                alerts.add(
                    0,
                    AlertEvent(
                        id = UUID.randomUUID().toString(),
                        endpointName = title,
                        hostInfo = ctx.getString(R.string.conn_offline_tag),
                        message = body,
                        timestamp = timeFmt.format(Date(nowMs)),
                        isDown = true
                    )
                )
                Notifier.show(
                    context = appCtx,
                    id = OFFLINE_NOTIF_ID,
                    title = title,
                    body = body,
                    alertId = null,
                    critical = false,
                    isPinned = false
                )
            }
            persistCycleState(storage, appCtx, unverifiedProfiles, activeId, alerts)
            PocketNocWidgetProvider.updateAllWidgets(appCtx)
            return@withLock
        }

        // 2) Hay red: si Android reporta sin internet o sin validar, confirmar con 2 destinos de referencia
        val wasInOutage = ConnectivityOutageStore.isOutageActive(appCtx)
        var internetConfirmed: Boolean? = if (!conn.hasInternetCapability || !conn.isValidated) {
            ConnectivityGuard.confirmInternetAccess()
        } else {
            null
        }

        val limit = Semaphore(6)
        val effectiveFailureThreshold = if (wasInOutage) 1 else settings.failureThreshold

        val evaluations = profiles.map { profile ->
            val before = storage.hydrateEndpointsHistory(appCtx, profile.endpoints)
            val localFlags = before.map { ep ->
                conn.hasLocalTransport && ConnectivityGuard.isLocalTarget(ep.host)
            }
            val after = coroutineScope {
                before.mapIndexed { idx, ep ->
                    async {
                        if (ep.isPaused) {
                            ep
                        } else if (internetConfirmed == false && !localFlags[idx]) {
                            ep.copy(
                                status = ServiceStatus.UNKNOWN,
                                latencyMs = null,
                                httpCode = null
                            )
                        } else {
                            limit.withPermit {
                                NetworkMonitor.checkEndpoint(
                                    endpoint = ep,
                                    timeoutMs = settings.timeoutMs,
                                    retriesOnFailure = 1,
                                    failureThreshold = effectiveFailureThreshold
                                )
                            }
                        }
                    }
                }.awaitAll()
            }
            ProfileEvaluation(profile, before, after, localFlags)
        }

        // 3) Si varios nodos públicos (o todos) fallaron a la vez, confirmar con 2 destinos de referencia antes de alertar
        var totalActivePublic = 0
        var downPublicCount = 0
        evaluations.forEach { ev ->
            ev.after.forEachIndexed { idx, ep ->
                if (!ep.isPaused && !ev.localFlags[idx]) {
                    totalActivePublic++
                    if (ep.status == ServiceStatus.DOWN) {
                        downPublicCount++
                    }
                }
            }
        }

        if (internetConfirmed == null && downPublicCount > 0 && (downPublicCount >= 2 || downPublicCount == totalActivePublic)) {
            internetConfirmed = ConnectivityGuard.confirmInternetAccess()
        }

        val noInternetDetected = (internetConfirmed == false) && totalActivePublic > 0

        val finalEvaluations = if (noInternetDetected) {
            evaluations.map { ev ->
                val adjustedAfter = ev.after.mapIndexed { idx, ep ->
                    if (!ep.isPaused && !ev.localFlags[idx]) {
                        ep.copy(
                            status = ServiceStatus.UNKNOWN,
                            latencyMs = null,
                            httpCode = null
                        )
                    } else {
                        ep
                    }
                }
                ev.copy(after = adjustedAfter)
            }
        } else {
            evaluations
        }

        if (noInternetDetected) {
            if (ConnectivityOutageStore.startOutageIfNeeded(appCtx, ConnectivityOutageStore.MODE_NO_INTERNET, nowMs)) {
                val title = ctx.getString(R.string.conn_offline_title)
                val body = ctx.getString(R.string.conn_offline_no_internet_body)
                alerts.add(
                    0,
                    AlertEvent(
                        id = UUID.randomUUID().toString(),
                        endpointName = title,
                        hostInfo = ctx.getString(R.string.conn_no_internet_tag),
                        message = body,
                        timestamp = timeFmt.format(Date(nowMs)),
                        isDown = true
                    )
                )
                Notifier.show(
                    context = appCtx,
                    id = OFFLINE_NOTIF_ID,
                    title = title,
                    body = body,
                    alertId = null,
                    critical = false,
                    isPinned = false
                )
            }
        } else if (wasInOutage) {
            val internetReadyForRestore = if (totalActivePublic > 0 && internetConfirmed == null) {
                conn.hasInternetCapability && conn.isValidated
            } else {
                internetConfirmed != false
            }
            if (internetReadyForRestore) {
                val outageDurationMs = ConnectivityOutageStore.endOutageIfActive(appCtx, nowMs)
                if (outageDurationMs != null) {
                    val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.cancel(OFFLINE_NOTIF_ID)

                    val stillDownCount = finalEvaluations.sumOf { ev ->
                        ev.after.count { !it.isPaused && it.status == ServiceStatus.DOWN }
                    }
                    val durationStr = ConnectivityOutageStore.formatDuration(outageDurationMs)
                    val title = ctx.getString(R.string.conn_restored_title)
                    val body = if (stillDownCount > 0) {
                        ctx.getString(R.string.conn_restored_body_down, durationStr, stillDownCount)
                    } else {
                        ctx.getString(R.string.conn_restored_body, durationStr)
                    }
                    alerts.add(
                        0,
                        AlertEvent(
                            id = UUID.randomUUID().toString(),
                            endpointName = title,
                            hostInfo = ctx.getString(R.string.conn_restored_tag),
                            message = body,
                            timestamp = timeFmt.format(Date(nowMs)),
                            isDown = false
                        )
                    )
                    Notifier.show(
                        context = appCtx,
                        id = RESTORED_NOTIF_ID,
                        title = title,
                        body = body,
                        alertId = null,
                        critical = false,
                        isPinned = false
                    )
                }
            }
        }

        val sampleDao = NocDb.get(appCtx).samples()

        val updatedProfiles = finalEvaluations.map { ev ->
            ev.before.zip(ev.after).forEachIndexed { idx, (old, new) ->
                if (new.isPaused) return@forEachIndexed
                if (noInternetDetected && !ev.localFlags[idx]) return@forEachIndexed

                recordAndAlertEndpoint(
                    appCtx = appCtx,
                    ctx = ctx,
                    storage = storage,
                    sampleDao = sampleDao,
                    settings = settings,
                    thresholds = thresholds,
                    profileName = ev.profile.name,
                    old = old,
                    new = new,
                    alerts = alerts,
                    timeFmt = timeFmt
                )
            }
            ev.profile.copy(endpoints = ev.after)
        }

        runCatching {
            sampleDao.purge(System.currentTimeMillis() - RETENTION_MS)
        }

        persistCycleState(storage, appCtx, updatedProfiles, activeId, alerts)
        Notifier.remindPendingCriticalAlerts(appCtx)
        if (!noInternetDetected) {
            WebhookQueue.flushQueue(appCtx)
        }
        PocketNocWidgetProvider.updateAllWidgets(appCtx)
    }

    private suspend fun recordAndAlertEndpoint(
        appCtx: Context,
        ctx: Context,
        storage: NocStorage,
        sampleDao: com.pocketnoc.data.SampleDao,
        settings: AppSettings,
        thresholds: LatencyThresholds,
        profileName: String,
        old: Endpoint,
        new: Endpoint,
        alerts: MutableList<AlertEvent>,
        timeFmt: SimpleDateFormat
    ) {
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

        if (new.status == ServiceStatus.UP) {
            AckStore.resolvePendingByNodeKey(appCtx, new.id)
        }

        val node = "[$profileName] ${new.name}"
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

    private fun persistCycleState(
        storage: NocStorage,
        appCtx: Context,
        profiles: List<NetworkProfile>,
        activeId: String,
        alerts: List<AlertEvent>
    ) {
        storage.saveProfiles(appCtx, profiles, activeId)
        profiles.firstOrNull { it.id == activeId }?.let {
            storage.saveEndpoints(it.endpoints)
        }
        storage.saveAlerts(alerts.take(500))
    }
}
