package com.pocketnoc.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

data class HttpInspectResult(
    val requestUrl: String,
    val finalUrl: String,
    val method: String,
    val statusCode: Int,
    val statusMessage: String,
    val totalTimeMs: Long,
    val redirectChain: List<String>,
    val headers: List<Pair<String, String>>,
    val error: String? = null
)

data class TracerouteHop(
    val ttl: Int,
    val hostIp: String?,
    val latencyMs: Long?,
    val reachedTarget: Boolean
)

object NetworkToolsExtra {

    suspend fun inspectHttp(
        rawUrl: String,
        method: String = "GET",
        timeoutMs: Int = 6000
    ): HttpInspectResult = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val initialUrl = if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val safeMethod = if (method.equals("HEAD", ignoreCase = true)) "HEAD" else "GET"
        val redirects = mutableListOf<String>()
        var currentUrl = initialUrl
        val startNs = System.nanoTime()

        try {
            var hop = 0
            while (hop <= 6) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = safeMethod
                        connectTimeout = timeoutMs
                        readTimeout = timeoutMs
                        instanceFollowRedirects = false
                        setRequestProperty("User-Agent", "Pocket-NOC/1.0")
                        setRequestProperty("Accept", "*/*")
                    }

                    val code = conn.responseCode
                    val message = conn.responseMessage.orEmpty()
                    val location = conn.getHeaderField("Location")

                    if (code in 300..399 && !location.isNullOrBlank() && hop < 6) {
                        val nextUrl = URL(URL(currentUrl), location).toString()
                        redirects.add("$code -> $nextUrl")
                        currentUrl = nextUrl
                        hop++
                        continue
                    }

                    val headers = conn.headerFields
                        .entries
                        .filter { !it.key.isNullOrBlank() }
                        .map { (k, v) -> k!! to v.joinToString(", ") }
                        .sortedBy { it.first.lowercase() }

                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    return@withContext HttpInspectResult(
                        requestUrl = initialUrl,
                        finalUrl = currentUrl,
                        method = safeMethod,
                        statusCode = code,
                        statusMessage = message,
                        totalTimeMs = elapsedMs,
                        redirectChain = redirects,
                        headers = headers
                    )
                } finally {
                    conn?.disconnect()
                }
            }

            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            HttpInspectResult(
                requestUrl = initialUrl,
                finalUrl = currentUrl,
                method = safeMethod,
                statusCode = 0,
                statusMessage = "",
                totalTimeMs = elapsedMs,
                redirectChain = redirects,
                headers = emptyList(),
                error = "Too many redirects"
            )
        } catch (e: Exception) {
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            HttpInspectResult(
                requestUrl = initialUrl,
                finalUrl = currentUrl,
                method = safeMethod,
                statusCode = 0,
                statusMessage = "",
                totalTimeMs = elapsedMs,
                redirectChain = redirects,
                headers = emptyList(),
                error = e.javaClass.simpleName + (e.message?.let { ": $it" } ?: "")
            )
        }
    }

    suspend fun runTraceroute(
        rawHost: String,
        maxHops: Int = 15,
        timeoutSec: Int = 2,
        onHop: suspend (TracerouteHop) -> Unit
    ) = withContext(Dispatchers.IO) {
        val cleanHost = rawHost.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore("/")
            .substringBefore(":")
            .trim()

        if (cleanHost.isEmpty() || !Regex("^[a-zA-Z0-9._:-]+$").matches(cleanHost)) {
            return@withContext
        }

        val targetIp = runCatching {
            InetAddress.getByName(cleanHost).hostAddress
        }.getOrNull() ?: cleanHost

        val safeMax = maxHops.coerceIn(1, 30)
        val ipv4Regex = Regex("(\\d{1,3}(?:\\.\\d{1,3}){3})")
        val timeRegex = Regex("time=([0-9.]+)")

        for (ttl in 1..safeMax) {
            if (!currentCoroutineContext().isActive) break

            val hop = runCatching {
                val startNs = System.nanoTime()
                val process = ProcessBuilder(
                    "/system/bin/ping",
                    "-c", "1",
                    "-t", ttl.toString(),
                    "-W", timeoutSec.coerceIn(1, 4).toString(),
                    targetIp
                ).redirectErrorStream(true).start()

                val output = process.inputStream.bufferedReader().use { it.readText() }
                val finished = process.waitFor(timeoutSec * 1000L + 1200L, TimeUnit.MILLISECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    return@runCatching TracerouteHop(ttl, null, null, false)
                }

                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val replyLine = lines.firstOrNull { it.contains("bytes from", ignoreCase = true) }
                val fromLine = lines.firstOrNull { it.startsWith("From ", ignoreCase = true) }

                when {
                    replyLine != null -> {
                        val ip = ipv4Regex.find(replyLine)?.groupValues?.getOrNull(1) ?: targetIp
                        val parsedMs = timeRegex.find(replyLine)
                            ?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.roundToLong()?.coerceAtLeast(1L)
                        TracerouteHop(
                            ttl = ttl,
                            hostIp = ip,
                            latencyMs = parsedMs ?: elapsedMs,
                            reachedTarget = true
                        )
                    }
                    fromLine != null -> {
                        val ip = ipv4Regex.find(fromLine)?.groupValues?.getOrNull(1)
                        val reached = ip != null && ip == targetIp
                        TracerouteHop(
                            ttl = ttl,
                            hostIp = ip,
                            latencyMs = elapsedMs,
                            reachedTarget = reached
                        )
                    }
                    else -> TracerouteHop(ttl, null, null, false)
                }
            }.getOrDefault(TracerouteHop(ttl, null, null, false))

            if (!currentCoroutineContext().isActive) break
            onHop(hop)
            if (hop.reachedTarget) break
        }
    }
}
