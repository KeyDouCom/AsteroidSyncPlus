package org.asteroidos.link

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.asteroidos.link.ble.ConnectionStatus
import org.asteroidos.link.ble.LinkForegroundService
import org.asteroidos.link.ble.LinkRepository
import org.asteroidos.link.service.LinkNotificationListener
import org.asteroidos.link.ui.*

class MainActivity : ComponentActivity() {

    private var permissionTick by mutableIntStateOf(0)

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionTick++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = AsteroidLinkApp.instance.prefs
        if (prefs.state.value.watchMac.isNotBlank() && hasBlePermissions()) {
            LinkForegroundService.triggerReconnect(this, direct = true)
        }

        setContent {
            val settings by prefs.state.collectAsStateWithLifecycle()
            val runtime by LinkRepository.runtime.collectAsStateWithLifecycle()
            val history by prefs.history.collectAsStateWithLifecycle()

            var currentScreen by remember {
                mutableStateOf(if (settings.watchMac.isBlank()) LinkScreen.ONBOARD else LinkScreen.HOME)
            }

            // Auto-hide toast after 2.4s
            LaunchedEffect(runtime.toastMessage) {
                if (runtime.toastMessage != null) {
                    delay(2400)
                    LinkRepository.clearToast()
                }
            }

            BackHandler(
                enabled = currentScreen != LinkScreen.HOME &&
                    currentScreen != LinkScreen.ONBOARD &&
                    currentScreen != LinkScreen.STORE
            ) {
                currentScreen = LinkScreen.HOME
            }

            val btGranted = remember(permissionTick) { hasBlePermissions() }
            val notifGranted = remember(permissionTick) { isNotificationListenerEnabled() }
            val batteryIgnored = remember(permissionTick) { isBatteryOptimizationIgnored() }
            val dndGranted = remember(permissionTick) { isDndAccessGranted() }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LinkColors.BgObsidian)
                    .systemBarsPadding()
            ) {
                ObsidianSilkBackground()

                when (currentScreen) {
                    LinkScreen.ONBOARD -> OnboardScreen(
                        runtime = runtime,
                        btGranted = btGranted,
                        notifGranted = notifGranted,
                        batteryIgnored = batteryIgnored,
                        onRequestBt = { requestRuntimePermissions() },
                        onOpenNotifAccess = {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        },
                        onRequestBattery = {
                            runCatching {
                                startActivity(
                                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:$packageName")
                                    }
                                )
                            }
                        },
                        onStartScan = {
                            if (!hasBlePermissions()) {
                                requestRuntimePermissions()
                            } else {
                                LinkForegroundService.startAction(this@MainActivity, LinkForegroundService.ACTION_SCAN_START)
                            }
                        },
                        onSelectWatch = { watch ->
                            LinkForegroundService.startAction(this@MainActivity, LinkForegroundService.ACTION_SCAN_STOP)
                            prefs.update {
                                it.copy(
                                    watchMac = watch.mac,
                                    watchName = watch.name,
                                    watchModel = watch.modelSlug
                                )
                            }
                            LinkForegroundService.triggerReconnect(this@MainActivity, direct = true)
                            currentScreen = LinkScreen.HOME
                            LinkRepository.showToast("Connecting to ${watch.name}...")
                        }
                    )

                    LinkScreen.HOME -> HomeScreen(
                        settings = settings,
                        runtime = runtime,
                        onSyncOrReconnect = {
                            if (runtime.status == ConnectionStatus.CONNECTED) {
                                LinkForegroundService.startAction(this@MainActivity, LinkForegroundService.ACTION_SYNC_NOW)
                            } else {
                                LinkForegroundService.triggerReconnect(this@MainActivity, direct = true)
                            }
                        },
                        onNavigate = { currentScreen = it }
                    )

                    LinkScreen.STORE -> WatchStoreHostScreen(
                        settings = settings,
                        onExitToHome = { currentScreen = LinkScreen.HOME }
                    )

                    LinkScreen.NOTIFS -> NotificationsScreen(
                        settings = settings,
                        history = history,
                        onBack = { currentScreen = LinkScreen.HOME }
                    )

                    LinkScreen.BRIDGE -> BridgeScreen(
                        settings = settings,
                        runtime = runtime,
                        onBack = { currentScreen = LinkScreen.HOME }
                    )

                    LinkScreen.TOOLS -> WatchToolsScreen(
                        settings = settings,
                        runtime = runtime,
                        onBack = { currentScreen = LinkScreen.HOME }
                    )

                    LinkScreen.SETTINGS -> SettingsScreen(
                        settings = settings,
                        runtime = runtime,
                        btGranted = btGranted,
                        notifGranted = notifGranted,
                        batteryIgnored = batteryIgnored,
                        dndGranted = dndGranted,
                        onRequestBt = { requestRuntimePermissions() },
                        onOpenNotifAccess = {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        },
                        onRequestBattery = {
                            runCatching {
                                startActivity(
                                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:$packageName")
                                    }
                                )
                            }
                        },
                        onOpenDndAccess = {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        },
                        onBack = { currentScreen = LinkScreen.HOME },
                        onDisconnectAndUnpair = {
                            LinkForegroundService.startAction(this@MainActivity, LinkForegroundService.ACTION_DISCONNECT)
                            prefs.update { it.copy(watchMac = "") }
                            currentScreen = LinkScreen.ONBOARD
                            LinkRepository.showToast("Disconnected watch")
                        }
                    )
                }

                // Remote Watch Input Sheet (survives switching to Chrome / Password Manager & back)
                runtime.pendingInput?.let { pending ->
                    RemotePhoneInputSheet(
                        request = pending,
                        onDraftChange = { newText ->
                            LinkRepository.update {
                                it.copy(pendingInput = it.pendingInput?.copy(draft = newText))
                            }
                        },
                        onCancel = {
                            LinkForegroundService.startAction(this@MainActivity, LinkForegroundService.ACTION_INPUT_RESPONSE) {
                                putExtra("id", pending.id)
                                putExtra("status", "cancelled")
                            }
                            LinkRepository.showToast("Input request cancelled")
                        },
                        onSend = { value ->
                            LinkForegroundService.startAction(this@MainActivity, LinkForegroundService.ACTION_INPUT_RESPONSE) {
                                putExtra("id", pending.id)
                                putExtra("status", "ok")
                                putExtra("value", value)
                            }
                            LinkRepository.showToast("Sent securely to watch")
                        }
                    )
                }

                // Subtle floating toast pill
                AnimatedVisibility(
                    visible = runtime.toastMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 18.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .smokyGlass(CircleShape)
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = runtime.toastMessage.orEmpty(),
                            color = LinkColors.AccentText,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        permissionTick++
    }

    private fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms += Manifest.permission.BLUETOOTH_SCAN
            perms += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.POST_NOTIFICATIONS
        }
        perms += Manifest.permission.ACCESS_COARSE_LOCATION
        perms += Manifest.permission.READ_PHONE_STATE
        permLauncher.launch(perms.toTypedArray())
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val cn = ComponentName(this, LinkNotificationListener::class.java).flattenToString()
        return flat.contains(cn)
    }

    private fun isBatteryOptimizationIgnored(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isIgnoringBatteryOptimizations(packageName) == true
    }

    private fun isDndAccessGranted(): Boolean {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
        return nm?.isNotificationPolicyAccessGranted == true
    }
}
