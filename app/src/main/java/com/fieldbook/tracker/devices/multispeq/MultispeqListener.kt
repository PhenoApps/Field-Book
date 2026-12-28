package com.fieldbook.tracker.devices.multispeq

import android.bluetooth.BluetoothDevice

/** Callbacks delivered from [MultispeqManager] to the trait layout, always on the main thread. */
interface MultispeqListener {
    fun onConnected(device: BluetoothDevice)
    /**
     * Delivered once after [MultispeqManager.requestDeviceInfo], also when the device never answers.
     * [firmware] is then blank and [battery] -1.
     */
    fun onDeviceInfo(deviceId: String, firmware: String, battery: Int)
    fun onMeasurementResult(rawJson: String)
    fun onError(message: String)
    fun onDisconnected()
}
