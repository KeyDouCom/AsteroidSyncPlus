package org.asteroidos.link.ble

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ConnectionStatus {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    CONNECTED
}

data class DiscoveredWatch(
    val mac: String,
    val name: String,
    val modelSlug: String,
    val rssi: Int
)

data class PendingPhoneInput(
    val id: Int,
    val app: String,
    val title: String,
    val hint: String,
    val hintUrl: String,
    val hintLinkLabel: String,
    val secret: Boolean,
    val draft: String = ""
)

data class LinkRuntimeState(
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val statusDetail: String = "Ready",
    val watchBattery: Int = -1,
    val negotiatedMtu: Int = 23,
    val lastSyncMillis: Long = 0L,
    val bridgeSupported: Boolean = false,
    val proxyRequestsToday: Int = 0,
    val proxyBytesToday: Long = 0L,
    val watchTempDisplay: String = "--°",
    val screenshotDownloading: Boolean = false,
    val screenshotProgress: Float = 0f,
    val discoveredWatches: List<DiscoveredWatch> = emptyList(),
    val isScanning: Boolean = false,
    val pendingInput: PendingPhoneInput? = null,
    val toastMessage: String? = null
)

object LinkRepository {
    private val _runtime = MutableStateFlow(LinkRuntimeState())
    val runtime: StateFlow<LinkRuntimeState> = _runtime.asStateFlow()

    fun update(transform: (LinkRuntimeState) -> LinkRuntimeState) {
        _runtime.value = transform(_runtime.value)
    }

    fun showToast(msg: String) {
        _runtime.value = _runtime.value.copy(toastMessage = msg)
    }

    fun clearToast() {
        _runtime.value = _runtime.value.copy(toastMessage = null)
    }

    fun resolveWatchModelSlug(deviceName: String?): String {
        val raw = (deviceName ?: "").lowercase().trim()
        val known = listOf(
            "anthias", "aurora", "bass", "beluga", "catfish", "dory", "firefish",
            "harmony", "hoki", "inharmony", "koi", "lenok", "minnow", "mooneye",
            "narwhal", "nemo", "pike", "ray", "rinato", "rubyfish", "sawfish",
            "skipjack", "smelt", "sparrow", "sprat", "sturgeon", "swift", "tetra",
            "triggerfish", "tunny", "wren"
        )
        known.firstOrNull { raw.contains(it) }?.let { return it }
        return when {
            raw.contains("ticwatch c2") -> "skipjack"
            raw.contains("ticwatch s2") || raw.contains("ticwatch e2") -> "tunny"
            raw.contains("ticwatch pro") -> "catfish"
            raw.contains("ticwatch e") || raw.contains("ticwatch s") -> "mooneye"
            raw.contains("huawei") -> "sturgeon"
            raw.contains("zenwatch 3") -> "swift"
            raw.contains("zenwatch 2") -> "sparrow"
            raw.contains("zenwatch") -> "anthias"
            raw.contains("g watch r") -> "lenok"
            raw.contains("urbane") -> "bass"
            raw.contains("moto 360") -> "minnow"
            raw.contains("fossil") -> "ray"
            else -> "skipjack"
        }
    }
}
