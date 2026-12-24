package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.data.OpsMetricsSummary

@Composable
fun OpsMetricsCard(
    metrics: OpsMetricsSummary,
    showAvailability: Boolean = true,
    modifier: Modifier = Modifier
) {
    val availColor = when {
        metrics.availabilityPct == null -> NocColors.TextSecondary
        metrics.availabilityPct >= 99.0 -> NocColors.NeonMint
        metrics.availabilityPct >= 95.0 -> NocColors.NeonAmber
        else -> NocColors.NeonRed
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NocColors.SurfaceCard,
        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.72f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Timeline,
                    contentDescription = null,
                    tint = NocColors.NeonPurpleLight,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.ops_metrics_title),
                    color = NocColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showAvailability) {
                    OpsMetricTile(
                        label = stringResource(R.string.ops_metric_availability),
                        value = metrics.formattedAvailability,
                        valueColor = availColor,
                        modifier = Modifier.weight(1f)
                    )
                }
                OpsMetricTile(
                    label = stringResource(R.string.ops_metric_mttr),
                    value = metrics.formattedMttr,
                    valueColor = NocColors.NeonBlue,
                    modifier = Modifier.weight(1f)
                )
                OpsMetricTile(
                    label = stringResource(R.string.ops_metric_incidents),
                    value = metrics.totalIncidents.toString(),
                    valueColor = if (metrics.totalIncidents == 0) NocColors.NeonMint else NocColors.NeonRed,
                    modifier = Modifier.weight(1f)
                )
                OpsMetricTile(
                    label = if (showAvailability) {
                        stringResource(R.string.ops_metric_avg_lat)
                    } else {
                        stringResource(R.string.ops_metric_resolved)
                    },
                    value = if (showAvailability) {
                        metrics.formattedAvgLatency
                    } else {
                        metrics.resolvedIncidents.toString()
                    },
                    valueColor = if (showAvailability) NocColors.NeonPurpleLight else NocColors.NeonMint,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun OpsMetricTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NocColors.BgDark,
        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = valueColor,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = NocColors.TextMuted,
                fontSize = 8.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
fun BackupPasswordDialog(
    isEncryptMode: Boolean,
    externalError: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val minLenError = stringResource(R.string.backup_crypto_min_length)
    val mismatchError = stringResource(R.string.backup_crypto_mismatch)
    val displayedError = localError ?: externalError

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = NocColors.NeonPurpleLight,
        unfocusedBorderColor = NocColors.BorderSubtle,
        focusedContainerColor = NocColors.BgDark.copy(alpha = 0.65f),
        unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.45f),
        focusedTextColor = NocColors.TextPrimary,
        unfocusedTextColor = NocColors.TextPrimary,
        focusedLabelColor = NocColors.NeonPurpleLight,
        unfocusedLabelColor = NocColors.TextSecondary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NocColors.SurfaceDark,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = NocColors.NeonPurpleLight,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (isEncryptMode) R.string.backup_crypto_export_title
                        else R.string.backup_crypto_import_title
                    ),
                    color = NocColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        localError = null
                    },
                    label = { Text(stringResource(R.string.backup_crypto_password_label)) },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = NocColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isEncryptMode) {
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            localError = null
                        },
                        label = { Text(stringResource(R.string.backup_crypto_confirm_label)) },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (displayedError != null) {
                    Text(
                        text = displayedError,
                        color = NocColors.NeonRed,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isEncryptMode && password.length < 6) {
                        localError = minLenError
                        return@Button
                    }
                    if (isEncryptMode && password != confirmPassword) {
                        localError = mismatchError
                        return@Button
                    }
                    if (!isEncryptMode && password.isBlank()) {
                        localError = minLenError
                        return@Button
                    }
                    onConfirm(password)
                },
                colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonPurple),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.backup_crypto_continue),
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.backup_crypto_cancel),
                    color = NocColors.TextSecondary
                )
            }
        }
    )
}
