package org.asteroidos.link.store

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.asteroidos.link.AsteroidLinkApp
import org.asteroidos.link.ble.LinkRepository
import org.asteroidos.link.data.LinkSettingsState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class StoreArtifact(
    val url: String,
    val sha256: String = ""
)

data class StoreInstallFile(
    val src: String,
    val dest: String,
    val chmod: String = "644"
)

data class StoreInstallSpec(
    val checkPath: String,
    val files: List<StoreInstallFile>,
    val systemdUserService: String = ""
)

data class StoreItem(
    val id: String,
    val type: String,          // "app" | "watchface" | "plugin"
    val category: String,      // single or comma-separated keys, e.g. "retro, pop_culture"
    val name: String,
    val author: String,
    val license: String,
    val sourceUrl: String,
    val version: String,
    val sizeKb: Int,
    val requiresBridge: Boolean,
    val description: String,
    val changelog: String,
    val icon: String = "",
    val screenshots: List<String>,
    val arch: Map<String, StoreArtifact>,
    val install: StoreInstallSpec
) {
    val displayIconUrl: String
        get() = icon.ifBlank { screenshots.firstOrNull().orEmpty() }

    val categoryList: List<String>
        get() = category.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    fun hasCategory(key: String): Boolean = key.lowercase() in categoryList
}

data class WatchStoreUiState(
    val items: List<StoreItem> = emptyList(),
    val loadingCatalog: Boolean = false,
    val catalogError: String? = null,
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val transportLabel: String = "",
    val watchArch: String = "",
    val watchHost: String = "",
    val installedVersions: Map<String, String> = emptyMap(), // item.id -> version or "installed"
    val busyItemId: String? = null,
    val progressFraction: Float = 0f,
    val progressLabel: String = ""
)

object WatchStoreManager {

    private const val TAG = "WatchStoreManager"
    private const val CACHE_FILENAME = "watch_store_catalog_cache.json"
    private const val REMOTE_MANIFEST_PATH = "/home/ceres/.local/share/asteroid-store/installed.json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow(WatchStoreUiState())
    val state: StateFlow<WatchStoreUiState> = _state.asStateFlow()

    @Volatile
    private var transport: WatchTransport? = null
    private var healthJob: Job? = null

    private fun update(transform: (WatchStoreUiState) -> WatchStoreUiState) {
        _state.value = transform(_state.value)
    }

    fun isSafeGitHubUrl(url: String): Boolean {
        val u = url.trim().lowercase()
        return u.startsWith("https://github.com/") ||
            u.startsWith("https://raw.githubusercontent.com/") ||
            u.startsWith("https://objects.githubusercontent.com/")
    }

