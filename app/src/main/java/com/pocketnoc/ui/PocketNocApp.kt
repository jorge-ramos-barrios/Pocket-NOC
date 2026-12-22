package com.pocketnoc.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.LocalNetworkInfo
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.network.NetworkMonitor
import com.pocketnoc.worker.MonitorWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private enum class NavTab(val labelRes: Int, val icon: ImageVector) {
    MONITOR(R.string.tab_monitor, Icons.Outlined.ShowChart),
    HISTORY(R.string.tab_history, Icons.Outlined.History),
    ALERTS(R.string.tab_alerts, Icons.Outlined.Notifications),
    SETTINGS(R.string.tab_settings, Icons.Outlined.Settings)
}

private const val ALL_GROUPS_KEY = "__ALL__"

@Composable
fun PocketNocApp(storage: NocStorage) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun safeNetInfo(): LocalNetworkInfo {
        return runCatching { NetworkMonitor.getLocalNetworkInfo(context) }
            .getOrDefault(LocalNetworkInfo(connectionType = context.getString(R.string.net_active), localIp = "N/A"))
    }

    var currentTab by remember { mutableStateOf(NavTab.MONITOR) }
    var endpoints by remember { mutableStateOf(storage.loadEndpoints()) }
    var alerts by remember { mutableStateOf(storage.loadAlerts()) }
    var settings by remember { mutableStateOf(storage.loadSettings()) }
    var netInfo by remember { mutableStateOf(safeNetInfo()) }

    var isScanning by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var selectedEndpointId by remember { mutableStateOf<String?>(null) }
    var selectedGroup by remember { mutableStateOf(ALL_GROUPS_KEY) }

    fun recordTransitionAlert(previous: Endpoint, updated: Endpoint, currentAlerts: MutableList<AlertEvent>) {
        val now = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        if (previous.status != ServiceStatus.DOWN && updated.status == ServiceStatus.DOWN) {
            val msg = updated.httpCode?.let { context.getString(R.string.alert_down_http, it) } ?: context.getString(R.string.alert_down_timeout)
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
        if (endpoints.isEmpty() || isScanning) return
        scope.launch {
            isScanning = true
            netInfo = safeNetInfo()
            val snapshot = endpoints
            endpoints = snapshot.map { it.copy(status = ServiceStatus.CHECKING) }

            val updatedAlerts = alerts.toMutableList()
            val results = snapshot.map { ep ->
                val checked = NetworkMonitor.checkEndpoint(ep, settings.timeoutMs)
                recordTransitionAlert(ep, checked, updatedAlerts)
                checked
            }

            endpoints = results
            alerts = updatedAlerts.take(50)
            storage.saveEndpoints(results)
            storage.saveAlerts(alerts)
            isScanning = false
        }
    }

    fun runSingleCheck(id: String) {
        val target = endpoints.find { it.id == id } ?: return
        scope.launch {
            isScanning = true
            endpoints = endpoints.map { if (it.id == id) it.copy(status = ServiceStatus.CHECKING) else it }
            val checked = NetworkMonitor.checkEndpoint(target, settings.timeoutMs)
            val updatedAlerts = alerts.toMutableList()
            recordTransitionAlert(target, checked, updatedAlerts)

            val newList = endpoints.map { if (it.id == id) checked else it }
            endpoints = newList
            alerts = updatedAlerts.take(50)
            storage.saveEndpoints(newList)
            storage.saveAlerts(alerts)
            isScanning = false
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
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        currentTab = tab
                                        if (tab == NavTab.SETTINGS) {
                                            netInfo = safeNetInfo()
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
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
                                    fontSize = 11.sp,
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
                when (currentTab) {
                    NavTab.MONITOR -> MonitorTabContent(
                        endpoints = endpoints,
                        selectedGroup = selectedGroup,
                        isScanning = isScanning,
                        onSelectGroup = { selectedGroup = it },
                        onVerifyAll = { runAllChecks() },
                        onEndpointClick = { selectedEndpointId = it.id }
                    )

                    NavTab.HISTORY -> HistoryTab(
                        endpoints = endpoints,
                        netInfo = netInfo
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
                        netInfo = netInfo,
                        endpoints = endpoints,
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
                        onImportEndpoints = { imported ->
                            val merged = endpoints + imported
                            endpoints = merged
                            storage.saveEndpoints(merged)
                        }
                    )
                }
            }
        }

        if (showAddDialog) {
            AddEndpointDialog(
                onDismiss = { showAddDialog = false },
                onConfirm = { name, host, port, group, checkType ->
                    val newEndpoint = Endpoint(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        host = host,
                        port = port,
                        group = group,
                        checkType = checkType
                    )
                    val updated = endpoints + newEndpoint
                    endpoints = updated
                    storage.saveEndpoints(updated)
                    showAddDialog = false
                }
            )
        }

        val activeDetail = endpoints.find { it.id == selectedEndpointId }
        if (activeDetail != null) {
            EndpointDetailDialog(
                endpoint = activeDetail,
                isChecking = isScanning,
                onDismiss = { selectedEndpointId = null },
                onCheckSingle = { runSingleCheck(activeDetail.id) },
                onDelete = {
                    val updated = endpoints.filterNot { it.id == activeDetail.id }
                    endpoints = updated
                    storage.saveEndpoints(updated)
                    selectedEndpointId = null
                }
            )
        }
    }
}

