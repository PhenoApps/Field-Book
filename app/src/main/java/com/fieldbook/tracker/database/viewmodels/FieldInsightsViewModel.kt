package com.fieldbook.tracker.database.viewmodels

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fieldbook.tracker.R
import com.fieldbook.tracker.database.repository.FieldInsightsRepository
import com.fieldbook.tracker.insights.FieldInsightsData
import com.fieldbook.tracker.insights.GroupSort
import com.fieldbook.tracker.insights.InsightSettings
import com.fieldbook.tracker.insights.MapColorMode
import com.fieldbook.tracker.preferences.GeneralKeys
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FieldInsightsViewModel @Inject constructor(
    private val repo: FieldInsightsRepository,
    private val prefs: SharedPreferences,
) : ViewModel() {

    companion object {
        private const val TAG = "FieldInsightsViewModel"
    }

    private val _uiState = MutableStateFlow<FieldInsightsUiState>(FieldInsightsUiState.Loading)
    val uiState: StateFlow<FieldInsightsUiState> = _uiState.asStateFlow()

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<InsightSettings> = _settings.asStateFlow()

    /** Applies and saves the settings. They are shared by every field, so they outlast this screen. */
    fun updateSettings(settings: InsightSettings) {
        _settings.value = settings
        prefs.edit {
            putString(GeneralKeys.FIELD_INSIGHTS_MAP_ROW_ATTRIBUTE, settings.rowAttribute)
            putString(GeneralKeys.FIELD_INSIGHTS_MAP_COLUMN_ATTRIBUTE, settings.columnAttribute)
            putString(GeneralKeys.FIELD_INSIGHTS_MAP_COLOR_MODE, settings.mapColorMode.name)
            putString(GeneralKeys.FIELD_INSIGHTS_COMPARE_SORT, settings.groupSort.name)
        }
    }

    private fun readSettings(): InsightSettings {
        val defaults = InsightSettings()
        return InsightSettings(
            rowAttribute = prefs.getString(GeneralKeys.FIELD_INSIGHTS_MAP_ROW_ATTRIBUTE, null),
            columnAttribute = prefs.getString(GeneralKeys.FIELD_INSIGHTS_MAP_COLUMN_ATTRIBUTE, null),
            // A stored name this version no longer has falls back to the default.
            mapColorMode = prefs.getString(GeneralKeys.FIELD_INSIGHTS_MAP_COLOR_MODE, null)
                ?.let { name -> MapColorMode.entries.firstOrNull { it.name == name } }
                ?: defaults.mapColorMode,
            groupSort = prefs.getString(GeneralKeys.FIELD_INSIGHTS_COMPARE_SORT, null)
                ?.let { name -> GroupSort.entries.firstOrNull { it.name == name } }
                ?: defaults.groupSort
        )
    }

    private var loadedStudyId: Int? = null

    /** Loads once per field; a configuration change keeps the loaded data. */
    fun load(studyId: Int) {

        if (studyId == loadedStudyId && _uiState.value !is FieldInsightsUiState.Error) return
        loadedStudyId = studyId

        viewModelScope.launch {
            _uiState.value = FieldInsightsUiState.Loading

            runCatching { repo.load(studyId) }
                .onSuccess { data ->
                    _uiState.value = data?.let { FieldInsightsUiState.Success(it) }
                        ?: FieldInsightsUiState.Error(R.string.field_insights_error_loading)
                }
                .onFailure { e ->
                    Log.e(TAG, "Error loading field insights: ", e)
                    _uiState.value = FieldInsightsUiState.Error(R.string.field_insights_error_loading)
                }
        }
    }
}

sealed class FieldInsightsUiState {
    object Loading : FieldInsightsUiState()
    data class Success(val data: FieldInsightsData) : FieldInsightsUiState()
    data class Error(val messageRes: Int) : FieldInsightsUiState()
}