    /**
     * Loads catalog from local cache if fresh according to storeRefreshInterval,
     * otherwise refreshes from GitHub (including external asteroid-app.json manifests).
     */
    fun ensureCatalogLoaded(context: Context, forceRefresh: Boolean = false) {
        val prefs = AsteroidLinkApp.instance.prefs
        val settings = prefs.state.value
        val cacheFile = File(context.cacheDir, CACHE_FILENAME)

        // Load cached items immediately for instant UI
        if (_state.value.items.isEmpty() && cacheFile.exists()) {
            runCatching {
                val parsed = parseResolvedCatalogJson(cacheFile.readText())
                if (parsed.isNotEmpty()) {
                    update { it.copy(items = parsed, catalogError = null) }
                }
            }
        }

        val now = System.currentTimeMillis()
        val ageMs = now - settings.storeLastRefreshedMillis
        val intervalMs = when (settings.storeRefreshInterval) {
            "hourly" -> 3_600_000L
            "daily" -> 86_400_000L
            "manual" -> Long.MAX_VALUE
            else -> 86_400_000L
        }
        val needsNetwork = forceRefresh ||
            _state.value.items.isEmpty() ||
            (settings.storeRefreshInterval != "manual" && ageMs >= intervalMs)

        if (!needsNetwork) return

        scope.launch {
            update { it.copy(loadingCatalog = true, catalogError = null) }
            try {
                val url = settings.storeCatalogUrl.trim().ifEmpty { LinkSettingsState.DEFAULT_STORE_CATALOG_URL }
                if (!isSafeGitHubUrl(url)) {
                    error("Catalog URL must be a GitHub HTTPS URL")
                }
                val raw = httpGetString(url)
                val root = JSONObject(raw)
                val arr = root.optJSONArray("items") ?: JSONArray()

                // Resolve inline entries + external manifest_url pointers in parallel
                val deferred = (0 until arr.length()).map { idx ->
                    val entry = arr.getJSONObject(idx)
                    async {
                        val extUrl = entry.optString("manifest_url", "").trim()
                        if (extUrl.isNotEmpty()) {
                            if (!isSafeGitHubUrl(extUrl)) {
                                Log.w(TAG, "Skipping unsafe external manifest URL: $extUrl")
                                null
                            } else {
                                runCatching {
                                    val extJson = JSONObject(httpGetString(extUrl))
                                    parseStoreItem(extJson)
                                }.onFailure {
                                    Log.w(TAG, "Failed external manifest $extUrl: ${it.message}")
                                }.getOrNull()
                            }
                        } else {
                            runCatching { parseStoreItem(entry) }.getOrNull()
                        }
                    }
                }
                val resolved = deferred.awaitAll().filterNotNull()
                if (resolved.isEmpty()) error("Catalog returned 0 valid items")

                // Save resolved catalog to local cache
                cacheFile.writeText(serializeResolvedCatalog(resolved))
                prefs.update { it.copy(storeLastRefreshedMillis = System.currentTimeMillis()) }
                update { it.copy(items = resolved, loadingCatalog = false, catalogError = null) }
                if (forceRefresh) LinkRepository.showToast("Store catalog updated (${resolved.size} items)")
                // Re-scan installed state if watch is currently connected
                if (_state.value.connected) refreshWatchInstalledState()
            } catch (e: Exception) {
                Log.w(TAG, "Catalog fetch failed: ${e.message}")
                val fallback = if (_state.value.items.isEmpty()) builtInFallbackItems() else _state.value.items
                update {
                    it.copy(
                        items = fallback,
                        loadingCatalog = false,
                        catalogError = "Offline / fetch failed: ${e.message}"
                    )
                }
            }
        }
    }

    fun clearCache(context: Context) {
        File(context.cacheDir, CACHE_FILENAME).delete()
        AsteroidLinkApp.instance.prefs.update { it.copy(storeLastRefreshedMillis = 0L) }
        LinkRepository.showToast("Store cache cleared")
    }

    fun connectUsb(context: Context, device: UsbDevice) {
        scope.launch {
            disconnectInternal()
            update { it.copy(connecting = true) }
            try {
                val mgr = context.getSystemService(Context.USB_SERVICE) as UsbManager
                val adb = UsbAdbTransport(mgr, device)
                adb.connect()
                transport = adb
                probeConnectedWatch(adb)
                LinkRepository.showToast("Watch connected via USB (ADB)")
            } catch (e: Exception) {
                Log.e(TAG, "USB ADB connect failed", e)
                disconnectInternal()
                LinkRepository.showToast("USB ADB failed: ${e.message}")
            }
        }
    }

    fun connectWifi(host: String, password: String) {
        scope.launch {
            disconnectInternal()
            update { it.copy(connecting = true) }
            try {
                AsteroidLinkApp.instance.prefs.update { it.copy(storeLastWifiIp = host.trim()) }
                val ssh = WifiSshTransport(host = host.trim(), username = "root", password = password)
                ssh.connect()
                transport = ssh
                probeConnectedWatch(ssh)
                startHealthMonitor()
                LinkRepository.showToast("Watch connected via Wi-Fi (SSH)")
            } catch (e: Exception) {
                Log.e(TAG, "Wi-Fi SSH connect failed", e)
                disconnectInternal()
                LinkRepository.showToast("SSH failed: ${e.message}")
            }
        }
    }

    fun onUsbDetached() {
        if (transport is UsbAdbTransport) {
            scope.launch {
                disconnectInternal()
                LinkRepository.showToast("USB watch unplugged")
            }
        }
    }

    private fun startHealthMonitor() {
        healthJob?.cancel()
        healthJob = scope.launch {
            while (isActive) {
                delay(5000)
                val t = transport ?: break
                if (!t.isAlive) {
                    disconnectInternal()
                    LinkRepository.showToast("Watch Wi-Fi disconnected")
                    break
                }
            }
        }
    }

