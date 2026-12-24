package com.pocketnoc.network

import javax.net.ssl.X509TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.SSLContext
import java.security.KeyStore
import android.content.Context
import com.pocketnoc.data.NocStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.roundToLong

private const val TOOLS_PREFS_NAME = "pocket_noc_prefs"
private const val KEY_WOL_DEVICES = "wol_devices_v1"

data class LanHostResult(
    val ip: String,
    val hostname: String?,
    val openPort: Int?,
    val latencyMs: Long
)

data class PortScanResult(
    val port: Int,
    val serviceName: String,
    val isOpen: Boolean,
    val latencyMs: Long?
)

data class SslCertInfo(
    val host: String,
    val port: Int,
    val subjectCn: String,
    val issuerCn: String,
    val validFrom: String,
    val validUntil: String,
    val daysRemaining: Long,
    val protocol: String,
    val problems: List<String> = emptyList()
)

data class WolDevice(
    val id: String,
    val name: String,
    val macAddress: String,
    val broadcastIp: String,
    val port: Int = 9
)

data class LivePingSample(
    val seq: Int,
    val timestamp: String,
    val latencyMs: Long?,
    val success: Boolean,
    val method: String
)

data class DnsRecordResult(
    val name: String,
    val type: String,
    val ttl: Int,
    val data: String
)

data class CidrInfo(
    val inputCidr: String,
    val networkAddress: String,
    val broadcastAddress: String,
    val subnetMask: String,
    val wildcardMask: String,
    val firstHost: String,
    val lastHost: String,
    val usableHosts: Long,
    val totalAddresses: Long,
    val prefixLength: Int,
    val scopeKey: String
)

