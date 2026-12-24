package com.pocketnoc.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.data.NocDb
import com.pocketnoc.data.NocStorage
import com.pocketnoc.data.loadLatencySamples
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.ServiceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object MaintenanceWindowStore {
    private const val PREFS = "pocket_noc_maintenance_windows"
    private const val PREFIX = "until_"

    @Synchronized
    fun setResumeAt(context: Context, endpointId: String, resumeAtMs: Long) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(PREFIX + endpointId, resumeAtMs)
            .apply()
    }

    @Synchronized
    fun getResumeAt(context: Context, endpointId: String): Long? {
        val value = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(PREFIX + endpointId, 0L)
        return if (value > 0L) value else null
    }

    @Synchronized
    fun clear(context: Context, endpointId: String) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(PREFIX + endpointId)
            .apply()
    }

    @Synchronized
    fun clearMany(context: Context, endpointIds: Collection<String>) {
        if (endpointIds.isEmpty()) return
        val editor = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
        endpointIds.forEach { editor.remove(PREFIX + it) }
        editor.apply()
    }

    @Synchronized
    fun isExpired(context: Context, endpointId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = getResumeAt(context, endpointId) ?: return false
        return until <= nowMs
    }

    fun computeTomorrowMorningMs(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun formatPausedLabel(context: Context, endpointId: String): String {
        val until = getResumeAt(context, endpointId)
            ?: return context.getString(R.string.status_paused)
        val now = System.currentTimeMillis()
        if (until <= now) {
            return context.getString(R.string.status_paused)
        }
        val nowCal = Calendar.getInstance().apply { timeInMillis = now }
        val untilCal = Calendar.getInstance().apply { timeInMillis = until }
        val sameDay = nowCal.get(Calendar.YEAR) == untilCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == untilCal.get(Calendar.DAY_OF_YEAR)
        val pattern = if (sameDay) "HH:mm" else "dd/MM HH:mm"
        val formatted = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(until))
        return context.getString(R.string.status_paused_until, formatted)
    }
}

@Composable
fun MaintenancePauseDialog(
    endpointName: String,
    onDismiss: () -> Unit,
    onConfirm: (Long?) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val options = listOf(
        Pair(stringResource(R.string.pause_opt_15m)) { System.currentTimeMillis() + 15L * 60L * 1000L },
        Pair(stringResource(R.string.pause_opt_1h)) { System.currentTimeMillis() + 60L * 60L * 1000L },
        Pair(stringResource(R.string.pause_opt_4h)) { System.currentTimeMillis() + 4L * 60L * 60L * 1000L },
        Pair(stringResource(R.string.pause_opt_tomorrow)) { MaintenanceWindowStore.computeTomorrowMorningMs() },
        Pair(stringResource(R.string.pause_opt_indefinite)) { null }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NocColors.SurfaceDark,
        shape = RoundedCornerShape(18.dp),
        icon = {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = null,
                tint = NocColors.NeonAmber,
                modifier = Modifier.size(26.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.pause_dialog_title),
                color = NocColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.pause_dialog_subtitle, endpointName),
                    color = NocColors.TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                options.forEach { (label, resolver) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NocColors.BgDark.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onConfirm(resolver())
                            }
                    ) {
                        Text(
                            text = label,
                            color = NocColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(android.R.string.cancel),
                    color = NocColors.TextSecondary
                )
            }
        }
    )
}

private data class SlaNodeRow(
    val name: String,
    val target: String,
    val checkType: String,
    val totalChecks: Int,
    val downChecks: Int,
    val uptimePct: Double?,
    val avgMs: Double?,
    val p95Ms: Long?,
    val maxMs: Long?
)

private data class SlaReportData(
    val profileName: String,
    val days: Int,
    val generatedAt: String,
    val globalUptimePct: Double?,
    val totalChecks: Int,
    val totalDownEvents: Int,
    val nodes: List<SlaNodeRow>,
    val alerts: List<AlertEvent>
)

private object SlaReportExporter {

    suspend fun collect(
        context: Context,
        profileName: String,
        endpoints: List<Endpoint>,
        storage: NocStorage,
        alerts: List<AlertEvent>,
        days: Int
    ): SlaReportData = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val sinceMs = nowMs - (days.toLong() * 24L * 60L * 60L * 1000L)
        val dao = NocDb.get(context).samples()

