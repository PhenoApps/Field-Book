package com.fieldbook.tracker.dialogs

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.DialogInterface
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.core.content.edit
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.fieldbook.tracker.R
import com.fieldbook.tracker.activities.CollectActivity
import com.fieldbook.tracker.activities.ZplEditorActivity
import com.fieldbook.tracker.adapters.TraitFormatAdapter
import com.fieldbook.tracker.database.DataHelper
import com.fieldbook.tracker.database.repository.TraitRepository
import com.fieldbook.tracker.objects.TraitObject
import com.fieldbook.tracker.preferences.GeneralKeys
import com.fieldbook.tracker.preferences.PreferenceKeys
import com.fieldbook.tracker.traits.formats.Formats
import com.fieldbook.tracker.traits.formats.TraitFormatParametersAdapter
import com.fieldbook.tracker.traits.formats.ValidationResult
import com.fieldbook.tracker.traits.formats.parameters.BaseFormatParameter
import com.fieldbook.tracker.traits.formats.parameters.CanopySensitivityParameter
import com.fieldbook.tracker.traits.formats.parameters.CaptureVideoParameter
import com.fieldbook.tracker.traits.formats.parameters.DefaultToggleParameter
import com.fieldbook.tracker.traits.formats.parameters.Parameters
import com.fieldbook.tracker.traits.formats.parameters.DisplayValueParameter
import com.fieldbook.tracker.traits.formats.parameters.PrintTemplateParameter
import com.fieldbook.tracker.traits.formats.parameters.ResourceFileParameter
import com.fieldbook.tracker.traits.formats.ui.ParameterScrollView
import com.fieldbook.tracker.utilities.SoundHelperImpl
import com.fieldbook.tracker.utilities.VibrateUtil
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.phenoapps.utils.SoftKeyboardUtil
import javax.inject.Inject

