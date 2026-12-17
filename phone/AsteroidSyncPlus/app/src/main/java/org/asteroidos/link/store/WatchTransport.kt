package org.asteroidos.link.store

import android.content.Context
import android.hardware.usb.*
import android.util.Log
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Properties
import java.util.concurrent.atomic.AtomicInteger

interface WatchTransport {
    val label: String
    val isAlive: Boolean
    fun exec(command: String, timeoutMs: Int = 20_000): String
    fun pushFile(bytes: ByteArray, remotePath: String, onProgress: (Float) -> Unit = {})
    fun close()
}

/**
 * Pure-Kotlin USB-OTG ADB client using Android's UsbManager bulk endpoints.
 * Works on 100% stock AsteroidOS 2.1 watches in Settings -> USB -> ADB Mode
 * with zero PC, zero Wi-Fi, and no kernel RNDIS driver required.
 */
class UsbAdbTransport(
    private val usbManager: UsbManager,
    private val device: UsbDevice
) : WatchTransport {

    override val label: String = "USB (ADB)"
    override val isAlive: Boolean get() = connection != null

    private var connection: UsbDeviceConnection? = null
    private var adbInterface: UsbInterface? = null
    private var epIn: UsbEndpoint? = null
    private var epOut: UsbEndpoint? = null
    private var maxPayload: Int = 4096
    private val nextLocalId = AtomicInteger(1)

    companion object {
        private const val TAG = "UsbAdbTransport"
        private const val A_CNXN = 0x4e584e43
        private const val A_AUTH = 0x48545541
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257
        private const val A_VERSION = 0x01000000

        fun findAdbDevice(context: Context): Pair<UsbDevice, UsbInterface>? {
            val mgr = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return null
            for (dev in mgr.deviceList.values) {
                for (i in 0 until dev.interfaceCount) {
                    val iface = dev.getInterface(i)
                    if (iface.interfaceClass == 0xFF &&
                        iface.interfaceSubclass == 0x42 &&
                        iface.interfaceProtocol == 0x01
                    ) {
                        return dev to iface
                    }
                }
            }
            return null
        }
    }

    private data class AdbPacket(
        val cmd: Int,
        val arg0: Int,
        val arg1: Int,
        val data: ByteArray
    )

    @Synchronized
    fun connect() {
        var foundIface: UsbInterface? = null
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == 0xFF &&
                iface.interfaceSubclass == 0x42 &&
                iface.interfaceProtocol == 0x01
            ) {
                foundIface = iface
                break
            }
        }
        val iface = foundIface ?: error("No ADB USB interface found on device")
        var inEp: UsbEndpoint? = null
        var outEp: UsbEndpoint? = null
        for (i in 0 until iface.endpointCount) {
            val ep = iface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_IN) inEp = ep
                else if (ep.direction == UsbConstants.USB_DIR_OUT) outEp = ep
            }
        }
        if (inEp == null || outEp == null) error("Missing ADB bulk endpoints")

        val conn = usbManager.openDevice(device) ?: error("Failed to open USB device (permission denied?)")
        if (!conn.claimInterface(iface, true)) {
            conn.close()
            error("Failed to claim USB ADB interface")
        }
        connection = conn
        adbInterface = iface
        epIn = inEp
        epOut = outEp

        // Send ADB CNXN handshake
        val banner = "host::features=cmd\u0000".toByteArray(Charsets.UTF_8)
        sendPacket(A_CNXN, A_VERSION, 65536, banner)

        val resp = readPacket(6000) ?: error("No response from watch ADB (is USB set to ADB Mode?)")
        if (resp.cmd == A_AUTH) {
            error("Watch requested ADB RSA authentication (unsupported on this device)")
        }
        if (resp.cmd != A_CNXN) {
            error("Unexpected ADB handshake response: 0x${resp.cmd.toString(16)}")
        }
        maxPayload = resp.arg1.coerceIn(4096, 65536)
        Log.d(TAG, "USB ADB connected! maxPayload=$maxPayload banner=${String(resp.data)}")
    }

    @Synchronized
    override fun exec(command: String, timeoutMs: Int): String {
        val localId = nextLocalId.getAndIncrement()
        val dest = "shell:$command\u0000".toByteArray(Charsets.UTF_8)
        sendPacket(A_OPEN, localId, 0, dest)

        var remoteId = 0
        val out = ByteArrayOutputStream()
        val deadline = System.currentTimeMillis() + timeoutMs

        while (System.currentTimeMillis() < deadline) {
            val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(500)
            val pkt = readPacket(rem) ?: break
            when (pkt.cmd) {
                A_OKAY -> {
                    if (pkt.arg1 == localId) remoteId = pkt.arg0
                }
                A_WRTE -> {
                    if (pkt.arg1 == localId) {
                        if (remoteId == 0) remoteId = pkt.arg0
                        out.write(pkt.data)
                        sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
                    }
                }
                A_CLSE -> {
                    if (pkt.arg1 == localId) {
                        if (remoteId != 0) sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
                        break
                    }
                }
            }
        }
        return out.toString("UTF-8")
    }

    @Synchronized
    override fun pushFile(bytes: ByteArray, remotePath: String, onProgress: (Float) -> Unit) {
        val localId = nextLocalId.getAndIncrement()
        sendPacket(A_OPEN, localId, 0, "sync:\u0000".toByteArray(Charsets.UTF_8))

        var remoteId = 0
        val openDeadline = System.currentTimeMillis() + 5000
        while (remoteId == 0 && System.currentTimeMillis() < openDeadline) {
            val pkt = readPacket(2000) ?: error("Timed out opening ADB sync stream")
            if (pkt.cmd == A_OKAY && pkt.arg1 == localId) remoteId = pkt.arg0
            else if (pkt.cmd == A_CLSE && pkt.arg1 == localId) error("Watch rejected ADB sync stream")
        }
        if (remoteId == 0) error("Failed to open ADB sync stream")

        fun writeSync(payload: ByteArray) {
            var offset = 0
            while (offset < payload.size) {
                val len = minOf(maxPayload, payload.size - offset)
                val slice = payload.copyOfRange(offset, offset + len)
                sendPacket(A_WRTE, localId, remoteId, slice)
                // Wait for OKAY
                val ackDeadline = System.currentTimeMillis() + 8000
                var acked = false
                while (!acked && System.currentTimeMillis() < ackDeadline) {
                    val p = readPacket(3000) ?: error("ADB sync write timeout")
                    if (p.cmd == A_OKAY && p.arg1 == localId) acked = true
                    else if (p.cmd == A_CLSE && p.arg1 == localId) error("ADB sync closed prematurely")
                }
                offset += len
            }
        }

        // 1. SEND header: "SEND" + LE32(spec.length) + "$remotePath,0644"
        val spec = "$remotePath,0644".toByteArray(Charsets.UTF_8)
        val sendHdr = ByteBuffer.allocate(8 + spec.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("SEND".toByteArray(Charsets.US_ASCII))
            .putInt(spec.size)
            .put(spec)
            .array()
        writeSync(sendHdr)

        // 2. DATA chunks (max 32 KB per DATA frame)
        val chunkMax = minOf(32768, maxPayload - 8).coerceAtLeast(1024)
        var sent = 0
        while (sent < bytes.size) {
            val len = minOf(chunkMax, bytes.size - sent)
            val frame = ByteBuffer.allocate(8 + len).order(ByteOrder.LITTLE_ENDIAN)
                .put("DATA".toByteArray(Charsets.US_ASCII))
                .putInt(len)
                .put(bytes, sent, len)
                .array()
            writeSync(frame)
            sent += len
            onProgress(sent.toFloat() / bytes.size.coerceAtLeast(1))
        }

        // 3. DONE + mtime
        val mtime = (System.currentTimeMillis() / 1000L).toInt()
        val doneHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .put("DONE".toByteArray(Charsets.US_ASCII))
            .putInt(mtime)
            .array()
        writeSync(doneHdr)

        // Wait for OKAY/FAIL sync reply
        val replyDeadline = System.currentTimeMillis() + 8000
        while (System.currentTimeMillis() < replyDeadline) {
            val pkt = readPacket(3000) ?: break
            if (pkt.cmd == A_WRTE && pkt.arg1 == localId) {
                sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
                val tag = if (pkt.data.size >= 4) String(pkt.data, 0, 4, Charsets.US_ASCII) else ""
                if (tag == "FAIL") {
                    val msg = if (pkt.data.size > 8) String(pkt.data, 8, pkt.data.size - 8) else "Sync failed"
                    error("ADB push failed: $msg")
                }
                break
            } else if (pkt.cmd == A_CLSE && pkt.arg1 == localId) {
                break
            }
        }
        sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
        onProgress(1f)
    }

    @Synchronized
    override fun close() {
        runCatching { adbInterface?.let { connection?.releaseInterface(it) } }
        runCatching { connection?.close() }
        connection = null
        adbInterface = null
        epIn = null
        epOut = null
    }

    private fun checksum(data: ByteArray): Int {
        var sum = 0
        for (b in data) sum += (b.toInt() and 0xFF)
        return sum
    }

    private fun sendPacket(cmd: Int, arg0: Int, arg1: Int, data: ByteArray) {
        val conn = connection ?: error("USB ADB not connected")
        val out = epOut ?: error("No OUT endpoint")
        val hdr = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(cmd)
            .putInt(arg0)
            .putInt(arg1)
            .putInt(data.size)
            .putInt(checksum(data))
            .putInt(cmd xor -1)
            .array()
        val w1 = conn.bulkTransfer(out, hdr, hdr.size, 5000)
        if (w1 < 24) error("USB ADB header write failed ($w1)")
        if (data.isNotEmpty()) {
            var off = 0
            while (off < data.size) {
                val len = minOf(16384, data.size - off)
                val w2 = conn.bulkTransfer(out, data, off, len, 8000)
                if (w2 <= 0) error("USB ADB payload write failed ($w2)")
                off += w2
            }
        }
    }

    private fun readPacket(timeoutMs: Int): AdbPacket? {
        val conn = connection ?: return null
        val inp = epIn ?: return null
        val hdr = ByteArray(24)
        var got = 0
        val deadline = System.currentTimeMillis() + timeoutMs
        while (got < 24) {
            val rem = (deadline - System.currentTimeMillis()).toInt()
            if (rem <= 0) return null
            val n = conn.bulkTransfer(inp, hdr, got, 24 - got, rem.coerceAtMost(2000))
            if (n > 0) got += n
            else if (got == 0 && System.currentTimeMillis() >= deadline) return null
        }
        val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = bb.int
        val arg0 = bb.int
        val arg1 = bb.int
        val dataLen = bb.int
        bb.int // crc
        val magic = bb.int
        if (magic != (cmd xor -1) || dataLen < 0 || dataLen > 524288) {
            Log.w(TAG, "Invalid ADB packet header cmd=0x${cmd.toString(16)} len=$dataLen")
            return null
        }
        val data = ByteArray(dataLen)
        var dGot = 0
        while (dGot < dataLen) {
            val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(1000)
            val n = conn.bulkTransfer(inp, data, dGot, dataLen - dGot, rem.coerceAtMost(4000))
            if (n <= 0) error("USB ADB payload read stalled ($dGot/$dataLen)")
            dGot += n
        }
        return AdbPacket(cmd, arg0, arg1, data)
    }
}

