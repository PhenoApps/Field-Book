package com.fieldbook.tracker.viewmodels

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fieldbook.tracker.R
import com.fieldbook.tracker.database.DataHelper
import com.fieldbook.tracker.utilities.ZipUtil
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.phenoapps.utils.BaseDocumentTreeUtil
import java.io.File
import java.io.IOException
import java.io.ObjectOutputStream
import java.util.UUID
import javax.inject.Inject

/**
 * Runs a database export apart from the screen that started it, so a restart of that screen
 * neither interrupts the export nor starts it again.
 */
@HiltViewModel
class ExportDatabaseViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: SharedPreferences
) : ViewModel() {

    companion object {
        private const val TAG = "ExportDatabaseViewModel"
    }

    sealed interface State {
        data object Idle : State
        data object Running : State
        data class Done(val file: DocumentFile) : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state = _state.asStateFlow()

    fun start(fileName: String?) {

        if (_state.value != State.Idle) return

        _state.value = State.Running

        viewModelScope.launch(Dispatchers.IO) {

            _state.value = runCatching {

                State.Done(exportDatabase(fileName!!))

            }.getOrElse { e ->

                Log.e(TAG, "Database export failed", e)

                State.Failed
            }
        }
    }

    private fun exportDatabase(fileName: String): DocumentFile {
        val dbPath = DataHelper.getDatabasePath(context)
        val databaseDir = BaseDocumentTreeUtil.getDirectory(context, R.string.dir_database)
        val zipFile = databaseDir!!.createFile("*/*", "$fileName.zip")
        val tempName = UUID.randomUUID().toString()
        val tempOutput = databaseDir.createFile("*/*", tempName)
        val tempStream = BaseDocumentTreeUtil.getFileOutputStream(context, R.string.dir_database, tempName)
        val objectStream = ObjectOutputStream(tempStream)
        val zipOutput = context.contentResolver.openOutputStream(zipFile!!.uri)
        objectStream.writeObject(preferences.all)
        objectStream.close()
        tempStream?.close()
        ZipUtil.Companion.zip(
            context,
            arrayOf(DocumentFile.fromFile(File(dbPath)), tempOutput!!),
            zipOutput
        )
        if (!tempOutput.delete()) {
            throw IOException("Could not delete $tempName")
        }
        return zipFile
    }
}
