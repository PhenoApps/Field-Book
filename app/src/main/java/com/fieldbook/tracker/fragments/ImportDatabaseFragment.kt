package com.fieldbook.tracker.fragments

import android.app.ProgressDialog
import android.os.Bundle
import android.text.Html
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.fieldbook.tracker.R
import com.fieldbook.tracker.utilities.Utils
import com.fieldbook.tracker.viewmodels.ImportDatabaseViewModel
import com.fieldbook.tracker.viewmodels.ImportDatabaseViewModel.State
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Imports a database file and shows its progress, then removes itself.
 * Add it without a back stack entry.
 */
@AndroidEntryPoint
class ImportDatabaseFragment : Fragment() {

    companion object {
        const val TAG = "ImportDatabaseFragment"
        const val FILE_EXTRA = "file"
        private const val STARTED = "started"
    }

    private val viewModel: ImportDatabaseViewModel by viewModels()

    private var dialog: ProgressDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Android recreates this fragment when it restarts the screen, sometimes long after the
        // import. Importing again would replace everything collected since.
        if (savedInstanceState?.getBoolean(STARTED) != true) {
            viewModel.start(arguments?.getString(FILE_EXTRA, null))
        }

        lifecycleScope.launch(Dispatchers.Main) {
            viewModel.state.collect { state ->
                when (state) {
                    State.RUNNING -> showProgressBarLoadingDialog()
                    // restored after the app was closed, there is nothing left to follow
                    State.IDLE -> removeSelf()
                    State.DONE -> removeSelf()
                    State.FAILED -> {
                        Utils.makeToast(context, getString(R.string.import_error_general))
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
