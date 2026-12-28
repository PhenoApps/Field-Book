package com.fieldbook.tracker.activities.brapi.io.sync

import com.fieldbook.tracker.brapi.model.Observation
import com.fieldbook.tracker.objects.FieldObject

sealed class DownloadProgressUpdate {
    data class InDownloadProgress(val pageCount: Int, val totalPages: Int) : DownloadProgressUpdate()
    data class Completed(val data: List<Observation>) : DownloadProgressUpdate()
}

sealed class UploadProgressUpdate {
    data class InUploadProgress(val items: Int, val totalItems: Int) : UploadProgressUpdate()
    data class InUploadFailedChunk(val errorCode: Int, val failedChunk: List<Observation>) : UploadProgressUpdate()
    data class Completed(val incompatible: Int, val new: Int, val edited: Int) : UploadProgressUpdate()
}

sealed class MergeStrategy {
    object Local : MergeStrategy()
    object Server : MergeStrategy()
    object MostRecent : MergeStrategy()
    object Manual : MergeStrategy()
}

/**
 * UI-friendly representation of a single conflicting observation pair
 */
data class PendingConflictUi(
    val brapiId: String,
    val localValue: String,
    val serverValue: String,
    val localDbId: String?,
    val serverDbId: String?,
    // false when either observation has no time, so the most recent one cannot be told
    val hasTimes: Boolean = true
)

data class PendingResyncChoiceUi(
    val key: String,
    val localValue: String,
    val serverValue: String,
    val localFieldBookId: String?,
    val serverDbId: String?
)

data class Progress(
    val message: String = "",
    val current: Int = 0,
    val total: Int = 1,
) {
    val primaryProgress: Float get() = if (total > 0) current.toFloat() / total.toFloat() else 0f
}

data class BrapiExportUiState(

    val brapiServerDisplayName: String = "BrAPI",

    val isInitialized: Boolean = false,
    val study: FieldObject? = null,

    val viewMode: ViewMode = ViewMode.IDLE, // IDLE, EXPORTING, DOWNLOADING, SAVING

    val isUploadFinished: Boolean = false,
    val uploadError: String? = null,

    val uploadImages: Boolean = true, //toggle to upload images or not in the UI

    val isDownloadFinished: Boolean = false,
    val downloadError: String? = null,
    val downloadSuccessMessage: String? = null,
    val downloadMergeStrategy: MergeStrategy = MergeStrategy.Local,

    // Progress
    val progress: Progress = Progress(),

    // Data for UI cards
    val newObservationCount: Int = 0,
    val newImageCount: Int = 0,
    val editedObservationCount: Int = 0,
    val editedImageCount: Int = 0,
    val incompleteImageCount: Int = 0,
    val syncedObservationCount: Int = 0,
    val syncedImageCount: Int = 0,

    // Observations collected on traits that did not come from this brapi server. These can never
    // be uploaded, so they are only summarized for the user.
    val unsyncableObservationCount: Int = 0,

    // Download results for user to confirm
    val downloadedInserts: Int = 0,
    val downloadedUpdates: Int = 0,
    val downloadFails: Int = 0,

    //Upload results for user to review
    val uploadInserts: Int = 0,
    val uploadEdits: Int = 0,
    val uploadFails: Int = 0,

    val uploadImageInserts: Int = 0,
    val uploadImageEdits: Int = 0,
    val uploadImageFails: Int = 0,

    // Optional text to show when the download button was last checked
    val lastCheckedDownloadText: String? = null,
    // Number of conflicts detected during last download that require user resolution
    val pendingConflictsCount: Int = 0,
    // Detailed pending conflicts for UI display (server/local pairs)
    val pendingConflicts: List<PendingConflictUi> = emptyList(),
    // Pre-upload re-sync matches for observations with no local BrAPI id.
    val pendingResyncChoicesCount: Int = 0,
    val pendingResyncChoices: List<PendingResyncChoiceUi> = emptyList(),
    // Bumped when an action (download, upload) finds items to review, so the screen opens the
    // matching dialog. Items found when the screen opens are only listed until the user asks.
    val reviewRequest: Int = 0,
    // While CHECKING, an automatic sync of this study still holds it, the check waits for it.
    val waitingForAutoSync: Boolean = false,
    // While CHECKING, the server is being asked, rather than the last automatic sync's result reused.
    val checkingServer: Boolean = false,
    // Which uploads the server lists in serverinfo, all allowed until it is known.
    val uploadSupport: BrapiSyncEngine.UploadSupport = BrapiSyncEngine.UploadSupport(),
)

enum class ViewMode {
    IDLE,
    CHECKING, // looking for observations that need review when the screen opens
    EXPORTING,
    DOWNLOADING,
    SAVING
}
