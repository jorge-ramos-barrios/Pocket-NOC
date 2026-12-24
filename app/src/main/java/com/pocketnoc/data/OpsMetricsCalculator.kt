package com.pocketnoc.data

import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.ServiceStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToLong

data class OpsMetricsSummary(
    val availabilityPct: Double?,
    val avgLatencyMs: Long?,
    val totalIncidents: Int,
    val resolvedIncidents: Int,
    val mttrSeconds: Long?,
    val formattedAvailability: String,
    val formattedMttr: String,
    val formattedAvgLatency: String
)

object OpsMetricsCalculator {

    fun compute(
        endpoints: List<Endpoint>,
        alerts: List<AlertEvent>
    ): OpsMetricsSummary {
        val activeEndpoints = endpoints.filterNot { it.isPaused }
        val checkedRecords = activeEndpoints
            .flatMap { it.history }
            .filter { it.status == ServiceStatus.UP || it.status == ServiceStatus.DOWN }

        val availabilityPct: Double? = when {
            checkedRecords.isNotEmpty() -> {
                val upCount = checkedRecords.count { it.status == ServiceStatus.UP }
                (upCount * 100.0) / checkedRecords.size
            }
            activeEndpoints.any { it.status == ServiceStatus.UP || it.status == ServiceStatus.DOWN } -> {
                val measured = activeEndpoints.filter { it.status == ServiceStatus.UP || it.status == ServiceStatus.DOWN }
                val upCount = measured.count { it.status == ServiceStatus.UP }
                (upCount * 100.0) / measured.size
            }
            else -> null
        }

        val latencies = checkedRecords
            .filter { it.status == ServiceStatus.UP }
            .mapNotNull { it.latencyMs }
            .ifEmpty {
                activeEndpoints
                    .filter { it.status == ServiceStatus.UP }
                    .mapNotNull { it.latencyMs }
            }
        val avgLatencyMs = if (latencies.isNotEmpty()) latencies.average().roundToLong() else null

        val totalIncidents = alerts.count { it.isDown }
        val recoveryDurationsSec = mutableListOf<Long>()
        val openDownByNode = mutableMapOf<String, Long>()

        alerts.asReversed().forEach { event ->
            val key = "${event.endpointName}|${event.hostInfo}"
            val tsMs = parseAlertTimestampMs(event.timestamp) ?: return@forEach
            if (event.isDown) {
                if (!openDownByNode.containsKey(key)) {
                    openDownByNode[key] = tsMs
                }
            } else {
                val startedMs = openDownByNode.remove(key)
                if (startedMs != null && tsMs >= startedMs) {
                    recoveryDurationsSec.add((tsMs - startedMs) / 1000L)
                }
            }
        }

        val mttrSeconds = if (recoveryDurationsSec.isNotEmpty()) {
            recoveryDurationsSec.average().roundToLong()
        } else {
            null
        }

        return OpsMetricsSummary(
            availabilityPct = availabilityPct,
            avgLatencyMs = avgLatencyMs,
            totalIncidents = totalIncidents,
            resolvedIncidents = recoveryDurationsSec.size,
            mttrSeconds = mttrSeconds,
            formattedAvailability = availabilityPct?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--",
            formattedMttr = formatDuration(mttrSeconds),
            formattedAvgLatency = avgLatencyMs?.let { "${it}ms" } ?: "--"
        )
    }

    fun formatDuration(seconds: Long?): String {
        if (seconds == null || seconds < 0L) return "--"
        return when {
            seconds < 60L -> "${seconds}s"
            seconds < 3600L -> "${seconds / 60L}m ${seconds % 60L}s"
            else -> "${seconds / 3600L}h ${(seconds % 3600L) / 60L}m"
        }
    }

    fun buildTextSummaryBlock(
        metrics: OpsMetricsSummary,
        header: String,
        availLabel: String,
        mttrLabel: String,
        incidentsLabel: String,
        resolvedLabel: String,
        avgLatLabel: String
    ): String {
        return buildString {
            appendLine(header)
            appendLine("$availLabel: ${metrics.formattedAvailability} | $avgLatLabel: ${metrics.formattedAvgLatency}")
            appendLine("$incidentsLabel: ${metrics.totalIncidents} ($resolvedLabel: ${metrics.resolvedIncidents}) | $mttrLabel: ${metrics.formattedMttr}")
        }.trimEnd()
    }

    private fun parseAlertTimestampMs(raw: String): Long? {
        val trimmed = raw.trim()
        val nowCal = Calendar.getInstance()
        val currentYear = nowCal.get(Calendar.YEAR)

        return runCatching {
            val fmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).apply { isLenient = false }
            val parsedDate = fmt.parse(trimmed) ?: return null
            val cal = Calendar.getInstance().apply {
                time = parsedDate
                set(Calendar.YEAR, currentYear)
            }
            if (cal.timeInMillis > nowCal.timeInMillis + 86_400_000L) {
                cal.add(Calendar.YEAR, -1)
            }
            cal.timeInMillis
        }.getOrNull()
    }
}
