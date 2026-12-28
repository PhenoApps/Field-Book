package com.fieldbook.tracker.activities.brapi.io.sync

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.fieldbook.tracker.activities.brapi.io.sync.BrapiSyncEngine.AutoSyncResult
import com.fieldbook.tracker.brapi.service.BrAPIService
import com.fieldbook.tracker.database.DataHelper
import com.fieldbook.tracker.objects.FieldObject
import com.fieldbook.tracker.objects.ImportFormat
import com.fieldbook.tracker.preferences.PreferenceKeys
import com.fieldbook.tracker.utilities.Utils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs [BrapiSyncEngine.autoSync] outside of any screen, for syncing on field open, and publishes
 * each study's progress so field details can show it.
 */
@Singleton
class BrapiAutoSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: SharedPreferences,
    private val database: DataHelper,
    private val engine: BrapiSyncEngine
) {

    companion object {
        private const val TAG = "BrapiAutoSyncManager"
    }

    enum class Stage {
        DOWNLOADING, // nothing written yet, can still be skipped
        SAVING,
        UPLOADING
    }

    sealed class AutoSyncStatus {
        /**
         * @param runId tells this sync apart from a skipped one of the same study still winding down
         */
        data class Running(val runId: Long, val stage: Stage = Stage.DOWNLOADING) : AutoSyncStatus()
        data class Done(val result: AutoSyncResult) : AutoSyncStatus()
    }

    /**
     * Server data that running syncs, of any study, have yet to save. Collect waits for it, see
     * [BrapiCollectGate].
     */
    enum class IncomingData {
        NONE,
        DOWNLOADING, // can be skipped, see skipDownloads
        SAVING
    }

    // Requests started from a screen must outlive it, the sync keeps going if the user navigates away.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow<Map<Int, AutoSyncStatus>>(emptyMap())
    val status: StateFlow<Map<Int, AutoSyncStatus>> = _status.asStateFlow()

    val incomingData: Flow<IncomingData> = _status.map { incomingData(it) }.distinctUntilChanged()

    private val jobs = ConcurrentHashMap<Int, Job>()
    private val lastRunId = AtomicLong(0)

    /**
     * Whether an automatic sync can reach the server at all right now.
     */
    fun canSync(): Boolean = preferences.getBoolean(PreferenceKeys.BRAPI_ENABLED, false)
            && BrAPIService.hasValidBaseUrl(context)
            && Utils.isConnected(context)

    /**
     * Fields that belong to the configured BrAPI server and are still in use.
     */
    fun eligibleFields(): List<FieldObject> = database.getAllFieldObjects().filter { field ->
        field.dataSourceFormat == ImportFormat.BRAPI
                && !field.archived
                && BrAPIService.checkMatchBrapiUrl(context, field.dataSource)
    }

    /**
     * Starts a sync of one study unless one is already running for it.
     */
    fun requestSync(studyId: Int) {

        val runId = lastRunId.incrementAndGet()

        if (!markRunning(studyId, runId)) return

        val previous = jobs[studyId]

        jobs[studyId] = scope.launch {
            // Only still running if it was skipped, it holds the study until its request returns.
            previous?.join()
            sync(studyId, runId)
        }
    }

    fun currentIncomingData(): IncomingData = incomingData(_status.value)

    private fun incomingData(statuses: Map<Int, AutoSyncStatus>): IncomingData {

        val stages = statuses.values.filterIsInstance<AutoSyncStatus.Running>().map { it.stage }

        return when {
            Stage.SAVING in stages -> IncomingData.SAVING
            Stage.DOWNLOADING in stages -> IncomingData.DOWNLOADING
            else -> IncomingData.NONE
        }
    }

    /**
     * Stops every sync that has not started saving its download, nothing of it is saved or
     * uploaded. One already saving or uploading carries on.
     */
    fun skipDownloads() {

        var skipped = emptySet<Int>()

        // Taken off the status in the same update that checks the stage, so a sync that is about to
        // save either claimed it first and is left alone, or finds itself skipped.
        _status.update { current ->
            skipped = current.filterValues {
                it is AutoSyncStatus.Running && it.stage == Stage.DOWNLOADING
            }.keys
            current - skipped
        }

        skipped.forEach { jobs[it]?.cancel() }

        Log.d(TAG, "Skipped automatic syncs of studies $skipped")
    }

    /**
     * Forgets the last automatic result for a study, once a manual sync has superseded it.
     */
    fun clearStatus(studyId: Int) {
        _status.update { current ->
            if (current[studyId] is AutoSyncStatus.Done) current - studyId else current
        }
    }

    /**
     * Claims the study for a sync, false if one is already running. Check and set happen in one
     * update so two quick requests cannot both start.
     */
    private fun markRunning(studyId: Int, runId: Long): Boolean {

        var claimed = false

        _status.update { current ->
            claimed = current[studyId] !is AutoSyncStatus.Running
            if (claimed) current + (studyId to AutoSyncStatus.Running(runId)) else current
        }

        return claimed
    }

    /**
     * Moves a sync to its next stage, false if it is no longer in [from] because it was skipped.
     */
    private fun advance(studyId: Int, runId: Long, from: Stage, to: Stage): Boolean {

        var advanced = false

        _status.update { current ->
            advanced = current[studyId] == AutoSyncStatus.Running(runId, from)
            if (advanced) current + (studyId to AutoSyncStatus.Running(runId, to)) else current
        }

        return advanced
    }

    private suspend fun sync(studyId: Int, runId: Long) {

        var result: AutoSyncResult? = null

        try {

            result = engine.autoSync(
                studyId,
                claimSave = { advance(studyId, runId, Stage.DOWNLOADING, Stage.SAVING) },
                onSaved = { advance(studyId, runId, Stage.SAVING, Stage.UPLOADING) }
            )

            Log.d(TAG, "Automatic sync of study $studyId finished: $result")

        } finally {

            val finished = result

            // A skipped sync ends here late, the status may already belong to the next one.
            _status.update { current ->
                val running = current[studyId] as? AutoSyncStatus.Running
                when {
                    running?.runId != runId -> current
                    finished != null -> current + (studyId to AutoSyncStatus.Done(finished))
                    else -> current - studyId
                }
            }
        }
    }
}
