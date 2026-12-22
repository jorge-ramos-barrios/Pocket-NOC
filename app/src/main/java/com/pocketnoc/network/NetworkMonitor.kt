package com.pocketnoc.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.pocketnoc.R
import com.pocketnoc.model.CheckRecord
import com.pocketnoc.model.CheckType
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.LocalNetworkInfo
import com.pocketnoc.model.ServiceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NetworkMonitor {

    suspend fun checkEndpoint(
        endpoint: Endpoint,
        timeoutMs: Int = 3000,
        retriesOnFailure: Int = 1,
        retryDelayMs: Long = 1200L
    ): Endpoint {
        return withContext(Dispatchers.IO) {
            var attempt = 0
            var result: ProbeResult

            while (true) {
                val startTime = System.currentTimeMillis()
                result = when (endpoint.checkType) {
                    CheckType.TCP -> checkTcp(endpoint.host, endpoint.port, timeoutMs, startTime)
                    CheckType.HTTP -> checkHttp("http", endpoint.host, endpoint.port, timeoutMs, startTime)
                    CheckType.HTTPS -> checkHttp("https", endpoint.host, endpoint.port, timeoutMs, startTime)
                }
                if (result.status == ServiceStatus.UP || attempt >= retriesOnFailure) {
                    break
                }
                attempt++
                delay(retryDelayMs)
            }

            val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            val record = CheckRecord(
                timestamp = timestamp,
                latencyMs = result.latencyMs,
                status = result.status,
                httpCode = result.httpCode
            )

            endpoint.copy(
                status = result.status,
                latencyMs = result.latencyMs,
                httpCode = result.httpCode,
                lastChecked = timestamp,
                history = (endpoint.history + record).takeLast(30)
            )
        }
    }

    private data class ProbeResult(
        val status: ServiceStatus,
        val latencyMs: Long?,
        val httpCode: Int?
    )

    private fun checkTcp(host: String, port: Int, timeoutMs: Int, startTime: Long): ProbeResult {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            ProbeResult(ServiceStatus.UP, System.currentTimeMillis() - startTime, null)
        } catch (e: Exception) {
            ProbeResult(ServiceStatus.DOWN, null, null)
        }
    }

    private fun checkHttp(
        scheme: String,
        host: String,
        port: Int,
        timeoutMs: Int,
        startTime: Long
    ): ProbeResult {
        var connection: HttpURLConnection? = null
        return try {
            val cleanHost = host.removePrefix("http://").removePrefix("https://").trimEnd('/')
            val url = URL("$scheme://$cleanHost:$port")
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                instanceFollowRedirects = true
            }
            val code = connection.responseCode
            val latency = System.currentTimeMillis() - startTime
            val status = if (code in 200..399) ServiceStatus.UP else ServiceStatus.DOWN
            ProbeResult(status, latency, code)
        } catch (e: Exception) {
            ProbeResult(ServiceStatus.DOWN, null, null)
        } finally {
            connection?.disconnect()
        }
    }

    fun getLocalNetworkInfo(context: Context): LocalNetworkInfo {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(activeNetwork)

        val type = when {
            caps == null -> context.getString(R.string.net_offline)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> context.getString(R.string.net_wifi)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> context.getString(R.string.net_cellular)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> context.getString(R.string.net_ethernet)
            else -> context.getString(R.string.net_active)
        }

        val ip = runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            var foundIp = "N/A"
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (!intf.isUp || intf.isLoopback) continue
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        foundIp = addr.hostAddress ?: "N/A"
                        break
                    }
                }
                if (foundIp != "N/A") break
            }
            foundIp
        }.getOrDefault("N/A")

        return LocalNetworkInfo(connectionType = type, localIp = ip)
    }

    fun buildIncidentReport(
        context: Context,
        endpoints: List<Endpoint>,
        netInfo: LocalNetworkInfo
    ): String {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val upCount = endpoints.count { it.status == ServiceStatus.UP }
        val downCount = endpoints.count { it.status == ServiceStatus.DOWN }

        val sb = StringBuilder()
        sb.appendLine(context.getString(R.string.report_header))
        sb.appendLine(context.getString(R.string.report_date, now))
        sb.appendLine(context.getString(R.string.report_local_net, netInfo.connectionType, netInfo.localIp))
        sb.appendLine(context.getString(R.string.report_summary, upCount, downCount, endpoints.size))
        sb.appendLine("--------------------------")
        endpoints.forEach { ep ->
            val stateText = when (ep.status) {
                ServiceStatus.UP -> "UP (${ep.latencyMs ?: 0} ms${ep.httpCode?.let { ", HTTP $it" } ?: ""})"
                ServiceStatus.DOWN -> "DOWN${ep.httpCode?.let { " (HTTP $it)" } ?: " (TIMEOUT)"}"
                ServiceStatus.CHECKING -> "CHECKING"
                ServiceStatus.UNKNOWN -> context.getString(R.string.report_state_unknown)
            }
            sb.appendLine("[${ep.group}] ${ep.name} (${ep.checkType.name} ${ep.host}:${ep.port}) -> $stateText @ ${ep.lastChecked}")
        }
        return sb.toString().trim()
    }

    fun buildIncidentReport(endpoints: List<Endpoint>, netInfo: LocalNetworkInfo): String {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val upCount = endpoints.count { it.status == ServiceStatus.UP }
        val downCount = endpoints.count { it.status == ServiceStatus.DOWN }

        val sb = StringBuilder()
        sb.appendLine("=== POCKET NOC REPORT ===")
        sb.appendLine("Date: $now")
        sb.appendLine("Local network: ${netInfo.connectionType} (${netInfo.localIp})")
        sb.appendLine("Summary: " + upCount + " Active | " + downCount + " Down | " + endpoints.size + " Total")
        sb.appendLine("--------------------------")
        endpoints.forEach { ep ->
            val stateText = when (ep.status) {
                ServiceStatus.UP -> "UP (${ep.latencyMs ?: 0} ms${ep.httpCode?.let { ", HTTP $it" } ?: ""})"
                ServiceStatus.DOWN -> "DOWN${ep.httpCode?.let { " (HTTP $it)" } ?: " (TIMEOUT)"}"
                ServiceStatus.CHECKING -> "CHECKING"
                ServiceStatus.UNKNOWN -> "UNTESTED"
            }
            sb.appendLine("[${ep.group}] ${ep.name} (${ep.checkType.name} ${ep.host}:${ep.port}) -> $stateText @ ${ep.lastChecked}")
        }
        return sb.toString().trim()
    }
}
