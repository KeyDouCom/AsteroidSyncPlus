package org.asteroidos.link.ble

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.RingtoneManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelUuid
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import no.nordicsemi.android.ble.observer.ConnectionObserver
import okhttp3.OkHttpClient
import okhttp3.Request
import org.asteroidos.link.AsteroidLinkApp
import org.asteroidos.link.MainActivity
import org.asteroidos.link.R
import org.asteroidos.link.service.LinkNotificationListener
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater

class LinkForegroundService : Service(), ConnectionObserver, LinkBleManager.Callbacks {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private lateinit var bleManager: LinkBleManager
    private var userDisconnected = false
    private var retryCount = 0
    private var previousRingerMode: Int? = null

    // Media session tracking
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeMediaController: MediaController? = null
    private var lastMediaVolume = -1
    private var activeFindPhoneRingtone: android.media.Ringtone? = null

    // Screenshot download state
    private var screenshotExpectedSize = 0
    private var screenshotBytes = ByteArray(0)
    private var screenshotReceived = 0

    // BLE scanning
    private var scanCallback: ScanCallback? = null

    private val btStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_ON && !userDisconnected) {
                    connectSavedWatch(direct = true)
                }
            } else if (intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
                if (AsteroidLinkApp.instance.prefs.state.value.autoTimeSync) {
                    bleManager.syncTime()
                }
            } else if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                pushPhoneBatteryIfEnabled(intent)
            }
        }
    }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushMediaMetadata(metadata)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val playing = state?.state == PlaybackState.STATE_PLAYING
            bleManager.sendMediaPlaying(playing)
        }
    }

    private val activeSessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachMediaController(controllers?.firstOrNull())
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIF_ID, buildForegroundNotification("Ready"))

        bleManager = LinkBleManager(applicationContext, this)
        bleManager.setConnectionObserver(this)

        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        ContextCompat.registerReceiver(this, btStateReceiver, filter, ContextCompat.RECEIVER_EXPORTED)

        // Periodic weather + phone battery sync every 30 min
        schedulePeriodicSync()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val direct = intent.getBooleanExtra(EXTRA_DIRECT, true)
                userDisconnected = false
                connectSavedWatch(direct = direct)
            }
            ACTION_DISCONNECT -> {
                userDisconnected = true
                mainHandler.removeCallbacksAndMessages(null)
                bleManager.abortQueue()
                bleManager.disconnect().enqueue()
                restoreRingerIfNeeded()
                LinkRepository.update {
                    it.copy(
                        status = ConnectionStatus.DISCONNECTED,
                        statusDetail = "Disconnected",
                        watchBattery = -1,
                        bridgeSupported = false
                    )
                }
                updateForegroundNotification("Disconnected")
            }
            ACTION_SCAN_START -> startBleScan()
            ACTION_SCAN_STOP -> stopBleScan()
            ACTION_SYNC_NOW -> performManualSync()
            ACTION_SEND_NOTIF -> {
                val id = intent.getIntExtra("id", 0)
                val pkg = intent.getStringExtra("pkg").orEmpty()
                val app = intent.getStringExtra("app").orEmpty()
                val summary = intent.getStringExtra("summary").orEmpty()
                val body = intent.getStringExtra("body").orEmpty()
                val vib = intent.getStringExtra("vib") ?: "normal"
                sendNotificationToWatch(id, pkg, app, summary, body, vib)
            }
            ACTION_REMOVE_NOTIF -> {
                val id = intent.getIntExtra("id", 0)
                bleManager.sendNotificationXml("<removed><id>$id</id></removed>")
            }
            ACTION_FIND_WATCH -> {
                sendNotificationToWatch(
                    id = 777777,
                    pkg = packageName,
                    app = "AsteroidSync+",
                    summary = "Find My Watch",
                    body = "Your phone is looking for your watch!",
                    vib = "ringtone"
                )
                LinkRepository.showToast("Vibrating watch...")
            }
            ACTION_SCREENSHOT -> {
                screenshotExpectedSize = 0
                screenshotReceived = 0
                LinkRepository.update { it.copy(screenshotDownloading = true, screenshotProgress = 0f) }
                bleManager.requestScreenshot()
                LinkRepository.showToast("Requesting watch screenshot...")
            }
            ACTION_RENAME_WATCH -> {
                val newName = intent.getStringExtra("name").orEmpty().trim()
                if (newName.isNotEmpty() && bleManager.isBridgeReady()) {
                    val msg = JSONObject().put("type", "rename").put("name", newName).toString()
                    bleManager.sendBridgeJson(msg)
                }
            }
            ACTION_INPUT_RESPONSE -> {
                val reqId = intent.getIntExtra("id", 0)
                val status = intent.getStringExtra("status") ?: "cancelled"
                val value = intent.getStringExtra("value").orEmpty()
                if (bleManager.isBridgeReady() && reqId > 0) {
                    val msg = JSONObject()
                        .put("type", "input_res")
                        .put("id", reqId)
                        .put("status", status)
                        .put("value", value)
                        .toString()
                    bleManager.sendBridgeJson(msg)
                }
                LinkRepository.update { it.copy(pendingInput = null) }
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(INPUT_NOTIF_ID)
            }
            ACTION_SYNC_WEATHER -> syncWeatherNow()
            else -> {
                if (!userDisconnected && AsteroidLinkApp.instance.prefs.state.value.watchMac.isNotBlank()) {
                    connectSavedWatch(direct = false)
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        stopBleScan()
        detachMediaSessions()
        restoreRingerIfNeeded()
        runCatching { unregisterReceiver(btStateReceiver) }
        bleManager.abortQueue()
        bleManager.close()
        scope.cancel()
    }

    private fun hasBtConnectPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasBtScanPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
    }

    private fun getBluetoothAdapter(): BluetoothAdapter? {
        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return bm?.adapter
    }

    @SuppressLint("MissingPermission")
    private fun connectSavedWatch(direct: Boolean) {
        val mac = AsteroidLinkApp.instance.prefs.state.value.watchMac
        if (mac.isBlank() || !hasBtConnectPermission()) return
        val adapter = getBluetoothAdapter() ?: return
        if (!adapter.isEnabled) {
            LinkRepository.update { it.copy(status = ConnectionStatus.DISCONNECTED, statusDetail = "Bluetooth off") }
            return
        }

        val device: BluetoothDevice = runCatching { adapter.getRemoteDevice(mac) }.getOrNull() ?: return

        // Cancel any stuck passive autoConnect before a direct reconnect
        if (direct) {
            bleManager.abortQueue()
            if (bleManager.isConnected) {
                performManualSync()
                return
            }
        } else if (bleManager.isConnected) {
            return
        }

        LinkRepository.update {
            it.copy(
                status = ConnectionStatus.CONNECTING,
                statusDetail = if (direct) "Connecting directly..." else "Waiting for watch..."
            )
        }
        updateForegroundNotification("Connecting to ${AsteroidLinkApp.instance.prefs.state.value.watchName}...")

        if (device.bondState == BluetoothDevice.BOND_NONE) {
            runCatching { device.createBond() }
        }

        val req = bleManager.connect(device)
            .useAutoConnect(!direct)
            .retry(3, 300)
        if (direct) {
            req.timeout(12_000)
        } else {
            req.timeout(0)
        }
        req.fail { _, status ->
            Log.w(TAG, "Connect failed (direct=$direct, status=$status)")
            // Auto-clear stale Android GATT cache on common Android 12-15 reconnect & service-mismatch errors
            if (status == 133 || status == 8 || status == 19 || status == -1 || status == -2) {
                bleManager.clearGattCache()
            }
            if (!userDisconnected) {
                scheduleSmartReconnect()
            }
        }.enqueue()
    }

    private fun scheduleSmartReconnect() {
        mainHandler.removeCallbacksAndMessages(RECONNECT_TOKEN)
        retryCount++
        val delayMs = when {
            retryCount <= 2 -> 3_000L
            retryCount <= 5 -> 8_000L
            else -> 20_000L
        }
        LinkRepository.update {
            it.copy(
                status = ConnectionStatus.DISCONNECTED,
                statusDetail = "Reconnecting in ${delayMs / 1000}s..."
            )
        }
        mainHandler.postAtTime({
            if (!userDisconnected) {
                // Alternate direct + passive autoConnect so Android wakes immediately when watch boots
                connectSavedWatch(direct = retryCount % 2 == 1)
            }
        }, RECONNECT_TOKEN, android.os.SystemClock.uptimeMillis() + delayMs)
    }

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        if (!hasBtScanPermission() || !hasBtConnectPermission()) {
            LinkRepository.showToast("Bluetooth permissions required")
            return
        }
        val adapter = getBluetoothAdapter() ?: return
        if (!adapter.isEnabled) {
            LinkRepository.showToast("Turn on Bluetooth first")
            return
        }
        stopBleScan()

        val found = LinkedHashMap<String, DiscoveredWatch>()
        // Include already-bonded watches ONLY if they expose an AsteroidOS UUID or codename (excludes Wear OS watches)
        val asteroidCodenames = setOf(
            "anthias", "aurora", "bass", "beluga", "catfish", "dory", "firefish",
            "harmony", "hoki", "inharmony", "koi", "lenok", "minnow", "mooneye",
            "narwhal", "nemo", "pike", "ray", "rinato", "rubyfish", "sawfish",
            "skipjack", "smelt", "sparrow", "sprat", "sturgeon", "swift", "tetra",
            "triggerfish", "tunny", "wren"
        )
        runCatching {
            adapter.bondedDevices?.forEach { dev ->
                val name = dev.name ?: return@forEach
                val lower = name.lowercase().trim()
                val hasAsteroidUuid = dev.uuids?.any {
                    it.uuid.toString().lowercase().endsWith("00a57e401d05")
                } == true
                val matchesCodename = asteroidCodenames.any { lower == it || lower.contains("asteroid") }
                if (hasAsteroidUuid || matchesCodename) {
                    val slug = LinkRepository.resolveWatchModelSlug(name)
                    found[dev.address] = DiscoveredWatch(dev.address, name, slug, -55)
                }
            }
        }
        LinkRepository.update { it.copy(isScanning = true, discoveredWatches = found.values.toList()) }

        val scanner = adapter.bluetoothLeScanner ?: return
        val filters = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(AsteroidUuids.SERVICE_FILTER)).build()
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val name = result.scanRecord?.deviceName ?: dev.name ?: "AsteroidOS Watch"
                val slug = LinkRepository.resolveWatchModelSlug(name)
                found[dev.address] = DiscoveredWatch(dev.address, name, slug, result.rssi)
                LinkRepository.update { it.copy(discoveredWatches = found.values.toList()) }
            }
        }

        runCatching { scanner.startScan(filters, settings, scanCallback) }
        mainHandler.postDelayed({ stopBleScan() }, 12_000)
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        val cb = scanCallback ?: return
        scanCallback = null
        if (hasBtScanPermission()) {
            runCatching { getBluetoothAdapter()?.bluetoothLeScanner?.stopScan(cb) }
        }
        LinkRepository.update { it.copy(isScanning = false) }
    }

    // --- ConnectionObserver ---

    override fun onDeviceConnecting(device: BluetoothDevice) {
        LinkRepository.update { it.copy(status = ConnectionStatus.CONNECTING, statusDetail = "Connecting...") }
    }

    override fun onDeviceConnected(device: BluetoothDevice) {
        LinkRepository.update { it.copy(status = ConnectionStatus.CONNECTING, statusDetail = "Discovering services...") }
    }

    override fun onDeviceFailedToConnect(device: BluetoothDevice, reason: Int) {
        Log.w(TAG, "onDeviceFailedToConnect reason=$reason")
        if (reason == -2 || reason == 133 || reason == 8 || reason == 19) {
            bleManager.clearGattCache()
        }
        if (!userDisconnected) scheduleSmartReconnect()
    }

    override fun onDeviceReady(device: BluetoothDevice) {
        retryCount = 0
        mainHandler.removeCallbacksAndMessages(RECONNECT_TOKEN)
        val now = System.currentTimeMillis()
        LinkRepository.update {
            it.copy(
                status = ConnectionStatus.CONNECTED,
                statusDetail = "Connected",
                lastSyncMillis = now
            )
        }
        updateForegroundNotification("Connected to ${AsteroidLinkApp.instance.prefs.state.value.watchName}")

        val prefs = AsteroidLinkApp.instance.prefs.state.value
        if (prefs.autoTimeSync) bleManager.syncTime()
        if (prefs.silencePhoneOnConnect) applySilentPhoneMode()
        attachMediaSessions()
        syncWeatherNow()
        pushPhoneBatteryIfEnabled(null)
    }

    override fun onDeviceDisconnecting(device: BluetoothDevice) {}

    override fun onDeviceDisconnected(device: BluetoothDevice, reason: Int) {
        detachMediaSessions()
        restoreRingerIfNeeded()
        LinkRepository.update {
            it.copy(
                status = ConnectionStatus.DISCONNECTED,
                statusDetail = if (userDisconnected) "Disconnected" else "Watch offline",
                watchBattery = -1,
                bridgeSupported = false
            )
        }
        updateForegroundNotification("Disconnected")
        if (!userDisconnected) scheduleSmartReconnect()
    }

    // --- LinkBleManager.Callbacks ---

    override fun onBatteryUpdated(level: Int) {
        LinkRepository.update { it.copy(watchBattery = level) }
        val name = AsteroidLinkApp.instance.prefs.state.value.watchName
        updateForegroundNotification("$name • $level%")
    }

    override fun onMtuUpdated(mtu: Int) {
        LinkRepository.update { it.copy(negotiatedMtu = mtu) }
    }

    override fun onBridgeAvailabilityChanged(available: Boolean) {
        LinkRepository.update { it.copy(bridgeSupported = available) }
        if (available) pushPhoneBatteryIfEnabled(null)
    }

    override fun onWriteFailure(status: Int) {
        Log.w(TAG, "BLE write failure: $status")
    }

    override fun onMediaCommand(data: ByteArray) {
        if (data.isEmpty()) return
        val ctrl = activeMediaController ?: return
        when (data[0].toInt()) {
            0 -> ctrl.transportControls.skipToPrevious()
            1 -> ctrl.transportControls.skipToNext()
            2 -> ctrl.transportControls.play()
            3 -> ctrl.transportControls.pause()
            4 -> if (data.size >= 2) {
                val vol = data[1].toInt().and(0xFF)
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val target = ((vol / 100.0) * max).toInt().coerceIn(0, max)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                lastMediaVolume = vol
            }
        }
    }

    override fun onNotificationFeedback(data: ByteArray) {
        // Future: handle watch-side dismiss / quick-reply XML
        Log.d(TAG, "Notification feedback: ${String(data)}")
    }

    override fun onScreenshotChunk(data: ByteArray) {
        if (screenshotExpectedSize == 0 && data.size == 4) {
            val size = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).int
            if (size in 1..(10 * 1024 * 1024)) {
                screenshotExpectedSize = size
                screenshotBytes = ByteArray(size)
                screenshotReceived = 0
                LinkRepository.update { it.copy(screenshotDownloading = true, screenshotProgress = 0.01f) }
            }
            return
        }
        if (screenshotExpectedSize <= 0) return
        val remaining = screenshotExpectedSize - screenshotReceived
        val toCopy = minOf(data.size, remaining)
        if (toCopy > 0) {
            System.arraycopy(data, 0, screenshotBytes, screenshotReceived, toCopy)
            screenshotReceived += toCopy
            LinkRepository.update {
                it.copy(screenshotProgress = screenshotReceived.toFloat() / screenshotExpectedSize.toFloat())
            }
        }
        if (screenshotReceived >= screenshotExpectedSize) {
            val finished = screenshotBytes
            screenshotExpectedSize = 0
            screenshotReceived = 0
            screenshotBytes = ByteArray(0)
            LinkRepository.update { it.copy(screenshotDownloading = false, screenshotProgress = 0f) }
            saveScreenshotToGallery(finished)
        }
    }

    override fun onBridgePacket(json: String) {
        val prefs = AsteroidLinkApp.instance.prefs.state.value
        runCatching {
            val obj = JSONObject(json)
            when (obj.optString("type")) {
                "http_req" -> {
                    if (!prefs.httpProxyEnabled) {
                        val err = JSONObject()
                            .put("type", "http_res")
                            .put("id", obj.optInt("id"))
                            .put("status", 403)
                            .put("error", "HTTP proxy disabled on phone")
                        bleManager.sendBridgeJson(err.toString())
                        return
                    }
                    handleHttpProxyRequest(obj.optInt("id"), obj.optString("url"))
                }
                "watch_temp" -> {
                    val tempC = obj.optDouble("temp_c", Double.NaN)
                    if (!tempC.isNaN()) {
                        val display = if (prefs.weatherCelsius) {
                            "${Math.round(tempC)}°C"
                        } else {
                            "${Math.round(tempC * 9.0 / 5.0 + 32.0)}°F"
                        }
                        LinkRepository.update { it.copy(watchTempDisplay = display) }
                    }
                }
                "input_req" -> {
                    val reqId = obj.optInt("id", 0)
                    val app = obj.optString("app", "Watch App").take(64)
                    val title = obj.optString("title", "Enter Text").take(96)
                    val hint = obj.optString("hint", "").take(200)
                    val rawUrl = obj.optString("hint_url", "").trim()
                    val safeUrl = if (rawUrl.startsWith("https://") || rawUrl.startsWith("http://")) rawUrl else ""
                    val linkLabel = obj.optString("hint_link_label", "").ifBlank { "Open Setup Link" }.take(48)
                    val secret = obj.optBoolean("secret", false)
                    val pending = PendingPhoneInput(
                        id = reqId,
                        app = app,
                        title = title,
                        hint = hint,
                        hintUrl = safeUrl,
                        hintLinkLabel = linkLabel,
                        secret = secret
                    )
                    LinkRepository.update { it.copy(pendingInput = pending) }
                    postInputRequestNotification(pending)
                }
                "input_cancel" -> {
                    val reqId = obj.optInt("id", 0)
                    val cur = LinkRepository.runtime.value.pendingInput
                    if (cur != null && (reqId == 0 || cur.id == reqId)) {
                        LinkRepository.update { it.copy(pendingInput = null) }
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                        nm?.cancel(INPUT_NOTIF_ID)
                        LinkRepository.showToast("Input cancelled on watch")
                    }
                }
                "find_phone" -> {
                    if (prefs.findMyPhoneEnabled) triggerFindPhoneRing()
                }
                "toggle_dnd" -> {
                    if (prefs.twoWayDndSync) togglePhoneDnd()
                }
            }
        }
    }

    // --- BLE Bridge Helpers ---

    private fun handleHttpProxyRequest(reqId: Int, url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val fastBurst = AsteroidLinkApp.instance.prefs.state.value.fastBurstMode
        if (fastBurst) {
            mainHandler.removeCallbacksAndMessages(BURST_DROP_TOKEN)
            bleManager.setHighSpeedPriority(true)
        }
        scope.launch {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "AsteroidLink/1.0")
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    val rawBytes = resp.body?.bytes()?.take(MAX_PROXY_BODY)?.toByteArray() ?: ByteArray(0)
                    val compressed = qCompress(rawBytes)
                    val useCompressed = compressed.size < rawBytes.size
                    val wireBytes = if (useCompressed) compressed else rawBytes
                    val b64 = Base64.encodeToString(wireBytes, Base64.NO_WRAP)
                    val resObj = JSONObject()
                        .put("type", "http_res")
                        .put("id", reqId)
                        .put("status", resp.code)
                        .put("content_type", resp.header("Content-Type") ?: "application/json")
                        .put("encoding", if (useCompressed) "qzip" else "raw")
                        .put("body_b64", b64)
                    bleManager.sendBridgeJson(resObj.toString())
                    LinkRepository.update {
                        it.copy(
                            proxyRequestsToday = it.proxyRequestsToday + 1,
                            proxyBytesToday = it.proxyBytesToday + wireBytes.size
                        )
                    }
                }
            } catch (e: Exception) {
                val errObj = JSONObject()
                    .put("type", "http_res")
                    .put("id", reqId)
                    .put("status", 0)
                    .put("error", e.message ?: "Network error")
                bleManager.sendBridgeJson(errObj.toString())
            } finally {
                if (fastBurst) {
                    mainHandler.postAtTime(
                        { bleManager.setHighSpeedPriority(false) },
                        BURST_DROP_TOKEN,
                        android.os.SystemClock.uptimeMillis() + 2_500L
                    )
                }
            }
        }
    }

    /** Produces Qt qUncompress()-compatible format: 4-byte BE uncompressed length + zlib stream. */
    private fun qCompress(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size / 3 + 16)
        // 4-byte big-endian original length
        out.write((input.size ushr 24) and 0xFF)
        out.write((input.size ushr 16) and 0xFF)
        out.write((input.size ushr 8) and 0xFF)
        out.write(input.size and 0xFF)
        val buf = ByteArray(4096)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            if (count > 0) out.write(buf, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun pushPhoneBatteryIfEnabled(batteryIntent: Intent?) {
        if (!bleManager.isBridgeReady()) return
        if (!AsteroidLinkApp.instance.prefs.state.value.phoneStatusSync) return
        val i = batteryIntent ?: registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else return
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val payload = JSONObject()
            .put("type", "phone_battery")
            .put("level", pct)
            .put("charging", charging)
            .toString()
        bleManager.sendBridgeJson(payload)
    }

    private fun triggerFindPhoneRing() {
        runCatching {
            val current = activeFindPhoneRingtone
            if (current != null && current.isPlaying) {
                mainHandler.removeCallbacksAndMessages(FIND_PHONE_STOP_TOKEN)
                current.stop()
                activeFindPhoneRingtone = null
                LinkRepository.showToast("Stopped Find My Phone ring")
                return
            }
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = RingtoneManager.getRingtone(applicationContext, uri)
            activeFindPhoneRingtone = ringtone
            ringtone?.play()
            mainHandler.removeCallbacksAndMessages(FIND_PHONE_STOP_TOKEN)
            mainHandler.postAtTime(
                {
                    runCatching { activeFindPhoneRingtone?.stop() }
                    activeFindPhoneRingtone = null
                },
                FIND_PHONE_STOP_TOKEN,
                android.os.SystemClock.uptimeMillis() + 15_000L
            )
        }
    }

    private fun togglePhoneDnd() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        val next = if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        } else {
            NotificationManager.INTERRUPTION_FILTER_ALL
        }
        nm.setInterruptionFilter(next)
    }

    // --- Stock AsteroidOS Feature Syncs ---

    private fun performManualSync() {
        if (!bleManager.isConnected) {
            connectSavedWatch(direct = true)
            return
        }
        if (AsteroidLinkApp.instance.prefs.state.value.autoTimeSync) {
            bleManager.syncTime()
        }
        syncWeatherNow()
        pushPhoneBatteryIfEnabled(null)
        if (bleManager.isBridgeReady()) {
            bleManager.sendBridgeJson(JSONObject().put("type", "sync_req").toString())
        }
        LinkRepository.update { it.copy(lastSyncMillis = System.currentTimeMillis()) }
        LinkRepository.showToast("Synced time, weather & watch temp")
    }

    private fun sendNotificationToWatch(
        id: Int,
        pkg: String,
        app: String,
        summary: String,
        body: String,
        vib: String
    ) {
        if (!bleManager.isConnected) return
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val xml = buildString {
            append("<insert><id>").append(id).append("</id>")
            if (pkg.isNotEmpty()) append("<pn>").append(esc(pkg)).append("</pn>")
            if (vib.isNotEmpty()) append("<vb>").append(esc(vib)).append("</vb>")
            if (app.isNotEmpty()) append("<an>").append(esc(app)).append("</an>")
            if (summary.isNotEmpty()) append("<su>").append(esc(summary)).append("</su>")
            if (body.isNotEmpty()) append("<bo>").append(esc(body)).append("</bo>")
            append("</insert>")
        }
        bleManager.sendNotificationXml(xml)
    }

    private fun syncWeatherNow() {
        if (!bleManager.isConnected) return
        val prefs = AsteroidLinkApp.instance.prefs.state.value
        scope.launch {
            try {
                val (lat, lon) = resolveCoordinates(prefs.weatherAutoLocation, prefs.weatherLat, prefs.weatherLon)
                val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=5&timezone=auto"
                val req = Request.Builder().url(url).build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string() ?: return@use
                    val daily = JSONObject(body).getJSONObject("daily")
                    val codes = daily.getJSONArray("weather_code")
                    val maxArr = daily.getJSONArray("temperature_2m_max")
                    val minArr = daily.getJSONArray("temperature_2m_min")

                    val ids = ByteArray(10)
                    val maxTemps = ByteArray(10)
                    val minTemps = ByteArray(10)

                    for (i in 0 until minOf(5, codes.length())) {
                        val owmId = wmoToOwm(codes.getInt(i))
                        val maxK = Math.round(maxArr.getDouble(i) + 273.15).toInt()
                        val minK = Math.round(minArr.getDouble(i) + 273.15).toInt()
                        ids[2 * i] = (owmId shr 8).toByte()
                        ids[2 * i + 1] = owmId.toByte()
                        maxTemps[2 * i] = (maxK shr 8).toByte()
                        maxTemps[2 * i + 1] = maxK.toByte()
                        minTemps[2 * i] = (minK shr 8).toByte()
                        minTemps[2 * i + 1] = minK.toByte()
                    }
                    bleManager.sendWeather(prefs.weatherCity, ids, minTemps, maxTemps)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Open-Meteo weather sync skipped: ${e.message}")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun resolveCoordinates(auto: Boolean, fallbackLat: Float, fallbackLon: Float): Pair<Float, Float> {
        if (!auto) return fallbackLat to fallbackLon
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return fallbackLat to fallbackLon
        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return fallbackLat to fallbackLon
        var best: Location? = null
        for (provider in lm.getProviders(true)) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) best = loc
        }
        return if (best != null) best.latitude.toFloat() to best.longitude.toFloat() else fallbackLat to fallbackLon
    }

    private fun wmoToOwm(wmo: Int): Int = when (wmo) {
        0 -> 800
        1, 2 -> 801
        3 -> 804
        45, 48 -> 741
        51, 53, 55, 56, 57 -> 300
        61, 63, 65, 66, 67, 80, 81, 82 -> 500
        71, 73, 75, 77, 85, 86 -> 600
        95, 96, 99 -> 200
        else -> 802
    }

    private fun attachMediaSessions() {
        runCatching {
            val mgr = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            mediaSessionManager = mgr
            val cn = ComponentName(this, LinkNotificationListener::class.java)
            mgr.addOnActiveSessionsChangedListener(activeSessionsListener, cn)
            attachMediaController(mgr.getActiveSessions(cn).firstOrNull())
        }
    }

    private fun attachMediaController(controller: MediaController?) {
        activeMediaController?.unregisterCallback(mediaCallback)
        activeMediaController = controller
        controller?.registerCallback(mediaCallback, mainHandler)
        controller?.let {
            pushMediaMetadata(it.metadata)
            bleManager.sendMediaPlaying(it.playbackState?.state == PlaybackState.STATE_PLAYING)
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                bleManager.sendMediaVolume((cur * 100) / max)
            }
        }
    }

    private fun pushMediaMetadata(metadata: MediaMetadata?) {
        if (metadata == null) return
        bleManager.sendMediaTitle(metadata.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty())
        bleManager.sendMediaArtist(metadata.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty())
        bleManager.sendMediaAlbum(metadata.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty())
    }

    private fun detachMediaSessions() {
        runCatching {
            activeMediaController?.unregisterCallback(mediaCallback)
            activeMediaController = null
            mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        }
    }

    private fun applySilentPhoneMode() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        if (previousRingerMode == null) {
            previousRingerMode = am.ringerMode
        }
        runCatching { am.ringerMode = AudioManager.RINGER_MODE_SILENT }
    }

    private fun restoreRingerIfNeeded() {
        val prev = previousRingerMode ?: return
        previousRingerMode = null
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching { am.ringerMode = prev }
    }

    private fun saveScreenshotToGallery(bytes: ByteArray) {
        scope.launch {
            runCatching {
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "Asteroid_$ts.jpg")
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AsteroidLink")
                    }
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    LinkRepository.showToast("Watch screenshot saved to Gallery")
                }
            }.onFailure {
                LinkRepository.showToast("Failed to save screenshot")
            }
        }
    }

    private fun schedulePeriodicSync() {
        mainHandler.postDelayed(object : Runnable {
            override fun run() {
                if (bleManager.isConnected) {
                    syncWeatherNow()
                    pushPhoneBatteryIfEnabled(null)
                }
                mainHandler.postDelayed(this, 30 * 60 * 1000L)
            }
        }, 30 * 60 * 1000L)
    }

    private fun postInputRequestNotification(req: PendingPhoneInput) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val ch = NotificationChannel(INPUT_CHANNEL_ID, "Watch Input Requests", NotificationManager.IMPORTANCE_HIGH)
        ch.description = "Prompts when a watch app requests text or API key entry on your phone"
        nm.createNotificationChannel(ch)

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(this, INPUT_NOTIF_ID, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notif = NotificationCompat.Builder(this, INPUT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setContentTitle("${req.app} needs input")
            .setContentText("Tap to enter ${req.title}")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(INPUT_NOTIF_ID, notif)
    }

    private fun createNotificationChannel() {
        val ch = NotificationChannel(CHANNEL_ID, "AsteroidSync+ Connection", NotificationManager.IMPORTANCE_LOW)
        ch.description = "Keeps your AsteroidOS watch connected over BLE"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(ch)
    }

    private fun buildForegroundNotification(text: String) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setContentTitle("AsteroidSync+")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    private fun updateForegroundNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildForegroundNotification(text))
    }

    companion object {
        private const val TAG = "LinkForegroundService"
        private const val CHANNEL_ID = "asteroid_link_ble"
        private const val INPUT_CHANNEL_ID = "asteroid_link_input"
        private const val NOTIF_ID = 4201
        private const val INPUT_NOTIF_ID = 4202
        private const val MAX_PROXY_BODY = 512 * 1024
        private val RECONNECT_TOKEN = Any()
        private val BURST_DROP_TOKEN = Any()
        private val FIND_PHONE_STOP_TOKEN = Any()

        const val ACTION_CONNECT = "org.asteroidos.link.CONNECT"
        const val ACTION_DISCONNECT = "org.asteroidos.link.DISCONNECT"
        const val ACTION_SCAN_START = "org.asteroidos.link.SCAN_START"
        const val ACTION_SCAN_STOP = "org.asteroidos.link.SCAN_STOP"
        const val ACTION_SYNC_NOW = "org.asteroidos.link.SYNC_NOW"
        const val ACTION_SEND_NOTIF = "org.asteroidos.link.SEND_NOTIF"
        const val ACTION_REMOVE_NOTIF = "org.asteroidos.link.REMOVE_NOTIF"
        const val ACTION_FIND_WATCH = "org.asteroidos.link.FIND_WATCH"
        const val ACTION_SCREENSHOT = "org.asteroidos.link.SCREENSHOT"
        const val ACTION_RENAME_WATCH = "org.asteroidos.link.RENAME_WATCH"
        const val ACTION_INPUT_RESPONSE = "org.asteroidos.link.INPUT_RESPONSE"
        const val ACTION_SYNC_WEATHER = "org.asteroidos.link.SYNC_WEATHER"
        const val EXTRA_DIRECT = "direct"

        fun startAction(context: Context, action: String, block: Intent.() -> Unit = {}) {
            val intent = Intent(context, LinkForegroundService::class.java).apply {
                this.action = action
                block()
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun triggerReconnect(context: Context, direct: Boolean) {
            startAction(context, ACTION_CONNECT) { putExtra(EXTRA_DIRECT, direct) }
        }

        fun sendNotification(
            context: Context,
            id: Int,
            packageName: String,
            appName: String,
            summary: String,
            body: String,
            vibration: String = "normal"
        ) {
            startAction(context, ACTION_SEND_NOTIF) {
                putExtra("id", id)
                putExtra("pkg", packageName)
                putExtra("app", appName)
                putExtra("summary", summary)
                putExtra("body", body)
                putExtra("vib", vibration)
            }
        }

        fun removeNotification(context: Context, id: Int) {
            startAction(context, ACTION_REMOVE_NOTIF) { putExtra("id", id) }
        }
    }
}
