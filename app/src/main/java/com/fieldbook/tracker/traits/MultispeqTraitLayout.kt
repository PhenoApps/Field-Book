package com.fieldbook.tracker.traits

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Build
import android.util.AttributeSet
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.fieldbook.tracker.R
import com.fieldbook.tracker.devices.multispeq.MultispeqCalculator
import com.fieldbook.tracker.devices.multispeq.MultispeqListener
import com.fieldbook.tracker.devices.multispeq.MultispeqManager
import com.fieldbook.tracker.devices.multispeq.MultispeqParameter
import com.fieldbook.tracker.devices.multispeq.MultispeqProtocolLoader
import com.fieldbook.tracker.devices.multispeq.MultispeqProtocolType
import com.google.android.material.floatingactionbutton.FloatingActionButton
import org.json.JSONException
import org.json.JSONObject
import pub.devrel.easypermissions.EasyPermissions

/**
 * Field Book trait layout for MultispeQ hardware devices.
 *
 * Flow:
 * 1. User configures which calculated parameters to capture via the trait editor
 *    (NewTraitDialog → MultispeqParametersParameter card).
 * 2. User taps "Connect" → dialog lists bonded MultispeQ devices.
 * 3. On connection the UI shows device name; [MultispeqManager.requestDeviceInfo] is called to
 *    fetch battery, firmware, and device ID. Measuring is possible once that completes.
 * 4. User taps the leaf-icon FAB to measure → the fastest protocol covering the
 *    selected parameters is sent ([MultispeqProtocolType.select]), progress shown.
 * 5. Raw JSON response is processed by [MultispeqCalculator]; only the selected
 *    parameters are displayed and saved as the observation.
 *
 * The [MultispeqManager] is kept alive across entry navigation, and a measurement keeps running
 * when the user moves on. Its result is saved to the entry, trait and rep it was started on. On
 * each [init] call views are re-bound to the freshly-inflated layout and [render] restores the UI.
 */
class MultispeqTraitLayout : BaseTraitLayout, MultispeqListener {

    companion object {
        const val type = "multispeq"
        private const val TAG = "MultispeqTraitLayout"
    }

