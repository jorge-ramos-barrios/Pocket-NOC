package com.pocketnoc.model

enum class ServiceStatus {
    UNKNOWN, CHECKING, UP, DOWN
}

enum class CheckType {
    TCP, HTTP, HTTPS, ICMP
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
    val isPinned: Boolean = false,
    val expectedKeyword: String = "",
    val sslDaysRemaining: Long? = null,
    val keywordMatched: Boolean? = null,
    val consecutiveFailures: Int = 0,
    val parentEndpointId: String? = null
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
    val backgroundAlertsEnabled: Boolean = true,
    val backgroundIntervalMinutes: Int = 15,
    val continuousMonitoringEnabled: Boolean = false,
    val continuousIntervalSeconds: Int = 5,
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 7,
    val quietAllowPinned: Boolean = true,
    val webhookEnabled: Boolean = false,
    val webhookProvider: WebhookProvider = WebhookProvider.DISCORD,
    val webhookUrl: String = "",
    val webhookChatId: String = "",
    val biometricLockEnabled: Boolean = false,
    val failureThreshold: Int = 1,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val compactModeEnabled: Boolean = false,
    val operatorName: String = "",
    val escalationEnabled: Boolean = false,
    val escalationDelayMinutes: Int = 10,
    val escalationWebhookProvider: WebhookProvider = WebhookProvider.DISCORD,
    val escalationWebhookUrl: String = "",
    val escalationWebhookChatId: String = ""
)

data class LocalNetworkInfo(
    val connectionType: String,
    val localIp: String
)

fun isWithinQuietHours(
    settings: AppSettings,
    currentHour: Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
): Boolean {
    if (!settings.quietHoursEnabled) return false
    val start = settings.quietStartHour.coerceIn(0, 23)
    val end = settings.quietEndHour.coerceIn(0, 23)
    if (start == end) return true
    return if (start < end) {
        currentHour in start until end
    } else {
        currentHour >= start || currentHour < end
    }
}

enum class WebhookProvider(val label: String) {
    DISCORD("Discord"),
    SLACK("Slack"),
    TELEGRAM("Telegram"),
    GENERIC("JSON")
}

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}
