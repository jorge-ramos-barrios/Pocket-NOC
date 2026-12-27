package com.pocketnoc.data

import android.content.Context
import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.AppSettings
import com.pocketnoc.model.CheckRecord
import com.pocketnoc.model.CheckType
import com.pocketnoc.model.Endpoint
import com.pocketnoc.model.ServiceStatus
import com.pocketnoc.model.ThemeMode
import com.pocketnoc.model.WebhookProvider
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import com.pocketnoc.network.WebhookUrlValidator

class NocStorage(context: Context) {
    private val prefs = context.getSharedPreferences("pocket_noc_v2_prefs", Context.MODE_PRIVATE)

    fun saveEndpoints(endpoints: List<Endpoint>) {
        val jsonArray = JSONArray()
        endpoints.forEach { ep ->
            val historyArray = JSONArray()
            ep.history.takeLast(30).forEach { rec ->
                val recObj = JSONObject().apply {
                    put("timestamp", rec.timestamp)
                    if (rec.latencyMs != null) put("latencyMs", rec.latencyMs)
                    put("status", rec.status.name)
                    if (rec.httpCode != null) put("httpCode", rec.httpCode)
                }
                historyArray.put(recObj)
            }

            val obj = JSONObject().apply {
                put("id", ep.id)
                put("name", ep.name)
                put("host", ep.host)
                put("port", ep.port)
                put("group", ep.group)
                put("checkType", ep.checkType.name)
                put("status", ep.status.name)
                if (ep.latencyMs != null) put("latencyMs", ep.latencyMs)
                if (ep.httpCode != null) put("httpCode", ep.httpCode)
                put("lastChecked", ep.lastChecked)
                put("history", historyArray)
                put("notes", ep.notes)
                put("isPaused", ep.isPaused)
                put("isPinned", ep.isPinned)
                put("expectedKeyword", ep.expectedKeyword)
                if (ep.sslDaysRemaining != null) put("sslDaysRemaining", ep.sslDaysRemaining)
                if (ep.keywordMatched != null) put("keywordMatched", ep.keywordMatched)
                put("consecutiveFailures", ep.consecutiveFailures)
                if (ep.parentEndpointId != null) put("parentEndpointId", ep.parentEndpointId)
            }
            jsonArray.put(obj)
        }
        prefs.edit().putString("endpoints_json", jsonArray.toString()).commit()
    }

