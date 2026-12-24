package com.pocketnoc.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Http
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.pocketnoc.network.DnsRecordResult
import com.pocketnoc.network.HttpInspectResult
import com.pocketnoc.network.LanHostResult
import com.pocketnoc.network.LivePingSample
import com.pocketnoc.network.NetworkTools
import com.pocketnoc.network.NetworkToolsExtra
import com.pocketnoc.network.PortScanResult
import com.pocketnoc.network.SslCertInfo
import com.pocketnoc.network.TracerouteHop
import com.pocketnoc.network.WolDevice
import com.pocketnoc.network.loadWolDevices
import com.pocketnoc.network.saveWolDevices
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

private enum class NetworkToolSection(val labelRes: Int, val icon: ImageVector) {
    LAN(R.string.tool_lan, Icons.Outlined.Router),
    PING(R.string.tool_ping, Icons.Outlined.Speed),
    PORTS(R.string.tool_ports, Icons.Outlined.Search),
    HTTP(R.string.tool_http, Icons.Outlined.Http),
    TRACE(R.string.tool_trace, Icons.Outlined.Timeline),
    DNS(R.string.tool_dns, Icons.Outlined.Dns),
    SSL(R.string.tool_ssl, Icons.Outlined.Security),
    CIDR(R.string.tool_cidr, Icons.Outlined.Calculate),
    WOL(R.string.tool_wol, Icons.Outlined.PowerSettingsNew)
}

