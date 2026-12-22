package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.AppLanguage
import com.pocketnoc.model.AppSettings
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.LocalNetworkInfo
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.network.NetworkMonitor

@Composable
fun HistoryTab(
    endpoints: List<Endpoint>,
    netInfo: LocalNetworkInfo
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copiedNotice by remember { mutableStateOf(false) }

    val allRecords = remember(endpoints) {
        endpoints.flatMap { ep ->
            ep.history.map { rec -> Triple(ep.name, "${ep.host}:${ep.port}", rec) }
        }.reversed()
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
            Column {
                Text(
                    text = stringResource(R.string.tab_history),
                    color = NocColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.history_recent_records, allRecords.size),
                    color = NocColors.TextSecondary,
                    fontSize = 13.sp
                )
            }

            Button(
                onClick = {
                    val report = NetworkMonitor.buildIncidentReport(context, endpoints, netInfo)
                    clipboard.setText(AnnotatedString(report))
                    copiedNotice = true
                },
                enabled = endpoints.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NocColors.NeonPurple,
                    disabledContainerColor = NocColors.SurfaceElevated
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = Color.White
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (copiedNotice) stringResource(R.string.action_copied) else stringResource(R.string.action_report),
                    color = Color.White,
                    fontSize = 13.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (allRecords.isEmpty()) {
            EmptyStateCard(
                title = stringResource(R.string.history_empty_title),
                subtitle = stringResource(R.string.history_empty_subtitle)
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(allRecords) { (name, hostInfo, rec) ->
                    val isUp = rec.status == ServiceStatus.UP
                    val color = if (isUp) NocColors.NeonGreen else NocColors.NeonRed
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NocColors.SurfaceDark,
                        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = name,
                                        color = NocColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = hostInfo,
                                        color = NocColors.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (isUp) "${rec.latencyMs ?: 0} ms" else (rec.httpCode?.let { "HTTP $it" } ?: "TIMEOUT"),
                                    color = color,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = rec.timestamp,
                                    color = NocColors.TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AlertsTab(
    alerts: List<AlertEvent>,
    onClearAlerts: () -> Unit
) {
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
            Column {
                Text(
                    text = stringResource(R.string.tab_alerts),
                    color = NocColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.alerts_subtitle),
                    color = NocColors.TextSecondary,
                    fontSize = 13.sp
                )
            }

            if (alerts.isNotEmpty()) {
                TextButton(onClick = onClearAlerts) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = NocColors.NeonRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_clear), color = NocColors.NeonRed, fontSize = 13.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (alerts.isEmpty()) {
            EmptyStateCard(
                title = stringResource(R.string.alerts_empty_title),
                subtitle = stringResource(R.string.alerts_empty_subtitle)
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(alerts, key = { it.id }) { alert ->
                    val color = if (alert.isDown) NocColors.NeonRed else NocColors.NeonGreen
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (alert.isDown) NocColors.RedTintBg else NocColors.GreenTintBg,
                        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = alert.endpointName,
                                    color = NocColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = alert.timestamp,
                                    color = NocColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${alert.hostInfo} • ${alert.message}",
                                color = color,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsTab(
    settings: AppSettings,
    netInfo: LocalNetworkInfo,
    endpoints: List<Endpoint>,
    storage: NocStorage,
    onUpdateSettings: (AppSettings) -> Unit,
    onImportEndpoints: (List<Endpoint>) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedLanguage by remember { mutableStateOf(getSavedAppLanguage(context)) }
    val appVersion = remember { getAppVersionLabel(context) }
    var showImportDialog by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = stringResource(R.string.tab_settings),
            color = NocColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = NocColors.SurfaceDark,
            border = BorderStroke(1.dp, NocColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        tint = NocColors.NeonPurpleLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.language_label),
                        color = NocColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.language_subtitle),
                    color = NocColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AppLanguage.EN, AppLanguage.ES, AppLanguage.SYSTEM).forEach { lang ->
                        val label = when (lang) {
                            AppLanguage.EN -> stringResource(R.string.language_en)
                            AppLanguage.ES -> stringResource(R.string.language_es)
                            AppLanguage.SYSTEM -> stringResource(R.string.language_system)
                        }
                        FilterChip(
                            selected = selectedLanguage == lang,
                            onClick = {
                                selectedLanguage = lang
                                applyAppLanguage(context, lang)
                            },
                            label = { Text(label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NocColors.NeonPurple.copy(alpha = 0.25f),
                                selectedLabelColor = NocColors.NeonPurpleLight,
                                labelColor = NocColors.TextSecondary
                            )
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = NocColors.SurfaceDark,
            border = BorderStroke(1.dp, NocColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Wifi,
                    contentDescription = null,
                    tint = NocColors.NeonBlue,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = stringResource(R.string.settings_local_network, netInfo.connectionType),
                        color = NocColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.settings_device_ip, netInfo.localIp),
                        color = NocColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = NocColors.SurfaceDark,
            border = BorderStroke(1.dp, NocColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.settings_timeout_title),
                    color = NocColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2000, 3000, 5000).forEach { ms ->
                        val selected = settings.timeoutMs == ms
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateSettings(settings.copy(timeoutMs = ms)) },
                            label = { Text("${ms / 1000}s") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NocColors.NeonPurple,
                                selectedLabelColor = Color.White,
                                containerColor = NocColors.SurfaceElevated,
                                labelColor = NocColors.TextSecondary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = NocColors.BorderSubtle)
                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.settings_autorefresh_title),
                    color = NocColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(10.dp))
                val offLabel = stringResource(R.string.settings_off)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to offLabel, 30 to "30s", 60 to "1m", 300 to "5m").forEach { (sec, label) ->
                        val selected = settings.autoRefreshSeconds == sec
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateSettings(settings.copy(autoRefreshSeconds = sec)) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NocColors.NeonPurple,
                                selectedLabelColor = Color.White,
                                containerColor = NocColors.SurfaceElevated,
                                labelColor = NocColors.TextSecondary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = NocColors.BorderSubtle)
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_bg_alerts_title),
                            color = NocColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.settings_bg_alerts_subtitle),
                            color = NocColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = settings.backgroundAlertsEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings(settings.copy(backgroundAlertsEnabled = enabled))
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NocColors.NeonPurple
                        )
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = NocColors.SurfaceDark,
            border = BorderStroke(1.dp, NocColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.settings_backup_title),
                    color = NocColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val json = storage.exportConfigJson(endpoints)
                            clipboard.setText(AnnotatedString(json))
                            statusMessage = context.getString(R.string.settings_json_copied)
                        },
                        border = BorderStroke(1.dp, NocColors.NeonPurpleLight),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Upload,
                            contentDescription = null,
                            tint = NocColors.NeonPurpleLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_export), color = NocColors.NeonPurpleLight, fontSize = 13.sp)
                    }

                    Button(
                        onClick = { showImportDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonPurple),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_import), color = Color.White, fontSize = 13.sp)
                    }
                }

                if (statusMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = statusMessage!!,
                        color = NocColors.NeonGreen,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = NocColors.SurfaceDark,
            border = BorderStroke(1.dp, NocColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = NocColors.NeonBlue,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.about_title),
                        color = NocColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${stringResource(R.string.app_version_label)}: $appVersion",
                        color = NocColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }

    if (showImportDialog) {
        var jsonInput by remember { mutableStateOf("") }
        var errorText by remember { mutableStateOf<String?>(null) }

        Dialog(onDismissRequest = { showImportDialog = false }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NocColors.SurfaceDark,
                border = BorderStroke(1.dp, NocColors.NeonPurple)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = stringResource(R.string.import_nodes_title),
                        color = NocColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = {
                            jsonInput = it
                            errorText = null
                        },
                        label = { Text(stringResource(R.string.import_json_hint)) },
                        minLines = 4,
                        maxLines = 6,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NocColors.NeonPurpleLight,
                            unfocusedBorderColor = NocColors.BorderSubtle,
                            focusedTextColor = NocColors.TextPrimary,
                            unfocusedTextColor = NocColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorText != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(errorText!!, color = NocColors.NeonRed, fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showImportDialog = false }) {
                            Text(stringResource(R.string.action_cancel), color = NocColors.TextSecondary)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val parsed = storage.importConfigJson(jsonInput)
                                if (parsed != null) {
                                    onImportEndpoints(parsed)
                                    statusMessage = context.getString(R.string.import_success_count, parsed.size)
                                    showImportDialog = false
                                } else {
                                    errorText = context.getString(R.string.import_invalid_json)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonPurple)
                        ) {
                            Text(stringResource(R.string.action_import), color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(title: String, subtitle: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = BorderStroke(1.dp, NocColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    color = NocColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    color = NocColors.TextSecondary,
                    fontSize = 13.sp
                )
            }
        }
    }
}
