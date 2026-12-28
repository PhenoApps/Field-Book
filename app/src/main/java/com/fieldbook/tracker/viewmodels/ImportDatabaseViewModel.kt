package com.fieldbook.tracker.viewmodels

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fieldbook.tracker.activities.CollectActivity
import com.fieldbook.tracker.database.DataHelper
import com.fieldbook.tracker.preferences.GeneralKeys
import com.fieldbook.tracker.utilities.FieldSwitchImpl
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Runs a database import apart from the screen that started it, so a restart of that screen
 * neither interrupts the import nor starts it again.
 */
@HiltViewModel
class ImportDatabaseViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: DataHelper,
    private val preferences: SharedPreferences
) : ViewModel() {

    companion object {
        private const val TAG = "ImportDatabaseViewModel"
    }

    enum class State { IDLE, RUNNING, DONE, FAILED }

    private val _state = MutableStateFlow(State.IDLE)
    val state = _state.asStateFlow()

    fun start(fileString: String?) {

        if (_state.value != State.IDLE) return

        _state.value = State.RUNNING

        viewModelScope.launch(Dispatchers.IO) {

            val imported = fileString == null || importSelectedFile(fileString)

            selectFirstField()

            CollectActivity.reloadData = true

            _state.value = if (imported) State.DONE else State.FAILED
        }
    }

    /**
     * @return false if the import failed
     */
    private fun importSelectedFile(fileString: String): Boolean {

        return try {

            val file = DocumentFile.fromSingleUri(context, fileString.toUri())

            if (file?.name != null) {

                database.close()

                database.open()

                database.importDatabase(file) // (handles both .db and .zip)

                //clear old preferences if we imported a .db file without any other data
                //zip files should contain preference data
                if (file.name?.endsWith(".db") == true) {

                    clearPreferences()

                }
            }

            true

        } catch (e: Exception) {

            Log.e(TAG, "Database import failed", e)

            false
        }
    }

    private fun clearPreferences() {

        // clear the previous preferences after a .db import
        preferences.edit {
            putInt(GeneralKeys.SELECTED_FIELD_ID, -1)
            putString(GeneralKeys.UNIQUE_NAME, "")
            putString(GeneralKeys.PRIMARY_NAME, "")
            putString(GeneralKeys.SECONDARY_NAME, "")
            putBoolean(GeneralKeys.IMPORT_FIELD_FINISHED, false)
        }
    }

    /**
     * Queries the database for saved studies and calls switch field for the first one.
     */
    private fun selectFirstField() {

        try {

            database.getAllFieldObjects().firstOrNull()?.let { field ->

                FieldSwitchImpl(context).also { it.database = database }.switchField(field.studyId)

            }

        } catch (e: Exception) {

            Log.e(TAG, "Could not select a field after the import", e)

        }
    }
}
