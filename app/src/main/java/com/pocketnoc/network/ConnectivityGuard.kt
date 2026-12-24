package com.pocketnoc.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

data class DeviceConnectivity(
    val hasAnyNetwork: Boolean,
    val hasLocalTransport: Boolean,
    val hasInternetCapability: Boolean,
    val isValidated: Boolean
)

object ConnectivityGuard {

    private val refCloudflare = byteArrayOf(1, 1, 1, 1)
    private val refGoogle = byteArrayOf(8, 8, 8, 8)
    private val ipv4Regex = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun inspect(context: Context): DeviceConnectivity {
        return runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return DeviceConnectivity(false, false, false, false)
            val net = cm.activeNetwork
                ?: return DeviceConnectivity(false, false, false, false)
            val caps = cm.getNetworkCapabilities(net)
                ?: return DeviceConnectivity(false, false, false, false)

            val hasWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val hasEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            val hasVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            val hasCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)

            val hasLocal = hasWifi || hasEthernet || hasVpn
            val hasAny = hasLocal || hasCellular
            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

            DeviceConnectivity(
                hasAnyNetwork = hasAny,
                hasLocalTransport = hasLocal,
                hasInternetCapability = hasInternet,
                isValidated = isValidated
            )
        }.getOrDefault(DeviceConnectivity(false, false, false, false))
    }

    suspend fun confirmInternetAccess(timeoutMs: Int = 1800): Boolean = withContext(Dispatchers.IO) {
        val primaryReachable = coroutineScope {
            listOf(
                async { probeRawIpTcp(refCloudflare, 443, timeoutMs) },
                async { probeRawIpTcp(refGoogle, 443, timeoutMs) }
            ).awaitAll().any { it }
        }
        if (primaryReachable) return@withContext true

        coroutineScope {
            listOf(
                async { probeRawIpTcp(refCloudflare, 53, timeoutMs) },
                async { probeRawIpTcp(refGoogle, 53, timeoutMs) }
            ).awaitAll().any { it }
        }
    }

    private fun probeRawIpTcp(ipBytes: ByteArray, port: Int, timeoutMs: Int): Boolean {
        return runCatching {
            Socket().use { socket ->
                val addr = InetAddress.getByAddress(ipBytes)
                socket.connect(InetSocketAddress(addr, port), timeoutMs)
            }
            true
        }.getOrDefault(false)
    }

    fun isLocalTarget(rawHost: String): Boolean {
        val stripped = rawHost.trim()
            .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
            .substringBefore("/")
            .trim()
        if (stripped.isEmpty()) return false

        val host = when {
            stripped.startsWith("[") -> stripped.substringAfter("[").substringBefore("]")
            stripped.count { it == ':' } == 1 -> stripped.substringBefore(":")
            else -> stripped
        }.trim().lowercase()

        if (host.isEmpty()) return false
        if (host == "localhost" || host == "::1") return true

        val localSuffixes = listOf(
            ".local", ".lan", ".home", ".internal", ".corp",
            ".intranet", ".localdomain", ".home.arpa", ".private"
        )
        if (localSuffixes.any { host.endsWith(it) }) return true

        if (!host.contains('.') && !host.contains(':')) return true

        val m = ipv4Regex.matchEntire(host)
        if (m != null) {
            val a = m.groupValues[1].toIntOrNull() ?: return false
            val b = m.groupValues[2].toIntOrNull() ?: return false
            val c = m.groupValues[3].toIntOrNull() ?: return false
            val d = m.groupValues[4].toIntOrNull() ?: return false
            if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return false

            return a == 10 ||
                a == 127 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                (a == 169 && b == 254) ||
                (a == 100 && b in 64..127)
        }

        if (host.contains(':')) {
            return host.startsWith("fe8") ||
                host.startsWith("fe9") ||
                host.startsWith("fea") ||
                host.startsWith("feb") ||
                host.startsWith("fc") ||
                host.startsWith("fd")
        }

        return false
    }
}

object ConnectivityOutageStore {

    const val MODE_NONE = "NONE"
    const val MODE_NO_NETWORK = "NO_NETWORK"
    const val MODE_NO_INTERNET = "NO_INTERNET"

    private const val PREFS = "pocket_noc_connectivity_outage"
    private const val KEY_ACTIVE = "outage_active"
    private const val KEY_STARTED_MS = "outage_started_ms"
    private const val KEY_MODE = "outage_mode"

    @Synchronized
    fun isOutageActive(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ACTIVE, false)
    }

    @Synchronized
    fun getOutageMode(context: Context): String {
        return context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODE, MODE_NONE) ?: MODE_NONE
    }

    @Synchronized
    fun startOutageIfNeeded(context: Context, mode: String, nowMs: Long): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val alreadyActive = prefs.getBoolean(KEY_ACTIVE, false)
        if (alreadyActive) {
            prefs.edit().putString(KEY_MODE, mode).apply()
            return false
        }
        prefs.edit()
            .putBoolean(KEY_ACTIVE, true)
            .putLong(KEY_STARTED_MS, nowMs)
            .putString(KEY_MODE, mode)
            .apply()
        return true
    }

    @Synchronized
    fun endOutageIfActive(context: Context, nowMs: Long): Long? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return null
        val started = prefs.getLong(KEY_STARTED_MS, nowMs)
        prefs.edit()
            .putBoolean(KEY_ACTIVE, false)
            .putLong(KEY_STARTED_MS, 0L)
            .putString(KEY_MODE, MODE_NONE)
            .apply()
        return (nowMs - started).coerceAtLeast(1000L)
    }

    fun formatDuration(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(1L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return when {
            hours > 0L -> "${hours} h ${mins} min"
            mins > 0L -> "${mins} min ${secs} s"
            else -> "${secs} s"
        }
    }
}