@Composable
private fun MonitorTabContent(
    endpoints: List<Endpoint>,
    selectedGroup: String,
    isScanning: Boolean,
    onSelectGroup: (String) -> Unit,
    onVerifyAll: () -> Unit,
    onEndpointClick: (Endpoint) -> Unit
) {
    val activeCount = endpoints.count { it.status == ServiceStatus.UP }
    val downCount = endpoints.count { it.status == ServiceStatus.DOWN }
    val latencies = endpoints.mapNotNull { it.latencyMs }
    val avgLatency = if (latencies.isNotEmpty()) "${latencies.average().toLong()} ms" else "-- ms"

    val groups = remember(endpoints) {
        listOf(ALL_GROUPS_KEY) + endpoints.map { it.group }.distinct()
    }
    val filtered = remember(endpoints, selectedGroup) {
        if (selectedGroup == ALL_GROUPS_KEY || selectedGroup !in groups) endpoints
        else endpoints.filter { it.group == selectedGroup }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp)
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
                        text = "Pocket NOC",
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
                        if (endpoints.isNotEmpty() && !isScanning) NocColors.ButtonGradient
                        else Brush.horizontalGradient(listOf(NocColors.SurfaceElevated, NocColors.SurfaceElevated))
                    )
                    .clickable(enabled = endpoints.isNotEmpty() && !isScanning) { onVerifyAll() }
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    text = if (isScanning) stringResource(R.string.action_scanning) else stringResource(R.string.action_verify),
                    color = if (endpoints.isNotEmpty()) Color.White else NocColors.TextMuted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KpiCard(
                value = "$activeCount",
                label = stringResource(R.string.status_active),
                bgColor = NocColors.GreenTintBg,
                borderColor = NocColors.NeonGreen.copy(alpha = 0.4f),
                dotColor = NocColors.NeonGreen,
                modifier = Modifier.weight(1f)
            )
            KpiCard(
                value = "$downCount",
                label = if (downCount == 1) stringResource(R.string.status_down) else stringResource(R.string.status_downs),
                bgColor = NocColors.RedTintBg,
                borderColor = NocColors.NeonRed.copy(alpha = 0.4f),
                dotColor = NocColors.NeonRed,
                modifier = Modifier.weight(1f)
            )
            KpiLatencyCard(
                value = avgLatency,
                label = stringResource(R.string.status_latency),
                modifier = Modifier.weight(1.15f)
            )
        }

        if (groups.size > 2) {
            Spacer(modifier = Modifier.height(14.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups) { grp ->
                    val isSelected = selectedGroup == grp
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectGroup(grp) },
                        label = { Text(if (grp == ALL_GROUPS_KEY) stringResource(R.string.filter_all) else grp, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NocColors.NeonPurple,
                            selectedLabelColor = Color.White,
                            containerColor = NocColors.SurfaceDark,
                            labelColor = NocColors.TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = NocColors.BorderSubtle,
                            selectedBorderColor = NocColors.NeonPurpleLight
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (endpoints.isEmpty()) {
            EmptyStateCard(
                title = stringResource(R.string.empty_servers_title),
                subtitle = stringResource(R.string.empty_servers_subtitle)
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 84.dp)
            ) {
                items(filtered, key = { it.id }) { ep ->
                    EndpointCard(endpoint = ep, onClick = { onEndpointClick(ep) })
                }
            }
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
    onClick: () -> Unit
) {
    val statusColor = when (endpoint.status) {
        ServiceStatus.UP -> NocColors.NeonGreen
        ServiceStatus.DOWN -> NocColors.NeonRed
        ServiceStatus.CHECKING -> NocColors.NeonBlue
        ServiceStatus.UNKNOWN -> NocColors.TextMuted
    }

    val cardBg = when (endpoint.status) {
        ServiceStatus.DOWN -> NocColors.RedTintBg.copy(alpha = 0.7f)
        else -> NocColors.SurfaceDark
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = endpoint.name,
                        color = NocColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${endpoint.host}:${endpoint.port} • ${endpoint.checkType.name}",
                        color = NocColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = when (endpoint.status) {
                        ServiceStatus.UP -> "${endpoint.latencyMs ?: 0} ms"
                        ServiceStatus.DOWN -> endpoint.httpCode?.let { "HTTP $it" } ?: "TIMEOUT"
                        ServiceStatus.CHECKING -> "..."
                        ServiceStatus.UNKNOWN -> stringResource(R.string.status_ready)
                    },
                    color = statusColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = endpoint.lastChecked,
                    color = NocColors.TextMuted,
                    fontSize = 11.sp
                )
            }
        }
    }
}