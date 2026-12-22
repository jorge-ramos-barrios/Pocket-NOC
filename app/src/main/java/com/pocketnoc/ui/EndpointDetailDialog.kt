package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pocketnoc.R
import com.pocketnoc.model.CheckRecord
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.ServiceStatus

@Composable
fun EndpointDetailDialog(
    endpoint: Endpoint,
    isChecking: Boolean,
    onDismiss: () -> Unit,
    onCheckSingle: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    val history = endpoint.history
    val validLatencies = history.mapNotNull { it.latencyMs }
    val upCount = history.count { it.status == ServiceStatus.UP }
    val downCount = history.count { it.status == ServiceStatus.DOWN }
    val uptimePct = if (history.isNotEmpty()) (upCount * 100) / history.size else 0
    val minLat = validLatencies.minOrNull()
    val avgLat = if (validLatencies.isNotEmpty()) validLatencies.average().toLong() else null
    val maxLat = validLatencies.maxOrNull()

    val statusColor = when (endpoint.status) {
        ServiceStatus.UP -> NocColors.NeonGreen
        ServiceStatus.DOWN -> NocColors.NeonRed
        ServiceStatus.CHECKING -> NocColors.NeonBlue
        ServiceStatus.UNKNOWN -> NocColors.TextMuted
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(20.dp),
            color = NocColors.SurfaceDark,
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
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
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = endpoint.name,
                                color = NocColors.TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${endpoint.checkType.name} • ${endpoint.host}:${endpoint.port} • ${endpoint.group}",
                                color = NocColors.TextSecondary,
                                fontSize = 12.sp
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

                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NocColors.BgDark,
                    border = BorderStroke(1.dp, NocColors.BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(165.dp)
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
                        LatencyChart(
                            history = history,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp, vertical = 16.dp)
                        )
                    }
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
                        value = if (minLat != null && maxLat != null) "$minLat / $maxLat" else "--",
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
                        onClick = onCheckSingle,
                        enabled = !isChecking,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NocColors.NeonPurple,
                            disabledContainerColor = NocColors.SurfaceElevated
                        ),
                        shape = RoundedCornerShape(10.dp),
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
                        shape = RoundedCornerShape(10.dp)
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
                        onClick = onDelete,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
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
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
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
private fun LatencyChart(
    history: List<CheckRecord>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        val maxLatency = (history.mapNotNull { it.latencyMs }.maxOrNull() ?: 100L).coerceAtLeast(20L).toFloat()

        for (i in 0..3) {
            val y = height * (i / 3f)
            drawLine(
                color = NocColors.BorderSubtle.copy(alpha = 0.5f),
                start = Offset(0f, y),
                end = Offset(width, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val stepX = if (history.size > 1) width / (history.size - 1) else 0f
        val linePath = Path()
        var started = false

        history.forEachIndexed { index, rec ->
            val x = if (history.size > 1) index * stepX else width / 2f
            if (rec.status == ServiceStatus.UP && rec.latencyMs != null) {
                val ratio = (rec.latencyMs.toFloat() / maxLatency).coerceIn(0f, 1f)
                val y = height - (ratio * (height * 0.85f)) - (height * 0.08f)
                if (!started) {
                    linePath.moveTo(x, y)
                    started = true
                } else {
                    linePath.lineTo(x, y)
                }
            } else {
                started = false
            }
        }

        drawPath(
            path = linePath,
            brush = Brush.horizontalGradient(
                colors = listOf(NocColors.NeonPurpleLight, NocColors.NeonBlue, NocColors.NeonGreen)
            ),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )

        history.forEachIndexed { index, rec ->
            val x = if (history.size > 1) index * stepX else width / 2f
            if (rec.status == ServiceStatus.UP && rec.latencyMs != null) {
                val ratio = (rec.latencyMs.toFloat() / maxLatency).coerceIn(0f, 1f)
                val y = height - (ratio * (height * 0.85f)) - (height * 0.08f)
                drawCircle(
                    color = NocColors.NeonGreen,
                    radius = 3.5.dp.toPx(),
                    center = Offset(x, y)
                )
            } else {
                drawCircle(
                    color = NocColors.NeonRed,
                    radius = 4.dp.toPx(),
                    center = Offset(x, height - 4.dp.toPx())
                )
            }
        }
    }
}