        var sumChecks = 0
        var sumUp = 0
        var sumDown = 0

        val rows = endpoints.map { ep ->
            val dbSamples = runCatching { dao.rangeForEndpoint(ep.id, sinceMs) }.getOrDefault(emptyList())
            val statuses: List<String>
            val latencies: List<Long>

            if (dbSamples.isNotEmpty()) {
                statuses = dbSamples.map { it.status }
                latencies = dbSamples.mapNotNull { it.latencyMs }
            } else {
                val fallback = storage.loadLatencySamples(context, ep.id)
                    .filter { it.timestampEpochMs >= sinceMs }
                if (fallback.isNotEmpty()) {
                    statuses = fallback.map { it.status.name }
                    latencies = fallback.mapNotNull { it.latencyMs }
                } else {
                    statuses = ep.history.map { it.status.name }
                    latencies = ep.history.mapNotNull { it.latencyMs }
                }
            }

            val total = statuses.size
            val up = statuses.count { it == ServiceStatus.UP.name }
            val down = statuses.count { it == ServiceStatus.DOWN.name }
            sumChecks += total
            sumUp += up
            sumDown += down

            val sortedLat = latencies.sorted()
            val p95 = if (sortedLat.isNotEmpty()) {
                val idx = ((sortedLat.size - 1) * 0.95).toInt().coerceIn(0, sortedLat.lastIndex)
                sortedLat[idx]
            } else {
                null
            }

            SlaNodeRow(
                name = ep.name,
                target = "${ep.host}:${ep.port}",
                checkType = ep.checkType.name,
                totalChecks = total,
                downChecks = down,
                uptimePct = if (total > 0) (up * 100.0) / total else null,
                avgMs = if (sortedLat.isNotEmpty()) sortedLat.average() else null,
                p95Ms = p95,
                maxMs = sortedLat.lastOrNull()
            )
        }

