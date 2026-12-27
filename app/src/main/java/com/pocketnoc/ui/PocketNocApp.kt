@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pocketnoc.ui

import com.pocketnoc.worker.AckStore
import com.pocketnoc.worker.EscalationManager
import com.pocketnoc.worker.Notifier
import com.pocketnoc.data.EscalationBackupConfig
import com.pocketnoc.model.DependencySuppressionStore
import com.pocketnoc.model.NodeDependencies
import com.pocketnoc.network.WebhookQueue
import com.pocketnoc.network.WebhookUrlValidator
import com.pocketnoc.worker.MonitorEngine
import com.pocketnoc.worker.GuardService
import androidx.core.content.ContextCompat
import android.content.Intent
import com.pocketnoc.model.ThemeMode
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import android.content.ContextWrapper
import android.content.Context
import android.app.Activity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
import com.pocketnoc.data.appendLatencySample
import com.pocketnoc.data.ensureDefaultProfiles
import com.pocketnoc.data.getActiveProfileId
import com.pocketnoc.data.hydrateEndpointsHistory
import com.pocketnoc.data.loadLatencySamples
import com.pocketnoc.data.loadLatencyThresholds
import com.pocketnoc.data.saveLatencyThresholds
import com.pocketnoc.data.saveProfiles
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.CheckRecord
import com.pocketnoc.model.CheckType
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.LocalNetworkInfo
import com.pocketnoc.model.NetworkProfile
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.evaluateSeverity
import com.pocketnoc.network.NetworkMonitor
import com.pocketnoc.network.WebhookNotifier
import com.pocketnoc.widget.PocketNocWidgetProvider
import com.pocketnoc.worker.MonitorWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.draw.blur
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

private const val ALL_GROUPS_KEY = "__ALL__"

private enum class NavTab(val labelRes: Int, val icon: ImageVector) {
    MONITOR(R.string.tab_monitor, Icons.Outlined.ShowChart),
    TOOLS(R.string.tab_tools, Icons.Outlined.Build),
    HISTORY(R.string.tab_history, Icons.Outlined.History),
    ALERTS(R.string.tab_alerts, Icons.Outlined.Notifications)
}

private enum class StatusFilter {
    ALL,
    ACTIVE,
    DOWN,
    WARNING,
    PAUSED
}

