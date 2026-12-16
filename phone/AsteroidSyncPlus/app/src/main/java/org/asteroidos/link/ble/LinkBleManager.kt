package org.asteroidos.link.ble

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.content.Context
import android.util.Log
import no.nordicsemi.android.ble.BleManager
import no.nordicsemi.android.ble.data.DataSplitter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.UUID

class LinkBleManager(
    context: Context,
    private val callbacks: Callbacks
) : BleManager(context) {

    interface Callbacks {
        fun onBatteryUpdated(level: Int)
        fun onMtuUpdated(mtu: Int)
        fun onMediaCommand(data: ByteArray)
        fun onNotificationFeedback(data: ByteArray)
        fun onScreenshotChunk(data: ByteArray)
        fun onBridgePacket(json: String)
        fun onBridgeAvailabilityChanged(available: Boolean)
        fun onWriteFailure(status: Int)
    }

    private var batteryChar: BluetoothGattCharacteristic? = null
    private var timeSetChar: BluetoothGattCharacteristic? = null
    private var screenshotReqChar: BluetoothGattCharacteristic? = null
    private var screenshotContentChar: BluetoothGattCharacteristic? = null
    private var mediaTitleChar: BluetoothGattCharacteristic? = null
    private var mediaAlbumChar: BluetoothGattCharacteristic? = null
    private var mediaArtistChar: BluetoothGattCharacteristic? = null
    private var mediaPlayingChar: BluetoothGattCharacteristic? = null
    private var mediaCommandsChar: BluetoothGattCharacteristic? = null
    private var mediaVolumeChar: BluetoothGattCharacteristic? = null
    private var weatherCityChar: BluetoothGattCharacteristic? = null
    private var weatherIdsChar: BluetoothGattCharacteristic? = null
    private var weatherMinChar: BluetoothGattCharacteristic? = null
    private var weatherMaxChar: BluetoothGattCharacteristic? = null
    private var notifUpdateChar: BluetoothGattCharacteristic? = null
    private var notifFeedbackChar: BluetoothGattCharacteristic? = null
    private var bridgeTxChar: BluetoothGattCharacteristic? = null
    private var bridgeRxChar: BluetoothGattCharacteristic? = null

    // Reassembly buffer for length-prefixed JSON packets from asteroid-linkd
    private var rxExpectedLen = -1
    private val rxBuffer = ArrayList<Byte>()

    private val cappedSplitter = DataSplitter { message, index, maxLength ->
        val size = minOf(maxLength, MAX_ATTRIBUTE_LENGTH)
        val offset = index * size
        if (offset >= message.size) return@DataSplitter null
        val len = minOf(size, message.size - offset)
        message.copyOfRange(offset, offset + len)
    }

    override fun shouldClearCacheWhenDisconnected(): Boolean = true

    override fun getGattCallback(): BleManagerGattCallback = object : BleManagerGattCallback() {

        override fun isRequiredServiceSupported(gatt: BluetoothGatt): Boolean {
            batteryChar = gatt.getService(AsteroidUuids.BATTERY_SERVICE)
                ?.getCharacteristic(AsteroidUuids.BATTERY_LEVEL)
            timeSetChar = gatt.getService(AsteroidUuids.TIME_SERVICE)
                ?.getCharacteristic(AsteroidUuids.TIME_SET)
            screenshotReqChar = gatt.getService(AsteroidUuids.SCREENSHOT_SERVICE)
                ?.getCharacteristic(AsteroidUuids.SCREENSHOT_REQUEST)
            screenshotContentChar = gatt.getService(AsteroidUuids.SCREENSHOT_SERVICE)
                ?.getCharacteristic(AsteroidUuids.SCREENSHOT_CONTENT)

            val mediaSvc = gatt.getService(AsteroidUuids.MEDIA_SERVICE)
            mediaTitleChar = mediaSvc?.getCharacteristic(AsteroidUuids.MEDIA_TITLE)
            mediaAlbumChar = mediaSvc?.getCharacteristic(AsteroidUuids.MEDIA_ALBUM)
            mediaArtistChar = mediaSvc?.getCharacteristic(AsteroidUuids.MEDIA_ARTIST)
            mediaPlayingChar = mediaSvc?.getCharacteristic(AsteroidUuids.MEDIA_PLAYING)
            mediaCommandsChar = mediaSvc?.getCharacteristic(AsteroidUuids.MEDIA_COMMANDS)
            mediaVolumeChar = mediaSvc?.getCharacteristic(AsteroidUuids.MEDIA_VOLUME)

            val weatherSvc = gatt.getService(AsteroidUuids.WEATHER_SERVICE)
            weatherCityChar = weatherSvc?.getCharacteristic(AsteroidUuids.WEATHER_CITY)
            weatherIdsChar = weatherSvc?.getCharacteristic(AsteroidUuids.WEATHER_IDS)
            weatherMinChar = weatherSvc?.getCharacteristic(AsteroidUuids.WEATHER_MIN_TEMPS)
            weatherMaxChar = weatherSvc?.getCharacteristic(AsteroidUuids.WEATHER_MAX_TEMPS)

            val notifSvc = gatt.getService(AsteroidUuids.NOTIFICATION_SERVICE)
            notifUpdateChar = notifSvc?.getCharacteristic(AsteroidUuids.NOTIFICATION_UPDATE)
            notifFeedbackChar = notifSvc?.getCharacteristic(AsteroidUuids.NOTIFICATION_FEEDBACK)

            val bridgeSvc = gatt.getService(AsteroidUuids.LINK_BRIDGE_SERVICE)
            bridgeTxChar = bridgeSvc?.getCharacteristic(AsteroidUuids.LINK_BRIDGE_TX)
            bridgeRxChar = bridgeSvc?.getCharacteristic(AsteroidUuids.LINK_BRIDGE_RX)

            val bridgeOk = bridgeTxChar != null && bridgeRxChar != null
            callbacks.onBridgeAvailabilityChanged(bridgeOk)

            // Valid AsteroidOS watch if at least Battery or Notification or Time service exists
            return batteryChar != null || notifUpdateChar != null || timeSetChar != null
        }

        override fun initialize() {
            requestMtu(GATT_MAX_MTU)
                .with { _, mtu ->
                    Log.d(TAG, "Negotiated MTU: $mtu")
                    callbacks.onMtuUpdated(mtu)
                }
                .fail { _, status -> Log.w(TAG, "MTU request failed: $status") }
                .enqueue()

            batteryChar?.let { ch ->
                setNotificationCallback(ch).with { _, data ->
                    val b = data.getByte(0)?.toInt()?.and(0xFF) ?: return@with
                    callbacks.onBatteryUpdated(b)
                }
                enableNotifications(ch).enqueue()
                readCharacteristic(ch).with { _, data ->
                    val b = data.getByte(0)?.toInt()?.and(0xFF) ?: return@with
                    callbacks.onBatteryUpdated(b)
                }.enqueue()
            }

            mediaCommandsChar?.let { ch ->
                setNotificationCallback(ch).with { _, data ->
                    data.value?.let { callbacks.onMediaCommand(it) }
                }
                enableNotifications(ch).enqueue()
            }

            notifFeedbackChar?.let { ch ->
                setNotificationCallback(ch).with { _, data ->
                    data.value?.let { callbacks.onNotificationFeedback(it) }
                }
                enableNotifications(ch).enqueue()
            }

            screenshotContentChar?.let { ch ->
                setNotificationCallback(ch).with { _, data ->
                    data.value?.let { callbacks.onScreenshotChunk(it) }
                }
                enableNotifications(ch).enqueue()
            }

            bridgeRxChar?.let { ch ->
                setNotificationCallback(ch).with { _, data ->
                    data.value?.let { onBridgeRawChunk(it) }
                }
                enableNotifications(ch).enqueue()
            }
        }

        override fun onServicesInvalidated() {
            batteryChar = null
            timeSetChar = null
            screenshotReqChar = null
            screenshotContentChar = null
            mediaTitleChar = null
            mediaAlbumChar = null
            mediaArtistChar = null
            mediaPlayingChar = null
            mediaCommandsChar = null
            mediaVolumeChar = null
            weatherCityChar = null
            weatherIdsChar = null
            weatherMinChar = null
            weatherMaxChar = null
            notifUpdateChar = null
            notifFeedbackChar = null
            bridgeTxChar = null
            bridgeRxChar = null
            rxExpectedLen = -1
            rxBuffer.clear()
            callbacks.onBridgeAvailabilityChanged(false)
        }
    }

    private fun onBridgeRawChunk(chunk: ByteArray) {
        if (chunk.isEmpty()) return
        synchronized(rxBuffer) {
            for (b in chunk) rxBuffer.add(b)
            while (true) {
                if (rxExpectedLen < 0) {
                    if (rxBuffer.size < 4) return
                    val header = ByteArray(4) { rxBuffer[it] }
                    rxExpectedLen = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).int
                    repeat(4) { rxBuffer.removeAt(0) }
                    if (rxExpectedLen <= 0 || rxExpectedLen > MAX_BRIDGE_PACKET) {
                        rxExpectedLen = -1
                        rxBuffer.clear()
                        return
                    }
                }
                if (rxBuffer.size < rxExpectedLen) return
                val payload = ByteArray(rxExpectedLen) { rxBuffer[it] }
                repeat(rxExpectedLen) { rxBuffer.removeAt(0) }
                rxExpectedLen = -1
                val json = String(payload, StandardCharsets.UTF_8)
                callbacks.onBridgePacket(json)
            }
        }
    }

    fun clearGattCache() {
        refreshDeviceCache().enqueue()
    }

    fun abortQueue() {
        cancelQueue()
    }

    private fun writeBytes(ch: BluetoothGattCharacteristic?, data: ByteArray) {
        if (ch == null || !isConnected) return
        writeCharacteristic(ch, data, ch.writeType)
            .split(cappedSplitter)
            .fail { _, status ->
                Log.w(TAG, "Write failed (${ch.uuid}): $status")
                callbacks.onWriteFailure(status)
            }
            .enqueue()
    }

    fun syncTime() {
        val c = Calendar.getInstance()
        val data = byteArrayOf(
            (c.get(Calendar.YEAR) - 1900).toByte(),
            c.get(Calendar.MONTH).toByte(),
            c.get(Calendar.DAY_OF_MONTH).toByte(),
            c.get(Calendar.HOUR_OF_DAY).toByte(),
            c.get(Calendar.MINUTE).toByte(),
            c.get(Calendar.SECOND).toByte()
        )
        writeBytes(timeSetChar, data)
    }

    fun sendNotificationXml(xml: String) {
        writeBytes(notifUpdateChar, xml.toByteArray(StandardCharsets.UTF_8))
    }

    fun sendWeather(city: String, ids: ByteArray, minTemps: ByteArray, maxTemps: ByteArray) {
        writeBytes(weatherCityChar, city.toByteArray(StandardCharsets.UTF_8))
        writeBytes(weatherIdsChar, ids)
        writeBytes(weatherMaxChar, maxTemps)
        writeBytes(weatherMinChar, minTemps)
    }

    fun sendMediaTitle(title: String) = writeBytes(mediaTitleChar, title.toByteArray(StandardCharsets.UTF_8))
    fun sendMediaAlbum(album: String) = writeBytes(mediaAlbumChar, album.toByteArray(StandardCharsets.UTF_8))
    fun sendMediaArtist(artist: String) = writeBytes(mediaArtistChar, artist.toByteArray(StandardCharsets.UTF_8))
    fun sendMediaPlaying(playing: Boolean) = writeBytes(mediaPlayingChar, byteArrayOf(if (playing) 1 else 0))
    fun sendMediaVolume(percent: Int) = writeBytes(mediaVolumeChar, byteArrayOf(percent.coerceIn(0, 100).toByte()))

    fun requestScreenshot() {
        writeBytes(screenshotReqChar, byteArrayOf(0))
    }

    fun setHighSpeedPriority(high: Boolean) {
        if (!isConnected) return
        val prio = if (high) {
            no.nordicsemi.android.ble.ConnectionPriorityRequest.CONNECTION_PRIORITY_HIGH
        } else {
            no.nordicsemi.android.ble.ConnectionPriorityRequest.CONNECTION_PRIORITY_BALANCED
        }
        requestConnectionPriority(prio).enqueue()
    }

    fun sendBridgeJson(json: String) {
        val ch = bridgeTxChar ?: return
        val payload = json.toByteArray(StandardCharsets.UTF_8)
        val framed = ByteBuffer.allocate(4 + payload.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(payload.size)
            .put(payload)
            .array()
        writeBytes(ch, framed)
    }

    fun isBridgeReady(): Boolean = bridgeTxChar != null && bridgeRxChar != null && isConnected

    companion object {
        private const val TAG = "LinkBleManager"
        private const val MAX_ATTRIBUTE_LENGTH = 512
        private const val GATT_MAX_MTU = 517
        private const val MAX_BRIDGE_PACKET = 256 * 1024
    }
}
