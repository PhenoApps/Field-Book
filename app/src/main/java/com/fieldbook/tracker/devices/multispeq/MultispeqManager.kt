package com.fieldbook.tracker.devices.multispeq

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Manages Bluetooth Classic communication with a MultispeQ device.
 *
 * After [connect] succeeds, call [requestDeviceInfo] to kick off a two-phase handshake
 * that mirrors the TypeScript app:
 *
 *   Phase 1 – sends "battery"  → response "battery:XX…" → parses percent
 *   Phase 2 – sends "1"        → response JSON          → parses device_id / firmware
 *
 * Both results are combined into a single [MultispeqListener.onDeviceInfo] callback.
 * All other responses go to [MultispeqListener.onMeasurementResult].
 *
 * Must be used from the main thread, where every callback is also delivered. The I/O threads only
 * hand their events over, tagged with the session they belong to, so nothing is delivered from a
 * connection that has since been closed or replaced.
 */
@SuppressLint("MissingPermission") // the trait layout asks for the permission before connecting
class MultispeqManager(private val listener: MultispeqListener) {

    companion object {
        private const val TAG = "MultispeqManager"
        private val SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CHECKSUM_LENGTH = 8
        private const val BATTERY_PREFIX = "battery"
        private const val DEVICE_INFO_TIMEOUT_MS = 10_000L
    }

    private enum class PendingInfo { NONE, BATTERY, DEVICE_INFO }

    private val mainHandler = Handler(Looper.getMainLooper())

    private var connectThread: ConnectThread? = null
    private var connectedThread: ConnectedThread? = null

    /** Changes on every connect and disconnect, events from an older session are dropped. */
    private var session = 0

    /** Which device-info response we are waiting for. */
    private var pendingInfo = PendingInfo.NONE

    /** Battery level captured during Phase 1, held until Phase 2 completes. */
    private var pendingBattery = -1

    /** Returns bonded Bluetooth devices whose names suggest a MultispeQ device. */
    fun getMultispeqDevices(): List<BluetoothDevice> {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return adapter.bondedDevices.filter { device ->
            val name = device.name?.lowercase() ?: ""
            name.contains("multi") || name.contains("photo")
        }
    }

    /** Begins connecting to the given device. Result delivered via [MultispeqListener]. */
    fun connect(device: BluetoothDevice) {
        disconnect()
        connectThread = ConnectThread(device, session).apply { start() }
    }

    /**
     * Kicks off the two-phase device-info handshake (battery then "1") after
     * [MultispeqListener.onConnected]. Don't send a measurement before
     * [MultispeqListener.onDeviceInfo], the replies are told apart by the order they arrive in.
     */
    fun requestDeviceInfo() {
        val device = connectedThread?.device ?: return
        pendingBattery = -1
        pendingInfo = PendingInfo.BATTERY
        sendCommand("battery")

        //firmware that never answers must not keep the user from measuring
        postToSession(session, DEVICE_INFO_TIMEOUT_MS) {
            if (pendingInfo != PendingInfo.NONE) finishDeviceInfo(device.address, "")
        }
    }

    /**
     * Sends a command to the connected device as "<json>\r\n".
     */
    fun sendCommand(command: Any) {
        val json = when (command) {
            is String  -> command
            is JSONObject -> command.toString()
            is JSONArray  -> command.toString()
            else       -> command.toString()
        }
        connectedThread?.write("$json\r\n")
            ?: listener.onError("Not connected to a device")
    }

    /** Sends the "sleep" command to power off the device, which also ends the connection. */
    fun sendSleep() {
        sendCommand("sleep")
    }

    /** Closes the current connection and stops all threads. No callbacks follow. */
    fun disconnect() {
        session++
        pendingInfo = PendingInfo.NONE
        connectedThread?.cancel()
        connectedThread = null
        connectThread?.cancel()
        connectThread = null
    }

    /** Runs [event] on the main thread, unless [eventSession] has ended by then. */
    private fun postToSession(eventSession: Int, delayMs: Long = 0L, event: () -> Unit) {
        mainHandler.postDelayed({ if (eventSession == session) event() }, delayMs)
    }

    /** The device closed the connection, or it was never made. */
    private fun onConnectionEnded() {
        disconnect()
        listener.onDisconnected()
    }

    // -------------------------------------------------------------------------
    // Responses
    // -------------------------------------------------------------------------