@Composable
fun PocketNocApp(storage: NocStorage) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    fun safeNetInfo(): LocalNetworkInfo {
        return runCatching { NetworkMonitor.getLocalNetworkInfo(context) }
            .getOrDefault(
                LocalNetworkInfo(
                    connectionType = context.getString(R.string.net_active),
                    localIp = "N/A"
                )
            )
    }

    fun hydrateHistory(list: List<Endpoint>): List<Endpoint> {
        return storage.hydrateEndpointsHistory(context, list)
    }

    val initialProfiles = remember {
        storage.ensureDefaultProfiles(
            context = context,
            defaultHomeName = context.getString(R.string.profile_default_home),
            defaultTestsName = context.getString(R.string.profile_default_tests)
        )
    }
    val initialActiveProfileId = remember {
        val saved = storage.getActiveProfileId(context)
        if (initialProfiles.any { it.id == saved }) saved else initialProfiles.first().id
    }
    val initialEndpoints = remember {
        val activeList = initialProfiles.find { it.id == initialActiveProfileId }?.endpoints ?: emptyList()
        hydrateHistory(activeList)
    }

    var currentTab by remember { mutableStateOf(NavTab.MONITOR) }
    var showSettingsDrawer by remember { mutableStateOf(false) }
    var pauseTargetEndpoint by remember { mutableStateOf<Endpoint?>(null) }
    var settingsHintDismissed by remember { mutableStateOf(UiHintStore.isSettingsHintDismissed(context)) }
    var profiles by remember { mutableStateOf(initialProfiles) }
    var activeProfileId by remember { mutableStateOf(initialActiveProfileId) }
    var endpoints by remember { mutableStateOf(initialEndpoints) }
    var alerts by remember { mutableStateOf(storage.loadAlerts()) }
    var settings by remember { mutableStateOf(storage.loadSettings()) }
    var thresholds by remember { mutableStateOf(storage.loadLatencyThresholds(context)) }
    var netInfo by remember { mutableStateOf(safeNetInfo()) }

    var isScanning by remember { mutableStateOf(false) }
    var isContinuousTicking by remember { mutableStateOf(false) }
    val systemDark = isSystemInDarkTheme()
    val useLightTheme = when (settings.themeMode) {
        ThemeMode.LIGHT -> true
        ThemeMode.DARK -> false
        ThemeMode.SYSTEM -> !systemDark
    }
    NocColors.isLightTheme = useLightTheme
    NocColors.isCompactMode = settings.compactModeEnabled

    val hostView = LocalView.current
    if (!hostView.isInEditMode) {
        SideEffect {
            var currentCtx: Context? = hostView.context
            while (currentCtx is ContextWrapper && currentCtx !is Activity) {
                currentCtx = currentCtx.baseContext
            }
            val window = (currentCtx as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, hostView)
                controller.isAppearanceLightStatusBars = useLightTheme
                controller.isAppearanceLightNavigationBars = useLightTheme
            }
        }
    }

    var isAppInForeground by remember { mutableStateOf(true) }
    var isAppLocked by remember { mutableStateOf(settings.biometricLockEnabled) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showNewProfileDialog by remember { mutableStateOf(false) }
    var profilePendingDelete by remember { mutableStateOf<NetworkProfile?>(null) }
    var selectedEndpointId by remember { mutableStateOf<String?>(null) }
    var editingEndpointId by remember { mutableStateOf<String?>(null) }
    var selectedGroup by remember { mutableStateOf(ALL_GROUPS_KEY) }
    var selectedStatusFilter by remember { mutableStateOf(StatusFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    fun persistEndpoints(newList: List<Endpoint>) {
        endpoints = newList
        val currentActiveId = activeProfileId
        val updatedProfiles = profiles.map { profile ->
            if (profile.id == currentActiveId) profile.copy(endpoints = newList) else profile
        }
        profiles = updatedProfiles
        scope.launch(Dispatchers.IO) {
            storage.saveEndpoints(newList)
            storage.saveProfiles(context, updatedProfiles, currentActiveId)
            PocketNocWidgetProvider.updateAllWidgets(context)
        }
    }

    fun switchProfile(targetId: String) {
        if (targetId == activeProfileId) return
        val target = profiles.find { it.id == targetId } ?: return
        activeProfileId = target.id
        selectedGroup = ALL_GROUPS_KEY
        selectedStatusFilter = StatusFilter.ALL
        searchQuery = ""
        val profilesSnapshot = profiles
        scope.launch {
            val hydrated = withContext(Dispatchers.IO) {
                val res = hydrateHistory(target.endpoints)
                storage.saveEndpoints(res)
                storage.saveProfiles(context, profilesSnapshot, target.id)
                PocketNocWidgetProvider.updateAllWidgets(context)
                res
            }
            endpoints = hydrated
        }
    }

    fun recordTransitionAlert(previous: Endpoint, updated: Endpoint, currentAlerts: MutableList<AlertEvent>) {
        val now = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        val createdEvent = if (previous.status != ServiceStatus.DOWN && updated.status == ServiceStatus.DOWN) {
            val msg = when {
                updated.keywordMatched == false && updated.expectedKeyword.isNotBlank() ->
                    context.getString(R.string.alert_down_keyword, updated.expectedKeyword)
                updated.httpCode != null ->
                    context.getString(R.string.alert_down_http, updated.httpCode)
                else ->
                    context.getString(R.string.alert_down_timeout)
            }
            AlertEvent(
                id = UUID.randomUUID().toString(),
                endpointName = updated.name,
                hostInfo = "${updated.host}:${updated.port}",
                message = msg,
                timestamp = now,
                isDown = true
            )
        } else if (previous.status == ServiceStatus.DOWN && updated.status == ServiceStatus.UP) {
            AlertEvent(
                id = UUID.randomUUID().toString(),
                endpointName = updated.name,
                hostInfo = "${updated.host}:${updated.port}",
                message = context.getString(R.string.alert_recovered, updated.latencyMs ?: 0L),
                timestamp = now,
                isDown = false
            )
        } else {
            null
        }

        if (createdEvent != null) {
            currentAlerts.add(0, createdEvent)
            val currentSettings = settings
            if (createdEvent.isDown) {
                EscalationManager.scheduleForCriticalAlert(context, currentSettings, createdEvent, updated.id)
            } else {
                EscalationManager.cancelByEndpointId(context, updated.id)
            }
            if (currentSettings.webhookEnabled) {
                scope.launch(Dispatchers.IO) {
                    WebhookQueue.sendAlertWithRetry(context, currentSettings, createdEvent)
                }
            }
        }
    }

    suspend fun performChecks(silent: Boolean) {
        if (endpoints.none { !it.isPaused } || isScanning || isContinuousTicking) return
        val targetProfileId = activeProfileId
        val snapshot = endpoints

        if (silent) {
            isContinuousTicking = true
        } else {
            isScanning = true
            endpoints = snapshot.map { if (it.isPaused) it else it.copy(status = ServiceStatus.CHECKING) }
        }

        try {
            val (envPair, dataPair) = withContext(Dispatchers.IO) {
                MonitorEngine.runOnce(context)
                val nInfo = safeNetInfo()
                val th = storage.loadLatencyThresholds(context)
                val loadedProfiles = storage.ensureDefaultProfiles(
                    context = context,
                    defaultHomeName = context.getString(R.string.profile_default_home),
                    defaultTestsName = context.getString(R.string.profile_default_tests)
                ).map { p ->
                    p.copy(endpoints = storage.hydrateEndpointsHistory(context, p.endpoints))
                }
                val loadedAlerts = storage.loadAlerts()
                (nInfo to th) to (loadedProfiles to loadedAlerts)
            }

            val (refreshedNet, refreshedThresholds) = envPair
            val (refreshedProfiles, refreshedAlerts) = dataPair

            netInfo = refreshedNet
            thresholds = refreshedThresholds
            profiles = refreshedProfiles
            alerts = refreshedAlerts
            val activeNow = refreshedProfiles.find { it.id == activeProfileId }
                ?: refreshedProfiles.find { it.id == targetProfileId }
                ?: refreshedProfiles.firstOrNull()
            if (activeNow != null) {
                endpoints = activeNow.endpoints
            }
        } finally {
            if (silent) {
                isContinuousTicking = false
            } else {
                isScanning = false
            }
        }
    }

    fun runAllChecks() {
        if (endpoints.none { !it.isPaused } || isScanning) return
        scope.launch {
            performChecks(silent = false)
        }
    }

    fun runSingleCheck(id: String) {
        val target = endpoints.find { it.id == id } ?: return
        scope.launch {
            isScanning = true
            val timeoutMs = settings.timeoutMs
            val failureThreshold = settings.failureThreshold
            val snapshotEndpoints = endpoints
            endpoints = snapshotEndpoints.map { if (it.id == id) it.copy(status = ServiceStatus.CHECKING) else it }
            val (refreshedThresholds, updatedMap) = withContext(Dispatchers.IO) {
                val th = storage.loadLatencyThresholds(context)
                val map = mutableMapOf<String, Endpoint>()
                val res = NetworkMonitor.checkEndpoint(target, timeoutMs, failureThreshold = failureThreshold)
                map[res.id] = res
                storage.appendLatencySample(
                    context = context,
                    endpointId = res.id,
                    sample = LatencySample(
                        timestampEpochMs = System.currentTimeMillis(),
                        latencyMs = res.latencyMs,
                        status = res.status,
                        httpCode = res.httpCode
                    ),
                    maxSamples = 200
                )
                if (!res.isPaused && res.status == ServiceStatus.DOWN && !res.parentEndpointId.isNullOrBlank()) {
                    val parent = snapshotEndpoints.find { it.id == res.parentEndpointId }
                    if (parent != null && !parent.isPaused) {
                        val checkedParent = NetworkMonitor.checkEndpoint(parent, timeoutMs, failureThreshold = 1)
                        map[checkedParent.id] = checkedParent
                    }
                }
                if (!res.isPaused && target.status == ServiceStatus.DOWN && res.status == ServiceStatus.UP) {
                    val descIds = NodeDependencies.descendantIds(snapshotEndpoints, res.id)
                    snapshotEndpoints.filter { it.id in descIds && !it.isPaused }.forEach { child ->
                        val checkedChild = NetworkMonitor.checkEndpoint(child, timeoutMs, failureThreshold = 1)
                        map[checkedChild.id] = checkedChild
                    }
                }
                th to map
            }
            thresholds = refreshedThresholds
            val newList = endpoints.map { updatedMap[it.id] ?: it }
            val byId = newList.associateBy { it.id }
            val updatedAlerts = alerts.toMutableList()
            val checked = updatedMap[id] ?: target

            if (!target.isPaused) {
                if (checked.status == ServiceStatus.UP) {
                    AckStore.resolvePendingByNodeKey(context, checked.id)
                    EscalationManager.cancelByEndpointId(context, checked.id)
                    val wasSuppressed = DependencySuppressionStore.clear(context, checked.id)
                    if (!wasSuppressed) {
                        recordTransitionAlert(target, checked, updatedAlerts)
                    }
                    updatedMap.values.filter { it.id != checked.id }.forEach { childChecked ->
                        val oldChild = snapshotEndpoints.find { it.id == childChecked.id } ?: return@forEach
                        val rootDown = if (childChecked.status == ServiceStatus.DOWN) {
                            NodeDependencies.findRootDownParent(childChecked, byId)
                        } else null
                        if (rootDown == null) {
                            val childWasSuppressed = DependencySuppressionStore.clear(context, childChecked.id)
                            if (childChecked.status == ServiceStatus.DOWN && (childWasSuppressed || oldChild.status != ServiceStatus.DOWN)) {
                                recordTransitionAlert(oldChild.copy(status = ServiceStatus.UP), childChecked, updatedAlerts)
                            }
                        }
                    }
                } else if (checked.status == ServiceStatus.DOWN) {
                    val rootDown = NodeDependencies.findRootDownParent(checked, byId)
                    if (rootDown != null) {
                        DependencySuppressionStore.markSuppressed(context, checked.id)
                        Notifier.cancelNodeNotifications(context, checked.id)
                        val oldParent = snapshotEndpoints.find { it.id == rootDown.id }
                        if (oldParent != null && oldParent.status != ServiceStatus.DOWN) {
                            recordTransitionAlert(oldParent, rootDown, updatedAlerts)
                        }
                    } else {
                        DependencySuppressionStore.clear(context, checked.id)
                        recordTransitionAlert(target, checked, updatedAlerts)
                    }
                }
            }

            val finalAlerts = updatedAlerts.take(50)
            alerts = finalAlerts
            persistEndpoints(newList)
            withContext(Dispatchers.IO) {
                storage.saveAlerts(finalAlerts)
            }
            isScanning = false
        }
    }

    DisposableEffect(context) {
        val owner = context as? LifecycleOwner
        if (owner == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    isAppInForeground = true
                } else if (event == Lifecycle.Event.ON_PAUSE) {
                    isAppInForeground = false
                } else if (event == Lifecycle.Event.ON_STOP) {
                    isAppInForeground = false
                    if (settings.biometricLockEnabled) {
                        isAppLocked = true
                    }
                }
                if (event == Lifecycle.Event.ON_RESUME && !isScanning && !isContinuousTicking) {
                    scope.launch {
                        val loaded = withContext(Dispatchers.IO) {
                            val refreshedProfiles = storage.ensureDefaultProfiles(
                                context = context,
                                defaultHomeName = context.getString(R.string.profile_default_home),
                                defaultTestsName = context.getString(R.string.profile_default_tests)
                            )
                            val resolvedActiveId = if (refreshedProfiles.any { it.id == activeProfileId }) {
                                activeProfileId
                            } else {
                                storage.getActiveProfileId(context).let { saved ->
                                    if (refreshedProfiles.any { it.id == saved }) saved else refreshedProfiles.first().id
                                }
                            }
                            val refreshedList = refreshedProfiles.find { it.id == resolvedActiveId }?.endpoints ?: emptyList()
                            val hydrated = hydrateHistory(refreshedList)
                            val loadedAlerts = storage.loadAlerts()
                            val loadedThresholds = storage.loadLatencyThresholds(context)
                            val loadedNet = safeNetInfo()
                            EscalationManager.scheduleNextIfNeeded(context)
                            PocketNocWidgetProvider.updateAllWidgets(context)
                            listOf(refreshedProfiles, resolvedActiveId, hydrated, loadedAlerts, loadedThresholds, loadedNet)
                        }
                        @Suppress("UNCHECKED_CAST")
                        profiles = loaded[0] as List<NetworkProfile>
                        activeProfileId = loaded[1] as String
                        @Suppress("UNCHECKED_CAST")
                        endpoints = loaded[2] as List<Endpoint>
                        @Suppress("UNCHECKED_CAST")
                        alerts = loaded[3] as List<AlertEvent>
                        thresholds = loaded[4] as LatencyThresholds
                        netInfo = loaded[5] as LocalNetworkInfo
                    }
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
    }

    LaunchedEffect(isAppLocked, isAppInForeground) {
        if (isAppLocked && isAppInForeground) {
            if (!BiometricAuthHelper.canAuthenticate(context)) {
                isAppLocked = false
            } else {
                delay(250L)
                BiometricAuthHelper.authenticate(
                    context = context,
                    title = context.getString(R.string.biometric_prompt_title),
                    subtitle = context.getString(R.string.biometric_prompt_subtitle),
                    onSuccess = { isAppLocked = false }
                )
            }
        }
    }

        LaunchedEffect(isAppInForeground, profiles, activeProfileId) {
        if (!isAppInForeground) return@LaunchedEffect
        while (true) {
            val nowMs = System.currentTimeMillis()
            val hasExpired = profiles.any { prof ->
                prof.endpoints.any { ep -> ep.isPaused && MaintenanceWindowStore.isExpired(context, ep.id, nowMs) }
            }
            if (hasExpired) {
                val updatedProfiles = profiles.map { prof ->
                    prof.copy(
                        endpoints = prof.endpoints.map { ep ->
                            if (ep.isPaused && MaintenanceWindowStore.isExpired(context, ep.id, nowMs)) {
                                MaintenanceWindowStore.clear(context, ep.id)
                                ep.copy(isPaused = false)
                            } else {
                                ep
                            }
                        }
                    )
                }
                profiles = updatedProfiles
                val activeUpdated = updatedProfiles.find { it.id == activeProfileId }?.endpoints
                if (activeUpdated != null) {
                    endpoints = activeUpdated
                }
                scope.launch(Dispatchers.IO) {
                    storage.saveProfiles(context, updatedProfiles, activeProfileId)
                    activeUpdated?.let { storage.saveEndpoints(it) }
                    PocketNocWidgetProvider.updateAllWidgets(context)
                }
            }
            delay(15_000L)
        }
    }

LaunchedEffect(
        settings.continuousMonitoringEnabled,
        settings.continuousIntervalSeconds,
        isAppInForeground,
        isAppLocked,
        activeProfileId
    ) {
        if (settings.continuousMonitoringEnabled && isAppInForeground && !isAppLocked) {
            val cadenceMs = settings.continuousIntervalSeconds.coerceIn(2, 60) * 1000L
            while (true) {
                if (endpoints.any { !it.isPaused } && !isScanning && !isContinuousTicking) {
                    performChecks(silent = true)
                }
                delay(cadenceMs)
            }
        }
    }

    LaunchedEffect(
        settings.continuousMonitoringEnabled,
        settings.autoRefreshSeconds,
        endpoints.size,
        isAppInForeground
    ) {
        val intervalSec = settings.autoRefreshSeconds
        if (!settings.continuousMonitoringEnabled && isAppInForeground && intervalSec > 0 && endpoints.any { !it.isPaused }) {
            while (true) {
                delay(intervalSec * 1000L)
                if (!isScanning && !isContinuousTicking && endpoints.any { !it.isPaused }) {
                    runAllChecks()
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    val isHeavyVisualMode = !settings.compactModeEnabled
    val shouldBlurBackdrop = isHeavyVisualMode && (showSettingsDrawer || selectedEndpointId != null)
    val backdropBlurRadius by animateDpAsState(
        targetValue = if (shouldBlurBackdrop) 14.dp else 0.dp,
        animationSpec = tween(durationMillis = 220),
        label = "backdrop_blur_radius"
    )
    val backdropModifier = if (backdropBlurRadius > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.fillMaxSize().blur(backdropBlurRadius)
    } else {
        Modifier.fillMaxSize()
    }
    val openSettingsDrawer = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        netInfo = safeNetInfo()
        if (!settingsHintDismissed) {
            UiHintStore.dismissSettingsHint(context)
            settingsHintDismissed = true
        }
        showSettingsDrawer = true
    }

    val navTabs = remember { NavTab.entries }
    val pagerState = rememberPagerState(
        initialPage = currentTab.ordinal,
        pageCount = { navTabs.size }
    )
    var settledTabIndex by remember { mutableIntStateOf(currentTab.ordinal) }

    LaunchedEffect(pagerState.currentPage) {
        val swipedTab = navTabs.getOrNull(pagerState.currentPage) ?: NavTab.MONITOR
        if (currentTab != swipedTab) {
            currentTab = swipedTab
            if (swipedTab == NavTab.TOOLS) {
                netInfo = safeNetInfo()
            }
            if (swipedTab == NavTab.MONITOR) {
                thresholds = storage.loadLatencyThresholds(context)
            }
        }
    }

    LaunchedEffect(pagerState.isScrollInProgress, pagerState.currentPage) {
        if (!pagerState.isScrollInProgress) {
            settledTabIndex = pagerState.currentPage
        }
    }

    val drawerSwipeConnection = remember {
        object : NestedScrollConnection {
            var rightPullPx = 0f

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (
                    settledTabIndex == 0 &&
                    pagerState.currentPage == 0 &&
                    !showSettingsDrawer &&
                    selectedEndpointId == null
                ) {
                    if (available.x > 0f) {
                        rightPullPx += available.x
                        if (rightPullPx > 88f) {
                            rightPullPx = 0f
                            openSettingsDrawer()
                            return Offset(available.x, 0f)
                        }
                    } else if (available.x < 0f) {
                        rightPullPx = 0f
                    }
                } else {
                    rightPullPx = 0f
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (
                    settledTabIndex == 0 &&
                    pagerState.currentPage == 0 &&
                    !showSettingsDrawer &&
                    selectedEndpointId == null &&
                    (available.x > 520f || rightPullPx > 48f)
                ) {
                    rightPullPx = 0f
                    openSettingsDrawer()
                } else {
                    rightPullPx = 0f
                }
                return Velocity.Zero
            }
        }
    }

    BackHandler(enabled = showSettingsDrawer) {
        showSettingsDrawer = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = backdropModifier) {
    Scaffold(
        containerColor = NocColors.BgDark,
        bottomBar = {
            ModernBottomNavBar(
                currentTab = currentTab,
                alertBadgeCount = alerts.size,
                onSelectTab = { tab ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    scope.launch {
                        pagerState.animateScrollToPage(tab.ordinal)
                    }
                }
            )
        },
        floatingActionButton = {
            if (currentTab == NavTab.MONITOR) {
                FloatingActionButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showAddDialog = true
                    },
                    containerColor = NocColors.NeonPurple,
                    contentColor = Color.White,
                    shape = CircleShape,
                    modifier = Modifier.neonCardGlow(
                        glowColor = NocColors.NeonPurpleVibrant,
                        cornerRadius = 28.dp,
                        glowAlpha = 0.28f
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.add_server_title)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NocColors.BgDark)
                .padding(innerPadding)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(drawerSwipeConnection)
            ) {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !showSettingsDrawer && selectedEndpointId == null,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val activeTab = navTabs[page]
                    when (activeTab) {
                    NavTab.MONITOR -> MonitorTabContent(
                        profiles = profiles,
                        activeProfileId = activeProfileId,
                        endpoints = endpoints,
                        thresholds = thresholds,
                        selectedGroup = selectedGroup,
                        selectedStatusFilter = selectedStatusFilter,
                        searchQuery = searchQuery,
                        isScanning = isScanning,
                        isContinuousActive = settings.continuousMonitoringEnabled && isAppInForeground,
                        failureThreshold = settings.failureThreshold,
                        onSelectProfile = { switchProfile(it) },
                        onAddProfile = { showNewProfileDialog = true },
                        onRequestDeleteProfile = { profilePendingDelete = it },
                        onSelectGroup = { selectedGroup = it },
                        onSelectStatusFilter = { selectedStatusFilter = it },
                        onSearchQueryChange = { searchQuery = it },
                        onVerifyAll = { runAllChecks() },
                        onEndpointClick = { selectedEndpointId = it.id },
                        onQuickCheck = { runSingleCheck(it.id) },
                        onQuickTogglePause = { ep ->
                            if (!ep.isPaused) {
                                pauseTargetEndpoint = ep
                            } else {
                                MaintenanceWindowStore.clear(context, ep.id)
                                persistEndpoints(endpoints.map { if (it.id == ep.id) it.copy(isPaused = false) else it })
                            }
                        },
                        onQuickTogglePin = { ep ->
                            persistEndpoints(endpoints.map { if (it.id == ep.id) it.copy(isPinned = !it.isPinned) else it })
                        },
                        onTogglePauseAll = {
                            val shouldResume = endpoints.all { it.isPaused }
                            MaintenanceWindowStore.clearMany(context, endpoints.map { it.id })
                            if (!shouldResume) {
                                Notifier.cancelNodesNotifications(context, endpoints.map { it.id })
                            }
                            persistEndpoints(endpoints.map { it.copy(isPaused = !shouldResume) })
                        },
                        onOpenSettings = openSettingsDrawer,
                        showSettingsHint = !settingsHintDismissed,
                        onDismissSettingsHint = {
                            UiHintStore.dismissSettingsHint(context)
                            settingsHintDismissed = true
                        }
                    )

                    NavTab.TOOLS -> ToolsTab(
                        netInfo = netInfo,
                        storage = storage,
                        onAddEndpointFromTool = { name, host, port, group, checkType ->
                            val newEndpoint = Endpoint(
                                id = UUID.randomUUID().toString(),
                                name = name,
                                host = host,
                                port = port,
                                group = group,
                                checkType = checkType
                            )
                            persistEndpoints(endpoints + newEndpoint)
                        }
                    )

                    NavTab.HISTORY -> HistoryTab(
                        activeProfileName = profiles.find { it.id == activeProfileId }?.name
                            ?: stringResource(R.string.profile_default_home),
                        endpoints = endpoints,
                        netInfo = netInfo,
                        storage = storage,
                        thresholds = thresholds,
                        alerts = alerts
                    )

                    NavTab.ALERTS -> AlertsTab(
                        alerts = alerts,
                        onClearAlerts = {
                            alerts = emptyList()
                            scope.launch(Dispatchers.IO) {
                                storage.saveAlerts(emptyList())
                            }
                        },
                        endpoints = endpoints
                    )
                }
                }
            }
        }

        pauseTargetEndpoint?.let { target ->
            MaintenancePauseDialog(
                endpointName = target.name,
                onDismiss = { pauseTargetEndpoint = null },
                onConfirm = { resumeAtMs ->
                    Notifier.cancelNodeNotifications(context, target.id)
                    if (resumeAtMs != null) {
                        MaintenanceWindowStore.setResumeAt(context, target.id, resumeAtMs)
                    } else {
                        MaintenanceWindowStore.clear(context, target.id)
                    }
                    persistEndpoints(endpoints.map { if (it.id == target.id) it.copy(isPaused = true) else it })
                    pauseTargetEndpoint = null
                }
            )
        }

        if (showAddDialog) {
            AddEndpointDialog(
                availableParents = NodeDependencies.allowedParents(endpoints, null),
                onDismiss = { showAddDialog = false },
                onConfirm = { name, host, port, group, checkType, notes, expectedKeyword, parentEndpointId ->
                    val newId = UUID.randomUUID().toString()
                    val safeParent = if (parentEndpointId != null && !NodeDependencies.wouldCreateCycle(endpoints, newId, parentEndpointId)) parentEndpointId else null
                    val newEndpoint = Endpoint(
                        id = newId,
                        name = name,
                        host = host,
                        port = port,
                        group = group,
                        checkType = checkType,
                        notes = notes,
                        expectedKeyword = expectedKeyword,
                        parentEndpointId = safeParent
                    )
                    persistEndpoints(endpoints + newEndpoint)
                    showAddDialog = false
                }
            )
        }

        val activeEdit = endpoints.find { it.id == editingEndpointId }
        if (activeEdit != null) {
            AddEndpointDialog(
                initialEndpoint = activeEdit,
                availableParents = NodeDependencies.allowedParents(endpoints, activeEdit.id),
                onDismiss = { editingEndpointId = null },
                onConfirm = { name, host, port, group, checkType, notes, expectedKeyword, parentEndpointId ->
                    val safeParent = if (parentEndpointId != null && !NodeDependencies.wouldCreateCycle(endpoints, activeEdit.id, parentEndpointId)) parentEndpointId else null
                    val updatedList = endpoints.map { ep ->
                        if (ep.id == activeEdit.id) {
                            ep.copy(
                                name = name,
                                host = host,
                                port = port,
                                group = group,
                                checkType = checkType,
                                notes = notes,
                                expectedKeyword = expectedKeyword,
                                parentEndpointId = safeParent
                            )
                        } else ep
                    }
                    persistEndpoints(updatedList)
                    editingEndpointId = null
                }
            )
        }

        if (showNewProfileDialog) {
            var newProfileName by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showNewProfileDialog = false },
                containerColor = NocColors.SurfaceElevated,
                shape = RoundedCornerShape(20.dp),
                title = {
                    Text(
                        text = stringResource(R.string.profile_new_title),
                        color = NocColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    OutlinedTextField(
                        value = newProfileName,
                        onValueChange = { newProfileName = it },
                        label = { Text(stringResource(R.string.profile_name_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NocColors.NeonPurpleLight,
                            unfocusedBorderColor = NocColors.BorderSubtle,
                            focusedTextColor = NocColors.TextPrimary,
                            unfocusedTextColor = NocColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        enabled = newProfileName.isNotBlank(),
                        onClick = {
                            val created = NetworkProfile(
                                id = "profile_${UUID.randomUUID()}",
                                name = newProfileName.trim(),
                                endpoints = emptyList()
                            )
                            val updatedProfiles = profiles + created
                            profiles = updatedProfiles
                            activeProfileId = created.id
                            endpoints = emptyList()
                            selectedGroup = ALL_GROUPS_KEY
                            selectedStatusFilter = StatusFilter.ALL
                            searchQuery = ""
                            scope.launch(Dispatchers.IO) {
                                storage.saveEndpoints(emptyList())
                                storage.saveProfiles(context, updatedProfiles, created.id)
                                PocketNocWidgetProvider.updateAllWidgets(context)
                            }
                            showNewProfileDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonPurple),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.action_create), color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showNewProfileDialog = false }) {
                        Text(stringResource(R.string.action_cancel), color = NocColors.TextSecondary)
                    }
                }
            )
        }

        val pendingDelete = profilePendingDelete
        if (pendingDelete != null && profiles.size > 1) {
            AlertDialog(
                onDismissRequest = { profilePendingDelete = null },
                containerColor = NocColors.SurfaceElevated,
                shape = RoundedCornerShape(20.dp),
                title = {
                    Text(
                        text = stringResource(R.string.profile_delete_title),
                        color = NocColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.profile_delete_message, pendingDelete.name),
                        color = NocColors.TextSecondary
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val remaining = profiles.filterNot { it.id == pendingDelete.id }
                            if (remaining.isNotEmpty()) {
                                profiles = remaining
                                val nextActive = if (activeProfileId == pendingDelete.id) {
                                    remaining.first()
                                } else {
                                    remaining.find { it.id == activeProfileId } ?: remaining.first()
                                }
                                activeProfileId = nextActive.id
                                scope.launch {
                                    val hydrated = withContext(Dispatchers.IO) {
                                        val h = hydrateHistory(nextActive.endpoints)
                                        Notifier.cancelNodesNotifications(context, pendingDelete.endpoints.map { it.id })
                                        storage.saveEndpoints(h)
                                        storage.saveProfiles(context, remaining, nextActive.id)
                                        PocketNocWidgetProvider.updateAllWidgets(context)
                                        h
                                    }
                                    endpoints = hydrated
                                }
                            }
                            profilePendingDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonRed),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.action_delete), color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { profilePendingDelete = null }) {
                        Text(stringResource(R.string.action_cancel), color = NocColors.TextSecondary)
                    }
                }
            )
        }

        val activeDetail = endpoints.find { it.id == selectedEndpointId }
        if (activeDetail != null) {
            var fullDetailHistory by remember(activeDetail.id) { mutableStateOf(activeDetail.history) }
            LaunchedEffect(activeDetail.id, activeDetail.lastChecked, activeDetail.history.size) {
                fullDetailHistory = withContext(Dispatchers.IO) {
                    val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    val samples = storage.loadLatencySamples(context, activeDetail.id)
                    if (samples.isNotEmpty()) {
                        samples.map { s ->
                            CheckRecord(
                                timestamp = timeFmt.format(Date(s.timestampEpochMs)),
                                latencyMs = s.latencyMs,
                                status = s.status,
                                httpCode = s.httpCode
                            )
                        }
                    } else {
                        activeDetail.history
                    }
                }
            }
            val detailById = endpoints.associateBy { it.id }
            val detailParent = activeDetail.parentEndpointId?.let { detailById[it] }
            val detailAffectedBy = if (!activeDetail.isPaused && activeDetail.status == ServiceStatus.DOWN) {
                NodeDependencies.findRootDownParent(activeDetail, detailById)
            } else null
            EndpointDetailDialog(
                endpoint = activeDetail,
                isChecking = isScanning,
                thresholds = thresholds,
                fullHistory = fullDetailHistory,
                parentEndpoint = detailParent,
                affectedByParent = detailAffectedBy,
                onDismiss = { selectedEndpointId = null },
                onCheckSingle = { runSingleCheck(activeDetail.id) },
                onEdit = {
                    selectedEndpointId = null
                    editingEndpointId = activeDetail.id
                },
                onTogglePause = {
                    if (!activeDetail.isPaused) {
                        pauseTargetEndpoint = activeDetail
                    } else {
                        MaintenanceWindowStore.clear(context, activeDetail.id)
                        val toggled = endpoints.map { ep ->
                            if (ep.id == activeDetail.id) ep.copy(isPaused = false) else ep
                        }
                        persistEndpoints(toggled)
                    }
                },
                onTogglePin = {
                    val toggled = endpoints.map { ep ->
                        if (ep.id == activeDetail.id) ep.copy(isPinned = !ep.isPinned) else ep
                    }
                    persistEndpoints(toggled)
                },
                onDelete = {
                    Notifier.cancelNodeNotifications(context, activeDetail.id)
                    DependencySuppressionStore.clear(context, activeDetail.id)
                    persistEndpoints(
                        endpoints
                            .filterNot { it.id == activeDetail.id }
                            .map { if (it.parentEndpointId == activeDetail.id) it.copy(parentEndpointId = null) else it }
                    )
                    selectedEndpointId = null
                }
            )
        }
    }
        }

        AnimatedVisibility(
            visible = showSettingsDrawer,
            enter = fadeIn(animationSpec = tween(200)),
            exit = fadeOut(animationSpec = tween(180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Color.Black.copy(
                            alpha = if (isHeavyVisualMode) 0.42f else 0.62f
                        )
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        showSettingsDrawer = false
                    }
            )
        }

        AnimatedVisibility(
            visible = showSettingsDrawer,
            enter = slideInHorizontally(
                initialOffsetX = { -it },
                animationSpec = tween(durationMillis = 240)
            ) + fadeIn(animationSpec = tween(180)),
            exit = slideOutHorizontally(
                targetOffsetX = { -it },
                animationSpec = tween(durationMillis = 200)
            ) + fadeOut(animationSpec = tween(160)),
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            Surface(
                shape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                color = NocColors.BgDark,
                border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.7f)),
                shadowElevation = 18.dp,
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.74f)
                    .widthIn(min = 270.dp, max = 360.dp)
                    .pointerInput(Unit) {
                        var closeDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { closeDrag = 0f },
                            onDragEnd = { closeDrag = 0f },
                            onDragCancel = { closeDrag = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                if (!change.isConsumed && dragAmount < 0f) {
                                    closeDrag += -dragAmount
                                    if (closeDrag > 72f) {
                                        closeDrag = 0f
                                        showSettingsDrawer = false
                                    }
                                }
                            }
                        )
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PocketNocShieldLogo(
                                size = 24.dp,
                                isScanning = isScanning || (settings.continuousMonitoringEnabled && isAppInForeground)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.tab_settings),
                                color = NocColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showSettingsDrawer = false
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = null,
                                tint = NocColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.55f))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        SettingsTab(
                        settings = settings,
                        thresholds = thresholds,
                        netInfo = netInfo,
                        profiles = profiles,
                        activeProfileId = activeProfileId,
                        storage = storage,
                        onUpdateSettings = { updated ->
                            val themeChanged = updated.themeMode != settings.themeMode
                            val continuousChanged = updated.continuousMonitoringEnabled != settings.continuousMonitoringEnabled
                            settings = updated
                            if (continuousChanged) {
                                if (updated.continuousMonitoringEnabled) {
                                    GuardService.start(context)
                                } else {
                                    GuardService.stop(context)
                                }
                            }
                            scope.launch(Dispatchers.IO) {
                                storage.saveSettings(updated)
                                if (themeChanged) {
                                    PocketNocWidgetProvider.updateAllWidgets(context)
                                }
                            }
                            runCatching {
                                MonitorWorker.schedule(
                                    context = context,
                                    enabled = updated.backgroundAlertsEnabled,
                                    intervalMinutes = updated.backgroundIntervalMinutes
                                )
                            }
                        },
                        onUpdateThresholds = { updated ->
                            thresholds = updated
                            scope.launch(Dispatchers.IO) {
                                storage.saveLatencyThresholds(context, updated)
                            }
                        },
                        onImportEndpoints = { imported ->
                            val merged = endpoints + imported
                            persistEndpoints(merged)
                        },
                        onRestoreFullBackup = { restoredProfiles, restoredActiveId, restoredThresholds, restoredEscalation ->
                            profiles = restoredProfiles
                            val nextActive = restoredProfiles.find { it.id == restoredActiveId }
                                ?: restoredProfiles.first()
                            activeProfileId = nextActive.id
                            selectedGroup = ALL_GROUPS_KEY
                            selectedStatusFilter = StatusFilter.ALL
                            searchQuery = ""
                            if (restoredThresholds != null) {
                                thresholds = restoredThresholds
                            }
                            val nextSettings = if (restoredEscalation != null) {
                                val importedUrl = restoredEscalation.webhookUrl
                                val validUrl = if (
                                    !importedUrl.isNullOrBlank() &&
                                    WebhookUrlValidator.validate(restoredEscalation.webhookProvider, importedUrl).isValid
                                ) importedUrl else settings.escalationWebhookUrl
                                val resolvedChatId = restoredEscalation.webhookChatId
                                    ?.takeIf { it.isNotBlank() }
                                    ?: settings.escalationWebhookChatId
                                settings.copy(
                                    escalationEnabled = restoredEscalation.enabled,
                                    escalationDelayMinutes = restoredEscalation.delayMinutes.coerceIn(1, 1440),
                                    escalationWebhookProvider = restoredEscalation.webhookProvider,
                                    escalationWebhookUrl = validUrl,
                                    escalationWebhookChatId = resolvedChatId
                                )
                            } else null
                            if (nextSettings != null) {
                                settings = nextSettings
                            }
                            scope.launch {
                                val hydrated = withContext(Dispatchers.IO) {
                                    val h = hydrateHistory(nextActive.endpoints)
                                    storage.saveEndpoints(h)
                                    storage.saveProfiles(context, restoredProfiles, nextActive.id)
                                    if (restoredThresholds != null) {
                                        storage.saveLatencyThresholds(context, restoredThresholds)
                                    }
                                    if (nextSettings != null) {
                                        storage.saveSettings(nextSettings)
                                    }
                                    PocketNocWidgetProvider.updateAllWidgets(context)
                                    h
                                }
                                endpoints = hydrated
                            }
                        }
                    )
                    }
                }
            }
        }
    }

    if (isAppLocked) {
        BiometricLockOverlay(
            onUnlockClick = {
                BiometricAuthHelper.authenticate(
                    context = context,
                    title = context.getString(R.string.biometric_prompt_title),
                    subtitle = context.getString(R.string.biometric_prompt_subtitle),
                    onSuccess = { isAppLocked = false }
                )
            }
        )
    }
    }
}

