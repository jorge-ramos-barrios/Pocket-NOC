package com.pocketnoc.model

enum class HealthSeverity {
    OK,
    WARNING,
    CRITICAL,
    UNKNOWN
}

data class LatencyThresholds(
    val warningMs: Long = 150L,
    val criticalMs: Long = 500L
)

data class EndpointTemplate(
    val id: String,
    val label: String,
    val defaultName: String,
    val defaultHost: String,
    val defaultPort: Int,
    val defaultGroup: String,
    val defaultCheckType: CheckType
)

fun evaluateSeverity(
    status: ServiceStatus,
    latencyMs: Long?,
    thresholds: LatencyThresholds = LatencyThresholds()
): HealthSeverity {
    return when (status) {
        ServiceStatus.DOWN -> HealthSeverity.CRITICAL
        ServiceStatus.CHECKING, ServiceStatus.UNKNOWN -> HealthSeverity.UNKNOWN
        ServiceStatus.UP -> {
            val ms = latencyMs ?: return HealthSeverity.OK
            when {
                ms >= thresholds.criticalMs -> HealthSeverity.CRITICAL
                ms >= thresholds.warningMs -> HealthSeverity.WARNING
                else -> HealthSeverity.OK
            }
        }
    }
}

object DefaultNocTemplates {
    val items: List<EndpointTemplate> = listOf(
        EndpointTemplate("tpl_dns_cf", "DNS (Cloudflare)", "Cloudflare DNS", "1.1.1.1", 53, "DNS", CheckType.TCP),
        EndpointTemplate("tpl_dns_google", "DNS (Google)", "Google DNS", "8.8.8.8", 53, "DNS", CheckType.TCP),
        EndpointTemplate("tpl_router_http", "Router Web (HTTP)", "Local Router", "192.168.1.254", 80, "LAN", CheckType.HTTP),
        EndpointTemplate("tpl_router_https", "Router Web (HTTPS)", "Local Router HTTPS", "192.168.1.254", 443, "LAN", CheckType.HTTPS),
        EndpointTemplate("tpl_cam_rtsp", "IP Camera (RTSP)", "Camera RTSP", "192.168.1.100", 554, "CCTV", CheckType.TCP),
        EndpointTemplate("tpl_smb", "Windows Share (SMB)", "File Server", "192.168.1.50", 445, "Servers", CheckType.TCP)
    )
}
