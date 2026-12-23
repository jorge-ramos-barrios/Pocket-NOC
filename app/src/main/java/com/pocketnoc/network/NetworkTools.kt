package com.pocketnoc.network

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
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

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
    val protocol: String
)

data class WolDevice(
    val id: String,
    val name: String,
    val macAddress: String,
    val broadcastIp: String,
    val port: Int = 9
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
        val start = System.currentTimeMillis()
        var detectedPort: Int? = null
        var reachable = false

        for (port in quickLanPorts) {
            if (isTcpPortOpen(ip, port, 220)) {
                detectedPort = port
                reachable = true
                break
            }
        }

        if (!reachable) {
            reachable = runCatching {
                InetAddress.getByName(ip).isReachable(280)
            }.getOrDefault(false)
        }

        if (!reachable) return null

        val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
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
        val cleanHost = host.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore("/")
            .substringBefore(":")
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
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val socket = factory.createSocket() as SSLSocket
            socket.use { ssl ->
                ssl.soTimeout = timeoutMs
                ssl.connect(InetSocketAddress(host, port), timeoutMs)
                ssl.startHandshake()
                val session = ssl.session
                val cert = session.peerCertificates.firstOrNull() as? X509Certificate
                    ?: return@runCatching null

                val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val nowMs = System.currentTimeMillis()
                val diffMs = cert.notAfter.time - nowMs
                val daysRemaining = TimeUnit.MILLISECONDS.toDays(diffMs)

                SslCertInfo(
                    host = host,
                    port = port,
                    subjectCn = extractCn(cert.subjectX500Principal.name),
                    issuerCn = extractCn(cert.issuerX500Principal.name),
                    validFrom = dateFmt.format(cert.notBefore),
                    validUntil = dateFmt.format(cert.notAfter),
                    daysRemaining = daysRemaining,
                    protocol = session.protocol ?: "TLS"
                )
            }
        }.getOrNull()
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
