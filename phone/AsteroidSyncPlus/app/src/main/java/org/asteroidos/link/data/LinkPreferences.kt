package org.asteroidos.link.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class NotificationHistoryItem(
    val timestamp: Long,
    val packageName: String,
    val appName: String,
    val summary: String,
    val body: String
)

data class LinkSettingsState(
    val watchMac: String = "",
    val watchName: String = "Asteroid Watch",
    val watchModel: String = "skipjack",
    // Notifications
    val muteAllNotifications: Boolean = false,
    val muteWhenPhoneUnlocked: Boolean = true,
    val quickReplies: Boolean = true,
    val allowAllApps: Boolean = true,
    val mutedPackages: Set<String> = emptySet(),
    val allowedPackages: Set<String> = emptySet(),
    val privatePackages: Set<String> = emptySet(),
    val appVibrations: Map<String, String> = emptyMap(), // package -> "normal" | "strong" | "none"
    // BLE Bridge
    val phoneStatusSync: Boolean = true,
    val httpProxyEnabled: Boolean = true,
    val fastBurstMode: Boolean = true,
    // Watch Tools -> Phone Controls
    val findMyPhoneEnabled: Boolean = true,
    val twoWayDndSync: Boolean = true,
    // Settings
    val autoTimeSync: Boolean = true,
    val incomingCallAlerts: Boolean = true,
    val silencePhoneOnConnect: Boolean = false,
    val weatherAutoLocation: Boolean = true,
    val weatherCelsius: Boolean = true,
    val weatherCity: String = "Auto GPS",
    val weatherLat: Float = 51.5074f,
    val weatherLon: Float = -0.1278f,
    val autoReconnectOnBoot: Boolean = true,
    // Watch Store
    val storeCatalogUrl: String = DEFAULT_STORE_CATALOG_URL,
    val storeRefreshInterval: String = "daily", // "hourly" | "daily" | "manual"
    val storeLastRefreshedMillis: Long = 0L,
    val storeBackupIds: Set<String> = emptySet(),
    val storeLastWifiIp: String = "192.168.0.47"
) {
    companion object {
        const val DEFAULT_STORE_CATALOG_URL =
            "https://raw.githubusercontent.com/KeyDouCom/AsteroidSyncPlus/main/catalog.json"
    }
}

class LinkPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("asteroid_link_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<LinkSettingsState> = _state.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<NotificationHistoryItem>> = _history.asStateFlow()

    private fun loadState(): LinkSettingsState {
        val vibJson = prefs.getString("app_vibrations", "{}") ?: "{}"
        val vibMap = mutableMapOf<String, String>()
        runCatching {
            val obj = JSONObject(vibJson)
            obj.keys().forEach { k -> vibMap[k] = obj.optString(k, "normal") }
        }
        return LinkSettingsState(
            watchMac = prefs.getString("watch_mac", "") ?: "",
            watchName = prefs.getString("watch_name", "Asteroid Watch") ?: "Asteroid Watch",
            watchModel = prefs.getString("watch_model", "skipjack") ?: "skipjack",
            muteAllNotifications = prefs.getBoolean("mute_all_notifs", false),
            muteWhenPhoneUnlocked = prefs.getBoolean("mute_unlocked", true),
            quickReplies = prefs.getBoolean("quick_replies", true),
            allowAllApps = prefs.getBoolean("allow_all_apps", true),
            mutedPackages = prefs.getStringSet("muted_pkgs", emptySet())?.toSet() ?: emptySet(),
            allowedPackages = prefs.getStringSet("allowed_pkgs", emptySet())?.toSet() ?: emptySet(),
            privatePackages = prefs.getStringSet("private_pkgs", emptySet())?.toSet() ?: emptySet(),
            appVibrations = vibMap,
            phoneStatusSync = prefs.getBoolean("phone_status_sync", true),
            httpProxyEnabled = prefs.getBoolean("http_proxy", true),
            fastBurstMode = prefs.getBoolean("fast_burst_mode", true),
            findMyPhoneEnabled = prefs.getBoolean("find_my_phone", true),
            twoWayDndSync = prefs.getBoolean("two_way_dnd", true),
            autoTimeSync = prefs.getBoolean("auto_time_sync", true),
            incomingCallAlerts = prefs.getBoolean("incoming_calls", true),
            silencePhoneOnConnect = prefs.getBoolean("silence_phone", false),
            weatherAutoLocation = prefs.getBoolean("weather_auto_loc", true),
            weatherCelsius = prefs.getBoolean("weather_celsius", true),
            weatherCity = prefs.getString("weather_city", "Auto GPS") ?: "Auto GPS",
            weatherLat = prefs.getFloat("weather_lat", 51.5074f),
            weatherLon = prefs.getFloat("weather_lon", -0.1278f),
            autoReconnectOnBoot = prefs.getBoolean("auto_reconnect_boot", true),
            storeCatalogUrl = prefs.getString("store_catalog_url", LinkSettingsState.DEFAULT_STORE_CATALOG_URL)
                ?: LinkSettingsState.DEFAULT_STORE_CATALOG_URL,
            storeRefreshInterval = prefs.getString("store_refresh_interval", "daily") ?: "daily",
            storeLastRefreshedMillis = prefs.getLong("store_last_refreshed", 0L),
            storeBackupIds = prefs.getStringSet("store_backup_ids", emptySet())?.toSet() ?: emptySet(),
            storeLastWifiIp = prefs.getString("store_last_wifi_ip", "192.168.0.47") ?: "192.168.0.47"
        )
    }

    fun update(transform: (LinkSettingsState) -> LinkSettingsState) {
        val next = transform(_state.value)
        _state.value = next
        val vibObj = JSONObject()
        next.appVibrations.forEach { (k, v) -> vibObj.put(k, v) }
        prefs.edit()
            .putString("watch_mac", next.watchMac)
            .putString("watch_name", next.watchName)
            .putString("watch_model", next.watchModel)
            .putBoolean("mute_all_notifs", next.muteAllNotifications)
            .putBoolean("mute_unlocked", next.muteWhenPhoneUnlocked)
            .putBoolean("quick_replies", next.quickReplies)
            .putBoolean("allow_all_apps", next.allowAllApps)
            .putStringSet("muted_pkgs", next.mutedPackages)
            .putStringSet("allowed_pkgs", next.allowedPackages)
            .putStringSet("private_pkgs", next.privatePackages)
            .putString("app_vibrations", vibObj.toString())
            .putBoolean("phone_status_sync", next.phoneStatusSync)
            .putBoolean("http_proxy", next.httpProxyEnabled)
            .putBoolean("fast_burst_mode", next.fastBurstMode)
            .putBoolean("find_my_phone", next.findMyPhoneEnabled)
            .putBoolean("two_way_dnd", next.twoWayDndSync)
            .putBoolean("auto_time_sync", next.autoTimeSync)
            .putBoolean("incoming_calls", next.incomingCallAlerts)
            .putBoolean("silence_phone", next.silencePhoneOnConnect)
            .putBoolean("weather_auto_loc", next.weatherAutoLocation)
            .putBoolean("weather_celsius", next.weatherCelsius)
            .putString("weather_city", next.weatherCity)
            .putFloat("weather_lat", next.weatherLat)
            .putFloat("weather_lon", next.weatherLon)
            .putBoolean("auto_reconnect_boot", next.autoReconnectOnBoot)
            .putString("store_catalog_url", next.storeCatalogUrl)
            .putString("store_refresh_interval", next.storeRefreshInterval)
            .putLong("store_last_refreshed", next.storeLastRefreshedMillis)
            .putStringSet("store_backup_ids", next.storeBackupIds)
            .putString("store_last_wifi_ip", next.storeLastWifiIp)
            .apply()
    }

    fun isPackageAllowed(packageName: String): Boolean {
        val s = _state.value
        return if (s.allowAllApps) {
            packageName !in s.mutedPackages
        } else {
            packageName in s.allowedPackages
        }
    }

    fun setPackageAllowed(packageName: String, allowed: Boolean) {
        update { s ->
            if (s.allowAllApps) {
                val nextMuted = if (allowed) s.mutedPackages - packageName else s.mutedPackages + packageName
                s.copy(mutedPackages = nextMuted)
            } else {
                val nextAllowed = if (allowed) s.allowedPackages + packageName else s.allowedPackages - packageName
                s.copy(allowedPackages = nextAllowed)
            }
        }
    }

    fun isPackagePrivate(packageName: String): Boolean {
        return packageName in _state.value.privatePackages
    }

    /** Cycles app notification mode: Full -> Private -> Off -> Full */
    fun cyclePackageMode(packageName: String): String {
        val allowed = isPackageAllowed(packageName)
        val priv = isPackagePrivate(packageName)
        return when {
            allowed && !priv -> {
                // Full -> Private
                update { s -> s.copy(privatePackages = s.privatePackages + packageName) }
                "private"
            }
            allowed && priv -> {
                // Private -> Off
                setPackageAllowed(packageName, false)
                update { s -> s.copy(privatePackages = s.privatePackages - packageName) }
                "off"
            }
            else -> {
                // Off -> Full
                setPackageAllowed(packageName, true)
                update { s -> s.copy(privatePackages = s.privatePackages - packageName) }
                "full"
            }
        }
    }

    fun setAllPackagesToMode(allPackages: List<String>, mode: String) {
        when (mode) {
            "full" -> update { s ->
                s.copy(
                    allowAllApps = true,
                    mutedPackages = emptySet(),
                    allowedPackages = emptySet(),
                    privatePackages = emptySet()
                )
            }
            "private" -> update { s ->
                s.copy(
                    allowAllApps = true,
                    mutedPackages = emptySet(),
                    allowedPackages = emptySet(),
                    privatePackages = allPackages.toSet()
                )
            }
            else -> update { s ->
                s.copy(
                    allowAllApps = false,
                    mutedPackages = emptySet(),
                    allowedPackages = emptySet(),
                    privatePackages = emptySet()
                )
            }
        }
    }

    fun setAllAppsAllowed(allowAll: Boolean) {
        update { s ->
            s.copy(
                allowAllApps = allowAll,
                mutedPackages = emptySet(),
                allowedPackages = emptySet(),
                privatePackages = emptySet()
            )
        }
    }

    fun getVibrationForApp(packageName: String): String {
        return _state.value.appVibrations[packageName] ?: "normal"
    }

    fun addHistory(item: NotificationHistoryItem) {
        val next = (listOf(item) + _history.value).take(40)
        _history.value = next
        val arr = JSONArray()
        next.forEach {
            arr.put(
                JSONObject()
                    .put("ts", it.timestamp)
                    .put("pkg", it.packageName)
                    .put("app", it.appName)
                    .put("sum", it.summary)
                    .put("body", it.body)
            )
        }
        prefs.edit().putString("notif_history", arr.toString()).apply()
    }

    fun clearHistory() {
        _history.value = emptyList()
        prefs.edit().remove("notif_history").apply()
    }

    private fun loadHistory(): List<NotificationHistoryItem> {
        val raw = prefs.getString("notif_history", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                NotificationHistoryItem(
                    timestamp = o.optLong("ts"),
                    packageName = o.optString("pkg"),
                    appName = o.optString("app"),
                    summary = o.optString("sum"),
                    body = o.optString("body")
                )
            }
        }.getOrDefault(emptyList())
    }
}