@Composable
private fun ModernBottomNavBar(
    currentTab: NavTab,
    alertBadgeCount: Int,
    onSelectTab: (NavTab) -> Unit
) {
    Surface(
        color = NocColors.NavBarDark,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = NocColors.BorderSubtle.copy(alpha = 0.55f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavTab.entries.forEach { tab ->
                    val selected = currentTab == tab
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) NocColors.NeonPurple.copy(alpha = 0.24f) else Color.Transparent,
                        animationSpec = tween(200),
                        label = "nav_pill_bg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) NocColors.NeonPurpleLight else NocColors.TextMuted,
                        animationSpec = tween(200),
                        label = "nav_content_color"
                    )
                    val interaction = remember { MutableInteractionSource() }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .pressBounce(interaction, 0.94f)
                            .clickable(
                                interactionSource = interaction,
                                indication = null
                            ) { onSelectTab(tab) },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(pillBg)
                                .padding(horizontal = 14.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = stringResource(tab.labelRes),
                                tint = contentColor,
                                modifier = Modifier.size(21.dp)
                            )

                            if (tab == NavTab.ALERTS && alertBadgeCount > 0) {
                                val badgeText = if (alertBadgeCount > 99) "99" else alertBadgeCount.toString()
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 8.dp, y = (-4).dp)
                                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                                        .clip(CircleShape)
                                        .background(NocColors.NeonRed)
                                        .padding(horizontal = 4.dp)
                                ) {
                                    Text(
                                        text = badgeText,
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = 10.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(3.dp))

                        Text(
                            text = stringResource(tab.labelRes),
                            color = if (selected) NocColors.TextPrimary else NocColors.TextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonitorTabContent(
    profiles: List<NetworkProfile>,
    activeProfileId: String,
    endpoints: List<Endpoint>,
    thresholds: LatencyThresholds,
    selectedGroup: String,
    selectedStatusFilter: StatusFilter,
    searchQuery: String,
    isScanning: Boolean,
    isContinuousActive: Boolean,
    failureThreshold: Int,
    onSelectProfile: (String) -> Unit,
    onAddProfile: () -> Unit,
    onRequestDeleteProfile: (NetworkProfile) -> Unit,
    onSelectGroup: (String) -> Unit,
    onSelectStatusFilter: (StatusFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onVerifyAll: () -> Unit,
    onEndpointClick: (Endpoint) -> Unit,
    onQuickCheck: (Endpoint) -> Unit,
    onQuickTogglePause: (Endpoint) -> Unit,
    onQuickTogglePin: (Endpoint) -> Unit,
    onTogglePauseAll: () -> Unit,
    onOpenSettings: () -> Unit = {},
    showSettingsHint: Boolean = false,
    onDismissSettingsHint: () -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    val pullState = rememberPullToRefreshState()
    val hasActiveNodes = endpoints.any { !it.isPaused }

    if (pullState.isRefreshing) {
        LaunchedEffect(Unit) {
            if (hasActiveNodes && !isScanning) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onVerifyAll()
            } else if (!hasActiveNodes) {
                pullState.endRefresh()
            }
        }
    }

    LaunchedEffect(isScanning) {
        if (!isScanning && pullState.isRefreshing) {
            pullState.endRefresh()
        }
    }

    val activeCount = endpoints.count { !it.isPaused && it.status == ServiceStatus.UP }
    val downCount = endpoints.count { !it.isPaused && it.status == ServiceStatus.DOWN }
    val pausedCount = endpoints.count { it.isPaused }
    val warnCount = endpoints.count { ep ->
        !ep.isPaused && ep.status == ServiceStatus.UP &&
            evaluateSeverity(ep.status, ep.latencyMs, thresholds).let {
                it == HealthSeverity.WARNING || it == HealthSeverity.CRITICAL
            }
    }
    val latencies = endpoints.filterNot { it.isPaused }.mapNotNull { it.latencyMs }
    val avgLatency = if (latencies.isNotEmpty()) "${latencies.average().toLong()}ms" else "--"

    val headerDotColor = when {
        isScanning -> NocColors.NeonBlue
        downCount > 0 -> NocColors.NeonRed
        warnCount > 0 -> NocColors.NeonAmber
        activeCount > 0 -> NocColors.NeonMint
        else -> NocColors.TextMuted
    }

    val groups = remember(endpoints) {
        listOf(ALL_GROUPS_KEY) + endpoints.map { it.group }.distinct()
    }
    val query = searchQuery.trim().lowercase()
    val filtered = remember(endpoints, selectedGroup, selectedStatusFilter, query, thresholds) {
        endpoints
            .filter { ep ->
                val groupMatch = selectedGroup == ALL_GROUPS_KEY || selectedGroup !in groups || ep.group == selectedGroup
                val statusMatch = when (selectedStatusFilter) {
                    StatusFilter.ALL -> true
                    StatusFilter.ACTIVE -> !ep.isPaused && ep.status == ServiceStatus.UP
                    StatusFilter.DOWN -> !ep.isPaused && ep.status == ServiceStatus.DOWN
                    StatusFilter.WARNING -> !ep.isPaused && ep.status == ServiceStatus.UP &&
                        evaluateSeverity(ep.status, ep.latencyMs, thresholds).let {
                            it == HealthSeverity.WARNING || it == HealthSeverity.CRITICAL
                        }
                    StatusFilter.PAUSED -> ep.isPaused
                }
                val queryMatch = query.isEmpty() ||
                    ep.name.lowercase().contains(query) ||
                    ep.host.lowercase().contains(query) ||
                    ep.group.lowercase().contains(query) ||
                    ep.notes.lowercase().contains(query)
                groupMatch && statusMatch && queryMatch
            }
            .sortedByDescending { it.isPinned }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsShieldTrigger(
                    isScanning = isScanning || isContinuousActive,
                    onClick = onOpenSettings
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    color = NocColors.TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(6.dp))
                if (isContinuousActive) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = NocColors.GreenTintBg,
                        border = BorderStroke(1.dp, NocColors.NeonMint.copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PulsingStatusDot(
                                color = NocColors.NeonMint,
                                isPulsing = true,
                                dotSize = 5.dp
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = stringResource(R.string.badge_live),
                                color = NocColors.NeonMint,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    PulsingStatusDot(
                        color = headerDotColor,
                        isPulsing = isScanning || downCount > 0 || activeCount > 0,
                        dotSize = 7.dp
                    )
                }
            }

            val verifyInteraction = remember { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(50),
                color = if (hasActiveNodes && !isScanning) NocColors.PurpleTintBg else NocColors.SurfaceElevated,
                border = BorderStroke(
                    1.dp,
                    if (hasActiveNodes && !isScanning) NocColors.NeonPurpleLight.copy(alpha = 0.65f)
                    else NocColors.BorderSubtle
                ),
                modifier = Modifier
                    .pressBounce(verifyInteraction, 0.95f)
                    .clickable(
                        interactionSource = verifyInteraction,
                        indication = LocalIndication.current,
                        enabled = hasActiveNodes && !isScanning
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onVerifyAll()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = NocColors.NeonPurpleLight,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            tint = if (hasActiveNodes) NocColors.NeonPurpleLight else NocColors.TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isScanning) stringResource(R.string.action_scanning) else stringResource(R.string.action_verify),
                        color = if (hasActiveNodes) NocColors.TextPrimary else NocColors.TextMuted,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        }
        if (showSettingsHint) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsDrawerHintBanner(
                onOpen = onOpenSettings,
                onDismiss = onDismissSettingsHint
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clipToBounds()
                .nestedScroll(pullState.nestedScrollConnection)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 2.dp, bottom = 92.dp)
            ) {
                item(key = "profiles_bar") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(profiles, key = { it.id }) { profile ->
                            val isSelected = profile.id == activeProfileId
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isSelected) NocColors.PurpleTintBg else NocColors.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) NocColors.NeonPurpleVibrant else NocColors.BorderSubtle.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier.clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectProfile(profile.id)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(NocColors.NeonPurpleVibrant)
                                        )
                                        Spacer(modifier = Modifier.width(7.dp))
                                    }
                                    Text(
                                        text = profile.name,
                                        color = if (isSelected) NocColors.TextPrimary else NocColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    if (isSelected && profiles.size > 1) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = stringResource(R.string.action_delete),
                                            tint = NocColors.NeonPurpleLight,
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable { onRequestDeleteProfile(profile) }
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "profile_add_btn") {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = NocColors.SurfaceCard,
                                border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.75f)),
                                modifier = Modifier.clickable { onAddProfile() }
                            ) {
                                Text(
                                    text = "+ " + stringResource(R.string.profile_add),
                                    color = NocColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                item(key = "kpi_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ModernKpiCard(
                            dotColor = NocColors.NeonMint,
                            title = stringResource(R.string.status_active),
                            value = activeCount.toString(),
                            subtitle = stringResource(R.string.kpi_endpoints_up),
                            badgeText = null,
                            badgeColor = NocColors.NeonMint,
                            modifier = Modifier.weight(1f)
                        )
                        ModernKpiCard(
                            dotColor = NocColors.NeonRed,
                            title = if (downCount == 1) stringResource(R.string.status_down) else stringResource(R.string.status_downs),
                            value = downCount.toString(),
                            subtitle = stringResource(R.string.kpi_unreachable),
                            badgeText = if (downCount > 0) stringResource(R.string.badge_crit) else null,
                            badgeColor = NocColors.NeonRed,
                            modifier = Modifier.weight(1f)
                        )
                        ModernKpiCard(
                            dotColor = NocColors.NeonAmber,
                            title = stringResource(R.string.status_latency),
                            value = avgLatency,
                            subtitle = stringResource(R.string.kpi_avg_ping),
                            badgeText = null,
                            badgeColor = NocColors.NeonBlue,
                            modifier = Modifier.weight(1.08f)
                        )
                    }
                }

                if (endpoints.isNotEmpty()) {
                    item(key = "search_bar") {
                        val allPaused = endpoints.isNotEmpty() && endpoints.all { it.isPaused }
                        val pauseAllInteraction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.search_nodes_hint),
                                        color = NocColors.TextMuted,
                                        fontSize = 13.sp
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = NocColors.TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = if (searchQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { onSearchQueryChange("") }) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = null,
                                                tint = NocColors.TextSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                } else null,
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = NocColors.NeonPurpleLight,
                                    unfocusedBorderColor = NocColors.BorderSubtle.copy(alpha = 0.7f),
                                    focusedContainerColor = NocColors.SurfaceCard,
                                    unfocusedContainerColor = NocColors.SurfaceCard,
                                    focusedTextColor = NocColors.TextPrimary,
                                    unfocusedTextColor = NocColors.TextPrimary
                                ),
                                modifier = Modifier.weight(1f)
                            )

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (allPaused) NocColors.GreenTintBg else NocColors.AmberTintBg.copy(alpha = 0.65f),
                                border = BorderStroke(
                                    1.dp,
                                    if (allPaused) NocColors.NeonMint.copy(alpha = 0.65f)
                                    else NocColors.NeonAmber.copy(alpha = 0.55f)
                                ),
                                modifier = Modifier
                                    .size(54.dp)
                                    .pressBounce(pauseAllInteraction, 0.94f)
                                    .clickable(
                                        interactionSource = pauseAllInteraction,
                                        indication = LocalIndication.current
                                    ) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onTogglePauseAll()
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (allPaused) Icons.Outlined.PlayCircleOutline else Icons.Outlined.PauseCircleOutline,
                                        contentDescription = stringResource(if (allPaused) R.string.action_resume_all else R.string.action_pause_all),
                                        tint = if (allPaused) NocColors.NeonMint else NocColors.NeonAmber,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }

                    item(key = "status_filters") {
                        val filterItems = buildList {
                            add(StatusFilter.ALL to (stringResource(R.string.filter_status_all) + " (" + endpoints.size + ")"))
                            add(StatusFilter.ACTIVE to (stringResource(R.string.filter_status_active) + " (" + activeCount + ")"))
                            add(StatusFilter.DOWN to (stringResource(R.string.filter_status_down) + " (" + downCount + ")"))
                            add(StatusFilter.WARNING to (stringResource(R.string.filter_status_warning) + " (" + warnCount + ")"))
                            if (pausedCount > 0 || selectedStatusFilter == StatusFilter.PAUSED) {
                                add(StatusFilter.PAUSED to (stringResource(R.string.filter_status_paused) + " (" + pausedCount + ")"))
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(filterItems) { (filter, label) ->
                                val isSelected = selectedStatusFilter == filter
                                val accent = when (filter) {
                                    StatusFilter.ALL -> NocColors.NeonPurpleVibrant
                                    StatusFilter.ACTIVE -> NocColors.NeonMint
                                    StatusFilter.DOWN -> NocColors.NeonRed
                                    StatusFilter.WARNING -> NocColors.NeonAmber
                                    StatusFilter.PAUSED -> NocColors.TextSecondary
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (isSelected) accent.copy(alpha = 0.24f) else NocColors.SurfaceCard,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) accent else NocColors.BorderSubtle.copy(alpha = 0.7f)
                                    ),
                                    modifier = Modifier.clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectStatusFilter(filter)
                                    }
                                ) {
                                    Text(
                                        text = label,
                                        color = if (isSelected) NocColors.TextPrimary else NocColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (groups.size > 2) {
                    item(key = "group_filters") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(groups) { grp ->
                                val isSelected = selectedGroup == grp
                                val chipLabel = if (grp == ALL_GROUPS_KEY) stringResource(R.string.filter_all) else grp
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (isSelected) NocColors.NeonPurple.copy(alpha = 0.30f) else NocColors.SurfaceCard,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) NocColors.NeonPurpleLight else NocColors.BorderSubtle.copy(alpha = 0.6f)
                                    ),
                                    modifier = Modifier.clickable { onSelectGroup(grp) }
                                ) {
                                    Text(
                                        text = chipLabel,
                                        color = if (isSelected) NocColors.TextPrimary else NocColors.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (endpoints.isEmpty()) {
                    item(key = "empty_servers") {
                        Spacer(modifier = Modifier.height(16.dp))
                        EmptyStateCard(
                            title = stringResource(R.string.empty_servers_title),
                            subtitle = stringResource(R.string.empty_servers_subtitle)
                        )
                    }
                } else if (filtered.isEmpty()) {
                    item(key = "empty_filter") {
                        Spacer(modifier = Modifier.height(16.dp))
                        EmptyStateCard(
                            title = stringResource(R.string.empty_filter_title),
                            subtitle = stringResource(R.string.empty_filter_subtitle)
                        )
                    }
                } else {
                    val endpointsById = endpoints.associateBy { it.id }
                    itemsIndexed(filtered, key = { _, ep -> ep.id }) { idx, ep ->
                        val affectedByParentName = if (!ep.isPaused && ep.status == ServiceStatus.DOWN) {
                            NodeDependencies.findRootDownParent(ep, endpointsById)?.name
                        } else null
                        EndpointCard(
                            endpoint = ep,
                            thresholds = thresholds,
                            failureThreshold = failureThreshold,
                            animationIndex = idx,
                            affectedByParentName = affectedByParentName,
                            onClick = { onEndpointClick(ep) },
                            onQuickCheck = { onQuickCheck(ep) },
                            onQuickTogglePause = { onQuickTogglePause(ep) },
                            onQuickTogglePin = { onQuickTogglePin(ep) }
                        )
                    }
                }
            }

            PullToRefreshContainer(
                state = pullState,
                modifier = Modifier.align(Alignment.TopCenter),
                containerColor = NocColors.SurfaceElevated,
                contentColor = NocColors.NeonPurpleLight
            )
        }
    }
}

