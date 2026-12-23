package com.pocketnoc.model

enum class ServiceStatus {
    UNKNOWN, CHECKING, UP, DOWN
}

enum class CheckType {
    TCP, HTTP, HTTPS
}

data class CheckRecord(
    val timestamp: String,
    val latencyMs: Long?,
    val status: ServiceStatus,
    val httpCode: Int? = null
)

data class Endpoint(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val group: String = "General",
    val checkType: CheckType = CheckType.TCP,
    val status: ServiceStatus = ServiceStatus.UNKNOWN,
    val latencyMs: Long? = null,
    val httpCode: Int? = null,
    val lastChecked: String = "--:--:--",
    val history: List<CheckRecord> = emptyList(),
    val notes: String = "",
    val isPaused: Boolean = false,
    val isPinned: Boolean = false
)

data class AlertEvent(
    val id: String,
    val endpointName: String,
    val hostInfo: String,
    val message: String,
    val timestamp: String,
    val isDown: Boolean
)

data class AppSettings(
    val timeoutMs: Int = 3000,
    val autoRefreshSeconds: Int = 0,
    val backgroundAlertsEnabled: Boolean = false,
    val backgroundIntervalMinutes: Int = 15,
    val continuousMonitoringEnabled: Boolean = false,
    val continuousIntervalSeconds: Int = 5
)

data class LocalNetworkInfo(
    val connectionType: String,
    val localIp: String
)