package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Http
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.network.HttpInspectResult
import com.pocketnoc.network.TracerouteHop

fun LazyListScope.httpInspectorSection(
    urlInput: String,
    onUrlChange: (String) -> Unit,
    method: String,
    onMethodChange: (String) -> Unit,
    isRunning: Boolean,
    result: HttpInspectResult?,
    error: String?,
    fieldColors: TextFieldColors,
    cardBorder: BorderStroke,
    onInspect: () -> Unit,
    onCopyValue: (String) -> Unit
) {
    item(key = "http_controls") {
        val haptics = LocalHapticFeedback.current
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = NocColors.SurfaceCard,
            border = cardBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Http,
                        contentDescription = null,
                        tint = NocColors.NeonBlue,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.http_title),
                            color = NocColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.http_subtitle),
                            color = NocColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = urlInput,
                    onValueChange = onUrlChange,
                    label = { Text(stringResource(R.string.http_url_label)) },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.http_method_label),
                        color = NocColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    listOf("GET", "HEAD").forEach { opt ->
                        FilterChip(
                            selected = method == opt,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onMethodChange(opt)
                            },
                            label = { Text(opt, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NocColors.NeonPurple,
                                selectedLabelColor = Color.White,
                                containerColor = NocColors.SurfaceElevated,
                                labelColor = NocColors.TextSecondary
                            )
                        )
                    }
                }

                if (error != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(error, color = NocColors.NeonRed, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(12.dp))

                val btnInteraction = remember { MutableInteractionSource() }
                val enabled = urlInput.isNotBlank() && !isRunning
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressBounce(btnInteraction, 0.97f)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (enabled) NocColors.PillPurpleGradient
                            else Brush.horizontalGradient(listOf(NocColors.SurfaceElevated, NocColors.SurfaceElevated))
                        )
                        .clickable(
                            interactionSource = btnInteraction,
                            indication = LocalIndication.current,
                            enabled = enabled
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onInspect()
                        }
                        .padding(vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                color = NocColors.NeonPurpleLight,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = stringResource(if (isRunning) R.string.http_running else R.string.http_run_action),
                            color = if (enabled) Color.White else NocColors.TextMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    if (result != null && result.error == null) {
        item(key = "http_summary") {
            val codeColor = when (result.statusCode) {
                in 200..299 -> NocColors.NeonMint
                in 300..399 -> NocColors.NeonBlue
                in 400..499 -> NocColors.NeonAmber
                else -> NocColors.NeonRed
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExtraStatTile(
                        label = stringResource(R.string.http_status_label),
                        value = "${result.statusCode}",
                        valueColor = codeColor,
                        modifier = Modifier.weight(1f)
                    )
                    ExtraStatTile(
                        label = stringResource(R.string.http_time_label),
                        value = "${result.totalTimeMs}ms",
                        valueColor = NocColors.NeonBlue,
                        modifier = Modifier.weight(1f)
                    )
                    ExtraStatTile(
                        label = stringResource(R.string.http_redirects_label),
                        value = "${result.redirectChain.size}",
                        valueColor = NocColors.NeonPurpleLight,
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NocColors.BgDark,
                    border = BorderStroke(1.dp, codeColor.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.http_final_url),
                            color = NocColors.TextMuted,
                            fontSize = 10.sp
                        )
                        Text(
                            text = result.finalUrl,
                            color = NocColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )

                        if (result.redirectChain.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.http_redirect_chain),
                                color = NocColors.NeonAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            result.redirectChain.forEach { hop ->
                                Text(
                                    text = hop,
                                    color = NocColors.TextSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        if (result.headers.isNotEmpty()) {
            item(key = "http_headers_title") {
                Text(
                    text = stringResource(R.string.http_headers_title, result.headers.size),
                    color = NocColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            itemsIndexed(result.headers) { idx, (key, value) ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NocColors.SurfaceCard,
                    border = cardBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .staggeredFadeSlide(idx)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = key,
                                color = NocColors.NeonPurpleLight,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = value,
                                color = NocColors.TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        }
                        IconButton(onClick = { onCopyValue("$key: $value") }) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = NocColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

fun LazyListScope.tracerouteSection(
    hostInput: String,
    onHostChange: (String) -> Unit,
    maxHops: Int,
    onMaxHopsChange: (Int) -> Unit,
    isTracing: Boolean,
    currentTtl: Int,
    hops: List<TracerouteHop>,
    error: String?,
    fieldColors: TextFieldColors,
    cardBorder: BorderStroke,
    onStartOrStop: () -> Unit,
    onCopyValue: (String) -> Unit
) {
    item(key = "trace_controls") {
        val haptics = LocalHapticFeedback.current
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = NocColors.SurfaceCard,
            border = cardBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulsingStatusDot(
                        color = if (isTracing) NocColors.NeonBlue else NocColors.NeonPurpleLight,
                        isPulsing = isTracing,
                        dotSize = 8.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.trace_title),
                            color = NocColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.trace_subtitle),
                            color = NocColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = hostInput,
                    onValueChange = onHostChange,
                    label = { Text(stringResource(R.string.trace_host_label)) },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.trace_max_hops_label),
                        color = NocColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(10, 15, 20, 30)) { opt ->
                            FilterChip(
                                selected = maxHops == opt,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onMaxHopsChange(opt)
                                },
                                label = { Text("$opt", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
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

                if (error != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(error, color = NocColors.NeonRed, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(12.dp))

                val traceBtnInteraction = remember { MutableInteractionSource() }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressBounce(traceBtnInteraction, 0.97f)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isTracing) Brush.horizontalGradient(listOf(NocColors.NeonRed, Color(0xFFB91C1C)))
                            else NocColors.PillPurpleGradient
                        )
                        .clickable(
                            interactionSource = traceBtnInteraction,
                            indication = LocalIndication.current
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStartOrStop()
                        }
                        .padding(vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isTracing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(if (isTracing) R.string.trace_stop_action else R.string.trace_start_action),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (isTracing) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.trace_running_hop, currentTtl.coerceAtLeast(1), maxHops),
                        color = NocColors.NeonBlue,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                } else if (hops.isNotEmpty() && hops.any { it.reachedTarget }) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.trace_completed, hops.size),
                        color = NocColors.NeonMint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    if (hops.isEmpty() && !isTracing) {
        item(key = "trace_empty") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NocColors.SurfaceCard,
                border = cardBorder,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.trace_empty_hint),
                    color = NocColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(18.dp)
                )
            }
        }
    } else {
        itemsIndexed(hops, key = { _, hop -> hop.ttl }) { idx, hop ->
            val accent = when {
                hop.reachedTarget -> NocColors.NeonMint
                hop.hostIp != null -> NocColors.NeonBlue
                else -> NocColors.TextMuted
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (hop.reachedTarget) NocColors.GreenTintBg.copy(alpha = 0.48f) else NocColors.SurfaceCard,
                border = BorderStroke(1.dp, accent.copy(alpha = if (hop.hostIp != null) 0.55f else 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredFadeSlide(idx)
                    .clickable(enabled = hop.hostIp != null) {
                        hop.hostIp?.let(onCopyValue)
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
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
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.2f))
                        ) {
                            Text(
                                text = "${hop.ttl}",
                                color = accent,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = hop.hostIp ?: stringResource(R.string.trace_timeout_hop),
                            color = if (hop.hostIp != null) NocColors.TextPrimary else NocColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            fontWeight = if (hop.reachedTarget) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hop.reachedTarget) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(NocColors.NeonMint.copy(alpha = 0.22f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.trace_reached_badge),
                                    color = NocColors.NeonMint,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Text(
                        text = hop.latencyMs?.let { "$it ms" } ?: "--",
                        color = accent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtraStatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NocColors.SurfaceCard,
        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.65f)),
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
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = NocColors.TextMuted,
                fontSize = 9.sp,
                maxLines = 1
            )
        }
    }
}
