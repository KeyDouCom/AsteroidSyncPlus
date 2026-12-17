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

private enum class StoreTab { WATCHFACES, APPS, PLUGINS, SEARCH }

private data class CategoryDef(val key: String, val label: String, val icon: ImageVector)

private val APP_CATEGORIES = listOf(
    CategoryDef("daily", "Daily", LucideIcons.Sun),
    CategoryDef("health", "Health & Fitness", LucideIcons.Activity),
    CategoryDef("remotes", "Remotes", LucideIcons.Smartphone),
    CategoryDef("tools", "Tools & Utilities", LucideIcons.Wrench),
    CategoryDef("games", "Games", LucideIcons.Gamepad),
    CategoryDef("installed", "Installed", LucideIcons.Check)
)

private val PLUGIN_CATEGORIES = listOf(
    CategoryDef("helpers", "Core Helpers", LucideIcons.Plug),
    CategoryDef("drawers", "App Drawers", LucideIcons.Grid),
    CategoryDef("themes", "Wallpapers & UI", LucideIcons.Image),
    CategoryDef("modules", "System Modules", LucideIcons.Cpu)
)

@Composable
fun WatchStoreHostScreen(
    settings: LinkSettingsState,
    onExitToHome: () -> Unit
) {
    val context = LocalContext.current
    val storeState by WatchStoreManager.state.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(StoreTab.APPS) }
    var appsCategory by remember { mutableStateOf<String?>(null) }
    var pluginsCategory by remember { mutableStateOf<String?>(null) }
    var selectedItemId by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showConnDrawer by remember { mutableStateOf(false) }
    var connMode by remember { mutableStateOf("usb") } // "usb" | "wifi"
    var wifiIp by remember(settings.storeLastWifiIp) { mutableStateOf(settings.storeLastWifiIp) }
    var wifiPass by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf("all") }
    var confirmRemoveItem by remember { mutableStateOf<StoreItem?>(null) }

    // Ensure catalog is loaded respecting user's cache / auto-refresh interval
    LaunchedEffect(Unit) {
        WatchStoreManager.ensureCatalogLoaded(context, forceRefresh = false)
    }

    // Listen for Android USB permission grant when user taps Connect USB
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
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
        val filter = IntentFilter(ACTION_USB_PERMISSION)
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    fun requestUsbConnect() {
        val found = UsbAdbTransport.findAdbDevice(context)
        if (found == null) {
            LinkRepository.showToast("No watch found in ADB Mode — check Settings → USB → ADB Mode")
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
            val pi = PendingIntent.getBroadcast(context, 0, Intent(ACTION_USB_PERMISSION).setPackage(context.packageName), piFlags)
            mgr.requestPermission(device, pi)
        }
    }

    // Exact step-by-step Android system Back behavior
    BackHandler(enabled = true) {
        when {
            confirmRemoveItem != null -> confirmRemoveItem = null
            selectedItemId != null -> selectedItemId = null
            showSettings -> showSettings = false
            showConnDrawer -> showConnDrawer = false
            activeTab == StoreTab.APPS && appsCategory != null -> appsCategory = null
            activeTab == StoreTab.PLUGINS && pluginsCategory != null -> pluginsCategory = null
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
                if (!storeState.connected) showConnDrawer = true
                WatchStoreManager.restoreBackup()
            },
            onClearCache = { WatchStoreManager.clearCache(context) }
        )

        selectedItem != null -> StoreItemDetailView(
            item = selectedItem,
            storeState = storeState,
            onBack = { selectedItemId = null },
            onOpenConn = {
                selectedItemId = null
                showConnDrawer = true
            },
            onInstall = { WatchStoreManager.installItem(selectedItem) },
            onAskRemove = { confirmRemoveItem = selectedItem }
        )

        else -> Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: left ‹ jumps straight to Home; right has USB/Wi-Fi pill + ⚙ Store Settings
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
                    Text("Watch Store", color = LinkColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Compact USB/Wi-Fi connection pill
                    Row(
                        modifier = Modifier
                            .smokyGlass(CircleShape)
                            .clickable { showConnDrawer = !showConnDrawer }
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
                            if (storeState.connected) storeState.transportLabel else "USB / Wi-Fi ▾",
                            color = LinkColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // Store Settings gear icon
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

            // Expandable USB (ADB) / Wi-Fi (SSH) Connection Drawer
            if (showConnDrawer) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 10.dp)
                        .smokyGlass(RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color.Black.copy(alpha = 0.4f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StoreModeChip("USB Cable (ADB)", LucideIcons.Usb, connMode == "usb", Modifier.weight(1f)) {
                            connMode = "usb"
                        }
                        StoreModeChip("Wi-Fi (SSH)", LucideIcons.Wifi, connMode == "wifi", Modifier.weight(1f)) {
                            connMode = "wifi"
                        }
                    }

                    if (connMode == "wifi") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StoreTextField(
                                value = wifiIp,
                                onValueChange = { wifiIp = it },
                                placeholder = "Watch IP (192.168.0.47)",
                                modifier = Modifier.weight(1.4f)
                            )
                            StoreTextField(
                                value = wifiPass,
                                onValueChange = { wifiPass = it },
                                placeholder = "SSH pass",
                                isPassword = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = when {
                                storeState.connecting -> "Connecting to watch..."
                                storeState.connected -> "Connected • ${storeState.watchHost} (${storeState.watchArch})"
                                connMode == "usb" -> "Set watch to Settings → USB → ADB Mode & plug in"
                                else -> "Connect watch & phone to same Wi-Fi"
                            },
                            color = if (storeState.connected) LinkColors.Emerald else LinkColors.TextSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Button(
                            onClick = {
                                if (storeState.connected) {
                                    WatchStoreManager.disconnect()
                                } else if (connMode == "usb") {
                                    requestUsbConnect()
                                } else {
                                    WatchStoreManager.connectWifi(wifiIp, wifiPass)
                                }
                            },
                            enabled = !storeState.connecting,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (storeState.connected) Color.White.copy(alpha = 0.1f) else LinkColors.AccentIndigo
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                if (storeState.connected) "Disconnect" else "Connect",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // 4-Tab Top Navigation Bar (Watchfaces | Apps | Plugins | Search)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF120E0F).copy(alpha = 0.72f))
                    .border(width = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            ) {
                StoreTopTab("Watchfaces", LucideIcons.Clock, activeTab == StoreTab.WATCHFACES, Modifier.weight(1f)) {
                    activeTab = StoreTab.WATCHFACES
                }
                StoreTopTab("Apps", LucideIcons.Layers, activeTab == StoreTab.APPS, Modifier.weight(1f)) {
                    activeTab = StoreTab.APPS
                    appsCategory = null
                }
                StoreTopTab("Plugins", LucideIcons.Plug, activeTab == StoreTab.PLUGINS, Modifier.weight(1f)) {
                    activeTab = StoreTab.PLUGINS
                    pluginsCategory = null
                }
                StoreTopTab("Search", LucideIcons.Search, activeTab == StoreTab.SEARCH, Modifier.weight(1f)) {
                    activeTab = StoreTab.SEARCH
                }
            }

            // Tab Content
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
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

                // Smart Restore Previous Apps Banner when connected to a fresh/wiped watch
                val missingBackupCount = if (storeState.connected) {
                    settings.storeBackupIds.count { id ->
                        id !in storeState.installedVersions && storeState.items.any { it.id == id }
                    }
                } else 0
                if (missingBackupCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(LinkColors.AccentIndigo.copy(alpha = 0.14f))
                            .border(1.dp, LinkColors.AccentSoft.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Restore Previous Watch Setup", color = LinkColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "$missingBackupCount backed-up item${if (missingBackupCount == 1) "" else "s"} not on this watch yet",
                                color = LinkColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = { WatchStoreManager.restoreBackup() },
                            enabled = storeState.busyItemId == null,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = LinkColors.AccentIndigo),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Restore", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                when (activeTab) {
                    StoreTab.WATCHFACES -> {
                        val wfs = storeState.items.filter { it.type == "watchface" }
                        if (wfs.isEmpty()) {
                            EmptyStoreCard("No watchfaces in catalog yet — community PRs welcome via catalog.json!")
                        } else {
                            wfs.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pair.forEach { wf ->
                                        WatchfaceGridCard(
                                            item = wf,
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

                    StoreTab.APPS -> {
                        val allApps = storeState.items.filter { it.type == "app" }
                        if (appsCategory == null) {
                            AllItemsBanner(
                                title = "ALL APPS",
                                subtitle = "Browse all ${allApps.size} curated watch apps",
                                icon = LucideIcons.Grid,
                                onClick = { appsCategory = "all" }
                            )
                            APP_CATEGORIES.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pair.forEach { cat ->
                                        val count = if (cat.key == "installed") {
                                            allApps.count { it.id in storeState.installedVersions }
                                        } else {
                                            allApps.count { it.category == cat.key }
                                        }
                                        CategoryGridCard(
                                            cat = cat,
                                            countLabel = "$count ${if (count == 1) "app" else "apps"}",
                                            modifier = Modifier.weight(1f),
                                            onClick = { appsCategory = cat.key }
                                        )
                                    }
                                }
                            }
                        } else {
                            val title = if (appsCategory == "all") "All Apps"
                            else APP_CATEGORIES.find { it.key == appsCategory }?.label ?: "Apps"
                            DrillDownBar(title = title, onBack = { appsCategory = null })
                            val filtered = when (appsCategory) {
                                "all" -> allApps
                                "installed" -> allApps.filter { it.id in storeState.installedVersions }
                                else -> allApps.filter { it.category == appsCategory }
                            }
                            if (filtered.isEmpty()) {
                                EmptyStoreCard("No apps in $title yet — community PRs welcome!")
                            } else {
                                filtered.forEach { item ->
                                    StoreItemListCard(
                                        item = item,
                                        installedVersion = storeState.installedVersions[item.id],
                                        onClick = { selectedItemId = item.id }
                                    )
                                }
                            }
                        }
                    }

                    StoreTab.PLUGINS -> {
                        val allPlugins = storeState.items.filter { it.type == "plugin" }
                        if (pluginsCategory == null) {
                            AllItemsBanner(
                                title = "ALL PLUGINS",
                                subtitle = "Core helpers, app drawers & themes (${allPlugins.size})",
                                icon = LucideIcons.Plug,
                                onClick = { pluginsCategory = "all" }
                            )
                            PLUGIN_CATEGORIES.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pair.forEach { cat ->
                                        val count = allPlugins.count { it.category == cat.key }
                                        CategoryGridCard(
                                            cat = cat,
                                            countLabel = "$count ${if (count == 1) "plugin" else "plugins"}",
                                            modifier = Modifier.weight(1f),
                                            onClick = { pluginsCategory = cat.key }
                                        )
                                    }
                                }
                            }
                        } else {
                            val title = if (pluginsCategory == "all") "All Plugins"
                            else PLUGIN_CATEGORIES.find { it.key == pluginsCategory }?.label ?: "Plugins"
                            DrillDownBar(title = title, onBack = { pluginsCategory = null })
                            val filtered = if (pluginsCategory == "all") allPlugins
                            else allPlugins.filter { it.category == pluginsCategory }
                            if (filtered.isEmpty()) {
                                EmptyStoreCard("No plugins in $title yet — community PRs welcome!")
                            } else {
                                filtered.forEach { item ->
                                    StoreItemListCard(
                                        item = item,
                                        installedVersion = storeState.installedVersions[item.id],
                                        onClick = { selectedItemId = item.id }
                                    )
                                }
                            }
                        }
                    }

                    StoreTab.SEARCH -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .smokyGlass(RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(LucideIcons.Search, null, tint = LinkColors.TextMuted, modifier = Modifier.size(16.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text("Search watchfaces, apps & plugins...", color = LinkColors.TextMuted, fontSize = 13.sp)
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                    cursorBrush = SolidColor(LinkColors.AccentSoft),
                                    modifier = Modifier.fillMaxWidth()
                                )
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
                                        .border(
                                            1.dp,
                                            if (sel) LinkColors.AccentSoft.copy(alpha = 0.45f) else Color.Transparent,
                                            CircleShape
                                        )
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

                        val q = searchQuery.trim().lowercase()
                        val matches = storeState.items.filter { item ->
                            val typeOk = when (searchFilter) {
                                "installed" -> item.id in storeState.installedVersions
                                "watchface", "app", "plugin" -> item.type == searchFilter
                                else -> true
                            }
                            typeOk && (q.isEmpty() ||
                                item.name.lowercase().contains(q) ||
                                item.description.lowercase().contains(q) ||
                                item.author.lowercase().contains(q) ||
                                item.id.lowercase().contains(q))
                        }
                        if (matches.isEmpty()) {
                            EmptyStoreCard("No matching items found")
                        } else {
                            matches.forEach { item ->
                                StoreItemListCard(
                                    item = item,
                                    installedVersion = storeState.installedVersions[item.id],
                                    onClick = { selectedItemId = item.id }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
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
private fun StoreItemDetailView(
    item: StoreItem,
    storeState: WatchStoreUiState,
    onBack: () -> Unit,
    onOpenConn: () -> Unit,
    onInstall: () -> Unit,
    onAskRemove: () -> Unit
) {
    val context = LocalContext.current
    val installedVer = storeState.installedVersions[item.id]
    val isInstalled = installedVer != null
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
            Row(
                modifier = Modifier
                    .smokyGlass(CircleShape)
                    .clickable(onClick = onOpenConn)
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
                    if (storeState.connected) storeState.transportLabel else "Connect Watch",
                    color = LinkColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Header
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(LinkColors.AccentIndigo.copy(alpha = 0.2f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.screenshots.isNotEmpty()) {
                        AsyncImage(
                            model = item.screenshots.first(),
                            contentDescription = item.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp))
                        )
                    } else {
                        Icon(
                            iconForStoreItem(item),
                            null,
                            tint = LinkColors.AccentSoft,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, color = LinkColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("by ${item.author}", color = LinkColors.AccentSoft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    val statusLine = if (isInstalled) "${item.category.replaceFirstChar { it.uppercase() }} • Installed ($installedVer)"
                    else item.category.replaceFirstChar { it.uppercase() }
                    Text(
                        statusLine,
                        color = if (isInstalled) LinkColors.Emerald else LinkColors.TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }

            // Primary Action Bar
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    !storeState.connected -> {
                        Button(
                            onClick = onOpenConn,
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

            // Live Progress Bar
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

            // 4-Pill Quick Info Strip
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

            // Swipeable Circular Watch Screenshots Carousel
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

            // About & Changelog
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

            // Details & Source Card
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

// --- Store Helper Composables ---

@Composable
private fun StoreTopTab(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(top = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, null, tint = if (selected) LinkColors.AccentSoft else LinkColors.TextMuted, modifier = Modifier.size(17.dp))
        Text(
            label,
            color = if (selected) Color.White else LinkColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(if (selected) LinkColors.AccentSoft else Color.Transparent)
        )
    }
}

@Composable
private fun StoreModeChip(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) LinkColors.AccentIndigo.copy(alpha = 0.25f) else Color.Transparent)
            .border(1.dp, if (selected) LinkColors.AccentSoft.copy(alpha = 0.4f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (selected) LinkColors.AccentText else LinkColors.TextMuted, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = if (selected) LinkColors.AccentText else LinkColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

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
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = LinkColors.TextMuted, fontSize = 11.5.sp, maxLines = 1)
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
                .clip(RoundedCornerShape(12.dp))
                .background(LinkColors.AccentIndigo.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(20.dp))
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
                .clip(RoundedCornerShape(11.dp))
                .background(LinkColors.AccentIndigo.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(cat.icon, null, tint = LinkColors.AccentSoft, modifier = Modifier.size(19.dp))
        }
        Column {
            Text(
                cat.label.uppercase(),
                color = LinkColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(countLabel, color = LinkColors.TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun DrillDownBar(title: String, onBack: () -> Unit) {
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
            Text("Categories", color = LinkColors.AccentSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(title.uppercase(), color = LinkColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
    }
}

@Composable
private fun StoreItemListCard(item: StoreItem, installedVersion: String?, onClick: () -> Unit) {
    val status = when {
        installedVersion == null -> "Install"
        installedVersion != "installed" && installedVersion != item.version -> "Update"
        else -> "Installed"
    }
    val pillColor = when (status) {
        "Installed" -> LinkColors.Emerald
        "Update" -> Color(0xFF7DD3FC)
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
                .border(1.5.dp, Color.White.copy(alpha = 0.14f), CircleShape),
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
                .background(pillColor.copy(alpha = 0.16f))
                .border(1.dp, pillColor.copy(alpha = 0.35f), CircleShape)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(status, color = pillColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun WatchfaceGridCard(item: StoreItem, installedVersion: String?, modifier: Modifier, onClick: () -> Unit) {
    val isInstalled = installedVersion != null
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
        val c = if (isInstalled) LinkColors.Emerald else LinkColors.AccentText
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(c.copy(alpha = 0.16f))
                .border(1.dp, c.copy(alpha = 0.35f), CircleShape)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(if (isInstalled) "Installed" else "Install", color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
    item.category == "helpers" -> LucideIcons.Plug
    item.category == "drawers" -> LucideIcons.Grid
    item.category == "themes" -> LucideIcons.Image
    item.category == "modules" -> LucideIcons.Cpu
    item.category == "daily" -> LucideIcons.Sun
    item.category == "health" -> LucideIcons.Activity
    item.category == "remotes" -> LucideIcons.Smartphone
    item.category == "games" -> LucideIcons.Gamepad
    else -> LucideIcons.Wrench
}
