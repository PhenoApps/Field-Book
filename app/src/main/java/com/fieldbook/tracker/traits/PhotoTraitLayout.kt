package com.fieldbook.tracker.traits

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.util.AttributeSet
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.PreviewView
import com.fieldbook.tracker.R
import com.fieldbook.tracker.activities.CameraActivity
import com.fieldbook.tracker.activities.CollectActivity
import com.fieldbook.tracker.adapters.ImageAdapter
import com.fieldbook.tracker.database.internalTimeFormatter
import com.fieldbook.tracker.objects.RangeObject
import com.fieldbook.tracker.objects.TraitObject
import com.fieldbook.tracker.preferences.GeneralKeys
import com.fieldbook.tracker.provider.GenericFileProvider
import com.fieldbook.tracker.utilities.FileUtil
import com.fieldbook.tracker.utilities.Utils
import com.fieldbook.tracker.utilities.camera.CameraCapabilities
import com.fieldbook.tracker.utilities.camera.CameraControlSettings
import com.fieldbook.tracker.utilities.camera.DualCaptureCallback
import com.fieldbook.tracker.utilities.camera.ZoomChip
import com.fieldbook.tracker.utilities.camera.ZoomSelector
import com.fieldbook.tracker.ui.camera.showCameraSettingsDialog
import com.fieldbook.tracker.utilities.camera.CameraSettingsState
import kotlinx.coroutines.launch
import org.threeten.bp.OffsetDateTime
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicInteger

open class PhotoTraitLayout : CameraTrait {

    companion object {
        const val TAG = "PhotoTrait"
        const val type = "photo"
        const val PICTURE_REQUEST_CODE = 252
    }

    enum class Mode {
        PREVIEW,
        NO_PREVIEW
    }

    private var supportedResolutions: List<Size> = listOf()

    private var cameraCapabilities: CameraCapabilities = CameraCapabilities.NONE

    protected var boundCamera: Camera? = null

    protected var previewHolder: ImageAdapter.PreviewViewHolder? = null
    private var isCameraActive = false

    // the trait the camera was last started for, its settings are only applied when the camera is bound
    private var cameraTraitId: String? = null

    // photos the camera has not finished taking, releasing the camera would cancel them
    private val capturesInProgress = AtomicInteger(0)

    constructor(context: Context?) : super(context)
    constructor(context: Context?, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context?, attrs: AttributeSet?, defStyleAttr: Int) : super(
        context,
        attrs,
        defStyleAttr
    )

    override fun type() = type

    /**
     * Whether this trait may capture RAW (DNG) files alongside JPEGs.
     */
    protected open fun supportsRawCapture() = true

    /**
     * The advanced camera controls requested by the current trait.
     */
    protected open fun controlSettings() = CameraControlSettings.from(currentTrait, supportsRawCapture())

    override fun init(act: Activity) {
        super.init(act)
        isCameraActive = false
    }

    private fun displayPreviewMode(mode: Mode) {

        controller.getCameraXFacade().await(context) {
            if (mode == Mode.NO_PREVIEW) {
                bindNoPreviewLifecycle()
            } else bindPreviewLifecycle()
        }
    }

    /**
     * @param isReady presses are ignored while this is false
     */
    protected fun setupCaptureButton(isReady: () -> Boolean = { true }, takePictureCallback: () -> Unit) {

        shutterButton?.setOnClickListener {

            if (!isLocked && isReady()) {

                if (checkPictureLimit()) {

                    controller.getSoundHelper().playShutter()

                    takePictureCallback()

                } else {

                    Utils.makeToast(
                        context,
                        context.getString(R.string.traits_create_photo_maximum)
                    )
                }
            }
        }
    }

