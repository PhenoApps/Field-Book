package com.fieldbook.tracker.activities.brapi.io.sync

import android.widget.ProgressBar
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.fieldbook.tracker.R
import com.fieldbook.tracker.activities.brapi.io.sync.BrapiAutoSyncManager.IncomingData
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Holds Collect back until running automatic syncs have saved what they download.
 *
 * Collect does not reload while it is open, so a value downloaded for the plot on screen would be
 * overwritten by the next entry without the user seeing it. Saving a large download also locks the
 * database, which would freeze Collect. Uploads are safe beside it and are not waited for.
 */
class BrapiCollectGate @Inject constructor(
    private val autoSyncManager: BrapiAutoSyncManager
) {

    private var waiting: Job? = null

    /**
     * Runs [open] right away when no sync has data to save. Otherwise shows a dialog and runs it
     * once the data is saved, or the user skips the sync, or never if they cancel.
     */
    fun openWhenReady(activity: FragmentActivity, open: Runnable) {

        if (waiting?.isActive == true) return

        if (autoSyncManager.currentIncomingData() == IncomingData.NONE) {
            open.run()
            return
        }

        val dialog = AlertDialog.Builder(activity, R.style.AppAlertDialog)
            .setTitle(R.string.brapi_sync_collect_wait_title)
            .setMessage(R.string.brapi_sync_collect_wait_message)
            .setView(ProgressBar(activity).apply { isIndeterminate = true })
            .setPositiveButton(R.string.brapi_sync_collect_wait_skip, null)
            .setNegativeButton(R.string.dialog_cancel, null)
            .create()

        dialog.setCanceledOnTouchOutside(false)
        dialog.show()

        // Set after show so a tap does not close the dialog, the sync may have started saving just
        // before it and then still has to be waited for.
        val skipButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        skipButton.setOnClickListener { autoSyncManager.skipDownloads() }

        val job = activity.lifecycleScope.launch {

            // null when the activity is destroyed first
            val ready = try {
                autoSyncManager.incomingData
                    .flowWithLifecycle(activity.lifecycle)
                    .onEach { skipButton.isEnabled = it == IncomingData.DOWNLOADING }
                    .firstOrNull { it == IncomingData.NONE }
            } finally {
                dialog.dismiss()
            }

            if (ready != null) open.run()
        }

        waiting = job

        if (job.isActive) dialog.setOnDismissListener { job.cancel() }
    }
}