    private enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED }

    /** A measurement in flight, with everything needed to save it wherever the user is by then. */
    private class Measurement(
        val studyId: String,
        val entryId: String,
        val traitId: String,
        val rep: String,
        val person: String,
        val location: String?,
        val parameters: Set<MultispeqParameter>,
        val protocol: MultispeqProtocolType
    )

    // Persists across init() calls
    private var multispeqManager: MultispeqManager? = null
    private var connectionState = ConnectionState.DISCONNECTED
    private var deviceName: String = ""
    private var firmware: String = ""
    private var battery: Int = -1

    /** The device replies in order, so nothing can be measured until its info has arrived. */
    private var isDeviceInfoLoaded = false

    private var measurement: Measurement? = null

    // Re-bound on every init()
    private lateinit var connectButton: FloatingActionButton
    private lateinit var deviceNameText: TextView
    private lateinit var deviceInfoText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var measureButton: FloatingActionButton
    private lateinit var disconnectButton: Button
    private lateinit var powerOffButton: Button
    private lateinit var resultScroll: ScrollView
    private lateinit var resultContainer: LinearLayout

    constructor(context: Context?) : super(context)
    constructor(context: Context?, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context?, attrs: AttributeSet?, defStyleAttr: Int) :
            super(context, attrs, defStyleAttr)

    override fun type(): String = type

    override fun layoutId(): Int = R.layout.trait_multispeq

    override fun init(act: Activity) {
        connectButton   = act.findViewById(R.id.multispeq_connect_button)
        deviceNameText  = act.findViewById(R.id.multispeq_device_name)
        deviceInfoText  = act.findViewById(R.id.multispeq_device_info)
        progressBar     = act.findViewById(R.id.multispeq_progress)
        measureButton   = act.findViewById(R.id.multispeq_measure_button)
        disconnectButton = act.findViewById(R.id.multispeq_disconnect_button)
        powerOffButton  = act.findViewById(R.id.multispeq_power_off_button)
        resultScroll    = act.findViewById(R.id.multispeq_result_scroll)
        resultContainer = act.findViewById(R.id.multispeq_result_container)

        if (multispeqManager == null) {
            multispeqManager = MultispeqManager(this)
        }

        connectButton.setOnClickListener { requestBluetoothPermission { showDevicePickerDialog() } }
        measureButton.setOnClickListener { runMeasurement() }
        disconnectButton.setOnClickListener {
            multispeqManager?.disconnect()
            resetConnection()
        }
        powerOffButton.setOnClickListener {
            // whatever the device still sends before it turns off is not a result to save
            measurement = null
            multispeqManager?.sendSleep()
            render()
        }

        render()
    }

    // -------------------------------------------------------------------------
    // UI state
    // -------------------------------------------------------------------------

    /** Matches the connection and measurement controls to the current state. */
    private fun render() {
        if (!::connectButton.isInitialized) return

        val isConnected = connectionState == ConnectionState.CONNECTED
        val isMeasuring = measurement != null

        fun visibleIf(condition: Boolean) = if (condition) View.VISIBLE else View.GONE

        connectButton.visibility = visibleIf(connectionState == ConnectionState.DISCONNECTED)
        deviceNameText.visibility = visibleIf(connectionState != ConnectionState.DISCONNECTED)
        deviceInfoText.visibility = visibleIf(isConnected)
        measureButton.visibility = visibleIf(isConnected)
        disconnectButton.visibility = visibleIf(isConnected)
        powerOffButton.visibility = visibleIf(isConnected)
        progressBar.visibility = visibleIf(isMeasuring)

        measureButton.isEnabled = isDeviceInfoLoaded && !isMeasuring

        deviceNameText.text = when {
            connectionState == ConnectionState.CONNECTING -> context.getString(R.string.multispeq_connecting)
            isMeasuring -> context.getString(R.string.multispeq_measuring)
            else -> context.getString(R.string.multispeq_connected, deviceName)
        }

        deviceInfoText.text = if (isDeviceInfoLoaded) {
            context.getString(
                R.string.multispeq_device_info,
                if (battery >= 0) "$battery%" else "--",
                firmware.ifBlank { "--" }
            )
        } else {
            context.getString(R.string.multispeq_device_info_loading)
        }

        // a value about to be replaced is hidden while its replacement is measured
        resultScroll.visibility = visibleIf(resultContainer.childCount > 0 && !isMeasuringCurrentEntry())
    }

    private fun resetConnection() {
        connectionState = ConnectionState.DISCONNECTED
        deviceName = ""
        firmware = ""
        battery = -1
        isDeviceInfoLoaded = false
        measurement = null
        render()
    }

    private fun showToast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    // -------------------------------------------------------------------------
    // Connecting
    // -------------------------------------------------------------------------

    private fun requestBluetoothPermission(onGranted: () -> Unit) {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.BLUETOOTH)
        }

        controller.getSecurityChecker().withPermission(permissions) {
            if (EasyPermissions.hasPermissions(context, *permissions)) onGranted()
        }
    }

    @SuppressLint("MissingPermission") // only reached through requestBluetoothPermission
    private fun showDevicePickerDialog() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null || !adapter.isEnabled) {
            showToast(context.getString(R.string.nix_error_bluetooth_disabled))
            return
        }

        val devices = multispeqManager?.getMultispeqDevices() ?: emptyList()
        if (devices.isEmpty()) {
            showToast(context.getString(R.string.multispeq_no_devices_found))
            return
        }

        val names = devices.map { it.name ?: it.address }.toTypedArray()
        AlertDialog.Builder(context, R.style.AppAlertDialog)
            .setTitle(context.getString(R.string.multispeq_choose_device_title))
            .setSingleChoiceItems(names, -1) { dialog, which ->
                dialog.dismiss()
                deviceName = names[which]
                connectionState = ConnectionState.CONNECTING
                render()
                multispeqManager?.connect(devices[which])
            }
            .show()
    }

    // -------------------------------------------------------------------------
    // Measurement
    // -------------------------------------------------------------------------

    private fun selectedParameters(): Set<MultispeqParameter> =
        MultispeqParameter.fromJsonString(currentTrait.categories)
            .ifEmpty { MultispeqParameter.defaultSelection() }

    private fun runMeasurement() {
        if (measurement != null) return

        val act = collectActivity
        val entryId = act.observationUnit
        if (entryId.isNullOrEmpty()) return

        val parameters = selectedParameters()
        val next = Measurement(
            studyId = act.studyId,
            entryId = entryId,
            traitId = currentTrait.id,
            rep = act.rep,
            person = act.person,
            location = try {
                act.locationByPreferences
            } catch (e: Exception) {
                Log.e(TAG, "Failed to get location", e)
                null
            },
            parameters = parameters,
            protocol = MultispeqProtocolType.select(parameters)
        )

        lockMessage(next)?.let {
            showToast(it)
            return
        }

        val command = try {
            MultispeqProtocolLoader.commandFor(context, next.protocol)
        } catch (e: Exception) {
            showToast("Failed to load protocol: ${e.message}")
            return
        }

        // set before sending, a failed send clears it again through onError
        measurement = next
        render()
        multispeqManager?.sendCommand(command)
    }

    /** The reason [target] can't be written to, or null when it can. */
    private fun lockMessage(target: Measurement): String? {
        val act = collectActivity
        return when {
            act.isLocked() -> context.getString(R.string.activity_collect_locked_state)
            act.isFrozen() && hasValue(target) -> context.getString(R.string.activity_collect_frozen_state)
            else -> null
        }
    }

    private fun hasValue(target: Measurement): Boolean =
        database.getRepeatedValues(target.studyId, target.entryId, target.traitId)
            .any { it.rep == target.rep && it.value.isNotEmpty() }

    /** Whether the entry and trait on screen are the ones [target] was started on. */
    private fun isOnScreen(target: Measurement): Boolean {
        val act = collectActivity
        return act.currentTrait?.id == target.traitId
                && act.observationUnit == target.entryId
                && act.studyId == target.studyId
    }

    private fun isMeasuringCurrentEntry(): Boolean = measurement?.let { isOnScreen(it) } == true

    private fun saveResults(target: Measurement, results: Map<MultispeqParameter, String>) {

        lockMessage(target)?.let {
            showToast(it)
            return
        }

        val value = buildObservationJson(results)
        val act = collectActivity

        if (isOnScreen(target) && act.rep == target.rep) {
            collectInputView.text = value
            showResults(value)
            // last, this moves to the next entry when auto switch is on
            updateObservation(currentTrait, value)
            return
        }

        val isSaved = act.saveObservationForEntry(
            target.studyId, target.entryId, target.traitId, target.rep,
            value, target.person, target.location
        )

        showToast(
            context.getString(
                if (isSaved) R.string.multispeq_saved_to_entry else R.string.multispeq_save_failed,
                target.entryId
            )
        )

        // the rep was deleted while it was being measured, bring it back into the list
        if (isSaved && isOnScreen(target)) loadLayout()
    }

    // -------------------------------------------------------------------------
    // MultispeqListener callbacks (main thread)
    // -------------------------------------------------------------------------

    override fun onConnected(device: BluetoothDevice) {
        connectionState = ConnectionState.CONNECTED
        render()
        multispeqManager?.requestDeviceInfo()
    }

    override fun onDeviceInfo(deviceId: String, firmware: String, battery: Int) {
        deviceName = "$deviceName ($deviceId)"
        this.firmware = firmware
        this.battery = battery
        isDeviceInfoLoaded = true
        render()
    }

    override fun onMeasurementResult(rawJson: String) {
        // a reply to something that was cancelled
        val finished = measurement ?: return
        measurement = null

        updateDeviceInfo(rawJson)

        val results = MultispeqCalculator.calculate(rawJson, finished.parameters, finished.protocol)

        render()

        // an unreadable response has nothing worth saving, and must not replace an earlier value
        if (results.values.all { it == MultispeqCalculator.NA }) {
            Log.w(TAG, "No parameters could be calculated from ${rawJson.length} characters")
            showToast(context.getString(R.string.multispeq_measurement_failed))
            return
        }

        saveResults(finished, results)
    }

    override fun onError(message: String) {
        measurement = null
        render()
        showToast(message)
    }

    override fun onDisconnected() {
        if (measurement != null) showToast(context.getString(R.string.multispeq_measurement_failed))
        resetConnection()
    }

    /** Every measurement also reports the battery level and firmware. */
    private fun updateDeviceInfo(rawJson: String) {
        try {
            val obj = JSONObject(rawJson)
            obj.optInt("device_battery", -1).takeIf { it >= 0 }?.let { battery = it }
            obj.optString("device_firmware", "").takeIf { it.isNotBlank() }?.let { firmware = it }
        } catch (_: JSONException) { /* non-JSON result — leave as-is */ }
    }

    // -------------------------------------------------------------------------
    // Result display
    // -------------------------------------------------------------------------

    /** Lists the parameters stored in [value], or nothing when it isn't a saved measurement (s.a. NA). */
    private fun showResults(value: String?) {
        if (!::resultContainer.isInitialized) return

        resultContainer.removeAllViews()

        val results = parseObservationJson(value)

        // Group by parameter group; show group headers
        for ((group, entries) in results.entries.groupBy { it.key.group }) {

            // Group header
            val headerView = TextView(context).apply {
                text = group.label
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(context.getColor(android.R.color.darker_gray))
                setPadding(0, dpToPx(8), 0, dpToPx(2))
            }
            resultContainer.addView(headerView)

            // Parameter rows
            for ((param, paramValue) in entries) {
                val rowView = LayoutInflater.from(context)
                    .inflate(android.R.layout.simple_list_item_2, resultContainer, false)
                rowView.findViewById<TextView>(android.R.id.text1).text =
                    if (param.unit.isNotEmpty()) "${param.displayName} (${param.unit})" else param.displayName
                rowView.findViewById<TextView>(android.R.id.text2).text = paramValue
                resultContainer.addView(rowView)
            }
        }

        render()
    }

    private fun buildObservationJson(results: Map<MultispeqParameter, String>): String {
        val obj = JSONObject()
        results.entries
            .sortedBy { (param, _) -> param.ordinal }
            .forEach { (param, value) -> obj.put(param.displayName, value) }
        return obj.toString()
    }

    /** Reverses [buildObservationJson], in parameter order. */
    private fun parseObservationJson(value: String?): Map<MultispeqParameter, String> {
        if (value.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(value)
            MultispeqParameter.values()
                .filter { obj.has(it.displayName) }
                .associateWith { obj.optString(it.displayName) }
        } catch (_: JSONException) {
            emptyMap()
        }
    }

    private fun dpToPx(dp: Int): Int =
        (dp * context.resources.displayMetrics.density).toInt()

    // -------------------------------------------------------------------------
    // BaseTraitLayout overrides
    // -------------------------------------------------------------------------

    override fun setNaTraitsText() {
        showResults(null)
    }

    // runs for every entry, trait and field change
    override fun loadLayout() {
        super.loadLayout()
        showResults(collectInputView.text)
    }

    // runs when moving between repeated measures
    override fun refreshLayout(onNew: Boolean?) {
        super.refreshLayout(onNew)
        showResults(collectInputView.text)
    }

    // stay on the rep being measured until its result is in
    override fun block(): Boolean = isMeasuringCurrentEntry()

    override fun deleteTraitListener() {
        if (isLocked) return
        collectActivity.removeTrait()
        super.deleteTraitListener()
        showResults(collectInputView.text)
    }

    override fun onDestroy() {
        multispeqManager?.disconnect()
        multispeqManager = null
        measurement = null
    }

    override fun validate(data: String?): Boolean {
        if (data.isNullOrBlank()) return false
        return try {
            JSONObject(data)
            true
        } catch (e: JSONException) {
            data.isNotBlank()
        }
    }
}
