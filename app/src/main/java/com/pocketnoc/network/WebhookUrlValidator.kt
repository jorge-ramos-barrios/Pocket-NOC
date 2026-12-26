package com.pocketnoc.network

import com.pocketnoc.model.WebhookProvider
import java.net.URI
import java.util.Locale

enum class WebhookUrlError {
    EMPTY,
    INVALID_FORMAT,
    HTTPS_REQUIRED,
    DISCORD_INVALID,
    SLACK_INVALID,
    TELEGRAM_INVALID
}

data class WebhookUrlValidationResult(
    val isValid: Boolean,
    val normalizedUrl: String? = null,
    val error: WebhookUrlError? = null,
    val defaultMessage: String? = null
)

object WebhookUrlValidator {

    private val DISCORD_HOSTS = setOf("discord.com", "discordapp.com")
    private val DISCORD_PATH_REGEX = Regex("^/api/webhooks/[0-9]+/[A-Za-z0-9._-]+/?$")
    private val SLACK_PATH_REGEX = Regex("^/services/[A-Za-z0-9._-]+(?:/[A-Za-z0-9._-]+)*/?$")
    private val TELEGRAM_TOKEN_REGEX = Regex("^[0-9]+:[A-Za-z0-9_-]+$")
    private val TELEGRAM_PATH_REGEX = Regex("^/bot[0-9]+:[A-Za-z0-9_-]+/[A-Za-z0-9_]+/?$")

    fun validate(provider: WebhookProvider, rawInput: String): WebhookUrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return fail(WebhookUrlError.EMPTY, "Webhook URL is required")
        }
        if (trimmed.any { it.isWhitespace() }) {
            return fail(WebhookUrlError.INVALID_FORMAT, "Webhook URL cannot contain spaces")
        }

        val candidateUrl = if (provider == WebhookProvider.TELEGRAM && !trimmed.contains("://")) {
            if (!TELEGRAM_TOKEN_REGEX.matches(trimmed)) {
                return fail(
                    WebhookUrlError.TELEGRAM_INVALID,
                    "Telegram requires a valid bot token or https://api.telegram.org/bot..."
                )
            }
            "https://api.telegram.org/bot$trimmed/sendMessage"
        } else {
            trimmed
        }

        val uri = try {
            URI(candidateUrl)
        } catch (_: Exception) {
            return fail(WebhookUrlError.INVALID_FORMAT, "Invalid webhook URL format")
        }

        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme != "https") {
            return fail(WebhookUrlError.HTTPS_REQUIRED, "Webhook URL must use https://")
        }

        val host = uri.host?.lowercase(Locale.US)
        if (host.isNullOrBlank() || uri.rawUserInfo != null) {
            return fail(WebhookUrlError.INVALID_FORMAT, "Invalid webhook URL host")
        }

        val rawPath = uri.rawPath.orEmpty()
        if (rawPath.contains("..")) {
            return fail(WebhookUrlError.INVALID_FORMAT, "Invalid webhook URL path")
        }

        val port = uri.port
        when (provider) {
            WebhookProvider.DISCORD -> {
                val portOk = port == -1 || port == 443
                if (host !in DISCORD_HOSTS || !portOk || !DISCORD_PATH_REGEX.matches(rawPath)) {
                    return fail(
                        WebhookUrlError.DISCORD_INVALID,
                        "Discord only allows https://discord.com/api/webhooks/{id}/{token} (or discordapp.com)"
                    )
                }
            }
            WebhookProvider.SLACK -> {
                val portOk = port == -1 || port == 443
                if (host != "hooks.slack.com" || !portOk || !SLACK_PATH_REGEX.matches(rawPath)) {
                    return fail(
                        WebhookUrlError.SLACK_INVALID,
                        "Slack only allows https://hooks.slack.com/services/..."
                    )
                }
            }
            WebhookProvider.TELEGRAM -> {
                val portOk = port == -1 || port == 443
                if (host != "api.telegram.org" || !portOk || !TELEGRAM_PATH_REGEX.matches(rawPath)) {
                    return fail(
                        WebhookUrlError.TELEGRAM_INVALID,
                        "Telegram requires https://api.telegram.org/bot{token}/sendMessage"
                    )
                }
            }
            WebhookProvider.GENERIC -> {
                if (port != -1 && port !in 1..65535) {
                    return fail(WebhookUrlError.INVALID_FORMAT, "Invalid webhook URL port")
                }
            }
        }

        return WebhookUrlValidationResult(
            isValid = true,
            normalizedUrl = candidateUrl
        )
    }

    private fun fail(error: WebhookUrlError, message: String) = WebhookUrlValidationResult(
        isValid = false,
        error = error,
        defaultMessage = message
    )
}