    private fun onResponse(raw: String, device: BluetoothDevice) {
        when (pendingInfo) {

            PendingInfo.BATTERY -> {
                // Response: "battery:75XXXXXXXX" — strip checksum, then remove prefix
                pendingBattery = stripChecksum(raw).removePrefix("$BATTERY_PREFIX:").trim().toIntOrNull() ?: -1
                // Phase 2: request device id + firmware
                pendingInfo = PendingInfo.DEVICE_INFO
                sendCommand("1")
            }

            PendingInfo.DEVICE_INFO -> {
                var deviceId = device.address
                var firmware = ""

                // Try with checksum stripped, then full string (firmware-version compat)
                for (candidate in listOf(stripChecksum(raw), raw)) {
                    try {
                        val obj = JSONObject(candidate)
                        deviceId = obj.optString("device_id", device.address).ifBlank { device.address }
                        firmware = obj.optString("device_firmware", "")
                        break
                    } catch (_: Exception) { /* try next */ }
                }

                finishDeviceInfo(deviceId, firmware)
            }

            PendingInfo.NONE -> {
                // a battery reply that came in after the handshake timed out
                if (raw.startsWith(BATTERY_PREFIX)) return
                listener.onMeasurementResult(stripChecksum(raw))
            }
        }
    }

    private fun finishDeviceInfo(deviceId: String, firmware: String) {
        pendingInfo = PendingInfo.NONE
        listener.onDeviceInfo(deviceId, firmware, pendingBattery)
    }

    /** Every response ends in an 8-character checksum. */
    private fun stripChecksum(raw: String): String =
        if (raw.length > CHECKSUM_LENGTH) raw.dropLast(CHECKSUM_LENGTH) else raw

    // -------------------------------------------------------------------------
    // ConnectThread
    // -------------------------------------------------------------------------

    private inner class ConnectThread(
        private val device: BluetoothDevice,
        private val threadSession: Int
    ) : Thread() {

        // The socket being connected, kept so cancel() can abort the attempt
        @Volatile private var activeSocket: BluetoothSocket? = null
        @Volatile private var isCancelled = false

        override fun run() {
            try { BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery() } catch (_: Exception) {}

            val sock = tryConnect()

            mainHandler.post {
                if (threadSession != session) {
                    sock?.let { close(it) }
                } else if (sock == null) {
                    listener.onError("Failed to connect to device")
                    onConnectionEnded()
                } else {
                    connectThread = null
                    connectedThread = ConnectedThread(sock, device, threadSession).apply { start() }
                    listener.onConnected(device)
                }
            }
        }

        /**
         * Attempts connection via the standard SDP method first.
         * Falls back to a direct RFCOMM channel-1 socket via reflection — this recovers
         * the common Android "read failed, socket might closed or timeout, read ret: -1"
         * error that occurs after an unexpected disconnect (e.g. screen-off).
         */
        @SuppressLint("DiscouragedPrivateApi")
        private fun tryConnect(): BluetoothSocket? =
            open("primary") {
                device.createRfcommSocketToServiceRecord(SPP_UUID)
            } ?: open("fallback") {
                device.javaClass
                    .getMethod("createRfcommSocket", Int::class.java)
                    .invoke(device, 1) as BluetoothSocket
            }

        private fun open(name: String, create: () -> BluetoothSocket): BluetoothSocket? {
            if (isCancelled) return null
            var sock: BluetoothSocket? = null
            return try {
                sock = create()
                activeSocket = sock
                // cancel() may have run before it could see this socket
                if (isCancelled) throw IOException("cancelled")
                sock.connect()
                sock
            } catch (e: Exception) {
                Log.w(TAG, "$name connect failed: ${e.message}")
                sock?.let { close(it) }
                null
            }
        }

        fun cancel() {
            isCancelled = true
            activeSocket?.let { close(it) }
        }
    }

    // -------------------------------------------------------------------------
    // ConnectedThread
    // -------------------------------------------------------------------------

    private inner class ConnectedThread(
        private val socket: BluetoothSocket,
        val device: BluetoothDevice,
        private val threadSession: Int
    ) : Thread() {

        private val inputStream: InputStream? = try {
            socket.inputStream
        } catch (e: IOException) { Log.e(TAG, "inputStream failed", e); null }

        private val outputStream: OutputStream? = try {
            socket.outputStream
        } catch (e: IOException) { Log.e(TAG, "outputStream failed", e); null }

        override fun run() {
            val buffer = StringBuilder()

            while (socket.isConnected) {
                try {
                    val byte = inputStream?.read() ?: break
                    if (byte == -1) break

                    val ch = byte.toChar()
                    if (ch == '\n') {
                        val raw = buffer.toString().trimEnd('\r')
                        buffer.clear()
                        if (raw.isNotBlank()) postToSession(threadSession) { onResponse(raw, device) }
                    } else {
                        buffer.append(ch)
                    }
                } catch (e: Exception) {
                    // also how a read ends when the socket is closed from this side
                    Log.w(TAG, "read ended: ${e.message}")
                    break
                }
            }

            postToSession(threadSession) { onConnectionEnded() }
        }

        fun write(data: String) {
            try {
                outputStream?.write(data.toByteArray())
                outputStream?.flush()
            } catch (e: IOException) {
                Log.e(TAG, "write failed", e)
                listener.onError("Failed to send command: ${e.message}")
            }
        }

        fun cancel() = close(socket)
    }

    private fun close(socket: BluetoothSocket) {
        try {
            socket.close()
        } catch (e: IOException) {
            Log.e(TAG, "socket close failed", e)
        }
    }
}
