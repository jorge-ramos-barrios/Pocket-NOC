package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.model.CheckType
import com.pocketnoc.model.DefaultNocTemplates
import com.pocketnoc.model.Endpoint

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEndpointDialog(
    initialEndpoint: Endpoint? = null,
    availableParents: List<Endpoint> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (name: String, host: String, port: Int, group: String, checkType: CheckType, notes: String, expectedKeyword: String, parentEndpointId: String?) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = initialEndpoint != null

    var name by remember(initialEndpoint?.id) { mutableStateOf(initialEndpoint?.name ?: "") }
    var host by remember(initialEndpoint?.id) { mutableStateOf(initialEndpoint?.host ?: "") }
    var portText by remember(initialEndpoint?.id) { mutableStateOf(initialEndpoint?.port?.toString() ?: "443") }
    var group by remember(initialEndpoint?.id) { mutableStateOf(initialEndpoint?.group ?: "General") }
    var checkType by remember(initialEndpoint?.id) { mutableStateOf(initialEndpoint?.checkType ?: CheckType.TCP) }
    var notes by remember(initialEndpoint?.id) { mutableStateOf(initialEndpoint?.notes ?: "") }
    var expectedKeyword by remember(initialEndpoint?.id) { mutableStateOf(initialEndpoint?.expectedKeyword ?: "") }
    var selectedParentId by remember(initialEndpoint?.id) {
        val initId = initialEndpoint?.parentEndpointId
        mutableStateOf(if (initId != null && availableParents.any { it.id == initId }) initId else null)
    }
    var parentMenuExpanded by remember { mutableStateOf(false) }

    val isValid = name.isNotBlank() &&
        host.isNotBlank() &&
        (checkType == CheckType.ICMP || portText.toIntOrNull() in 1..65535)

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = NocColors.NeonPurpleLight,
        unfocusedBorderColor = NocColors.BorderSubtle,
        focusedContainerColor = NocColors.BgDark.copy(alpha = 0.65f),
        unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.45f),
        focusedTextColor = NocColors.TextPrimary,
        unfocusedTextColor = NocColors.TextPrimary,
        focusedLabelColor = NocColors.NeonPurpleLight,
        unfocusedLabelColor = NocColors.TextSecondary,
        cursorColor = NocColors.NeonPurpleLight
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NocColors.SurfaceDark,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = NocColors.BorderSubtle)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = stringResource(if (isEditing) R.string.edit_server_title else R.string.add_server_title),
                color = NocColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            if (!isEditing) {
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.templates_title),
                    color = NocColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DefaultNocTemplates.items, key = { it.id }) { tpl ->
                        AssistChip(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                name = tpl.defaultName
                                host = tpl.defaultHost
                                portText = tpl.defaultPort.toString()
                                group = tpl.defaultGroup
                                checkType = tpl.defaultCheckType
                            },
                            label = { Text(tpl.label, fontSize = 11.sp) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = NocColors.SurfaceElevated,
                                labelColor = NocColors.NeonBlue
                            ),
                            border = AssistChipDefaults.assistChipBorder(
                                enabled = true,
                                borderColor = NocColors.BorderSubtle.copy(alpha = 0.7f)
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CheckType.entries.forEach { type ->
                    val selected = checkType == type
                    FilterChip(
                        selected = selected,
                        onClick = {
                            checkType = type
                            when (type) {
                                CheckType.ICMP -> portText = "0"
                                CheckType.HTTP -> if (portText == "443" || portText == "0" || portText.isBlank()) portText = "80"
                                else -> if (portText == "80" || portText == "0" || portText.isBlank()) portText = "443"
                            }
                        },
                        label = {
                            Text(
                                text = type.name,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NocColors.NeonPurple,
                            selectedLabelColor = Color.White,
                            containerColor = NocColors.SurfaceElevated,
                            labelColor = NocColors.TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = NocColors.BorderSubtle.copy(alpha = 0.6f),
                            selectedBorderColor = NocColors.NeonPurpleLight
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.add_name_label)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text(stringResource(R.string.add_host_label)) },
                singleLine = true,
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                shape = RoundedCornerShape(12.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { c -> c.isDigit() } },
                    label = { Text(stringResource(R.string.add_port_label)) },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )

                OutlinedTextField(
                    value = group,
                    onValueChange = { group = it },
                    label = { Text(stringResource(R.string.add_group_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1.4f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.add_notes_label)) },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(12.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            if (checkType == CheckType.HTTP || checkType == CheckType.HTTPS) {
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = expectedKeyword,
                    onValueChange = { expectedKeyword = it },
                    label = { Text(stringResource(R.string.add_keyword_label)) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.add_keyword_hint),
                            color = NocColors.TextMuted,
                            fontSize = 12.sp
                        )
                    },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            val selectedParent = availableParents.find { it.id == selectedParentId }
            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NocColors.BgDark.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, NocColors.BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { parentMenuExpanded = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Link, null, tint = NocColors.NeonPurpleLight, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.dep_field_label), color = NocColors.TextSecondary, fontSize = 11.sp)
                                Text(
                                    text = selectedParent?.let { "${it.name} (${it.host}:${it.port})" } ?: stringResource(R.string.dep_none),
                                    color = NocColors.TextPrimary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                DropdownMenu(
                    expanded = parentMenuExpanded,
                    onDismissRequest = { parentMenuExpanded = false },
                    modifier = Modifier.background(NocColors.SurfaceElevated)
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.dep_none), color = NocColors.TextSecondary) },
                        onClick = { selectedParentId = null; parentMenuExpanded = false }
                    )
                    availableParents.forEach { candidate ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${candidate.name} (${candidate.host}:${candidate.port})",
                                    color = if (candidate.id == selectedParentId) NocColors.NeonPurpleLight else NocColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            onClick = { selectedParentId = candidate.id; parentMenuExpanded = false }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    border = BorderStroke(1.dp, NocColors.BorderSubtle),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel), color = NocColors.TextSecondary)
                }
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val port = if (checkType == CheckType.ICMP) 0 else (portText.toIntOrNull() ?: 443)
                        val cleanGroup = group.trim().ifEmpty { "General" }
                        val cleanKeyword = if (checkType == CheckType.HTTP || checkType == CheckType.HTTPS) expectedKeyword.trim() else ""
                        onConfirm(name.trim(), host.trim(), port, cleanGroup, checkType, notes.trim(), cleanKeyword, selectedParentId)
                    },
                    enabled = isValid,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocColors.NeonPurple,
                        disabledContainerColor = NocColors.SurfaceElevated
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.3f)
                ) {
                    Text(stringResource(R.string.action_save), color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
