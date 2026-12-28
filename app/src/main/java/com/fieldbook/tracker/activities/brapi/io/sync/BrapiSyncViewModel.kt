package com.fieldbook.tracker.activities.brapi.io.sync

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fieldbook.tracker.R
import com.fieldbook.tracker.activities.brapi.io.sync.BrapiSyncEngine.ImageUploadEvent
import com.fieldbook.tracker.activities.brapi.io.sync.BrapiSyncEngine.PendingResyncChoice
import com.fieldbook.tracker.brapi.model.FieldBookImage
import com.fieldbook.tracker.brapi.model.Observation
import com.fieldbook.tracker.database.DataHelper
import com.fieldbook.tracker.database.repository.TraitRepository
import com.fieldbook.tracker.objects.TraitObject
import com.fieldbook.tracker.preferences.PreferenceKeys
import com.fieldbook.tracker.traits.CategoricalTraitLayout
import com.fieldbook.tracker.traits.formats.Formats
import com.fieldbook.tracker.traits.formats.coders.DateJsonCoder
import com.fieldbook.tracker.utilities.CategoryJsonUtil
import com.fieldbook.tracker.utilities.DateJsonUtil
import com.fieldbook.tracker.utilities.JsonUtil
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Drives the interactive sync screen. The transfer work itself lives in [BrapiSyncEngine], shared
 * with the automatic syncs, this class turns its results into [BrapiExportUiState] and holds the
 * conflict and re-sync choices the user has to make.
 */
