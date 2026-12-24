package com.pocketnoc.ui

import com.pocketnoc.worker.AckRecord
import com.pocketnoc.worker.AckStore
import com.pocketnoc.model.ThemeMode
import androidx.compose.material.icons.outlined.Palette
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.data.BackupImportResult
import com.pocketnoc.data.NocStorage
import com.pocketnoc.data.ReportExporter
import com.pocketnoc.data.BackupCrypto
import com.pocketnoc.data.OpsMetricsCalculator
import com.pocketnoc.data.exportFullBackupJson
import com.pocketnoc.data.importFullBackupJson
import com.pocketnoc.data.loadLatencySamples
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.AppLanguage
import com.pocketnoc.model.AppSettings
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.LocalNetworkInfo
import com.pocketnoc.model.NetworkProfile
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.WebhookProvider
import com.pocketnoc.model.evaluateSeverity
import com.pocketnoc.network.WebhookNotifier
import java.text.SimpleDateFormat
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

private data class HistoryDisplayItem(
    val endpointName: String,
    val hostInfo: String,
    val timestampEpochMs: Long,
    val formattedTime: String,
    val latencyMs: Long?,
    val status: ServiceStatus,
    val httpCode: Int?
)

@Composable
fun HistoryTab(
    activeProfileName: String,
    endpoints: List<Endpoint>,
    netInfo: LocalNetworkInfo,
    storage: NocStorage,
    thresholds: LatencyThresholds,
    alerts: List<AlertEvent> = emptyList()
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    var actionNotice by remember { mutableStateOf<String?>(null) }
    val opsMetrics = remember(endpoints, alerts) { OpsMetricsCalculator.compute(endpoints, alerts) }

    val samplesByEndpointId = remember(endpoints) {
        val now = System.currentTimeMillis()
        endpoints.associate { ep ->
            val stored = storage.loadLatencySamples(context, ep.id)
            val resolved = if (stored.isNotEmpty()) {
                stored
            } else {
                ep.history.mapIndexed { idx, rec ->
                    LatencySample(
                        timestampEpochMs = now - ((ep.history.size - idx) * 1000L),
                        latencyMs = rec.latencyMs,
                        status = rec.status,
                        httpCode = rec.httpCode
                    )
                }
            }
            ep.id to resolved
        }
    }

    val allRecords = remember(endpoints, samplesByEndpointId) {
        val dateFmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
        val itemsList = mutableListOf<HistoryDisplayItem>()
        endpoints.forEach { ep ->
            val hostLabel = "${ep.host}:${ep.port}"
            val samples = storage.loadLatencySamples(context, ep.id)
            if (samples.isNotEmpty()) {
                samples.forEach { s ->
                    itemsList.add(
                        HistoryDisplayItem(
                            endpointName = ep.name,
                            hostInfo = hostLabel,
                            timestampEpochMs = s.timestampEpochMs,
                            formattedTime = dateFmt.format(Date(s.timestampEpochMs)),
                            latencyMs = s.latencyMs,
                            status = s.status,
                            httpCode = s.httpCode
                        )
                    )
                }
            } else {
                ep.history.forEachIndexed { idx, rec ->
                    itemsList.add(
                        HistoryDisplayItem(
                            endpointName = ep.name,
                            hostInfo = hostLabel,
                            timestampEpochMs = idx.toLong(),
                            formattedTime = rec.timestamp,
                            latencyMs = rec.latencyMs,
                            status = rec.status,
                            httpCode = rec.httpCode
                        )
                    )
                }
            }
        }
        itemsList.sortedByDescending { it.timestampEpochMs }.take(250)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = stringResource(R.string.tab_history),
            color = NocColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = activeProfileName + " • " + stringResource(R.string.history_recent_records, allRecords.size),
            color = NocColors.TextSecondary,
            fontSize = 13.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        OpsMetricsCard(
            metrics = opsMetrics,
            showAvailability = true
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val report = buildString {
                        appendLine(ReportExporter.buildTextSummary(activeProfileName, endpoints, thresholds, alerts))
                        appendLine(context.getString(R.string.report_local_net, netInfo.connectionType, netInfo.localIp))
                    }.trim()
                    clipboard.setText(AnnotatedString(report))
                    actionNotice = context.getString(R.string.report_copied_notice)
                },
                enabled = endpoints.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NocColors.NeonPurple,
                    disabledContainerColor = NocColors.SurfaceElevated
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = Color.White
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_copy_report),
                    color = Color.White,
                    fontSize = 12.sp
                )
            }

            OutlinedButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (allRecords.isEmpty()) {
                        actionNotice = context.getString(R.string.csv_export_empty)
                    } else {
                        val csv = ReportExporter.buildCsvHistory(endpoints, samplesByEndpointId)
                        val shared = ReportExporter.shareCsvFile(
                            context = context,
                            profileName = activeProfileName,
                            csvContent = csv,
                            chooserTitle = context.getString(R.string.share_csv_title)
                        )
                        if (!shared) {
                            actionNotice = context.getString(R.string.csv_export_failed)
                        }
                    }
                },
                enabled = allRecords.isNotEmpty(),
                border = BorderStroke(
                    1.dp,
                    if (allRecords.isNotEmpty()) NocColors.NeonBlue.copy(alpha = 0.7f) else NocColors.BorderSubtle
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.TableChart,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (allRecords.isNotEmpty()) NocColors.NeonBlue else NocColors.TextMuted
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_export_csv),
                    color = if (allRecords.isNotEmpty()) NocColors.NeonBlue else NocColors.TextMuted,
                    fontSize = 12.sp
                )
            }
        }

        if (actionNotice != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = actionNotice!!,
                color = NocColors.NeonGreen,
                fontSize = 12.sp
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (allRecords.isEmpty()) {
            EmptyStateCard(
                title = stringResource(R.string.history_empty_title),
                subtitle = stringResource(R.string.history_empty_subtitle)
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
        item(key = "sla_export_section") {
            SlaExportSection(
                activeProfileName = activeProfileName,
                endpoints = endpoints,
                storage = storage,
                alerts = alerts
            )
        }

                items(allRecords) { rec ->
                    val isUp = rec.status == ServiceStatus.UP
                    val severity = evaluateSeverity(rec.status, rec.latencyMs, thresholds)
                    val color = when {
                        !isUp -> NocColors.NeonRed
                        severity == HealthSeverity.CRITICAL -> NocColors.NeonRed
                        severity == HealthSeverity.WARNING -> NocColors.NeonAmber
                        else -> NocColors.NeonGreen
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = NocColors.SurfaceDark,
                        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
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
                                        .background(color)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = rec.endpointName,
                                        color = NocColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = rec.hostInfo,
                                        color = NocColors.TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (isUp) "${rec.latencyMs ?: 0} ms" else (rec.httpCode?.let { "HTTP $it" } ?: "TIMEOUT"),
                                    color = color,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = rec.formattedTime,
                                    color = NocColors.TextMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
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
    onClearAlerts: () -> Unit,
    endpoints: List<Endpoint> = emptyList()
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var ackRecords by remember(alerts) { mutableStateOf(AckStore.getAllAckRecords(context)) }
    val alertsLifecycleOwner = remember(context) { context.findLifecycleOwner() }
    DisposableEffect(alertsLifecycleOwner, alerts) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ackRecords = AckStore.getAllAckRecords(context)
            }
        }
        alertsLifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { alertsLifecycleOwner?.lifecycle?.removeObserver(observer) }
    }
    val alertsOpsMetrics = remember(endpoints, alerts) { OpsMetricsCalculator.compute(endpoints, alerts) }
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
                TextButton(onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    AckStore.clearAll(context)
                    ackRecords = emptyMap()
                    onClearAlerts()
                }) {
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

        if (alerts.isNotEmpty() || endpoints.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            OpsMetricsCard(
                metrics = alertsOpsMetrics,
                showAvailability = endpoints.isNotEmpty()
            )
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
                        shape = RoundedCornerShape(14.dp),
                        color = if (alert.isDown) NocColors.RedTintBg.copy(alpha = 0.75f) else NocColors.GreenTintBg.copy(alpha = 0.75f),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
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
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${alert.hostInfo} • ${alert.message}",
                                color = color,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            val ackRec = ackRecords[alert.id]
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CompactIncidentCopyChip(
                                    onCopyReport = {
                                        buildAlertIncidentReport(
                                            context = context,
                                            alert = alert,
                                            ackOperator = ackRec?.operator,
                                            ackedAtMs = ackRec?.ackedAtMs
                                        )
                                    }
                                )
                                if (ackRec != null) {
                                    val ackTime = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                                        .format(Date(ackRec.ackedAtMs))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(NocColors.NeonMint.copy(alpha = 0.2f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "✓ ${stringResource(R.string.alert_acked_badge)} • ${ackRec.operator} • $ackTime",
                                            color = NocColors.NeonMint,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else if (alert.isDown) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            AckStore.markAck(context, alert.id)
                                            ackRecords = AckStore.getAllAckRecords(context)
                                        },
                                        border = BorderStroke(1.dp, NocColors.NeonPurpleLight.copy(alpha = 0.65f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.notif_action_ack),
                                            color = NocColors.NeonPurpleLight,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTab(
    settings: AppSettings,
    thresholds: LatencyThresholds,
    netInfo: LocalNetworkInfo,
    profiles: List<NetworkProfile>,
    activeProfileId: String,
    storage: NocStorage,
    onUpdateSettings: (AppSettings) -> Unit,
    onUpdateThresholds: (LatencyThresholds) -> Unit,
    onImportEndpoints: (List<Endpoint>) -> Unit,
    onRestoreFullBackup: (List<NetworkProfile>, String, LatencyThresholds?) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var selectedLanguage by remember { mutableStateOf(getSavedAppLanguage(context)) }
    var isTestingWebhook by remember { mutableStateOf(false) }
    var webhookFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var biometricError by remember { mutableStateOf<String?>(null) }
    var showWebhookSecret by remember { mutableStateOf(false) }
    val appVersion = remember { getAppVersionLabel(context) }
    var showImportDialog by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var showEncryptExportDialog by remember { mutableStateOf(false) }
    var pendingEncryptedImport by remember { mutableStateOf<String?>(null) }
    var decryptError by remember { mutableStateOf<String?>(null) }

    fun applyImportedJson(rawJson: String): Boolean {
        val clean = rawJson.removePrefix("\uFEFF")
        if (BackupCrypto.isEncryptedBackup(clean)) {
            pendingEncryptedImport = clean
            decryptError = null
            showImportDialog = false
            return true
        }
        return when (val result = storage.importFullBackupJson(clean)) {
            is BackupImportResult.FullProfiles -> {
                onRestoreFullBackup(result.profiles, result.activeProfileId, result.thresholds)
                val totalNodes = result.profiles.sumOf { it.endpoints.size }
                statusMessage = context.getString(
                    R.string.import_profiles_success,
                    result.profiles.size,
                    totalNodes
                )
                importError = null
                showImportDialog = false
                true
            }
            is BackupImportResult.LegacyEndpoints -> {
                onImportEndpoints(result.endpoints)
                statusMessage = context.getString(R.string.import_success_count, result.endpoints.size)
                importError = null
                showImportDialog = false
                true
            }
            null -> {
                importError = context.getString(R.string.import_invalid_json)
                false
            }
        }
    }

    val jsonFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileContent = runCatching {
                context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
            }.getOrNull()
            if (fileContent != null) {
                applyImportedJson(fileContent)
            } else {
                importError = context.getString(R.string.import_file_read_error)
            }
        }
    }

    val warningOptions = listOf(100L, 150L, 250L, 400L)
    val criticalOptions = listOf(300L, 500L, 800L, 1000L)
    val cardBorder = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.55f))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GuardHealthSection()
        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = stringResource(R.string.tab_settings),
            color = NocColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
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
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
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
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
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
                            label = { Text("${ms / 1000}s", fontFamily = FontFamily.Monospace) },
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
                HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.6f))
                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.settings_hysteresis_title),
                    color = NocColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.settings_hysteresis_subtitle),
                    color = NocColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                val hystOptions = listOf(
                    1 to stringResource(R.string.settings_hysteresis_opt_1),
                    2 to stringResource(R.string.settings_hysteresis_opt_2),
                    3 to stringResource(R.string.settings_hysteresis_opt_3)
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(hystOptions) { (count, label) ->
                        val selected = settings.failureThreshold == count
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateSettings(settings.copy(failureThreshold = count))
                            },
                            label = { Text(label, fontSize = 12.sp) },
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
                HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.6f))
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_continuous_title),
                            color = NocColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.settings_continuous_subtitle),
                            color = NocColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = settings.continuousMonitoringEnabled,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateSettings(settings.copy(continuousMonitoringEnabled = enabled))
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NocColors.NeonMint
                        )
                    )
                }

                if (settings.continuousMonitoringEnabled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_continuous_interval_title),
                        color = NocColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(3 to "3s", 5 to "5s", 10 to "10s", 15 to "15s", 30 to "30s", 60 to "60s")) { (sec, label) ->
                            val selected = settings.continuousIntervalSeconds == sec
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateSettings(settings.copy(continuousIntervalSeconds = sec))
                                },
                                label = { Text(label, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NocColors.NeonMint.copy(alpha = 0.25f),
                                    selectedLabelColor = NocColors.NeonMint,
                                    containerColor = NocColors.SurfaceElevated,
                                    labelColor = NocColors.TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = NocColors.BorderSubtle.copy(alpha = 0.6f),
                                    selectedBorderColor = NocColors.NeonMint
                                )
                            )
                        }
                    }
                
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_guard_battery_hint),
                        color = NocColors.TextMuted,
                        fontSize = 11.sp
                    )
} else {
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.settings_autorefresh_title),
                        color = NocColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val offLabel = stringResource(R.string.settings_off)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(0 to offLabel, 30 to "30s", 60 to "1m", 300 to "5m")) { (sec, label) ->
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
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.6f))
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
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateSettings(settings.copy(backgroundAlertsEnabled = enabled))
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NocColors.NeonPurple
                        )
                    )
                }

                if (settings.backgroundAlertsEnabled) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_bg_interval_title),
                        color = NocColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.settings_bg_interval_subtitle),
                        color = NocColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            listOf(
                                15 to "15m",
                                30 to "30m",
                                60 to "1h",
                                120 to "2h",
                                360 to "6h"
                            )
                        ) { (mins, label) ->
                            val selected = settings.backgroundIntervalMinutes == mins
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateSettings(settings.copy(backgroundIntervalMinutes = mins))
                                },
                                label = { Text(label, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NocColors.NeonPurple,
                                    selectedLabelColor = Color.White,
                                    containerColor = NocColors.SurfaceElevated,
                                    labelColor = NocColors.TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsOff,
                            contentDescription = null,
                            tint = NocColors.NeonPurpleLight,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.settings_quiet_title),
                                color = NocColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.settings_quiet_subtitle),
                                color = NocColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Switch(
                        checked = settings.quietHoursEnabled,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateSettings(settings.copy(quietHoursEnabled = enabled))
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NocColors.NeonPurple
                        )
                    )
                }

                if (settings.quietHoursEnabled) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HourStepperBox(
                            label = stringResource(R.string.settings_quiet_start),
                            hour = settings.quietStartHour,
                            onChange = { next ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateSettings(settings.copy(quietStartHour = next))
                            },
                            modifier = Modifier.weight(1f)
                        )
                        HourStepperBox(
                            label = stringResource(R.string.settings_quiet_end),
                            hour = settings.quietEndHour,
                            onChange = { next ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateSettings(settings.copy(quietEndHour = next))
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_quiet_allow_pinned),
                                color = NocColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.settings_quiet_allow_pinned_sub),
                                color = NocColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = settings.quietAllowPinned,
                            onCheckedChange = { allow ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateSettings(settings.copy(quietAllowPinned = allow))
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = NocColors.NeonPurple
                            )
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Link,
                            contentDescription = null,
                            tint = NocColors.NeonBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.settings_webhook_title),
                                color = NocColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.settings_webhook_subtitle),
                                color = NocColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Switch(
                        checked = settings.webhookEnabled,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            webhookFeedback = null
                            onUpdateSettings(settings.copy(webhookEnabled = enabled))
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NocColors.NeonPurple
                        )
                    )
                }

                if (settings.webhookEnabled) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_webhook_provider),
                        color = NocColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(WebhookProvider.entries) { provider ->
                            val selected = settings.webhookProvider == provider
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    webhookFeedback = null
                                    onUpdateSettings(settings.copy(webhookProvider = provider))
                                },
                                label = { Text(provider.label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NocColors.NeonPurple,
                                    selectedLabelColor = Color.White,
                                    containerColor = NocColors.SurfaceElevated,
                                    labelColor = NocColors.TextSecondary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    val isTelegram = settings.webhookProvider == WebhookProvider.TELEGRAM
                    OutlinedTextField(
                        value = settings.webhookUrl,
                        onValueChange = {
                            webhookFeedback = null
                            onUpdateSettings(settings.copy(webhookUrl = it))
                        },
                        label = {
                            Text(
                                stringResource(
                                    if (isTelegram) R.string.settings_webhook_tg_token_label
                                    else R.string.settings_webhook_url_label
                                )
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(
                                    if (isTelegram) R.string.settings_webhook_tg_token_hint
                                    else R.string.settings_webhook_url_hint
                                ),
                                color = NocColors.TextMuted,
                                fontSize = 12.sp
                            )
                        },
                        visualTransformation = if (showWebhookSecret) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showWebhookSecret = !showWebhookSecret }) {
                                Icon(
                                    imageVector = if (showWebhookSecret) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = stringResource(R.string.settings_webhook_toggle_secret),
                                    tint = NocColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NocColors.NeonPurpleLight,
                            unfocusedBorderColor = NocColors.BorderSubtle,
                            focusedContainerColor = NocColors.BgDark.copy(alpha = 0.6f),
                            unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.4f),
                            focusedTextColor = NocColors.TextPrimary,
                            unfocusedTextColor = NocColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isTelegram) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = settings.webhookChatId,
                            onValueChange = {
                                webhookFeedback = null
                                onUpdateSettings(settings.copy(webhookChatId = it))
                            },
                            label = { Text(stringResource(R.string.settings_webhook_tg_chat_label)) },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.settings_webhook_tg_chat_hint),
                                    color = NocColors.TextMuted,
                                    fontSize = 12.sp
                                )
                            },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NocColors.NeonPurpleLight,
                                unfocusedBorderColor = NocColors.BorderSubtle,
                                focusedContainerColor = NocColors.BgDark.copy(alpha = 0.6f),
                                unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.4f),
                                focusedTextColor = NocColors.TextPrimary,
                                unfocusedTextColor = NocColors.TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            if (settings.webhookUrl.isBlank()) {
                                webhookFeedback = context.getString(R.string.settings_webhook_missing_url) to false
                                return@OutlinedButton
                            }
                            if (isTelegram && settings.webhookChatId.isBlank()) {
                                webhookFeedback = context.getString(R.string.settings_webhook_missing_chat) to false
                                return@OutlinedButton
                            }
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            isTestingWebhook = true
                            webhookFeedback = null
                            val snapshotSettings = settings
                            scope.launch {
                                val res = WebhookNotifier.sendTest(
                                    settings = snapshotSettings,
                                    title = context.getString(R.string.webhook_test_title),
                                    body = context.getString(R.string.webhook_test_body)
                                )
                                webhookFeedback = if (res.success) {
                                    context.getString(R.string.settings_webhook_test_ok, res.statusCode ?: 200) to true
                                } else {
                                    context.getString(R.string.settings_webhook_test_fail, res.error ?: "Error") to false
                                }
                                isTestingWebhook = false
                            }
                        },
                        enabled = !isTestingWebhook,
                        border = BorderStroke(1.dp, NocColors.NeonBlue.copy(alpha = 0.72f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isTestingWebhook) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = NocColors.NeonBlue,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Bolt,
                                contentDescription = null,
                                tint = NocColors.NeonBlue,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (isTestingWebhook) R.string.settings_webhook_testing
                                else R.string.settings_webhook_test_action
                            ),
                            color = NocColors.NeonBlue,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (webhookFeedback != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = webhookFeedback!!.first,
                            color = if (webhookFeedback!!.second) NocColors.NeonMint else NocColors.NeonRed,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        WebhookQueueSection(refreshKey = webhookFeedback)

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Palette,
                        contentDescription = null,
                        tint = NocColors.NeonPurpleLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.settings_appearance_title),
                            color = NocColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.settings_appearance_subtitle),
                            color = NocColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.settings_theme_label),
                    color = NocColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(6.dp))

                val themeOptions = listOf(
                    ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                    ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                    ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system)
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(themeOptions) { (mode, label) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateSettings(settings.copy(themeMode = mode))
                            },
                            label = { Text(label, fontSize = 12.sp) },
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
                HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.6f))
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_compact_title),
                            color = NocColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.settings_compact_subtitle),
                            color = NocColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = settings.compactModeEnabled,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateSettings(settings.copy(compactModeEnabled = enabled))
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
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fingerprint,
                            contentDescription = null,
                            tint = NocColors.NeonMint,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.settings_biometric_title),
                                color = NocColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.settings_biometric_subtitle),
                                color = NocColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Switch(
                        checked = settings.biometricLockEnabled,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            biometricError = null
                            if (!enabled) {
                                onUpdateSettings(settings.copy(biometricLockEnabled = false))
                            } else if (!BiometricAuthHelper.canAuthenticate(context)) {
                                biometricError = context.getString(R.string.settings_biometric_unavailable)
                            } else {
                                BiometricAuthHelper.authenticate(
                                    context = context,
                                    title = context.getString(R.string.settings_biometric_confirm_title),
                                    subtitle = context.getString(R.string.settings_biometric_confirm_subtitle),
                                    onSuccess = {
                                        biometricError = null
                                        onUpdateSettings(settings.copy(biometricLockEnabled = true))
                                    },
                                    onError = { err ->
                                        if (err.isNotBlank()) biometricError = err
                                    }
                                )
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NocColors.NeonMint
                        )
                    )
                }

                if (biometricError != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = biometricError!!,
                        color = NocColors.NeonRed,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Speed,
                        contentDescription = null,
                        tint = NocColors.NeonAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.thresholds_title),
                        color = NocColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.thresholds_subtitle),
                    color = NocColors.TextSecondary,
                    fontSize = 12.sp
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.threshold_warning_label),
                    color = NocColors.NeonAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    warningOptions.forEach { ms ->
                        val selected = thresholds.warningMs == ms
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val nextCrit = if (thresholds.criticalMs >= ms + 50L) {
                                    thresholds.criticalMs
                                } else {
                                    criticalOptions.first { it >= ms + 50L }
                                }
                                onUpdateThresholds(LatencyThresholds(warningMs = ms, criticalMs = nextCrit))
                            },
                            label = { Text("${ms}ms", fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NocColors.NeonAmber.copy(alpha = 0.25f),
                                selectedLabelColor = NocColors.NeonAmber,
                                containerColor = NocColors.SurfaceElevated,
                                labelColor = NocColors.TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = NocColors.BorderSubtle.copy(alpha = 0.6f),
                                selectedBorderColor = NocColors.NeonAmber
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.threshold_critical_label),
                    color = NocColors.NeonRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    criticalOptions.forEach { ms ->
                        val selected = thresholds.criticalMs == ms
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val nextWarn = if (thresholds.warningMs <= ms - 50L) {
                                    thresholds.warningMs
                                } else {
                                    warningOptions.last { it <= ms - 50L }
                                }
                                onUpdateThresholds(LatencyThresholds(warningMs = nextWarn, criticalMs = ms))
                            },
                            label = { Text("${ms}ms", fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NocColors.NeonRed.copy(alpha = 0.25f),
                                selectedLabelColor = NocColors.NeonRed,
                                containerColor = NocColors.SurfaceElevated,
                                labelColor = NocColors.TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = NocColors.BorderSubtle.copy(alpha = 0.6f),
                                selectedBorderColor = NocColors.NeonRed
                            )
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.settings_backup_title),
                    color = NocColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.backup_subtitle),
                    color = NocColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val json = storage.exportFullBackupJson(profiles, activeProfileId, thresholds)
                            clipboard.setText(AnnotatedString(json))
                            statusMessage = context.getString(R.string.settings_json_copied)
                        },
                        border = BorderStroke(1.dp, NocColors.NeonPurpleLight),
                        shape = RoundedCornerShape(12.dp),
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
                        onClick = {
                            importError = null
                            showImportDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonPurple),
                        shape = RoundedCornerShape(12.dp),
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

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val json = storage.exportFullBackupJson(profiles, activeProfileId, thresholds)
                        val shared = ReportExporter.shareJsonFile(
                            context = context,
                            jsonContent = json,
                            chooserTitle = context.getString(R.string.share_json_title)
                        )
                        if (!shared) {
                            statusMessage = context.getString(R.string.json_share_failed)
                        }
                    },
                    border = BorderStroke(1.dp, NocColors.NeonBlue.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = null,
                        tint = NocColors.NeonBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_share_json), color = NocColors.NeonBlue, fontSize = 13.sp)
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showEncryptExportDialog = true
                        },
                        border = BorderStroke(1.dp, NocColors.NeonPurpleLight.copy(alpha = 0.72f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = NocColors.NeonPurpleLight,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.backup_crypto_export_action),
                            color = NocColors.NeonPurpleLight,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            jsonFilePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        border = BorderStroke(1.dp, NocColors.NeonMint.copy(alpha = 0.72f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LockOpen,
                            contentDescription = null,
                            tint = NocColors.NeonMint,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.backup_crypto_import_action),
                            color = NocColors.NeonMint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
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
            shape = RoundedCornerShape(16.dp),
            color = NocColors.SurfaceDark,
            border = cardBorder,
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
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }

    if (showImportDialog) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var jsonInput by remember { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = {
                importError = null
                showImportDialog = false
            },
            sheetState = sheetState,
            containerColor = NocColors.SurfaceDark,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = NocColors.BorderSubtle)
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = stringResource(R.string.import_nodes_title),
                    color = NocColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = {
                        importError = null
                        jsonFilePicker.launch(arrayOf("*/*"))
                    },
                    border = BorderStroke(1.dp, NocColors.NeonBlue),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = NocColors.NeonBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_select_json_file),
                        color = NocColors.NeonBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.import_or_paste_label),
                    color = NocColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = {
                        jsonInput = it
                        importError = null
                    },
                    label = { Text(stringResource(R.string.import_json_hint)) },
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    minLines = 4,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NocColors.NeonPurpleLight,
                        unfocusedBorderColor = NocColors.BorderSubtle,
                        focusedContainerColor = NocColors.BgDark.copy(alpha = 0.6f),
                        unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.4f),
                        focusedTextColor = NocColors.TextPrimary,
                        unfocusedTextColor = NocColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                if (importError != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(importError!!, color = NocColors.NeonRed, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            importError = null
                            showImportDialog = false
                        },
                        border = BorderStroke(1.dp, NocColors.BorderSubtle),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.action_cancel), color = NocColors.TextSecondary)
                    }
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            applyImportedJson(jsonInput)
                        },
                        enabled = jsonInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NocColors.NeonPurple,
                            disabledContainerColor = NocColors.SurfaceElevated
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text(stringResource(R.string.action_import), color = Color.White)
                    }
                }
            }
        }
    }

    if (showEncryptExportDialog) {
        BackupPasswordDialog(
            isEncryptMode = true,
            onDismiss = { showEncryptExportDialog = false },
            onConfirm = { password ->
                showEncryptExportDialog = false
                val plainJson = storage.exportFullBackupJson(profiles, activeProfileId, thresholds)
                scope.launch {
                    val encrypted = withContext(Dispatchers.Default) {
                        BackupCrypto.encrypt(plainJson, password)
                    }
                    val shared = ReportExporter.shareEncryptedJsonFile(
                        context = context,
                        encryptedJsonContent = encrypted,
                        chooserTitle = context.getString(R.string.backup_crypto_export_title)
                    )
                    statusMessage = if (shared) {
                        context.getString(R.string.backup_crypto_export_ok)
                    } else {
                        context.getString(R.string.json_share_failed)
                    }
                }
            }
        )
    }

    if (pendingEncryptedImport != null) {
        BackupPasswordDialog(
            isEncryptMode = false,
            externalError = decryptError,
            onDismiss = {
                pendingEncryptedImport = null
                decryptError = null
            },
            onConfirm = { password ->
                val rawCipher = pendingEncryptedImport ?: return@BackupPasswordDialog
                scope.launch {
                    val decrypted = withContext(Dispatchers.Default) {
                        BackupCrypto.decrypt(rawCipher, password)
                    }
                    if (decrypted == null) {
                        decryptError = context.getString(R.string.backup_crypto_wrong_password)
                    } else {
                        pendingEncryptedImport = null
                        decryptError = null
                        applyImportedJson(decrypted)
                    }
                }
            }
        )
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
            shape = RoundedCornerShape(18.dp),
            color = NocColors.SurfaceDark,
            border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.55f)),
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

@Composable
private fun HourStepperBox(
    label: String,
    hour: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NocColors.SurfaceElevated,
        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                color = NocColors.TextMuted,
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onChange((hour + 23) % 24) },
                    contentPadding = PaddingValues(0.dp),
                    border = BorderStroke(1.dp, NocColors.BorderSubtle),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.size(30.dp)
                ) {
                    Text("-", color = NocColors.TextPrimary, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = String.format(Locale.US, "%02d:00", hour),
                    color = NocColors.NeonPurpleLight,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(
                    onClick = { onChange((hour + 1) % 24) },
                    contentPadding = PaddingValues(0.dp),
                    border = BorderStroke(1.dp, NocColors.BorderSubtle),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.size(30.dp)
                ) {
                    Text("+", color = NocColors.TextPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
