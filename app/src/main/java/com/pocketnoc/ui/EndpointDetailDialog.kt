package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.model.CheckRecord
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.evaluateSeverity
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EndpointDetailDialog(
    endpoint: Endpoint,
    isChecking: Boolean,
    thresholds: LatencyThresholds = LatencyThresholds(),
    onDismiss: () -> Unit,
    onCheckSingle: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var copied by remember { mutableStateOf(false) }

    val history = endpoint.history
    var selectedIndex by remember(history) { mutableStateOf<Int?>(null) }

    val validLatencies = history.mapNotNull { it.latencyMs }
    val upCount = history.count { it.status == ServiceStatus.UP }
    val downCount = history.count { it.status == ServiceStatus.DOWN }
    val uptimePct = if (history.isNotEmpty()) (upCount * 100) / history.size else 0
    val minLat = validLatencies.minOrNull()
    val avgLat = if (validLatencies.isNotEmpty()) validLatencies.average().toLong() else null
    val maxLat = validLatencies.maxOrNull()

    val severity = evaluateSeverity(endpoint.status, endpoint.latencyMs, thresholds)
    val statusColor = when (endpoint.status) {
        ServiceStatus.CHECKING -> NocColors.NeonBlue
        ServiceStatus.UNKNOWN -> NocColors.TextMuted
        ServiceStatus.DOWN -> NocColors.NeonRed
        ServiceStatus.UP -> when (severity) {
            HealthSeverity.OK -> NocColors.NeonGreen
            HealthSeverity.WARNING -> NocColors.NeonAmber
            HealthSeverity.CRITICAL -> NocColors.NeonRed
            HealthSeverity.UNKNOWN -> NocColors.TextMuted
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = endpoint.name,
                            color = NocColors.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${endpoint.checkType.name} •${endpoint.host}:${endpoint.port} •${endpoint.group}",
                            color = NocColors.TextSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        tint = NocColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val inspectedRecord = selectedIndex?.let { history.getOrNull(it) } ?: history.lastOrNull()
            if (inspectedRecord != null) {
                val recSeverity = evaluateSeverity(inspectedRecord.status, inspectedRecord.latencyMs, thresholds)
                val recColor = when {
                    inspectedRecord.status != ServiceStatus.UP -> NocColors.NeonRed
                    recSeverity == HealthSeverity.CRITICAL -> NocColors.NeonRed
                    recSeverity == HealthSeverity.WARNING -> NocColors.NeonAmber
                    else -> NocColors.NeonGreen
                }
                val recValueText = if (inspectedRecord.status == ServiceStatus.UP) {
                    "${inspectedRecord.latencyMs ?: 0} ms"
                } else {
                    inspectedRecord.httpCode?.let { "HTTP $it" } ?: "TIMEOUT"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedIndex != null) {
                            stringResource(R.string.chart_sample_label, inspectedRecord.timestamp)
                        } else {
                            stringResource(R.string.chart_latest_label) + " • " + inspectedRecord.timestamp
                        },
                        color = NocColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                    Text(
                        text = recValueText,
                        color = recColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NocColors.BgDark,
                border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(195.dp)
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
                    val scaleMax = (history.mapNotNull { it.latencyMs }.maxOrNull() ?: 100L).coerceAtLeast(20L)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 12.dp)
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
                                Text(
                                    text = "${scaleMax}ms",
                                    color = NocColors.TextMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp
                                )
                                Text(
                                    text = "${scaleMax / 2}ms",
                                    color = NocColors.TextMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp
                                )
                                Text(
                                    text = "0ms",
                                    color = NocColors.TextMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp
                                )
                            }

                            InteractiveLatencyChart(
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricBox(
                    label = stringResource(R.string.metric_uptime),
                    value = if (history.isEmpty()) "--" else "$uptimePct%",
                    valueColor = if (uptimePct >= 90 || history.isEmpty()) NocColors.NeonGreen else NocColors.NeonRed,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = stringResource(R.string.metric_average),
                    value = avgLat?.let { "$it ms" } ?: "--",
                    valueColor = NocColors.NeonBlue,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = stringResource(R.string.metric_min_max),
                    value = if (minLat != null && maxLat != null) "$minLat/$maxLat" else "--",
                    valueColor = NocColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = stringResource(R.string.metric_downs),
                    value = "$downCount",
                    valueColor = if (downCount == 0) NocColors.TextPrimary else NocColors.NeonRed,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCheckSingle()
                    },
                    enabled = !isChecking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocColors.NeonPurple,
                        disabledContainerColor = NocColors.SurfaceElevated
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isChecking) stringResource(R.string.action_testing) else stringResource(R.string.action_test),
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val latencyText = endpoint.latencyMs?.let { "$it ms" } ?: "TIMEOUT"
                        val avgText = avgLat?.let { "$it ms" } ?: "N/A"
                        val summary = buildString {
                            appendLine(context.getString(R.string.detail_summary_node, endpoint.name, endpoint.group))
                            appendLine(context.getString(R.string.detail_summary_target, endpoint.checkType.name, endpoint.host, endpoint.port))
                            appendLine(context.getString(R.string.detail_summary_status, endpoint.status.name, latencyText))
                            appendLine(context.getString(R.string.detail_summary_stats, uptimePct, avgText, downCount))
                            appendLine(context.getString(R.string.detail_summary_last, endpoint.lastChecked))
                        }.trim()
                        clipboard.setText(AnnotatedString(summary))
                        copied = true
                    },
                    border = BorderStroke(1.dp, NocColors.BorderSubtle),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        tint = NocColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (copied) stringResource(R.string.action_ok) else stringResource(R.string.action_copy),
                        color = NocColors.TextPrimary,
                        fontSize = 13.sp
                    )
                }

                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDelete()
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(NocColors.RedTintBg)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = NocColors.NeonRed
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NocColors.SurfaceElevated,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = valueColor,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = NocColors.TextMuted,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun InteractiveLatencyChart(
    history: List<CheckRecord>,
    thresholds: LatencyThresholds,
    scaleMax: Long,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val touchModifier = modifier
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

        for (i in 0..2) {
            val y = height * (i / 2f)
            drawLine(
                color = NocColors.BorderSubtle.copy(alpha = 0.45f),
                start = Offset(0f, y),
                end = Offset(width, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val stepX = if (history.size > 1) width / (history.size - 1) else 0f
        fun pointX(index: Int): Float = if (history.size > 1) index * stepX else width / 2f
        fun pointY(latencyMs: Long): Float {
            val ratio = (latencyMs.toFloat() / maxFloat).coerceIn(0f, 1f)
            return height - (ratio * (height * 0.86f)) - (height * 0.06f)
        }

        val linePath = Path()
        val areaPath = Path()
        var segStartX = 0f
        var segLastX = 0f
        var inSegment = false

        fun closeAreaSegment() {
            if (inSegment) {
                areaPath.lineTo(segLastX, height)
                areaPath.lineTo(segStartX, height)
                areaPath.close()
                inSegment = false
            }
        }

        history.forEachIndexed { index, rec ->
            val x = pointX(index)
            if (rec.status == ServiceStatus.UP && rec.latencyMs != null) {
                val y = pointY(rec.latencyMs)
                if (!inSegment) {
                    linePath.moveTo(x, y)
                    areaPath.moveTo(x, y)
                    segStartX = x
                    inSegment = true
                } else {
                    linePath.lineTo(x, y)
                    areaPath.lineTo(x, y)
                }
                segLastX = x
            } else {
                closeAreaSegment()
            }
        }
        closeAreaSegment()

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    NocColors.NeonBlue.copy(alpha = 0.28f),
                    NocColors.NeonPurple.copy(alpha = 0.08f),
                    Color.Transparent
                )
            )
        )

        drawPath(
            path = linePath,
            brush = Brush.horizontalGradient(
                colors = listOf(NocColors.NeonPurpleLight, NocColors.NeonBlue, NocColors.NeonGreen)
            ),
            style = Stroke(
                width = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        if (selectedIndex != null && selectedIndex in history.indices) {
            val selX = pointX(selectedIndex)
            drawLine(
                color = NocColors.NeonPurpleLight.copy(alpha = 0.65f),
                start = Offset(selX, 0f),
                end = Offset(selX, height),
                strokeWidth = 1.2.dp.toPx()
            )
        }

        history.forEachIndexed { index, rec ->
            val x = pointX(index)
            val isSelected = selectedIndex == index
            if (rec.status == ServiceStatus.UP && rec.latencyMs != null) {
                val y = pointY(rec.latencyMs)
                val sev = evaluateSeverity(rec.status, rec.latencyMs, thresholds)
                val dotColor = when (sev) {
                    HealthSeverity.OK -> NocColors.NeonGreen
                    HealthSeverity.WARNING -> NocColors.NeonAmber
                    HealthSeverity.CRITICAL -> NocColors.NeonRed
                    HealthSeverity.UNKNOWN -> NocColors.TextMuted
                }
                if (isSelected) {
                    drawCircle(
                        color = dotColor.copy(alpha = 0.3f),
                        radius = 8.dp.toPx(),
                        center = Offset(x, y)
                    )
                }
                drawCircle(
                    color = dotColor,
                    radius = if (isSelected) 4.5.dp.toPx() else 3.dp.toPx(),
                    center = Offset(x, y)
                )
            } else {
                val y = height - 4.dp.toPx()
                if (isSelected) {
                    drawCircle(
                        color = NocColors.NeonRed.copy(alpha = 0.3f),
                        radius = 8.dp.toPx(),
                        center = Offset(x, y)
                    )
                }
                drawCircle(
                    color = NocColors.NeonRed,
                    radius = if (isSelected) 4.5.dp.toPx() else 3.5.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }
    }
}