@Composable
private fun ModernKpiCard(
    dotColor: Color,
    title: String,
    value: String,
    subtitle: String,
    badgeText: String?,
    badgeColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NocColors.SurfaceCard,
        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.72f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    color = NocColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    color = NocColors.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (badgeText != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor.copy(alpha = 0.22f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeText,
                            color = badgeColor,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = subtitle,
                color = NocColors.TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EndpointCard(
    endpoint: Endpoint,
    thresholds: LatencyThresholds,
    failureThreshold: Int,
    animationIndex: Int,
    affectedByParentName: String? = null,
    onClick: () -> Unit,
    onQuickCheck: () -> Unit,
    onQuickTogglePause: () -> Unit,
    onQuickTogglePin: () -> Unit
) {
    if (NocColors.isCompactMode) {
        CompactEndpointRow(
            endpoint = endpoint,
            thresholds = thresholds,
            failureThreshold = failureThreshold,
            affectedByParentName = affectedByParentName,
            onClick = onClick
        )
        return
    }

    val haptics = LocalHapticFeedback.current
    var showQuickMenu by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    val severity = evaluateSeverity(endpoint.status, endpoint.latencyMs, thresholds)
    val statusColor = when {
        endpoint.isPaused -> NocColors.TextMuted
        affectedByParentName != null -> NocColors.NeonAmber
        endpoint.status == ServiceStatus.CHECKING -> NocColors.NeonBlue
        endpoint.status == ServiceStatus.UNKNOWN -> NocColors.TextMuted
        endpoint.status == ServiceStatus.DOWN -> NocColors.NeonRed
        else -> when (severity) {
            HealthSeverity.OK -> NocColors.NeonMint
            HealthSeverity.WARNING -> NocColors.NeonAmber
            HealthSeverity.CRITICAL -> NocColors.NeonRed
            HealthSeverity.UNKNOWN -> NocColors.TextMuted
        }
    }

    val cardBg = when {
        endpoint.isPaused -> NocColors.SurfaceCard.copy(alpha = 0.72f)
        affectedByParentName != null -> NocColors.AmberTintBg.copy(alpha = 0.58f)
        endpoint.status == ServiceStatus.DOWN -> NocColors.RedTintBg.copy(alpha = 0.72f)
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.CRITICAL -> NocColors.RedTintBg.copy(alpha = 0.52f)
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.WARNING -> NocColors.AmberTintBg.copy(alpha = 0.58f)
        endpoint.status == ServiceStatus.UP -> NocColors.GreenTintBg.copy(alpha = 0.42f)
        else -> NocColors.SurfaceCard
    }

    val glowAlpha = when {
        endpoint.isPaused || endpoint.status == ServiceStatus.UNKNOWN -> 0f
        endpoint.status == ServiceStatus.DOWN -> 0.26f
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.WARNING -> 0.22f
        endpoint.status == ServiceStatus.UP -> 0.16f
        else -> 0.14f
    }

    val borderAlpha = when {
        endpoint.isPaused -> 0.42f
        endpoint.status == ServiceStatus.DOWN -> 0.78f
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.WARNING -> 0.72f
        endpoint.status == ServiceStatus.UP -> 0.58f
        endpoint.isPinned -> 0.55f
        else -> 0.45f
    }

    val pulseAlpha = if (!endpoint.isPaused && endpoint.status == ServiceStatus.CHECKING) {
        val transition = rememberInfiniteTransition(label = "checking_pulse")
        transition.animateFloat(
            initialValue = 0.30f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_alpha"
        ).value
    } else {
        1f
    }

    val statusIcon = when {
        endpoint.isPaused -> Icons.Outlined.PauseCircleOutline
        endpoint.status == ServiceStatus.DOWN -> Icons.Outlined.ErrorOutline
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.WARNING -> Icons.Outlined.WarningAmber
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.CRITICAL -> Icons.Outlined.ErrorOutline
        endpoint.status == ServiceStatus.UP -> Icons.Outlined.CheckCircle
        else -> Icons.Outlined.ShowChart
    }

    val uptimeLabel = remember(endpoint.history) {
        if (endpoint.history.isEmpty()) {
            null
        } else {
            val up = endpoint.history.count { it.status == ServiceStatus.UP }
            val pct = (up * 100) / endpoint.history.size
            "$pct%"
        }
    }

    val metricPrimary = when {
        endpoint.isPaused -> MaintenanceWindowStore.formatPausedLabel(LocalContext.current, endpoint.id)
        endpoint.status == ServiceStatus.UP -> {
            val ms = "${endpoint.latencyMs ?: 0}ms"
            if (uptimeLabel != null) ms + " | " + uptimeLabel else ms
        }
        endpoint.status == ServiceStatus.DOWN -> {
            val base = when {
                endpoint.keywordMatched == false && endpoint.expectedKeyword.isNotBlank() ->
                    stringResource(R.string.badge_keyword_miss)
                endpoint.httpCode != null -> "HTTP ${endpoint.httpCode}"
                else -> "DOWN"
            }
            if (uptimeLabel != null) base + " | " + uptimeLabel else base
        }
        endpoint.status == ServiceStatus.CHECKING -> "..."
        else -> stringResource(R.string.status_ready)
    }

    val showCritPill = !endpoint.isPaused && affectedByParentName == null &&
        (endpoint.status == ServiceStatus.DOWN || (endpoint.status == ServiceStatus.UP && severity == HealthSeverity.CRITICAL))

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .staggeredFadeSlide(animationIndex)
            .pressBounce(interactionSource, 0.975f)
            .neonCardGlow(
                glowColor = statusColor,
                cornerRadius = 18.dp,
                glowAlpha = glowAlpha
            )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = { onClick() },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showQuickMenu = true
                    }
                ),
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            border = BorderStroke(
                width = if (glowAlpha > 0f) 1.2.dp else 1.dp,
                color = if (glowAlpha > 0f) statusColor.copy(alpha = borderAlpha)
                else NocColors.BorderSubtle.copy(alpha = 0.65f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .alpha(pulseAlpha)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.18f))
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = endpoint.name,
                                color = if (endpoint.isPaused) NocColors.TextSecondary else NocColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!endpoint.isPaused && endpoint.status == ServiceStatus.DOWN && affectedByParentName == null) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(NocColors.NeonRed.copy(alpha = 0.24f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.badge_offline),
                                        color = NocColors.NeonRed,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (endpoint.isPinned) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Outlined.PushPin,
                                    contentDescription = stringResource(R.string.badge_pinned),
                                    tint = NocColors.NeonPurpleLight,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(3.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${endpoint.host}:${endpoint.port}",
                                color = NocColors.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(NocColors.SurfaceElevated)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = endpoint.group.uppercase(Locale.getDefault()),
                                    color = NocColors.TextSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 8.sp,
                                    maxLines = 1
                                )
                            }
                            val sslDays = endpoint.sslDaysRemaining
                            if (endpoint.checkType == CheckType.HTTPS && sslDays != null && sslDays <= 30L) {
                                val sslAccent = if (sslDays <= 14L) NocColors.NeonRed else NocColors.NeonAmber
                                Spacer(modifier = Modifier.width(5.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(sslAccent.copy(alpha = 0.22f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = if (sslDays < 0L) {
                                            stringResource(R.string.badge_ssl_expired)
                                        } else {
                                            stringResource(R.string.badge_ssl_days, sslDays)
                                        },
                                        color = sslAccent,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (!endpoint.isPaused && endpoint.status != ServiceStatus.DOWN && endpoint.consecutiveFailures > 0 && failureThreshold > 1) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(NocColors.NeonAmber.copy(alpha = 0.24f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.badge_retry_count, endpoint.consecutiveFailures, failureThreshold),
                                        color = NocColors.NeonAmber,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        if (affectedByParentName != null) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.dep_affected_by, affectedByParentName),
                                color = NocColors.NeonAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (endpoint.notes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = endpoint.notes,
                                color = NocColors.TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!endpoint.isPaused) {
                    Spacer(modifier = Modifier.width(8.dp))
                    EndpointSparkline(
                        history = endpoint.history.takeLast(10),
                        thresholds = thresholds,
                        modifier = Modifier
                            .width(44.dp)
                            .height(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = metricPrimary,
                        color = statusColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    if (showCritPill) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(NocColors.NeonRed.copy(alpha = 0.24f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.badge_crit),
                                color = NocColors.NeonRed,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.label_last_seen, endpoint.lastChecked),
                            color = NocColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        DropdownMenu(
            expanded = showQuickMenu,
            onDismissRequest = { showQuickMenu = false },
            modifier = Modifier.background(NocColors.SurfaceElevated)
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_test), color = NocColors.TextPrimary) },
                onClick = {
                    showQuickMenu = false
                    onQuickCheck()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(if (endpoint.isPaused) R.string.action_resume else R.string.action_pause),
                        color = NocColors.NeonAmber
                    )
                },
                onClick = {
                    showQuickMenu = false
                    onQuickTogglePause()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(if (endpoint.isPinned) R.string.action_unpin else R.string.action_pin),
                        color = NocColors.NeonPurpleLight
                    )
                },
                onClick = {
                    showQuickMenu = false
                    onQuickTogglePin()
                }
            )
        }
    }
}

@Composable
private fun EndpointSparkline(
    history: List<CheckRecord>,
    thresholds: LatencyThresholds,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val slotCount = 10
        val gap = 2.dp.toPx()
        val barWidth = ((size.width - gap * (slotCount - 1)) / slotCount).coerceAtLeast(2.dp.toPx())
        val corner = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
        val maxLat = (history.mapNotNull { it.latencyMs }.maxOrNull() ?: 100L).coerceAtLeast(20L).toFloat()
        val startOffset = (slotCount - history.size).coerceAtLeast(0)

        for (slot in 0 until slotCount) {
            val x = slot * (barWidth + gap)
            drawRoundRect(
                color = NocColors.TrackDark,
                topLeft = Offset(x, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = corner
            )
        }

        history.forEachIndexed { idx, rec ->
            val slotIndex = startOffset + idx
            if (slotIndex !in 0 until slotCount) return@forEachIndexed
            val x = slotIndex * (barWidth + gap)
            val isUp = rec.status == ServiceStatus.UP && rec.latencyMs != null
            val sev = evaluateSeverity(rec.status, rec.latencyMs, thresholds)
            val barColor = when {
                !isUp -> NocColors.NeonRed
                sev == HealthSeverity.CRITICAL -> NocColors.NeonRed
                sev == HealthSeverity.WARNING -> NocColors.NeonAmber
                else -> NocColors.NeonMint
            }
            val barHeight = if (isUp) {
                val ratio = (rec.latencyMs!!.toFloat() / maxLat).coerceIn(0.24f, 1f)
                size.height * ratio
            } else {
                size.height * 0.28f
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = corner
            )
        }
    }
}

@Composable
private fun CompactEndpointRow(
    endpoint: Endpoint,
    thresholds: LatencyThresholds,
    failureThreshold: Int,
    affectedByParentName: String? = null,
    onClick: () -> Unit
) {
    val sev = evaluateSeverity(endpoint.status, endpoint.latencyMs, thresholds)
    val accent = when {
        endpoint.isPaused -> NocColors.TextMuted
        affectedByParentName != null -> NocColors.NeonAmber
        endpoint.status == ServiceStatus.DOWN || sev == HealthSeverity.CRITICAL -> NocColors.NeonRed
        sev == HealthSeverity.WARNING -> NocColors.NeonAmber
        endpoint.status == ServiceStatus.UP -> NocColors.NeonMint
        else -> NocColors.TextSecondary
    }
    val metricText = when {
        endpoint.isPaused -> MaintenanceWindowStore.formatPausedLabel(LocalContext.current, endpoint.id)
        endpoint.status == ServiceStatus.DOWN -> stringResource(R.string.status_down)
        endpoint.status == ServiceStatus.CHECKING -> "..."
        else -> endpoint.latencyMs?.let { "${it} ms" } ?: "--"
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NocColors.SurfaceCard,
        border = BorderStroke(1.dp, accent.copy(alpha = if (endpoint.isPaused) 0.35f else 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = endpoint.name,
                            color = NocColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!endpoint.isPaused && endpoint.status != ServiceStatus.DOWN && endpoint.consecutiveFailures > 0 && failureThreshold > 1) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(NocColors.NeonAmber.copy(alpha = 0.22f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.badge_retry_count, endpoint.consecutiveFailures, failureThreshold),
                                    color = NocColors.NeonAmber,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    if (affectedByParentName != null) {
                        Text(
                            text = stringResource(R.string.dep_affected_by, affectedByParentName),
                            color = NocColors.NeonAmber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${endpoint.host}:${endpoint.port} • ${endpoint.checkType.name}",
                        color = NocColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = metricText,
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