    fun disconnect() {
        scope.launch {
            disconnectInternal()
            LinkRepository.showToast("Watch installer disconnected")
        }
    }

    private fun disconnectInternal() {
        healthJob?.cancel()
        healthJob = null
        runCatching { transport?.close() }
        transport = null
        update {
            it.copy(
                connected = false,
                connecting = false,
                transportLabel = "",
                watchArch = "",
                watchHost = "",
                installedVersions = emptyMap()
            )
        }
    }

    private fun probeConnectedWatch(t: WatchTransport) {
        val probe = t.exec("uname -m && hostname").trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
        val arch = probe.getOrNull(0) ?: "armv7l"
        val host = probe.getOrNull(1) ?: "asteroid"
        update {
            it.copy(
                connected = true,
                connecting = false,
                transportLabel = t.label,
                watchArch = arch,
                watchHost = host
            )
        }
        refreshWatchInstalledState()
    }

    fun refreshWatchInstalledState() {
        val t = transport ?: return
        scope.launch {
            try {
                val manifestRaw = t.exec("cat $REMOTE_MANIFEST_PATH 2>/dev/null || echo '{}'").trim()
                val manifestObj = runCatching { JSONObject(manifestRaw) }.getOrDefault(JSONObject())
                val detected = mutableMapOf<String, String>()

                val catalogItems = _state.value.items.filterNot { it.sourceUrl == "unlisted" }
                val catalogIds = catalogItems.map { it.id }.toSet()

                // Reconstruct any installed items whose external manifest was deleted/moved (Zero-Orphan Receipts)
                val unlistedItems = mutableListOf<StoreItem>()
                manifestObj.keys().forEach { id ->
                    if (id !in catalogIds) {
                        val rec = manifestObj.optJSONObject(id)
                        if (rec != null) {
                            val checkPath = rec.optString("check_path", "")
                            val fArr = rec.optJSONArray("files") ?: JSONArray()
                            val files = (0 until fArr.length()).map { idx ->
                                val dest = fArr.optString(idx, "")
                                StoreInstallFile(src = dest.substringAfterLast('/'), dest = dest)
                            }.filter { it.dest.isNotBlank() }
                            if (checkPath.isNotBlank() && files.isNotEmpty()) {
                                unlistedItems.add(
                                    StoreItem(
                                        id = id,
                                        type = rec.optString("type", "app"),
                                        category = rec.optString("category", "tools"),
                                        name = rec.optString("name", id),
                                        author = rec.optString("author", "External"),
                                        license = "Unlisted",
                                        sourceUrl = "unlisted",
                                        version = rec.optString("version", "installed"),
                                        sizeKb = 0,
                                        requiresBridge = false,
                                        description = "Source unavailable (external manifest was removed or moved). You can still cleanly remove this item from your watch using the saved install receipt.",
                                        changelog = "",
                                        screenshots = emptyList(),
                                        arch = emptyMap(),
                                        install = StoreInstallSpec(
                                            checkPath = checkPath,
                                            files = files,
                                            systemdUserService = rec.optString("systemd_user_service", "")
                                        )
                                    )
                                )
                            }
                        }
                    }
                }

                val allItems = catalogItems + unlistedItems
                if (allItems.isNotEmpty()) {
                    // Check all check_paths in a single fast shell invocation
                    val script = buildString {
                        for (item in allItems) {
                            val p = item.install.checkPath.replace("'", "'\\''")
                            append("[ -e '$p' ] && echo 'FOUND:${item.id}'; ")
                        }
                    }
                    val out = t.exec(script)
                    for (line in out.lines()) {
                        if (line.startsWith("FOUND:")) {
                            val id = line.removePrefix("FOUND:").trim()
                            val rawEntry = manifestObj.opt(id)
                            val ver = when (rawEntry) {
                                is JSONObject -> rawEntry.optString("version", "installed").ifBlank { "installed" }
                                is String -> rawEntry.ifBlank { "installed" }
                                else -> "installed"
                            }
                            detected[id] = ver
                        }
                    }
                }
                // Only keep unlisted receipts that are actually still present on the watch
                val finalItems = catalogItems + unlistedItems.filter { it.id in detected }
                update { it.copy(items = finalItems, installedVersions = detected) }

                // Merge detected apps into phone's Watch App Backup if watch already has apps
                if (detected.isNotEmpty()) {
                    val prefs = AsteroidLinkApp.instance.prefs
                    val merged = prefs.state.value.storeBackupIds + detected.keys
                    prefs.update { it.copy(storeBackupIds = merged) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed probing installed watch apps: ${e.message}")
            }
        }
    }

    fun installItem(item: StoreItem) {
        scope.launch {
            installItemSync(item)
        }
    }

    fun restoreBackup() {
        scope.launch {
            val backupIds = AsteroidLinkApp.instance.prefs.state.value.storeBackupIds
            val installed = _state.value.installedVersions.keys
            val missing = _state.value.items
                .filter { it.id in backupIds && it.id !in installed }
                .sortedBy { if (it.id == "asteroid-linkd") 0 else 1 } // Always install asteroid-linkd first!
            if (missing.isEmpty()) {
                LinkRepository.showToast("All backed-up apps are already installed!")
                return@launch
            }
            var okCount = 0
            for (item in missing) {
                if (installItemSync(item)) okCount++
            }
            LinkRepository.showToast("Restored $okCount/${missing.size} apps to watch!")
        }
    }

    private fun installItemSync(item: StoreItem): Boolean {
        val t = transport
        if (t == null) {
            LinkRepository.showToast("Connect watch via USB or Wi-Fi first")
            return false
        }
        val watchArch = _state.value.watchArch.ifBlank { "armv7l" }
        val artifact = item.arch[watchArch] ?: item.arch["any"]
        if (artifact == null) {
            LinkRepository.showToast("No $watchArch build available for ${item.name}")
            return false
        }
        if (!isSafeGitHubUrl(artifact.url)) {
            LinkRepository.showToast("Blocked untrusted download URL")
            return false
        }

        update { it.copy(busyItemId = item.id, progressFraction = 0.08f, progressLabel = "Downloading ${item.name}...") }
        return try {
            val bytes = httpGetBytes(artifact.url)
            if (artifact.sha256.isNotBlank()) {
                val actual = sha256Hex(bytes)
                if (!actual.equals(artifact.sha256.trim(), ignoreCase = true)) {
                    error("SHA-256 mismatch! Expected ${artifact.sha256.take(12)}..., got ${actual.take(12)}...")
                }
            }

            val isTarGz = artifact.url.lowercase().endsWith(".tar.gz") || artifact.url.lowercase().endsWith(".tgz")
            val remoteTmp = if (isTarGz) "/tmp/asteroid-store-${item.id}.tar.gz" else "/tmp/asteroid-store-${item.id}.bin"

            update {
                it.copy(
                    progressFraction = 0.35f,
                    progressLabel = "Pushing over ${t.label} (${bytes.size / 1024} KB)..."
                )
            }
            t.pushFile(bytes, remoteTmp) { frac ->
                update { it.copy(progressFraction = 0.35f + frac * 0.40f) }
            }

            update { it.copy(progressFraction = 0.80f, progressLabel = "Installing on watch...") }
            val cmd = buildInstallCommand(item, remoteTmp, isTarGz)
            t.exec(cmd, timeoutMs = 30_000)

            // Update watch-side installed.json manifest with full uninstall receipt
            updateRemoteManifest(t, item, remove = false)

            // Update phone backup & local state
            val nextInstalled = _state.value.installedVersions + (item.id to item.version)
            val prefs = AsteroidLinkApp.instance.prefs
            prefs.update { it.copy(storeBackupIds = it.storeBackupIds + item.id) }

            update {
                it.copy(
                    installedVersions = nextInstalled,
                    busyItemId = null,
                    progressFraction = 1f,
                    progressLabel = ""
                )
            }
            LinkRepository.showToast("Installed ${item.name} ${item.version}")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Install failed for ${item.id}", e)
            update { it.copy(busyItemId = null, progressFraction = 0f, progressLabel = "") }
            LinkRepository.showToast("Install failed: ${e.message}")
            false
        }
    }

    fun removeItem(item: StoreItem) {
        val t = transport
        if (t == null) {
            LinkRepository.showToast("Connect watch via USB or Wi-Fi first")
            return
        }
        scope.launch {
            update { it.copy(busyItemId = item.id, progressFraction = 0.3f, progressLabel = "Removing ${item.name}...") }
            try {
                val sb = StringBuilder()
                if (item.install.systemdUserService.isNotBlank()) {
                    val svc = item.install.systemdUserService
                    sb.append("su - ceres -c 'export XDG_RUNTIME_DIR=/run/user/1000; systemctl --user disable --now $svc 2>/dev/null || true'; ")
                }
                for (f in item.install.files) {
                    val dest = f.dest.replace("'", "'\\''")
                    // Support removing both single files and app/watchface asset directories safely
                    sb.append("if [ -d '$dest' ]; then rm -rf '$dest'; else rm -f '$dest'; fi; ")
                }
                if (item.install.systemdUserService.isNotBlank()) {
                    sb.append("su - ceres -c 'export XDG_RUNTIME_DIR=/run/user/1000; systemctl --user daemon-reload' 2>/dev/null || true; ")
                }
                t.exec(sb.toString())
                updateRemoteManifest(t, item, remove = true)

                val nextInstalled = _state.value.installedVersions - item.id
                // If this was an unlisted/orphaned receipt, drop it from the store list now that it's removed
                val nextItems = if (item.sourceUrl == "unlisted") {
                    _state.value.items.filterNot { it.id == item.id }
                } else {
                    _state.value.items
                }
                val prefs = AsteroidLinkApp.instance.prefs
                prefs.update { it.copy(storeBackupIds = it.storeBackupIds - item.id) }

                update {
                    it.copy(
                        items = nextItems,
                        installedVersions = nextInstalled,
                        busyItemId = null,
                        progressFraction = 0f,
                        progressLabel = ""
                    )
                }
                LinkRepository.showToast("Removed ${item.name}")
            } catch (e: Exception) {
                Log.e(TAG, "Remove failed for ${item.id}", e)
                update { it.copy(busyItemId = null, progressFraction = 0f, progressLabel = "") }
                LinkRepository.showToast("Remove failed: ${e.message}")
            }
        }
    }

    private fun buildInstallCommand(item: StoreItem, remoteTmp: String, isTarGz: Boolean): String {
        val sb = StringBuilder()
        val stageDir = "/tmp/asteroid-stage-${item.id}"
        if (item.install.systemdUserService.isNotBlank()) {
            val svc = item.install.systemdUserService
            sb.append("su - ceres -c 'export XDG_RUNTIME_DIR=/run/user/1000; systemctl --user stop $svc 2>/dev/null || true'; ")
        }
        if (isTarGz) {
            sb.append("rm -rf '$stageDir' && mkdir -p '$stageDir' && tar -xzf '$remoteTmp' -C '$stageDir' && ")
        }
        for (f in item.install.files) {
            val dest = f.dest.replace("'", "'\\''")
            val parent = dest.substringBeforeLast('/', "/tmp")
            val srcPath = if (isTarGz) "$stageDir/${f.src}" else remoteTmp
            sb.append("if [ -d '$srcPath' ]; then rm -rf '$dest' && mkdir -p '$dest' && cp -r '$srcPath'/. '$dest'/; else mkdir -p '$parent' && cp '$srcPath' '$dest' && chmod ${f.chmod} '$dest'; fi && ")
            if (dest.startsWith("/home/ceres/")) {
                sb.append("chown -R ceres:ceres '$dest' && ")
            }
        }
        sb.append("rm -rf '$stageDir' '$remoteTmp'")
        if (item.install.systemdUserService.isNotBlank()) {
            val svc = item.install.systemdUserService
            sb.append(" && su - ceres -c 'export XDG_RUNTIME_DIR=/run/user/1000; systemctl --user daemon-reload && systemctl --user enable --now $svc'")
        }
        return sb.toString()
    }

    private fun updateRemoteManifest(t: WatchTransport, item: StoreItem, remove: Boolean) {
        val currentRaw = t.exec("cat $REMOTE_MANIFEST_PATH 2>/dev/null || echo '{}'").trim()
        val obj = runCatching { JSONObject(currentRaw) }.getOrDefault(JSONObject())
        if (remove) {
            obj.remove(item.id)
        } else {
            val filesArr = JSONArray()
            item.install.files.forEach { filesArr.put(it.dest) }
            val receipt = JSONObject()
                .put("version", item.version)
                .put("name", item.name)
                .put("type", item.type)
                .put("category", item.category)
                .put("author", item.author)
                .put("check_path", item.install.checkPath)
                .put("systemd_user_service", item.install.systemdUserService)
                .put("files", filesArr)
            obj.put(item.id, receipt)
        }
        val escaped = obj.toString().replace("'", "'\\''")
        t.exec(
            "mkdir -p /home/ceres/.local/share/asteroid-store && " +
                "printf '%s' '$escaped' > $REMOTE_MANIFEST_PATH && " +
                "chown -R ceres:ceres /home/ceres/.local/share/asteroid-store"
        )
    }

    private fun httpGetString(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", "AsteroidSyncPlus/1.4.0").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    private fun httpGetBytes(url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", "AsteroidSyncPlus/1.4.0").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            return resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun parseStoreItem(o: JSONObject): StoreItem {
        val shots = mutableListOf<String>()
        val sArr = o.optJSONArray("screenshots")
        if (sArr != null) {
            for (i in 0 until sArr.length()) {
                val u = sArr.optString(i, "").trim()
                if (isSafeGitHubUrl(u)) shots.add(u)
            }
        }
        val archMap = mutableMapOf<String, StoreArtifact>()
        val aObj = o.optJSONObject("arch")
        if (aObj != null) {
            aObj.keys().forEach { k ->
                val ao = aObj.optJSONObject(k)
                if (ao != null) {
                    val u = ao.optString("url", "").trim()
                    if (u.isNotEmpty()) archMap[k] = StoreArtifact(u, ao.optString("sha256", ""))
                }
            }
        }
        val instObj = o.optJSONObject("install") ?: JSONObject()
        val files = mutableListOf<StoreInstallFile>()
        val fArr = instObj.optJSONArray("files")
        if (fArr != null) {
            for (i in 0 until fArr.length()) {
                val fo = fArr.getJSONObject(i)
                files.add(
                    StoreInstallFile(
                        src = fo.getString("src"),
                        dest = fo.getString("dest"),
                        chmod = fo.optString("chmod", "644")
                    )
                )
            }
        }
        val catArr = o.optJSONArray("categories")
        val parsedCategory = if (catArr != null && catArr.length() > 0) {
            (0 until catArr.length()).mapNotNull { idx -> catArr.optString(idx, "").trim().takeIf { it.isNotEmpty() } }
                .joinToString(", ")
        } else {
            o.optString("category", "tools")
        }
        val parsedIcon = o.optString("icon", "").trim().takeIf { it.isNotEmpty() && isSafeGitHubUrl(it) } ?: ""
        return StoreItem(
            id = o.getString("id"),
            type = o.optString("type", "app"),
            category = parsedCategory,
            name = o.getString("name"),
            author = o.optString("author", "Community"),
            license = o.optString("license", "GPL-3.0"),
            sourceUrl = o.optString("source_url", ""),
            version = o.optString("version", "v1.0.0"),
            sizeKb = o.optInt("size_kb", 0),
            requiresBridge = o.optBoolean("requires_bridge", false),
            description = o.optString("description", ""),
            changelog = o.optString("changelog", ""),
            icon = parsedIcon,
            screenshots = shots,
            arch = archMap,
            install = StoreInstallSpec(
                checkPath = instObj.optString("check_path", files.firstOrNull()?.dest ?: ""),
                files = files,
                systemdUserService = instObj.optString("systemd_user_service", "")
            )
        )
    }

    private fun serializeResolvedCatalog(items: List<StoreItem>): String {
        val arr = JSONArray()
        for (it in items) {
            val o = JSONObject()
                .put("id", it.id)
                .put("type", it.type)
                .put("category", it.category)
                .put("name", it.name)
                .put("author", it.author)
                .put("license", it.license)
                .put("source_url", it.sourceUrl)
                .put("version", it.version)
                .put("size_kb", it.sizeKb)
                .put("requires_bridge", it.requiresBridge)
                .put("description", it.description)
                .put("changelog", it.changelog)
                .put("icon", it.icon)
            val sArr = JSONArray()
            it.screenshots.forEach { s -> sArr.put(s) }
            o.put("screenshots", sArr)
            val aObj = JSONObject()
            it.arch.forEach { (k, v) ->
                aObj.put(k, JSONObject().put("url", v.url).put("sha256", v.sha256))
            }
            o.put("arch", aObj)
            val fArr = JSONArray()
            it.install.files.forEach { f ->
                fArr.put(JSONObject().put("src", f.src).put("dest", f.dest).put("chmod", f.chmod))
            }
            o.put(
                "install",
                JSONObject()
                    .put("check_path", it.install.checkPath)
                    .put("systemd_user_service", it.install.systemdUserService)
                    .put("files", fArr)
            )
            arr.put(o)
        }
        return JSONObject().put("items", arr).toString()
    }

    private fun parseResolvedCatalogJson(raw: String): List<StoreItem> {
        val arr = JSONObject(raw).optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            runCatching { parseStoreItem(arr.getJSONObject(i)) }.getOrNull()
        }
    }

    private fun builtInFallbackItems(): List<StoreItem> = listOf(
        StoreItem(
            id = "asteroid-linkd",
            type = "plugin",
            category = "helpers",
            name = "BLE Bridge Helper",
            author = "KeyDouCom",
            license = "GPL-3.0",
            sourceUrl = "https://github.com/KeyDouCom/AsteroidSyncPlus",
            version = "v1.3.4",
            sizeKb = 538,
            requiresBridge = false,
            description = "Lightweight drop-in background service running in user space (~/.local/bin). Unlocks BLE HTTP Data Proxy (watch Wi-Fi off), Remote Phone Input, and Phone Link with zero system modifications.",
            changelog = "Auto re-registers 0000a071 GATT service when bluetoothd restarts.",
            screenshots = emptyList(),
            arch = mapOf(
                "armv7l" to StoreArtifact(
                    url = "https://github.com/KeyDouCom/AsteroidSyncPlus/releases/download/v1.3.4/asteroid-linkd-armv7.tar.gz"
                )
            ),
            install = StoreInstallSpec(
                checkPath = "/home/ceres/.local/bin/asteroid-linkd",
                systemdUserService = "asteroid-linkd.service",
                files = listOf(
                    StoreInstallFile("asteroid-linkd", "/home/ceres/.local/bin/asteroid-linkd", "755"),
                    StoreInstallFile("asteroid-linkd.service", "/home/ceres/.config/systemd/user/asteroid-linkd.service", "644")
                )
            )
        ),
        StoreItem(
            id = "asteroid-phonelink",
            type = "app",
            category = "remotes",
            name = "Phone Link",
            author = "KeyDouCom",
            license = "GPL-3.0",
            sourceUrl = "https://github.com/KeyDouCom/AsteroidSyncPlus",
            version = "v1.3.4",
            sizeKb = 11,
            requiresBridge = true,
            description = "Matching Solar Ember wrist companion for AsteroidSync+. View live phone battery %, tap to Ring or Stop Ringing your phone, and toggle Phone Do Not Disturb.",
            changelog = "Tap Ring My Phone again to stop ringing; centered Solar Ember buttons.",
            screenshots = listOf(
                "https://raw.githubusercontent.com/KeyDouCom/AsteroidSyncPlus/main/docs/screenshots/phone-link-watch.png"
            ),
            arch = mapOf(
                "armv7l" to StoreArtifact(
                    url = "https://github.com/KeyDouCom/AsteroidSyncPlus/releases/download/v1.3.4/asteroid-phonelink-armv7.tar.gz"
                )
            ),
            install = StoreInstallSpec(
                checkPath = "/usr/bin/asteroid-phonelink",
                files = listOf(
                    StoreInstallFile("asteroid-phonelink", "/usr/bin/asteroid-phonelink", "755"),
                    StoreInstallFile("asteroid-phonelink.desktop", "/usr/share/applications/asteroid-phonelink.desktop", "644")
                )
            )
        )
    )
}
