package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.model.AppSettings
import com.pocketnoc.model.WebhookProvider
import com.pocketnoc.network.WebhookNotifier
import com.pocketnoc.network.WebhookUrlError
import com.pocketnoc.network.WebhookUrlValidator
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EscalationSettingsCard(
    settings: AppSettings,
    cardBorder: BorderStroke,
    onUpdateSettings: (AppSettings) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var delayDraft by remember(settings.escalationDelayMinutes) {
        mutableStateOf(settings.escalationDelayMinutes.toString())
    }
    var urlDraft by remember(settings.escalationWebhookUrl) {
        mutableStateOf(settings.escalationWebhookUrl)
    }
    var showSecret by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf<String?>(null) }
    var isTesting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    fun errorReason(err: WebhookUrlError?): String = when (err) {
        WebhookUrlError.EMPTY -> context.getString(R.string.webhook_err_empty)
        WebhookUrlError.HTTPS_REQUIRED -> context.getString(R.string.webhook_err_https)
        WebhookUrlError.DISCORD_INVALID -> context.getString(R.string.webhook_err_discord)
        WebhookUrlError.SLACK_INVALID -> context.getString(R.string.webhook_err_slack)
        WebhookUrlError.TELEGRAM_INVALID -> context.getString(R.string.webhook_err_telegram)
        else -> context.getString(R.string.webhook_err_invalid)
    }

    val isTelegram = settings.escalationWebhookProvider == WebhookProvider.TELEGRAM

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NocColors.SurfaceDark,
        border = cardBorder,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = NocColors.NeonAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.escalation_title),
                            color = NocColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.escalation_subtitle),
                            color = NocColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
                Switch(
                    checked = settings.escalationEnabled,
                    onCheckedChange = { enabled ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        feedback = null
                        onUpdateSettings(settings.copy(escalationEnabled = enabled))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = NocColors.NeonAmber
                    )
                )
            }

            if (settings.escalationEnabled) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.escalation_delay_label),
                    color = NocColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(5, 10, 15, 30, 60)) { mins ->
                        val selected = settings.escalationDelayMinutes == mins
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                delayDraft = mins.toString()
                                onUpdateSettings(settings.copy(escalationDelayMinutes = mins))
                            },
                            label = { Text("${mins}m", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NocColors.NeonAmber.copy(alpha = 0.25f),
                                selectedLabelColor = NocColors.NeonAmber,
                                containerColor = NocColors.SurfaceElevated,
                                labelColor = NocColors.TextSecondary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = delayDraft,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(4)
                        delayDraft = digits
                        val parsed = digits.toIntOrNull()
                        if (parsed != null && parsed in 1..1440) {
                            onUpdateSettings(settings.copy(escalationDelayMinutes = parsed))
                        }
                    },
                    label = { Text(stringResource(R.string.escalation_delay_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NocColors.NeonAmber,
                        unfocusedBorderColor = NocColors.BorderSubtle,
                        focusedContainerColor = NocColors.BgDark.copy(alpha = 0.6f),
                        unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.4f),
                        focusedTextColor = NocColors.TextPrimary,
                        unfocusedTextColor = NocColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_webhook_provider),
                    color = NocColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(WebhookProvider.entries) { provider ->
                        val selected = settings.escalationWebhookProvider == provider
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                feedback = null
                                onUpdateSettings(settings.copy(escalationWebhookProvider = provider))
                                if (urlDraft.isNotBlank()) {
                                    val check = WebhookUrlValidator.validate(provider, urlDraft)
                                    urlError = if (check.isValid) null else errorReason(check.error)
                                } else {
                                    urlError = null
                                }
                            },
                            label = { Text(provider.label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NocColors.NeonPurple,
                                selectedLabelColor = Color.White,
                                containerColor = NocColors.SurfaceElevated,
                                labelColor = NocColors.TextSecondary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = {
                        urlDraft = it
                        urlError = null
                        feedback = null
                    },
                    isError = urlError != null,
                    label = {
                        Text(
                            stringResource(
                                if (isTelegram) R.string.settings_webhook_tg_token_label
                                else R.string.escalation_webhook_label
                            )
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(
                                if (isTelegram) R.string.settings_webhook_tg_token_hint
                                else R.string.settings_webhook_url_hint
                            ),
                            color = NocColors.TextMuted,
                            fontSize = 12.sp
                        )
                    },
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                imageVector = if (showSecret) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = stringResource(R.string.settings_webhook_toggle_secret),
                                tint = NocColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NocColors.NeonPurpleLight,
                        unfocusedBorderColor = NocColors.BorderSubtle,
                        errorBorderColor = NocColors.NeonRed,
                        focusedContainerColor = NocColors.BgDark.copy(alpha = 0.6f),
                        unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.4f),
                        focusedTextColor = NocColors.TextPrimary,
                        unfocusedTextColor = NocColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                if (urlError != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = urlError!!, color = NocColors.NeonRed, fontSize = 11.sp)
                }

                if (isTelegram) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.escalationWebhookChatId,
                        onValueChange = {
                            feedback = null
                            onUpdateSettings(settings.copy(escalationWebhookChatId = it))
                        },
                        label = { Text(stringResource(R.string.settings_webhook_tg_chat_label)) },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.settings_webhook_tg_chat_hint),
                                color = NocColors.TextMuted,
                                fontSize = 12.sp
                            )
                        },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NocColors.NeonPurpleLight,
                            unfocusedBorderColor = NocColors.BorderSubtle,
                            focusedContainerColor = NocColors.BgDark.copy(alpha = 0.6f),
                            unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.4f),
                            focusedTextColor = NocColors.TextPrimary,
                            unfocusedTextColor = NocColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        val validation = WebhookUrlValidator.validate(settings.escalationWebhookProvider, urlDraft)
                        if (!validation.isValid) {
                            val reason = errorReason(validation.error)
                            urlError = reason
                            feedback = reason to false
                            return@Button
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        urlError = null
                        val trimmed = urlDraft.trim()
                        val cleanUrl = if (isTelegram && !trimmed.contains("://")) trimmed else (validation.normalizedUrl ?: trimmed)
                        urlDraft = cleanUrl
                        onUpdateSettings(settings.copy(escalationWebhookUrl = cleanUrl))
                        feedback = context.getString(R.string.escalation_saved_url) to true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonPurple),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Save, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.escalation_save_url),
                        color = Color.White,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val validation = WebhookUrlValidator.validate(settings.escalationWebhookProvider, urlDraft)
                        if (!validation.isValid) {
                            val reason = errorReason(validation.error)
                            urlError = reason
                            feedback = reason to false
                            return@OutlinedButton
                        }
                        if (isTelegram && settings.escalationWebhookChatId.isBlank()) {
                            feedback = context.getString(R.string.settings_webhook_missing_chat) to false
                            return@OutlinedButton
                        }
                        urlError = null
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        isTesting = true
                        feedback = null
                        val trimmed = urlDraft.trim()
                        val testUrl = if (isTelegram && !trimmed.contains("://")) trimmed else (validation.normalizedUrl ?: trimmed)
                        val snapshot = settings.copy(escalationWebhookUrl = testUrl)
                        scope.launch {
                            val res = WebhookNotifier.sendEscalationTest(
                                settings = snapshot,
                                title = context.getString(R.string.escalation_test_title),
                                body = context.getString(R.string.escalation_test_body)
                            )
                            feedback = if (res.success) {
                                context.getString(R.string.settings_webhook_test_ok, res.statusCode ?: 200) to true
                            } else {
                                context.getString(R.string.settings_webhook_test_fail, res.error ?: "Error") to false
                            }
                            isTesting = false
                        }
                    },
                    enabled = !isTesting,
                    border = BorderStroke(1.dp, NocColors.NeonAmber.copy(alpha = 0.72f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), color = NocColors.NeonAmber, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Bolt, null, tint = NocColors.NeonAmber, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(if (isTesting) R.string.settings_webhook_testing else R.string.settings_webhook_test_action),
                        color = NocColors.NeonAmber,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                feedback?.let { (msg, ok) ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = msg, color = if (ok) NocColors.NeonMint else NocColors.NeonRed, fontSize = 12.sp)
                }
            }
        }
    }
}
