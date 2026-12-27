package com.pocketnoc.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.model.CheckRecord
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.evaluateSeverity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EndpointDetailDialog(
    endpoint: Endpoint,
    isChecking: Boolean,
    thresholds: LatencyThresholds = LatencyThresholds(),
    fullHistory: List<CheckRecord> = endpoint.history,
    parentEndpoint: Endpoint? = null,
    affectedByParent: Endpoint? = null,
    onDismiss: () -> Unit,
    onCheckSingle: () -> Unit,
    onEdit: () -> Unit,
    onTogglePause: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var copied by remember { mutableStateOf(false) }

    val allHistory = if (fullHistory.size >= endpoint.history.size) fullHistory else endpoint.history
    var chartRange by remember(endpoint.id) { mutableStateOf(20) }
    val history = remember(allHistory, chartRange) {
        if (chartRange <= 0) allHistory else allHistory.takeLast(chartRange)
    }
    var selectedIndex by remember(history) {
        mutableStateOf(if (history.isNotEmpty()) history.lastIndex else null)
    }

    val validLatencies = remember(history) { history.mapNotNull { it.latencyMs } }
    val upCount = remember(history) { history.count { it.status == ServiceStatus.UP } }
    val downCount = remember(history) { history.count { it.status == ServiceStatus.DOWN } }
    val uptimePct = if (history.isNotEmpty()) (upCount * 100.0) / history.size else 0.0
    val packetLossPct = if (history.isNotEmpty()) (downCount * 100.0) / history.size else 0.0
    val avgLat = if (validLatencies.isNotEmpty()) validLatencies.average() else null
    val maxLat = validLatencies.maxOrNull()
    val latestLat = endpoint.latencyMs ?: validLatencies.lastOrNull()
    val jitterMs = remember(validLatencies) {
        if (validLatencies.size < 2) {
            null
        } else {
            var sumDiff = 0L
            for (i in 1 until validLatencies.size) {
                sumDiff += abs(validLatencies[i] - validLatencies[i - 1])
            }
            sumDiff.toDouble() / (validLatencies.size - 1)
        }
    }

    val severity = evaluateSeverity(endpoint.status, endpoint.latencyMs, thresholds)
    val statusColor = when {
        endpoint.isPaused -> NocColors.NeonAmber
        affectedByParent != null -> NocColors.NeonAmber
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

    val statusHeaderText = when {
        endpoint.isPaused -> stringResource(R.string.status_paused)
        affectedByParent != null -> stringResource(R.string.dep_affected_by, affectedByParent.name)
        endpoint.status == ServiceStatus.UP -> stringResource(R.string.status_active)
        endpoint.status == ServiceStatus.DOWN -> stringResource(R.string.badge_offline)
        endpoint.status == ServiceStatus.CHECKING -> stringResource(R.string.action_testing)
        else -> stringResource(R.string.status_ready)
    }.uppercase(Locale.getDefault())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NocColors.SurfaceDark,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = NocColors.BorderSubtle)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 34.dp)
                    ) {
                        PulsingStatusDot(
                            color = statusColor,
                            isPulsing = !endpoint.isPaused && (endpoint.status == ServiceStatus.UP || endpoint.status == ServiceStatus.CHECKING),
                            dotSize = 7.dp
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = statusHeaderText,
                            color = statusColor,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = null,
                                tint = NocColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = endpoint.name,
                            color = NocColors.TextPrimary,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 36.dp, top = 2.dp)
                    ) {
                        Text(
                            text = "${endpoint.host}:${endpoint.port}",
                            color = NocColors.TextSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(NocColors.SurfaceElevated)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = endpoint.group.uppercase(Locale.getDefault()),
                                color = NocColors.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val latencyText = endpoint.latencyMs?.let { "$it ms" } ?: "TIMEOUT"
                            val avgText = avgLat?.let { "${it.roundToInt()} ms" } ?: "N/A"
                            val statusText = if (endpoint.isPaused) context.getString(R.string.status_paused) else endpoint.status.name
                            val summary = buildString {
                                appendLine(context.getString(R.string.detail_summary_node, endpoint.name, endpoint.group))
                                appendLine(context.getString(R.string.detail_summary_target, endpoint.checkType.name, endpoint.host, endpoint.port))
                                appendLine(context.getString(R.string.detail_summary_status, statusText, latencyText))
                                appendLine(context.getString(R.string.detail_summary_stats, uptimePct.roundToInt(), avgText, downCount))
                                if (endpoint.notes.isNotBlank()) {
                                    appendLine(context.getString(R.string.detail_summary_notes, endpoint.notes))
                                }
                                appendLine(context.getString(R.string.detail_summary_last, endpoint.lastChecked))
                            }.trim()
                            clipboard.setText(AnnotatedString(summary))
                            copied = true
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = stringResource(R.string.action_copy),
                            tint = if (copied) NocColors.NeonMint else NocColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDelete()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = NocColors.NeonRed,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailActionPill(
                    icon = Icons.Outlined.PushPin,
                    label = stringResource(if (endpoint.isPinned) R.string.action_unpin else R.string.action_pin),
                    active = endpoint.isPinned,
                    activeColor = NocColors.NeonPurpleLight,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePin()
                    },
                    modifier = Modifier.weight(1f)
                )
                DetailActionPill(
                    icon = if (endpoint.isPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                    label = stringResource(if (endpoint.isPaused) R.string.action_resume else R.string.action_pause),
                    active = endpoint.isPaused,
                    activeColor = NocColors.NeonAmber,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePause()
                    },
                    modifier = Modifier.weight(1f)
                )
                DetailActionPill(
                    icon = Icons.Outlined.Edit,
                    label = stringResource(R.string.action_edit),
                    active = false,
                    activeColor = NocColors.NeonBlue,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onEdit()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            IncidentReportCopyButton(
                onCopyReport = {
                    buildEndpointIncidentReport(
                        context = context,
                        endpoint = endpoint,
                        latestLatencyMs = latestLat,
                        avgLatencyMs = avgLat,
                        maxLatencyMs = maxLat,
                        uptimePct = uptimePct,
                        packetLossPct = packetLossPct,
                        jitterMs = jitterMs
                    )
                }
            )

            if (affectedByParent != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NocColors.AmberTintBg.copy(alpha = 0.75f),
                    border = BorderStroke(1.dp, NocColors.NeonAmber.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Link, null, tint = NocColors.NeonAmber, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.dep_affected_by_banner, affectedByParent.name),
                            color = NocColors.NeonAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else if (parentEndpoint != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NocColors.SurfaceCard,
                    border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Link, null, tint = NocColors.NeonPurpleLight, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.dep_depends_on_value, parentEndpoint.name), color = NocColors.TextSecondary, fontSize = 11.sp)
                    }
                }
            }

            if (endpoint.isPaused) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NocColors.AmberTintBg.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, NocColors.NeonAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Pause,
                            contentDescription = null,
                            tint = NocColors.NeonAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.detail_paused_banner),
                            color = NocColors.NeonAmber,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            if (endpoint.notes.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NocColors.SurfaceCard,
                    border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Notes,
                            contentDescription = null,
                            tint = NocColors.NeonBlue,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.detail_notes_title),
                                color = NocColors.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = endpoint.notes,
                                color = NocColors.TextPrimary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (endpoint.sslDaysRemaining != null || endpoint.expectedKeyword.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val sslDays = endpoint.sslDaysRemaining
                    if (sslDays != null) {
                        val sslColor = when {
                            sslDays <= 14L -> NocColors.NeonRed
                            sslDays <= 30L -> NocColors.NeonAmber
                            else -> NocColors.NeonMint
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = sslColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, sslColor.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = sslColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = stringResource(R.string.detail_ssl_label),
                                        color = NocColors.TextMuted,
                                        fontSize = 9.sp
                                    )
                                    Text(
                                        text = if (sslDays < 0L) {
                                            stringResource(R.string.ssl_expired)
                                        } else {
                                            stringResource(R.string.ssl_days_remaining, sslDays)
                                        },
                                        color = sslColor,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (endpoint.expectedKeyword.isNotBlank()) {
                        val kwColor = when (endpoint.keywordMatched) {
                            true -> NocColors.NeonMint
                            false -> NocColors.NeonRed
                            null -> NocColors.TextSecondary
                        }
                        val kwState = when (endpoint.keywordMatched) {
                            true -> stringResource(R.string.detail_keyword_ok)
                            false -> stringResource(R.string.detail_keyword_miss)
                            null -> "--"
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = kwColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, kwColor.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FindInPage,
                                    contentDescription = null,
                                    tint = kwColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = stringResource(R.string.detail_keyword_label),
                                        color = NocColors.TextMuted,
                                        fontSize = 9.sp
                                    )
                                    Text(
                                        text = "$kwState • ${endpoint.expectedKeyword}",
                                        color = kwColor,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            val rangeOptions = listOf(10, 20, 30, 50, 0)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rangeOptions.forEach { count ->
                    val selected = chartRange == count
                    val label = if (count == 0) stringResource(R.string.chart_range_all) else count.toString()
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) NocColors.NeonPurpleVibrant else NocColors.SurfaceCard,
                        border = BorderStroke(
                            1.dp,
                            if (selected) NocColors.NeonPurpleLight else NocColors.BorderSubtle.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                chartRange = count
                            }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 9.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else NocColors.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val windowLabel = if (chartRange == 0) {
                stringResource(R.string.chart_range_all) + " · " + history.size
            } else {
                history.size.toString() + "/" + chartRange
            }
            val avgDisplay = avgLat?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--"
            val maxDisplay = maxLat?.let { "$it ms" } ?: "--"

            Text(
                text = stringResource(R.string.detail_latency_window, windowLabel),
                color = NocColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.detail_avg_max, avgDisplay, maxDisplay),
                color = NocColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NocColors.BgDark,
                border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
            ) {
                if (history.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.detail_chart_empty),
                            color = NocColors.TextMuted,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    val rawMax = history.mapNotNull { it.latencyMs }.maxOrNull() ?: 50L
                    val paddedMax = ((rawMax * 1.25).toLong()).coerceAtLeast(25L)
                    val scaleMax = ((paddedMax + 9L) / 10L) * 10L

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(42.dp)
                                    .padding(end = 6.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.End
                            ) {
                                listOf(
                                    scaleMax,
                                    (scaleMax * 3) / 4,
                                    scaleMax / 2,
                                    scaleMax / 4,
                                    0L
                                ).forEach { tick ->
                                    Text(
                                        text = "${tick}ms",
                                        color = NocColors.TextMuted,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.sp
                                    )
                                }
                            }

                            SmoothInteractiveChartBox(
                                history = history,
                                thresholds = thresholds,
                                scaleMax = scaleMax,
                                selectedIndex = selectedIndex,
                                onSelectIndex = { idx ->
                                    if (idx != selectedIndex) {
                                        selectedIndex = idx
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 42.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = history.first().timestamp,
                                color = NocColors.TextMuted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp
                            )
                            if (history.size >= 3) {
                                Text(
                                    text = history[history.size / 2].timestamp,
                                    color = NocColors.TextMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp
                                )
                            }
                            Text(
                                text = history.last().timestamp,
                                color = NocColors.TextMuted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp
                            )
                        }
                    }
                }
            }

            if (history.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.chart_tap_hint),
                    color = NocColors.TextMuted,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            val deltaVsAvg = if (latestLat != null && avgLat != null) latestLat - avgLat else null
            val deltaLabel = when {
                deltaVsAvg == null -> "--"
                deltaVsAvg >= 0.0 -> String.format(Locale.US, "+%.1fms", deltaVsAvg)
                else -> String.format(Locale.US, "%.1fms", deltaVsAvg)
            }
            val deltaColor = when {
                deltaVsAvg == null -> NocColors.TextMuted
                deltaVsAvg > 30.0 -> NocColors.NeonAmber
                else -> NocColors.NeonMint
            }

            val lossTag = when {
                packetLossPct <= 0.1 -> stringResource(R.string.status_optimal) to NocColors.NeonMint
                packetLossPct <= 10.0 -> stringResource(R.string.status_degraded) to NocColors.NeonAmber
                else -> stringResource(R.string.status_high) to NocColors.NeonRed
            }

            val jitterTag = when {
                jitterMs == null -> "--" to NocColors.TextMuted
                jitterMs <= 15.0 -> stringResource(R.string.status_stable) to NocColors.NeonMint
                jitterMs <= 50.0 -> stringResource(R.string.status_degraded) to NocColors.NeonAmber
                else -> stringResource(R.string.status_high) to NocColors.NeonRed
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailMetricCard(
                    title = stringResource(R.string.metric_latency),
                    value = latestLat?.let { "$it ms" } ?: "--",
                    trailing = deltaLabel,
                    trailingColor = deltaColor,
                    modifier = Modifier.weight(1f)
                )
                DetailMetricCard(
                    title = stringResource(R.string.metric_packet_loss),
                    value = if (history.isEmpty()) "--" else String.format(Locale.US, "%.1f%%", packetLossPct),
                    trailing = if (history.isEmpty()) "--" else lossTag.first,
                    trailingColor = if (history.isEmpty()) NocColors.TextMuted else lossTag.second,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailMetricCard(
                    title = stringResource(R.string.metric_uptime),
                    value = if (history.isEmpty()) "--" else String.format(Locale.US, "%.1f%%", uptimePct),
                    trailing = "${upCount}/${history.size}",
                    trailingColor = if (uptimePct >= 95.0 || history.isEmpty()) NocColors.NeonMint else NocColors.NeonAmber,
                    modifier = Modifier.weight(1f)
                )
                DetailMetricCard(
                    title = stringResource(R.string.metric_jitter),
                    value = jitterMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--",
                    trailing = jitterTag.first,
                    trailingColor = jitterTag.second,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            val testInteraction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressBounce(testInteraction, 0.97f)
                    .neonCardGlow(
                        glowColor = NocColors.NeonPurpleVibrant,
                        cornerRadius = 14.dp,
                        glowAlpha = if (isChecking) 0.12f else 0.25f
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (!isChecking) NocColors.PillPurpleGradient
                        else Brush.horizontalGradient(listOf(NocColors.SurfaceElevated, NocColors.SurfaceElevated))
                    )
                    .clickable(
                        interactionSource = testInteraction,
                        indication = LocalIndication.current,
                        enabled = !isChecking
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCheckSingle()
                    }
                    .padding(vertical = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = NocColors.NeonPurpleLight,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Bolt,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(if (isChecking) R.string.action_testing else R.string.action_test_connection),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) activeColor.copy(alpha = 0.16f) else NocColors.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (active) activeColor.copy(alpha = 0.75f) else NocColors.BorderSubtle.copy(alpha = 0.7f)
        ),
        modifier = modifier
            .pressBounce(interaction, 0.96f)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current
            ) { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) activeColor else NocColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = if (active) activeColor else NocColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DetailMetricCard(
    title: String,
    value: String,
    trailing: String,
    trailingColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = NocColors.SurfaceCard,
        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.72f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = title,
                color = NocColors.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = value,
                    color = NocColors.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = trailing,
                    color = trailingColor,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SmoothInteractiveChartBox(
    history: List<CheckRecord>,
    thresholds: LatencyThresholds,
    scaleMax: Long,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val reveal = remember(history) { Animatable(0f) }
    LaunchedEffect(history) {
        reveal.snapTo(0f)
        reveal.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
        )
    }

    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val chartWidthPx = with(density) { maxWidth.toPx() }
        val chartHeightPx = with(density) { maxHeight.toPx() }

        val touchModifier = Modifier
            .fillMaxSize()
            .pointerInput(history) {
                detectTapGestures { offset ->
                    if (history.isNotEmpty() && size.width > 0) {
                        val idx = if (history.size == 1) {
                            0
                        } else {
                            ((offset.x / size.width.toFloat()) * (history.size - 1))
                                .roundToInt()
                                .coerceIn(0, history.lastIndex)
                        }
                        onSelectIndex(idx)
                    }
                }
            }
            .pointerInput(history) {
                detectHorizontalDragGestures { change, _ ->
                    if (history.isNotEmpty() && size.width > 0) {
                        val idx = if (history.size == 1) {
                            0
                        } else {
                            ((change.position.x / size.width.toFloat()) * (history.size - 1))
                                .roundToInt()
                                .coerceIn(0, history.lastIndex)
                        }
                        onSelectIndex(idx)
                    }
                }
            }

        Canvas(modifier = touchModifier) {
            val width = size.width
            val height = size.height
            val maxFloat = scaleMax.toFloat().coerceAtLeast(20f)
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

            for (i in 0..4) {
                val y = height * (i / 4f)
                drawLine(
                    color = NocColors.BorderSubtle.copy(alpha = 0.48f),
                    start = Offset(0f, y),
                    end = Offset(width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = if (i == 4) null else dashEffect
                )
            }

            val stepX = if (history.size > 1) width / (history.size - 1) else 0f
            fun pointX(index: Int): Float = if (history.size > 1) index * stepX else width / 2f
            fun pointY(latencyMs: Long): Float {
                val ratio = (latencyMs.toFloat() / maxFloat).coerceIn(0f, 1f)
                return height - (ratio * (height * 0.90f)) - (height * 0.04f)
            }

            val critStop = (1f - (thresholds.criticalMs.toFloat() / maxFloat)).coerceIn(0f, 0.92f)
            val warnStop = (1f - (thresholds.warningMs.toFloat() / maxFloat)).coerceIn(critStop, 0.96f)

            val strokeBrush = when {
                scaleMax < thresholds.warningMs -> Brush.verticalGradient(
                    colors = listOf(NocColors.NeonMint, NocColors.NeonGreen)
                )
                scaleMax < thresholds.criticalMs -> Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to NocColors.NeonAmber,
                        warnStop to NocColors.NeonAmber,
                        (warnStop + 0.06f).coerceAtMost(1f) to NocColors.NeonMint,
                        1f to NocColors.NeonGreen
                    )
                )
                else -> Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to NocColors.NeonRed,
                        critStop to NocColors.NeonRed,
                        warnStop to NocColors.NeonAmber,
                        (warnStop + 0.06f).coerceAtMost(1f) to NocColors.NeonMint,
                        1f to NocColors.NeonGreen
                    )
                )
            }

            val areaBrush = when {
                scaleMax < thresholds.warningMs -> Brush.verticalGradient(
                    colors = listOf(
                        NocColors.NeonMint.copy(alpha = 0.34f),
                        NocColors.NeonGreen.copy(alpha = 0.03f)
                    )
                )
                scaleMax < thresholds.criticalMs -> Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to NocColors.NeonAmber.copy(alpha = 0.38f),
                        warnStop to NocColors.NeonAmber.copy(alpha = 0.24f),
                        (warnStop + 0.06f).coerceAtMost(1f) to NocColors.NeonMint.copy(alpha = 0.16f),
                        1f to Color.Transparent
                    )
                )
                else -> Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to NocColors.NeonRed.copy(alpha = 0.44f),
                        critStop to NocColors.NeonRed.copy(alpha = 0.32f),
                        warnStop to NocColors.NeonAmber.copy(alpha = 0.22f),
                        (warnStop + 0.06f).coerceAtMost(1f) to NocColors.NeonMint.copy(alpha = 0.14f),
                        1f to Color.Transparent
                    )
                )
            }

            val linePath = Path()
            val areaPath = Path()
            val currentSegment = mutableListOf<Offset>()

            fun flushSegment() {
                if (currentSegment.isEmpty()) return
                if (currentSegment.size == 1) {
                    val p = currentSegment.first()
                    linePath.moveTo(p.x, p.y)
                    linePath.lineTo(p.x + 1f, p.y)
                } else {
                    val first = currentSegment.first()
                    linePath.moveTo(first.x, first.y)
                    areaPath.moveTo(first.x, first.y)
                    for (i in 0 until currentSegment.lastIndex) {
                        val p0 = currentSegment[i]
                        val p1 = currentSegment[i + 1]
                        val ctrlX = (p0.x + p1.x) / 2f
                        linePath.cubicTo(ctrlX, p0.y, ctrlX, p1.y, p1.x, p1.y)
                        areaPath.cubicTo(ctrlX, p0.y, ctrlX, p1.y, p1.x, p1.y)
                    }
                    val last = currentSegment.last()
                    areaPath.lineTo(last.x, height)
                    areaPath.lineTo(first.x, height)
                    areaPath.close()
                }
                currentSegment.clear()
            }

            history.forEachIndexed { index, rec ->
                if (rec.status == ServiceStatus.UP && rec.latencyMs != null) {
                    currentSegment.add(Offset(pointX(index), pointY(rec.latencyMs)))
                } else {
                    flushSegment()
                }
            }
            flushSegment()

            clipRect(right = width * reveal.value) {
                drawPath(path = areaPath, brush = areaBrush)

                drawPath(
                    path = linePath,
                    brush = strokeBrush,
                    alpha = 0.30f,
                    style = Stroke(
                        width = 6.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                drawPath(
                    path = linePath,
                    brush = strokeBrush,
                    style = Stroke(
                        width = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            history.forEachIndexed { index, rec ->
                if (rec.status != ServiceStatus.UP) {
                    drawCircle(
                        color = NocColors.NeonRed,
                        radius = 3.5.dp.toPx(),
                        center = Offset(pointX(index), height - 4.dp.toPx())
                    )
                }
            }

            if (selectedIndex != null && selectedIndex in history.indices && reveal.value > 0.6f) {
                val selRec = history[selectedIndex]
                val selX = pointX(selectedIndex)
                val selY = if (selRec.status == ServiceStatus.UP && selRec.latencyMs != null) {
                    pointY(selRec.latencyMs)
                } else {
                    height - 4.dp.toPx()
                }
                val selSev = evaluateSeverity(selRec.status, selRec.latencyMs, thresholds)
                val dotColor = when {
                    selRec.status != ServiceStatus.UP -> NocColors.NeonRed
                    selSev == HealthSeverity.CRITICAL -> NocColors.NeonRed
                    selSev == HealthSeverity.WARNING -> NocColors.NeonAmber
                    else -> NocColors.NeonMint
                }

                drawLine(
                    color = NocColors.NeonPurpleLight.copy(alpha = 0.7f),
                    start = Offset(selX, 0f),
                    end = Offset(selX, height),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = dashEffect
                )
                drawCircle(
                    color = dotColor.copy(alpha = 0.28f),
                    radius = 9.dp.toPx(),
                    center = Offset(selX, selY)
                )
                drawCircle(
                    color = NocColors.BgDark,
                    radius = 4.5.dp.toPx(),
                    center = Offset(selX, selY)
                )
                drawCircle(
                    color = dotColor,
                    radius = 3.2.dp.toPx(),
                    center = Offset(selX, selY)
                )
            }
        }

        val activeSample = selectedIndex?.let { history.getOrNull(it) }
        if (activeSample != null && selectedIndex != null && chartWidthPx > 0f) {
            val stepX = if (history.size > 1) chartWidthPx / (history.size - 1) else 0f
            val anchorX = if (history.size > 1) selectedIndex * stepX else chartWidthPx / 2f
            val tooltipWidthPx = with(density) { 104.dp.toPx() }
            val tooltipHeightPx = with(density) { 44.dp.toPx() }
            val rawX = if (anchorX + tooltipWidthPx + 18f < chartWidthPx) {
                anchorX + 14f
            } else {
                anchorX - tooltipWidthPx - 14f
            }
            val clampedX = rawX.coerceIn(4f, (chartWidthPx - tooltipWidthPx - 4f).coerceAtLeast(4f))

            val maxFloat = scaleMax.toFloat().coerceAtLeast(20f)
            val anchorY = if (activeSample.status == ServiceStatus.UP && activeSample.latencyMs != null) {
                val ratio = (activeSample.latencyMs.toFloat() / maxFloat).coerceIn(0f, 1f)
                chartHeightPx - (ratio * (chartHeightPx * 0.90f)) - (chartHeightPx * 0.04f)
            } else {
                chartHeightPx - tooltipHeightPx - 8f
            }
            val clampedY = (anchorY - tooltipHeightPx / 2f)
                .coerceIn(4f, (chartHeightPx - tooltipHeightPx - 4f).coerceAtLeast(4f))

            val sampleSeverity = evaluateSeverity(activeSample.status, activeSample.latencyMs, thresholds)
            val valueColor = when {
                activeSample.status != ServiceStatus.UP -> NocColors.NeonRed
                sampleSeverity == HealthSeverity.CRITICAL -> NocColors.NeonRed
                sampleSeverity == HealthSeverity.WARNING -> NocColors.NeonAmber
                else -> NocColors.TextPrimary
            }
            val valueLabel = if (activeSample.status == ServiceStatus.UP) {
                "${activeSample.latencyMs ?: 0} ms"
            } else {
                activeSample.httpCode?.let { "HTTP $it" } ?: "TIMEOUT"
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = NocColors.SurfaceElevated.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, NocColors.BorderSubtle),
                modifier = Modifier
                    .width(104.dp)
                    .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
            ) {
                Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
                    Text(
                        text = activeSample.timestamp,
                        color = NocColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        maxLines = 1
                    )
                    Text(
                        text = valueLabel,
                        color = valueColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