@HiltViewModel
class BrapiSyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataHelper: DataHelper,
    private val preferences: SharedPreferences,
    private val traitRepo: TraitRepository,
    private val engine: BrapiSyncEngine,
    private val autoSyncManager: BrapiAutoSyncManager,
    private val reviewDecisions: BrapiReviewDecisions
) : ViewModel() {

    private var brAPIService = engine.newService()

    private val _uiState = MutableStateFlow(BrapiExportUiState())
    val uiState = _uiState.asStateFlow()

    private var localStatus = BrapiSyncEngine.LocalStatus()

    // Conflicts detected during last download that need user resolution
    private var pendingConflicts: List<Pair<Observation, Observation?>> = emptyList()

    // Pending pre-upload re-sync choices where local observations have no BrAPI id.
    private var pendingResyncChoices: List<PendingResyncChoice> = emptyList()
    private val resyncAdoptServerKeys = mutableSetOf<String>()

    // Keeping the local value and uploading a match again are stored in [reviewDecisions] rather
    // than here, so they hold after the screen closes and automatic syncs follow them too.

    private var activeJob: Job? = null

    companion object {
        private const val TAG = "BrapiExportViewModel"
    }

    fun setServerDisplayName(name: String) {
        _uiState.update {
            it.copy(
                brapiServerDisplayName = name
            )
        }
    }

    fun resetClient() {
        brAPIService = engine.newService()
    }

    fun setMergeStrategy(newStrategy: MergeStrategy) {
        _uiState.update {
            it.copy(
                downloadMergeStrategy = newStrategy
            )
        }
    }

    // Load persisted last-checked values from SharedPreferences into the UI state
    private fun loadLastCheckedFromPrefs() {
        val lastDownload = preferences.getString(PreferenceKeys.BRAPI_LAST_CHECKED_DOWNLOAD, null)
        _uiState.update {
            it.copy(
                lastCheckedDownloadText = lastDownload
            )
        }
    }

    // Persist the given last-checked download text
    fun persistLastCheckedDownload(text: String?) {
        preferences.edit { putString(PreferenceKeys.BRAPI_LAST_CHECKED_DOWNLOAD, text) }
        _uiState.update { it.copy(lastCheckedDownloadText = text) }
    }

    /**
     * Records that the study exchanged data with the server, this is what the field detail
     * screen reads for its last sync date.
     */
    private fun markStudySynced() {

        val studyId = uiState.value.study?.studyId ?: return

        engine.markStudySynced(studyId)
    }

    fun refreshLocalStatus() {

        val studyId = uiState.value.study?.studyId ?: return

        localStatus = engine.loadLocalStatus(studyId)

        reviewDecisions.prune(studyId, localStatus)

        _uiState.update {
            it.copy(
                newObservationCount = localStatus.newObservations.size,
                newImageCount = localStatus.newImageObservations.size,
                editedObservationCount = localStatus.editedObservations.size,
                editedImageCount = localStatus.editedImageObservations.size,
                incompleteImageCount = localStatus.incompleteImageObservations.size,
                syncedObservationCount = localStatus.syncedObservations.size,
                syncedImageCount = localStatus.syncedImageObservations.size,
                unsyncableObservationCount = localStatus.unsyncableObservationCount,
            )
        }
    }

    /**
     * Loads initial data for the screen. Safe to call multiple times.
     */
    fun initialize(studyId: Int) {

        viewModelScope.launch(Dispatchers.IO) {

            Log.d(TAG, "Initializing BrapiExportViewModel")

            val fieldObject = dataHelper.getFieldObject(studyId)

            // This screen lists what an automatic sync left for review itself, so the field
            // card's note about it is no longer needed, whichever way the screen was opened.
            autoSyncManager.clearStatus(studyId)

            _uiState.update {
                it.copy(
                    isInitialized = true,
                    study = fieldObject,
                    viewMode = ViewMode.IDLE,
                    isDownloadFinished = false,
                    isUploadFinished = false,
                )
            }

            refreshLocalStatus()
            // load persisted last-checked timestamps into state
            loadLastCheckedFromPrefs()
            clearPendingResyncChoices()
            resyncAdoptServerKeys.clear()

            loadUploadSupport()
            checkForReview()
        }
    }

    /**
     * Asks the server which uploads it accepts, so the screen can grey out the rest. Runs beside
     * the review check rather than as the active job, it never blocks the buttons.
     */
    private fun loadUploadSupport() {
        viewModelScope.launch(Dispatchers.IO) {
            val support = engine.uploadSupport(brAPIService)
            _uiState.update { it.copy(uploadSupport = support) }
        }
    }

    /**
     * Looks for observations that need the user before anything is transferred: changes on both
     * this device and the server, and new observations that already appear on the server. They
     * are listed on the screen, nothing is changed.
     */
    private fun checkForReview() {

        if (activeJob?.isActive == true) return

        val study = _uiState.value.study
        if (study == null || study.studyDbId.isNullOrEmpty()) return

        activeJob = viewModelScope.launch(Dispatchers.IO) {

            val lock = engine.lockFor(study.studyId)

            // Held means an automatic sync of this field is running, say so rather than appear
            // to be checking the server for however long that sync takes.
            _uiState.update {
                it.copy(viewMode = ViewMode.CHECKING, waitingForAutoSync = lock.isLocked)
            }

            try {

                val review = lock.withLock {

                    _uiState.update { it.copy(waitingForAutoSync = false) }

                    // The counts shown were read when the screen opened, an automatic sync that
                    // finished since may have uploaded or downloaded some of them.
                    refreshLocalStatus()

                    // Only shown when the server is really asked, not for a reused result.
                    engine.checkForReview(brAPIService, study) {
                        _uiState.update { it.copy(checkingServer = true) }
                    }
                }

                setPendingConflicts(review.conflicts)

                if (review.resyncChoices.isNotEmpty()) {
                    setPendingResyncChoices(review.resyncChoices)
                } else {
                    clearPendingResyncChoices()
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Upload repeats the conflict check, so a failure here only delays the listing.
                Log.w(TAG, "Review check failed", e)
            } finally {
                _uiState.update {
                    it.copy(viewMode = ViewMode.IDLE, waitingForAutoSync = false, checkingServer = false)
                }
            }
        }
    }

    private fun requestReview() {
        _uiState.update { it.copy(reviewRequest = it.reviewRequest + 1) }
    }

    fun startUpload() {

        if (activeJob?.isActive == true) return

        val study = _uiState.value.study
        if (study == null || study.studyDbId.isNullOrEmpty()) {
            _uiState.update {
                it.copy(
                    isUploadFinished = false,
                    uploadError = context.getString(R.string.study_info_missing)
                )
            }
            return
        }

        // A quick check with what the screen knows, the upload checks again once the server has
        // said what it accepts.
        if (!hasUploadable(_uiState.value.uploadSupport)) {
            _uiState.update {
                it.copy(
                    isUploadFinished = false,
                    uploadError = context.getString(R.string.nothing_to_upload)
                )
            }
            return
        }

        activeJob = viewModelScope.launch(Dispatchers.IO) {

            try {

                // An automatic sync of this study may be running, wait for it and then re-read
                // what is left to upload, it may already have sent some of these observations.
                engine.lockFor(study.studyId).withLock {

                    refreshLocalStatus()

                    // Asked here rather than read from the screen, which allows everything until
                    // the server has answered. Cached after the first time, so this rarely waits.
                    val support = engine.uploadSupport(brAPIService)
                    _uiState.update { it.copy(uploadSupport = support) }

                    // Only what the server accepts counts, the rest is skipped and explained on
                    // the screen.
                    if (!hasUploadable(support)) {
                        _uiState.update {
                            it.copy(
                                viewMode = ViewMode.IDLE,
                                isUploadFinished = false,
                                uploadError = context.getString(R.string.nothing_to_upload)
                            )
                        }
                        return@launch
                    }

                    val uploadImages = _uiState.value.uploadImages && support.images

                    // when these observations were read, recorded as their sync time on upload
                    val syncedAt = localStatus.loadedAt

                    val uploadingNew = support.newObservations && localStatus.newObservations.isNotEmpty()
                    val uploadingEdited = support.editedObservations && localStatus.editedObservations.isNotEmpty()

                    // One download serves the whole upload: the conflict check for edits and the
                    // re-sync check for both kinds. Null when it failed and only new observations
                    // are uploaded, they are then sent without the re-sync check.
                    var serverObservations: List<Observation>? = null

                    if (uploadingNew || uploadingEdited) {

                        _uiState.update {
                            it.copy(
                                viewMode = ViewMode.EXPORTING,
                                isUploadFinished = false,
                                progress = Progress(
                                    message = context.getString(R.string.brapi_review_checking, it.brapiServerDisplayName)
                                )
                            )
                        }

                        serverObservations = try {
                            engine.downloadServerObservations(brAPIService, study)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {

                            Log.e(TAG, "Pre-upload download failed", e)

                            // Without the server copies there is no conflict check, so no edits.
                            if (uploadingEdited) {
                                _uiState.update {
                                    it.copy(
                                        viewMode = ViewMode.IDLE,
                                        // the code itself, so a 401 shows the authentication message
                                        uploadError = (e as? BrapiException)?.code?.toString()
                                            ?: e.message
                                            ?: context.getString(R.string.upload_failed)
                                    )
                                }
                                return@launch
                            }

                            null
                        }
                    }

                    // Edits are only sent once the server copy is known not to have changed too,
                    // otherwise an upload would silently overwrite an edit made elsewhere. Any
                    // conflict found joins the Needs Review card and is held back below.
                    if (uploadingEdited) {

                        val traitsById = traitRepo.getTraits().associateBy { it.id }

                        setPendingConflicts(
                            engine.resolveObservationStatus(
                                serverObservations.orEmpty(),
                                localStatus,
                                traitsById
                            ).conflicts
                        )
                    }

                    // Review items wait for the user, everything else is uploaded.
                    val heldBack = heldBackIds()
                    val newObservations = localStatus.newObservations.filter { it.fieldBookDbId !in heldBack }
                    val editedObservations = localStatus.editedObservations.filter { it.fieldBookDbId !in heldBack }
                    val newImageObservations = localStatus.newImageObservations
                    val editedImageObservations = localStatus.editedImageObservations
                    val incompleteImageObservations = localStatus.incompleteImageObservations

                    if (support.newObservations && newObservations.isNotEmpty()) {

                        _uiState.update {
                            it.copy(
                                viewMode = ViewMode.EXPORTING,
                                isUploadFinished = false,
                                progress = Progress(
                                    message = context.getString(R.string.brapi_export_uploading_new_observations),
                                    total = newObservations.size
                                )
                            )
                        }

                        processObservations(newObservations, serverObservations) { observations, localValues ->
                            engine.processNewObservations(brAPIService, observations, localValues, syncedAt)
                        }
                    }

                    if (support.editedObservations && editedObservations.isNotEmpty()) {

                        _uiState.update {
                            it.copy(
                                viewMode = ViewMode.EXPORTING,
                                isUploadFinished = false,
                                progress = Progress(
                                    message = context.getString(R.string.brapi_export_uploading_edited_observations),
                                    total = editedObservations.size
                                )
                            )
                        }

                        processObservations(editedObservations, serverObservations) { observations, localValues ->
                            engine.processEditedObservations(brAPIService, observations, localValues, syncedAt)
                        }
                    }

                    if (newImageObservations.isNotEmpty() && uploadImages) {

                        _uiState.update {
                            it.copy(
                                viewMode = ViewMode.EXPORTING,
                                isUploadFinished = false,
                                progress = Progress(
                                    message = context.getString(R.string.brapi_export_uploading_new_images),
                                    total = newImageObservations.size,
                                    current = 0,
                                )
                            )
                        }

                        Log.d(TAG, "Uploading new images to BrAPI")

                        processImages(dataHelper.getImageDetails(context, newImageObservations), syncedAt = syncedAt)

                    }

                    val totalImageEdits =
                        editedImageObservations.size + incompleteImageObservations.size

                    if (totalImageEdits > 0 && uploadImages) {

                        _uiState.update {
                            it.copy(
                                viewMode = ViewMode.EXPORTING,
                                isUploadFinished = false,
                                progress = Progress(
                                    message = context.getString(R.string.brapi_export_uploading_new_images),
                                    total = totalImageEdits
                                )
                            )
                        }

                        Log.d(TAG, "Uploading updates to BrAPI images")

                        processImages(
                            dataHelper.getImageDetails(context, editedImageObservations)
                                    + dataHelper.getImageDetails(context, incompleteImageObservations),
                            isNew = false,
                            syncedAt = syncedAt
                        )
                    }
                }

                _uiState.update {
                    it.copy(
                        viewMode = ViewMode.IDLE,
                        isUploadFinished = true,
                    )
                }

            } catch (e: CancellationException) {

                Log.w(TAG, "Upload job was cancelled externally.", e)
                _uiState.update {
                    it.copy(
                        viewMode = ViewMode.IDLE,
                        isUploadFinished = false,
                        uploadError = context.getString(R.string.upload_cancelled)
                    )
                }

            } finally {

                refreshLocalStatus()
            }
        }
    }

    /**
     * Whether anything read by [refreshLocalStatus] can be uploaded to a server with this support.
     */
    private fun hasUploadable(support: BrapiSyncEngine.UploadSupport): Boolean {

        val heldBack = heldBackIds()
        val hasNew = support.newObservations
                && localStatus.newObservations.any { it.fieldBookDbId !in heldBack }
        val hasEdited = support.editedObservations
                && localStatus.editedObservations.any { it.fieldBookDbId !in heldBack }
        val hasImages = _uiState.value.uploadImages && support.images
                && (localStatus.newImageObservations.isNotEmpty()
                || localStatus.editedImageObservations.isNotEmpty()
                || localStatus.incompleteImageObservations.isNotEmpty())

        return hasNew || hasEdited || hasImages
    }

    /**
     * Field Book ids of the observations on the Needs Review card, held back from uploads until
     * the user decides on them.
     */
    private fun heldBackIds(): Set<String> =
        (pendingConflicts.mapNotNull { (_, local) -> local?.fieldBookDbId } +
                pendingResyncChoices.mapNotNull { it.localObservation.fieldBookDbId }).toSet()

    fun startDownload() {

        if (activeJob?.isActive == true) return

        val study = _uiState.value.study
        if (study == null || study.studyDbId.isNullOrEmpty()) {
            _uiState.update {
                it.copy(
                    isDownloadFinished = true,
                    downloadError = context.getString(R.string.study_info_missing),
                )
            }
            return
        }

        activeJob = viewModelScope.launch(Dispatchers.IO) {

            try {

                _uiState.update {
                    it.copy(
                        viewMode = ViewMode.DOWNLOADING,
                        isDownloadFinished = false,
                        progress = Progress(
                            message = context.getString(R.string.brapi_downloading_observations),
                            total = 1
                        )
                    )
                }

                // Wait out any automatic sync of this study, then compare against fresh local data.
                engine.lockFor(study.studyId).withLock {

                    refreshLocalStatus()

                    engine.getObservations(brAPIService, study)
                        .onCompletion { cause ->

                            Log.d(TAG, "Download flow completed with cause: $cause")

                            // record last checked time for download
                            val checkedDownloadText = engine.syncTimestamp()

                            _uiState.update {
                                it.copy(
                                    viewMode = ViewMode.IDLE,
                                    isDownloadFinished = true,
                                    downloadError = if (cause == null) "" else cause.message,
                                    lastCheckedDownloadText = checkedDownloadText

                                )
                            }
                            Log.d(TAG, "Download flow completed. Cause: ${cause?.message}")
                        }
                        .catch { cause ->

                            Log.e(TAG, "Error caught during download flow", cause)

                            _uiState.update {
                                it.copy(
                                    viewMode = ViewMode.IDLE,
                                    downloadError = cause.message
                                        ?: context.getString(R.string.download_failed)
                                )
                            }
                        }
                        .collect { update ->

                            when (update) {
                                is DownloadProgressUpdate.InDownloadProgress -> {
                                    _uiState.update {
                                        it.copy(
                                            progress = it.progress.copy(
                                                current = update.pageCount,
                                                total = update.totalPages,
                                                message = context.getString(
                                                    R.string.brapi_downloading_page,
                                                    update.pageCount,
                                                    update.totalPages
                                                )
                                            )
                                        )
                                    }
                                }

                                is DownloadProgressUpdate.Completed -> {

                                    Log.d(TAG, "Data size: ${update.data.size}")

                                    val resolved = withContext(Dispatchers.IO) {

                                        val traitsById = traitRepo.getTraits().associateBy { it.id }
                                        val resolved = engine.resolveObservationStatus(
                                            update.data,
                                            localStatus,
                                            traitsById
                                        )

                                        val skipped = engine.saveDownloadedObservations(study, resolved, traitsById)

                                        // An update skipped because Collect edited the observation
                                        // during the download is a conflict now, both sides changed.
                                        resolved.copy(
                                            updates = resolved.updates - skipped.toSet(),
                                            conflicts = resolved.conflicts + engine.conflictsFor(
                                                skipped,
                                                engine.loadLocalStatus(study.studyId)
                                            )
                                        )
                                    }

                                    val inserts = resolved.inserts
                                    val updates = resolved.updates
                                    val conflicts = resolved.conflicts

                                    markStudySynced()

                                    setPendingConflicts(conflicts)

                                    if (uiState.value.pendingConflictsCount > 0) {
                                        // notify UI to prompt user
                                        requestReview()
                                        _uiState.update {
                                            it.copy(
                                                viewMode = ViewMode.IDLE,
                                                isDownloadFinished = true,
                                                downloadedInserts = inserts.size,
                                                downloadedUpdates = updates.size,
                                                downloadError = "",
                                            )
                                        }
                                    } else {
                                        _uiState.update {
                                            it.copy(
                                                viewMode = ViewMode.IDLE,
                                                isDownloadFinished = true,
                                                downloadedInserts = inserts.size,
                                                downloadedUpdates = updates.size,
                                                downloadError = if (inserts.isEmpty() && updates.isEmpty()) {
                                                    context.getString(R.string.no_new_or_updated_observations_found)
                                                } else {
                                                    ""
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                }
            } catch (e: CancellationException) {

                Log.w(TAG, "Download job was cancelled externally.", e)

                _uiState.update {
                    it.copy(
                        viewMode = ViewMode.IDLE,
                        isDownloadFinished = true,
                        downloadError = context.getString(R.string.download_cancelled)
                    )
                }

            } finally {

                refreshLocalStatus()

            }
        }
    }

    fun cancelActiveJob() {
        activeJob?.cancel(CancellationException(context.getString(R.string.user_cancelled_operation)))
    }

    fun toggleImageUpload() {
        _uiState.update {
            it.copy(
                uploadImages = !it.uploadImages
            )
        }
    }

    /**
     * Decodes a raw stored observation value into a human-readable display string.
     *  - Categorical: decodes internal JSON (or raw BrAPI token list) to show category labels.
     *  - Date: decodes JSON to show the formatted date or day-of-year per trait settings.
     *  - All other types: returns the value unchanged.
     */
    private fun decodeObservationValueForDisplay(value: String, trait: TraitObject?): String {
        if (value.isBlank() || value == "NA") return value
        if (trait == null) return value
        return when {
            trait.format in CategoricalTraitLayout.POSSIBLE_VALUES -> {
                // Local values are stored as internal JSON; server values may be raw BrAPI tokens.
                // Normalize to internal JSON first, then extract the human-readable labels.
                val encoded = if (value.trim().startsWith("[") && JsonUtil.isJsonValid(value)) {
                    value
                } else {
                    CategoryJsonUtil.encodeDownloadedBrapiCategoricalValue(value, trait.categories)
                }
                try {
                    CategoryJsonUtil.decode(encoded).joinToString(":") { it.label }
                } catch (_: Exception) {
                    value
                }
            }

            trait.format == Formats.DATE.getDatabaseName() -> {
                val decoded = DateJsonUtil.decode(value)
                if (decoded is DateJsonCoder.DateJson) {
                    if (trait.useDayOfYear) decoded.dayOfYear else decoded.formattedDate
                } else value
            }

            else -> value
        }
    }

    // Store pending conflicts for UI to resolve
    private suspend fun setPendingConflicts(found: List<BrapiSyncEngine.Conflict>) {

        val conflicts = uiState.value.study?.studyId
            ?.let { reviewDecisions.unsettled(it, found) }
            ?: found

        pendingConflicts = conflicts.map { Pair(it.serverObservation, it.localObservation) }

        val traitsById = traitRepo.getTraits().associateBy { it.id }

        val uiConflicts = conflicts.map { c ->
            val trait = traitsById[c.localObservation.internalVariableDbId]
                ?: traitsById[c.serverObservation.internalVariableDbId]
            PendingConflictUi(
                brapiId = c.serverObservation.dbId ?: c.localObservation.dbId ?: "",
                localValue = decodeObservationValueForDisplay(
                    c.localObservation.value ?: "",
                    trait
                ),
                serverValue = decodeObservationValueForDisplay(
                    c.serverObservation.value ?: "",
                    trait
                ),
                localDbId = c.localObservation.dbId,
                serverDbId = c.serverObservation.dbId,
                hasTimes = c.localObservation.timestamp != null && c.serverObservation.timestamp != null
            )
        }
        _uiState.update {
            it.copy(
                pendingConflictsCount = uiConflicts.size,
                pendingConflicts = uiConflicts
            )
        }
    }

    /**
     * Apply a user-selected merge strategy to pending conflicts and persist results.
     * Supports Manual strategy where a map of brapiId->choice is provided (true=server, false=local).
     * MostRecent leaves conflicts without both observation times pending, for another strategy.
     */
    fun applyConflictResolution(
        strategy: MergeStrategy,
        manualChoices: Map<String, Boolean>? = null
    ) {
        if (pendingConflicts.isEmpty()) return

        val toUpdateFromServer = mutableListOf<Observation>()
        val toKeepLocal = mutableListOf<BrapiSyncEngine.Conflict>()
        val undecided = mutableListOf<Pair<Observation, Observation?>>()

        fun keepLocal(server: Observation, local: Observation?) {
            local?.let { toKeepLocal.add(BrapiSyncEngine.Conflict(server, it)) }
        }

        when (strategy) {
            is MergeStrategy.Local -> {
                pendingConflicts.forEach { (server, local) -> keepLocal(server, local) }
            }

            is MergeStrategy.Server -> {
                pendingConflicts.forEach { (server, _) -> toUpdateFromServer.add(server) }
            }

            is MergeStrategy.MostRecent -> {
                pendingConflicts.forEach { (server, local) ->
                    val localTime = local?.timestamp
                    val serverTime = server.timestamp
                    when {
                        localTime == null || serverTime == null -> undecided.add(Pair(server, local))
                        localTime > serverTime -> keepLocal(server, local)
                        else -> toUpdateFromServer.add(server)
                    }
                }
            }

            is MergeStrategy.Manual -> {
                // manualChoices: map from brapiId to true (choose server) or false (choose local)
                if (manualChoices == null) return
                Log.d(
                    TAG,
                    "Applying manual conflict resolution with choices: ${manualChoices.keys.size} entries"
                )
                pendingConflicts.forEach { (server, local) ->
                    val id = server.dbId ?: local?.dbId
                    if (id == null) return@forEach
                    if (manualChoices[id] == true) {
                        toUpdateFromServer.add(server)
                    } else {
                        keepLocal(server, local)
                    }
                }
            }
        }

        uiState.value.study?.studyId?.let { reviewDecisions.keepLocal(it, toKeepLocal) }

        // clear what was resolved and update ui state
        pendingConflicts = undecided

        val undecidedIds = undecided.map { (server, local) -> server.dbId ?: local?.dbId ?: "" }.toSet()

        _uiState.update { state ->
            val remaining = state.pendingConflicts.filter { it.brapiId in undecidedIds }
            state.copy(pendingConflictsCount = remaining.size, pendingConflicts = remaining)
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (toUpdateFromServer.isNotEmpty()) {
                val traitsById = traitRepo.getTraits().associateBy { it.id }
                engine.applyServerValues(toUpdateFromServer, traitsById)
            }

            refreshLocalStatus()

        }
    }

    private suspend fun setPendingResyncChoices(choices: List<PendingResyncChoice>) {
        pendingResyncChoices = choices

        val traitsById = traitRepo.getTraits().associateBy { it.id }

        val uiChoices = choices.map { choice ->
            val trait = traitsById[choice.localObservation.internalVariableDbId]
                ?: traitsById[choice.serverObservation.internalVariableDbId]
            PendingResyncChoiceUi(
                key = choice.key,
                localValue = decodeObservationValueForDisplay(
                    choice.localObservation.value ?: "",
                    trait
                ),
                serverValue = decodeObservationValueForDisplay(
                    choice.serverObservation.value ?: "",
                    trait
                ),
                localFieldBookId = choice.localObservation.fieldBookDbId,
                serverDbId = choice.serverObservation.dbId
            )
        }
        _uiState.update {
            it.copy(
                pendingResyncChoicesCount = uiChoices.size,
                pendingResyncChoices = uiChoices
            )
        }
    }

    private fun clearPendingResyncChoices() {
        pendingResyncChoices = emptyList()
        _uiState.update {
            it.copy(
                pendingResyncChoicesCount = 0,
                pendingResyncChoices = emptyList()
            )
        }
    }

    fun applyPendingResyncChoices(applyAsUpdate: Boolean) {
        if (pendingResyncChoices.isEmpty()) return

        val updatesToPersist = mutableListOf<Observation>()

        pendingResyncChoices.forEach { choice ->
            val key = choice.key
            if (applyAsUpdate) {
                resyncAdoptServerKeys.add(key)

                val localObservation = choice.localObservation
                localObservation.value = choice.preservedLocalValue
                localObservation.dbId = choice.serverObservation.dbId
                localObservation.lastSyncedTime = engine.matchedSyncTime(
                    localObservation,
                    choice.serverObservation,
                    choice.sameValue
                )
                updatesToPersist.add(localObservation)
            } else {
                resyncAdoptServerKeys.remove(key)
            }
        }

        // Upload again is kept until the next upload sends it, by this screen or an automatic sync.
        if (!applyAsUpdate) {
            uiState.value.study?.studyId?.let { studyId ->
                reviewDecisions.uploadAsNew(studyId, pendingResyncChoices.map { it.key })
            }
        }

        if (updatesToPersist.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                dataHelper.markObservationsSynced(updatesToPersist)
                refreshLocalStatus()
            }
        }

        clearPendingResyncChoices()

        _uiState.update {
            it.copy(
                uploadError = ""
            )
        }
    }

    /**
     * @param serverObservations the study's observations on the server, downloaded by the upload,
     * for the re-sync check. Null skips the check.
     */
    private suspend fun processObservations(
        observations: List<Observation>,
        serverObservations: List<Observation>?,
        processor: suspend (List<Observation>, Map<String, String>) -> Flow<UploadProgressUpdate>
    ) {
        Log.d(TAG, "Starting upload observations")

        val localValuesByFieldBookId = engine.prepareForUpload(observations)

        val uploadAsNewKeys = uiState.value.study?.studyId
            ?.let { reviewDecisions.get(it).uploadAsNew.toMutableSet() }
            ?: mutableSetOf()

        val preUploadResyncResult = try {
            serverObservations?.let {
                engine.matchResyncCandidates(
                    observations,
                    localValuesByFieldBookId,
                    it,
                    adoptServerKeys = resyncAdoptServerKeys,
                    uploadAsNewKeys = uploadAsNewKeys
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Pre-upload re-sync check failed; continuing with normal upload", e)
            null
        } ?: BrapiSyncEngine.PreUploadResyncResult(observations, emptyList())
        // Matches needing a choice join the Needs Review card and are left out, the rest uploads.
        if (preUploadResyncResult.pendingChoices.isNotEmpty()) {
            setPendingResyncChoices(preUploadResyncResult.pendingChoices)
        }

        val observationsToUpload = preUploadResyncResult.observationsToUpload
        if (observationsToUpload.isEmpty()) {
            Log.d(TAG, "Re-sync check found all observations on the server, skipping upload")
            return
        }

        processor(observationsToUpload, localValuesByFieldBookId)
            .onCompletion { cause ->

                _uiState.update {
                    it.copy(
                        viewMode = ViewMode.IDLE,
                        isUploadFinished = true,
                    )
                }

                Log.d(TAG, "Upload flow completed. Cause: ${cause?.message}")
            }
            .catch { cause ->

                Log.e(TAG, "Error caught during upload flow", cause)

                _uiState.update {
                    it.copy(
                        viewMode = ViewMode.IDLE,
                        uploadError = cause.message ?: context.getString(R.string.upload_failed)
                    )
                }
            }
            .collect { upload ->

                Log.d(TAG, "Upload progress update: $upload")

                when (upload) {
                    is UploadProgressUpdate.InUploadProgress -> {
                        _uiState.update {
                            it.copy(
                                progress = it.progress.copy(
                                    current = upload.items,
                                    total = upload.totalItems
                                )
                            )
                        }
                    }

                    is UploadProgressUpdate.InUploadFailedChunk -> {
                        _uiState.update {
                            it.copy(
                                uploadError = upload.errorCode.toString()
                            )
                        }
                    }

                    is UploadProgressUpdate.Completed -> {

                        // failed chunks still end in Completed, only count data the server took
                        if (upload.new + upload.edited > 0) markStudySynced()

                        _uiState.update {
                            it.copy(
                                uploadInserts = it.uploadInserts + upload.new,
                                uploadEdits = it.uploadEdits + upload.edited,
                                uploadFails = it.uploadFails + upload.incompatible
                            )
                        }
                    }
                }
            }

        Log.d(TAG, "Observation processing complete.")
    }

    private suspend fun processImages(images: List<FieldBookImage>, isNew: Boolean = true, syncedAt: String) {

        engine.processImages(brAPIService, images, isNew, syncedAt) { event ->

            _uiState.update {
                when (event) {
                    is ImageUploadEvent.Message -> it.copy(
                        progress = it.progress.copy(message = event.text)
                    )

                    is ImageUploadEvent.Inserted -> it.copy(
                        uploadImageInserts = it.uploadImageInserts + 1
                    )

                    is ImageUploadEvent.Edited -> it.copy(
                        uploadImageEdits = it.uploadImageEdits + 1
                    )

                    is ImageUploadEvent.Failed -> it.copy(
                        uploadImageFails = it.uploadImageFails + 1
                    )

                    is ImageUploadEvent.Finished -> it.copy(
                        progress = it.progress.copy(
                            current = it.progress.current + 1,
                            message = event.message
                        )
                    )
                }
            }
        }
    }
}
