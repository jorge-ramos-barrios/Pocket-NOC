package com.pocketnoc.data

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.HealthSeverity
import com.pocketnoc.model.LatencySample
import com.pocketnoc.model.LatencyThresholds
import com.pocketnoc.model.evaluateSeverity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private fun formatTs(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return sdf.format(Date(epochMs))
    }

    private fun formatFileStamp(): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return sdf.format(Date())
    }

    fun buildTextSummary(
        profileName: String,
        endpoints: List<Endpoint>,
        thresholds: LatencyThresholds = LatencyThresholds(),
        alerts: List<AlertEvent> = emptyList()
    ): String {
        val activeNodes = endpoints.filterNot { it.isPaused }
        val pausedCount = endpoints.count { it.isPaused }
        val okCount = activeNodes.count { evaluateSeverity(it.status, it.latencyMs, thresholds) == HealthSeverity.OK }
        val warnCount = activeNodes.count { evaluateSeverity(it.status, it.latencyMs, thresholds) == HealthSeverity.WARNING }
        val critCount = activeNodes.count { evaluateSeverity(it.status, it.latencyMs, thresholds) == HealthSeverity.CRITICAL }
        val ops = OpsMetricsCalculator.compute(endpoints, alerts)

        return buildString {
            appendLine("Pocket NOC Report - " + profileName)
            appendLine("Generated: " + formatTs(System.currentTimeMillis()))
            appendLine("Summary: OK=" + okCount + " / WARN=" + warnCount + " / CRIT=" + critCount + " / PAUSED=" + pausedCount + " / TOTAL=" + endpoints.size)
            appendLine(
                "Ops Metrics: Availability=" + ops.formattedAvailability +
                    " | Avg Latency=" + ops.formattedAvgLatency +
                    " | Incidents=" + ops.totalIncidents +
                    " (Resolved=" + ops.resolvedIncidents + ")" +
                    " | MTTR=" + ops.formattedMttr
            )
            appendLine("----------------------------------------")
            endpoints.forEach { ep ->
                if (ep.isPaused) {
                    appendLine("[PAUSED] " + ep.name + " (" + ep.host + ":" + ep.port + " / " + ep.checkType.name + ")")
                } else {
                    val sev = evaluateSeverity(ep.status, ep.latencyMs, thresholds)
                    val lat = ep.latencyMs?.let { it.toString() + " ms" } ?: "--"
                    val code = ep.httpCode?.let { " (HTTP " + it + ")" } ?: ""
                    appendLine("[" + sev.name + "] " + ep.name + " (" + ep.host + ":" + ep.port + " / " + ep.checkType.name + ") -> " + ep.status.name + " - " + lat + code)
                }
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
                    val safeName = ep.name.replace(",", " ").replace("\n", " ").replace("\r", " ")
                    val safeGroup = ep.group.replace(",", " ").replace("\n", " ").replace("\r", " ")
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

    fun shareCsvFile(
        context: Context,
        profileName: String,
        csvContent: String,
        chooserTitle: String
    ): Boolean {
        val safeProfile = profileName.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "profile" }
        val fileName = "pocket_noc_" + safeProfile + "_" + formatFileStamp() + ".csv"
        return shareExportFile(context, fileName, csvContent, "text/csv", chooserTitle)
    }

    fun shareJsonFile(
        context: Context,
        jsonContent: String,
        chooserTitle: String
    ): Boolean {
        val fileName = "pocket_noc_backup_" + formatFileStamp() + ".json"
        return shareExportFile(context, fileName, jsonContent, "application/json", chooserTitle)
    }

    fun shareEncryptedJsonFile(
        context: Context,
        encryptedJsonContent: String,
        chooserTitle: String
    ): Boolean {
        val fileName = "pocket_noc_backup_enc_" + formatFileStamp() + ".json"
        return shareExportFile(context, fileName, encryptedJsonContent, "application/json", chooserTitle)
    }

    private fun shareExportFile(
        context: Context,
        fileName: String,
        content: String,
        mimeType: String,
        chooserTitle: String
    ): Boolean {
        return runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(exportDir, fileName)
            outFile.writeText(content, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                outFile
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                clipData = ClipData.newRawUri(fileName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