/**
 * Wi-Fi SSH + SFTP transport using JSch for wireless watch app installation.
 */
class WifiSshTransport(
    private val host: String,
    private val username: String = "root",
    private val password: String = ""
) : WatchTransport {

    override val label: String = "Wi-Fi (SSH)"
    override val isAlive: Boolean get() = session?.isConnected == true
    private var session: Session? = null

    fun connect() {
        val jsch = JSch()
        val s = jsch.getSession(username, host.trim(), 22)
        s.setPassword(password)
        val cfg = Properties().apply {
            put("StrictHostKeyChecking", "no")
            put("PreferredAuthentications", "password,keyboard-interactive,none")
        }
        s.setConfig(cfg)
        s.serverAliveInterval = 5000
        s.serverAliveCountMax = 2
        s.connect(8000)
        session = s
    }

    override fun exec(command: String, timeoutMs: Int): String {
        val s = session ?: error("SSH not connected")
        val ch = s.openChannel("exec") as ChannelExec
        ch.setCommand(command)
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        ch.outputStream = stdout
        ch.setErrStream(stderr)
        ch.connect(8000)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!ch.isClosed && System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
        }
        ch.disconnect()
        val out = stdout.toString("UTF-8")
        val err = stderr.toString("UTF-8")
        return if (out.isNotBlank()) out else err
    }

    override fun pushFile(bytes: ByteArray, remotePath: String, onProgress: (Float) -> Unit) {
        val s = session ?: error("SSH not connected")
        val ch = s.openChannel("sftp") as ChannelSftp
        ch.connect(8000)
        try {
            onProgress(0.25f)
            ch.put(ByteArrayInputStream(bytes), remotePath, ChannelSftp.OVERWRITE)
            onProgress(1f)
        } finally {
            ch.disconnect()
        }
    }

    override fun close() {
        runCatching { session?.disconnect() }
        session = null
    }
}
