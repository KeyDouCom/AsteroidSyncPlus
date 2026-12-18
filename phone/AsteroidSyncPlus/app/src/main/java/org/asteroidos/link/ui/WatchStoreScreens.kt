package org.asteroidos.link.ui

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import org.asteroidos.link.AsteroidLinkApp
import org.asteroidos.link.ble.LinkRepository
import org.asteroidos.link.data.LinkSettingsState
import org.asteroidos.link.store.StoreItem
import org.asteroidos.link.store.UsbAdbTransport
import org.asteroidos.link.store.WatchStoreManager
import org.asteroidos.link.store.WatchStoreUiState

private const val ACTION_USB_PERMISSION = "org.asteroidos.link.USB_PERMISSION"

private enum class StoreSection { CONNECT, INSTALLED, WATCHFACES, APPS, PLUGINS }

private data class CategoryDef(val key: String, val label: String, val icon: ImageVector)

// Alphabetical Watchface Categories (9)
private val WATCHFACE_CATEGORIES = listOf(
    CategoryDef("analog", "Analog", LucideIcons.Clock),
    CategoryDef("artistic", "Artistic", LucideIcons.Image),
    CategoryDef("pop_culture", "Character & Pop Culture", LucideIcons.Star),
    CategoryDef("digital", "Digital", LucideIcons.Cpu),
    CategoryDef("hybrid", "Hybrid", LucideIcons.Layers),
    CategoryDef("luxury", "Luxury-Inspired", LucideIcons.Gem),
    CategoryDef("retro", "Retro", LucideIcons.Monitor),
    CategoryDef("seasonal", "Seasonal", LucideIcons.Snowflake),
    CategoryDef("sports", "Sports", LucideIcons.Activity)
)

// Alphabetical App Categories (5)
private val APP_CATEGORIES = listOf(
    CategoryDef("daily", "Daily", LucideIcons.Sun),
    CategoryDef("games", "Games", LucideIcons.Gamepad),
    CategoryDef("health", "Health & Fitness", LucideIcons.Activity),
    CategoryDef("remotes", "Remotes", LucideIcons.Smartphone),
    CategoryDef("tools", "Tools & Utilities", LucideIcons.Wrench)
)

// Alphabetical Plugin Categories (4)
private val PLUGIN_CATEGORIES = listOf(
    CategoryDef("drawers", "App Drawers", LucideIcons.Grid),
    CategoryDef("helpers", "Core Helpers", LucideIcons.Plug),
    CategoryDef("modules", "System Modules", LucideIcons.Cpu),
    CategoryDef("themes", "Wallpapers & UI", LucideIcons.Image)
)

