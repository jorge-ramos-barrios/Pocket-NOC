package com.pocketnoc.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.pocketnoc.R
import com.pocketnoc.network.QueuedWebhook
import com.pocketnoc.network.WebhookFailureLog
import com.pocketnoc.network.WebhookQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun Context.findLifecycleOwner(): LifecycleOwner? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is LifecycleOwner) return current
        current = current.baseContext
    }
    return current as? LifecycleOwner
}

@Composable
fun WebhookQueueSection(refreshKey: Any? = null) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = remember(context) { context.findLifecycleOwner() }

    var reloadTick by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<List<QueuedWebhook>>(emptyList()) }
    var failed by remember { mutableStateOf<List<WebhookFailureLog>>(emptyList()) }
    var loadError by remember { mutableStateOf(false) }
    var retryingId by remember { mutableStateOf<String?>(null) }
    var isClearing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reloadTick++
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(reloadTick, refreshKey) {
        loadError = false
        try {
            val (loadedPending, loadedFailed) = withContext(Dispatchers.IO) {
                val p = WebhookQueue.getPendingItems(context).take(10)
                val f = WebhookQueue.getFailureLogs(context).take(10)
                p to f
            }
            pending = loadedPending
            failed = loadedFailed
        } catch (_: Exception) {
            pending = emptyList()
            failed = emptyList()
            loadError = true
        }
    }

    val hasItems = pending.isNotEmpty() || failed.isNotEmpty()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NocColors.SurfaceDark,
        border = BorderStroke(1.dp, NocColors.BorderSubtle),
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
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = NocColors.NeonPurpleLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.webhook_deliveries_title),
                            color = NocColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.webhook_deliveries_summary, pending.size, failed.size),
                            color = NocColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                TextButton(
                    enabled = hasItems && retryingId == null && !isClearing,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isClearing = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    WebhookQueue.clearQueueAndLogs(context)
                                }
                                notice = null
                            } catch (_: Exception) {
                                loadError = true
                            } finally {
                                isClearing = false
                                reloadTick++
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = if (hasItems) NocColors.NeonRed else NocColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.webhook_history_clear),
                        color = if (hasItems) NocColors.NeonRed else NocColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (loadError) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.webhook_deliveries_load_error),
                    color = NocColors.NeonRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            notice?.let { (msg, ok) ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = msg,
                    color = if (ok) NocColors.NeonMint else NocColors.NeonAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!hasItems) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NocColors.BgDark.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.webhook_deliveries_empty),
                        color = NocColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                    )
                }
            } else {
                if (pending.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.webhook_pending_items_title),
                        color = NocColors.NeonAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        pending.forEach { item ->
                            val ts = if (item.lastAttemptAtMs > 0L) item.lastAttemptAtMs else item.createdAtMs
                            val itemDate = if (ts > 0L) {
                                SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date(ts))
                            } else {
                                item.alert.timestamp
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = NocColors.AmberTintBg.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, NocColors.NeonAmber.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.alert.endpointName,
                                            color = NocColors.TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(NocColors.NeonAmber.copy(alpha = 0.22f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.webhook_status_pending),
                                                color = NocColors.NeonAmber,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "$itemDate • ${stringResource(R.string.webhook_attempts_count, item.attempts)}",
                                        color = NocColors.TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = redactWebhookText(item.lastError),
                                        color = NocColors.NeonAmber,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                if (pending.isNotEmpty() && failed.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.55f))
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (failed.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.webhook_failures_title),
                        color = NocColors.NeonRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        failed.forEach { log ->
                            val isRetrying = retryingId == log.id
                            val canRetry = log.alert != null && retryingId == null && !isClearing
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = NocColors.RedTintBg.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, NocColors.NeonRed.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = log.endpointName,
                                            color = NocColors.TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(NocColors.NeonRed.copy(alpha = 0.22f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.webhook_status_failed),
                                                color = NocColors.NeonRed,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${log.timestamp} • ${stringResource(R.string.webhook_attempts_count, log.attempts)}",
                                        color = NocColors.TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = redactWebhookText(log.error),
                                        color = NocColors.NeonRed,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        OutlinedButton(
                                            enabled = canRetry,
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                retryingId = log.id
                                                scope.launch {
                                                    val ok = try {
                                                        withContext(Dispatchers.IO) {
                                                            WebhookQueue.retryFailedItem(context, log.id)
                                                        }
                                                    } catch (_: Exception) {
                                                        false
                                                    }
                                                    notice = if (ok) {
                                                        context.getString(R.string.webhook_single_retry_ok) to true
                                                    } else {
                                                        context.getString(R.string.webhook_single_retry_fail) to false
                                                    }
                                                    retryingId = null
                                                    reloadTick++
                                                }
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                (if (canRetry) NocColors.NeonMint else NocColors.BorderSubtle).copy(alpha = 0.75f)
                                            ),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.height(30.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Refresh,
                                                contentDescription = null,
                                                tint = if (canRetry) NocColors.NeonMint else NocColors.TextMuted,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(
                                                    if (isRetrying) R.string.webhook_queue_retrying
                                                    else R.string.webhook_queue_retry
                                                ),
                                                color = if (canRetry) NocColors.NeonMint else NocColors.TextMuted,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun redactWebhookText(raw: String): String {
    return raw
        .replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), "[redacted]")
        .replace(Regex("bot\\d+:[A-Za-z0-9_-]+"), "[redacted]")
        .replace(Regex("Bearer\\s+\\S+", RegexOption.IGNORE_CASE), "[redacted]")
        .trim()
        .ifEmpty { "Error" }
}