    private fun setup() {

        //we are limited to having everything extend linear layout, there are some cases
        //where the background thread has not loaded all the views and may be null,
        //so reload until we have the preview model
        awaitPreviewHolder {

            scrollToLast()

        }

        shutterButton?.visibility = VISIBLE
        settingsButton?.visibility = VISIBLE
        settingsButton?.isEnabled = true
        settingsButton?.setOnClickListener {
            showSettings()
        }

        connectBtn?.visibility = GONE

        setupCaptureButton {

            capture()

        }

        if (!isCameraActive) {
            isCameraActive = true
            cameraTraitId = currentTrait?.id
            onSettingsChanged()
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun bindCameraForInformation() {

        controller.getCameraXFacade().bindIdentity({ camera, sizes ->

            supportedResolutions = sizes

            cameraCapabilities = CameraCapabilities.from(camera.cameraInfo)

            settingsButton?.isEnabled = true

        }) {
            (context as CollectActivity).finishActivity(Activity.RESULT_CANCELED)
        }
    }

    private fun bindNoPreviewLifecycle() {

        previewHolder?.previewView?.visibility = GONE
        previewHolder?.embiggenButton?.visibility = GONE

        try {

            val resolution = getSupportedResolutionByPreferences()

            var isBound = false

            controller.getCameraXFacade().bindFrontCapture(resolution, controlSettings()) { camera, executor, capture ->

                isBound = true

                boundCamera = camera

                bindZoom(camera, null)

                notifyIfRawUnavailable()

                setupCaptureUi(executor, capture)
            }

            if (!isBound) setupFallbackCapture()

        } catch (e: IllegalArgumentException) {

            e.printStackTrace()

            setupFallbackCapture()
        }
    }

    /**
     * Keeps the shutter usable when the camera can't be started here, by opening a camera app.
     */
    private fun setupFallbackCapture() {

        setupCaptureButton { capture() }
    }

    /**
     * Whether the running camera was started for the current trait. False for a moment after moving
     * to another trait while a photo is still being taken.
     */
    protected fun isCameraForCurrentTrait() = cameraTraitId == currentTrait?.id

    protected fun onCaptureStarted() {

        capturesInProgress.incrementAndGet()
    }

    /**
     * Must be called once for every [onCaptureStarted], whether or not the photo succeeded. Does the
     * restart that was held back if the user moved to another trait meanwhile. Safe to call on any thread.
     */
    protected fun onCaptureFinished() {

        capturesInProgress.decrementAndGet()

        ui.launch {

            val isShown = currentTrait?.format == type()
                    && !collectActivity.isFinishing && !collectActivity.isDestroyed

            if (isShown && !isCameraForCurrentTrait()) startOrRefreshCamera()
        }
    }

    /**
     * Where a photo belongs, taken when the shutter is pressed. Saving can finish seconds later,
     * particularly with RAW, and by then the user may have moved to another entry or trait.
     */
    private class PhotoTarget(
        val studyId: String,
        val obsUnit: RangeObject,
        val trait: TraitObject,
        val location: String
    )

    private fun photoTarget(trait: TraitObject) = PhotoTarget(
        studyId = collectActivity.studyId,
        obsUnit = currentRange,
        trait = trait,
        location = try { collectActivity.locationByPreferences ?: "" } catch (_: Exception) { "" }
    )

    // Overridable hook: wires the shutter once CameraX is bound, with or without a live preview.
    protected open fun setupCaptureUi(executorService: ExecutorService?, capture: ImageCapture) {

        setupCaptureButton(isReady = ::isCameraForCurrentTrait) {

            val target = photoTarget(currentTrait)

            // one file per capture, so the next shot can't overwrite a photo still waiting to be saved
            val captureName = "photo_${System.nanoTime()}"

            val file = File(context.cacheDir, "$captureName.jpg")

            val outputFileOptions = ImageCapture.OutputFileOptions.Builder(file).build()

            executorService?.let {

                onCaptureStarted()

                if (controller.getCameraXFacade().isRawCaptureActive) {

                    val rawFile = File(context.cacheDir, "$captureName.dng")

                    val rawOutputFileOptions = ImageCapture.OutputFileOptions.Builder(rawFile).build()

                    capture.takePicture(rawOutputFileOptions, outputFileOptions, executorService,
                        DualCaptureCallback {
                            onCaptureFinished()
                            savePhoto(target, file, rawFile)
                            file.delete()
                        })

                } else {

                    capture.takePicture(outputFileOptions, executorService,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onError(error: ImageCaptureException) {
                                Log.e(TAG, "Photo capture failed", error)
                                onCaptureFinished()
                                file.delete()
                                notifyPhotoFailed(target)
                            }
                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                onCaptureFinished()
                                savePhoto(target, file, null)
                                file.delete()
                            }
                        })
                }
            }
        }
    }

