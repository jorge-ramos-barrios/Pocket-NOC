package com.pocketnoc.ui

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pocketnoc.R
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.ServiceStatus
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object UiHintStore {
    private const val PREFS = "pocket_noc_ui_hints"
    private const val KEY_SETTINGS_DRAWER_HINT = "settings_drawer_hint_dismissed"

    fun isSettingsHintDismissed(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SETTINGS_DRAWER_HINT, false)
    }

    fun dismissSettingsHint(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SETTINGS_DRAWER_HINT, true)
            .apply()
    }
}

@Composable
fun SettingsShieldTrigger(
    isScanning: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NocColors.SurfaceDark.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.7f)),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 7.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Menu,
                contentDescription = stringResource(R.string.tab_settings),
                tint = NocColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            PocketNocShieldLogo(size = 30.dp, isScanning = isScanning)
        }
    }
}

@Composable
fun SettingsDrawerHintBanner(
    onOpen: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NocColors.SurfaceDark,
        border = BorderStroke(1.dp, NocColors.NeonPurpleLight.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                onDismiss()
                onOpen()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Menu,
                    contentDescription = null,
                    tint = NocColors.NeonPurpleLight,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.settings_drawer_hint_title),
                        color = NocColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.settings_drawer_hint_body),
                        color = NocColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = null,
                    tint = NocColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private data class GuardHealthSnapshot(
    val batteryUnrestricted: Boolean,
    val notificationsEnabled: Boolean,
    val dndBypassGranted: Boolean
)

private fun readGuardHealth(context: Context): GuardHealthSnapshot {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryOk = runCatching {
        pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    }.getOrDefault(false)

    val notifOk = runCatching {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }.getOrDefault(false)

    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    val dndOk = runCatching {
        nm?.isNotificationPolicyAccessGranted ?: false
    }.getOrDefault(false)

    return GuardHealthSnapshot(
        batteryUnrestricted = batteryOk,
        notificationsEnabled = notifOk,
        dndBypassGranted = dndOk
    )
}