@AndroidEntryPoint
class NewTraitDialog :
    DialogFragment(),
    TraitFormatAdapter.FormatSelectionListener,
    TraitFormatParametersAdapter.TraitFormatAdapterController {

    interface TraitDialogDismissListener {
        fun onNewTraitDialogDismiss() = Unit
    }

    interface TraitDialogFormatListener {
        fun onFormatSelected(format: Formats) = Unit
    }

    interface TraitObjectUpdateListener {
        fun onTraitObjectUpdated(traitObject: TraitObject) = Unit
    }

    @Inject
    lateinit var soundHelperImpl: SoundHelperImpl

    @Inject
    lateinit var vibrator: VibrateUtil

    @Inject
    lateinit var prefs: SharedPreferences

    @Inject
    lateinit var database: DataHelper

    @Inject
    lateinit var traitRepo: TraitRepository

    private val canopyTestCaptureLauncher = registerForActivityResult(TakePicture()) { success ->
        if (success) {
            parametersSv.findHolder<CanopySensitivityParameter.ViewHolder>()?.onTestCaptureResult()
        }
    }

    private val zplEditorLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data ?: return@registerForActivityResult
            val templateId = data.getStringExtra(ZplEditorActivity.RESULT_TEMPLATE_ID)
            if (!templateId.isNullOrBlank()) {
                parametersSv.findHolder<PrintTemplateParameter.PrintTemplateViewHolder>()
                    ?.updateTemplate(templateId)
            }
        }
    }

    // flag to just return selectable format
    var isSelectingFormat: Boolean = false

    // flag for editing existing brapi variable being imported
    var isBrapiTraitImport: Boolean = false

    // UI elements of new trait dialog
    private lateinit var traitFormatsRv: RecyclerView
    private lateinit var parametersSv: ParameterScrollView
    private lateinit var variableEditableErrorTv: TextView

    private var negativeBtn: Button? = null
    private var positiveBtn: Button? = null
    private var neutralBtn: Button? = null

    // holds the trait objects sent from trait editor activity
    private var initialTraitObject: TraitObject? = null

    // when editing this tracks the original object, to see if values changed when discarding
    private var originalInitialTraitObject: TraitObject? = null

    // tracks whether onStart has already built the dialog's initial screen, see onStart
    private var isDialogPopulated = false

    // private var createVisible: Boolean

    private var onTraitSaved: (() -> Unit)? = null

    fun setOnTraitSavedListener(listener: () -> Unit) {
        onTraitSaved = listener
    }

    fun setTraitObject(traitObject: TraitObject?) {

        initialTraitObject = traitObject?.clone()
        originalInitialTraitObject = traitObject?.clone()

    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // the trait being edited, flags and save callback are not saved,
        // so a recreated dialog can't continue; close it instead
        if (savedInstanceState != null) {
            showsDialog = false
            dismissAllowingStateLoss()
        }
    }

    override fun onStart() {
        super.onStart()

        // closed in onCreate after being recreated, nothing to build
        if (!showsDialog) return

        positiveBtn = (dialog as AlertDialog?)?.getButton(AlertDialog.BUTTON_POSITIVE)
        negativeBtn = (dialog as AlertDialog?)?.getButton(AlertDialog.BUTTON_NEGATIVE)
        neutralBtn = (dialog as AlertDialog?)?.getButton(AlertDialog.BUTTON_NEUTRAL)

        /**
         * EditText's inside a dialog fragment need certain window flags to be cleared
         * for the software keyboard to show.
         */
        dialog?.window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        dialog?.window?.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)

        // following stretches dialog a bit for more pixel real estate
        val params = dialog?.window?.attributes
        params?.width = LinearLayout.LayoutParams.MATCH_PARENT
        params?.height = LinearLayout.LayoutParams.WRAP_CONTENT
        dialog?.window?.attributes = params

        /**
         * The dialog view survives onStop/onStart (returning from the test capture camera, for
         * example), so the initial screen is only built once per dialog creation. Rebuilding it
         * would send the user back to the format selector and discard the parameter views.
         */
        context?.let {
            if (!isDialogPopulated) {
                isDialogPopulated = true
                show()
            }
        }
    }

    private fun showFormatLayouts(formats: List<Formats>, showBack: Boolean = false) {

        positiveBtn?.visibility = View.INVISIBLE
        negativeBtn?.visibility = View.INVISIBLE

        dialog?.setTitle(context?.getString(R.string.trait_creator_title_layout))

        traitFormatsRv.visibility = View.VISIBLE
        parametersSv.visibility = View.GONE

        if (showBack) {

            neutralBtn?.setText(R.string.dialog_back)
            neutralBtn?.setOnClickListener {
                isShowingSubFormat = false
                traitFormatsRv.adapter = null
                showFormatLayouts(topLevelFormats)
            }

        } else {

            neutralBtn?.setText(R.string.dialog_cancel)
            neutralBtn?.setOnClickListener {
                dismiss()
            }
        }

        positiveBtn?.setText(R.string.next)
        positiveBtn?.setOnClickListener {
            showFormatParameters()
            if (context?.let { getSelectedFormat() } == null) {
                Toast.makeText(
                    context,
                    R.string.dialog_new_trait_error_must_select_a_layout,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        if (traitFormatsRv.adapter == null) {

            setupTraitFormatsRv(formats)

        }
    }

    private fun showFormatParameters(format: Formats) {
        lifecycleScope.launch {

            positiveBtn?.visibility = View.VISIBLE
            negativeBtn?.visibility = View.VISIBLE

            traitFormatsRv.visibility = View.GONE
            parametersSv.visibility = View.VISIBLE

            // if editing a variable and observations exist, don't allow the format to change
            var observationsExist = false
            if (initialTraitObject != null) {
                initialTraitObject?.id?.let { traitDbId ->
                    observationsExist = traitRepo.getTraitObservations(traitDbId).isNotEmpty()
                    variableEditableErrorTv.visibility =
                        if (observationsExist) View.VISIBLE else View.GONE
                }
            }

            if (initialTraitObject == null || !observationsExist) {

                neutralBtn?.setText(R.string.dialog_back)
                neutralBtn?.setOnClickListener {
                    // close keyboard programmatically
                    SoftKeyboardUtil.closeKeyboard(context, traitFormatsRv, 1L)

                    (traitFormatsRv.adapter as? TraitFormatAdapter)?.selectedFormat = null

                    if (observationsExist) {
                        onCancel()
                    }

                    if (format in Formats.getCameraFormats()) {

                        isShowingSubFormat = true

                        showFormatLayouts(Formats.getCameraFormats(), showBack = true)

                    } else if (format in Formats.getHardwareFormats()) {

                        isShowingSubFormat = true

                        showFormatLayouts(Formats.getHardwareFormats(), showBack = true)

                    } else if (format in Formats.getCustomFormats()) {

                        isShowingSubFormat = true

                        showFormatLayouts(Formats.getCustomFormats(), showBack = true)

                    } else if (format in Formats.getExperimentalFormats()) {

                        isShowingSubFormat = true

                        showFormatLayouts(Formats.getExperimentalFormats(), showBack = true)

                    } else {

                        showFormatLayouts(topLevelFormats)

                    }
                }
            }

            negativeBtn?.setText(R.string.dialog_cancel)
            negativeBtn?.setOnClickListener {
                onCancel()
            }

            positiveBtn?.setText(R.string.dialog_save)
            positiveBtn?.setOnClickListener {
                onSave(format)
            }

            setupParametersLinearLayout(format)

            context?.let { ctx ->
                dialog?.setTitle(
                    ctx.getString(
                        R.string.trait_creator_parameters_title,
                        format.getName(ctx)
                    )
                )
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {

        val view = layoutInflater.inflate(R.layout.dialog_trait_creator, null)

        val builder = AlertDialog.Builder(
            requireActivity(),
            R.style.AppAlertDialog
        )

        builder.setTitle(R.string.trait_creator_title_layout)
            .setCancelable(true)
            .setView(view)

        builder.setPositiveButton(R.string.next) { _, _ -> }
        builder.setNegativeButton(R.string.dialog_cancel) { _, _ -> }
        builder.setNeutralButton(R.string.dialog_back) { _, _ -> }

        traitFormatsRv = view.findViewById(R.id.dialog_new_trait_formats_rv)
        parametersSv = view.findViewById(R.id.dialog_new_trait_parameters_psv)
        variableEditableErrorTv =
            view.findViewById(R.id.dialog_new_trait_variable_editable_error_tv)

        isDialogPopulated = false

        return builder.create()
    }

    private fun show() {
        topLevelFormats =
            if (prefs.getBoolean(PreferenceKeys.EXPERIMENTAL_TRAITS_CATEGORY, false)) {
                Formats.getMainFormats() + listOf(Formats.BASE_EXPERIMENTAL)
            } else {
                Formats.getMainFormats()
            }

        if (initialTraitObject == null) {
            showFormatLayouts(topLevelFormats)
        } else {
            val existingFormat = Formats.entries.firstOrNull {
                initialTraitObject?.format == it.getDatabaseName()
            }
            if (existingFormat == null) showFormatLayouts(topLevelFormats)
            else showFormatParameters(existingFormat)
        }
    }

    private fun getSelectedFormat(): Formats? =
        Formats.entries.find { it.getDatabaseName() == initialTraitObject?.format }
            ?: (traitFormatsRv.adapter as? TraitFormatAdapter)?.selectedFormat

    private fun setupParametersLinearLayout(format: Formats) {

        parametersSv.clear()

        val holders = mutableMapOf<Parameters, BaseFormatParameter.ViewHolder>()

        var captureVideo: CaptureVideoParameter? = null

        format.getTraitFormatDefinition().parameters.forEach { parameter ->

            val isBrapiTrait = initialTraitObject?.traitDataSource?.let {
                it.isNotEmpty() && it != "local"
            } == true

            // show the DisplayValueParameter only for brapi traits
            if (parameter is DisplayValueParameter && !isBrapiTrait) {
                return@forEach
            }

            if (parameter is ResourceFileParameter) {

                parameter.setActivity(requireActivity())

            }

            if (parameter is PrintTemplateParameter) {

                parameter.setActivity(requireActivity())
                parameter.setEditorLauncher { intent ->
                    zplEditorLauncher.launch(intent)
                }
            }

            if (parameter is CanopySensitivityParameter) {

                parameter.setActivity(requireActivity())

            }

            parameter.createViewHolder(parametersSv)?.let { holder ->

                holder.bind(parameter, initialTraitObject)

                parametersSv.addViewHolder(holder)

                (holder as? CanopySensitivityParameter.ViewHolder)?.setTestCaptureLauncher(
                    canopyTestCaptureLauncher
                )

                lockCanopySensitivityIfCollected(holder)

                holders[parameter.parameter] = holder

                if (parameter is CaptureVideoParameter) {

                    captureVideo = parameter

                    lockCaptureVideoIfCollected(holder)
                }
            }
        }

        captureVideo?.let { hideParametersInVideo(it, holders) }
    }

    /**
     * Photo or video can't be switched once the trait has observations, otherwise photos and
     * videos would be mixed under one trait.
     */
    private fun lockCaptureVideoIfCollected(holder: BaseFormatParameter.ViewHolder) {

        val toggle = (holder as? DefaultToggleParameter.ViewHolder)?.toggleButton ?: return

        val traitId = initialTraitObject?.id

        if (traitId.isNullOrEmpty()) return

        lifecycleScope.launch {

            if (traitRepo.getTraitObservations(traitId).isNotEmpty()) {

                toggle.isEnabled = false

            }
        }
    }

    /**
     * Hides the options the format says stop applying in video mode, following the toggle as the
     * user flips it.
     */
    private fun hideParametersInVideo(
        captureVideo: CaptureVideoParameter,
        holders: Map<Parameters, BaseFormatParameter.ViewHolder>
    ) {

        val toggle = (holders[Parameters.CAPTURE_VIDEO] as? DefaultToggleParameter.ViewHolder)
            ?.toggleButton ?: return

        val apply = { isVideo: Boolean ->
            captureVideo.hiddenInVideo.forEach { hidden ->
                holders[hidden]?.itemView?.visibility = if (isVideo) View.GONE else View.VISIBLE
            }
        }

        apply(toggle.isChecked)

        toggle.setOnCheckedChangeListener { _, isChecked -> apply(isChecked) }
    }


    /**
     * Sensitivity can't be edited once the trait has observations, since the threshold is applied
     * to stored captures as well as new ones.
     */
    private fun lockCanopySensitivityIfCollected(holder: BaseFormatParameter.ViewHolder) {

        val canopyHolder = holder as? CanopySensitivityParameter.ViewHolder ?: return

        val traitId = initialTraitObject?.id

        if (traitId.isNullOrEmpty()) return

        lifecycleScope.launch {

            if (traitRepo.getTraitObservations(traitId).isNotEmpty()) {

                canopyHolder.setLocked()

            }
        }
    }

    private fun setupTraitFormatsRv(formats: List<Formats>) {

        context?.let { ctx ->

            val formatsAdapter = TraitFormatAdapter(ctx, this)

            formatsAdapter.selectedFormat = null

            traitFormatsRv.adapter = formatsAdapter

            formatsAdapter.submitList(formats)
        }
    }

    private fun onSave(format: Formats) {
        lifecycleScope.launch {

            var pass = true

            if (validateParameters().result != true) pass = false

            if (pass && initialTraitObject == null) {

                if (validateFormat().result != true) {

                    pass = false

                } else {

                    val pos: Int = traitRepo.getMaxPosition() + 1

                    val t = createTraitObjectFromUi()

                    t.realPosition = pos

                    traitRepo.insertTrait(t)

                    onSaveFinish()
                }

            } else if (pass) {

                initialTraitObject?.let { traitObject ->

                    if (validateFormat().result != true && !isBrapiTraitImport) {

                        pass = false

                    } else {

                        context?.let {

                            val t = updateInitialTraitObjectFromUi(traitObject)

                            t.format = format.getDatabaseName()

                            if (isBrapiTraitImport) {

                                (activity as? TraitObjectUpdateListener)?.onTraitObjectUpdated(t)

                            } else {

                                updateDatabaseTrait(t)

                            }

                            onSaveFinish()
                        }
                    }
                }
            }

            if (!pass) {

                vibrator.vibrate()

                soundHelperImpl.playError()
            }
        }
    }

    private fun onSaveFinish() {

        if (!isSelectingFormat && !isBrapiTraitImport) {

            prefs.edit { putBoolean(GeneralKeys.TRAITS_EXPORTED, false) }

            CollectActivity.reloadData = true

            soundHelperImpl.playCelebrate()
        }

        onTraitSaved?.invoke()

        (activity as? TraitDialogDismissListener)?.onNewTraitDialogDismiss()

        dismiss()
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)

        initialTraitObject = null
        originalInitialTraitObject = null

        parametersSv.clear()
        traitFormatsRv.adapter = null
    }

    private fun onCancel() {

        if (initialTraitObject == null) dismiss()

        initialTraitObject?.let { traitObject ->

            val t = updateInitialTraitObjectFromUi(traitObject)

            if (t != originalInitialTraitObject) {

                askUserToVerifyDismiss()

            } else dismiss()
        }
    }

    private fun askUserToVerifyDismiss() {

        val builder = AlertDialog.Builder(requireActivity(), R.style.AppAlertDialog)

        builder.setTitle(getString(R.string.dialog_close))

        builder.setMessage(getString(R.string.dialog_confirm))

        builder.setPositiveButton(getString(R.string.dialog_yes)) { dialog, _ ->
            dialog.dismiss()
            dismiss()
        }

        builder.setNegativeButton(getString(R.string.dialog_no)) { dialog, _ ->
            dialog.dismiss()
        }

        val alert = builder.create()

        alert.show()
    }

    /**
     * Takes a trait object (initialTraitObject) and loads parameters from UI into it.
     */
    private fun updateInitialTraitObjectFromUi(traitObject: TraitObject): TraitObject {

        return parametersSv.merge(traitObject)
    }

    /**
     * Returns a new trait object based on the UI parameters
     */
    private fun createTraitObjectFromUi(): TraitObject {

        val index = (traitFormatsRv.adapter as TraitFormatAdapter).selectedFormat?.ordinal
            ?: Formats.TEXT.ordinal
        val format = Formats.entries[index]
        var t = TraitObject()
        t.format = format.getDatabaseName()

        t = parametersSv.merge(t)

        t.visible = true
        t.traitDataSource = "local"

        return t
    }

    /**
     * The trait object passed should already have UI loaded values.
     * Simply pass these to the DataHelper updateTrait function to call SQL update.
     */
    private suspend fun updateDatabaseTrait(traitObject: TraitObject) {

        traitRepo.updateTrait(traitObject)

    }

    private fun validateFormat(): ValidationResult {

        context?.let {
            getSelectedFormat()?.let { selectedFormat ->
                return parametersSv.validateFormat(selectedFormat)
            }
        }

        return ValidationResult()
    }

    private fun validateParameters(): ValidationResult {

        return parametersSv.validateParameters(
            traitRepo = traitRepo,
            initialTraitObject = initialTraitObject
        )
    }

    private fun showFormatParameters() {

        val adapter = traitFormatsRv.adapter as? TraitFormatAdapter

        if (adapter?.selectedFormat != null) {

            context?.let {

                initialTraitObject?.format = adapter.selectedFormat?.getDatabaseName().toString()

                showFormatParameters(adapter.selectedFormat ?: Formats.TEXT)

            }
        }
    }

    private var isShowingSubFormat = false
    private var topLevelFormats: List<Formats> = emptyList()

    fun onTestCaptureResult() {
        parametersSv.findHolder<CanopySensitivityParameter.ViewHolder>()?.onTestCaptureResult()
    }

    override fun onSelected(format: Formats) {

        if (format in Formats.getBaseFormats() && !isShowingSubFormat) {

            isShowingSubFormat = true

            traitFormatsRv.adapter = null

            showFormatLayouts(
                when (format) {
                    Formats.BASE_PHOTO -> Formats.getCameraFormats()
                    Formats.BASE_SPECTRAL -> Formats.getSpectralFormats()
                    Formats.HARDWARE -> Formats.getHardwareFormats()
                    Formats.CUSTOM -> Formats.getCustomFormats()
                    Formats.BASE_EXPERIMENTAL -> Formats.getExperimentalFormats()
                    else -> Formats.getMainFormats()
                }, showBack = true
            )

        } else {

            if (isSelectingFormat) {
                (activity as? TraitDialogFormatListener)?.onFormatSelected(format)
                (activity as? TraitDialogDismissListener)?.onNewTraitDialogDismiss()
                dismiss()
            } else {
                showFormatParameters(format)
            }
        }
    }
}