    private fun notifyIfRawUnavailable() {

        if (controller.getCameraXFacade().rawCaptureFellBack) {

            Utils.makeToast(context, context.getString(R.string.camera_raw_unavailable))
        }
    }

    /**
     * Applies the trait's saved zoom stop to [camera], with [selector] (if any) to change it.
     */
    protected fun bindZoom(camera: Camera, selector: ZoomSelector?) {

        val trait = currentTrait

        // the expanded camera saves zoom on its own copy of the trait, so pick up the latest value
        database.getTraitById(trait.id)?.let { trait.cameraZoomRatio = it.cameraZoomRatio }

        controller.getCameraXFacade().zoom.bind(camera, trait, selector)
    }

    /**
     * Long-pressing the preview re-meters exposure and white balance, then locks them again.
     */
    protected fun setupRemeterGesture(previewView: PreviewView?) {

        if (!controlSettings().needsLock) {
            previewView?.setOnLongClickListener(null)
            return
        }

        previewView?.setOnLongClickListener {

            boundCamera?.let { camera ->

                controller.getCameraXFacade().remeterAndLock(camera, null, controlSettings()) {

                    Utils.makeToast(context, context.getString(R.string.camera_exposure_relocked))
                }
            }

            true
        }
    }

    /**
     * @param orientation this is orientation from Surface class, not to be confused with Exif Orientation
     */
    private fun bindPreviewLifecycle() {

        previewHolder?.previewView?.visibility = VISIBLE

        previewHolder?.previewView?.implementationMode = PreviewView.ImplementationMode.COMPATIBLE

        previewHolder?.embiggenButton?.visibility = VISIBLE

        previewHolder?.embiggenButton?.setOnClickListener {

            launchCameraX()

        }

        try {

            val resolution = getSupportedResolutionByPreferences()

            // use an overridable binding so VideoTraitLayout can request video-capable preview
            bindPreviewLifecycleForMode(resolution)

        } catch (e: IllegalArgumentException) {

            e.printStackTrace()

            setupFallbackCapture()
        }
    }

    // Overridable hook: bind preview lifecycle for a given camera mode. Default uses image capture preview.
    protected open fun bindPreviewLifecycleForMode(resolution: Size?) {
        controller.getCameraXFacade().bindPreview(
            previewHolder?.previewView,
            resolution,
            currentTrait.id,
            null,
            showCropRegion = true,
            controls = controlSettings()
        ) { camera, executor, capture ->

            boundCamera = camera

            bindZoom(camera, previewHolder?.zoomChip?.let(::ZoomChip))

            notifyIfRawUnavailable()

            setupRemeterGesture(previewHolder?.previewView)

            setupCaptureUi( executor, capture)
        }
    }

    private fun getSupportedResolutionByPreferences(): Size? {

        val supportedResolutionPreferredIndex = prefs.getInt(
            GeneralKeys.CAMERA_RESOLUTION,
            0
        )

        var resolution: Size? = null

        if (supportedResolutions.isNotEmpty() && supportedResolutionPreferredIndex < supportedResolutions.size) {

            resolution = supportedResolutions[supportedResolutionPreferredIndex]

        }

        return resolution
    }

    // whether the crop region overlay should be drawn on the inline preview
    protected open fun isCropOverlayEnabled() = true

