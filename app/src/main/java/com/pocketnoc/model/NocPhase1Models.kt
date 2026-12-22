package com.pocketnoc.model

enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    EN("en"),
    ES("es")
}

data class NetworkProfile(
    val id: String,
    val name: String,
    val endpoints: List<Endpoint> = emptyList()
)

data class LatencySample(
    val timestampEpochMs: Long,
    val latencyMs: Long?,
    val status: ServiceStatus,
    val httpCode: Int? = null
)

data class NocPhase1Settings(
    val timeoutMs: Int = 3000,
    val autoRefreshSeconds: Int = 0,
    val backgroundAlertsEnabled: Boolean = false,
    val backgroundIntervalMinutes: Int = 15,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val historyLimitPerEndpoint: Int = 200
)
