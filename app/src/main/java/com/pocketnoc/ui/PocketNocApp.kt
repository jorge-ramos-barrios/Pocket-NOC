package com.pocketnoc.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
import com.pocketnoc.data.saveProfiles
import com.pocketnoc.data.loadLatencyThresholds
import com.pocketnoc.data.saveLatencyThresholds
import com.pocketnoc.data.loadLatencySamples
import com.pocketnoc.data.getActiveProfileId
import com.pocketnoc.data.hydrateEndpointsHistory
import com.pocketnoc.data.ensureDefaultProfiles
import com.pocketnoc.data.appendLatencySample
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.LocalNetworkInfo
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.evaluateSeverity
import com.pocketnoc.model.NetworkProfile
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.CheckRecord
import com.pocketnoc.network.NetworkMonitor
import com.pocketnoc.worker.MonitorWorker
import com.pocketnoc.widget.PocketNocWidgetProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private enum class NavTab(val labelRes: Int, val icon: ImageVector) {
    MONITOR(R.string.tab_monitor, Icons.Outlined.ShowChart),
    TOOLS(R.string.tab_tools, Icons.Outlined.Build),
    HISTORY(R.string.tab_history, Icons.Outlined.History),
    ALERTS(R.string.tab_alerts, Icons.Outlined.Notifications),
    SETTINGS(R.string.tab_settings, Icons.Outlined.Settings)
}

private const val ALL_GROUPS_KEY = "__ALL__"

private enum class StatusFilter {
    ALL,
    DOWN,
    WARNING,
    PAUSED
}

