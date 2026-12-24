package com.pocketnoc.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.pocketnoc.model.CheckRecord
import com.pocketnoc.model.CheckType
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.LocalNetworkInfo
import com.pocketnoc.model.ServiceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

object NetworkMonitor {

    private data class ProbeResult(
        val status: ServiceStatus,
        val latencyMs: Long?,
        val httpCode: Int?,
        val sslDaysRemaining: Long?,
        val keywordMatched: Boolean?
    )

    suspend fun checkEndpoint(
        endpoint: Endpoint,
        timeoutMs: Int = 3000,
        retriesOnFailure: Int = 1,
        failureThreshold: Int = 1
    ): Endpoint = withContext(Dispatchers.IO) {
        var result = runSingleProbe(endpoint, timeoutMs)
        var attemptsLeft = retriesOnFailure.coerceAtLeast(0)

        while (result.status == ServiceStatus.DOWN && attemptsLeft > 0) {
            delay(300L)
            result = runSingleProbe(endpoint, timeoutMs)
            attemptsLeft--
        }

        val now = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val record = CheckRecord(
            timestamp = now,
            latencyMs = result.latencyMs,
            status = result.status,
            httpCode = result.httpCode
        )
        val updatedHistory = (endpoint.history + record).takeLast(30)
        val resolvedSslDays = when (endpoint.checkType) {
            CheckType.HTTPS -> result.sslDaysRemaining ?: endpoint.sslDaysRemaining
            else -> null
        }
        val resolvedKeyword = if (endpoint.expectedKeyword.isBlank() || endpoint.checkType == CheckType.TCP) {
            null
        } else {
            result.keywordMatched
        }

        val safeThreshold = failureThreshold.coerceIn(1, 5)
        val nextFailures = if (result.status == ServiceStatus.UP) 0 else endpoint.consecutiveFailures + 1
        val effectiveStatus = when {
            result.status == ServiceStatus.UP -> ServiceStatus.UP
            nextFailures >= safeThreshold || endpoint.status == ServiceStatus.DOWN -> ServiceStatus.DOWN
            endpoint.status == ServiceStatus.UP -> ServiceStatus.UP
            else -> ServiceStatus.UNKNOWN
        }
        val effectiveLatency = if (effectiveStatus == ServiceStatus.UP && result.status == ServiceStatus.DOWN) {
            endpoint.latencyMs
        } else {
            result.latencyMs
        }

        endpoint.copy(
            status = effectiveStatus,
            latencyMs = effectiveLatency,
            httpCode = result.httpCode,
            lastChecked = now,
            history = updatedHistory,
            sslDaysRemaining = resolvedSslDays,
            keywordMatched = resolvedKeyword,
            consecutiveFailures = nextFailures
        )
    }

    private fun runSingleProbe(endpoint: Endpoint, timeoutMs: Int): ProbeResult {
        return when (endpoint.checkType) {
            CheckType.HTTP -> probeHttp(endpoint, isHttps = false, timeoutMs = timeoutMs)
            CheckType.HTTPS -> probeHttp(endpoint, isHttps = true, timeoutMs = timeoutMs)
            else -> probeTcp(endpoint, timeoutMs)
        }
    }

    private fun probeTcp(endpoint: Endpoint, timeoutMs: Int): ProbeResult {
        val cleanHost = endpoint.host.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore("/")
            .substringBefore(":")
        val startNs = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(cleanHost, endpoint.port), timeoutMs)
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            ProbeResult(
                status = ServiceStatus.UP,
                latencyMs = elapsedMs,
                httpCode = null,
                sslDaysRemaining = null,
                keywordMatched = null
            )
        } catch (_: Exception) {
            ProbeResult(
                status = ServiceStatus.DOWN,
                latencyMs = null,
                httpCode = null,
                sslDaysRemaining = null,
                keywordMatched = null
            )
        }
    }

    private fun probeHttp(endpoint: Endpoint, isHttps: Boolean, timeoutMs: Int): ProbeResult {
        val rawHost = endpoint.host.trim()
        val scheme = if (isHttps) "https" else "http"
        val defaultPort = if (isHttps) 443 else 80
        val urlString = if (rawHost.startsWith("http://", ignoreCase = true) || rawHost.startsWith("https://", ignoreCase = true)) {
            rawHost
        } else {
            val hostOnly = rawHost.substringBefore("/")
            val pathPart = if (rawHost.contains("/")) "/" + rawHost.substringAfter("/") else ""
            val portPart = if (endpoint.port == defaultPort || hostOnly.contains(":")) "" else ":${endpoint.port}"
            "$scheme://$hostOnly$portPart$pathPart"
        }

        val keyword = endpoint.expectedKeyword.trim()
        val startNs = System.nanoTime()
        var conn: HttpURLConnection? = null

        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Pocket-NOC/1.0")
            }

            val code = conn.responseCode
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

            val sslDays = if (conn is HttpsURLConnection) {
                runCatching {
                    val cert = conn.serverCertificates.firstOrNull() as? X509Certificate
                    cert?.let {
                        val diffMs = it.notAfter.time - System.currentTimeMillis()
                        TimeUnit.MILLISECONDS.toDays(diffMs)
                    }
                }.getOrNull()
            } else {
                null
            }

            val httpOk = code in 200..399
            if (!httpOk) {
                ProbeResult(
                    status = ServiceStatus.DOWN,
                    latencyMs = null,
                    httpCode = code,
                    sslDaysRemaining = sslDays,
                    keywordMatched = if (keyword.isNotEmpty()) false else null
                )
            } else if (keyword.isNotEmpty()) {
                val body = readBodySnippet(conn, maxChars = 65_536)
                val matched = body.contains(keyword, ignoreCase = true)
                ProbeResult(
                    status = if (matched) ServiceStatus.UP else ServiceStatus.DOWN,
                    latencyMs = if (matched) elapsedMs else null,
                    httpCode = code,
                    sslDaysRemaining = sslDays,
                    keywordMatched = matched
                )
            } else {
                ProbeResult(
                    status = ServiceStatus.UP,
                    latencyMs = elapsedMs,
                    httpCode = code,
                    sslDaysRemaining = sslDays,
                    keywordMatched = null
                )
            }
        } catch (_: Exception) {
            ProbeResult(
                status = ServiceStatus.DOWN,
                latencyMs = null,
                httpCode = null,
                sslDaysRemaining = null,
                keywordMatched = if (keyword.isNotEmpty()) false else null
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun readBodySnippet(conn: HttpURLConnection, maxChars: Int): String {
        val stream = runCatching { conn.inputStream }.getOrNull() ?: return ""
        return runCatching {
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                val sb = StringBuilder()
                val buffer = CharArray(2048)
                var total = 0
                while (total < maxChars) {
                    val read = reader.read(buffer, 0, minOf(buffer.size, maxChars - total))
                    if (read <= 0) break
                    sb.append(buffer, 0, read)
                    total += read
                }
                sb.toString()
            }
        }.getOrDefault("")
    }

    fun getLocalNetworkInfo(context: Context): LocalNetworkInfo {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(network)

        val type = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Active"
        }

        val ip = findLocalIpv4() ?: "N/A"
        return LocalNetworkInfo(connectionType = type, localIp = ip)
    }

    private fun findLocalIpv4(): String? {
        return runCatching {
            var fallback: String? = null
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val hostAddr = addr.hostAddress ?: continue
                        if (iface.name.startsWith("wlan") || iface.name.startsWith("eth")) {
                            return@runCatching hostAddr
                        }
                        if (fallback == null) fallback = hostAddr
                    }
                }
            }
            fallback
        }.getOrNull()
    }
}