private fun normalizeSubnetPrefix(raw: String): String {
    val base = raw.trim().substringBefore("/")
    val parts = base.split(".")
    return if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
        "${parts[0]}.${parts[1]}.${parts[2]}"
    } else {
        base
    }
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
    var subnetInput by remember { mutableStateOf("$defaultSubnet.0/24") }
    var activeScanPrefix by remember { mutableStateOf(defaultSubnet) }
    var isLanScanning by remember { mutableStateOf(false) }
    var lanScanned by remember { mutableStateOf(0) }
    var lanHosts by remember { mutableStateOf<List<LanHostResult>>(emptyList()) }
    var lanError by remember { mutableStateOf<String?>(null) }
    var lanJob by remember { mutableStateOf<Job?>(null) }

    var pingHostInput by remember { mutableStateOf("1.1.1.1") }
    var pingPortInput by remember { mutableStateOf("") }
    var isPinging by remember { mutableStateOf(false) }
    var pingSamples by remember { mutableStateOf<List<LivePingSample>>(emptyList()) }
    var pingError by remember { mutableStateOf<String?>(null) }
    var pingJob by remember { mutableStateOf<Job?>(null) }

    var portTargetHost by remember { mutableStateOf("$defaultSubnet.1") }
    var portsInput by remember { mutableStateOf("22, 53, 80, 443, 445, 554, 3389, 8080") }
    var isPortScanning by remember { mutableStateOf(false) }
    var portResults by remember { mutableStateOf<List<PortScanResult>>(emptyList()) }
    var portError by remember { mutableStateOf<String?>(null) }

    var dnsDomainInput by remember { mutableStateOf("cloudflare.com") }
    var dnsRecordType by remember { mutableStateOf("A") }
    var isQueryingDns by remember { mutableStateOf(false) }
    var dnsResults by remember { mutableStateOf<List<DnsRecordResult>>(emptyList()) }
    var dnsHasQueried by remember { mutableStateOf(false) }
    var dnsError by remember { mutableStateOf<String?>(null) }

    var publicIp by remember { mutableStateOf<String?>(null) }
    var isFetchingPublicIp by remember { mutableStateOf(false) }
    var sslHostInput by remember { mutableStateOf("") }
    var isCheckingSsl by remember { mutableStateOf(false) }
    var sslResult by remember { mutableStateOf<SslCertInfo?>(null) }
    var sslError by remember { mutableStateOf<String?>(null) }

    var cidrInput by remember { mutableStateOf("$defaultSubnet.1/24") }

    var httpUrlInput by remember { mutableStateOf("https://cloudflare.com") }
    var httpMethod by remember { mutableStateOf("GET") }
    var isInspectingHttp by remember { mutableStateOf(false) }
    var httpResult by remember { mutableStateOf<HttpInspectResult?>(null) }
    var httpError by remember { mutableStateOf<String?>(null) }

    var traceHostInput by remember { mutableStateOf("1.1.1.1") }
    var traceMaxHops by remember { mutableStateOf(15) }
    var isTracing by remember { mutableStateOf(false) }
    var traceCurrentTtl by remember { mutableStateOf(0) }
    var traceHops by remember { mutableStateOf<List<TracerouteHop>>(emptyList()) }
    var traceError by remember { mutableStateOf<String?>(null) }
    var traceJob by remember { mutableStateOf<Job?>(null) }

    var wolName by remember { mutableStateOf("") }
    var wolMac by remember { mutableStateOf("") }
    var wolBroadcast by remember { mutableStateOf("$defaultSubnet.255") }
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
        onDispose {
            lanJob?.cancel()
            pingJob?.cancel()
            traceJob?.cancel()
        }
    }

    val animatedLanProgress by animateFloatAsState(
        targetValue = (lanScanned / 254f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "lan_scan_progress"
    )

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = NocColors.NeonPurpleLight,
        unfocusedBorderColor = NocColors.BorderSubtle.copy(alpha = 0.72f),
        focusedContainerColor = NocColors.BgDark.copy(alpha = 0.75f),
        unfocusedContainerColor = NocColors.BgDark.copy(alpha = 0.55f),
        focusedTextColor = NocColors.TextPrimary,
        unfocusedTextColor = NocColors.TextPrimary,
        focusedLabelColor = NocColors.NeonPurpleLight,
        unfocusedLabelColor = NocColors.TextSecondary,
        cursorColor = NocColors.NeonPurpleLight
    )
    val cardBorder = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.72f))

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
            text = stringResource(R.string.app_name) + " • " + stringResource(R.string.tools_subtitle),
            color = NocColors.TextSecondary,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(14.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(NetworkToolSection.entries) { section ->
                val selected = selectedTool == section
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .pressBounce(interaction, 0.95f)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) NocColors.PillPurpleGradient
                            else Brush.horizontalGradient(listOf(NocColors.SurfaceCard, NocColors.SurfaceCard))
                        )
                        .clickable(
                            interactionSource = interaction,
                            indication = LocalIndication.current
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedTool = section
                            globalFeedback = null
                        }
                ) {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            1.dp,
                            if (selected) NocColors.NeonPurpleLight.copy(alpha = 0.8f)
                            else NocColors.BorderSubtle.copy(alpha = 0.72f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = section.icon,
                                contentDescription = null,
                                tint = if (selected) Color.White else NocColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(section.labelRes),
                                color = if (selected) Color.White else NocColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }

        if (globalFeedback != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = globalFeedback!!,
                color = NocColors.NeonMint,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 2.dp, bottom = 32.dp)
        ) {
            when (selectedTool) {
                NetworkToolSection.LAN -> {
                    item(key = "lan_controls") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = NocColors.SurfaceCard,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AnimatedRadarIcon(
                                        isScanning = isLanScanning,
                                        size = 34.dp,
                                        accentColor = NocColors.NeonPurpleLight
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = stringResource(R.string.lan_title),
                                            color = NocColors.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = stringResource(R.string.lan_scan_subtitle),
                                            color = NocColors.TextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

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
                                    val scanInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .pressBounce(scanInteraction, 0.97f)
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (!isLanScanning) NocColors.PillPurpleGradient
                                                else Brush.horizontalGradient(listOf(NocColors.SurfaceElevated, NocColors.SurfaceElevated))
                                            )
                                            .clickable(
                                                interactionSource = scanInteraction,
                                                indication = LocalIndication.current,
                                                enabled = !isLanScanning
                                            ) {
                                                val prefix = normalizeSubnetPrefix(subnetInput)
                                                if (!NetworkTools.isValidSubnetPrefix(prefix)) {
                                                    lanError = context.getString(R.string.lan_invalid_subnet)
                                                    return@clickable
                                                }
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                lanJob?.cancel()
                                                activeScanPrefix = prefix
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
                                            }
                                            .padding(vertical = 12.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Outlined.Search,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = if (!isLanScanning) Color.White else NocColors.TextMuted
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.lan_scan_button),
                                                color = if (!isLanScanning) Color.White else NocColors.TextMuted,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    if (isLanScanning) {
                                        OutlinedButton(
                                            onClick = {
                                                lanJob?.cancel()
                                                isLanScanning = false
                                            },
                                            border = BorderStroke(1.dp, NocColors.NeonRed),
                                            shape = RoundedCornerShape(50),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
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
                                    val pct = ((lanScanned * 100) / 254).coerceIn(0, 100)
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isLanScanning) {
                                                stringResource(R.string.action_scanning) + " $pct%"
                                            } else {
                                                stringResource(R.string.lan_progress, lanScanned, 254)
                                            },
                                            color = NocColors.TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = stringResource(R.string.lan_found_count, lanHosts.size),
                                            color = NocColors.NeonMint,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(NocColors.TrackDark)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(animatedLanProgress)
                                                .clip(RoundedCornerShape(50))
                                                .background(
                                                    Brush.horizontalGradient(
                                                        colors = listOf(NocColors.NeonPurpleVibrant, NocColors.NeonBlue, NocColors.NeonMint)
                                                    )
                                                )
                                        )
                                    }

                                    if (isLanScanning) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = stringResource(
                                                R.string.lan_probing_host,
                                                "$activeScanPrefix.${lanScanned.coerceIn(1, 254)}"
                                            ),
                                            color = NocColors.TextMuted,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (lanHosts.isEmpty() && !isLanScanning) {
                        item(key = "lan_empty") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = NocColors.SurfaceCard,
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
                    } else if (lanHosts.isNotEmpty()) {
                        item(key = "lan_discovered_header") {
                            Text(
                                text = stringResource(R.string.lan_discovered_title, lanHosts.size),
                                color = NocColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        itemsIndexed(lanHosts, key = { _, host -> host.ip }) { idx, host ->
                            val isMobileOrVpn = netInfo.connectionType == "Cellular" || netInfo.connectionType == "VPN"
                            val warnMs = if (isMobileOrVpn) 150L else 60L
                            val critMs = if (isMobileOrVpn) 350L else 180L
                            val accent = when {
                                host.latencyMs >= critMs -> NocColors.NeonRed
                                host.latencyMs >= warnMs -> NocColors.NeonAmber
                                else -> NocColors.NeonMint
                            }
                            val tintBg = when {
                                host.latencyMs >= critMs -> NocColors.RedTintBg.copy(alpha = 0.55f)
                                host.latencyMs >= warnMs -> NocColors.AmberTintBg.copy(alpha = 0.52f)
                                else -> NocColors.GreenTintBg.copy(alpha = 0.45f)
                            }
                            val addInteraction = remember { MutableInteractionSource() }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .staggeredFadeSlide(idx)
                                    .neonCardGlow(
                                        glowColor = accent,
                                        cornerRadius = 16.dp,
                                        glowAlpha = 0.18f
                                    )
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = tintBg,
                                    border = BorderStroke(1.2.dp, accent.copy(alpha = 0.65f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 13.dp),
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
                                                    .background(accent)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column {
                                                Text(
                                                    text = buildString {
                                                        append(host.ip)
                                                        if (!host.hostname.isNullOrBlank()) {
                                                            append(" • ")
                                                            append(host.hostname)
                                                        }
                                                    },
                                                    color = NocColors.TextPrimary,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = buildString {
                                                        append("${host.latencyMs} ms")
                                                        if (host.openPort != null) {
                                                            append(" • Port ")
                                                            append(host.openPort)
                                                            append(" (")
                                                            append(NetworkTools.serviceNameForPort(host.openPort))
                                                            append(")")
                                                        }
                                                    },
                                                    color = NocColors.TextSecondary,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = NocColors.BgDark.copy(alpha = 0.55f),
                                            border = BorderStroke(1.dp, accent.copy(alpha = 0.72f)),
                                            modifier = Modifier
                                                .pressBounce(addInteraction, 0.94f)
                                                .clickable(
                                                    interactionSource = addInteraction,
                                                    indication = LocalIndication.current
                                                ) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    val targetPort = host.openPort ?: 80
                                                    val type = when (targetPort) {
                                                        443 -> CheckType.HTTPS
                                                        80 -> CheckType.HTTP
                                                        else -> CheckType.TCP
                                                    }
                                                    val label = host.hostname?.substringBefore(".")
                                                        ?: ("Host " + host.ip.substringAfterLast("."))
                                                    onAddEndpointFromTool(label, host.ip, targetPort, "LAN", type)
                                                    globalFeedback = context.getString(R.string.tool_added_notice, host.ip)
                                                }
                                        ) {
                                            Text(
                                                text = stringResource(R.string.tool_add_monitor),
                                                color = accent,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                NetworkToolSection.PING -> {
                    item(key = "ping_controls") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = NocColors.SurfaceCard,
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
                                        PulsingStatusDot(
                                            color = if (isPinging) NocColors.NeonMint else NocColors.NeonPurpleLight,
                                            isPulsing = isPinging,
                                            dotSize = 8.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = stringResource(R.string.ping_title),
                                                color = NocColors.TextPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = stringResource(R.string.ping_subtitle),
                                                color = NocColors.TextSecondary,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                OutlinedTextField(
                                    value = pingHostInput,
                                    onValueChange = {
                                        pingHostInput = it
                                        pingError = null
                                    },
                                    label = { Text(stringResource(R.string.ping_host_label)) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                OutlinedTextField(
                                    value = pingPortInput,
                                    onValueChange = { pingPortInput = it.filter { c -> c.isDigit() } },
                                    label = { Text(stringResource(R.string.ping_port_label)) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                if (pingError != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(pingError!!, color = NocColors.NeonRed, fontSize = 12.sp)
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val pingBtnInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .pressBounce(pingBtnInteraction, 0.97f)
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (isPinging) Brush.horizontalGradient(listOf(NocColors.NeonRed, Color(0xFFB91C1C)))
                                                else NocColors.PillPurpleGradient
                                            )
                                            .clickable(
                                                interactionSource = pingBtnInteraction,
                                                indication = LocalIndication.current
                                            ) {
                                                if (isPinging) {
                                                    pingJob?.cancel()
                                                    isPinging = false
                                                    return@clickable
                                                }
                                                val host = pingHostInput.trim()
                                                if (host.isEmpty()) {
                                                    pingError = context.getString(R.string.ping_invalid_host)
                                                    return@clickable
                                                }
                                                val parsedPort = pingPortInput.toIntOrNull()?.takeIf { it in 1..65535 }
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                pingJob?.cancel()
                                                pingSamples = emptyList()
                                                pingError = null
                                                isPinging = true
                                                pingJob = scope.launch {
                                                    var seq = 1
                                                    while (isActive) {
                                                        val sample = NetworkTools.pingOnce(host, seq++, parsedPort)
                                                        pingSamples = (pingSamples + sample).takeLast(40)
                                                        delay(1000L)
                                                    }
                                                }
                                            }
                                            .padding(vertical = 12.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = if (isPinging) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(if (isPinging) R.string.ping_stop_action else R.string.ping_start_action),
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    if (pingHostInput.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                val cleanHost = pingHostInput.trim()
                                                    .removePrefix("http://")
                                                    .removePrefix("https://")
                                                    .substringBefore("/")
                                                    .substringBefore(":")
                                                val port = pingPortInput.toIntOrNull()?.takeIf { it in 1..65535 } ?: 443
                                                val type = when (port) {
                                                    443 -> CheckType.HTTPS
                                                    80 -> CheckType.HTTP
                                                    else -> CheckType.TCP
                                                }
                                                onAddEndpointFromTool(cleanHost, cleanHost, port, "Ping", type)
                                                globalFeedback = context.getString(R.string.tool_added_notice, cleanHost)
                                            },
                                            border = BorderStroke(1.dp, NocColors.NeonMint.copy(alpha = 0.72f)),
                                            shape = RoundedCornerShape(50),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.tool_add_monitor),
                                                color = NocColors.NeonMint,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (pingSamples.isEmpty()) {
                        item(key = "ping_empty") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = NocColors.SurfaceCard,
                                border = cardBorder,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.ping_empty_hint),
                                    color = NocColors.TextSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    } else {
                        item(key = "ping_metrics_and_chart") {
                            val validLat = pingSamples.mapNotNull { it.latencyMs }
                            val dropped = pingSamples.count { !it.success }
                            val lossPct = (dropped * 100.0) / pingSamples.size
                            val avgMs = if (validLat.isNotEmpty()) validLat.average() else null
                            val minMs = validLat.minOrNull()
                            val maxMs = validLat.maxOrNull()
                            val jitter = if (validLat.size >= 2) {
                                var sum = 0L
                                for (i in 1 until validLat.size) {
                                    sum += abs(validLat[i] - validLat[i - 1])
                                }
                                sum.toDouble() / (validLat.size - 1)
                            } else {
                                null
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ToolStatTile(
                                        label = stringResource(R.string.ping_sent_label),
                                        value = pingSamples.size.toString(),
                                        valueColor = NocColors.TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ToolStatTile(
                                        label = stringResource(R.string.ping_avg_label),
                                        value = avgMs?.let { String.format(Locale.US, "%.0fms", it) } ?: "--",
                                        valueColor = NocColors.NeonBlue,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ToolStatTile(
                                        label = stringResource(R.string.ping_jitter_label),
                                        value = jitter?.let { String.format(Locale.US, "%.1fms", it) } ?: "--",
                                        valueColor = NocColors.NeonPurpleLight,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ToolStatTile(
                                        label = stringResource(R.string.ping_loss_label),
                                        value = String.format(Locale.US, "%.0f%%", lossPct),
                                        valueColor = if (dropped == 0) NocColors.NeonMint else NocColors.NeonRed,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = NocColors.BgDark,
                                    border = cardBorder,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = pingSamples.last().method,
                                                color = NocColors.NeonPurpleLight,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = stringResource(
                                                    R.string.ping_min_max,
                                                    minMs?.let { "${it}ms" } ?: "--",
                                                    maxMs?.let { "${it}ms" } ?: "--"
                                                ),
                                                color = NocColors.TextSecondary,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        LivePingChart(
                                            samples = pingSamples,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(130.dp)
                                        )
                                    }
                                }
                            }
                        }

                        items(pingSamples.reversed().take(12), key = { it.seq }) { sample ->
                            val accent = when {
                                !sample.success -> NocColors.NeonRed
                                (sample.latencyMs ?: 0L) >= 150L -> NocColors.NeonAmber
                                else -> NocColors.NeonMint
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = NocColors.SurfaceCard,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(accent)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "#${sample.seq} • ${sample.timestamp}",
                                            color = NocColors.TextSecondary,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Text(
                                        text = sample.latencyMs?.let { "$it ms" } ?: "TIMEOUT",
                                        color = accent,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                NetworkToolSection.PORTS -> {
                    item(key = "ports_controls") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = NocColors.SurfaceCard,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.ports_title),
                                    color = NocColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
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

                                val portBtnInteraction = remember { MutableInteractionSource() }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .pressBounce(portBtnInteraction, 0.97f)
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (!isPortScanning) NocColors.PillPurpleGradient
                                            else Brush.horizontalGradient(listOf(NocColors.SurfaceElevated, NocColors.SurfaceElevated))
                                        )
                                        .clickable(
                                            interactionSource = portBtnInteraction,
                                            indication = LocalIndication.current,
                                            enabled = !isPortScanning
                                        ) {
                                            val host = portTargetHost.trim()
                                            val parsedPorts = portsInput
                                                .split(",", " ", ";")
                                                .mapNotNull { it.trim().toIntOrNull() }
                                                .filter { it in 1..65535 }
                                                .distinct()
                                            if (host.isEmpty() || parsedPorts.isEmpty()) {
                                                portError = context.getString(R.string.ports_invalid_input)
                                                return@clickable
                                            }
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            isPortScanning = true
                                            portResults = emptyList()
                                            scope.launch {
                                                portResults = NetworkTools.scanPorts(host, parsedPorts)
                                                isPortScanning = false
                                            }
                                        }
                                        .padding(vertical = 12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                if (portResults.isNotEmpty()) {
                                    val openCount = portResults.count { it.isOpen }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = stringResource(R.string.ports_summary, openCount, portResults.size),
                                        color = if (openCount > 0) NocColors.NeonMint else NocColors.TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(portResults, key = { _, item -> item.port }) { idx, item ->
                        val accent = if (item.isOpen) NocColors.NeonMint else NocColors.TextMuted
                        val addInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .staggeredFadeSlide(idx)
                                .neonCardGlow(
                                    glowColor = accent,
                                    cornerRadius = 16.dp,
                                    glowAlpha = if (item.isOpen) 0.18f else 0f
                                )
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (item.isOpen) NocColors.GreenTintBg.copy(alpha = 0.48f) else NocColors.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (item.isOpen) NocColors.NeonMint.copy(alpha = 0.6f)
                                    else NocColors.BorderSubtle.copy(alpha = 0.55f)
                                ),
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
                                        Spacer(modifier = Modifier.width(12.dp))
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
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = NocColors.BgDark.copy(alpha = 0.55f),
                                            border = BorderStroke(1.dp, NocColors.NeonMint.copy(alpha = 0.72f)),
                                            modifier = Modifier
                                                .pressBounce(addInteraction, 0.94f)
                                                .clickable(
                                                    interactionSource = addInteraction,
                                                    indication = LocalIndication.current
                                                ) {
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
                                                }
                                        ) {
                                            Text(
                                                text = stringResource(R.string.tool_add_monitor),
                                                color = NocColors.NeonMint,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                NetworkToolSection.HTTP -> {
                    httpInspectorSection(
                        urlInput = httpUrlInput,
                        onUrlChange = {
                            httpUrlInput = it
                            httpError = null
                        },
                        method = httpMethod,
                        onMethodChange = { httpMethod = it },
                        isRunning = isInspectingHttp,
                        result = httpResult,
                        error = httpError,
                        fieldColors = fieldColors,
                        cardBorder = cardBorder,
                        onInspect = {
                            val raw = httpUrlInput.trim()
                            if (raw.isEmpty()) {
                                httpError = context.getString(R.string.http_invalid_url)
                                return@httpInspectorSection
                            }
                            isInspectingHttp = true
                            httpError = null
                            httpResult = null
                            scope.launch {
                                val res = NetworkToolsExtra.inspectHttp(raw, httpMethod)
                                if (res.error != null) {
                                    httpError = context.getString(R.string.http_error) + " (${res.error})"
                                } else {
                                    httpResult = res
                                }
                                isInspectingHttp = false
                            }
                        },
                        onCopyValue = { text ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            clipboard.setText(AnnotatedString(text))
                            globalFeedback = context.getString(R.string.action_copied) + ": " + text.take(48)
                        }
                    )
                }

                NetworkToolSection.TRACE -> {
                    tracerouteSection(
                        hostInput = traceHostInput,
                        onHostChange = {
                            traceHostInput = it
                            traceError = null
                        },
                        maxHops = traceMaxHops,
                        onMaxHopsChange = { traceMaxHops = it },
                        isTracing = isTracing,
                        currentTtl = traceCurrentTtl,
                        hops = traceHops,
                        error = traceError,
                        fieldColors = fieldColors,
                        cardBorder = cardBorder,
                        onStartOrStop = {
                            if (isTracing) {
                                traceJob?.cancel()
                                isTracing = false
                                return@tracerouteSection
                            }
                            val host = traceHostInput.trim()
                            if (host.isEmpty()) {
                                traceError = context.getString(R.string.trace_invalid_host)
                                return@tracerouteSection
                            }
                            traceJob?.cancel()
                            traceHops = emptyList()
                            traceCurrentTtl = 1
                            traceError = null
                            isTracing = true
                            traceJob = scope.launch {
                                NetworkToolsExtra.runTraceroute(
                                    rawHost = host,
                                    maxHops = traceMaxHops,
                                    onHop = { hop ->
                                        traceCurrentTtl = hop.ttl + 1
                                        traceHops = traceHops + hop
                                    }
                                )
                                isTracing = false
                            }
                        },
                        onCopyValue = { text ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            clipboard.setText(AnnotatedString(text))
                            globalFeedback = context.getString(R.string.action_copied) + ": " + text
                        }
                    )
                }

                NetworkToolSection.DNS -> {
                    item(key = "dns_controls") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = NocColors.SurfaceCard,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.dns_title),
                                    color = NocColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.dns_subtitle),
                                    color = NocColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = dnsDomainInput,
                                    onValueChange = {
                                        dnsDomainInput = it
                                        dnsError = null
                                    },
                                    label = { Text(stringResource(R.string.dns_domain_label)) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(listOf("A", "AAAA", "MX", "TXT", "NS", "CNAME")) { type ->
                                        val selected = dnsRecordType == type
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                dnsRecordType = type
                                            },
                                            label = { Text(type, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = NocColors.NeonPurple,
                                                selectedLabelColor = Color.White,
                                                containerColor = NocColors.SurfaceElevated,
                                                labelColor = NocColors.TextSecondary
                                            )
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                val dnsBtnInteraction = remember { MutableInteractionSource() }
                                val dnsEnabled = dnsDomainInput.isNotBlank() && !isQueryingDns
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .pressBounce(dnsBtnInteraction, 0.97f)
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (dnsEnabled) NocColors.PillPurpleGradient
                                            else Brush.horizontalGradient(listOf(NocColors.SurfaceElevated, NocColors.SurfaceElevated))
                                        )
                                        .clickable(
                                            interactionSource = dnsBtnInteraction,
                                            indication = LocalIndication.current,
                                            enabled = dnsEnabled
                                        ) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            isQueryingDns = true
                                            dnsError = null
                                            dnsResults = emptyList()
                                            scope.launch {
                                                val (records, err) = NetworkTools.lookupDns(dnsDomainInput, dnsRecordType)
                                                dnsHasQueried = true
                                                if (err != null) {
                                                    dnsError = context.getString(R.string.dns_error) + " ($err)"
                                                } else {
                                                    dnsResults = records
                                                }
                                                isQueryingDns = false
                                            }
                                        }
                                        .padding(vertical = 12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isQueryingDns) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(15.dp),
                                                color = NocColors.NeonPurpleLight,
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = stringResource(if (isQueryingDns) R.string.dns_querying else R.string.dns_query_action),
                                            color = if (dnsEnabled) Color.White else NocColors.TextMuted,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                if (dnsError != null) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(dnsError!!, color = NocColors.NeonRed, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    if (dnsHasQueried && !isQueryingDns && dnsResults.isEmpty() && dnsError == null) {
                        item(key = "dns_empty") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = NocColors.SurfaceCard,
                                border = cardBorder,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.dns_empty_hint),
                                    color = NocColors.TextSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(dnsResults) { idx, record ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .staggeredFadeSlide(idx)
                                    .neonCardGlow(
                                        glowColor = NocColors.NeonBlue,
                                        cornerRadius = 14.dp,
                                        glowAlpha = 0.14f
                                    )
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = NocColors.SurfaceCard,
                                    border = BorderStroke(1.dp, NocColors.NeonBlue.copy(alpha = 0.48f)),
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
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(NocColors.NeonBlue.copy(alpha = 0.2f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = record.type,
                                                        color = NocColors.NeonBlue,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = stringResource(R.string.dns_ttl_label, record.ttl),
                                                    color = NocColors.TextMuted,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = record.data,
                                                color = NocColors.TextPrimary,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                clipboard.setText(AnnotatedString(record.data))
                                                globalFeedback = context.getString(R.string.action_copied) + ": " + record.data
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
                            }
                        }
                    }
                }

                NetworkToolSection.SSL -> {
                    item(key = "public_ip_card") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = NocColors.SurfaceCard,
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
                                            fontWeight = FontWeight.Bold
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
                                            fontSize = 16.sp,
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
                                HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.55f))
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
                            shape = RoundedCornerShape(18.dp),
                            color = NocColors.SurfaceCard,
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
                                        fontWeight = FontWeight.Bold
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

                                val sslBtnInteraction = remember { MutableInteractionSource() }
                                val sslEnabled = sslHostInput.isNotBlank() && !isCheckingSsl
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .pressBounce(sslBtnInteraction, 0.97f)
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (sslEnabled) NocColors.PillPurpleGradient
                                            else Brush.horizontalGradient(listOf(NocColors.SurfaceElevated, NocColors.SurfaceElevated))
                                        )
                                        .clickable(
                                            interactionSource = sslBtnInteraction,
                                            indication = LocalIndication.current,
                                            enabled = sslEnabled
                                        ) {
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
                                        }
                                        .padding(vertical = 12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                                            color = if (sslEnabled) Color.White else NocColors.TextMuted,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                if (sslError != null) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(sslError!!, color = NocColors.NeonRed, fontSize = 12.sp)
                                }

                                val cert = sslResult
                                if (cert != null) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    val hasProblems = cert.problems.isNotEmpty()
                                    val daysColor = when {
                                        hasProblems || cert.daysRemaining <= 14 -> NocColors.NeonRed
                                        cert.daysRemaining <= 30 -> NocColors.NeonAmber
                                        else -> NocColors.NeonMint
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .neonCardGlow(
                                                glowColor = daysColor,
                                                cornerRadius = 14.dp,
                                                glowAlpha = 0.18f
                                            )
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = NocColors.BgDark,
                                            border = BorderStroke(1.dp, daysColor.copy(alpha = 0.55f)),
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
                                                ToolDetailRow(stringResource(R.string.ssl_subject_label), cert.subjectCn)
                                                ToolDetailRow(stringResource(R.string.ssl_issuer_label), cert.issuerCn)
                                                ToolDetailRow(stringResource(R.string.ssl_valid_from_label), cert.validFrom)
                                                ToolDetailRow(stringResource(R.string.ssl_valid_until_label), cert.validUntil)
                                                ToolDetailRow(stringResource(R.string.ssl_protocol_label), "${cert.protocol} • :${cert.port}")
                                                if (cert.problems.isNotEmpty()) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    HorizontalDivider(color = NocColors.NeonRed.copy(alpha = 0.45f))
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        text = stringResource(R.string.ssl_problems_title),
                                                        color = NocColors.NeonRed,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    cert.problems.forEach { rawProblem ->
                                                        val formattedProblem = when {
                                                            rawProblem.startsWith("UNTRUSTED:") ->
                                                                stringResource(R.string.ssl_problem_untrusted, rawProblem.removePrefix("UNTRUSTED:"))
                                                            rawProblem == "EXPIRED" ->
                                                                stringResource(R.string.ssl_problem_expired)
                                                            rawProblem == "NOT_YET_VALID" ->
                                                                stringResource(R.string.ssl_problem_not_yet_valid)
                                                            rawProblem.startsWith("HOSTNAME_MISMATCH:") ->
                                                                stringResource(R.string.ssl_problem_hostname_mismatch, rawProblem.removePrefix("HOSTNAME_MISMATCH:"))
                                                            else -> rawProblem
                                                        }
                                                        Text(
                                                            text = "• $formattedProblem",
                                                            color = NocColors.NeonRed,
                                                            fontFamily = FontFamily.Monospace,
                                                            fontSize = 11.sp
                                                        )
                                                    }
                                                } else {
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = "✓ " + stringResource(R.string.ssl_status_trusted),
                                                        color = NocColors.NeonMint,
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

                NetworkToolSection.CIDR -> {
                    item(key = "cidr_calculator") {
                        val cidrInfo = remember(cidrInput) { NetworkTools.calculateCidr(cidrInput) }
                        val numberFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = NocColors.SurfaceCard,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.cidr_title),
                                    color = NocColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.cidr_subtitle),
                                    color = NocColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(10.dp))

                                OutlinedTextField(
                                    value = cidrInput,
                                    onValueChange = { cidrInput = it },
                                    label = { Text(stringResource(R.string.cidr_input_label)) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(listOf("/30", "/28", "/24", "/22", "/16", "/8")) { preset ->
                                        val baseIp = cidrInput.substringBefore("/").trim().ifEmpty { "$defaultSubnet.1" }
                                        val selected = cidrInput.trim().endsWith(preset)
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                cidrInput = baseIp + preset
                                            },
                                            label = { Text(preset, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = NocColors.NeonPurple,
                                                selectedLabelColor = Color.White,
                                                containerColor = NocColors.SurfaceElevated,
                                                labelColor = NocColors.TextSecondary
                                            )
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                if (cidrInfo == null) {
                                    Text(
                                        text = stringResource(R.string.cidr_invalid),
                                        color = NocColors.NeonRed,
                                        fontSize = 12.sp
                                    )
                                } else {
                                    val scopeText = when (cidrInfo.scopeKey) {
                                        "PRIVATE" -> stringResource(R.string.cidr_scope_private)
                                        "LOOPBACK" -> stringResource(R.string.cidr_scope_loopback)
                                        "LINK_LOCAL" -> stringResource(R.string.cidr_scope_link_local)
                                        "CGNAT" -> stringResource(R.string.cidr_scope_cgnat)
                                        else -> stringResource(R.string.cidr_scope_public)
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .neonCardGlow(
                                                glowColor = NocColors.NeonPurpleLight,
                                                cornerRadius = 14.dp,
                                                glowAlpha = 0.16f
                                            )
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = NocColors.BgDark,
                                            border = BorderStroke(1.dp, NocColors.NeonPurpleLight.copy(alpha = 0.5f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                ToolDetailRow(stringResource(R.string.cidr_network), cidrInfo.networkAddress)
                                                ToolDetailRow(stringResource(R.string.cidr_broadcast), cidrInfo.broadcastAddress)
                                                ToolDetailRow(stringResource(R.string.cidr_netmask), cidrInfo.subnetMask)
                                                ToolDetailRow(stringResource(R.string.cidr_wildcard), cidrInfo.wildcardMask)
                                                HorizontalDivider(color = NocColors.BorderSubtle.copy(alpha = 0.5f))
                                                ToolDetailRow(stringResource(R.string.cidr_first_host), cidrInfo.firstHost)
                                                ToolDetailRow(stringResource(R.string.cidr_last_host), cidrInfo.lastHost)
                                                ToolDetailRow(stringResource(R.string.cidr_usable_hosts), numberFmt.format(cidrInfo.usableHosts))
                                                ToolDetailRow(stringResource(R.string.cidr_total_ips), numberFmt.format(cidrInfo.totalAddresses))
                                                ToolDetailRow(stringResource(R.string.cidr_scope), scopeText)
                                            }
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
                            shape = RoundedCornerShape(18.dp),
                            color = NocColors.SurfaceCard,
                            border = cardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.wol_title),
                                    color = NocColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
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

                                Spacer(modifier = Modifier.height(14.dp))

                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val wakeInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1.3f)
                                            .pressBounce(wakeInteraction, 0.96f)
                                            .clip(RoundedCornerShape(50))
                                            .background(NocColors.PillPurpleGradient)
                                            .clickable(
                                                interactionSource = wakeInteraction,
                                                indication = LocalIndication.current
                                            ) {
                                                val normalized = NetworkTools.normalizeMac(wolMac)
                                                if (normalized == null) {
                                                    wolFeedback = context.getString(R.string.wol_invalid_mac) to false
                                                    return@clickable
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
                                            }
                                            .padding(vertical = 12.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Outlined.PowerSettingsNew,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.wol_send_action),
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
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
                                        border = BorderStroke(1.dp, NocColors.NeonBlue.copy(alpha = 0.72f)),
                                        shape = RoundedCornerShape(50),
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
                                        color = if (wolFeedback!!.second) NocColors.NeonMint else NocColors.NeonRed,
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
                                color = NocColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        itemsIndexed(wolDevices, key = { _, d -> d.id }) { idx, device ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .staggeredFadeSlide(idx)
                                    .neonCardGlow(
                                        glowColor = NocColors.NeonBlue,
                                        cornerRadius = 16.dp,
                                        glowAlpha = 0.14f
                                    )
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = NocColors.SurfaceCard,
                                    border = BorderStroke(1.dp, NocColors.NeonBlue.copy(alpha = 0.48f)),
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
                                                fontWeight = FontWeight.Bold,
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
                                                    tint = NocColors.NeonMint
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
}

@Composable
private fun ToolStatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NocColors.SurfaceCard,
        border = BorderStroke(1.dp, NocColors.BorderSubtle.copy(alpha = 0.65f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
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
                fontSize = 9.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LivePingChart(
    samples: List<LivePingSample>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        val maxMs = (samples.mapNotNull { it.latencyMs }.maxOrNull() ?: 50L).coerceAtLeast(25L)
        val scaleMax = ((maxMs * 1.25f).coerceAtLeast(30f))
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

        for (i in 0..2) {
            val y = height * (i / 2f)
            drawLine(
                color = NocColors.BorderSubtle.copy(alpha = 0.45f),
                start = Offset(0f, y),
                end = Offset(width, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = if (i == 2) null else dashEffect
            )
        }

        val stepX = if (samples.size > 1) width / (samples.size - 1) else 0f
        fun pointX(i: Int): Float = if (samples.size > 1) i * stepX else width / 2f
        fun pointY(ms: Long): Float {
            val ratio = (ms.toFloat() / scaleMax).coerceIn(0f, 1f)
            return height - (ratio * (height * 0.88f)) - (height * 0.06f)
        }

        val linePath = Path()
        val areaPath = Path()
        val segment = mutableListOf<Offset>()

        fun flushSegment() {
            if (segment.isEmpty()) return
            if (segment.size == 1) {
                val p = segment.first()
                linePath.moveTo(p.x, p.y)
                linePath.lineTo(p.x + 1f, p.y)
            } else {
                val first = segment.first()
                linePath.moveTo(first.x, first.y)
                areaPath.moveTo(first.x, first.y)
                for (i in 0 until segment.lastIndex) {
                    val p0 = segment[i]
                    val p1 = segment[i + 1]
                    val ctrlX = (p0.x + p1.x) / 2f
                    linePath.cubicTo(ctrlX, p0.y, ctrlX, p1.y, p1.x, p1.y)
                    areaPath.cubicTo(ctrlX, p0.y, ctrlX, p1.y, p1.x, p1.y)
                }
                val last = segment.last()
                areaPath.lineTo(last.x, height)
                areaPath.lineTo(first.x, height)
                areaPath.close()
            }
            segment.clear()
        }

        samples.forEachIndexed { idx, s ->
            if (s.success && s.latencyMs != null) {
                segment.add(Offset(pointX(idx), pointY(s.latencyMs)))
            } else {
                flushSegment()
            }
        }
        flushSegment()

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    NocColors.NeonBlue.copy(alpha = 0.30f),
                    NocColors.NeonMint.copy(alpha = 0.05f),
                    Color.Transparent
                )
            )
        )

        drawPath(
            path = linePath,
            brush = Brush.horizontalGradient(
                colors = listOf(NocColors.NeonPurpleLight, NocColors.NeonBlue, NocColors.NeonMint)
            ),
            style = Stroke(
                width = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        samples.forEachIndexed { idx, s ->
            val x = pointX(idx)
            if (s.success && s.latencyMs != null) {
                drawCircle(
                    color = NocColors.NeonMint,
                    radius = 2.5.dp.toPx(),
                    center = Offset(x, pointY(s.latencyMs))
                )
            } else {
                drawCircle(
                    color = NocColors.NeonRed,
                    radius = 3.5.dp.toPx(),
                    center = Offset(x, height - 4.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun ToolDetailRow(label: String, value: String) {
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