@Composable
fun PocketNocApp(storage: NocStorage) {
    val context = LocalContext.current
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
    var profiles by remember { mutableStateOf(initialProfiles) }
    var activeProfileId by remember { mutableStateOf(initialActiveProfileId) }
    var endpoints by remember { mutableStateOf(initialEndpoints) }
    var alerts by remember { mutableStateOf(storage.loadAlerts()) }
    var settings by remember { mutableStateOf(storage.loadSettings()) }
    var thresholds by remember { mutableStateOf(storage.loadLatencyThresholds(context)) }
    var netInfo by remember { mutableStateOf(safeNetInfo()) }

    var isScanning by remember { mutableStateOf(false) }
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
        storage.saveEndpoints(newList)
        val updatedProfiles = profiles.map { profile ->
            if (profile.id == activeProfileId) profile.copy(endpoints = newList) else profile
        }
        profiles = updatedProfiles
        storage.saveProfiles(context, updatedProfiles, activeProfileId)
        PocketNocWidgetProvider.updateAllWidgets(context)
    }

    fun switchProfile(targetId: String) {
        if (targetId == activeProfileId) return
        val target = profiles.find { it.id == targetId } ?: return
        val hydrated = hydrateHistory(target.endpoints)
        activeProfileId = target.id
        endpoints = hydrated
        selectedGroup = ALL_GROUPS_KEY
        selectedStatusFilter = StatusFilter.ALL
        searchQuery = ""
        storage.saveEndpoints(hydrated)
        storage.saveProfiles(context, profiles, activeProfileId)
        PocketNocWidgetProvider.updateAllWidgets(context)
    }

    fun recordTransitionAlert(previous: Endpoint, updated: Endpoint, currentAlerts: MutableList<AlertEvent>) {
        val now = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        if (previous.status != ServiceStatus.DOWN && updated.status == ServiceStatus.DOWN) {
            val msg = updated.httpCode?.let {
                context.getString(R.string.alert_down_http, it)
            } ?: context.getString(R.string.alert_down_timeout)
            currentAlerts.add(
                0,
                AlertEvent(
                    id = UUID.randomUUID().toString(),
                    endpointName = updated.name,
                    hostInfo = "${updated.host}:${updated.port}",
                    message = msg,
                    timestamp = now,
                    isDown = true
                )
            )
        } else if (previous.status == ServiceStatus.DOWN && updated.status == ServiceStatus.UP) {
            currentAlerts.add(
                0,
                AlertEvent(
                    id = UUID.randomUUID().toString(),
                    endpointName = updated.name,
                    hostInfo = "${updated.host}:${updated.port}",
                    message = context.getString(R.string.alert_recovered, updated.latencyMs ?: 0L),
                    timestamp = now,
                    isDown = false
                )
            )
        }
    }

    fun runAllChecks() {
        if (endpoints.none { !it.isPaused } || isScanning) return
        scope.launch {
            isScanning = true
            netInfo = safeNetInfo()
            thresholds = storage.loadLatencyThresholds(context)
            val snapshot = endpoints
            endpoints = snapshot.map { if (it.isPaused) it else it.copy(status = ServiceStatus.CHECKING) }

            val updatedAlerts = alerts.toMutableList()
            val results = snapshot.map { ep ->
                if (ep.isPaused) {
                    ep
                } else {
                    val checked = NetworkMonitor.checkEndpoint(ep, settings.timeoutMs)
                    recordTransitionAlert(ep, checked, updatedAlerts)
                    storage.appendLatencySample(
                        context = context,
                        endpointId = checked.id,
                        sample = LatencySample(
                            timestampEpochMs = System.currentTimeMillis(),
                            latencyMs = checked.latencyMs,
                            status = checked.status,
                            httpCode = checked.httpCode
                        ),
                        maxSamples = 200
                    )
                    checked
                }
            }

            persistEndpoints(results)
            alerts = updatedAlerts.take(50)
            storage.saveAlerts(alerts)
            isScanning = false
        }
    }

    fun runSingleCheck(id: String) {
        val target = endpoints.find { it.id == id } ?: return
        scope.launch {
            isScanning = true
            thresholds = storage.loadLatencyThresholds(context)
            endpoints = endpoints.map { if (it.id == id) it.copy(status = ServiceStatus.CHECKING) else it }
            val checked = NetworkMonitor.checkEndpoint(target, settings.timeoutMs)
            val updatedAlerts = alerts.toMutableList()
            if (!target.isPaused) recordTransitionAlert(target, checked, updatedAlerts)
            storage.appendLatencySample(
                context = context,
                endpointId = checked.id,
                sample = LatencySample(
                    timestampEpochMs = System.currentTimeMillis(),
                    latencyMs = checked.latencyMs,
                    status = checked.status,
                    httpCode = checked.httpCode
                ),
                maxSamples = 200
            )

            val newList = endpoints.map { if (it.id == id) checked else it }
            persistEndpoints(newList)
            alerts = updatedAlerts.take(50)
            storage.saveAlerts(alerts)
            isScanning = false
        }
    }

    DisposableEffect(context) {
        val owner = context as? LifecycleOwner
        if (owner == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME && !isScanning) {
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
                    profiles = refreshedProfiles
                    activeProfileId = resolvedActiveId
                    endpoints = hydrateHistory(refreshedList)
                    alerts = storage.loadAlerts()
                    thresholds = storage.loadLatencyThresholds(context)
                    netInfo = safeNetInfo()
                    PocketNocWidgetProvider.updateAllWidgets(context)
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
    }

    LaunchedEffect(settings.autoRefreshSeconds, endpoints.size) {
        if (settings.autoRefreshSeconds > 0 && endpoints.isNotEmpty()) {
            while (true) {
                delay(settings.autoRefreshSeconds * 1000L)
                runAllChecks()
            }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = NocColors.NeonPurple,
            background = NocColors.BgDark,
            surface = NocColors.SurfaceDark,
            onPrimary = Color.White,
            onBackground = NocColors.TextPrimary,
            onSurface = NocColors.TextPrimary
        )
    ) {
        Scaffold(
            containerColor = NocColors.BgDark,
            floatingActionButton = {
                if (currentTab == NavTab.MONITOR) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(NocColors.LogoGradient)
                            .clickable { showAddDialog = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            },
            bottomBar = {
                Surface(
                    color = NocColors.NavBarDark,
                    border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NavTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        currentTab = tab
                                        if (tab == NavTab.SETTINGS || tab == NavTab.TOOLS) {
                                            netInfo = safeNetInfo()
                                        }
                                        if (tab == NavTab.MONITOR) {
                                            thresholds = storage.loadLatencyThresholds(context)
                                        }
                                    }
                                    .padding(horizontal = 2.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = stringResource(tab.labelRes),
                                    tint = if (selected) NocColors.NeonPurpleLight else NocColors.TextMuted,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = stringResource(tab.labelRes),
                                    color = if (selected) NocColors.NeonPurpleLight else NocColors.TextMuted,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) NocColors.NeonPurpleLight else Color.Transparent)
                                )
                            }
                        }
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
                Crossfade(
                    targetState = currentTab,
                    animationSpec = tween(durationMillis = 220),
                    label = "main_tab_crossfade"
                ) { activeTab ->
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
                        onSelectProfile = { switchProfile(it) },
                        onAddProfile = { showNewProfileDialog = true },
                        onRequestDeleteProfile = { profilePendingDelete = it },
                        onSelectGroup = { selectedGroup = it },
                        onSelectStatusFilter = { selectedStatusFilter = it },
                        onSearchQueryChange = { searchQuery = it },
                        onVerifyAll = { runAllChecks() },
                        onEndpointClick = { selectedEndpointId = it.id }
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
                        thresholds = thresholds
                    )

                    NavTab.ALERTS -> AlertsTab(
                        alerts = alerts,
                        onClearAlerts = {
                            alerts = emptyList()
                            storage.saveAlerts(emptyList())
                        }
                    )

                    NavTab.SETTINGS -> SettingsTab(
                        settings = settings,
                        thresholds = thresholds,
                        netInfo = netInfo,
                        profiles = profiles,
                        activeProfileId = activeProfileId,
                        storage = storage,
                        onUpdateSettings = { updated ->
                            settings = updated
                            storage.saveSettings(updated)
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
                            storage.saveLatencyThresholds(context, updated)
                        },
                        onImportEndpoints = { imported ->
                            val merged = endpoints + imported
                            persistEndpoints(merged)
                        },
                        onRestoreFullBackup = { restoredProfiles, restoredActiveId, restoredThresholds ->
                            profiles = restoredProfiles
                            val nextActive = restoredProfiles.find { it.id == restoredActiveId }
                                ?: restoredProfiles.first()
                            val hydrated = hydrateHistory(nextActive.endpoints)
                            activeProfileId = nextActive.id
                            endpoints = hydrated
                            selectedGroup = ALL_GROUPS_KEY
                            selectedStatusFilter = StatusFilter.ALL
                            searchQuery = ""
                            storage.saveEndpoints(hydrated)
                            storage.saveProfiles(context, restoredProfiles, activeProfileId)
                            PocketNocWidgetProvider.updateAllWidgets(context)
                            if (restoredThresholds != null) {
                                thresholds = restoredThresholds
                                storage.saveLatencyThresholds(context, restoredThresholds)
                            }
                        }
                    )
                    }
                }
            }
        }

        if (showAddDialog) {
            AddEndpointDialog(
                onDismiss = { showAddDialog = false },
                onConfirm = { name, host, port, group, checkType, notes ->
                    val newEndpoint = Endpoint(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        host = host,
                        port = port,
                        group = group,
                        checkType = checkType,
                        notes = notes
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
                onDismiss = { editingEndpointId = null },
                onConfirm = { name, host, port, group, checkType, notes ->
                    val updatedList = endpoints.map { ep ->
                        if (ep.id == activeEdit.id) {
                            ep.copy(
                                name = name,
                                host = host,
                                port = port,
                                group = group,
                                checkType = checkType,
                                notes = notes
                            )
                        } else {
                            ep
                        }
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
                containerColor = NocColors.SurfaceDark,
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
                            storage.saveEndpoints(emptyList())
                            storage.saveProfiles(context, updatedProfiles, activeProfileId)
                            showNewProfileDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonPurple)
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
                containerColor = NocColors.SurfaceDark,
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
                                val hydrated = hydrateHistory(nextActive.endpoints)
                                activeProfileId = nextActive.id
                                endpoints = hydrated
                                storage.saveEndpoints(hydrated)
                                storage.saveProfiles(context, remaining, activeProfileId)
                            }
                            profilePendingDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonRed)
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
            EndpointDetailDialog(
                endpoint = activeDetail,
                isChecking = isScanning,
                thresholds = thresholds,
                onDismiss = { selectedEndpointId = null },
                onCheckSingle = { runSingleCheck(activeDetail.id) },
                onEdit = {
                    selectedEndpointId = null
                    editingEndpointId = activeDetail.id
                },
                onTogglePause = {
                    val toggled = endpoints.map { ep ->
                        if (ep.id == activeDetail.id) ep.copy(isPaused = !ep.isPaused) else ep
                    }
                    persistEndpoints(toggled)
                },
                onTogglePin = {
                    val toggled = endpoints.map { ep ->
                        if (ep.id == activeDetail.id) ep.copy(isPinned = !ep.isPinned) else ep
                    }
                    persistEndpoints(toggled)
                },
                onDelete = {
                    persistEndpoints(endpoints.filterNot { it.id == activeDetail.id })
                    selectedEndpointId = null
                }
            )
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
    onSelectProfile: (String) -> Unit,
    onAddProfile: () -> Unit,
    onRequestDeleteProfile: (NetworkProfile) -> Unit,
    onSelectGroup: (String) -> Unit,
    onSelectStatusFilter: (StatusFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onVerifyAll: () -> Unit,
    onEndpointClick: (Endpoint) -> Unit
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
    val avgLatency = if (latencies.isNotEmpty()) "${latencies.average().toLong()} ms" else "-- ms"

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
            .padding(top = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SafeAppLogo()
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        color = NocColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.monitor_subtitle),
                        color = NocColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (hasActiveNodes && !isScanning) NocColors.ButtonGradient
                        else Brush.horizontalGradient(listOf(NocColors.SurfaceElevated, NocColors.SurfaceElevated))
                    )
                    .clickable(enabled = hasActiveNodes && !isScanning) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onVerifyAll()
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            color = NocColors.NeonPurpleLight,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isScanning) stringResource(R.string.action_scanning) else stringResource(R.string.action_verify),
                        color = if (hasActiveNodes) Color.White else NocColors.TextMuted,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }
            }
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                item(key = "profiles_bar") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(profiles, key = { it.id }) { profile ->
                            val isSelected = profile.id == activeProfileId
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectProfile(profile.id)
                                },
                                label = { Text(profile.name, fontSize = 12.sp) },
                                trailingIcon = if (isSelected && profiles.size > 1) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = stringResource(R.string.action_delete),
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { onRequestDeleteProfile(profile) }
                                        )
                                    }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NocColors.NeonPurple.copy(alpha = 0.28f),
                                    selectedLabelColor = NocColors.NeonPurpleLight,
                                    selectedTrailingIconColor = NocColors.NeonPurpleLight,
                                    containerColor = NocColors.SurfaceDark,
                                    labelColor = NocColors.TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = NocColors.BorderSubtle.copy(alpha = 0.6f),
                                    selectedBorderColor = NocColors.NeonPurpleLight
                                )
                            )
                        }
                        item {
                            AssistChip(
                                onClick = onAddProfile,
                                label = { Text("+ " + stringResource(R.string.profile_add), fontSize = 12.sp) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = NocColors.SurfaceDark,
                                    labelColor = NocColors.NeonBlue
                                ),
                                border = AssistChipDefaults.assistChipBorder(
                                    enabled = true,
                                    borderColor = NocColors.BorderSubtle.copy(alpha = 0.6f)
                                )
                            )
                        }
                    }
                }

                item(key = "kpi_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiCard(
                            value = "$activeCount",
                            label = stringResource(R.string.status_active),
                            bgColor = NocColors.GreenTintBg,
                            borderColor = NocColors.NeonGreen.copy(alpha = 0.35f),
                            dotColor = NocColors.NeonGreen,
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            value = "$downCount",
                            label = if (downCount == 1) stringResource(R.string.status_down) else stringResource(R.string.status_downs),
                            bgColor = NocColors.RedTintBg,
                            borderColor = NocColors.NeonRed.copy(alpha = 0.35f),
                            dotColor = NocColors.NeonRed,
                            modifier = Modifier.weight(1f)
                        )
                        KpiLatencyCard(
                            value = avgLatency,
                            label = stringResource(R.string.status_latency),
                            modifier = Modifier.weight(1.15f)
                        )
                    }
                }

                if (endpoints.isNotEmpty()) {
                    item(key = "search_bar") {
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
                                unfocusedBorderColor = NocColors.BorderSubtle.copy(alpha = 0.6f),
                                focusedContainerColor = NocColors.SurfaceDark,
                                unfocusedContainerColor = NocColors.SurfaceDark,
                                focusedTextColor = NocColors.TextPrimary,
                                unfocusedTextColor = NocColors.TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item(key = "status_filters") {
                        val filterItems = buildList {
                            add(StatusFilter.ALL to stringResource(R.string.filter_status_all))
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
                                    StatusFilter.ALL -> NocColors.NeonPurple
                                    StatusFilter.DOWN -> NocColors.NeonRed
                                    StatusFilter.WARNING -> NocColors.NeonAmber
                                    StatusFilter.PAUSED -> NocColors.TextSecondary
                                }
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onSelectStatusFilter(filter) },
                                    label = { Text(label, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent.copy(alpha = 0.25f),
                                        selectedLabelColor = NocColors.TextPrimary,
                                        containerColor = NocColors.SurfaceDark,
                                        labelColor = NocColors.TextSecondary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isSelected,
                                        borderColor = NocColors.BorderSubtle.copy(alpha = 0.6f),
                                        selectedBorderColor = accent
                                    )
                                )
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
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onSelectGroup(grp) },
                                    label = { Text(chipLabel, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NocColors.NeonPurple,
                                        selectedLabelColor = Color.White,
                                        containerColor = NocColors.SurfaceDark,
                                        labelColor = NocColors.TextSecondary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isSelected,
                                        borderColor = NocColors.BorderSubtle.copy(alpha = 0.6f),
                                        selectedBorderColor = NocColors.NeonPurpleLight
                                    )
                                )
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
                    items(filtered, key = { it.id }) { ep ->
                        EndpointCard(
                            endpoint = ep,
                            thresholds = thresholds,
                            onClick = { onEndpointClick(ep) }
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
private fun SafeAppLogo() {
    val context = LocalContext.current
    val logoBitmap = remember {
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher, opts)
            val maxDim = maxOf(opts.outWidth, opts.outHeight)
            val sample = if (maxDim > 256) (maxDim / 128).coerceAtLeast(1) else 1
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher, decodeOpts)
                ?.asImageBitmap()
        }.getOrNull()
    }

    if (logoBitmap != null) {
        Image(
            bitmap = logoBitmap,
            contentDescription = "Pocket NOC",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(NocColors.LogoGradient),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = "Pocket NOC",
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun KpiCard(
    value: String,
    label: String,
    bgColor: Color,
    borderColor: Color,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = value,
                    color = NocColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = label,
                    color = NocColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun KpiLatencyCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = NocColors.PurpleTintBg,
        border = BorderStroke(1.dp, NocColors.NeonPurple.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Sensors,
                contentDescription = null,
                tint = NocColors.NeonPurpleLight,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = value,
                    color = NocColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = label,
                    color = NocColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun EndpointCard(
    endpoint: Endpoint,
    thresholds: LatencyThresholds,
    onClick: () -> Unit
) {
    val severity = evaluateSeverity(endpoint.status, endpoint.latencyMs, thresholds)
    val statusColor = when {
        endpoint.isPaused -> NocColors.TextMuted
        endpoint.status == ServiceStatus.CHECKING -> NocColors.NeonBlue
        endpoint.status == ServiceStatus.UNKNOWN -> NocColors.TextMuted
        endpoint.status == ServiceStatus.DOWN -> NocColors.NeonRed
        else -> when (severity) {
            HealthSeverity.OK -> NocColors.NeonGreen
            HealthSeverity.WARNING -> NocColors.NeonAmber
            HealthSeverity.CRITICAL -> NocColors.NeonRed
            HealthSeverity.UNKNOWN -> NocColors.TextMuted
        }
    }

    val cardBg = when {
        endpoint.isPaused -> NocColors.SurfaceDark.copy(alpha = 0.72f)
        endpoint.status == ServiceStatus.DOWN -> NocColors.RedTintBg.copy(alpha = 0.65f)
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.CRITICAL -> NocColors.RedTintBg.copy(alpha = 0.48f)
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.WARNING -> NocColors.AmberTintBg.copy(alpha = 0.55f)
        else -> NocColors.SurfaceDark
    }

    val cardBorder = when {
        endpoint.isPaused -> NocColors.BorderSubtle.copy(alpha = 0.4f)
        endpoint.status == ServiceStatus.DOWN -> NocColors.NeonRed.copy(alpha = 0.42f)
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.WARNING -> NocColors.NeonAmber.copy(alpha = 0.38f)
        endpoint.status == ServiceStatus.UP && severity == HealthSeverity.CRITICAL -> NocColors.NeonRed.copy(alpha = 0.38f)
        endpoint.isPinned -> NocColors.NeonPurpleLight.copy(alpha = 0.4f)
        else -> NocColors.BorderSubtle.copy(alpha = 0.55f)
    }

    val pulseAlpha = if (!endpoint.isPaused && endpoint.status == ServiceStatus.CHECKING) {
        val transition = rememberInfiniteTransition(label = "checking_pulse")
        transition.animateFloat(
            initialValue = 0.25f,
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

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .alpha(pulseAlpha)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = endpoint.name,
                            color = if (endpoint.isPaused) NocColors.TextSecondary else NocColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (endpoint.isPinned) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Icon(
                                imageVector = Icons.Outlined.PushPin,
                                contentDescription = stringResource(R.string.badge_pinned),
                                tint = NocColors.NeonPurpleLight,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${endpoint.host}:${endpoint.port} • ${endpoint.checkType.name}",
                        color = NocColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (endpoint.notes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = endpoint.notes,
                            color = NocColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (endpoint.history.isNotEmpty() && !endpoint.isPaused) {
                Spacer(modifier = Modifier.width(8.dp))
                EndpointSparkline(
                    history = endpoint.history.takeLast(10),
                    thresholds = thresholds,
                    modifier = Modifier
                        .width(46.dp)
                        .height(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = when {
                        endpoint.isPaused -> stringResource(R.string.status_paused)
                        endpoint.status == ServiceStatus.UP -> "${endpoint.latencyMs ?: 0} ms"
                        endpoint.status == ServiceStatus.DOWN -> endpoint.httpCode?.let { "HTTP $it" } ?: "TIMEOUT"
                        endpoint.status == ServiceStatus.CHECKING -> "..."
                        else -> stringResource(R.string.status_ready)
                    },
                    color = statusColor,
                    fontFamily = FontFamily.Monospace,
                    fontSize = if (endpoint.isPaused) 11.sp else 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = endpoint.lastChecked,
                    color = NocColors.TextMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            }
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
        if (history.isEmpty()) return@Canvas
        val slotCount = 10
        val gap = 2.dp.toPx()
        val barWidth = ((size.width - gap * (slotCount - 1)) / slotCount).coerceAtLeast(2.dp.toPx())
        val maxLat = (history.mapNotNull { it.latencyMs }.maxOrNull() ?: 100L).coerceAtLeast(20L).toFloat()
        val startOffset = slotCount - history.size

        history.forEachIndexed { idx, rec ->
            val x = (startOffset + idx) * (barWidth + gap)
            val isUp = rec.status == ServiceStatus.UP && rec.latencyMs != null
            val sev = evaluateSeverity(rec.status, rec.latencyMs, thresholds)
            val barColor = when {
                !isUp -> NocColors.NeonRed
                sev == HealthSeverity.CRITICAL -> NocColors.NeonRed
                sev == HealthSeverity.WARNING -> NocColors.NeonAmber
                else -> NocColors.NeonGreen
            }
            val barHeight = if (isUp) {
                val ratio = (rec.latencyMs!!.toFloat() / maxLat).coerceIn(0.22f, 1f)
                size.height * ratio
            } else {
                size.height * 0.35f
            }
            drawRoundRect(
                color = barColor.copy(alpha = 0.85f),
                topLeft = Offset(x, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
            )
        }
    }
}