    fun loadEndpoints(): List<Endpoint> {
        val raw = prefs.getString("endpoints_json", null) ?: return emptyList()
        return runCatching {
            val list = mutableListOf<Endpoint>()
            val jsonArray = JSONArray(raw)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val historyList = mutableListOf<CheckRecord>()
                val historyArray = obj.optJSONArray("history")
                if (historyArray != null) {
                    for (j in 0 until historyArray.length()) {
                        val recObj = historyArray.getJSONObject(j)
                        historyList.add(
                            CheckRecord(
                                timestamp = recObj.optString("timestamp", "--:--:--"),
                                latencyMs = if (recObj.has("latencyMs") && !recObj.isNull("latencyMs")) recObj.getLong("latencyMs") else null,
                                status = runCatching {
                                    ServiceStatus.valueOf(recObj.optString("status", "UNKNOWN"))
                                }.getOrDefault(ServiceStatus.UNKNOWN),
                                httpCode = if (recObj.has("httpCode") && !recObj.isNull("httpCode")) recObj.getInt("httpCode") else null
                            )
                        )
                    }
                }
                list.add(
                    Endpoint(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.getString("name"),
                        host = obj.getString("host"),
                        port = obj.getInt("port"),
                        group = obj.optString("group", "General"),
                        checkType = runCatching {
                            CheckType.valueOf(obj.optString("checkType", "TCP"))
                        }.getOrDefault(CheckType.TCP),
                        status = runCatching {
                            ServiceStatus.valueOf(obj.optString("status", "UNKNOWN"))
                        }.getOrDefault(ServiceStatus.UNKNOWN),
                        latencyMs = if (obj.has("latencyMs") && !obj.isNull("latencyMs")) obj.getLong("latencyMs") else null,
                        httpCode = if (obj.has("httpCode") && !obj.isNull("httpCode")) obj.getInt("httpCode") else null,
                        lastChecked = obj.optString("lastChecked", "--:--:--"),
                        history = historyList,
                        notes = obj.optString("notes", ""),
                        isPaused = obj.optBoolean("isPaused", false),
                        isPinned = obj.optBoolean("isPinned", false),
                        expectedKeyword = obj.optString("expectedKeyword", ""),
                        sslDaysRemaining = if (obj.has("sslDaysRemaining") && !obj.isNull("sslDaysRemaining")) obj.getLong("sslDaysRemaining") else null,
                        keywordMatched = if (obj.has("keywordMatched") && !obj.isNull("keywordMatched")) obj.getBoolean("keywordMatched") else null,
                        consecutiveFailures = obj.optInt("consecutiveFailures", 0),
                        parentEndpointId = if (obj.has("parentEndpointId") && !obj.isNull("parentEndpointId")) obj.optString("parentEndpointId", "").trim().ifEmpty { null } else null
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun saveAlerts(alerts: List<AlertEvent>) {
        val jsonArray = JSONArray()
        alerts.take(50).forEach { alert ->
            val obj = JSONObject().apply {
                put("id", alert.id)
                put("endpointName", alert.endpointName)
                put("hostInfo", alert.hostInfo)
                put("message", alert.message)
                put("timestamp", alert.timestamp)
                put("isDown", alert.isDown)
            }
            jsonArray.put(obj)
        }
        prefs.edit().putString("alerts_json", jsonArray.toString()).apply()
    }

    fun loadAlerts(): List<AlertEvent> {
        val raw = prefs.getString("alerts_json", null) ?: return emptyList()
        return runCatching {
            val list = mutableListOf<AlertEvent>()
            val jsonArray = JSONArray(raw)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    AlertEvent(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        endpointName = obj.getString("endpointName"),
                        hostInfo = obj.getString("hostInfo"),
                        message = obj.getString("message"),
                        timestamp = obj.getString("timestamp"),
                        isDown = obj.getBoolean("isDown")
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun saveSettings(settings: AppSettings) {
        val obj = JSONObject().apply {
            put("timeoutMs", settings.timeoutMs)
            put("autoRefreshSeconds", settings.autoRefreshSeconds)
            put("backgroundAlertsEnabled", settings.backgroundAlertsEnabled)
            put("backgroundIntervalMinutes", settings.backgroundIntervalMinutes)
            put("continuousMonitoringEnabled", settings.continuousMonitoringEnabled)
            put("continuousIntervalSeconds", settings.continuousIntervalSeconds)
            put("quietHoursEnabled", settings.quietHoursEnabled)
            put("quietStartHour", settings.quietStartHour)
            put("quietEndHour", settings.quietEndHour)
            put("quietAllowPinned", settings.quietAllowPinned)
            put("webhookEnabled", settings.webhookEnabled)
            put("webhookProvider", settings.webhookProvider.name)
            val safeWebhookUrl = when {
                settings.webhookUrl.isBlank() -> ""
                WebhookUrlValidator.validate(settings.webhookProvider, settings.webhookUrl).isValid -> settings.webhookUrl.trim()
                else -> loadSettings().webhookUrl
            }
            put("webhookUrl", SecretStore.encrypt(safeWebhookUrl))
            put("webhookChatId", settings.webhookChatId)
            put("biometricLockEnabled", settings.biometricLockEnabled)
            put("failureThreshold", settings.failureThreshold)
            put("themeMode", settings.themeMode.name)
            put("compactModeEnabled", settings.compactModeEnabled)
            put("operatorName", settings.operatorName)
            put("escalationEnabled", settings.escalationEnabled)
            put("escalationDelayMinutes", settings.escalationDelayMinutes.coerceIn(1, 1440))
            put("escalationWebhookProvider", settings.escalationWebhookProvider.name)
            val safeEscUrl = when {
                settings.escalationWebhookUrl.isBlank() -> ""
                WebhookUrlValidator.validate(settings.escalationWebhookProvider, settings.escalationWebhookUrl).isValid -> settings.escalationWebhookUrl.trim()
                else -> loadSettings().escalationWebhookUrl
            }
            put("escalationWebhookUrl", SecretStore.encrypt(safeEscUrl))
            put("escalationWebhookChatId", settings.escalationWebhookChatId)
        }
        prefs.edit().putString("settings_json", obj.toString()).apply()
    }

    fun loadSettings(): AppSettings {
        val raw = prefs.getString("settings_json", null) ?: return AppSettings()
        return runCatching {
            val obj = JSONObject(raw)
            AppSettings(
                timeoutMs = obj.optInt("timeoutMs", 3000),
                autoRefreshSeconds = obj.optInt("autoRefreshSeconds", 0),
                backgroundAlertsEnabled = obj.optBoolean("backgroundAlertsEnabled", true),
                backgroundIntervalMinutes = obj.optInt("backgroundIntervalMinutes", 15),
                continuousMonitoringEnabled = obj.optBoolean("continuousMonitoringEnabled", false),
                continuousIntervalSeconds = obj.optInt("continuousIntervalSeconds", 5).coerceIn(2, 60),
                quietHoursEnabled = obj.optBoolean("quietHoursEnabled", false),
                quietStartHour = obj.optInt("quietStartHour", 22).coerceIn(0, 23),
                quietEndHour = obj.optInt("quietEndHour", 7).coerceIn(0, 23),
                quietAllowPinned = obj.optBoolean("quietAllowPinned", true),
                webhookEnabled = obj.optBoolean("webhookEnabled", false),
                webhookProvider = runCatching {
                    WebhookProvider.valueOf(obj.optString("webhookProvider", "DISCORD"))
                }.getOrDefault(WebhookProvider.DISCORD),
                webhookUrl = SecretStore.decrypt(obj.optString("webhookUrl", "")),
                webhookChatId = obj.optString("webhookChatId", ""),
                biometricLockEnabled = obj.optBoolean("biometricLockEnabled", false),
                failureThreshold = obj.optInt("failureThreshold", 1).coerceIn(1, 5),
                themeMode = runCatching {
                    ThemeMode.valueOf(obj.optString("themeMode", "DARK"))
                }.getOrDefault(ThemeMode.DARK),
                compactModeEnabled = obj.optBoolean("compactModeEnabled", false),
                operatorName = obj.optString("operatorName", ""),
                escalationEnabled = obj.optBoolean("escalationEnabled", false),
                escalationDelayMinutes = obj.optInt("escalationDelayMinutes", 10).coerceIn(1, 1440),
                escalationWebhookProvider = runCatching {
                    WebhookProvider.valueOf(obj.optString("escalationWebhookProvider", "DISCORD"))
                }.getOrDefault(WebhookProvider.DISCORD),
                escalationWebhookUrl = SecretStore.decrypt(obj.optString("escalationWebhookUrl", "")),
                escalationWebhookChatId = obj.optString("escalationWebhookChatId", "")
            )
        }.getOrDefault(AppSettings())
    }

    fun exportConfigJson(endpoints: List<Endpoint>): String {
        val jsonArray = JSONArray()
        endpoints.forEach { ep ->
            val obj = JSONObject().apply {
                put("name", ep.name)
                put("host", ep.host)
                put("port", ep.port)
                put("group", ep.group)
                put("checkType", ep.checkType.name)
                put("notes", ep.notes)
                put("isPaused", ep.isPaused)
                put("isPinned", ep.isPinned)
                put("id", ep.id)
                put("expectedKeyword", ep.expectedKeyword)
                if (ep.parentEndpointId != null) put("parentEndpointId", ep.parentEndpointId)
            }
            jsonArray.put(obj)
        }
        return jsonArray.toString(2)
    }

    fun importConfigJson(rawJson: String): List<Endpoint>? {
        return runCatching {
            val jsonArray = JSONArray(rawJson.trim())
            val list = mutableListOf<Endpoint>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    Endpoint(
                        id = obj.optString("id", "").trim().ifEmpty { UUID.randomUUID().toString() },
                        name = obj.getString("name").trim(),
                        host = obj.getString("host").trim(),
                        port = obj.getInt("port"),
                        group = obj.optString("group", "General").trim().ifEmpty { "General" },
                        checkType = runCatching {
                            CheckType.valueOf(obj.optString("checkType", "TCP"))
                        }.getOrDefault(CheckType.TCP),
                        notes = obj.optString("notes", "").trim(),
                        isPaused = obj.optBoolean("isPaused", false),
                        isPinned = obj.optBoolean("isPinned", false),
                        expectedKeyword = obj.optString("expectedKeyword", "").trim(),
                        parentEndpointId = if (obj.has("parentEndpointId") && !obj.isNull("parentEndpointId")) obj.optString("parentEndpointId", "").trim().ifEmpty { null } else null
                    )
                )
            }
            list
        }.getOrNull()
    }
}
