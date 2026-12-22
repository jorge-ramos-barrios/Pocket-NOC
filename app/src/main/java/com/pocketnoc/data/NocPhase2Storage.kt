package com.pocketnoc.data

import android.content.Context
import com.pocketnoc.model.LatencyThresholds

private const val PHASE2_PREFS_NAME = "pocket_noc_prefs"
private const val KEY_WARN_MS = "latency_warn_ms_v1"
private const val KEY_CRIT_MS = "latency_crit_ms_v1"

fun NocStorage.loadLatencyThresholds(context: Context): LatencyThresholds {
    val prefs = context.getSharedPreferences(PHASE2_PREFS_NAME, Context.MODE_PRIVATE)
    val warn = prefs.getLong(KEY_WARN_MS, 150L).coerceAtLeast(10L)
    val crit = prefs.getLong(KEY_CRIT_MS, 500L).coerceAtLeast(warn + 50L)
    return LatencyThresholds(warningMs = warn, criticalMs = crit)
}

fun NocStorage.saveLatencyThresholds(context: Context, thresholds: LatencyThresholds) {
    val warn = thresholds.warningMs.coerceAtLeast(10L)
    val crit = thresholds.criticalMs.coerceAtLeast(warn + 50L)
    val prefs = context.getSharedPreferences(PHASE2_PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
        .putLong(KEY_WARN_MS, warn)
        .putLong(KEY_CRIT_MS, crit)
        .apply()
}
