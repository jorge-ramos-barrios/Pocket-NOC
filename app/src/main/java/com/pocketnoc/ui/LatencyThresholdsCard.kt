package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.model.LatencyThresholds
import kotlin.math.roundToLong

private const val LATENCY_MIN_MS = 50L
private const val LATENCY_MAX_MS = 2000L
private const val LATENCY_STEP_MS = 25L

private fun snapLatencyMs(raw: Float): Long {
    val snapped = ((raw / LATENCY_STEP_MS).roundToLong()) * LATENCY_STEP_MS
    return snapped.coerceIn(LATENCY_MIN_MS, LATENCY_MAX_MS)
}

@Composable
fun LatencyThresholdsCard(
    thresholds: LatencyThresholds,
    cardBorder: BorderStroke,
    onUpdateThresholds: (LatencyThresholds) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val clampedWarn = thresholds.warningMs.coerceIn(LATENCY_MIN_MS, LATENCY_MAX_MS)
    val clampedCrit = thresholds.criticalMs.coerceIn(clampedWarn, LATENCY_MAX_MS)

    var sliderRange by remember(clampedWarn, clampedCrit) {
        mutableStateOf(clampedWarn.toFloat()..clampedCrit.toFloat())
    }

    val previewWarn = snapLatencyMs(sliderRange.start)
    val previewCrit = snapLatencyMs(sliderRange.endInclusive).coerceAtLeast(previewWarn)

    fun commitValues(warnMs: Long, critMs: Long) {
        val w = warnMs.coerceIn(LATENCY_MIN_MS, LATENCY_MAX_MS)
        val c = critMs.coerceIn(w, LATENCY_MAX_MS)
        sliderRange = w.toFloat()..c.toFloat()
        onUpdateThresholds(LatencyThresholds(warningMs = w, criticalMs = c))
    }

    val totalSpan = LATENCY_MAX_MS.toFloat()
    val greenWeight = (previewWarn.toFloat() / totalSpan).coerceAtLeast(0.03f)
    val amberWeight = ((previewCrit - previewWarn).toFloat() / totalSpan).coerceAtLeast(0.02f)
    val redWeight = ((LATENCY_MAX_MS - previewCrit).toFloat() / totalSpan).coerceAtLeast(0.03f)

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
                    text = stringResource(R.string.latency_custom_title),
                    color = NocColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.latency_custom_subtitle),
                color = NocColors.TextSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(NocColors.BgDark)
            ) {
                Box(
                    modifier = Modifier
                        .weight(greenWeight)
                        .fillMaxHeight()
                        .background(NocColors.NeonMint)
                )
                Box(
                    modifier = Modifier
                        .weight(amberWeight)
                        .fillMaxHeight()
                        .background(NocColors.NeonAmber)
                )
                Box(
                    modifier = Modifier
                        .weight(redWeight)
                        .fillMaxHeight()
                        .background(NocColors.NeonRed)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${stringResource(R.string.latency_zone_optimal)} <${previewWarn}ms",
                    color = NocColors.NeonMint,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${LATENCY_MIN_MS}–${LATENCY_MAX_MS}ms",
                    color = NocColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            RangeSlider(
                value = sliderRange,
                onValueChange = { updated ->
                    val s = snapLatencyMs(updated.start).toFloat()
                    val e = snapLatencyMs(updated.endInclusive).coerceAtLeast(s.toLong()).toFloat()
                    sliderRange = s..e
                },
                valueRange = LATENCY_MIN_MS.toFloat()..LATENCY_MAX_MS.toFloat(),
                onValueChangeFinished = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    commitValues(previewWarn, previewCrit)
                },
                colors = SliderDefaults.colors(
                    thumbColor = NocColors.NeonAmber,
                    activeTrackColor = NocColors.NeonAmber,
                    inactiveTrackColor = NocColors.BgDark
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))

            ThresholdAdjustRow(
                label = stringResource(R.string.latency_zone_warning),
                valueMs = previewWarn,
                accent = NocColors.NeonAmber,
                canDecrease = previewWarn > LATENCY_MIN_MS,
                canIncrease = previewWarn < previewCrit,
                onDecrease = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    commitValues(previewWarn - LATENCY_STEP_MS, previewCrit)
                },
                onIncrease = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    commitValues(previewWarn + LATENCY_STEP_MS, previewCrit)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            ThresholdAdjustRow(
                label = stringResource(R.string.latency_zone_critical),
                valueMs = previewCrit,
                accent = NocColors.NeonRed,
                canDecrease = previewCrit > previewWarn,
                canIncrease = previewCrit < LATENCY_MAX_MS,
                onDecrease = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    commitValues(previewWarn, previewCrit - LATENCY_STEP_MS)
                },
                onIncrease = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    commitValues(previewWarn, previewCrit + LATENCY_STEP_MS)
                }
            )

            if (previewWarn != 150L || previewCrit != 500L) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            commitValues(150L, 500L)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.latency_reset_default),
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

@Composable
private fun ThresholdAdjustRow(
    label: String,
    valueMs: Long,
    accent: Color,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(NocColors.BgDark.copy(alpha = 0.6f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${valueMs} ms",
                color = NocColors.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onDecrease,
                enabled = canDecrease,
                border = BorderStroke(1.dp, accent.copy(alpha = if (canDecrease) 0.55f else 0.2f)),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Remove,
                    contentDescription = null,
                    tint = if (canDecrease) accent else NocColors.TextSecondary.copy(alpha = 0.35f),
                    modifier = Modifier.size(16.dp)
                )
            }
            OutlinedButton(
                onClick = onIncrease,
                enabled = canIncrease,
                border = BorderStroke(1.dp, accent.copy(alpha = if (canIncrease) 0.55f else 0.2f)),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = if (canIncrease) accent else NocColors.TextSecondary.copy(alpha = 0.35f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
