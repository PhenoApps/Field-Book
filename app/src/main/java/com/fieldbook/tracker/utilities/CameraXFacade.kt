package com.fieldbook.tracker.utilities

import android.content.Context
import android.graphics.Canvas
import android.graphics.ImageFormat
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.ColorFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size
import android.util.TypedValue
import android.view.Surface
import android.view.View
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ExtendableBuilder
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.MeteringPoint
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.fieldbook.tracker.R
import com.fieldbook.tracker.activities.ThemedActivity
import com.fieldbook.tracker.preferences.GeneralKeys
import com.fieldbook.tracker.utilities.camera.CameraCapabilities
import com.fieldbook.tracker.utilities.camera.CameraControlSettings
import com.fieldbook.tracker.utilities.camera.CameraZoomController
import com.fieldbook.tracker.utilities.camera.ExposureMode
import com.fieldbook.tracker.utilities.camera.LockedCameraValues
import com.fieldbook.tracker.utilities.camera.LockedCameraValuesStore
import com.fieldbook.tracker.utilities.camera.ThreeAStateMonitor
import com.fieldbook.tracker.utilities.camera.applyExposure
import com.fieldbook.tracker.utilities.camera.applyWhiteBalance
import com.fieldbook.tracker.views.CropImageView
import dagger.hilt.android.qualifiers.ActivityContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject

@OptIn(ExperimentalCamera2Interop::class)
class CameraXFacade @Inject constructor(@param:ActivityContext private val context: Context) {

    companion object {
        val TAG: String = CameraXFacade::class.java.simpleName
    }

    val cameraXInstance by lazy {
        ProcessCameraProvider.getInstance(context)
    }

    val frontSelector by lazy {

        CameraSelector.Builder()
            .requireLensFacing(CameraSelector.LENS_FACING_BACK)
            .build()

    }

    // track current lens facing and allow toggling between back and front selectors
    private var isBackFacing = true

    val currentSelector: CameraSelector
        get() = if (isBackFacing) frontSelector else CameraSelector.DEFAULT_FRONT_CAMERA

    val executor: ExecutorService? by lazy {
        Executors.newSingleThreadExecutor()
    }

    fun await(context: Context, onBindReady: () -> Unit) {
        cameraXInstance.get().unbind()
        cameraXInstance.addListener({
            onBindReady()
        }, ContextCompat.getMainExecutor(context))
    }

    // Use cases from the most recent bind, kept so target rotation can be updated without
    // rebinding (a rebind would drop an in-flight recording).
    private var boundImageCapture: ImageCapture? = null
    private var boundPreview: Preview? = null
    private var boundAnalysis: ImageAnalysis? = null
    private var boundVideoCapture: VideoCapture<Recorder>? = null

    /** Applies the trait's zoom stop to the bound camera; released on every [unbind]. */
    val zoom by lazy { CameraZoomController(context as LifecycleOwner) }

    fun unbind() {
        monitor?.cancel()
        monitor = null
        zoom.release()
        cameraXInstance.get().unbindAll()
        boundImageCapture = null
        boundPreview = null
        boundAnalysis = null
        boundVideoCapture = null
        unregisterDisplayListener()
    }

    private val displayManager by lazy {
        context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    }

    /**
     * A 180 degree rotation changes the display rotation without changing the Configuration, so
     * no configuration callback fires. Without this listener the use cases keep a stale target
     * rotation and images are saved upside down.
     */
    private var displayListener: DisplayManager.DisplayListener? = null

    // the system holds the listener, and through it the activity, and closing the activity
    // doesn't call unbind
    private val displayListenerCleanup = object : DefaultLifecycleObserver {
        override fun onDestroy(owner: LifecycleOwner) = unregisterDisplayListener()
    }

