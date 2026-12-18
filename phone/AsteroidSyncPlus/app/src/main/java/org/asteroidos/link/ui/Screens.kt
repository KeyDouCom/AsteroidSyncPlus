package org.asteroidos.link.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.asteroidos.link.AsteroidLinkApp
import org.asteroidos.link.ble.*
import org.asteroidos.link.data.LinkSettingsState
import org.asteroidos.link.data.NotificationHistoryItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val WATCH_HELPER_GUIDE_URL = "https://github.com/KeyDouCom/AsteroidSyncPlus#installing-the-watch-helper"

enum class LinkScreen {
    ONBOARD, HOME, STORE, NOTIFS, BRIDGE, TOOLS, SETTINGS
}

@Composable
fun OnboardScreen(
    runtime: LinkRuntimeState,
    btGranted: Boolean,
    notifGranted: Boolean,
    batteryIgnored: Boolean,
    onRequestBt: () -> Unit,
    onOpenNotifAccess: () -> Unit,
    onRequestBattery: () -> Unit,
    onStartScan: () -> Unit,
    onSelectWatch: (DiscoveredWatch) -> Unit
) {
    var pendingWatch by remember { mutableStateOf<DiscoveredWatch?>(null) }

    if (pendingWatch != null) {
        val watch = pendingWatch!!
        AlertDialog(
            onDismissRequest = { pendingWatch = null },
            containerColor = Color(0xFF141622),
            titleContentColor = Color.White,
            textContentColor = LinkColors.TextSecondary,
            title = {
                Text("Missing Permissions", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "You can connect now, but some features won't work until these are enabled:",
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                    if (!notifGranted) {
                        PermissionCheckRow("Notification Access (alerts & media)", false, onOpenNotifAccess)
                    }
                    if (!batteryIgnored) {
                        PermissionCheckRow("Background Battery (reliable BLE)", false, onRequestBattery)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingWatch = null
                        onSelectWatch(watch)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo)
                ) {
                    Text("Connect Anyway", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingWatch = null }) {
                    Text("Cancel", color = LinkColors.TextSecondary, fontSize = 12.sp)
                }
            }
        )
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AsteroidLogoImage(Modifier.size(66.dp))
            Spacer(Modifier.height(10.dp))
            AsteroidBrandWordmark(fontSize = 26.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                "Connect  •  Sync  •  Extend",
                color = Color.White.copy(alpha = 0.86f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.6.sp
            )
        }

        Spacer(Modifier.height(18.dp))

        // Permissions pre-flight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .smokyGlass(RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "SYSTEM PERMISSIONS",
                color = Color.White.copy(alpha = 0.84f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
            PermissionCheckRow("Nearby Devices (BLE)", btGranted, onRequestBt)
            PermissionCheckRow(
                label = "Notification Access",
                granted = notifGranted,
                onFix = onOpenNotifAccess,
                helpUrl = "https://github.com/KeyDouCom/AsteroidSyncPlus/blob/main/docs/help/NOTIFICATION_ACCESS_GUIDE.md"
            )
            PermissionCheckRow("Background Battery", batteryIgnored, onRequestBattery)
        }

        Spacer(Modifier.height(18.dp))

        // Discovered watches list
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    if (runtime.isScanning) "SCANNING NEARBY..." else "DISCOVERED WATCHES",
                    color = Color.White.copy(alpha = 0.84f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp
                )
                Text(
                    if (runtime.isScanning) "Active" else "Rescan",
                    color = LinkColors.AccentSoft,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onStartScan() }
                )
            }

            if (runtime.discoveredWatches.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .smokyGlass(RoundedCornerShape(22.dp))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (runtime.isScanning) "Looking for AsteroidOS watches..." else "Tap Scan to find your AsteroidOS watch",
                        color = LinkColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            } else {
                runtime.discoveredWatches.forEach { watch ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .smokyGlass(RoundedCornerShape(22.dp))
                            .clickable {
                                if (!notifGranted || !batteryIgnored) {
                                    pendingWatch = watch
                                } else {
                                    onSelectWatch(watch)
                                }
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        WatchAssetImage(watch.modelSlug, Modifier.size(width = 54.dp, height = 64.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(watch.name, color = LinkColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("Model: ${watch.modelSlug} • ${watch.mac}", color = LinkColors.TextSecondary, fontSize = 11.sp)
                            Text("Tap to pair & connect", color = LinkColors.AccentSoft, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        Icon(LucideIcons.ChevronRight, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(CircleShape)
                .background(LinkColors.EmberGradient)
                .clickable(onClick = onStartScan),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (runtime.isScanning) "Scanning..." else "Scan for AsteroidOS Watch",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun PermissionCheckRow(
    label: String,
    granted: Boolean,
    onFix: () -> Unit,
    helpUrl: String? = null
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !granted, onClick = onFix),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(label, color = Color.White.copy(alpha = 0.88f), fontSize = 13.sp)
            if (helpUrl != null && !granted) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(LinkColors.AccentIndigo.copy(alpha = 0.18f))
                        .border(1.dp, LinkColors.AccentSoft.copy(alpha = 0.40f), CircleShape)
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(helpUrl)))
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("? Help ↗", color = LinkColors.AccentText, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (granted) {
            Icon(LucideIcons.Check, "Granted", tint = LinkColors.Emerald, modifier = Modifier.size(18.dp))
        } else {
            Text("Grant", color = LinkColors.AccentSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun HomeScreen(
    settings: LinkSettingsState,
    runtime: LinkRuntimeState,
    onSyncOrReconnect: () -> Unit,
    onNavigate: (LinkScreen) -> Unit
) {
    val statusColor = when (runtime.status) {
        ConnectionStatus.CONNECTED -> LinkColors.Emerald
        ConnectionStatus.CONNECTING, ConnectionStatus.SCANNING -> LinkColors.AccentSoft
        ConnectionStatus.DISCONNECTED -> Color(0xFFFBBF24)
    }

    val lastSyncLabel = remember(runtime.lastSyncMillis, runtime.negotiatedMtu, runtime.status) {
        if (runtime.status != ConnectionStatus.CONNECTED) {
            "Tap to reconnect directly"
        } else if (runtime.lastSyncMillis == 0L) {
            "Connected • BLE MTU ${runtime.negotiatedMtu}"
        } else {
            val fmt = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(runtime.lastSyncMillis))
            "Synced $fmt • BLE MTU ${runtime.negotiatedMtu}"
        }
    }

    // Live clock for inside the hero watch dial
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(15_000L)
        }
    }
    val clockHour = remember(nowMillis) { SimpleDateFormat("HH", Locale.getDefault()).format(Date(nowMillis)) }
    val clockMin = remember(nowMillis) { SimpleDateFormat("mm", Locale.getDefault()).format(Date(nowMillis)) }
    val clockDate = remember(nowMillis) { SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(nowMillis)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Brand Row: AsteroidOS Diamond + AsteroidSync+ | Monochrome Vector Battery
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AsteroidLogoImage(Modifier.size(26.dp))
                AsteroidBrandWordmark(fontSize = 17.sp)
            }
            BatteryVectorBadge(runtime.watchBattery)
        }

        // Responsive Hero Watch Render with proportional Live Clock + breathing room
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .sizeIn(maxWidth = 220.dp, maxHeight = 220.dp)
                    .aspectRatio(1f),
                contentAlignment = Alignment.Center
            ) {
                WatchAssetImage(
                    modelSlug = settings.watchModel,
                    modifier = Modifier.fillMaxSize()
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(clockHour, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Light, lineHeight = 36.sp)
                    Text(clockMin, color = LinkColors.AccentSoft, fontSize = 36.sp, fontWeight = FontWeight.Light, lineHeight = 36.sp)
                    Spacer(Modifier.height(3.dp))
                    Text(clockDate, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = settings.watchName,
                color = LinkColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                Text(runtime.statusDetail, color = statusColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(6.dp))
        }

        // Glanceable 2-Pill Live Status Strip (zero duplicate buttons)
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatusMiniPill(
                label = "BLE BRIDGE",
                value = if (runtime.bridgeSupported) "Active" else "Stock Mode",
                valueColor = if (runtime.bridgeSupported) LinkColors.Emerald else LinkColors.TextMuted,
                modifier = Modifier.weight(1f)
            )
            StatusMiniPill(
                label = "PROXY TODAY",
                value = "${runtime.proxyRequestsToday} req",
                valueColor = LinkColors.AccentText,
                modifier = Modifier.weight(1f)
            )
        }

        // Last Sync / Direct Reconnect Pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .smokyGlass(CircleShape)
                .clickable(onClick = onSyncOrReconnect)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(LinkColors.AccentIndigo.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(LucideIcons.RefreshCw, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(16.dp))
                }
                Column {
                    Text(
                        if (runtime.status == ConnectionStatus.CONNECTED) "Last sync" else "Reconnect watch",
                        color = LinkColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(lastSyncLabel, color = LinkColors.TextSecondary, fontSize = 11.sp)
                }
            }
            Icon(LucideIcons.ChevronRight, null, tint = Color.White.copy(alpha = 0.35f), modifier = Modifier.size(18.dp))
        }

        Spacer(Modifier.height(8.dp))

        // Watch Store Pill (Install, update & remove watch apps, watchfaces & plugins)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.linearGradient(
                        listOf(LinkColors.AccentIndigo.copy(alpha = 0.20f), Color(0xFF181314).copy(alpha = 0.84f))
                    )
                )
                .border(1.dp, LinkColors.AccentSoft.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .clickable { onNavigate(LinkScreen.STORE) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(LinkColors.AccentIndigo.copy(alpha = 0.24f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(LucideIcons.ShoppingBag, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(16.dp))
                }
                Column {
                    Text(
                        "Watch Store",
                        color = LinkColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("Apps, watchfaces & plugins", color = LinkColors.TextSecondary, fontSize = 11.sp)
                }
            }
            Icon(LucideIcons.ChevronRight, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(18.dp))
        }

        Spacer(Modifier.height(10.dp))

        // 2x2 Distinct Feature Grid (fits cleanly on one page with zero scrolling)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeFeatureCard(
                    title = "Notifications",
                    subtitle = "Alerts & replies",
                    icon = LucideIcons.Bell,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(LinkScreen.NOTIFS) }
                )
                HomeFeatureCard(
                    title = "BLE Bridge",
                    subtitle = "Phone sync & proxy",
                    icon = LucideIcons.Radio,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(LinkScreen.BRIDGE) }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeFeatureCard(
                    title = "Watch Tools",
                    subtitle = "Find, capture, DND",
                    icon = LucideIcons.Smartphone,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(LinkScreen.TOOLS) }
                )
                HomeFeatureCard(
                    title = "Settings",
                    subtitle = "Name, sync, info",
                    icon = LucideIcons.Settings,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(LinkScreen.SETTINGS) }
                )
            }
        }
    }
}