        val generatedAt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(nowMs))
        val globalUptime = if (sumChecks > 0) (sumUp * 100.0) / sumChecks else null

        SlaReportData(
            profileName = profileName,
            days = days,
            generatedAt = generatedAt,
            globalUptimePct = globalUptime,
            totalChecks = sumChecks,
            totalDownEvents = sumDown,
            nodes = rows,
            alerts = alerts.take(40)
        )
    }

    fun buildHtml(context: Context, data: SlaReportData): String {
        val docTitle = esc(context.getString(R.string.sla_report_doc_title))
        val profileLbl = esc(context.getString(R.string.sla_report_profile))
        val periodLbl = esc(context.getString(R.string.sla_report_period))
        val genLbl = esc(context.getString(R.string.sla_report_generated))
        val daysStr = esc(context.getString(R.string.sla_report_days, data.days))
        val globalUp = data.globalUptimePct?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--"

        val rowsHtml = data.nodes.joinToString("\n") { row ->
            val upStr = row.uptimePct?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--"
            val avgStr = row.avgMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--"
            val p95Str = row.p95Ms?.let { "$it ms" } ?: "--"
            val maxStr = row.maxMs?.let { "$it ms" } ?: "--"
            val statusClass = when {
                row.uptimePct == null -> "muted"
                row.uptimePct >= 99.0 -> "ok"
                row.uptimePct >= 95.0 -> "warn"
                else -> "bad"
            }
            "<tr><td><strong>${esc(row.name)}</strong><div class='sub'>${esc(row.checkType)}</div></td>" +
                "<td class='mono'>${esc(row.target)}</td>" +
                "<td class='$statusClass'>$upStr</td>" +
                "<td>${row.downChecks}</td>" +
                "<td class='mono'>$avgStr</td>" +
                "<td class='mono'>$p95Str</td>" +
                "<td class='mono'>$maxStr</td></tr>"
        }

        val alertsHtml = if (data.alerts.isEmpty()) {
            "<p class='muted'>${esc(context.getString(R.string.sla_report_no_alerts))}</p>"
        } else {
            "<table><thead><tr><th>${esc(context.getString(R.string.incident_report_time))}</th>" +
                "<th>${esc(context.getString(R.string.sla_col_node))}</th>" +
                "<th>${esc(context.getString(R.string.sla_col_target))}</th>" +
                "<th>${esc(context.getString(R.string.incident_report_detail))}</th></tr></thead><tbody>" +
                data.alerts.joinToString("\n") { a ->
                    val cls = if (a.isDown) "bad" else "ok"
                    "<tr><td class='mono'>${esc(a.timestamp)}</td>" +
                        "<td><strong class='$cls'>${esc(a.endpointName)}</strong></td>" +
                        "<td class='mono'>${esc(a.hostInfo)}</td>" +
                        "<td>${esc(a.message)}</td></tr>"
                } + "</tbody></table>"
        }

        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>$docTitle</title>
<style>
  body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background:#0f1117; color:#e6edf3; margin:0; padding:24px; }
  .wrap { max-width:980px; margin:0 auto; }
  .hdr { background:#161b26; border:1px solid #2b3347; border-radius:14px; padding:20px; margin-bottom:18px; }
  h1 { margin:0 0 8px 0; font-size:22px; color:#c084fc; }
  .meta { color:#9aa4b2; font-size:13px; }
  .kpis { display:grid; grid-template-columns:repeat(auto-fit,minmax(170px,1fr)); gap:12px; margin-bottom:20px; }
  .kpi { background:#161b26; border:1px solid #2b3347; border-radius:12px; padding:14px; }
  .kpi .lbl { color:#9aa4b2; font-size:12px; }
  .kpi .val { font-size:22px; font-weight:700; margin-top:4px; }
  h2 { font-size:16px; margin:22px 0 10px 0; color:#e6edf3; }
  table { width:100%; border-collapse:collapse; background:#161b26; border:1px solid #2b3347; border-radius:10px; overflow:hidden; font-size:13px; }
  th, td { padding:10px 12px; text-align:left; border-bottom:1px solid #242b3d; }
  th { background:#1c2333; color:#9aa4b2; font-size:11px; text-transform:uppercase; letter-spacing:.04em; }
  .mono { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size:12px; }
  .sub { color:#8b95a5; font-size:11px; }
  .ok { color:#2dd4bf; font-weight:600; }
  .warn { color:#fbbf24; font-weight:600; }
  .bad { color:#f87171; font-weight:600; }
  .muted { color:#8b95a5; }
  @media print { body { background:#ffffff; color:#111827; } .hdr,.kpi,table { background:#ffffff; border-color:#d1d5db; } th { background:#f3f4f6; color:#374151; } h1 { color:#4f46e5; } }
</style>
</head>
<body>
<div class="wrap">
  <div class="hdr">
    <h1>$docTitle</h1>
    <div class="meta">$profileLbl: <strong>${esc(data.profileName)}</strong> &bull; $periodLbl: <strong>$daysStr</strong> &bull; $genLbl: <strong>${esc(data.generatedAt)}</strong></div>
  </div>
  <div class="kpis">
    <div class="kpi"><div class="lbl">${esc(context.getString(R.string.sla_report_global_uptime))}</div><div class="val ok">$globalUp</div></div>
    <div class="kpi"><div class="lbl">${esc(context.getString(R.string.sla_report_total_checks))}</div><div class="val">${data.totalChecks}</div></div>
    <div class="kpi"><div class="lbl">${esc(context.getString(R.string.sla_report_down_events))}</div><div class="val bad">${data.totalDownEvents}</div></div>
    <div class="kpi"><div class="lbl">${esc(context.getString(R.string.sla_report_nodes_count))}</div><div class="val">${data.nodes.size}</div></div>
  </div>
  <h2>${esc(context.getString(R.string.sla_report_nodes_section))}</h2>
  <table>
    <thead>
      <tr>
        <th>${esc(context.getString(R.string.sla_col_node))}</th>
        <th>${esc(context.getString(R.string.sla_col_target))}</th>
        <th>${esc(context.getString(R.string.sla_col_uptime))}</th>
        <th>${esc(context.getString(R.string.sla_col_down))}</th>
        <th>${esc(context.getString(R.string.sla_col_avg))}</th>
        <th>${esc(context.getString(R.string.sla_col_p95))}</th>
        <th>${esc(context.getString(R.string.sla_col_max))}</th>
      </tr>
    </thead>
    <tbody>$rowsHtml</tbody>
  </table>
  <h2>${esc(context.getString(R.string.sla_report_alerts_section))}</h2>
  $alertsHtml
</div>
</body>
</html>"""
    }

    fun writePdf(context: Context, data: SlaReportData, out: OutputStream) {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val maxY = 795f

        val pdf = PdfDocument()
        try {
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(88, 28, 135)
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(30, 41, 59)
                textSize = 12f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(71, 85, 105)
                textSize = 9f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(15, 23, 42)
                textSize = 9.5f
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(100, 116, 139)
                textSize = 9f
            }
            val linePaint = Paint().apply {
                color = android.graphics.Color.rgb(226, 232, 240)
                strokeWidth = 1f
            }
            val cardBgPaint = Paint().apply {
                color = android.graphics.Color.rgb(248, 250, 252)
            }

            var pageNumber = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas: Canvas = page.canvas
            var y = 46f

            fun ensureSpace(needed: Float) {
                if (y + needed > maxY) {
                    pdf.finishPage(page)
                    pageNumber++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    canvas = page.canvas
                    y = 46f
                }
            }

            canvas.drawText(context.getString(R.string.sla_report_doc_title), margin, y, titlePaint)
            y += 16f
            val metaLine = "${context.getString(R.string.sla_report_profile)}: ${data.profileName}   |   " +
                "${context.getString(R.string.sla_report_period)}: ${context.getString(R.string.sla_report_days, data.days)}   |   " +
                "${context.getString(R.string.sla_report_generated)}: ${data.generatedAt}"
            canvas.drawText(truncateText(metaLine, 98), margin, y, mutedPaint)
            y += 14f

            canvas.drawRect(margin, y, pageWidth - margin, y + 44f, cardBgPaint)
            val globalUp = data.globalUptimePct?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--"
            val colStep = (pageWidth - margin * 2f) / 4f
            val kpis = listOf(
                context.getString(R.string.sla_report_global_uptime) to globalUp,
                context.getString(R.string.sla_report_total_checks) to data.totalChecks.toString(),
                context.getString(R.string.sla_report_down_events) to data.totalDownEvents.toString(),
                context.getString(R.string.sla_report_nodes_count) to data.nodes.size.toString()
            )
            kpis.forEachIndexed { idx, (lbl, valStr) ->
                val x = margin + 8f + idx * colStep
                canvas.drawText(truncateText(lbl, 20), x, y + 16f, headerPaint)
                canvas.drawText(valStr, x, y + 34f, sectionPaint)
            }
            y += 62f

            canvas.drawText(context.getString(R.string.sla_report_nodes_section), margin, y, sectionPaint)
            y += 14f

            val xNode = margin
            val xTarget = 165f
            val xUp = 315f
            val xDown = 372f
            val xAvg = 412f
            val xP95 = 466f
            val xMax = 516f

            canvas.drawText(context.getString(R.string.sla_col_node), xNode, y, headerPaint)
            canvas.drawText(context.getString(R.string.sla_col_target), xTarget, y, headerPaint)
            canvas.drawText(context.getString(R.string.sla_col_uptime), xUp, y, headerPaint)
            canvas.drawText(context.getString(R.string.sla_col_down), xDown, y, headerPaint)
            canvas.drawText(context.getString(R.string.sla_col_avg), xAvg, y, headerPaint)
            canvas.drawText(context.getString(R.string.sla_col_p95), xP95, y, headerPaint)
            canvas.drawText(context.getString(R.string.sla_col_max), xMax, y, headerPaint)
            y += 6f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 13f

            data.nodes.forEach { row ->
                ensureSpace(18f)
                val upStr = row.uptimePct?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--"
                val avgStr = row.avgMs?.let { String.format(Locale.US, "%.0fms", it) } ?: "--"
                val p95Str = row.p95Ms?.let { "${it}ms" } ?: "--"
                val maxStr = row.maxMs?.let { "${it}ms" } ?: "--"
                canvas.drawText(truncateText(row.name, 22), xNode, y, bodyPaint)
                canvas.drawText(truncateText(row.target, 26), xTarget, y, mutedPaint)
                canvas.drawText(upStr, xUp, y, bodyPaint)
                canvas.drawText(row.downChecks.toString(), xDown, y, bodyPaint)
                canvas.drawText(avgStr, xAvg, y, bodyPaint)
                canvas.drawText(p95Str, xP95, y, bodyPaint)
                canvas.drawText(maxStr, xMax, y, bodyPaint)
                y += 16f
            }

            y += 12f
            ensureSpace(34f)
            canvas.drawText(context.getString(R.string.sla_report_alerts_section), margin, y, sectionPaint)
            y += 14f

            if (data.alerts.isEmpty()) {
                canvas.drawText(context.getString(R.string.sla_report_no_alerts), margin, y, mutedPaint)
            } else {
                data.alerts.forEach { alert ->
                    ensureSpace(16f)
                    val tag = if (alert.isDown) "DOWN" else "UP"
                    val line = "${alert.timestamp}  [$tag]  ${alert.endpointName} (${alert.hostInfo}) — ${alert.message}"
                    canvas.drawText(truncateText(line, 102), margin, y, bodyPaint)
                    y += 14f
                }
            }

            pdf.finishPage(page)
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
    }

    private fun truncateText(text: String, maxChars: Int): String {
        return if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
    }

    private fun esc(s: String): String {
        return s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}

@Composable
fun SlaExportSection(
    activeProfileName: String,
    endpoints: List<Endpoint>,
    storage: NocStorage,
    alerts: List<AlertEvent>
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var selectedDays by remember { mutableIntStateOf(30) }
    var isExporting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isExporting = true
        feedback = null
        scope.launch {
            val ok = runCatching {
                val report = SlaReportExporter.collect(
                    context = context,
                    profileName = activeProfileName,
                    endpoints = endpoints,
                    storage = storage,
                    alerts = alerts,
                    days = selectedDays
                )
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        SlaReportExporter.writePdf(context, report, out)
                    } ?: error("No output stream")
                }
                true
            }.getOrDefault(false)
            feedback = context.getString(
                if (ok) R.string.sla_export_success else R.string.sla_export_error
            ) to ok
            isExporting = false
        }
    }

    val htmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isExporting = true
        feedback = null
        scope.launch {
            val ok = runCatching {
                val report = SlaReportExporter.collect(
                    context = context,
                    profileName = activeProfileName,
                    endpoints = endpoints,
                    storage = storage,
                    alerts = alerts,
                    days = selectedDays
                )
                val html = SlaReportExporter.buildHtml(context, report)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(html.toByteArray(Charsets.UTF_8))
                    } ?: error("No output stream")
                }
                true
            }.getOrDefault(false)
            feedback = context.getString(
                if (ok) R.string.sla_export_success else R.string.sla_export_error
            ) to ok
            isExporting = false
        }
    }

    val safeStamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
    val safeProfile = activeProfileName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "profile" }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NocColors.SurfaceDark,
        border = BorderStroke(1.dp, NocColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sla_export_title),
                        color = NocColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.sla_export_subtitle),
                        color = NocColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(
                    7 to R.string.sla_window_7d,
                    30 to R.string.sla_window_30d,
                    90 to R.string.sla_window_90d
                ).forEach { (days, labelRes) ->
                    val selected = selectedDays == days
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) NocColors.NeonPurple.copy(alpha = 0.28f) else NocColors.BgDark.copy(alpha = 0.65f),
                        border = BorderStroke(
                            1.dp,
                            if (selected) NocColors.NeonPurpleLight else NocColors.BorderSubtle.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isExporting) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedDays = days
                            }
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            color = if (selected) NocColors.TextPrimary else NocColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .padding(vertical = 6.dp)
                                .fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    enabled = !isExporting && endpoints.isNotEmpty(),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        pdfLauncher.launch("PocketNOC_SLA_${safeProfile}_${selectedDays}d_$safeStamp.pdf")
                    },
                    border = BorderStroke(1.dp, NocColors.NeonPurpleLight.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PictureAsPdf,
                        contentDescription = null,
                        tint = NocColors.NeonPurpleLight,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(if (isExporting) R.string.sla_export_busy else R.string.sla_export_pdf),
                        color = NocColors.NeonPurpleLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    enabled = !isExporting && endpoints.isNotEmpty(),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        htmlLauncher.launch("PocketNOC_SLA_${safeProfile}_${selectedDays}d_$safeStamp.html")
                    },
                    border = BorderStroke(1.dp, NocColors.NeonMint.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = NocColors.NeonMint,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(if (isExporting) R.string.sla_export_busy else R.string.sla_export_html),
                        color = NocColors.NeonMint,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            feedback?.let { (msg, ok) ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = msg,
                    color = if (ok) NocColors.NeonMint else NocColors.NeonRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