    protected open fun updateCropRegion() {
        val pv = previewHolder?.previewView ?: getPreviewViewHolder()?.previewView
        if (pv != null) {
            controller.getCameraXFacade().updateCropRegion(
                pv,
                currentTrait.id,
                showCropRegion = isCropOverlayEnabled()
            )
        } else if (isPreviewable()) {
            awaitPreviewHolder {
                val view = previewHolder?.previewView ?: getPreviewViewHolder()?.previewView
                if (view != null) {
                    controller.getCameraXFacade().updateCropRegion(
                        view,
                        currentTrait.id,
                        showCropRegion = isCropOverlayEnabled()
                    )
                }
            }
        }
    }

    override fun loadLayout() {
        super.loadLayout()
        startOrRefreshCamera()
    }

    /**
     * Whether the camera is taking a photo or recording a video, and must not be restarted.
     */
    protected open fun isCameraBusy() = capturesInProgress.get() > 0

    /**
     * Starts the camera if needed. The layout is reused between entries and between traits of the
     * same format: the camera keeps running when only the entry changes, but it is restarted for a
     * different trait because exposure, white balance, RAW and zoom are saved per trait.
     */
    private fun startOrRefreshCamera() {

        if (cameraTraitId != currentTrait?.id && !isCameraBusy()) {
            isCameraActive = false
        }

        if (!isCameraActive) {
            setup()
        } else {
            updateCropRegion()
        }
    }

    override fun showSettings() {

        val trait = currentTrait

        val initial = CameraSettingsState.from(
            prefs,
            trait,
            supportedResolutions,
            cameraCapabilities,
            supportsRawCapture()
        )

        val onCropClick = if (trait?.cropImage == true) {
            { (context as CollectActivity).requestAndCropImage(true, false) }
        } else null

        showCameraSettingsDialog(context as Activity, initial, onCropClick) { state ->
            state.commit(prefs, trait, initial)
            onSettingsChanged()
        }
    }

    override fun onSettingsChanged() {

        val systemEnabled = preferences.getInt(GeneralKeys.CAMERA_SYSTEM, R.id.view_trait_photo_settings_camera_custom_rb)

        if (systemEnabled == R.id.view_trait_photo_settings_camera_system_rb) {

            setupSystemCameraMode()

        } else {

            controller.getCameraXFacade().unbind()

            // nothing to capture with until the camera is bound again, which sets the shutter up
            shutterButton?.setOnClickListener(null)

            previewHolder = null

            loadAdapterItems()

            awaitPreviewHolder {

                setupCameraXMode()

            }
        }
    }

    protected open fun awaitPreviewHolder(callback: () -> Unit) {

        previewHolder = getPreviewViewHolder()

        if (previewHolder == null && isPreviewable()) {

            Handler(Looper.getMainLooper()).postDelayed({
                awaitPreviewHolder(callback)
            }, 500)

        } else {

            callback.invoke()
        }
    }

    private fun setupSystemCameraMode() {

        previewHolder?.previewView?.visibility = GONE

        previewHolder?.embiggenButton?.visibility = GONE

        controller.getCameraXFacade().unbind()

        setupCaptureButton {

            capture()
        }

        loadAdapterItems()

    }

    private fun setupCameraXMode() {

        displayPreviewMode(
            if (prefs.getBoolean(
                    GeneralKeys.CAMERA_SYSTEM_PREVIEW,
                    true
                )
            ) Mode.PREVIEW else Mode.NO_PREVIEW
        )

        bindCameraForInformation()
    }

    /**
     * Saves the photo returned by the expanded camera or the system camera. Both run as their own
     * activity, so the entry can't have changed since the shutter was pressed.
     */
    open fun makeImage(currentTrait: TraitObject): Boolean {

        // claim the DNG synchronously so a quick next shot can't overwrite it
        val rawFile = File(context.cacheDir, TEMPORARY_RAW_NAME)
        val claimedRaw = if (controlSettings().saveRaw && rawFile.exists() && rawFile.length() > 0L) {
            File(context.cacheDir, "raw_${System.nanoTime()}.dng").takeIf { rawFile.renameTo(it) }
        } else {
            rawFile.delete()
            null
        }

        return savePhoto(photoTarget(currentTrait), File(context.cacheDir, TEMPORARY_IMAGE_NAME), claimedRaw)
    }