@Composable
fun WatchStoreHostScreen(
    settings: LinkSettingsState,
    onExitToHome: () -> Unit
) {
    val context = LocalContext.current
    val storeState by WatchStoreManager.state.collectAsStateWithLifecycle()

    // null = Watch Store Hub (Connect pill + 2x2 Installed/Watchfaces/Apps/Plugins)
    var activeSection by remember { mutableStateOf<StoreSection?>(null) }
    var subCategory by remember { mutableStateOf<String?>(null) }
    var selectedItemId by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var wifiIp by remember(settings.storeLastWifiIp) { mutableStateOf(settings.storeLastWifiIp) }
    var wifiPass by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf("all") }
    var confirmRemoveItem by remember { mutableStateOf<StoreItem?>(null) }

    fun requestUsbConnect(silentIfNone: Boolean = false) {
        val found = UsbAdbTransport.findAdbDevice(context)
        if (found == null) {
            if (!silentIfNone) {
                LinkRepository.showToast("No watch found in ADB Mode — check Settings → USB → ADB Mode")
            }
            return
        }
        val (device, _) = found
        val mgr = context.getSystemService(Context.USB_SERVICE) as UsbManager
        if (mgr.hasPermission(device)) {
            WatchStoreManager.connectUsb(context, device)
        } else {
            val piFlags = if (Build.VERSION.SDK_INT >= 31) {
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pi = PendingIntent.getBroadcast(
                context,
                0,
                Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
                piFlags
            )
            mgr.requestPermission(device, pi)
        }
    }

    LaunchedEffect(Unit) {
        WatchStoreManager.ensureCatalogLoaded(context, forceRefresh = false)
        if (!storeState.connected && !storeState.connecting) {
            requestUsbConnect(silentIfNone = true)
        }
    }

    DisposableEffect(context) {
        val permReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != ACTION_USB_PERMISSION) return
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                val device: UsbDevice? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                if (granted && device != null) {
                    WatchStoreManager.connectUsb(context, device)
                } else {
                    LinkRepository.showToast("USB permission denied")
                }
            }
        }
        val usbHotplugReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                        if (!WatchStoreManager.state.value.connected) {
                            requestUsbConnect(silentIfNone = true)
                        }
                    }
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                        WatchStoreManager.onUsbDetached()
                    }
                }
            }
        }
        ContextCompat.registerReceiver(context, permReceiver, IntentFilter(ACTION_USB_PERMISSION), ContextCompat.RECEIVER_NOT_EXPORTED)
        val hotplugFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, usbHotplugReceiver, hotplugFilter, ContextCompat.RECEIVER_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(permReceiver) }
            runCatching { context.unregisterReceiver(usbHotplugReceiver) }
        }
    }

    // Exact step-by-step Android system Back behavior
    BackHandler(enabled = true) {
        when {
            confirmRemoveItem != null -> confirmRemoveItem = null
            selectedItemId != null -> selectedItemId = null
            showSettings -> showSettings = false
            searchQuery.isNotBlank() -> searchQuery = ""
            subCategory != null -> subCategory = null
            activeSection != null -> activeSection = null
            else -> onExitToHome()
        }
    }

    val selectedItem = selectedItemId?.let { id -> storeState.items.find { it.id == id } }

    when {
        showSettings -> StoreSettingsView(
            settings = settings,
            storeState = storeState,
            onBack = { showSettings = false },
            onRefreshNow = { WatchStoreManager.ensureCatalogLoaded(context, forceRefresh = true) },
            onRestoreBackup = {
                showSettings = false
                if (!storeState.connected) {
                    activeSection = StoreSection.CONNECT
                    subCategory = null
                    LinkRepository.showToast("Connect your watch first to restore")
                } else {
                    WatchStoreManager.restoreBackup()
                }
            },
            onClearCache = { WatchStoreManager.clearCache(context) }
        )

        selectedItem != null -> StoreItemDetailView(
            item = selectedItem,
            storeState = storeState,
            onBack = { selectedItemId = null },
            onGoToConnect = {
                selectedItemId = null
                activeSection = StoreSection.CONNECT
                subCategory = null
            },
            onInstall = { WatchStoreManager.installItem(selectedItem) },
            onAskRemove = { confirmRemoveItem = selectedItem }
        )

        else -> Column(modifier = Modifier.fillMaxSize()) {
            val headerTitle = when {
                searchQuery.isNotBlank() -> "Search Store"
                activeSection == null -> "Watch Store"
                activeSection == StoreSection.CONNECT -> "Connect Watch"
                activeSection == StoreSection.INSTALLED -> "Installed"
                activeSection == StoreSection.WATCHFACES -> "Watchfaces"
                activeSection == StoreSection.APPS -> "Apps"
                activeSection == StoreSection.PLUGINS -> "Plugins"
                else -> "Watch Store"
            }

            // Top bar: left ‹ jumps straight to Home; right has non-clickable status pill + ⚙ Store Settings
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onExitToHome),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LucideIcons.ChevronLeft, "Back to Home", tint = LinkColors.TextPrimary, modifier = Modifier.size(20.dp))
                    }
                    Text(headerTitle, color = LinkColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConnectionStatusBadge(storeState)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .smokyGlass(CircleShape)
                            .clickable { showSettings = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LucideIcons.Settings, "Store Settings", tint = LinkColors.TextPrimary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Top Search Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 10.dp)
                    .smokyGlass(RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(LucideIcons.Search, null, tint = LinkColors.TextMuted, modifier = Modifier.size(15.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text("Search watchfaces, apps & plugins...", color = LinkColors.TextMuted, fontSize = 12.5.sp)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                        cursorBrush = SolidColor(LinkColors.AccentSoft),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Text(
                        "✕",
                        color = LinkColors.TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { searchQuery = "" }
                            .padding(horizontal = 4.dp)
                    )
                }
            }

            // Main Scrollable Content
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (storeState.loadingCatalog) {
                    Row(
                        modifier = Modifier.fillMaxWidth().smokyGlass(RoundedCornerShape(14.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = LinkColors.AccentSoft)
                        Text("Refreshing catalog from GitHub...", color = LinkColors.TextSecondary, fontSize = 12.sp)
                    }
                }

                if (searchQuery.isNotBlank()) {
                    if (!storeState.connected) {
                        ConnectWatchRibbon("Connect watch to install or view installed") {
                            searchQuery = ""
                            activeSection = StoreSection.CONNECT
                            subCategory = null
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val filters = listOf(
                            "all" to "All",
                            "watchface" to "Watchfaces",
                            "app" to "Apps",
                            "plugin" to "Plugins",
                            "installed" to "Installed"
                        )
                        items(filters) { (key, lbl) ->
                            val sel = searchFilter == key
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (sel) LinkColors.AccentIndigo.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, if (sel) LinkColors.AccentSoft.copy(alpha = 0.45f) else Color.Transparent, CircleShape)
                                    .clickable { searchFilter = key }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    lbl,
                                    color = if (sel) LinkColors.AccentText else LinkColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (searchFilter == "installed" && !storeState.connected) {
                        ConnectToViewInstalledCard {
                            searchQuery = ""
                            activeSection = StoreSection.CONNECT
                            subCategory = null
                        }
                    } else {
                        val q = searchQuery.trim().lowercase()
                        val matches = storeState.items.filter { item ->
                            val typeOk = when (searchFilter) {
                                "installed" -> item.id in storeState.installedVersions
                                "watchface", "app", "plugin" -> item.type == searchFilter
                                else -> true
                            }
                            typeOk && (
                                item.name.lowercase().contains(q) ||
                                    item.description.lowercase().contains(q) ||
                                    item.author.lowercase().contains(q) ||
                                    item.id.lowercase().contains(q) ||
                                    item.category.lowercase().contains(q)
                                )
                        }
                        if (matches.isEmpty()) {
                            EmptyStoreCard("No matches for \"$searchQuery\"")
                        } else {
                            matches.forEach { item ->
                                StoreItemListCard(
                                    item = item,
                                    connected = storeState.connected,
                                    installedVersion = storeState.installedVersions[item.id],
                                    onClick = { selectedItemId = item.id }
                                )
                            }
                        }
                    }
                } else {
                    when (activeSection) {
                        // WATCH STORE HUB: 1 Long Connect Pill on top + Home-style 2x2 Grid
                        null -> {
                            val wfCount = storeState.items.count { it.type == "watchface" }
                            val appCount = storeState.items.count { it.type == "app" }
                            val plugCount = storeState.items.count { it.type == "plugin" }
                            val instCount = storeState.installedVersions.size

                            // Top Long Glass Pill: Connect Watch
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(
                                        Brush.linearGradient(
                                            if (storeState.connected) {
                                                listOf(LinkColors.Emerald.copy(alpha = 0.16f), Color(0xFF181314).copy(alpha = 0.86f))
                                            } else {
                                                listOf(LinkColors.AccentIndigo.copy(alpha = 0.20f), Color(0xFF181314).copy(alpha = 0.86f))
                                            }
                                        )
                                    )
                                    .border(
                                        1.dp,
                                        if (storeState.connected) LinkColors.Emerald.copy(alpha = 0.38f) else LinkColors.AccentSoft.copy(alpha = 0.36f),
                                        RoundedCornerShape(20.dp)
                                    )
                                    .clickable {
                                        activeSection = StoreSection.CONNECT
                                        subCategory = null
                                    }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(13.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (storeState.connected) LinkColors.Emerald.copy(alpha = 0.18f)
                                            else LinkColors.AccentIndigo.copy(alpha = 0.22f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        LucideIcons.Usb,
                                        null,
                                        tint = if (storeState.connected) LinkColors.Emerald else LinkColors.AccentSoft,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        if (storeState.connected) "Watch Connected" else "Connect Watch",
                                        color = LinkColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        if (storeState.connected) "${storeState.transportLabel} • ${storeState.watchArch}"
                                        else "USB Cable (ADB) or Wi-Fi (SSH)",
                                        color = if (storeState.connected) LinkColors.Emerald else LinkColors.AccentText,
                                        fontSize = 11.5.sp
                                    )
                                }
                                Icon(LucideIcons.ChevronRight, null, tint = Color.White.copy(alpha = 0.38f), modifier = Modifier.size(18.dp))
                            }

                            // Home-style 2x2 Grid: Installed, Watchfaces, Apps, Plugins
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                StoreHubSquareCard(
                                    title = "Installed",
                                    subtitle = if (storeState.connected) "$instCount on watch" else "Connect watch",
                                    icon = LucideIcons.Check,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        activeSection = StoreSection.INSTALLED
                                        subCategory = null
                                    }
                                )
                                StoreHubSquareCard(
                                    title = "Watchfaces",
                                    subtitle = "$wfCount ${if (wfCount == 1) "watchface" else "watchfaces"}",
                                    icon = LucideIcons.Clock,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        activeSection = StoreSection.WATCHFACES
                                        subCategory = null
                                    }
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                StoreHubSquareCard(
                                    title = "Apps",
                                    subtitle = "$appCount watch ${if (appCount == 1) "app" else "apps"}",
                                    icon = LucideIcons.Layers,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        activeSection = StoreSection.APPS
                                        subCategory = null
                                    }
                                )
                                StoreHubSquareCard(
                                    title = "Plugins",
                                    subtitle = "$plugCount ${if (plugCount == 1) "helper" else "helpers"} & UI",
                                    icon = LucideIcons.Plug,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        activeSection = StoreSection.PLUGINS
                                        subCategory = null
                                    }
                                )
                            }
                        }

                        StoreSection.CONNECT -> {
                            DrillDownBar(backLabel = "Watch Store", title = "Connect", onBack = { activeSection = null })
                            ConnectTabContent(
                                storeState = storeState,
                                settings = settings,
                                wifiIp = wifiIp,
                                onWifiIpChange = { wifiIp = it },
                                wifiPass = wifiPass,
                                onWifiPassChange = { wifiPass = it },
                                onConnectWifi = { WatchStoreManager.connectWifi(wifiIp, wifiPass) },
                                onScanUsb = { requestUsbConnect(silentIfNone = false) },
                                onDisconnect = { WatchStoreManager.disconnect() },
                                onBackToStore = { activeSection = null },
                                onRestoreBackup = { WatchStoreManager.restoreBackup() },
                                onOpenWifiApp = {
                                    val wifiItem = storeState.items.find { it.id == "asteroid-wifi" }
                                    if (wifiItem != null) {
                                        selectedItemId = wifiItem.id
                                    } else {
                                        activeSection = StoreSection.APPS
                                        subCategory = "tools"
                                    }
                                }
                            )
                        }

                        // INSTALLED: 2x2 Grid (All Installed, Watchfaces, Apps, Plugins)
                        StoreSection.INSTALLED -> {
                            if (!storeState.connected) {
                                DrillDownBar(backLabel = "Watch Store", title = "Installed", onBack = { activeSection = null })
                                ConnectToViewInstalledCard {
                                    activeSection = StoreSection.CONNECT
                                    subCategory = null
                                }
                            } else {
                                val instAll = storeState.items.filter { it.id in storeState.installedVersions }
                                if (subCategory == null) {
                                    DrillDownBar(backLabel = "Watch Store", title = "Installed on Watch", onBack = { activeSection = null })
                                    val cAll = instAll.size
                                    val cWf = instAll.count { it.type == "watchface" }
                                    val cApp = instAll.count { it.type == "app" }
                                    val cPlug = instAll.count { it.type == "plugin" }
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        StoreHubSquareCard(
                                            title = "All Installed",
                                            subtitle = "$cAll ${if (cAll == 1) "item" else "items"}",
                                            icon = LucideIcons.Check,
                                            modifier = Modifier.weight(1f),
                                            onClick = { subCategory = "all" }
                                        )
                                        StoreHubSquareCard(
                                            title = "Watchfaces",
                                            subtitle = "$cWf installed",
                                            icon = LucideIcons.Clock,
                                            modifier = Modifier.weight(1f),
                                            onClick = { subCategory = "watchface" }
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        StoreHubSquareCard(
                                            title = "Apps",
                                            subtitle = "$cApp installed",
                                            icon = LucideIcons.Layers,
                                            modifier = Modifier.weight(1f),
                                            onClick = { subCategory = "app" }
                                        )
                                        StoreHubSquareCard(
                                            title = "Plugins",
                                            subtitle = "$cPlug installed",
                                            icon = LucideIcons.Plug,
                                            modifier = Modifier.weight(1f),
                                            onClick = { subCategory = "plugin" }
                                        )
                                    }
                                } else {
                                    val title = when (subCategory) {
                                        "all" -> "All Installed"
                                        "watchface" -> "Installed Watchfaces"
                                        "app" -> "Installed Apps"
                                        else -> "Installed Plugins"
                                    }
                                    DrillDownBar(backLabel = "Installed", title = title, onBack = { subCategory = null })
                                    val list = if (subCategory == "all") instAll else instAll.filter { it.type == subCategory }
                                    if (list.isEmpty()) {
                                        EmptyStoreCard("Nothing installed in $title yet.")
                                    } else {
                                        list.forEach { item ->
                                            StoreItemListCard(
                                                item = item,
                                                connected = true,
                                                installedVersion = storeState.installedVersions[item.id],
                                                onClick = { selectedItemId = item.id }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // WATCHFACES: ALL WATCHFACES + 9 Alphabetical Categories
                        StoreSection.WATCHFACES -> {
                            val allWfs = storeState.items.filter { it.type == "watchface" }
                            if (subCategory == null) {
                                DrillDownBar(backLabel = "Watch Store", title = "Watchfaces", onBack = { activeSection = null })
                                if (!storeState.connected) {
                                    ConnectWatchRibbon("Connect watch to install watchfaces") {
                                        activeSection = StoreSection.CONNECT
                                    }
                                }
                                AllItemsBanner(
                                    title = "ALL WATCHFACES",
                                    subtitle = "Browse all ${allWfs.size} curated watchfaces",
                                    icon = LucideIcons.Clock,
                                    onClick = { subCategory = "all" }
                                )
                                WATCHFACE_CATEGORIES.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { cat ->
                                            val c = allWfs.count { it.hasCategory(cat.key) }
                                            CategoryGridCard(
                                                cat = cat,
                                                countLabel = "$c ${if (c == 1) "face" else "faces"}",
                                                modifier = Modifier.weight(1f),
                                                onClick = { subCategory = cat.key }
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                val title = if (subCategory == "all") "All Watchfaces"
                                else WATCHFACE_CATEGORIES.find { it.key == subCategory }?.label ?: "Watchfaces"
                                DrillDownBar(backLabel = "Categories", title = title, onBack = { subCategory = null })
                                if (!storeState.connected) {
                                    ConnectWatchRibbon("Connect watch to install watchfaces") {
                                        activeSection = StoreSection.CONNECT
                                        subCategory = null
                                    }
                                }
                                val filtered = if (subCategory == "all") allWfs else allWfs.filter { it.hasCategory(subCategory!!) }
                                if (filtered.isEmpty()) {
                                    EmptyStoreCard("No watchfaces in $title yet — community PRs welcome via catalog.json!")
                                } else {
                                    filtered.chunked(2).forEach { pair ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            pair.forEach { wf ->
                                                WatchfaceGridCard(
                                                    item = wf,
                                                    connected = storeState.connected,
                                                    installedVersion = storeState.installedVersions[wf.id],
                                                    modifier = Modifier.weight(1f),
                                                    onClick = { selectedItemId = wf.id }
                                                )
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        // APPS: ALL APPS + 5 Alphabetical Categories
                        StoreSection.APPS -> {
                            val allApps = storeState.items.filter { it.type == "app" }
                            if (subCategory == null) {
                                DrillDownBar(backLabel = "Watch Store", title = "Apps", onBack = { activeSection = null })
                                if (!storeState.connected) {
                                    ConnectWatchRibbon("Connect watch to install apps") {
                                        activeSection = StoreSection.CONNECT
                                    }
                                }
                                AllItemsBanner(
                                    title = "ALL APPS",
                                    subtitle = "Browse all ${allApps.size} curated watch apps",
                                    icon = LucideIcons.Grid,
                                    onClick = { subCategory = "all" }
                                )
                                APP_CATEGORIES.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { cat ->
                                            val c = allApps.count { it.hasCategory(cat.key) }
                                            CategoryGridCard(
                                                cat = cat,
                                                countLabel = "$c ${if (c == 1) "app" else "apps"}",
                                                modifier = Modifier.weight(1f),
                                                onClick = { subCategory = cat.key }
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                val title = if (subCategory == "all") "All Apps"
                                else APP_CATEGORIES.find { it.key == subCategory }?.label ?: "Apps"
                                DrillDownBar(backLabel = "Categories", title = title, onBack = { subCategory = null })
                                if (!storeState.connected) {
                                    ConnectWatchRibbon("Connect watch to install apps") {
                                        activeSection = StoreSection.CONNECT
                                        subCategory = null
                                    }
                                }
                                val filtered = if (subCategory == "all") allApps else allApps.filter { it.hasCategory(subCategory!!) }
                                if (filtered.isEmpty()) {
                                    EmptyStoreCard("No apps in $title yet — community PRs welcome!")
                                } else {
                                    filtered.forEach { item ->
                                        StoreItemListCard(
                                            item = item,
                                            connected = storeState.connected,
                                            installedVersion = storeState.installedVersions[item.id],
                                            onClick = { selectedItemId = item.id }
                                        )
                                    }
                                }
                            }
                        }

                        // PLUGINS: ALL PLUGINS + 4 Alphabetical Categories
                        StoreSection.PLUGINS -> {
                            val allPlugins = storeState.items.filter { it.type == "plugin" }
                            if (subCategory == null) {
                                DrillDownBar(backLabel = "Watch Store", title = "Plugins", onBack = { activeSection = null })
                                if (!storeState.connected) {
                                    ConnectWatchRibbon("Connect watch to install plugins") {
                                        activeSection = StoreSection.CONNECT
                                    }
                                }
                                AllItemsBanner(
                                    title = "ALL PLUGINS",
                                    subtitle = "Core helpers, app drawers & themes (${allPlugins.size})",
                                    icon = LucideIcons.Plug,
                                    onClick = { subCategory = "all" }
                                )
                                PLUGIN_CATEGORIES.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { cat ->
                                            val c = allPlugins.count { it.hasCategory(cat.key) }
                                            CategoryGridCard(
                                                cat = cat,
                                                countLabel = "$c ${if (c == 1) "plugin" else "plugins"}",
                                                modifier = Modifier.weight(1f),
                                                onClick = { subCategory = cat.key }
                                            )
                                        }
                                    }
                                }
                            } else {
                                val title = if (subCategory == "all") "All Plugins"
                                else PLUGIN_CATEGORIES.find { it.key == subCategory }?.label ?: "Plugins"
                                DrillDownBar(backLabel = "Categories", title = title, onBack = { subCategory = null })
                                if (!storeState.connected) {
                                    ConnectWatchRibbon("Connect watch to install plugins") {
                                        activeSection = StoreSection.CONNECT
                                        subCategory = null
                                    }
                                }
                                val filtered = if (subCategory == "all") allPlugins else allPlugins.filter { it.hasCategory(subCategory!!) }
                                if (filtered.isEmpty()) {
                                    EmptyStoreCard("No plugins in $title yet — community PRs welcome!")
                                } else {
                                    filtered.forEach { item ->
                                        StoreItemListCard(
                                            item = item,
                                            connected = storeState.connected,
                                            installedVersion = storeState.installedVersions[item.id],
                                            onClick = { selectedItemId = item.id }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // Polite Confirm Remove Dialog
    confirmRemoveItem?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmRemoveItem = null },
            containerColor = Color(0xFF191518),
            title = { Text("Remove ${item.name}?", color = LinkColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This cleanly removes ${item.install.checkPath} from your watch. You can reinstall it anytime.",
                    color = LinkColors.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = item
                    confirmRemoveItem = null
                    WatchStoreManager.removeItem(target)
                }) {
                    Text("Yes, Remove", color = Color(0xFFF87171), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveItem = null }) {
                    Text("Cancel", color = LinkColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun StoreHubSquareCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .smokyGlass(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(LinkColors.AccentIndigo.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(18.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = LinkColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = LinkColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(LucideIcons.ChevronRight, null, tint = Color.White.copy(alpha = 0.32f), modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ConnectTabContent(
    storeState: WatchStoreUiState,
    settings: LinkSettingsState,
    wifiIp: String,
    onWifiIpChange: (String) -> Unit,
    wifiPass: String,
    onWifiPassChange: (String) -> Unit,
    onConnectWifi: () -> Unit,
    onScanUsb: () -> Unit,
    onDisconnect: () -> Unit,
    onBackToStore: () -> Unit,
    onRestoreBackup: () -> Unit,
    onOpenWifiApp: () -> Unit
) {
    if (storeState.connected) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .smokyGlass(RoundedCornerShape(18.dp))
                .border(1.dp, LinkColors.Emerald.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(LinkColors.Emerald))
                Text("Watch Connected", color = LinkColors.Emerald, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            DetailKvRow("Connection", storeState.transportLabel)
            DetailKvRow("Watch", "${storeState.watchHost} (${storeState.watchArch})")
            DetailKvRow("Detected Installed", "${storeState.installedVersions.size} items")

            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onBackToStore,
                    modifier = Modifier.weight(1.2f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo)
                ) {
                    Text("Browse Store", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Disconnect", color = LinkColors.TextSecondary, fontSize = 12.5.sp)
                }
            }
        }

        val missingBackupCount = settings.storeBackupIds.count { id ->
            id !in storeState.installedVersions && storeState.items.any { it.id == id }
        }
        if (missingBackupCount > 0) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(LinkColors.AccentIndigo.copy(alpha = 0.14f))
                    .border(1.dp, LinkColors.AccentSoft.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Restore Previous Watch Setup", color = LinkColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    "$missingBackupCount backed-up item${if (missingBackupCount == 1) "" else "s"} from your previous watch aren't installed here yet.",
                    color = LinkColors.TextSecondary,
                    fontSize = 11.5.sp
                )
                Button(
                    onClick = onRestoreBackup,
                    enabled = storeState.busyItemId == null,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo)
                ) {
                    Text("Restore $missingBackupCount Items", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        val hasWifiApp = "asteroid-wifi" in storeState.installedVersions
        if (storeState.transportLabel.contains("USB", ignoreCase = true) && !hasWifiApp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .smokyGlass(RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Tip: Go Wireless Next Time!", color = Color(0xFF7DD3FC), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Install Wi-Fi Manager over USB now so you can connect your watch to Wi-Fi and install future apps wirelessly without the cable.",
                    color = LinkColors.TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                OutlinedButton(
                    onClick = onOpenWifiApp,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(11.dp)
                ) {
                    Text("View Wi-Fi Manager", color = Color(0xFF7DD3FC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    } else {
        Text("WI-FI (SSH)", color = LinkColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Column(
            modifier = Modifier.fillMaxWidth().smokyGlass(RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("Connect wirelessly on the same Wi-Fi", color = LinkColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            StoreTextField(value = wifiIp, onValueChange = onWifiIpChange, placeholder = "Watch IP (e.g. 192.168.0.47)")
            StoreTextField(
                value = wifiPass,
                onValueChange = onWifiPassChange,
                placeholder = "SSH password (leave blank for stock AsteroidOS)",
                isPassword = true
            )
            Button(
                onClick = onConnectWifi,
                enabled = !storeState.connecting && wifiIp.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo),
                contentPadding = PaddingValues(vertical = 11.dp)
            ) {
                Text(
                    if (storeState.connecting) "Connecting..." else "Connect via Wi-Fi (SSH)",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        val connectCtx = LocalContext.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("USB CABLE (ADB) • AUTO-CONNECTS", color = LinkColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(LinkColors.AccentIndigo.copy(alpha = 0.18f))
                    .border(1.dp, LinkColors.AccentSoft.copy(alpha = 0.40f), CircleShape)
                    .clickable {
                        runCatching {
                            connectCtx.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/KeyDouCom/AsteroidSyncPlus/blob/main/docs/help/USB_ADB_STORE_GUIDE.md"))
                            )
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("? Guide ↗", color = LinkColors.AccentText, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .smokyGlass(RoundedCornerShape(18.dp))
                .border(1.dp, LinkColors.AccentSoft.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("No Wi-Fi or PC needed — works on stock AsteroidOS", color = LinkColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            ConnectStepRow("1", "On your watch, open Settings → USB → ADB Mode")
            ConnectStepRow("2", "Plug your watch charging puck into your phone (use a USB-C OTG adapter if USB-A)")
            ConnectStepRow("3", "Accept Android's USB prompt — connects automatically! Tip: install Wi-Fi Manager once to go wireless later.")

            OutlinedButton(
                onClick = onScanUsb,
                enabled = !storeState.connecting,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Scan USB Cable", color = LinkColors.AccentText, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                "OnePlus / Xiaomi / Oppo: enable \"OTG Connection\" in phone Settings if your watch isn't detected.",
                color = LinkColors.TextMuted,
                fontSize = 10.5.sp,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun ConnectStepRow(num: String, text: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(LinkColors.AccentIndigo.copy(alpha = 0.25f))
                .border(1.dp, LinkColors.AccentSoft.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(num, color = LinkColors.AccentText, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        }
        Text(text, color = LinkColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ConnectionStatusBadge(storeState: WatchStoreUiState) {
    Row(
        modifier = Modifier
            .smokyGlass(CircleShape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (storeState.connected) LinkColors.Emerald else Color(0xFFFBBF24))
        )
        Text(
            if (storeState.connected) storeState.transportLabel else "Not Connected",
            color = LinkColors.TextPrimary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ConnectWatchRibbon(message: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFFBBF24).copy(alpha = 0.11f))
            .border(1.dp, Color(0xFFFBBF24).copy(alpha = 0.30f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(message, color = Color(0xFFFDE68A), fontSize = 11.5.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Text("Connect ›", color = Color(0xFFFBBF24), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ConnectToViewInstalledCard(onGoConnect: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .smokyGlass(RoundedCornerShape(18.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(LucideIcons.Usb, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(26.dp))
        Text("Connect watch to view installed items", color = LinkColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            "Plug in via USB (ADB Mode) or connect over Wi-Fi (SSH) to manage your installed watchfaces, apps, and plugins.",
            color = LinkColors.TextSecondary,
            fontSize = 11.5.sp,
            textAlign = TextAlign.Center,
            lineHeight = 16.sp
        )
        Button(
            onClick = onGoConnect,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo)
        ) {
            Text("Go to Connect", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun StoreItemDetailView(
    item: StoreItem,
    storeState: WatchStoreUiState,
    onBack: () -> Unit,
    onGoToConnect: () -> Unit,
    onInstall: () -> Unit,
    onAskRemove: () -> Unit
) {
    val context = LocalContext.current
    val installedVer = storeState.installedVersions[item.id]
    val isInstalled = storeState.connected && installedVer != null
    val hasUpdate = isInstalled && installedVer != "installed" && installedVer != item.version
    val isBusy = storeState.busyItemId == item.id

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(LucideIcons.ChevronLeft, "Back", tint = LinkColors.TextPrimary, modifier = Modifier.size(20.dp))
                }
                Text(
                    when (item.type) {
                        "watchface" -> "Watchface"
                        "plugin" -> "Plugin"
                        else -> "Watch App"
                    },
                    color = LinkColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            ConnectionStatusBadge(storeState)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(LinkColors.AccentIndigo.copy(alpha = 0.18f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .padding(2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.displayIconUrl.isNotEmpty()) {
                        AsyncImage(
                            model = item.displayIconUrl,
                            contentDescription = item.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        Icon(iconForStoreItem(item), null, tint = LinkColors.AccentSoft, modifier = Modifier.size(30.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, color = LinkColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("by ${item.author}", color = LinkColors.AccentSoft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    val catsDisplay = item.categoryList.joinToString(" • ") { it.replace("_", " ").replaceFirstChar { c -> c.uppercase() } }
                    val installedSuffix = if (installedVer.isNullOrBlank() || installedVer == "installed") "Installed" else "Installed ($installedVer)"
                    val statusLine = if (isInstalled) "$catsDisplay • $installedSuffix" else catsDisplay
                    Text(
                        statusLine,
                        color = if (isInstalled) LinkColors.Emerald else LinkColors.TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    !storeState.connected -> {
                        Button(
                            onClick = onGoToConnect,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Text("Connect Watch to Install", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    !isInstalled -> {
                        Button(
                            onClick = onInstall,
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Text(
                                "Install on Watch" + if (item.sizeKb > 0) " (${item.sizeKb} KB)" else "",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    hasUpdate -> {
                        OutlinedButton(
                            onClick = onAskRemove,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Text("Remove", color = Color(0xFFF87171), fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onInstall,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1.3f),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Text("Update to ${item.version}", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    else -> {
                        Button(
                            onClick = onAskRemove,
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF87171).copy(alpha = 0.2f)),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Text("Remove from Watch", color = Color(0xFFF87171), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (isBusy) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(storeState.progressLabel, color = LinkColors.AccentText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    LinearProgressIndicator(
                        progress = { storeState.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = LinkColors.AccentSoft,
                        trackColor = Color.White.copy(alpha = 0.1f)
                    )
                }
            }

            val archLabel = when {
                "any" in item.arch -> "Any"
                "armv7l" in item.arch && "aarch64" in item.arch -> "ARM32/64"
                "armv7l" in item.arch -> "ARMv7"
                else -> item.arch.keys.firstOrNull() ?: "ARMv7"
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailMetaPill("VERSION", item.version, Modifier.weight(1f))
                DetailMetaPill("SIZE", if (item.sizeKb > 0) "${item.sizeKb} KB" else "—", Modifier.weight(1f))
                DetailMetaPill("ARCH", archLabel, Modifier.weight(1f))
                DetailMetaPill("LICENSE", item.license, Modifier.weight(1f))
            }

            if (item.screenshots.isNotEmpty()) {
                Text("SCREENSHOTS", color = LinkColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(item.screenshots) { shotUrl ->
                        Box(
                            modifier = Modifier
                                .size(144.dp)
                                .smokyGlass(RoundedCornerShape(22.dp))
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = shotUrl,
                                contentDescription = "${item.name} screenshot",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(118.dp)
                                    .clip(CircleShape)
                                    .border(2.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            )
                        }
                    }
                }
            }

            if (item.requiresBridge) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF38BDF8).copy(alpha = 0.12f))
                        .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        "BLE Bridge Ready: Works over watch Wi-Fi, or completely offline via phone Bluetooth when asteroid-linkd is installed.",
                        color = Color(0xFFBAE6FD),
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Text("ABOUT", color = LinkColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Column(
                modifier = Modifier.fillMaxWidth().smokyGlass(RoundedCornerShape(18.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(item.description, color = LinkColors.TextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
                if (item.changelog.isNotBlank()) {
                    Text(
                        "What's new in ${item.version}: ${item.changelog}",
                        color = LinkColors.AccentText,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            Text("DETAILS & SOURCE", color = LinkColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Column(
                modifier = Modifier.fillMaxWidth().smokyGlass(RoundedCornerShape(18.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailKvRow("Author", item.author)
                if (item.sourceUrl.isNotBlank() && item.sourceUrl != "unlisted") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.sourceUrl)))
                                }
                            },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Source / Website", color = LinkColors.TextSecondary, fontSize = 12.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                item.sourceUrl.removePrefix("https://"),
                                color = LinkColors.AccentSoft,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(LucideIcons.ExternalLink, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(13.dp))
                        }
                    }
                }
                DetailKvRow("License", item.license)
                DetailKvRow("Package ID", item.id, mono = true)
                DetailKvRow("Install Path", item.install.checkPath, mono = true)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StoreSettingsView(
    settings: LinkSettingsState,
    storeState: WatchStoreUiState,
    onBack: () -> Unit,
    onRefreshNow: () -> Unit,
    onRestoreBackup: () -> Unit,
    onClearCache: () -> Unit
) {
    val prefs = AsteroidLinkApp.instance.prefs
    var urlInput by remember(settings.storeCatalogUrl) { mutableStateOf(settings.storeCatalogUrl) }

    val lastUpdatedLabel = remember(settings.storeLastRefreshedMillis) {
        if (settings.storeLastRefreshedMillis <= 0L) "Never refreshed"
        else {
            val mins = ((System.currentTimeMillis() - settings.storeLastRefreshedMillis) / 60_000L).coerceAtLeast(0)
            when {
                mins < 1 -> "Last updated: Just now (cached)"
                mins < 60 -> "Last updated: ${mins}m ago (cached)"
                mins < 1440 -> "Last updated: ${mins / 60}h ago (cached)"
                else -> "Last updated: ${mins / 1440}d ago (cached)"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenTopBar("Store Settings", onBack)

        Text("CATALOG & UPDATES", color = LinkColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Row(
            modifier = Modifier.fillMaxWidth().smokyGlass(RoundedCornerShape(18.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Refresh Store Catalog", color = LinkColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(lastUpdatedLabel, color = LinkColors.TextSecondary, fontSize = 11.5.sp)
            }
            Button(
                onClick = onRefreshNow,
                enabled = !storeState.loadingCatalog,
                shape = RoundedCornerShape(11.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text("Refresh", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().smokyGlass(RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Auto-Refresh Interval", color = LinkColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("Caches catalog locally so it doesn't fetch on every app open", color = LinkColors.TextSecondary, fontSize = 11.5.sp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.4f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("hourly" to "Hourly", "daily" to "Daily", "manual" to "Manual").forEach { (key, lbl) ->
                    val sel = settings.storeRefreshInterval == key
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) LinkColors.AccentIndigo.copy(alpha = 0.25f) else Color.Transparent)
                            .border(1.dp, if (sel) LinkColors.AccentSoft.copy(alpha = 0.4f) else Color.Transparent, RoundedCornerShape(9.dp))
                            .clickable {
                                prefs.update { it.copy(storeRefreshInterval = key) }
                                LinkRepository.showToast("Auto-refresh set to $lbl")
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            lbl,
                            color = if (sel) LinkColors.AccentText else LinkColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Text("WATCH APP BACKUP", color = LinkColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Column(
            modifier = Modifier.fillMaxWidth().smokyGlass(RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Saved Watch Setup (${settings.storeBackupIds.size} items)",
                color = LinkColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Automatically remembers your installed apps & plugins so you can restore them onto a wiped or new watch in 1 tap.",
                color = LinkColors.TextSecondary,
                fontSize = 11.5.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onRestoreBackup,
                    enabled = settings.storeBackupIds.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo)
                ) {
                    Text("Restore to Watch", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        prefs.update { it.copy(storeBackupIds = emptySet()) }
                        LinkRepository.showToast("Saved backup cleared")
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Clear", color = LinkColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }

        Text("CATALOG SOURCE", color = LinkColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Column(
            modifier = Modifier.fillMaxWidth().smokyGlass(RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Catalog JSON URL", color = LinkColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            StoreTextField(value = urlInput, onValueChange = { urlInput = it }, placeholder = "https://raw.githubusercontent.com/...")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val cleaned = urlInput.trim().ifEmpty { LinkSettingsState.DEFAULT_STORE_CATALOG_URL }
                        prefs.update { it.copy(storeCatalogUrl = cleaned) }
                        LinkRepository.showToast("Saved catalog URL")
                        onRefreshNow()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo)
                ) {
                    Text("Save", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        urlInput = LinkSettingsState.DEFAULT_STORE_CATALOG_URL
                        prefs.update { it.copy(storeCatalogUrl = LinkSettingsState.DEFAULT_STORE_CATALOG_URL) }
                        LinkRepository.showToast("Reset to default catalog")
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Reset Default", color = LinkColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }

        OutlinedButton(
            onClick = onClearCache,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Clear Cached Store Data", color = LinkColors.TextSecondary, fontSize = 12.5.sp)
        }
        Spacer(Modifier.height(14.dp))
    }
}

// --- Helper Composables ---

@Composable
private fun StoreTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = LinkColors.TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
            cursorBrush = SolidColor(LinkColors.AccentSoft),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AllItemsBanner(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(LinkColors.AccentIndigo.copy(alpha = 0.22f), Color(0xFF181314).copy(alpha = 0.85f))
                )
            )
            .border(1.dp, LinkColors.AccentSoft.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(LinkColors.AccentIndigo.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = LinkColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
            Text(subtitle, color = LinkColors.TextSecondary, fontSize = 11.sp)
        }
        Icon(LucideIcons.ChevronRight, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun CategoryGridCard(cat: CategoryDef, countLabel: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .smokyGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(LinkColors.AccentIndigo.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(cat.icon, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(18.dp))
        }
        Column {
            Text(
                cat.label.uppercase(),
                color = LinkColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(countLabel, color = LinkColors.TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun DrillDownBar(backLabel: String, title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .smokyGlass(RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.clickable(onClick = onBack),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(LucideIcons.ChevronLeft, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(16.dp))
            Text(backLabel, color = LinkColors.AccentSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(title.uppercase(), color = LinkColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
    }
}

@Composable
private fun StoreItemListCard(item: StoreItem, connected: Boolean, installedVersion: String?, onClick: () -> Unit) {
    val status = when {
        !connected -> "View"
        installedVersion == null -> "Install"
        installedVersion != "installed" && installedVersion != item.version -> "Update"
        else -> "Installed"
    }
    val pillColor = when (status) {
        "Installed" -> LinkColors.Emerald
        "Update" -> Color(0xFF7DD3FC)
        "View" -> LinkColors.TextSecondary
        else -> LinkColors.AccentText
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .smokyGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(LinkColors.AccentIndigo.copy(alpha = 0.18f))
                .border(1.5.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            if (item.displayIconUrl.isNotEmpty()) {
                AsyncImage(
                    model = item.displayIconUrl,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                Icon(iconForStoreItem(item), null, tint = LinkColors.AccentSoft, modifier = Modifier.size(20.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(item.name, color = LinkColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.description, color = LinkColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${item.version} • ${item.author}", color = LinkColors.TextMuted, fontSize = 10.sp)
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(pillColor.copy(alpha = 0.14f))
                .border(1.dp, pillColor.copy(alpha = 0.30f), CircleShape)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(status, color = pillColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun WatchfaceGridCard(item: StoreItem, connected: Boolean, installedVersion: String?, modifier: Modifier, onClick: () -> Unit) {
    val label = when {
        !connected -> "View"
        installedVersion != null -> "Installed"
        else -> "Install"
    }
    val c = when (label) {
        "Installed" -> LinkColors.Emerald
        "View" -> LinkColors.TextSecondary
        else -> LinkColors.AccentText
    }
    Column(
        modifier = modifier
            .smokyGlass(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(Color.Black)
                .border(2.5.dp, Color.White.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (item.screenshots.isNotEmpty()) {
                AsyncImage(
                    model = item.screenshots.first(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                Icon(LucideIcons.Clock, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(30.dp))
            }
        }
        Text(item.name, color = LinkColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${item.version} • ${item.author}", color = LinkColors.TextMuted, fontSize = 10.sp, maxLines = 1)
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(c.copy(alpha = 0.14f))
                .border(1.dp, c.copy(alpha = 0.30f), CircleShape)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(label, color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DetailMetaPill(label: String, value: String, modifier: Modifier) {
    Column(
        modifier = modifier.smokyGlass(RoundedCornerShape(14.dp)).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = LinkColors.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = LinkColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DetailKvRow(key: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(key, color = LinkColors.TextSecondary, fontSize = 12.sp)
        Text(
            value,
            color = LinkColors.TextPrimary,
            fontSize = if (mono) 11.sp else 12.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

@Composable
private fun EmptyStoreCard(message: String) {
    Box(
        modifier = Modifier.fillMaxWidth().smokyGlass(RoundedCornerShape(18.dp)).padding(22.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(message, color = LinkColors.TextSecondary, fontSize = 12.5.sp, textAlign = TextAlign.Center)
    }
}

private fun iconForStoreItem(item: StoreItem): ImageVector = when {
    item.type == "watchface" -> LucideIcons.Clock
    item.hasCategory("helpers") -> LucideIcons.Plug
    item.hasCategory("drawers") -> LucideIcons.Grid
    item.hasCategory("themes") -> LucideIcons.Image
    item.hasCategory("modules") -> LucideIcons.Cpu
    item.hasCategory("daily") -> LucideIcons.Sun
    item.hasCategory("health") -> LucideIcons.Activity
    item.hasCategory("remotes") -> LucideIcons.Smartphone
    item.hasCategory("games") -> LucideIcons.Gamepad
    else -> LucideIcons.Wrench
}
