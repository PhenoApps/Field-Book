package com.fieldbook.tracker.utilities

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.fieldbook.tracker.R
import com.fieldbook.tracker.objects.TraitObject
import com.zebra.sdk.comm.BluetoothConnection
import com.zebra.sdk.comm.ConnectionException
import com.zebra.sdk.printer.SGD
import com.zebra.sdk.printer.ZebraPrinterFactory
import com.zebra.sdk.printer.ZebraPrinterLanguageUnknownException


/**
 * A thread implementation for communicating with Zebra printers using the ZSDK_ANDROID_API.jar
 */
class PrintThread(private val ctx: Context, private val btName: String) : Thread() {

    //the list of labels to print, this is always the same label but multiple copies
    private var mLabelCommands = listOf<String>()

    //the broadcaster to send messages back to the trait layout
    private var mLocalBroadcast: LocalBroadcastManager? = null

    //the trait and plot to attach the print count to in the database
    private var plotId: String = ""
    private var trait: TraitObject? = null

    //the command the bluetooth util class uses
    fun print(labels: List<String>, plotId: String, trait: TraitObject?) {
        mLabelCommands = labels
        this.plotId = plotId
        this.trait = trait
        start()
    }

    /**
     * When the thread begins a connection is set using the Zebra api.
     * When a connection is establish a print is attempted.
     * Many errors could happen here such as no paper or the head is open.
     * An error message or a success message is sent back via the broadcast manager.
     */
    override fun run() {

        if (Looper.myLooper() == null) {
            Looper.prepare()
        }

        mLocalBroadcast = LocalBroadcastManager.getInstance(ctx)

        if (btName.isBlank()) {

            val notPaired = ctx.getString(R.string.no_device_paired)

            Toast.makeText(ctx, notPaired, Toast.LENGTH_SHORT).show()

        } else {

            val mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter()

            val pairedDevices = mBluetoothAdapter.bondedDevices.filter {
                it.name == btName
            }

            if (pairedDevices.isNotEmpty()) {

                val bc = BluetoothConnection(pairedDevices[0].address)

                try {

                    bc.open()

                    val printer = ZebraPrinterFactory.getInstance(bc)

                    val linkOsPrinter = ZebraPrinterFactory.createLinkOsPrinter(printer)

                    if (linkOsPrinter == null) {

                        sendMessage(R.string.printer_not_connected)

                    } else {

                        val printerStatus = linkOsPrinter.currentStatus

                        getPrinterStatus(bc)

                        val printerOpen = ctx.getString(R.string.printer_open)
                        val printerPaused = ctx.getString(R.string.printer_paused)
                        val noPaper = ctx.getString(R.string.printer_empty)
                        val notConnected = ctx.getString(R.string.printer_not_connected)

                        val intent = Intent("printer_message")

                        if (printerStatus.isReadyToPrint) {

                            mLabelCommands.forEach { label ->

                                printer.sendCommand(label)

                            }

                            intent.putExtra("numLabels", mLabelCommands.size)
                            intent.putExtra("plotId", plotId)
                            intent.putExtra("traitId", trait?.id)
                            intent.putExtra("traitFormat", trait?.format)

                        } else if (printerStatus.isHeadOpen) {

                            intent.putExtra("message", printerOpen)

                        } else if (printerStatus.isPaused) {

                            intent.putExtra("message", printerPaused)

                        } else if (printerStatus.isPaperOut) {

                            intent.putExtra("message", noPaper)

                        } else {

                            intent.putExtra("message", notConnected)

                        }

                        mLocalBroadcast?.sendBroadcast(intent)

                    }
                } catch (e: ConnectionException) {

                    //printer is off, out of range, or dropped the connection
                    e.printStackTrace()

                    sendMessage(R.string.printer_not_connected)

                } catch (e: ZebraPrinterLanguageUnknownException) {

                    e.printStackTrace()

                    sendMessage(R.string.printer_not_connected)

                } finally {

                    //closing throws when the connection already dropped, which would crash the app
                    try {

                        bc.close()

                    } catch (e: ConnectionException) {

                        e.printStackTrace()

                    }
                }
            } else {

                //the saved printer is no longer paired
                sendMessage(R.string.printer_not_connected)

            }
        }
    }

    /**
     * Sends an error message back to the trait layout, which shows it as a toast.
     */
    private fun sendMessage(@StringRes message: Int) {

        mLocalBroadcast?.sendBroadcast(
            Intent("printer_message").putExtra("message", ctx.getString(message))
        )

    }

    @Throws(ConnectionException::class)
    private fun getPrinterStatus(connection: BluetoothConnection) {

        SGD.SET("device.languages", "zpl", connection)

    }
}
