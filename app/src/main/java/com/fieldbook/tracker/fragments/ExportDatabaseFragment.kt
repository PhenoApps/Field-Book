package com.fieldbook.tracker.fragments

import android.app.ProgressDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.text.Html
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.fieldbook.tracker.R
import com.fieldbook.tracker.utilities.FileUtil
import com.fieldbook.tracker.utilities.Utils
import com.fieldbook.tracker.viewmodels.ExportDatabaseViewModel
import com.fieldbook.tracker.viewmodels.ExportDatabaseViewModel.State
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Exports the database to a zip file and shows its progress, then removes itself.
 * Add it without a back stack entry.
 */
@AndroidEntryPoint
class ExportDatabaseFragment : Fragment() {

    companion object {
        const val TAG = "ExportDatabaseFragment"
        const val EXTRA_FILE_NAME = "file_name"
        private const val STARTED = "started"
    }

    @Inject
    lateinit var preferences: SharedPreferences

    private val viewModel: ExportDatabaseViewModel by viewModels()

    private var dialog: ProgressDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Android recreates this fragment when it restarts the screen, don't export again
        if (savedInstanceState?.getBoolean(STARTED) != true) {
            viewModel.start(arguments?.getString(EXTRA_FILE_NAME, null))
        }

        lifecycleScope.launch(Dispatchers.Main) {
            viewModel.state.collect { state ->
                when (state) {
                    is State.Running -> showProgressBarLoadingDialog()
                    // restored after the app was closed, there is nothing left to follow
                    is State.Idle -> removeSelf()
                    is State.Done -> {
                        shareExport(state.file)
                        removeSelf()
                    }
                    is State.Failed -> {
                        Utils.makeToast(context, getString(R.string.export_error_general))
                        removeSelf()
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STARTED, true)
    }

    override fun onDestroy() {
        super.onDestroy()
        dialog?.dismiss()
    }

    private fun shareExport(file: DocumentFile) {

        val message = runCatching {
            FileUtil.shareFile(requireContext(), preferences, file)
        }.fold({ R.string.export_complete }, { R.string.export_error_general })

        Utils.makeToast(context, getString(message))
    }

    private fun removeSelf() {
        dialog?.dismiss()
        parentFragmentManager.beginTransaction().remove(this).commitAllowingStateLoss()
    }

    private fun showProgressBarLoadingDialog() {
        // show only if the fragment is added to the activity
        if (isAdded) {
            dialog = ProgressDialog(context, R.style.AppAlertDialog)
            dialog?.isIndeterminate = true
            dialog?.setCancelable(false)
            dialog?.setMessage(
                Html
                    .fromHtml(getString(R.string.import_dialog_importing))
            )
            dialog?.show()
        }
    }
}
