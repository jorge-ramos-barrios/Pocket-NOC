package com.pocketnoc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketnoc.R
import com.pocketnoc.data.NocStorage
import com.pocketnoc.model.CheckType
import com.pocketnoc.model.LocalNetworkInfo
import com.pocketnoc.network.LanHostResult
import com.pocketnoc.network.NetworkTools
import com.pocketnoc.network.PortScanResult
import com.pocketnoc.network.SslCertInfo
import com.pocketnoc.network.WolDevice
import com.pocketnoc.network.loadWolDevices
import com.pocketnoc.network.saveWolDevices
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

private enum class NetworkToolSection(val labelRes: Int, val icon: ImageVector) {
    LAN(R.string.tool_lan, Icons.Outlined.Router),
    PORTS(R.string.tool_ports, Icons.Outlined.Search),
    SSL(R.string.tool_ssl, Icons.Outlined.Security),
    WOL(R.string.tool_wol, Icons.Outlined.PowerSettingsNew)
}

@Composable
fun ToolsTab(
    netInfo: LocalNetworkInfo,
    storage: NocStorage,
    onAddEndpointFromTool: (name: String, host: String, port: Int, group: String, checkType: CheckType) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var selectedTool by remember { mutableStateOf(NetworkToolSection.LAN) }
    var globalFeedback by remember { mutableStateOf<String?>(null) }

    val defaultSubnet = remember(netInfo.localIp) { NetworkTools.extractSubnetPrefix(netInfo.localIp) }
    var subnetInput by remember { mutableStateOf(defaultSubnet) }
    var isLanScanning by remember { mutableStateOf(false) }
    var lanScanned by remember { mutableStateOf(0) }
    var lanHosts by remember { mutableStateOf<List<LanHostResult>>(emptyList()) }
    var lanError by remember { mutableStateOf<String?>(null) }
    var lanJob by remember { mutableStateOf<Job?>(null) }

    var portTargetHost by remember { mutableStateOf(defaultSubnet + ".1") }
    var portsInput by remember { mutableStateOf("22, 53, 80, 443, 445, 554, 3389, 8080") }
    var isPortScanning by remember { mutableStateOf(false) }
    var portResults by remember { mutableStateOf<List<PortScanResult>>(emptyList()) }
    var portError by remember { mutableStateOf<String?>(null) }

    var publicIp by remember { mutableStateOf<String?>(null) }
    var isFetchingPublicIp by remember { mutableStateOf(false) }
    var sslHostInput by remember { mutableStateOf("") }
    var isCheckingSsl by remember { mutableStateOf(false) }
    var sslResult by remember { mutableStateOf<SslCertInfo?>(null) }
    var sslError by remember { mutableStateOf<String?>(null) }

    var wolName by remember { mutableStateOf("") }
    var wolMac by remember { mutableStateOf("") }
    var wolBroadcast by remember { mutableStateOf(defaultSubnet + ".255") }
    var wolPort by remember { mutableStateOf("9") }
    var wolDevices by remember { mutableStateOf(storage.loadWolDevices(context)) }
    var wolFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    LaunchedEffect(selectedTool) {
        if (selectedTool == NetworkToolSection.SSL && publicIp == null && !isFetchingPublicIp) {
            isFetchingPublicIp = true
            publicIp = NetworkTools.fetchPublicIp()
            isFetchingPublicIp = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { lanJob?.cancel() }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = NocColors.NeonPurpleLight,
        unfocusedBorderColor = NocColors.BorderSubtle.copy(alpha = 0.65f),
        focusedContainerColor = NocColors.BgDark.copy(alpha = 0.6f),
        unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.4f),
        focusedTextColor = NocColors.TextPrimary,
        unfocusedTextColor = NocColors.TextPrimary,
        focusedLabelColor = NocColors.NeonPurpleLight,
        unfocusedLabelColor = NocColors.TextSecondary,
        cursorColor = NocColors.NeonPurpleLight
    )
    val cardBorder = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.55f))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 14.dp)
    ) {
        Text(
            text = stringResource(R.string.tab_tools),
            color = NocColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.tools_subtitle),
            color = NocColors.TextSecondary,
            fontSize = 13.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(NetworkToolSection.entries) { section ->
                val selected = selectedTool == section
                FilterChip(
                    selected = selected,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedTool = section
                        globalFeedback = null
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = section.icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(section.labelRes), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NocColors.NeonPurple.copy(alpha = 0.28f),
                        selectedLabelColor = NocColors.NeonPurpleLight,
                        selectedLeadingIconColor = NocColors.NeonPurpleLight,
                        containerColor = NocColors.SurfaceDark,
                        labelColor = NocColors.TextSecondary,
                        iconColor = NocColors.TextSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = NocColors.BorderSubtle.copy(alpha = 0.6f),
                        selectedBorderColor = NocColors.NeonPurpleLight
                    )
                )
            }
        }

        if (globalFeedback != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = globalFeedback!!,
                color = NocColors.NeonGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            when (selectedTool) {
                NetworkToolSection.LAN -> {
                    item(key = "lan_controls") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = NocColors.SurfaceDark,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.lan_title),
                                    color = NocColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = subnetInput,
                                    onValueChange = {
                                        subnetInput = it
                                        lanError = null
                                    },
                                    label = { Text(stringResource(R.string.lan_subnet_label)) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (lanError != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(lanError!!, color = NocColors.NeonRed, fontSize = 12.sp)
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            val prefix = subnetInput.trim()
                                            if (!NetworkTools.isValidSubnetPrefix(prefix)) {
                                                lanError = context.getString(R.string.lan_invalid_subnet)
                                                return@Button
                                            }
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            lanJob?.cancel()
                                            lanHosts = emptyList()
                                            lanScanned = 0
                                            isLanScanning = true
                                            lanError = null
                                            lanJob = scope.launch {
                                                NetworkTools.scanSubnet(
                                                    subnetPrefix = prefix,
                                                    onProgress = { done, _ -> lanScanned = done },
                                                    onHostFound = { found ->
                                                        lanHosts = (lanHosts + found).sortedBy {
                                                            it.ip.substringAfterLast(".").toIntOrNull() ?: 999
                                                        }
                                                    }
                                                )
                                                isLanScanning = false
                                            }
                                        },
                                        enabled = !isLanScanning,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = NocColors.NeonPurple,
                                            disabledContainerColor = NocColors.SurfaceElevated
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Search,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.lan_scan_action), color = Color.White, fontSize = 13.sp)
                                    }

                                    if (isLanScanning) {
                                        OutlinedButton(
                                            onClick = {
                                                lanJob?.cancel()
                                                isLanScanning = false
                                            },
                                            border = BorderStroke(1.dp, NocColors.NeonRed),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Stop,
                                                contentDescription = null,
                                                tint = NocColors.NeonRed,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(stringResource(R.string.lan_stop_action), color = NocColors.NeonRed, fontSize = 13.sp)
                                        }
                                    }
                                }

                                if (isLanScanning || lanScanned > 0) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    LinearProgressIndicator(
                                        progress = { (lanScanned / 254f).coerceIn(0f, 1f) },
                                        color = NocColors.NeonBlue,
                                        trackColor = NocColors.SurfaceElevated,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = stringResource(R.string.lan_progress, lanScanned, 254),
                                            color = NocColors.TextMuted,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = stringResource(R.string.lan_found_count, lanHosts.size),
                                            color = NocColors.NeonGreen,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (lanHosts.isEmpty() && !isLanScanning) {
                        item(key = "lan_empty") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = NocColors.SurfaceDark,
                                border = cardBorder,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.lan_empty_hint),
                                    color = NocColors.TextSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    } else {
                        items(lanHosts, key = { it.ip }) { host ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = NocColors.SurfaceDark,
                                border = cardBorder,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(NocColors.NeonGreen)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = host.ip,
                                                color = NocColors.TextPrimary,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            val subtitle = buildString {
                                                if (!host.hostname.isNullOrBlank()) {
                                                    append(host.hostname)
                                                    append(" • ")
                                                }
                                                append("${host.latencyMs} ms")
                                                if (host.openPort != null) {
                                                    append(" • :")
                                                    append(host.openPort)
                                                }
                                            }
                                            Text(
                                                text = subtitle,
                                                color = NocColors.TextSecondary,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    OutlinedButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val targetPort = host.openPort ?: 80
                                            val type = when (targetPort) {
                                                443 -> CheckType.HTTPS
                                                80 -> CheckType.HTTP
                                                else -> CheckType.TCP
                                            }
                                            val label = host.hostname?.substringBefore(".") ?: ("Host " + host.ip.substringAfterLast("."))
                                            onAddEndpointFromTool(label, host.ip, targetPort, "LAN", type)
                                            globalFeedback = context.getString(R.string.tool_added_notice, host.ip)
                                        },
                                        border = BorderStroke(1.dp, NocColors.NeonBlue.copy(alpha = 0.7f)),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.tool_add_monitor),
                                            color = NocColors.NeonBlue,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                NetworkToolSection.PORTS -> {
                    item(key = "ports_controls") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = NocColors.SurfaceDark,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.ports_title),
                                    color = NocColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = portTargetHost,
                                    onValueChange = {
                                        portTargetHost = it
                                        portError = null
                                    },
                                    label = { Text(stringResource(R.string.ports_host_label)) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = portsInput,
                                    onValueChange = {
                                        portsInput = it
                                        portError = null
                                    },
                                    label = { Text(stringResource(R.string.ports_list_label)) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (portError != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(portError!!, color = NocColors.NeonRed, fontSize = 12.sp)
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        val host = portTargetHost.trim()
                                        val parsedPorts = portsInput
                                            .split(",", " ", ";")
                                            .mapNotNull { it.trim().toIntOrNull() }
                                            .filter { it in 1..65535 }
                                            .distinct()
                                        if (host.isEmpty() || parsedPorts.isEmpty()) {
                                            portError = context.getString(R.string.ports_invalid_input)
                                            return@Button
                                        }
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isPortScanning = true
                                        portResults = emptyList()
                                        scope.launch {
                                            portResults = NetworkTools.scanPorts(host, parsedPorts)
                                            isPortScanning = false
                                        }
                                    },
                                    enabled = !isPortScanning,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NocColors.NeonPurple,
                                        disabledContainerColor = NocColors.SurfaceElevated
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (isPortScanning) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            color = NocColors.NeonPurpleLight,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = stringResource(if (isPortScanning) R.string.ports_scanning else R.string.ports_scan_action),
                                        color = Color.White,
                                        fontSize = 13.sp
                                    )
                                }

                                if (portResults.isNotEmpty()) {
                                    val openCount = portResults.count { it.isOpen }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = stringResource(R.string.ports_summary, openCount, portResults.size),
                                        color = if (openCount > 0) NocColors.NeonGreen else NocColors.TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    items(portResults, key = { it.port }) { item ->
                        val accent = if (item.isOpen) NocColors.NeonGreen else NocColors.TextMuted
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (item.isOpen) NocColors.GreenTintBg.copy(alpha = 0.5f) else NocColors.SurfaceDark,
                            border = BorderStroke(1.dp, if (item.isOpen) NocColors.NeonGreen.copy(alpha = 0.4f) else NocColors.BorderSubtle.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(accent)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "${item.port} • ${item.serviceName}",
                                            color = NocColors.TextPrimary,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (item.isOpen) {
                                                stringResource(R.string.ports_open_label) + " • ${item.latencyMs ?: 0} ms"
                                            } else {
                                                stringResource(R.string.ports_closed_label)
                                            },
                                            color = accent,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp
                                        )
                                    }
                                }

                                if (item.isOpen) {
                                    OutlinedButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val cleanHost = portTargetHost.trim()
                                                .removePrefix("http://")
                                                .removePrefix("https://")
                                                .substringBefore("/")
                                                .substringBefore(":")
                                            val type = when (item.port) {
                                                443, 8443 -> CheckType.HTTPS
                                                80, 8080 -> CheckType.HTTP
                                                else -> CheckType.TCP
                                            }
                                            val nodeName = "$cleanHost (${item.serviceName})"
                                            onAddEndpointFromTool(nodeName, cleanHost, item.port, "Scan", type)
                                            globalFeedback = context.getString(R.string.tool_added_notice, "$cleanHost:${item.port}")
                                        },
                                        border = BorderStroke(1.dp, NocColors.NeonBlue.copy(alpha = 0.7f)),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.tool_add_monitor),
                                            color = NocColors.NeonBlue,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                NetworkToolSection.SSL -> {
                    item(key = "public_ip_card") {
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Outlined.Public,
                                            contentDescription = null,
                                            tint = NocColors.NeonBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.public_ip_title),
                                            color = NocColors.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            if (!isFetchingPublicIp) {
                                                isFetchingPublicIp = true
                                                scope.launch {
                                                    publicIp = NetworkTools.fetchPublicIp()
                                                    isFetchingPublicIp = false
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Refresh,
                                            contentDescription = null,
                                            tint = NocColors.NeonBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = stringResource(R.string.public_ip_label),
                                            color = NocColors.TextMuted,
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = when {
                                                isFetchingPublicIp -> stringResource(R.string.public_ip_loading)
                                                !publicIp.isNullOrBlank() -> publicIp!!
                                                else -> stringResource(R.string.public_ip_error)
                                            },
                                            color = NocColors.TextPrimary,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    if (!publicIp.isNullOrBlank()) {
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                clipboard.setText(AnnotatedString(publicIp!!))
                                                globalFeedback = context.getString(R.string.action_copied) + ": " + publicIp
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.ContentCopy,
                                                contentDescription = null,
                                                tint = NocColors.TextSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.5f))
                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = stringResource(R.string.public_ip_local_label) + ": " + netInfo.localIp + " (" + netInfo.connectionType + ")",
                                    color = NocColors.TextSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    item(key = "ssl_inspector_card") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = NocColors.SurfaceDark,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = NocColors.NeonPurpleLight,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.ssl_title),
                                        color = NocColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = sslHostInput,
                                    onValueChange = {
                                        sslHostInput = it
                                        sslError = null
                                    },
                                    label = { Text(stringResource(R.string.ssl_host_label)) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        if (sslHostInput.isBlank()) return@Button
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isCheckingSsl = true
                                        sslError = null
                                        sslResult = null
                                        scope.launch {
                                            val info = NetworkTools.inspectSslCertificate(sslHostInput)
                                            if (info != null) {
                                                sslResult = info
                                            } else {
                                                sslError = context.getString(R.string.ssl_error)
                                            }
                                            isCheckingSsl = false
                                        }
                                    },
                                    enabled = sslHostInput.isNotBlank() && !isCheckingSsl,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NocColors.NeonPurple,
                                        disabledContainerColor = NocColors.SurfaceElevated
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (isCheckingSsl) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            color = NocColors.NeonPurpleLight,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = stringResource(if (isCheckingSsl) R.string.ssl_checking else R.string.ssl_check_action),
                                        color = Color.White,
                                        fontSize = 13.sp
                                    )
                                }

                                if (sslError != null) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(sslError!!, color = NocColors.NeonRed, fontSize = 12.sp)
                                }

                                val cert = sslResult
                                if (cert != null) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    val daysColor = when {
                                        cert.daysRemaining <= 14 -> NocColors.NeonRed
                                        cert.daysRemaining <= 30 -> NocColors.NeonAmber
                                        else -> NocColors.NeonGreen
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = NocColors.BgDark,
                                        border = BorderStroke(1.dp, daysColor.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = if (cert.daysRemaining < 0) {
                                                    stringResource(R.string.ssl_expired)
                                                } else {
                                                    stringResource(R.string.ssl_days_remaining, cert.daysRemaining)
                                                },
                                                color = daysColor,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            SslDetailRow(stringResource(R.string.ssl_subject_label), cert.subjectCn)
                                            SslDetailRow(stringResource(R.string.ssl_issuer_label), cert.issuerCn)
                                            SslDetailRow(stringResource(R.string.ssl_valid_from_label), cert.validFrom)
                                            SslDetailRow(stringResource(R.string.ssl_valid_until_label), cert.validUntil)
                                            SslDetailRow(stringResource(R.string.ssl_protocol_label), "${cert.protocol} • :${cert.port}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                NetworkToolSection.WOL -> {
                    item(key = "wol_form") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = NocColors.SurfaceDark,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.wol_title),
                                    color = NocColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.wol_subtitle),
                                    color = NocColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = wolName,
                                    onValueChange = { wolName = it },
                                    label = { Text(stringResource(R.string.wol_name_label)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = wolMac,
                                    onValueChange = {
                                        wolMac = it
                                        wolFeedback = null
                                    },
                                    label = { Text(stringResource(R.string.wol_mac_label)) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = wolBroadcast,
                                        onValueChange = { wolBroadcast = it },
                                        label = { Text(stringResource(R.string.wol_broadcast_label)) },
                                        singleLine = true,
                                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1.6f)
                                    )
                                    OutlinedTextField(
                                        value = wolPort,
                                        onValueChange = { wolPort = it.filter { c -> c.isDigit() } },
                                        label = { Text(stringResource(R.string.wol_port_label)) },
                                        singleLine = true,
                                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            val normalized = NetworkTools.normalizeMac(wolMac)
                                            if (normalized == null) {
                                                wolFeedback = context.getString(R.string.wol_invalid_mac) to false
                                                return@Button
                                            }
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            scope.launch {
                                                val ok = NetworkTools.sendWakeOnLan(
                                                    macAddress = normalized,
                                                    broadcastIp = wolBroadcast,
                                                    port = wolPort.toIntOrNull() ?: 9
                                                )
                                                wolFeedback = if (ok) {
                                                    context.getString(R.string.wol_sent_success, normalized) to true
                                                } else {
                                                    context.getString(R.string.wol_send_error) to false
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = NocColors.NeonPurple),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1.3f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PowerSettingsNew,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.wol_send_action), color = Color.White, fontSize = 13.sp)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val normalized = NetworkTools.normalizeMac(wolMac)
                                            if (normalized == null) {
                                                wolFeedback = context.getString(R.string.wol_invalid_mac) to false
                                                return@OutlinedButton
                                            }
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val newDevice = WolDevice(
                                                id = UUID.randomUUID().toString(),
                                                name = wolName.trim().ifEmpty { normalized },
                                                macAddress = normalized,
                                                broadcastIp = wolBroadcast.trim().ifEmpty { "255.255.255.255" },
                                                port = wolPort.toIntOrNull() ?: 9
                                            )
                                            val updated = wolDevices + newDevice
                                            wolDevices = updated
                                            storage.saveWolDevices(context, updated)
                                            wolName = ""
                                            wolMac = ""
                                        },
                                        border = BorderStroke(1.dp, NocColors.NeonBlue.copy(alpha = 0.7f)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Save,
                                            contentDescription = null,
                                            tint = NocColors.NeonBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.wol_save_action), color = NocColors.NeonBlue, fontSize = 13.sp)
                                    }
                                }

                                if (wolFeedback != null) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = wolFeedback!!.first,
                                        color = if (wolFeedback!!.second) NocColors.NeonGreen else NocColors.NeonRed,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    if (wolDevices.isNotEmpty()) {
                        item(key = "wol_saved_header") {
                            Text(
                                text = stringResource(R.string.wol_saved_title),
                                color = NocColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        items(wolDevices, key = { it.id }) { device ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = NocColors.SurfaceDark,
                                border = cardBorder,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.name,
                                            color = NocColors.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${device.macAddress} • ${device.broadcastIp}:${device.port}",
                                            color = NocColors.TextSecondary,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp
                                        )
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                scope.launch {
                                                    val ok = NetworkTools.sendWakeOnLan(
                                                        macAddress = device.macAddress,
                                                        broadcastIp = device.broadcastIp,
                                                        port = device.port
                                                    )
                                                    wolFeedback = if (ok) {
                                                        context.getString(R.string.wol_sent_success, device.name) to true
                                                    } else {
                                                        context.getString(R.string.wol_send_error) to false
                                                    }
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.PowerSettingsNew,
                                                contentDescription = stringResource(R.string.wol_send_action),
                                                tint = NocColors.NeonGreen
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val remaining = wolDevices.filterNot { it.id == device.id }
                                                wolDevices = remaining
                                                storage.saveWolDevices(context, remaining)
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = stringResource(R.string.action_delete),
                                                tint = NocColors.NeonRed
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

@Composable
private fun SslDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = NocColors.TextMuted,
            fontSize = 11.sp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            color = NocColors.TextPrimary,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