@Composable
private fun StatusMiniPill(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .smokyGlass(RoundedCornerShape(16.dp))
            .padding(vertical = 8.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = LinkColors.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun HomeFeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .smokyGlass(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(LinkColors.AccentIndigo.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, color = LinkColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Icon(LucideIcons.ChevronRight, null, tint = Color.White.copy(alpha = 0.3f), modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = LinkColors.TextSecondary, fontSize = 11.sp)
    }
}

@Composable
fun NotificationsScreen(
    settings: LinkSettingsState,
    history: List<NotificationHistoryItem>,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val prefs = AsteroidLinkApp.instance.prefs
    var menuExpanded by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var filterQuery by remember { mutableStateOf("") }
    var pendingBulkMode by remember { mutableStateOf<String?>(null) }

    val installedApps = remember {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(mainIntent, 0)
            .mapNotNull { it.activityInfo?.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
    }

    val filteredApps = remember(installedApps, filterQuery) {
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) installedApps else installedApps.filter { it.second.lowercase().contains(q) }
    }

    if (pendingBulkMode != null) {
        val mode = pendingBulkMode!!
        val label = when (mode) {
            "full" -> "Full"
            "private" -> "Private"
            else -> "Off"
        }
        AlertDialog(
            onDismissRequest = { pendingBulkMode = null },
            containerColor = Color(0xFF151315),
            titleContentColor = Color.White,
            textContentColor = LinkColors.TextSecondary,
            title = { Text("Set all apps to $label?", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "This will replace any custom per-app notification settings you've configured.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        prefs.setAllPackagesToMode(installedApps.map { it.first }, mode)
                        pendingBulkMode = null
                        LinkRepository.showToast("All apps set to $label")
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo)
                ) {
                    Text("Apply to All", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBulkMode = null }) {
                    Text("Cancel", color = LinkColors.TextSecondary, fontSize = 12.sp)
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        ScreenTopBar(
            title = if (showHistory) "Notification History" else "Notifications",
            onBack = { if (showHistory) showHistory = false else onBack() },
            trailing = {
                if (!showHistory) {
                    Box {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { menuExpanded = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(LucideIcons.MoreVertical, "More", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = Color(0xFF181B2C)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Notification History", color = Color.White, fontSize = 13.sp) },
                                leadingIcon = { Icon(LucideIcons.Clock, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    showHistory = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Send Test Alert", color = Color.White, fontSize = 13.sp) },
                                leadingIcon = { Icon(LucideIcons.Send, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    LinkForegroundService.sendNotification(
                                        context = context,
                                        id = 123456,
                                        packageName = context.packageName,
                                        appName = "AsteroidSync+",
                                        summary = "Test Alert",
                                        body = "Notifications are working cleanly over BLE.",
                                        vibration = "normal"
                                    )
                                    LinkRepository.showToast("Test notification sent to watch")
                                }
                            )
                        }
                    }
                }
            }
        )

        if (showHistory) {
            if (history.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No recent notifications forwarded yet.", color = LinkColors.TextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(history) { item ->
                        val ts = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.timestamp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(LinkColors.CardSurface)
                                .border(1.dp, LinkColors.CardBorder, RoundedCornerShape(16.dp))
                                .padding(14.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.appName, color = LinkColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(ts, color = LinkColors.TextMuted, fontSize = 11.sp)
                            }
                            if (item.summary.isNotBlank()) {
                                Text(item.summary, color = LinkColors.AccentText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (item.body.isNotBlank()) {
                                Text(item.body, color = LinkColors.TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { prefs.clearHistory(); LinkRepository.showToast("History cleared") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f))
                ) {
                    Text("Clear History", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    ToggleRow(
                        title = "Mute all notifications",
                        subtitle = "Pause all watch alerts without changing app settings",
                        checked = settings.muteAllNotifications,
                        onCheckedChange = { v -> prefs.update { it.copy(muteAllNotifications = v) } }
                    )
                }
                item {
                    ToggleRow(
                        title = "Mute when phone unlocked",
                        subtitle = "Skip wrist buzz while using phone",
                        checked = settings.muteWhenPhoneUnlocked,
                        onCheckedChange = { v -> prefs.update { it.copy(muteWhenPhoneUnlocked = v) } }
                    )
                }
                item {
                    ToggleRow(
                        title = "Quick Replies",
                        subtitle = "Reply to WhatsApp & SMS from watch",
                        checked = settings.quickReplies,
                        onCheckedChange = { v -> prefs.update { it.copy(quickReplies = v) } }
                    )
                }
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                "ALLOWED APPS",
                                color = Color.White.copy(alpha = 0.84f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                "Tap an app to cycle: Full • Private • Off",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 11.sp
                            )
                        }

                        // Filter / Search Box
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .smokyGlass(RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(LucideIcons.Search, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(16.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (filterQuery.isEmpty()) {
                                    Text("Filter apps...", color = LinkColors.TextMuted, fontSize = 13.sp)
                                }
                                BasicTextField(
                                    value = filterQuery,
                                    onValueChange = { filterQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                    cursorBrush = SolidColor(LinkColors.AccentSoft),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (filterQuery.isNotEmpty()) {
                                Text(
                                    "✕",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 13.sp,
                                    modifier = Modifier.clickable { filterQuery = "" }.padding(horizontal = 4.dp)
                                )
                            }
                        }

                        // Bulk All Full / All Private / All Off pills
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BulkModePill("All Full", LinkColors.AccentSoft, Modifier.weight(1f)) { pendingBulkMode = "full" }
                            BulkModePill("All Private", Color(0xFFFBBF24), Modifier.weight(1f)) { pendingBulkMode = "private" }
                            BulkModePill("All Off", Color.White.copy(alpha = 0.72f), Modifier.weight(1f)) { pendingBulkMode = "off" }
                        }
                    }
                }
                items(filteredApps, key = { it.first }) { (pkg, label) ->
                    val allowed = prefs.isPackageAllowed(pkg)
                    val isPrivate = prefs.isPackagePrivate(pkg)
                    val modeText = when {
                        !allowed -> "Off"
                        isPrivate -> "Private"
                        else -> "Full"
                    }
                    val modeColor = when {
                        !allowed -> LinkColors.TextMuted
                        isPrivate -> Color(0xFFFBBF24)
                        else -> LinkColors.AccentSoft
                    }
                    val subText = when {
                        !allowed -> "Muted"
                        isPrivate -> "Privacy mode • hides preview"
                        else -> "Full preview"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .smokyGlass(RoundedCornerShape(16.dp))
                            .clickable { prefs.cyclePackageMode(pkg) }
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(label, color = LinkColors.TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(subText, color = if (allowed && isPrivate) Color(0xFFFBBF24) else LinkColors.TextMuted, fontSize = 10.sp)
                        }
                        Text(modeText, color = modeColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun BridgeScreen(
    settings: LinkSettingsState,
    runtime: LinkRuntimeState,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val prefs = AsteroidLinkApp.instance.prefs

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ScreenTopBar("BLE Bridge", onBack)

            // Automatically shown when asteroid-linkd is not detected on the watch
            if (!runtime.bridgeSupported) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .smokyGlass(RoundedCornerShape(18.dp))
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(WATCH_HELPER_GUIDE_URL)))
                            }
                        }
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFBBF24)))
                            Text(
                                "Watch Helper Not Installed",
                                color = LinkColors.AccentText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Icon(LucideIcons.ChevronRight, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        "Install asteroid-linkd on your watch to unlock BLE HTTP Proxy, Phone Status Sync & Wrist Controls.",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    Text(
                        "Tap for install instructions →",
                        color = LinkColors.AccentSoft,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // De-facto top option: Phone Status Sync
            ToggleRow(
                title = "Phone Status Sync",
                subtitle = "Share phone battery % & link status with watch",
                checked = settings.phoneStatusSync,
                onCheckedChange = { v -> prefs.update { it.copy(phoneStatusSync = v) } }
            )

            // Master HTTP Data Proxy switch (matches exact smoky-glass card style)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .smokyGlass(RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("HTTP Data Proxy", color = LinkColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Allow watch apps to fetch web data over phone's internet",
                            color = LinkColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.httpProxyEnabled,
                        onCheckedChange = { v -> prefs.update { it.copy(httpProxyEnabled = v) } },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = LinkColors.AccentIndigo,
                            uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                            uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Text(
                    "Watch apps decide what to request (e.g. scores, weather, artwork) — watch Wi-Fi can stay off all day.",
                    color = LinkColors.TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            // Fast Burst BLE Transfer Speed toggle
            ToggleRow(
                title = "Fast Burst Mode",
                subtitle = "Boost BLE speed during active transfers, drop to balanced when idle",
                checked = settings.fastBurstMode,
                onCheckedChange = { v -> prefs.update { it.copy(fastBurstMode = v) } }
            )
        }

        // Read-only Bridge Telemetry Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .smokyGlass(RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TelemetryRow(
                "Watch Helper",
                if (runtime.bridgeSupported) "asteroid-linkd active" else "Not detected on watch",
                if (runtime.bridgeSupported) LinkColors.Emerald else LinkColors.TextMuted
            )
            TelemetryRow("BLE Throughput", "MTU ${runtime.negotiatedMtu}", Color.White.copy(alpha = 0.85f), mono = true)
            val kb = runtime.proxyBytesToday / 1024
            TelemetryRow("Proxied Today", "${runtime.proxyRequestsToday} requests ($kb KB)", Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String, valueColor: Color, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = LinkColors.TextMuted, fontSize = 12.sp)
        Text(
            value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default
        )
    }
}

@Composable
fun WatchToolsScreen(
    settings: LinkSettingsState,
    runtime: LinkRuntimeState,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val prefs = AsteroidLinkApp.instance.prefs

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ScreenTopBar("Watch Tools", onBack)

        ActionRow(
            title = "Find My Watch",
            subtitle = "Vibrate & wake screen",
            icon = LucideIcons.Search,
            onClick = { LinkForegroundService.startAction(context, LinkForegroundService.ACTION_FIND_WATCH) }
        )

        ActionRow(
            title = "Take Watch Screenshot",
            subtitle = if (runtime.screenshotDownloading) "Downloading ${(runtime.screenshotProgress * 100).toInt()}%..." else "Transfer over BLE to Gallery",
            icon = LucideIcons.Camera,
            onClick = { LinkForegroundService.startAction(context, LinkForegroundService.ACTION_SCREENSHOT) }
        )

        if (runtime.screenshotDownloading) {
            LinearProgressIndicator(
                progress = { runtime.screenshotProgress },
                modifier = Modifier.fillMaxWidth().clip(CircleShape),
                color = LinkColors.AccentIndigo,
                trackColor = Color.White.copy(alpha = 0.1f)
            )
        }

        SectionLabel("Watch → Phone Controls")

        ToggleRow(
            title = "Find My Phone",
            subtitle = "Allow watch to ring phone on silent",
            checked = settings.findMyPhoneEnabled,
            onCheckedChange = { v -> prefs.update { it.copy(findMyPhoneEnabled = v) } }
        )

        ToggleRow(
            title = "Two-Way DND Sync",
            subtitle = "Toggle phone Silent / DND from wrist",
            checked = settings.twoWayDndSync,
            onCheckedChange = { v -> prefs.update { it.copy(twoWayDndSync = v) } }
        )
    }
}

@Composable
fun SettingsScreen(
    settings: LinkSettingsState,
    runtime: LinkRuntimeState,
    btGranted: Boolean,
    notifGranted: Boolean,
    batteryIgnored: Boolean,
    dndGranted: Boolean,
    onRequestBt: () -> Unit,
    onOpenNotifAccess: () -> Unit,
    onRequestBattery: () -> Unit,
    onOpenDndAccess: () -> Unit,
    onBack: () -> Unit,
    onDisconnectAndUnpair: () -> Unit
) {
    val context = LocalContext.current
    val prefs = AsteroidLinkApp.instance.prefs
    var nameInput by remember(settings.watchName) { mutableStateOf(settings.watchName) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }

    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            containerColor = Color(0xFF141622),
            titleContentColor = Color.White,
            textContentColor = LinkColors.TextSecondary,
            title = { Text("Disconnect Watch?", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Are you sure you want to disconnect ${settings.watchName}? You'll need to select your watch again to reconnect.",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectConfirm = false
                        onDisconnectAndUnpair()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Disconnect", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectConfirm = false }) {
                    Text("Cancel", color = LinkColors.TextSecondary, fontSize = 12.sp)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ScreenTopBar("Settings", onBack)

        // Watch Name Rename Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .smokyGlass(RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("WATCH NAME", color = Color.White.copy(alpha = 0.84f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    BasicTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                        cursorBrush = SolidColor(LinkColors.AccentSoft),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = {
                        val cleaned = nameInput.trim().ifEmpty { "Asteroid Watch" }
                        prefs.update { it.copy(watchName = cleaned) }
                        LinkForegroundService.startAction(context, LinkForegroundService.ACTION_RENAME_WATCH) {
                            putExtra("name", cleaned)
                        }
                        LinkRepository.showToast("Saved watch name: $cleaned")
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text("Save", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Text("Updates display name in AsteroidSync+", color = LinkColors.TextMuted, fontSize = 11.sp)
        }

        SectionLabel("Sync & Behaviour")

        ToggleRow(
            title = "Auto Time Sync",
            subtitle = "Sync clock on connect & timezone",
            checked = settings.autoTimeSync,
            onCheckedChange = { v -> prefs.update { it.copy(autoTimeSync = v) } }
        )

        ToggleRow(
            title = "Incoming Call Alerts",
            subtitle = "Show caller ID on watch",
            checked = settings.incomingCallAlerts,
            onCheckedChange = { v -> prefs.update { it.copy(incomingCallAlerts = v) } }
        )

        ToggleRow(
            title = "Silence Phone on Connect",
            subtitle = "Mute phone ringer while watch worn",
            checked = settings.silencePhoneOnConnect,
            onCheckedChange = { v -> prefs.update { it.copy(silencePhoneOnConnect = v) } }
        )

        ActionRow(
            title = "BLE Weather Sync",
            subtitle = "${if (settings.weatherAutoLocation) "Auto GPS" else settings.weatherCity} • ${if (settings.weatherCelsius) "Celsius" else "Fahrenheit"} • Open-Meteo",
            onClick = {
                prefs.update { it.copy(weatherCelsius = !it.weatherCelsius) }
                LinkForegroundService.startAction(context, LinkForegroundService.ACTION_SYNC_WEATHER)
                LinkRepository.showToast("Synced weather over BLE")
            }
        )

        SectionLabel("Permissions")

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .smokyGlass(RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PermissionCheckRow("Nearby Devices (BLE)", btGranted, onRequestBt)
            PermissionCheckRow(
                label = "Notification Access",
                granted = notifGranted,
                onFix = onOpenNotifAccess,
                helpUrl = "https://github.com/KeyDouCom/AsteroidSyncPlus/blob/main/docs/help/NOTIFICATION_ACCESS_GUIDE.md"
            )
            PermissionCheckRow("Background Battery", batteryIgnored, onRequestBattery)
            PermissionCheckRow("Do Not Disturb Access", dndGranted, onOpenDndAccess)
        }

        SectionLabel("Connection & Device")

        ToggleRow(
            title = "Auto-Reconnect on Boot",
            subtitle = "Keep BLE link alive in background",
            checked = settings.autoReconnectOnBoot,
            onCheckedChange = { v -> prefs.update { it.copy(autoReconnectOnBoot = v) } }
        )

        ActionRow(
            title = "Watch Helper (asteroid-linkd)",
            subtitle = if (runtime.bridgeSupported) "Installed & active over BLE" else "Not installed • Tap for instructions",
            subtitleColor = if (runtime.bridgeSupported) LinkColors.Emerald else Color(0xFFFBBF24),
            onClick = {
                if (runtime.bridgeSupported) {
                    LinkRepository.showToast("asteroid-linkd is active over BLE")
                } else {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(WATCH_HELPER_GUIDE_URL)))
                    }
                }
            }
        )

        ActionRow(
            title = "About AsteroidSync+",
            subtitle = "v1.5.0 • ${settings.watchModel} • MTU ${runtime.negotiatedMtu}",
            onClick = {
                LinkRepository.showToast("${settings.watchModel} • AsteroidSync+ v1.5.0")
            }
        )

        Spacer(Modifier.height(8.dp))

        // Disconnect Watch Button (with Yes/No confirmation)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(LinkColors.DangerBg)
                .border(1.dp, LinkColors.DangerBorder, RoundedCornerShape(18.dp))
                .clickable { showDisconnectConfirm = true }
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(LucideIcons.Power, null, tint = LinkColors.DangerText, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Disconnect Watch", color = LinkColors.DangerText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun BulkModePill(
    label: String,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .smokyGlass(CircleShape)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = textColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun RemotePhoneInputSheet(
    request: PendingPhoneInput,
    onDraftChange: (String) -> Unit,
    onCancel: () -> Unit,
    onSend: (String) -> Unit
) {
    val context = LocalContext.current
    var masked by remember(request.id) { mutableStateOf(request.secret) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .smokyGlass(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f))
                    .align(Alignment.CenterHorizontally)
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        request.app.uppercase(),
                        color = LinkColors.AccentSoft,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    if (request.secret) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x26F59E0B))
                                .border(1.dp, Color(0x4DFB923C), CircleShape)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text("Secret • Not Saved", color = LinkColors.AccentText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text(request.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (request.hint.isNotBlank()) {
                    Text(request.hint, color = LinkColors.TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                }
                if (request.hintUrl.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x2EEA580C))
                            .border(1.dp, Color(0x66FB923C), CircleShape)
                            .clickable {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(request.hintUrl)))
                                }
                                LinkRepository.showToast("Input sheet stays open while you copy")
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "${request.hintLinkLabel} ↗",
                            color = LinkColors.AccentText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Text Input + Show/Hide + Paste
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (request.draft.isEmpty()) {
                            Text("Paste or type here...", color = LinkColors.TextMuted, fontSize = 13.sp)
                        }
                        BasicTextField(
                            value = request.draft,
                            onValueChange = onDraftChange,
                            singleLine = true,
                            visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
                            textStyle = TextStyle(color = Color.White, fontSize = 13.sp, fontFamily = FontFamily.Monospace),
                            cursorBrush = SolidColor(LinkColors.AccentSoft),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    // Always show Eye/EyeOff toggle: secret=true starts hidden, secret=false starts visible
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { masked = !masked },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (masked) LucideIcons.Eye else LucideIcons.EyeOff,
                            contentDescription = if (masked) "Show input" else "Hide input",
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .smokyGlass(CircleShape)
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                if (text.isNotEmpty()) {
                                    onDraftChange(text)
                                    LinkRepository.showToast("Pasted from clipboard")
                                } else {
                                    LinkRepository.showToast("Clipboard is empty")
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text("Paste from Clipboard", color = LinkColors.AccentText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text("Autofill supported", color = LinkColors.TextMuted, fontSize = 10.sp)
                }
            }

            // Cancel / Send to Watch
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .smokyGlass(CircleShape)
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(LinkColors.EmberGradient)
                        .clickable {
                            val v = request.draft.trim()
                            if (v.isEmpty()) {
                                LinkRepository.showToast("Paste or type a value first")
                            } else {
                                onSend(v)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Send to Watch", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
