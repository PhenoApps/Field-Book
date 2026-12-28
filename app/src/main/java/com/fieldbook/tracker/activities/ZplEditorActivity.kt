package com.fieldbook.tracker.activities

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.fieldbook.tracker.R
import com.fieldbook.tracker.preferences.GeneralKeys
import com.fieldbook.tracker.printing.LabelPrintService
import com.fieldbook.tracker.ui.theme.AppTheme
import com.fieldbook.tracker.zpl.TemplateRepository
import com.zebra.sdk.comm.BluetoothConnection
import com.zebra.sdk.comm.ConnectionException
import com.zebra.sdk.printer.SGD
import dagger.hilt.android.AndroidEntryPoint
import org.phenoapps.labelprint.ui.LabelSettings
import org.phenoapps.labelprint.ui.ZplEditorScreen
import org.phenoapps.labelprint.zpl.ZplGenerator
import java.io.IOException
import javax.inject.Inject

@AndroidEntryPoint
class ZplEditorActivity : ThemedActivity() {

    companion object {
        private const val TAG = "ZplEditorActivity"
        private const val BLUETOOTH_PERMISSION_REQUEST_CODE = 100
        /** Id of the template to edit, omit to create a new template. */
        const val EXTRA_TEMPLATE_ID = "template_id"
        const val RESULT_ZPL = "result_zpl"
        const val RESULT_TEMPLATE_NAME = "result_template_name"
        const val RESULT_TEMPLATE_ID = "result_template_id"
    }

    @Inject
    lateinit var templateRepository: TemplateRepository

    private var pendingExportZpl: String = ""

    /** Id of the template saved in this editor session, only this is returned to the caller. */
    private var savedTemplateId: String? = null

    private val exportLauncher = registerForActivityResult(
        // a text type would add .txt after the .zpl extension
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) return@registerForActivityResult

        try {
            contentResolver.openOutputStream(uri)?.use { outputStream ->
                outputStream.write(pendingExportZpl.toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, getString(R.string.export_successful), Toast.LENGTH_SHORT).show()
        } catch (e: IOException) {
            Toast.makeText(this, getString(R.string.export_failed, e.message), Toast.LENGTH_SHORT)
                .show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        templateRepository.ensureDefaultTemplate()

        // the template being edited, null when creating a new one
        val editingId = intent.getStringExtra(EXTRA_TEMPLATE_ID)
            ?.takeIf { templateRepository.getTemplateName(it) != null }
        val initialZpl = editingId?.let { templateRepository.getTemplate(it) } ?: ""
        val templateName = editingId?.let { templateRepository.getTemplateName(it) }
        val otherTemplateNames = templateRepository.getAllTemplates()
            .filterKeys { it != editingId }
            .values
            .toSet()

        setContent {
            AppTheme {
                ZplEditorScreen(
                    initialZpl = initialZpl,
                    initialTemplateName = templateName,
                    otherTemplateNames = otherTemplateNames,
                    onDismiss = {
                        val savedId = savedTemplateId
                        val savedName = savedId?.let { templateRepository.getTemplateName(it) }
                        val savedZpl = savedId?.let { templateRepository.getTemplate(it) }

                        if (savedId != null && savedName != null && savedZpl != null) {
                            val resultIntent = Intent().apply {
                                putExtra(RESULT_TEMPLATE_ID, savedId)
                                putExtra(RESULT_ZPL, savedZpl)
                                putExtra(RESULT_TEMPLATE_NAME, savedName)
                            }
                            setResult(RESULT_OK, resultIntent)
                        } else {
                            setResult(RESULT_CANCELED)
                        }
                        finish()
                    },
                    onSave = { name, zpl ->
                        savedTemplateId = if (editingId != null) {
                            // update in place so a rename keeps the template's id
                            editingId.takeIf { templateRepository.updateTemplate(it, name, zpl) }
                        } else {
                            templateRepository.saveTemplate(name, zpl)
                        }
                        if (savedTemplateId == null) {
                            Toast.makeText(this, R.string.zpl_editor_save_failed, Toast.LENGTH_SHORT).show()
                        }
                        savedTemplateId != null
                    },
                    onExport = { suggestedName, zpl -> launchExport(suggestedName, zpl) },
                    onReadFromDevice = { readSettingsFromDevice() }
                )
            }
        }
    }

    private fun launchExport(suggestedName: String, zpl: String) {
        pendingExportZpl = zpl
        exportLauncher.launch("$suggestedName.zpl")
    }

    @SuppressLint("MissingPermission")
    private suspend fun readSettingsFromDevice(): LabelSettings? {
        val printerName = prefs.getString(GeneralKeys.LABEL_PRINT_DEVICE_NAME, null)
        if (printerName.isNullOrBlank()) {
            Log.w(TAG, "No printer device name configured")
            return null
        }

        // bondedDevices and connecting throw SecurityException without these (BLUETOOTH_CONNECT on 12+)
        val missingPermissions = LabelPrintService.getRequiredPermissions(Build.VERSION.SDK_INT)
            .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missingPermissions.isNotEmpty()) {
            Log.w(TAG, "Missing Bluetooth permissions: $missingPermissions")
            runOnUiThread {
                ActivityCompat.requestPermissions(
                    this, missingPermissions.toTypedArray(), BLUETOOTH_PERMISSION_REQUEST_CODE
                )
            }
            return null
        }

        var connection: BluetoothConnection? = null

        return try {
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return null
            val device = adapter.bondedDevices.firstOrNull { it.name == printerName } ?: return null
            connection = BluetoothConnection(device.address).apply { open() }

            val widthStr = SGD.GET("ezpl.print_width", connection)
            val heightStr = SGD.GET("ezpl.label_length", connection)
            val printMethodStr = SGD.GET("ezpl.print_method", connection)
            val trackingStr = SGD.GET("ezpl.media_type", connection)
            val dpiStr = SGD.GET("head.resolution.in_dpi", connection)

            val width = widthStr?.trim()?.toIntOrNull() ?: 609
            val height = heightStr?.trim()?.toIntOrNull() ?: 406
            val dpi = dpiStr?.trim()?.toIntOrNull()?.takeIf { it > 0 }

            // settings the printer doesn't report are left up to the printer
            val mediaType = when {
                printMethodStr?.contains("trans", ignoreCase = true) == true -> ZplGenerator.MEDIA_THERMAL_TRANSFER
                printMethodStr?.contains("direct", ignoreCase = true) == true -> ZplGenerator.MEDIA_THERMAL_DIRECT
                else -> ZplGenerator.PRINTER_SETTING
            }

            val mediaGap = when {
                trackingStr?.contains("continuous", ignoreCase = true) == true -> ZplGenerator.TRACKING_CONTINUOUS
                trackingStr?.contains("mark", ignoreCase = true) == true -> ZplGenerator.TRACKING_MARK
                trackingStr?.contains("gap", ignoreCase = true) == true -> ZplGenerator.TRACKING_GAP
                else -> ZplGenerator.PRINTER_SETTING
            }

            LabelSettings(
                labelWidth = width,
                labelLength = height,
                mediaType = mediaType,
                mediaGap = mediaGap,
                dpi = dpi
            )
        } catch (e: ConnectionException) {
            Log.e(TAG, "Failed to read settings from printer", e)
            null
        } catch (e: SecurityException) {
            Log.e(TAG, "Bluetooth permission denied reading printer settings", e)
            null
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error reading printer settings", e)
            null
        } finally {
            try {
                connection?.close()
            } catch (_: Exception) {
            }
        }
    }
}
