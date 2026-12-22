package com.pocketnoc.data

import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.evaluateSeverity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private fun formatTs(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return sdf.format(Date(epochMs))
    }

    fun buildTextSummary(
        profileName: String,
        endpoints: List<Endpoint>,
        thresholds: LatencyThresholds = LatencyThresholds()
    ): String {
        val okCount = endpoints.count { evaluateSeverity(it.status, it.latencyMs, thresholds) == HealthSeverity.OK }
        val warnCount = endpoints.count { evaluateSeverity(it.status, it.latencyMs, thresholds) == HealthSeverity.WARNING }
        val critCount = endpoints.count { evaluateSeverity(it.status, it.latencyMs, thresholds) == HealthSeverity.CRITICAL }

        return buildString {
            appendLine("Pocket NOC Report | $profileName")
            appendLine("Generated: ${formatTs(System.currentTimeMillis())}")
            appendLine("Summary: OK=$okCount | WARN=$warnCount | CRIT=$critCount | TOTAL=${endpoints.size}")
            appendLine("----------------------------------------")
            endpoints.forEach { ep ->
                val sev = evaluateSeverity(ep.status, ep.latencyMs, thresholds)
                val lat = ep.latencyMs?.let { "${it} ms" } ?: "--"
                val code = ep.httpCode?.let { " | HTTP $it" } ?: ""
                appendLine("[$sev] ${ep.name} (${ep.host}:${ep.port} / ${ep.checkType.name}) -> ${ep.status.name} | $lat$code")
            }
        }.trimEnd()
    }

    fun buildCsvHistory(
        endpoints: List<Endpoint>,
        samplesByEndpointId: Map<String, List<LatencySample>>
    ): String {
        return buildString {
            appendLine("timestamp,endpoint_name,host,port,group,type,status,latency_ms,http_code")
            endpoints.forEach { ep ->
                val samples = samplesByEndpointId[ep.id].orEmpty()
                samples.forEach { s ->
                    val safeName = ep.name.replace(",", " ")
                    val safeGroup = ep.group.replace(",", " ")
                    appendLine(
                        listOf(
                            formatTs(s.timestampEpochMs),
                            safeName,
                            ep.host,
                            ep.port,
                            safeGroup,
                            ep.checkType.name,
                            s.status.name,
                            s.latencyMs?.toString() ?: "",
                            s.httpCode?.toString() ?: ""
                        ).joinToString(",")
                    )
                }
            }
        }.trimEnd()
    }
}
