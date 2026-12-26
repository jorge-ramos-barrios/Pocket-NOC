package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.model.LatencyThresholds
import kotlin.math.roundToLong

private const val SLIDER_MIN_MS = 50f
private const val SLIDER_MAX_MS = 2000f
private const val MIN_GAP_MS = 50L

private fun clampSliderRange(warnMs: Long, critMs: Long): ClosedFloatingPointRange<Float> {
    val start = warnMs.toFloat().coerceIn(SLIDER_MIN_MS, SLIDER_MAX_MS - MIN_GAP_MS)
    val end = critMs.toFloat().coerceIn(start + MIN_GAP_MS, SLIDER_MAX_MS)
    return start..end
}

@Composable
fun LatencyThresholdsCard(
    thresholds: LatencyThresholds,
    cardBorder: BorderStroke,
    onUpdateThresholds: (LatencyThresholds) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var sliderRange by remember { mutableStateOf(clampSliderRange(thresholds.warningMs, thresholds.criticalMs)) }
    var warnInput by remember { mutableStateOf(thresholds.warningMs.toString()) }
    var critInput by remember { mutableStateOf(thresholds.criticalMs.toString()) }

    LaunchedEffect(thresholds.warningMs, thresholds.criticalMs) {
        sliderRange = clampSliderRange(thresholds.warningMs, thresholds.criticalMs)
        warnInput = thresholds.warningMs.toString()
        critInput = thresholds.criticalMs.toString()
    }

    val previewWarn = warnInput.toLongOrNull()?.coerceAtLeast(10L) ?: thresholds.warningMs
    val previewCrit = critInput.toLongOrNull()?.coerceAtLeast(previewWarn + 10L) ?: thresholds.criticalMs

    Surface(shape = RoundedCornerShape(16.dp), color = NocColors.SurfaceDark, border = cardBorder, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Speed, null, tint = NocColors.NeonAmber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.thresholds_title), color = NocColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.thresholds_range_subtitle), color = NocColors.TextSecondary, fontSize = 12.sp)
            RangeSlider(
                value = sliderRange,
                onValueChange = { raw ->
                    val s = ((raw.start / 10f).roundToLong() * 10L).coerceIn(50L, 1950L)
                    val e = ((raw.endInclusive / 10f).roundToLong() * 10L).coerceIn(s + MIN_GAP_MS, 2000L)
                    sliderRange = s.toFloat()..e.toFloat()
                    warnInput = s.toString()
                    critInput = e.toString()
                },
                valueRange = SLIDER_MIN_MS..SLIDER_MAX_MS,
                onValueChangeFinished = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onUpdateThresholds(LatencyThresholds(sliderRange.start.roundToLong(), sliderRange.endInclusive.roundToLong()))
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ThresholdInput(stringResource(R.string.thresholds_warning_short), warnInput, NocColors.NeonAmber, Modifier.weight(1f)) { d ->
                    warnInput = d
                    val w = d.toLongOrNull(); val c = critInput.toLongOrNull()
                    if (w != null && c != null && c > w) onUpdateThresholds(LatencyThresholds(w, c))
                }
                ThresholdInput(stringResource(R.string.thresholds_critical_short), critInput, NocColors.NeonRed, Modifier.weight(1f)) { d ->
                    critInput = d
                    val w = warnInput.toLongOrNull(); val c = d.toLongOrNull()
                    if (w != null && c != null && c > w) onUpdateThresholds(LatencyThresholds(w, c))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.thresholds_range_hint), color = NocColors.TextMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ThresholdInput(label: String, value: String, accent: Color, modifier: Modifier, onChange: (String) -> Unit) {
    Column(modifier) {
        Text(label, color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Surface(shape = RoundedCornerShape(10.dp), color = NocColors.BgDark.copy(alpha = 0.72f), border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                BasicTextField(
                    value = value,
                    onValueChange = { onChange(it.filter { ch -> ch.isDigit() }.take(4)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = TextStyle(color = NocColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier.weight(1f)
                )
                Text("ms", color = NocColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
        }
    }
}