private fun openAppDetailsIntent(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun openBatterySettings(context: Context) {
    val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val started = runCatching {
        context.startActivity(detailsIntent)
        true
    }.getOrDefault(false)
    if (!started) {
        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(listIntent) }
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    val started = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    if (!started) openAppDetailsIntent(context)
}

private fun openDndSettings(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val started = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    if (!started) openAppDetailsIntent(context)
}

@Composable
fun GuardHealthSection() {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = remember(context) { context.findLifecycleOwner() }
    var refreshTick by remember { mutableIntStateOf(0) }
    val snapshot = remember(refreshTick) { readGuardHealth(context) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    val coreReady = snapshot.batteryUnrestricted && snapshot.notificationsEnabled
    val headerAccent = if (coreReady) NocColors.NeonMint else NocColors.NeonAmber

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NocColors.SurfaceDark,
        border = BorderStroke(1.dp, headerAccent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Outlined.HealthAndSafety,
                    contentDescription = null,
                    tint = headerAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.guard_health_title),
                        color = NocColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(
                            if (coreReady) R.string.guard_health_ready
                            else R.string.guard_health_needs_attention
                        ),
                        color = headerAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            GuardHealthRow(
                title = stringResource(R.string.guard_health_battery_title),
                statusText = stringResource(
                    if (snapshot.batteryUnrestricted) R.string.guard_health_battery_ok
                    else R.string.guard_health_battery_warn
                ),
                dotColor = if (snapshot.batteryUnrestricted) NocColors.NeonMint else NocColors.NeonRed,
                showAction = !snapshot.batteryUnrestricted,
                onAction = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    openBatterySettings(context)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            GuardHealthRow(
                title = stringResource(R.string.guard_health_notif_title),
                statusText = stringResource(
                    if (snapshot.notificationsEnabled) R.string.guard_health_notif_ok
                    else R.string.guard_health_notif_warn
                ),
                dotColor = if (snapshot.notificationsEnabled) NocColors.NeonMint else NocColors.NeonRed,
                showAction = !snapshot.notificationsEnabled,
                onAction = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    openNotificationSettings(context)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            GuardHealthRow(
                title = stringResource(R.string.guard_health_dnd_title),
                statusText = stringResource(
                    if (snapshot.dndBypassGranted) R.string.guard_health_dnd_ok
                    else R.string.guard_health_dnd_optional
                ),
                dotColor = if (snapshot.dndBypassGranted) NocColors.NeonMint else NocColors.NeonAmber,
                showAction = !snapshot.dndBypassGranted,
                onAction = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    openDndSettings(context)
                }
            )
        }
    }
}

@Composable
private fun GuardHealthRow(
    title: String,
    statusText: String,
    dotColor: Color,
    showAction: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(NocColors.BgDark.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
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
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = title,
                    color = NocColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = statusText,
                    color = dotColor,
                    fontSize = 11.sp
                )
            }
        }
        if (showAction) {
            Spacer(modifier = Modifier.width(6.dp))
            OutlinedButton(
                onClick = onAction,
                border = BorderStroke(1.dp, dotColor.copy(alpha = 0.65f)),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(28.dp)
            ) {
                Text(
                    text = stringResource(R.string.guard_health_fix_btn),
                    color = dotColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun IncidentReportCopyButton(
    onCopyReport: () -> String,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000L)
            copied = false
        }
    }

    val accent = if (copied) NocColors.NeonMint else NocColors.NeonPurpleLight
    OutlinedButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            clipboard.setText(AnnotatedString(onCopyReport()))
            copied = true
        },
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
    ) {
        Icon(
            imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(
                if (copied) R.string.incident_report_copied
                else R.string.incident_copy_report
            ),
            color = accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun CompactIncidentCopyChip(
    onCopyReport: () -> String
) {
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000L)
            copied = false
        }
    }

    val accent = if (copied) NocColors.NeonMint else NocColors.TextSecondary
    OutlinedButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            clipboard.setText(AnnotatedString(onCopyReport()))
            copied = true
        },
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.height(30.dp)
    ) {
        Icon(
            imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = stringResource(
                if (copied) R.string.incident_report_copied
                else R.string.incident_copy_report
            ),
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

fun buildEndpointIncidentReport(
    context: Context,
    endpoint: Endpoint,
    latestLatencyMs: Long?,
    avgLatencyMs: Double?,
    maxLatencyMs: Long?,
    uptimePct: Double,
    packetLossPct: Double,
    jitterMs: Double?
): String {
    val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
    val statusLabel = when {
        endpoint.isPaused -> context.getString(R.string.incident_report_status_paused)
        endpoint.status == ServiceStatus.UP -> context.getString(R.string.incident_report_status_up)
        endpoint.status == ServiceStatus.DOWN -> context.getString(R.string.incident_report_status_down)
        else -> context.getString(R.string.incident_report_status_unknown)
    }

    val sb = StringBuilder()
    sb.appendLine(context.getString(R.string.incident_report_header))
    sb.appendLine("${context.getString(R.string.incident_report_node)}: ${endpoint.name}")
    sb.appendLine("${context.getString(R.string.incident_report_target)}: ${endpoint.host}:${endpoint.port} (${endpoint.checkType.name})")
    sb.appendLine("${context.getString(R.string.incident_report_status)}: $statusLabel")
    endpoint.httpCode?.let {
        sb.appendLine("${context.getString(R.string.incident_report_http)}: $it")
    }
    val latParts = buildList {
        latestLatencyMs?.let { add("${it} ms") }
        avgLatencyMs?.let { add("avg ${String.format(Locale.US, "%.1f", it)} ms") }
        maxLatencyMs?.let { add("max ${it} ms") }
    }
    if (latParts.isNotEmpty()) {
        sb.appendLine("${context.getString(R.string.incident_report_latency)}: ${latParts.joinToString(" | ")}")
    }
    sb.appendLine(
        "${context.getString(R.string.incident_report_uptime)}: " +
            "${String.format(Locale.US, "%.2f", uptimePct)}% | " +
            "${String.format(Locale.US, "%.2f", packetLossPct)}%"
    )
    jitterMs?.let {
        sb.appendLine("${context.getString(R.string.incident_report_jitter)}: ${String.format(Locale.US, "%.2f", it)} ms")
    }
    endpoint.sslDaysRemaining?.let {
        sb.appendLine("${context.getString(R.string.incident_report_ssl)}: ${it}d")
    }
    sb.append("${context.getString(R.string.incident_report_time)}: $nowStr")
    return sb.toString()
}

fun buildAlertIncidentReport(
    context: Context,
    alert: AlertEvent,
    ackOperator: String?,
    ackedAtMs: Long?
): String {
    val statusLabel = context.getString(
        if (alert.isDown) R.string.incident_report_status_down
        else R.string.incident_report_status_up
    )
    val sb = StringBuilder()
    sb.appendLine(context.getString(R.string.incident_report_header))
    sb.appendLine("${context.getString(R.string.incident_report_node)}: ${alert.endpointName}")
    sb.appendLine("${context.getString(R.string.incident_report_target)}: ${alert.hostInfo}")
    sb.appendLine("${context.getString(R.string.incident_report_status)}: $statusLabel")
    sb.appendLine("${context.getString(R.string.incident_report_detail)}: ${alert.message}")
    sb.appendLine("${context.getString(R.string.incident_report_time)}: ${alert.timestamp}")
    if (ackOperator != null && ackedAtMs != null) {
        val ackTime = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(ackedAtMs))
        sb.append("${context.getString(R.string.incident_report_ack)}: $ackOperator ($ackTime)")
    } else if (alert.isDown) {
        sb.append("${context.getString(R.string.incident_report_ack)}: ${context.getString(R.string.incident_report_ack_pending)}")
    }
    return sb.toString().trimEnd()
}