    /**
     * Saves [file] as a photo for [target], with [rawFile] (if it was written) next to it.
     */
    private fun savePhoto(target: PhotoTarget, file: File, rawFile: File?): Boolean {

        if (!file.exists() || file.length() == 0L) {
            Log.e(TAG, "savePhoto: image file is missing or empty — camera may not have written to the output URI")
            rawFile?.delete()
            notifyPhotoFailed(target)
            return false
        }

        val uri = file.inputStream().use { stream ->

            val data = stream.readBytes()

            saveJpegToStorage(
                data,
                target.obsUnit,
                target.trait,
                FileUtil.sanitizeFileName(OffsetDateTime.now().format(internalTimeFormatter)),
                SaveState.SINGLE_SHOT,
                studyId = target.studyId,
                location = target.location
            )
        }

        rawFile?.takeIf { it.exists() && it.length() > 0L }?.let { saveCompanionRaw(uri, target.trait, it) }

        if (uri == Uri.EMPTY) {
            Log.e(TAG, "savePhoto: unable to create a file for the photo")
            notifyPhotoFailed(target)
            return false
        }

        return true
    }

    /**
     * Names the entry, since the user may already have moved on from it. Safe to call on any thread.
     */
    private fun notifyPhotoFailed(target: PhotoTarget) {

        ui.launch {
            Utils.makeToast(
                context,
                context.getString(R.string.camera_photo_failed_for_entry, target.obsUnit.uniqueId)
            )
        }
    }

    /**
     * When button is pressed, create a cached image and switch to the camera intent.
     * CollectActivity will receive REQUEST_IMAGE_CAPTURE and call this layout's makeImage() method.
     */
    protected open fun capture() {

        val file = File(context.cacheDir, TEMPORARY_IMAGE_NAME)

        file.delete()
        file.createNewFile()

        // the system camera never writes a DNG, so make sure a stale one isn't picked up
        File(context.cacheDir, TEMPORARY_RAW_NAME).delete()

        val uri =
            GenericFileProvider.getUriForFile(context, GenericFileProvider.AUTHORITY, file)

        val takePictureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)

        // Ensure that there's a camera activity to handle the intent
        if (takePictureIntent.resolveActivity(context.packageManager) != null) {
            takePictureIntent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
            // Required on Android 7.0+ so the camera app can write to the FileProvider URI.
            // Without this the camera silently fails to save and returns RESULT_OK with an empty file.
            takePictureIntent.clipData = ClipData.newRawUri("", uri)
            takePictureIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            (context as Activity).startActivityForResult(
                takePictureIntent,
                PICTURE_REQUEST_CODE
            )
        } else {
            launchCameraX()
        }
    }

    protected open fun launchCameraX(mode: String = CameraActivity.MODE_PHOTO) {
        controller.getCameraXFacade().unbind()
        File(context.cacheDir, TEMPORARY_RAW_NAME).delete()
        isCameraActive = false
        val intent = Intent(context, CameraActivity::class.java)
        //set current trait id to set crop region
        intent.putExtra(CameraActivity.EXTRA_TRAIT_ID, currentTrait.id.toInt())
        intent.putExtra(CameraActivity.EXTRA_STUDY_ID, (activity as CollectActivity).studyId)
        intent.putExtra(CameraActivity.EXTRA_OBS_UNIT, currentRange.uniqueId)
        if (mode.isNotEmpty()) intent.putExtra(CameraActivity.EXTRA_MODE, mode)
        // mark that CameraActivity was launched from PhotoTrait so it can behave accordingly
        intent.putExtra(CameraActivity.EXTRA_LAUNCHED_FOR_PHOTO_TRAIT, true)
        activity?.startActivityForResult(intent, PICTURE_REQUEST_CODE)
    }

    override fun onRefresh() {
        super.onRefresh()
        startOrRefreshCamera()
    }

    override fun refreshLock() {
        super.refreshLock()
        (context as CollectActivity).traitLockData()
        try {
            onRefresh()
        } catch (e: java.lang.Exception) {
            e.printStackTrace()
        }
    }
}