fun NocStorage.loadWolDevices(context: Context): List<WolDevice> {
    val prefs = context.getSharedPreferences(TOOLS_PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString(KEY_WOL_DEVICES, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                add(
                    WolDevice(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "PC"),
                        macAddress = obj.optString("macAddress", ""),
                        broadcastIp = obj.optString("broadcastIp", "255.255.255.255"),
                        port = obj.optInt("port", 9)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

fun NocStorage.saveWolDevices(context: Context, devices: List<WolDevice>) {
    val prefs = context.getSharedPreferences(TOOLS_PREFS_NAME, Context.MODE_PRIVATE)
    val arr = JSONArray()
    devices.forEach { d ->
        arr.put(
            JSONObject().apply {
                put("id", d.id)
                put("name", d.name)
                put("macAddress", d.macAddress)
                put("broadcastIp", d.broadcastIp)
                put("port", d.port)
            }
        )
    }
    prefs.edit().putString(KEY_WOL_DEVICES, arr.toString()).commit()
}

object NetworkTools {

    private val quickLanPorts = listOf(80, 443, 554, 445, 22, 53)

    private val knownServices = mapOf(
        21 to "FTP",
        22 to "SSH",
        23 to "Telnet",
        25 to "SMTP",
        53 to "DNS",
        80 to "HTTP",
        110 to "POP3",
        123 to "NTP",
        143 to "IMAP",
        161 to "SNMP",
        443 to "HTTPS",
        445 to "SMB",
        554 to "RTSP",
        1433 to "MSSQL",
        3306 to "MySQL",
        3389 to "RDP",
        5432 to "PostgreSQL",
        5900 to "VNC",
        6379 to "Redis",
        8000 to "HTTP-Alt",
        8080 to "HTTP-Proxy",
        8443 to "HTTPS-Alt",
        9100 to "Printer"
    )

    private val dnsTypeNames = mapOf(
        1 to "A",
        2 to "NS",
        5 to "CNAME",
        6 to "SOA",
        15 to "MX",
        16 to "TXT",
        28 to "AAAA",
        33 to "SRV",
        257 to "CAA"
    )

    fun extractSubnetPrefix(localIp: String): String {
        val parts = localIp.trim().split(".")
        return if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            "${parts[0]}.${parts[1]}.${parts[2]}"
        } else {
            "192.168.1"
        }
    }

    fun isValidSubnetPrefix(prefix: String): Boolean {
        val parts = prefix.trim().split(".")
        return parts.size == 3 && parts.all { it.toIntOrNull() in 0..255 }
    }

    fun serviceNameForPort(port: Int): String = knownServices[port] ?: "TCP"

    suspend fun scanSubnet(
        subnetPrefix: String,
        onProgress: suspend (scanned: Int, total: Int) -> Unit,
        onHostFound: suspend (LanHostResult) -> Unit
    ) = withContext(Dispatchers.IO) {
        val total = 254
        val scanned = AtomicInteger(0)
        val semaphore = Semaphore(32)

        coroutineScope {
            (1..total).map { hostOctet ->
                async {
                    if (!isActive) return@async
                    val ip = "$subnetPrefix.$hostOctet"
                    val found = semaphore.withPermit {
                        if (!isActive) null else probeLanHost(ip)
                    }
                    if (found != null) {
                        onHostFound(found)
                    }
                    val count = scanned.incrementAndGet()
                    if (count % 4 == 0 || count == total) {
                        onProgress(count, total)
                    }
                }
            }.awaitAll()
        }
    }

    private fun probeLanHost(ip: String): LanHostResult? {
        var detectedPort: Int? = null
        var reachable = false
        var latency = 1L

        for (port in quickLanPorts) {
            val probeStart = System.currentTimeMillis()
            if (isTcpPortOpen(ip, port, 220)) {
                latency = (System.currentTimeMillis() - probeStart).coerceAtLeast(1L)
                detectedPort = port
                reachable = true
                break
            }
        }

        if (!reachable) {
            val reachStart = System.currentTimeMillis()
            reachable = runCatching {
                InetAddress.getByName(ip).isReachable(280)
            }.getOrDefault(false)
            if (reachable) {
                latency = (System.currentTimeMillis() - reachStart).coerceAtLeast(1L)
            }
        }

        if (!reachable) return null
        val hostName = runCatching {
            val resolved = InetAddress.getByName(ip).canonicalHostName
            if (resolved.isNotBlank() && resolved != ip) resolved else null
        }.getOrNull()

        return LanHostResult(
            ip = ip,
            hostname = hostName,
            openPort = detectedPort,
            latencyMs = latency
        )
    }

    suspend fun scanPorts(
        host: String,
        ports: List<Int>,
        timeoutMs: Int = 1000
    ): List<PortScanResult> = withContext(Dispatchers.IO) {
        val cleanHost = cleanHostInput(host)
        val semaphore = Semaphore(12)

        coroutineScope {
            ports.distinct().map { port ->
                async {
                    semaphore.withPermit {
                        val start = System.currentTimeMillis()
                        val open = isTcpPortOpen(cleanHost, port, timeoutMs)
                        val elapsed = if (open) (System.currentTimeMillis() - start).coerceAtLeast(1L) else null
                        PortScanResult(
                            port = port,
                            serviceName = serviceNameForPort(port),
                            isOpen = open,
                            latencyMs = elapsed
                        )
                    }
                }
            }.awaitAll()
        }.sortedWith(compareByDescending<PortScanResult> { it.isOpen }.thenBy { it.port })
    }

    private fun isTcpPortOpen(host: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun pingOnce(
        rawHost: String,
        seq: Int,
        customPort: Int? = null,
        timeoutMs: Int = 2000
    ): LivePingSample = withContext(Dispatchers.IO) {
        val host = cleanHostInput(rawHost)
        val now = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

        if (host.isEmpty() || !Regex("^[a-zA-Z0-9._:-]+$").matches(host)) {
            return@withContext LivePingSample(seq, now, null, false, "ICMP")
        }

        if (customPort != null && customPort in 1..65535) {
            val startNs = System.nanoTime()
            val ok = isTcpPortOpen(host, customPort, timeoutMs)
            val ms = if (ok) ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L) else null
            return@withContext LivePingSample(seq, now, ms, ok, "TCP:$customPort")
        }

        val icmpAttempt = runCatching {
            val timeoutSec = ((timeoutMs + 999) / 1000).coerceIn(1, 5).toString()
            val startNs = System.nanoTime()
            val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", timeoutSec, host)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val finished = process.waitFor(timeoutMs + 1000L, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@runCatching null
            }
            if (process.exitValue() == 0) {
                val parsedMs = Regex("time=([0-9.]+)").find(output)
                    ?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.roundToLong()?.coerceAtLeast(1L)
                val fallbackMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                LivePingSample(seq, now, parsedMs ?: fallbackMs, true, "ICMP")
            } else {
                LivePingSample(seq, now, null, false, "ICMP")
            }
        }.getOrNull()

        if (icmpAttempt != null) {
            return@withContext icmpAttempt
        }

        val startNs = System.nanoTime()
        val reachable = runCatching {
            InetAddress.getByName(host).isReachable(timeoutMs)
        }.getOrDefault(false)
        val ms = if (reachable) ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L) else null
        LivePingSample(seq, now, ms, reachable, "REACH")
    }

    suspend fun lookupDns(
        rawDomain: String,
        recordType: String,
        timeoutMs: Int = 5000
    ): Pair<List<DnsRecordResult>, String?> = withContext(Dispatchers.IO) {
        val domain = cleanHostInput(rawDomain)
        if (domain.isEmpty()) return@withContext emptyList<DnsRecordResult>() to "Invalid domain"

        val encodedName = URLEncoder.encode(domain, "UTF-8")
        val encodedType = URLEncoder.encode(recordType.uppercase(Locale.US), "UTF-8")
        val endpoints = listOf(
            "https://cloudflare-dns.com/dns-query?name=$encodedName&type=$encodedType",
            "https://dns.google/resolve?name=$encodedName&type=$encodedType"
        )

        var lastError: String? = null
        for (urlStr in endpoints) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    setRequestProperty("Accept", "application/dns-json")
                    setRequestProperty("User-Agent", "Pocket-NOC/1.0")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val root = JSONObject(body)
                    val answers = root.optJSONArray("Answer") ?: JSONArray()
                    val parsed = buildList {
                        for (i in 0 until answers.length()) {
                            val item = answers.getJSONObject(i)
                            val typeInt = item.optInt("type", -1)
                            val typeLabel = dnsTypeNames[typeInt] ?: recordType.uppercase(Locale.US)
                            add(
                                DnsRecordResult(
                                    name = item.optString("name", domain).trimEnd('.'),
                                    type = typeLabel,
                                    ttl = item.optInt("TTL", 0),
                                    data = item.optString("data", "").trim().trim('"')
                                )
                            )
                        }
                    }
                    return@withContext parsed to null
                } else {
                    lastError = "HTTP $code"
                }
            } catch (e: Exception) {
                lastError = e.javaClass.simpleName
            } finally {
                conn?.disconnect()
            }
        }
        emptyList<DnsRecordResult>() to (lastError ?: "Lookup error")
    }

    fun calculateCidr(rawInput: String): CidrInfo? {
        val trimmed = rawInput.trim()
        val slashParts = trimmed.split("/")
        if (slashParts.size != 2) return null

        val ipParts = slashParts[0].trim().split(".")
        if (ipParts.size != 4) return null
        val octets = ipParts.map { it.toIntOrNull() ?: return null }
        if (octets.any { it !in 0..255 }) return null

        val prefix = slashParts[1].trim().toIntOrNull() ?: return null
        if (prefix !in 0..32) return null

        val ipLong = ((octets[0].toLong() shl 24) or
            (octets[1].toLong() shl 16) or
            (octets[2].toLong() shl 8) or
            octets[3].toLong()) and 0xFFFFFFFFL

        val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        val wildcard = mask.inv() and 0xFFFFFFFFL
        val network = ipLong and mask
        val broadcast = (network or wildcard) and 0xFFFFFFFFL
        val totalAddresses = 1L shl (32 - prefix)

        val (firstHost, lastHost, usableHosts) = when (prefix) {
            32 -> Triple(network, network, 1L)
            31 -> Triple(network, broadcast, 2L)
            else -> Triple(network + 1L, broadcast - 1L, (totalAddresses - 2L).coerceAtLeast(0L))
        }

        val scopeKey = when {
            octets[0] == 10 ||
                (octets[0] == 172 && octets[1] in 16..31) ||
                (octets[0] == 192 && octets[1] == 168) -> "PRIVATE"
            octets[0] == 127 -> "LOOPBACK"
            octets[0] == 169 && octets[1] == 254 -> "LINK_LOCAL"
            octets[0] == 100 && octets[1] in 64..127 -> "CGNAT"
            else -> "PUBLIC"
        }

        return CidrInfo(
            inputCidr = "${longToIpv4(ipLong)}/$prefix",
            networkAddress = "${longToIpv4(network)}/$prefix",
            broadcastAddress = longToIpv4(broadcast),
            subnetMask = longToIpv4(mask),
            wildcardMask = longToIpv4(wildcard),
            firstHost = longToIpv4(firstHost),
            lastHost = longToIpv4(lastHost),
            usableHosts = usableHosts,
            totalAddresses = totalAddresses,
            prefixLength = prefix,
            scopeKey = scopeKey
        )
    }

    private fun longToIpv4(value: Long): String {
        return "${(value ushr 24) and 255}.${(value ushr 16) and 255}.${(value ushr 8) and 255}.${value and 255}"
    }

    private fun cleanHostInput(raw: String): String {
        return raw.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore("/")
            .substringBefore(":")
            .trim()
    }

    suspend fun fetchPublicIp(timeoutMs: Int = 4000): String? = withContext(Dispatchers.IO) {
        val providers = listOf("https://api.ipify.org", "https://checkip.amazonaws.com")
        for (endpoint in providers) {
            var conn: HttpURLConnection? = null
            val ip = runCatching {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    requestMethod = "GET"
                }
                if (conn!!.responseCode in 200..299) {
                    conn!!.inputStream.bufferedReader().use { it.readText().trim() }
                } else {
                    null
                }
            }.getOrNull()
            conn?.disconnect()
            if (!ip.isNullOrBlank() && ip.length <= 45) {
                return@withContext ip
            }
        }
        null
    }

    suspend fun inspectSslCertificate(
        rawHost: String,
        timeoutMs: Int = 5000
    ): SslCertInfo? = withContext(Dispatchers.IO) {
        val cleaned = rawHost.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
        if (cleaned.isEmpty()) return@withContext null

        val hostParts = cleaned.split(":")
        val host = hostParts[0].trim()
        val port = hostParts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..65535 } ?: 443
        if (host.isEmpty()) return@withContext null

        runCatching {
            val systemTm = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                .apply { init(null as KeyStore?) }
                .trustManagers
                .filterIsInstance<X509TrustManager>()
                .first()

            var seenCert: X509Certificate? = null
            val recordingTm = object : X509TrustManager by systemTm {
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                    seenCert = chain.firstOrNull()
                    systemTm.checkServerTrusted(chain, authType)
                }
            }

            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, arrayOf<TrustManager>(recordingTm), null)

            var handshakeFailure: Throwable? = null
            var protocol = "TLS"

            Socket().use { raw ->
                raw.connect(InetSocketAddress(host, port), timeoutMs)
                raw.soTimeout = timeoutMs
                (sslContext.socketFactory.createSocket(raw, host, port, true) as SSLSocket).use { ssl ->
                    handshakeFailure = runCatching {
                        ssl.startHandshake()
                        protocol = ssl.session?.protocol ?: "TLS"
                        if (seenCert == null) {
                            seenCert = ssl.session?.peerCertificates?.firstOrNull() as? X509Certificate
                        }
                    }.exceptionOrNull()
                    if (protocol == "TLS") {
                        runCatching { ssl.session?.protocol }
                            .getOrNull()
                            ?.takeIf { it.isNotBlank() && !it.equals("NONE", ignoreCase = true) }
                            ?.let { protocol = it }
                    }
                }
            }

            val cert = seenCert ?: return@runCatching null
            val now = Date()
            val problems = buildList {
                handshakeFailure?.let { err ->
                    val detail = err.cause?.message ?: err.message ?: err.javaClass.simpleName
                    add("UNTRUSTED:$detail")
                }
                if (cert.notAfter.before(now)) {
                    add("EXPIRED")
                }
                if (cert.notBefore.after(now)) {
                    add("NOT_YET_VALID")
                }
                if (!matchesCertHost(cert, host)) {
                    add("HOSTNAME_MISMATCH:$host")
                }
            }

            val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val diffMs = cert.notAfter.time - now.time
            val daysRemaining = TimeUnit.MILLISECONDS.toDays(diffMs)

            SslCertInfo(
                host = host,
                port = port,
                subjectCn = extractCn(cert.subjectX500Principal.name),
                issuerCn = extractCn(cert.issuerX500Principal.name),
                validFrom = dateFmt.format(cert.notBefore),
                validUntil = dateFmt.format(cert.notAfter),
                daysRemaining = daysRemaining,
                protocol = protocol,
                problems = problems
            )
        }.getOrNull()
    }

    private fun matchesCertHost(cert: X509Certificate, host: String): Boolean {
        val sans = runCatching { cert.subjectAlternativeNames }.getOrNull().orEmpty()
        if (sans.isNotEmpty()) {
            return sans.any { san ->
                val type = san.getOrNull(0) as? Int ?: return@any false
                val value = san.getOrNull(1) as? String ?: return@any false
                when (type) {
                    2 -> if (value.startsWith("*.")) {
                        val suffix = value.drop(2)
                        val hostTail = host.substringAfter('.', "")
                        hostTail.isNotEmpty() && hostTail.equals(suffix, ignoreCase = true)
                    } else {
                        value.equals(host, ignoreCase = true)
                    }
                    7 -> value.equals(host, ignoreCase = true)
                    else -> false
                }
            }
        }
        val cn = extractCn(cert.subjectX500Principal.name)
        return cn.equals(host, ignoreCase = true)
    }

    private fun extractCn(principalName: String): String {
        val match = Regex("(?:^|,)\\s*CN=([^,]+)").find(principalName)
        return match?.groupValues?.getOrNull(1)?.trim() ?: principalName
    }

    fun normalizeMac(mac: String): String? {
        val hex = mac.trim().replace(":", "").replace("-", "").replace(".", "").uppercase(Locale.US)
        if (hex.length != 12 || !hex.all { it in '0'..'9' || it in 'A'..'F' }) {
            return null
        }
        return hex.chunked(2).joinToString(":")
    }

    suspend fun sendWakeOnLan(
        macAddress: String,
        broadcastIp: String,
        port: Int = 9
    ): Boolean = withContext(Dispatchers.IO) {
        val normalized = normalizeMac(macAddress) ?: return@withContext false
        val macBytes = normalized.split(":").map { it.toInt(16).toByte() }.toByteArray()
        val packetBytes = ByteArray(6 + 16 * macBytes.size)
        for (i in 0 until 6) {
            packetBytes[i] = 0xFF.toByte()
        }
        for (i in 0 until 16) {
            System.arraycopy(macBytes, 0, packetBytes, 6 + i * macBytes.size, macBytes.size)
        }

        val targetIp = broadcastIp.trim().ifEmpty { "255.255.255.255" }
        val safePort = port.takeIf { it in 1..65535 } ?: 9

        runCatching {
            val address = InetAddress.getByName(targetIp)
            val packet = DatagramPacket(packetBytes, packetBytes.size, address, safePort)
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.send(packet)
            }
            true
        }.getOrDefault(false)
    }
}