    private fun registerDisplayListener() {

        if (displayListener != null) return

        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) {
                val boundDisplayId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    context.display?.displayId
                } else {
                    @Suppress("DEPRECATION")
                    (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.displayId
                }
                if (displayId == boundDisplayId) {
                    updateTargetRotation()
                }
            }
        }

        try {
            displayManager.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
            displayListener = listener
            (context as? LifecycleOwner)?.lifecycle?.addObserver(displayListenerCleanup)
        } catch (e: Exception) {
            Log.w(TAG, "Could not register display listener", e)
        }
    }

    private fun unregisterDisplayListener() {
        displayListener?.let {
            try {
                displayManager.unregisterDisplayListener(it)
            } catch (e: Exception) {
                Log.w(TAG, "Could not unregister display listener", e)
            }
        }
        displayListener = null
    }

    /**
     * The display rotation the camera use cases should target. This used to be ROTATION_0 by
     * accident: [ProcessCameraProvider.bindToLifecycle] defaults to the display rotation at bind
     * time, and every camera surface lived in a portrait-locked activity. Above sw600dp that
     * lock is ignored, and a wrong target rotation changes both the EXIF orientation of saved
     * images and which edge of the frame the normalized crop rect lands on.
     */
    private fun currentRotation(): Int = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        }
    } catch (e: Exception) {
        Log.w(TAG, "Could not read display rotation, defaulting to ROTATION_0", e)
        Surface.ROTATION_0
    }

    /**
     * Re-applies the current display rotation to the bound use cases. Does not rebind, so an
     * in-flight recording is unaffected. Call from onConfigurationChanged on any activity
     * hosting a camera surface.
     */
    fun updateTargetRotation() {
        val rotation = currentRotation()
        boundImageCapture?.targetRotation = rotation
        boundPreview?.targetRotation = rotation
        boundAnalysis?.targetRotation = rotation
        boundVideoCapture?.targetRotation = rotation
        cropDrawableHost?.invalidate()
    }

    /** Size of the frames the preview shows, as displayed, or null while nothing is bound. */
    private fun previewFrameSize(): Size? {
        val info = boundPreview?.resolutionInfo ?: return null
        val size = info.resolution
        return if (info.rotationDegrees % 180 == 0) size else Size(size.height, size.width)
    }

    // tracks AE/AWB convergence for the currently bound session
    private var monitor: ThreeAStateMonitor? = null

    // the camera control settings used by the last bind
    private var activeControls: CameraControlSettings = CameraControlSettings.DEFAULT

    /** True when the last bind captures RAW (DNG) alongside JPEG. */
    var isRawCaptureActive = false
        private set

    /** True when the last bind requested RAW but had to fall back to JPEG only. */
    var rawCaptureFellBack = false
        private set

    /** Invoked on the main thread once AE and/or AWB locks have been engaged. */
    var onLocksApplied: ((ae: Boolean, awb: Boolean) -> Unit)? = null

    private fun capabilitiesFor(selector: CameraSelector): CameraCapabilities = try {
        CameraCapabilities.from(cameraXInstance.get().getCameraInfo(selector))
    } catch (e: Exception) {
        Log.w(TAG, "Unable to read capabilities for selector", e)
        CameraCapabilities.NONE
    }

    /**
     * Applies manual ISO and shutter speed as static options, so they cover both the repeating
     * preview requests and still-capture requests.
     */
    private fun <T> applyManualExposure(
        builder: ExtendableBuilder<T>,
        controls: CameraControlSettings,
        capabilities: CameraCapabilities
    ) {

        if (controls.exposureMode != ExposureMode.MANUAL || !capabilities.manualSensor) return

        val exposure = capabilities.clampExposure(controls.exposureTimeNs)

        val extender = Camera2Interop.Extender(builder)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, capabilities.clampIso(controls.iso))
            .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposure)

        // long exposures need a frame duration at least as long as the exposure
        if (exposure > 33_333_333L) {
            extender.setCaptureRequestOption(CaptureRequest.SENSOR_FRAME_DURATION, exposure)
        }
    }

    private fun <T> attachMonitor(builder: ExtendableBuilder<T>) {
        monitor?.cancel()
        monitor = ThreeAStateMonitor().also {
            Camera2Interop.Extender(builder).setSessionCaptureCallback(it)
        }
    }

    /**
     * Locks exposure and/or white balance as requested by [controls].
     *
     * Values remembered for this trait and camera (see [LockedCameraValuesStore]) are restored
     * directly as manual values when the device supports it, so a lock survives the camera being
     * rebound. Anything not restored is metered: once AE/AWB converge the lock is engaged, and the
     * values the camera locked to are remembered for the next bind.
     *
     * [onLocked] runs on the main thread once the locks are in place.
     */
    fun applyLocks(
        camera: Camera,
        controls: CameraControlSettings = activeControls,
        onLocked: (() -> Unit)? = null
    ) {

        val capabilities = CameraCapabilities.from(camera.cameraInfo)

        val wantAe = controls.exposureMode == ExposureMode.LOCKED && capabilities.aeLockAvailable
        val wantAwb = controls.awbLock && capabilities.awbLockAvailable

        val control = Camera2CameraControl.from(camera.cameraControl)

        // drop any lock sequence still waiting from an earlier bind or re-meter
        monitor?.cancel()

        val traitKey = controls.lockKey
        val cameraId = capabilities.cameraId

        val stored = if (traitKey != null && cameraId != null) {
            LockedCameraValuesStore.get(traitKey, cameraId)
        } else null

        // exact values can only be set back with auto-exposure / auto-white-balance turned off
        val restoredExposure = stored?.exposure?.takeIf { wantAe && capabilities.manualSensor }
        val restoredWhiteBalance = stored?.whiteBalance?.takeIf { wantAwb && capabilities.manualPostProcessing }

        fun restoredOptions() = CaptureRequestOptions.Builder().apply {
            restoredExposure?.let { applyExposure(it, capabilities) }
            restoredWhiteBalance?.let { applyWhiteBalance(it) }
        }

        // setCaptureRequestOptions replaces the previous options, so this also clears any old lock
        control.setCaptureRequestOptions(restoredOptions().build())

        val meterAe = wantAe && restoredExposure == null
        val meterAwb = wantAwb && restoredWhiteBalance == null

        if (!meterAe && !meterAwb) {
            if (wantAe || wantAwb) {
                Log.d(TAG, "Restored camera locks: ae=$wantAe awb=$wantAwb")
                notifyLocked(wantAe, wantAwb, onLocked)
            }
            return
        }

        val stateMonitor = monitor ?: return

        stateMonitor.awaitConverged(meterAe, meterAwb) {

            // the camera was rebound while waiting, possibly for video, so this lock is out of date
            if (monitor !== stateMonitor) return@awaitConverged

            val options = restoredOptions().apply {
                if (meterAe) setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
                if (meterAwb) setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
            }.build()

            control.setCaptureRequestOptions(options)

            Log.d(TAG, "Applied camera locks: ae=$wantAe awb=$wantAwb")

            notifyLocked(wantAe, wantAwb, onLocked)

            // remember what the camera locked to so the next bind can restore it
            if (traitKey != null && cameraId != null) {
                stateMonitor.awaitLockedFrame(meterAe, meterAwb) { result ->
                    result?.let {
                        val values = LockedCameraValues.from(it, meterAe, meterAwb)
                        LockedCameraValuesStore.merge(traitKey, cameraId, values)
                        Log.d(TAG, "Remembered locked values for trait $traitKey camera $cameraId: $values")
                    }
                }
            }
        }
    }

    private fun notifyLocked(ae: Boolean, awb: Boolean, onLocked: (() -> Unit)?) {
        onLocksApplied?.invoke(ae, awb)
        onLocked?.invoke()
    }

    /**
     * Forgets the remembered values, re-meters exposure and white balance (at [point] if given),
     * then locks and remembers the new values.
     */
    fun remeterAndLock(
        camera: Camera,
        point: MeteringPoint?,
        controls: CameraControlSettings = activeControls,
        onLocked: (() -> Unit)? = null
    ) {

        monitor?.cancel()

        val cameraId = CameraCapabilities.from(camera.cameraInfo).cameraId

        val traitKey = controls.lockKey

        if (traitKey != null && cameraId != null) {
            LockedCameraValuesStore.clear(traitKey, cameraId)
        }

        // release the locks (and any restored manual values) so the camera adjusts again
        Camera2CameraControl.from(camera.cameraControl)
            .setCaptureRequestOptions(CaptureRequestOptions.Builder().build())

        if (point == null) {
            applyLocks(camera, controls, onLocked)
            return
        }

        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
        ).disableAutoCancel().build()

        val session = monitor

        camera.cameraControl.startFocusAndMetering(action).addListener({
            // skip if the camera was rebound meanwhile, the new session has its own settings
            if (monitor === session) applyLocks(camera, controls, onLocked)
        }, ContextCompat.getMainExecutor(context))
    }

    /** Toggle between back and front camera selectors. */
    fun toggleCameraSelector() {
        isBackFacing = !isBackFacing
    }

    fun bindIdentity(
        onBind: (Camera, List<Size>) -> Unit,
        onFail: () -> Unit
    ) {

        unbind()

        try {

            val camera = cameraXInstance.get().bindToLifecycle(
                context as LifecycleOwner,
                frontSelector,
            )

            val info = Camera2CameraInfo.from(camera.cameraInfo)

            val configs =
                info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)

            val allSizes = (configs?.getOutputSizes(ImageFormat.JPEG) ?: arrayOf()).toList()

            //get all sizes that are 4:3 aspect ratio
            val aspectRatioSizes = allSizes.filter {
                it.width.toFloat() / it.height.toFloat() == 4f / 3f
            }

            onBind(camera, aspectRatioSizes)

        } catch (e: Exception) {

            e.printStackTrace()

            onFail()

        }
    }

    private fun buildResolutionSelector(targetResolution: Size): ResolutionSelector {

        val resolutionStrategy = ResolutionStrategy(targetResolution, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER)

        val aspectRatioStrategy = AspectRatioStrategy(
            AspectRatio.RATIO_4_3,
            AspectRatioStrategy.FALLBACK_RULE_NONE
        )

        return ResolutionSelector.Builder()
            .setResolutionStrategy(resolutionStrategy)
            .setAspectRatioStrategy(aspectRatioStrategy)
            .build()
    }

    /**
     * Pins a RAW + JPEG ImageCapture to the full-sensor [rawSize] (see [CameraCapabilities.rawSize]).
     * CameraX sizes the RAW stream like the JPEG stream, and a smaller RAW buffer crashes DngCreator.
     */
    private fun buildRawResolutionSelector(rawSize: Size): ResolutionSelector =
        ResolutionSelector.Builder()
            .setResolutionFilter { sizes, _ -> sizes.filter { it == rawSize } }
            .build()

    /**
     * Configures [builder] for RAW + JPEG output at the full sensor size, or applies the user's
     * [targetResolution] for JPEG only.
     */
    private fun configureCaptureOutput(
        builder: ImageCapture.Builder,
        raw: Boolean,
        capabilities: CameraCapabilities,
        targetResolution: Size?
    ) {

        val rawSize = capabilities.rawSize

        if (raw && rawSize != null) {
            builder.setResolutionSelector(buildRawResolutionSelector(rawSize))
            builder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
        } else if (targetResolution != null) {
            builder.setResolutionSelector(buildResolutionSelector(targetResolution))
        }
    }

    /**
     * Binds with RAW + JPEG output when requested and supported, falling back to JPEG only
     * if the device rejects the stream combination.
     */
    private fun bindWithRawFallback(
        controls: CameraControlSettings,
        capabilities: CameraCapabilities,
        bindOnce: (raw: Boolean) -> Pair<Camera, ImageCapture>
    ): Pair<Camera, ImageCapture> {

        activeControls = controls

        val wantRaw = controls.saveRaw && capabilities.raw

        // only report a fallback when a RAW-capable camera rejected the stream combination
        rawCaptureFellBack = false

        val result = try {

            bindOnce(wantRaw).also { isRawCaptureActive = wantRaw }

        } catch (e: IllegalArgumentException) {

            if (!wantRaw) throw e

            Log.w(TAG, "RAW + JPEG capture unsupported in this configuration, falling back to JPEG", e)

            unbind()

            rawCaptureFellBack = true

            bindOnce(false).also { isRawCaptureActive = false }
        }

        applyLocks(result.first, controls)

        return result
    }

    fun bindFrontCapture(
        targetResolution: Size?,
        controls: CameraControlSettings = CameraControlSettings.DEFAULT,
        onBind: (Camera, ExecutorService?, ImageCapture) -> Unit,
    ) {

        unbind()

        try {

            val capabilities = capabilitiesFor(currentSelector)

            val (camera, imageCapture) = bindWithRawFallback(controls, capabilities) { raw ->

                val builder = ImageCapture.Builder()

                configureCaptureOutput(builder, raw, capabilities, targetResolution)

                applyManualExposure(builder, controls, capabilities)

                attachMonitor(builder)

                builder.setTargetRotation(currentRotation())

                val imageCapture = builder.build()

                val camera = cameraXInstance.get().bindToLifecycle(
                    context as LifecycleOwner,
                    currentSelector,
                    imageCapture
                )

                boundImageCapture = imageCapture
                registerDisplayListener()

                camera to imageCapture
            }

            Log.d(TAG, "Camera lifecycle bound: ${camera.cameraInfo}")

            onBind.invoke(camera, executor, imageCapture)

        } catch (_: IllegalArgumentException) {

        }
    }

    // previously used an OverlayEffect; replaced with a Drawable that is added to PreviewView.overlay
    private var cropDrawable: CropOverlayDrawable? = null

    // the view and coordinates the current overlay was built for, used to skip redundant updates
    private var cropDrawableHost: PreviewView? = null
    private var cropDrawableCoordinates: String? = null

    private val cropLayoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        cropDrawable?.setBounds(0, 0, v.width, v.height)
        v.invalidate()
    }

    fun updateCropRegion(
        previewView: PreviewView?,
        traitId: String?,
        showCropRegion: Boolean = true
    ) {
        if (previewView == null) return

        // parse crop from prefs
        val cropCoordinates = (context as? ThemedActivity)?.prefs?.getString(
            GeneralKeys.getCropCoordinatesKey(traitId?.toIntOrNull() ?: -1), ""
        )

        val rect = if (showCropRegion && !cropCoordinates.isNullOrEmpty() && cropCoordinates != CropImageView.DEFAULT_CROP_COORDINATES) {
            CropImageView.parseRectCoordinates(cropCoordinates)
        } else null

        val desiredCoordinates = if (rect != null) cropCoordinates else null

        // nothing changed (e.g. navigating between entries of the same trait), keep the current overlay to avoid flicker
        if (previewView === cropDrawableHost && desiredCoordinates == cropDrawableCoordinates) return

        // remove previous drawable overlay if present
        val oldDrawable = cropDrawable
        val oldHost = cropDrawableHost
        try {
            oldHost?.removeOnLayoutChangeListener(cropLayoutListener)
            if (oldHost != null && oldDrawable != null && oldHost !== previewView) {
                oldHost.overlay.remove(oldDrawable)
                oldHost.invalidate()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error removing previous crop drawable: ${e.message}")
        }

        cropDrawable = null
        cropDrawableHost = previewView
        cropDrawableCoordinates = desiredCoordinates

        // If crop coordinates are valid, add a drawable to the PreviewView overlay that dims outside the crop rect
        if (rect != null) {
            val typedValue = TypedValue()
            context.theme?.resolveAttribute(
                R.attr.fb_inverse_crop_region_color,
                typedValue,
                true
            )
            val color = typedValue.data

            val drawable = CropOverlayDrawable(previewView, rect, color, ::previewFrameSize)
            cropDrawable = drawable

            // swap old and new drawables in the same frame so the overlay never disappears
            val attach = {
                try {
                    if (oldHost === previewView) oldDrawable?.let { previewView.overlay.remove(it) }
                    if (cropDrawable === drawable) {
                        drawable.setBounds(0, 0, previewView.width, previewView.height)
                        previewView.overlay.add(drawable)
                    }
                    previewView.invalidate()
                } catch (e: Exception) {
                    Log.w(TAG, "Error adding crop drawable: ${e.message}")
                }
            }

            // Add overlay after layout if width/height are not yet known
            if (previewView.width > 0 && previewView.height > 0) attach() else previewView.post { attach() }

            // listen for layout changes to update bounds
            previewView.addOnLayoutChangeListener(cropLayoutListener)
        } else {
            try {
                if (oldHost === previewView) oldDrawable?.let { previewView.overlay.remove(it) }
            } catch (e: Exception) {
                Log.w(TAG, "Error removing previous crop drawable: ${e.message}")
            }
            previewView.invalidate()
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun bindPreview(
        previewView: PreviewView?,
        targetResolution: Size?,
        traitId: String? = null,
        analysis: ImageAnalysis?,
        showCropRegion: Boolean,
        controls: CameraControlSettings = CameraControlSettings.DEFAULT,
        onBind: (Camera, ExecutorService?, ImageCapture) -> Unit
    ) {

        unbind()

        updateCropRegion(previewView, traitId, showCropRegion)

        val capabilities = capabilitiesFor(currentSelector)

        try {
            val (camera, imageCapture) = bindWithRawFallback(controls, capabilities) { raw ->

                val builder = ImageCapture.Builder()
                val prevBuilder = Preview.Builder()

                if (targetResolution != null) {
                    prevBuilder.setResolutionSelector(buildResolutionSelector(targetResolution))
                }

                configureCaptureOutput(builder, raw, capabilities, targetResolution)

                applyManualExposure(builder, controls, capabilities)
                applyManualExposure(prevBuilder, controls, capabilities)

                attachMonitor(prevBuilder)

                val rotation = currentRotation()
                builder.setTargetRotation(rotation)
                prevBuilder.setTargetRotation(rotation)
                analysis?.targetRotation = rotation

                val imageCapture = builder.build()

                val p = prevBuilder.build()

                p.surfaceProvider = previewView?.surfaceProvider

                val useCaseGroupBuilder = UseCaseGroup.Builder()

                useCaseGroupBuilder.addUseCase(p)

                useCaseGroupBuilder.addUseCase(imageCapture)

                analysis?.let { a -> useCaseGroupBuilder.addUseCase(a) }

                val camera = cameraXInstance.get().bindToLifecycle(
                    context as LifecycleOwner,
                    currentSelector,
                    useCaseGroupBuilder.build()
                )

                boundImageCapture = imageCapture
                boundPreview = p
                boundAnalysis = analysis
                registerDisplayListener()
                cropDrawableHost?.invalidate()

                camera to imageCapture
            }

            Log.d(TAG, "Camera lifecycle bound: ${camera.cameraInfo}")

            onBind.invoke(camera, executor, imageCapture)
        } catch (e: Exception) {
            Log.e(TAG, "bindPreview: failed to bind camera lifecycle", e)
            throw e
        }
    }

    @OptIn(ExperimentalGetImage::class)
    fun bindPreviewForVideo(
        previewView: PreviewView?,
        targetResolution: Size?,
        traitId: String? = null,
        analysis: ImageAnalysis? = null,
        showCropRegion: Boolean = false,
        onBind: (Camera, ExecutorService?, VideoCapture<Recorder>) -> Unit
    ) {

        unbind()

        val prevBuilder = Preview.Builder()

        if (targetResolution != null) {

            val resolutionStrategy = ResolutionStrategy(targetResolution, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER)

            val aspectRatioStrategy = AspectRatioStrategy(
                AspectRatio.RATIO_4_3,
                AspectRatioStrategy.FALLBACK_RULE_NONE
            )

            val resolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(resolutionStrategy)
                .setAspectRatioStrategy(aspectRatioStrategy)
                .build()

            prevBuilder.setResolutionSelector(resolutionSelector)
        }

        val rotation = currentRotation()
        prevBuilder.setTargetRotation(rotation)
        analysis?.targetRotation = rotation

        val p = prevBuilder.build()

        p.surfaceProvider = previewView?.surfaceProvider

        updateCropRegion(previewView, traitId, showCropRegion)

        // create Recorder and VideoCapture use case
        val exec = executor ?: Executors.newSingleThreadExecutor()
        val recorder = Recorder.Builder().setExecutor(exec)
            .setAspectRatio(AspectRatio.RATIO_4_3)
            .build()
        // Builder rather than withOutput(): the latter has no target rotation hook, without
        // which a recording is saved with the wrong rotation
        val videoCapture = VideoCapture.Builder(recorder)
            .setTargetRotation(rotation)
            .build()

        val useCaseGroupBuilder = UseCaseGroup.Builder()
        useCaseGroupBuilder.addUseCase(p)
        useCaseGroupBuilder.addUseCase(videoCapture)
        analysis?.let { a -> useCaseGroupBuilder.addUseCase(a) }

        val useCaseGroup = useCaseGroupBuilder.build()

        try {
            val camera = cameraXInstance.get().bindToLifecycle(
                context as LifecycleOwner,
                currentSelector,
                useCaseGroup
            )

            boundPreview = p
            boundAnalysis = analysis
            boundVideoCapture = videoCapture
            registerDisplayListener()
            cropDrawableHost?.invalidate()

            Log.d(TAG, "Camera lifecycle bound for video: ${camera.cameraInfo}")

            // CameraX keeps capture options after unbinding, so clear any exposure or white balance
            // lock left by a photo trait
            activeControls = CameraControlSettings.DEFAULT
            applyLocks(camera)

            onBind.invoke(camera, executor, videoCapture)
        } catch (e: Exception) {
            Log.e(TAG, "bindPreviewForVideo: failed to bind camera lifecycle", e)
            throw e
        }
    }

    // Drawable that dims the area outside of a normalized crop rect (values 0..1).
    // The rect is relative to the camera frame, which the preview view scales and centers.
    private class CropOverlayDrawable(
        private val previewView: PreviewView,
        private val normalizedRect: RectF,
        private val dimColor: Int,
        private val frameSize: () -> Size?
    ) : Drawable() {

        private val paint = Paint().apply {
            style = Paint.Style.FILL
            isAntiAlias = true
        }

        override fun draw(canvas: Canvas) {
            try {
                // full canvas dims
                val w = previewView.width.toFloat()
                val h = previewView.height.toFloat()

                if (w <= 0f || h <= 0f) return

                // the frame's size in the view, it has bars around it when fit and is cut off when filling
                val frame = frameSize()?.takeIf { it.width > 0 && it.height > 0 }
                val scale = frame?.let {
                    val scaleX = w / it.width
                    val scaleY = h / it.height
                    when (previewView.scaleType) {
                        PreviewView.ScaleType.FIT_START,
                        PreviewView.ScaleType.FIT_CENTER,
                        PreviewView.ScaleType.FIT_END -> minOf(scaleX, scaleY)
                        else -> maxOf(scaleX, scaleY)
                    }
                }
                val frameWidth = if (frame != null && scale != null) frame.width * scale else w
                val frameHeight = if (frame != null && scale != null) frame.height * scale else h
                val frameLeft = (w - frameWidth) / 2
                val frameTop = (h - frameHeight) / 2

                // visible part of the frame, the bars around it aren't dimmed
                val visibleLeft = frameLeft.coerceAtLeast(0f)
                val visibleTop = frameTop.coerceAtLeast(0f)
                val visibleRight = (frameLeft + frameWidth).coerceAtMost(w)
                val visibleBottom = (frameTop + frameHeight).coerceAtMost(h)

                // compute crop rect in view coordinates
                val left = frameLeft + normalizedRect.left * frameWidth
                val top = frameTop + normalizedRect.top * frameHeight
                val right = frameLeft + normalizedRect.right * frameWidth
                val bottom = frameTop + normalizedRect.bottom * frameHeight

                // add a small padding to the crop rect visually
                val pad = 8f
                val topAdj = (top - pad).coerceIn(visibleTop, visibleBottom)
                val bottomAdj = (bottom + pad).coerceIn(visibleTop, visibleBottom)
                val leftAdj = (left - pad).coerceIn(visibleLeft, visibleRight)
                val rightAdj = (right + pad).coerceIn(visibleLeft, visibleRight)

                // draw four rectangles around the crop area (top, left, right, bottom)
                paint.color = dimColor
                // top
                canvas.drawRect(visibleLeft, visibleTop, visibleRight, topAdj, paint)
                // left
                canvas.drawRect(visibleLeft, topAdj, leftAdj, bottomAdj, paint)
                // right
                canvas.drawRect(rightAdj, topAdj, visibleRight, bottomAdj, paint)
                // bottom
                canvas.drawRect(visibleLeft, bottomAdj, visibleRight, visibleBottom, paint)

            } catch (e: Exception) {
                // swallow layout/draw errors
                Log.w(TAG, "CropOverlayDrawable draw error: ${e.message}")
            }
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Suppress("DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}