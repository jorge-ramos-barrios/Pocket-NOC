package com.pocketnoc.network

import com.pocketnoc.model.AlertEvent
import com.pocketnoc.model.AppSettings
import com.pocketnoc.model.WebhookProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WebhookSendResult(
    val success: Boolean,
    val statusCode: Int? = null,
    val error: String? = null
)

object WebhookNotifier {

    suspend fun sendAlert(settings: AppSettings, alert: AlertEvent): WebhookSendResult {
        if (!settings.webhookEnabled) return WebhookSendResult(false, error = "Disabled")
        val title = if (alert.isDown) {
            "DOWN • ${alert.endpointName}"
        } else {
            "RECOVERED • ${alert.endpointName}"
        }
        val colorHex = if (alert.isDown) 0xEF4444 else 0x22C55E
        val eventCode = if (alert.isDown) "NODE_DOWN" else "NODE_RECOVERED"
        return dispatch(
            provider = settings.webhookProvider,
            rawUrl = settings.webhookUrl,
            chatId = settings.webhookChatId,
            eventCode = eventCode,
            title = title,
            nodeName = alert.endpointName,
            hostInfo = alert.hostInfo,
            message = alert.message,
            timestamp = alert.timestamp,
            isDown = alert.isDown,
            embedColor = colorHex
        )
    }

    suspend fun sendTest(
        settings: AppSettings,
        title: String,
        body: String
    ): WebhookSendResult {
        val now = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        return dispatch(
            provider = settings.webhookProvider,
            rawUrl = settings.webhookUrl,
            chatId = settings.webhookChatId,
            eventCode = "TEST",
            title = title,
            nodeName = "Pocket NOC",
            hostInfo = "localhost",
            message = body,
            timestamp = now,
            isDown = false,
            embedColor = 0x8B5CF6
        )
    }

    suspend fun sendEscalationAlert(settings: AppSettings, alert: AlertEvent): WebhookSendResult {
        if (!settings.escalationEnabled) return WebhookSendResult(false, error = "Disabled")
        return dispatch(
            provider = settings.escalationWebhookProvider,
            rawUrl = settings.escalationWebhookUrl,
            chatId = settings.escalationWebhookChatId,
            eventCode = "ESCALATION_NO_ACK",
            title = "ESCALATION • ${alert.endpointName}",
            nodeName = alert.endpointName,
            hostInfo = alert.hostInfo,
            message = alert.message,
            timestamp = alert.timestamp,
            isDown = true,
            embedColor = 0xF97316
        )
    }

    suspend fun sendEscalationTest(
        settings: AppSettings,
        title: String,
        body: String
    ): WebhookSendResult {
        val now = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        return dispatch(
            provider = settings.escalationWebhookProvider,
            rawUrl = settings.escalationWebhookUrl,
            chatId = settings.escalationWebhookChatId,
            eventCode = "TEST",
            title = title,
            nodeName = "Pocket NOC",
            hostInfo = "localhost",
            message = body,
            timestamp = now,
            isDown = false,
            embedColor = 0xF97316
        )
    }

    private suspend fun dispatch(
        provider: WebhookProvider,
        rawUrl: String,
        chatId: String,
        eventCode: String,
        title: String,
        nodeName: String,
        hostInfo: String,
        message: String,
        timestamp: String,
        isDown: Boolean,
        embedColor: Int
    ): WebhookSendResult = withContext(Dispatchers.IO) {
        val validation = WebhookUrlValidator.validate(provider, rawUrl)
        val targetUrl = validation.normalizedUrl
            ?: return@withContext WebhookSendResult(
                success = false,
                error = validation.defaultMessage ?: "Invalid webhook URL"
            )

        if (provider == WebhookProvider.TELEGRAM && chatId.isBlank()) {
            return@withContext WebhookSendResult(false, error = "Missing Chat ID")
        }

        val payload = buildPayload(
            provider = provider,
            chatId = chatId.trim(),
            eventCode = eventCode,
            title = title,
            nodeName = nodeName,
            hostInfo = hostInfo,
            message = message,
            timestamp = timestamp,
            isDown = isDown,
            embedColor = embedColor
        )

        var conn: HttpURLConnection? = null
        try {
            val bytes = payload.toByteArray(Charsets.UTF_8)
            conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                connectTimeout = 5000
                readTimeout = 5000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "Pocket-NOC/1.0")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val ok = code in 200..299
            WebhookSendResult(
                success = ok,
                statusCode = code,
                error = when {
                    ok -> null
                    code in 300..399 -> "Redirect blocked (HTTP $code)"
                    else -> "HTTP $code"
                }
            )
        } catch (e: Exception) {
            WebhookSendResult(
                success = false,
                error = e.javaClass.simpleName
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun resolveTargetUrl(provider: WebhookProvider, rawInput: String): String? {
        return WebhookUrlValidator.validate(provider, rawInput).normalizedUrl
    }

    private fun buildPayload(
        provider: WebhookProvider,
        chatId: String,
        eventCode: String,
        title: String,
        nodeName: String,
        hostInfo: String,
        message: String,
        timestamp: String,
        isDown: Boolean,
        embedColor: Int
    ): String {
        return when (provider) {
            WebhookProvider.DISCORD -> {
                val fields = JSONArray().apply {
                    put(JSONObject().apply {
                        put("name", "Target")
                        put("value", "`$hostInfo`")
                        put("inline", true)
                    })
                    put(JSONObject().apply {
                        put("name", "Event")
                        put("value", eventCode)
                        put("inline", true)
                    })
                }
                val embed = JSONObject().apply {
                    put("title", title)
                    put("description", message)
                    put("color", embedColor)
                    put("fields", fields)
                    put("footer", JSONObject().apply { put("text", "Pocket NOC • $timestamp") })
                }
                JSONObject().apply {
                    put("username", "Pocket NOC")
                    put("embeds", JSONArray().put(embed))
                }.toString()
            }

            WebhookProvider.SLACK -> {
                val text = "*$title*\nTarget: `$hostInfo`\n$message\n_$timestamp • Pocket NOC_"
                JSONObject().apply {
                    put("text", text)
                }.toString()
            }

            WebhookProvider.TELEGRAM -> {
                val htmlText = buildString {
                    append("<b>").append(escapeHtml(title)).append("</b>\n")
                    append("<code>").append(escapeHtml(hostInfo)).append("</code>\n")
                    append(escapeHtml(message)).append("\n")
                    append("<i>").append(escapeHtml(timestamp)).append(" • Pocket NOC</i>")
                }
                JSONObject().apply {
                    put("chat_id", chatId)
                    put("text", htmlText)
                    put("parse_mode", "HTML")
                }.toString()
            }

            WebhookProvider.GENERIC -> {
                JSONObject().apply {
                    put("app", "Pocket NOC")
                    put("event", eventCode)
                    put("title", title)
                    put("node", nodeName)
                    put("host", hostInfo)
                    put("message", message)
                    put("isDown", isDown)
                    put("timestamp", timestamp)
                }.toString()
            }
        }
    }

    private fun escapeHtml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }
}
