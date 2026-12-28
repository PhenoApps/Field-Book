package org.phenoapps.labelprint.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.phenoapps.labelprint.R
import org.phenoapps.labelprint.model.LabelDesignElement
import org.phenoapps.labelprint.model.LabelDesignElementType
import org.phenoapps.labelprint.zpl.ParseResult
import org.phenoapps.labelprint.zpl.TokenizeResult
import org.phenoapps.labelprint.zpl.ZplGenerator
import org.phenoapps.labelprint.zpl.ZplParserImpl
import org.phenoapps.labelprint.zpl.ZplTokenizerImpl
import kotlin.math.roundToInt

/**
 * Data class holding label settings.
 */
data class LabelSettings(
    val labelWidth: Int,
    val labelLength: Int,
    val mediaType: String,
    val mediaGap: String,
    /** Printer resolution, null if the printer didn't report it. */
    val dpi: Int? = null
)

private const val MIN_FONT_SIZE = 10
private const val MAX_FONT_SIZE = 300
private const val FONT_SIZE_STEP = 5
private const val DEFAULT_FONT_SIZE = 30
private const val MIN_MAGNIFICATION = 1
private const val MAX_MAGNIFICATION = 10
private const val DEFAULT_MAGNIFICATION = 5
private const val MIN_MODULE_WIDTH = 1
private const val MAX_MODULE_WIDTH = 4
private const val DEFAULT_MODULE_WIDTH = 2
private const val MIN_BARCODE_HEIGHT = 10
private const val MAX_BARCODE_HEIGHT = 300
private const val BARCODE_HEIGHT_STEP = 5
private const val DEFAULT_BARCODE_HEIGHT = 80
private const val WRAP_WIDTH_STEP = 10

/**
 * Prefix/suffix text can't contain placeholder braces or ZPL command prefixes (^ and ~).
 */
private fun String.hasInvalidTemplateChars() =
    contains('{') || contains('}') || contains('^') || contains('~')

/**
 * Visual-first ZPL label editor with drag-and-drop element positioning.
 * Edits a single template, or creates one when [initialTemplateName] is null.
 * Choosing, deleting and setting templates as default happens in [LabelTemplatesScreen].
 *
 * @param otherTemplateNames names of the other saved templates, which this one can't be saved as
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZplEditorScreen(
    initialZpl: String = "",
    initialTemplateName: String? = null,
    otherTemplateNames: Set<String>,
    onDismiss: () -> Unit,
    /** Saves the template, returns false if it couldn't be saved so the editor stays open. */
    onSave: (name: String, zpl: String) -> Boolean,
    onExport: (suggestedName: String, zpl: String) -> Unit,
    onReadFromDevice: (suspend () -> LabelSettings?)? = null
) {
    val initialParsed = remember(initialZpl) { ZplGenerator.parseTemplate(initialZpl) }

    val elements =
        remember { mutableStateListOf<LabelDesignElement>().apply { addAll(initialParsed.elements) } }
    var labelWidth by remember { mutableIntStateOf(initialParsed.labelWidth) }
    var labelHeight by remember { mutableIntStateOf(initialParsed.labelHeight) }

    var zplText by remember { mutableStateOf(initialZpl) }
    var templateName by remember { mutableStateOf(initialTemplateName) }
    var mediaType by remember { mutableStateOf(initialParsed.mediaType) }
    var mediaGap by remember { mutableStateOf(initialParsed.mediaGap) }
    var printOrientation by remember { mutableStateOf(initialParsed.printOrientation) }
    var extraCommands by remember { mutableStateOf(initialParsed.extraCommands) }

    // Commands the next visual edit would remove, and the edit waiting for the user to accept that
    var droppedCommands by remember { mutableStateOf(initialParsed.droppedCommands) }
    var pendingEdit by remember { mutableStateOf<(() -> Unit)?>(null) }

    val defaultDpi = remember(labelWidth, labelHeight) {
        if (labelWidth % 300 == 0 || labelHeight % 300 == 0) 300 else ZplGenerator.NORMALIZED_DPI
    }
    var localDpi by remember { mutableStateOf(defaultDpi.toString()) }

    var showZplCode by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAddElementDialog by remember { mutableStateOf(false) }
    var showEditElementDialog by remember { mutableStateOf(false) }
    var showUnsavedWarningDialog by remember { mutableStateOf(false) }
    var selectedElementId by remember { mutableStateOf<String?>(null) }

    // Templates are saved by name, so another template's name can't be reused
    val nameTaken = templateName?.trim()?.let { it in otherTemplateNames } == true

    fun saveAndClose(name: String) {
        if (onSave(name, zplText)) {
            templateName = name
            onDismiss()
        }
    }

    val hasGlobalErrors by remember {
        derivedStateOf {
            elements.any {
                (it.type.isTextLike && it.prefix.hasInvalidTemplateChars()) ||
                        (it.type.isTextLike && it.suffix.hasInvalidTemplateChars())
            }
        }
    }

    fun nextElementId(): String {
        val existingIds = elements.map { it.id }.toSet()
        var counter = 0
        while ("elem_$counter" in existingIds) {
            counter++
        }
        return "elem_$counter"
    }

    var syncingFromCode by remember { mutableStateOf(false) }

    fun regenerateZpl() {
        if (!syncingFromCode) {
            zplText = ZplGenerator.generate(
                elements.toList(),
                labelWidth,
                labelHeight,
                mediaType,
                mediaGap,
                printOrientation,
                extraCommands
            )
        }
    }

    /**
     * Applies a change made in the visual editor and regenerates the ZPL from the elements.
     * Asks first when that would remove commands the visual editor doesn't support.
     */
    fun editVisually(edit: () -> Unit) {
        if (droppedCommands.isEmpty()) {
            edit()
            regenerateZpl()
        } else if (pendingEdit == null) {
            pendingEdit = edit
        }
    }

    fun syncFromCode(newZpl: String) {
        syncingFromCode = true
        zplText = newZpl
        val parsed = ZplGenerator.parseTemplate(newZpl)
        elements.clear()
        elements.addAll(parsed.elements)
        labelWidth = parsed.labelWidth
        labelHeight = parsed.labelHeight
        mediaType = parsed.mediaType
        mediaGap = parsed.mediaGap
        printOrientation = parsed.printOrientation
        extraCommands = parsed.extraCommands
        droppedCommands = parsed.droppedCommands
        syncingFromCode = false
    }

    val hasUnsavedChanges = remember(zplText, templateName) {
        zplText != initialZpl || templateName != initialTemplateName
    }

    fun resetChanges() {
        templateName = initialTemplateName
        syncFromCode(initialZpl)
    }

    fun handleDismiss() {
        if (hasUnsavedChanges) {
            showUnsavedWarningDialog = true
        } else {
            onDismiss()
        }
    }

    androidx.activity.compose.BackHandler {
        handleDismiss()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.zpl_editor_title),
                        // matches the app's AppBar title: default top bar style, medium weight
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::handleDismiss) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.zpl_editor_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = ::resetChanges,
                        enabled = hasUnsavedChanges,
                        colors = IconButtonDefaults.iconButtonColors(
                            disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.38f)
                        )
                    ) {
                        Icon(
                            painterResource(R.drawable.undo_variant),
                            contentDescription = stringResource(R.string.zpl_editor_reset)
                        )
                    }
                    IconButton(
                        onClick = { onExport(templateName ?: "template", zplText) },
                        enabled = !hasGlobalErrors,
                        colors = IconButtonDefaults.iconButtonColors(
                            disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.38f)
                        )
                    ) {
                        Icon(
                            painterResource(R.drawable.export_variant),
                            contentDescription = stringResource(R.string.zpl_editor_export)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primary)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        val name = templateName?.trim()
                        if (name.isNullOrEmpty()) {
                            showSaveDialog = true
                        } else {
                            saveAndClose(name)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !hasGlobalErrors && !nameTaken,
                    border = lowContrastOutline(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = readablePrimary(),
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                {
                    Icon(Icons.Default.Save, null, Modifier.padding(end = 4.dp))
                    Text(stringResource(R.string.zpl_editor_save))
                }
            }
        }
    ) { innerPadding ->
        LabelPrintContrastTheme {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    // innerPadding already covers the bottom bar, which the keyboard hides,
                    // so only pad the keyboard height beyond it
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
            ) {
                SelectAllTextField(
                    value = templateName ?: "",
                    onValueChange = { templateName = it.ifBlank { null } },
                    label = { Text(stringResource(R.string.zpl_editor_name)) },
                    placeholder = { Text(stringResource(R.string.zpl_editor_name_placeholder)) },
                    isError = nameTaken,
                    supportingText = if (nameTaken) {
                        { Text(stringResource(R.string.zpl_editor_name_taken)) }
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(onClick = { showSettingsDialog = true }) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = stringResource(R.string.zpl_editor_settings_description)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    FilledTonalIconButton(onClick = { showZplCode = !showZplCode }) {
                        Icon(
                            Icons.Default.Code,
                            contentDescription = if (showZplCode) stringResource(R.string.zpl_editor_hide_zpl) else stringResource(
                                R.string.zpl_editor_show_zpl
                            )
                        )
                    }
                }

                val parsedLabel = remember(zplText) {
                    if (zplText.isBlank()) null
                    else {
                        val tokenizer = ZplTokenizerImpl()
                        val parser = ZplParserImpl()
                        val tokenResult = tokenizer.tokenize(zplText)
                        if (tokenResult is TokenizeResult.Success) {
                            val parseResult = parser.parse(tokenResult.tokens)
                            if (parseResult is ParseResult.Success) {
                                parseResult.document.labels.firstOrNull()
                            } else null
                        } else null
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        Column {
                            AnimatedVisibility(visible = hasGlobalErrors) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                        .background(
                                            MaterialTheme.colorScheme.errorContainer,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(8.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.zpl_editor_invalid_chars),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            LabelDesignCanvas(
                                elements = elements.toList(),
                                labelWidthDots = labelWidth,
                                labelHeightDots = labelHeight,
                                selectedElementId = selectedElementId,
                                onElementSelected = { id -> selectedElementId = id },
                                onElementMoved = { id, newX, newY ->
                                    editVisually {
                                        val index = elements.indexOfFirst { it.id == id }
                                        if (index >= 0) {
                                            elements[index] = elements[index].copy(x = newX, y = newY)
                                        }
                                    }
                                },
                                parsedLabel = parsedLabel,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedVisibility(visible = selectedElementId != null) {
                            val element = elements.find { it.id == selectedElementId }
                            if (element != null) {
                                fun update(transform: (LabelDesignElement) -> LabelDesignElement) {
                                    editVisually {
                                        val index = elements.indexOfFirst { it.id == element.id }
                                        if (index >= 0) {
                                            elements[index] = transform(elements[index])
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .padding(8.dp)
                                ) {
                                    when (element.type) {
                                        LabelDesignElementType.TEXT, LabelDesignElementType.DATE -> {
                                            FontSizeSlider(
                                                fontSize = element.fontSize,
                                                onFontSizeChange = { v -> update { it.withFontSize(v) } }
                                            )
                                            WrapWidthSlider(
                                                blockWidth = element.blockWidth,
                                                labelWidth = labelWidth,
                                                onBlockWidthChange = { v -> update { it.copy(blockWidth = v) } }
                                            )
                                        }

                                        LabelDesignElementType.QR_CODE -> MagnificationSlider(
                                            magnification = element.magnification,
                                            onMagnificationChange = { v -> update { it.copy(magnification = v) } }
                                        )

                                        LabelDesignElementType.BARCODE_128 -> {
                                            BarcodeHeightSlider(
                                                barcodeHeight = element.barcodeHeight,
                                                onBarcodeHeightChange = { v -> update { it.copy(barcodeHeight = v) } }
                                            )
                                            ModuleWidthSlider(
                                                moduleWidth = element.moduleWidth,
                                                onModuleWidthChange = { v -> update { it.copy(moduleWidth = v) } }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AnimatedVisibility(visible = selectedElementId != null) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        IconButton(
                                            onClick = { showEditElementDialog = true },
                                            modifier = Modifier
                                                .background(
                                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                                    shape = CircleShape
                                                )
                                        ) {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = stringResource(R.string.zpl_editor_edit_selected),
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                editVisually {
                                                    elements.removeAll { it.id == selectedElementId }
                                                    selectedElementId = null
                                                }
                                            },
                                            modifier = Modifier
                                                .background(
                                                    color = MaterialTheme.colorScheme.errorContainer,
                                                    shape = CircleShape
                                                )
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = stringResource(R.string.zpl_editor_delete_selected),
                                                tint = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                    }
                                }
                            }

                            IconButton(
                                onClick = { showAddElementDialog = true },
                                modifier = Modifier
                                    .background(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape
                                    )
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = stringResource(R.string.zpl_editor_add_element_description),
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showZplCode,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.zpl_editor_code_label),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                        TextField(
                            value = zplText,
                            onValueChange = { syncFromCode(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.zpl_editor_code_placeholder),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                )
                            },
                            colors = TextFieldDefaults.colors(
                                unfocusedContainerColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent
                            )
                        )
                    }
                }
            }
        }
    }

    LabelPrintContrastTheme {
        if (showSettingsDialog) {
            LabelSettingsDialog(
                labelWidth = labelWidth,
                labelLength = labelHeight,
                mediaType = mediaType,
                mediaGap = mediaGap,
                defaultDpi = localDpi.toIntOrNull() ?: 203,
                onConfirm = { newWidth, newHeight, newMedia, newGap, newDpi ->
                    editVisually {
                        localDpi = newDpi.toString()
                        labelWidth = newWidth
                        labelHeight = newHeight
                        mediaType = newMedia
                        mediaGap = newGap
                    }
                    showSettingsDialog = false
                },
                onDismiss = { showSettingsDialog = false },
                onReadFromDevice = onReadFromDevice
            )
        }

        if (showAddElementDialog) {
            // a field can hold several placeholders
            fun isUsed(placeholder: String) = elements.any { placeholder in it.placeholder }
            var nextFieldIdx = 1
            while (isUsed("{text$nextFieldIdx}")) nextFieldIdx++
            var nextBarcodeIdx = 1
            while (isUsed("{barcode$nextBarcodeIdx}")) nextBarcodeIdx++
            var nextQrIdx = 1
            while (isUsed("{qrcode$nextQrIdx}")) nextQrIdx++
            AddElementDialog(
                nextTextIndex = nextFieldIdx,
                nextBarcodeIndex = nextBarcodeIdx,
                nextQrCodeIndex = nextQrIdx,
                labelWidth = labelWidth,
                onConfirm = { newElement ->
                    editVisually {
                        val newId = nextElementId()
                        val margin = 20
                        val spawnX = margin.coerceIn(0, (labelWidth - margin).coerceAtLeast(0))
                        val spawnY =
                            (margin + (elements.size * 40)) % (labelHeight - margin).coerceAtLeast(margin + 1)
                        elements.add(newElement.copy(id = newId, x = spawnX, y = spawnY))
                        selectedElementId = newId
                    }
                    showAddElementDialog = false
                },
                onDismiss = { showAddElementDialog = false }
            )
        }

        if (showEditElementDialog && selectedElementId != null) {
            val selectedElement = elements.find { it.id == selectedElementId }
            if (selectedElement != null) {
                EditElementDialog(
                    element = selectedElement,
                    onConfirm = { updated ->
                        editVisually {
                            val index = elements.indexOfFirst { it.id == updated.id }
                            if (index >= 0) elements[index] = updated
                        }
                        showEditElementDialog = false
                    },
                    onDismiss = { showEditElementDialog = false }
                )
            } else {
                showEditElementDialog = false
            }
        }

        pendingEdit?.let { edit ->
            AlertDialog(
                onDismissRequest = { pendingEdit = null },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text(stringResource(R.string.zpl_editor_dropped_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.zpl_editor_dropped_message,
                            droppedCommands.joinToString(", ")
                        )
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingEdit = null
                        droppedCommands = emptyList()
                        edit()
                        regenerateZpl()
                    }) {
                        Text(
                            stringResource(R.string.zpl_editor_dropped_continue),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingEdit = null }) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                }
            )
        }

        if (showSaveDialog) {
            var saveName by remember { mutableStateOf(templateName ?: "") }
            var showError by remember { mutableStateOf(false) }
            val saveNameTaken = saveName.trim() in otherTemplateNames
            AlertDialog(
                onDismissRequest = { showSaveDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text(stringResource(R.string.zpl_editor_save_template)) },
                text = {
                    Column {
                        SelectAllTextField(
                            value = saveName,
                            onValueChange = { saveName = it; if (it.isNotBlank()) showError = false },
                            label = { Text(stringResource(R.string.zpl_editor_template_name)) },
                            isError = showError || saveNameTaken,
                            supportingText = if (showError || saveNameTaken) {
                                {
                                    Text(
                                        stringResource(
                                            if (saveNameTaken) R.string.zpl_editor_name_taken
                                            else R.string.zpl_editor_template_name_empty
                                        )
                                    )
                                }
                            } else null,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (saveName.isBlank()) showError = true
                            else {
                                showSaveDialog = false
                                saveAndClose(saveName.trim())
                            }
                        },
                        enabled = !saveNameTaken
                    ) { Text(stringResource(R.string.zpl_editor_save)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showSaveDialog = false
                    }) { Text(stringResource(R.string.dialog_cancel)) }
                }
            )
        }

        if (showUnsavedWarningDialog) {
            AlertDialog(
                onDismissRequest = { showUnsavedWarningDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text(stringResource(R.string.zpl_editor_unsaved_changes)) },
                text = { Text(stringResource(R.string.zpl_editor_unsaved_message)) },
                confirmButton = {
                    TextButton(onClick = {
                        showUnsavedWarningDialog = false
                        onDismiss()
                    }) {
                        Text(
                            stringResource(R.string.zpl_editor_leave),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showUnsavedWarningDialog = false }) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                }
            )
        }
    }
}

/**
 * Display text for a media type or media tracking setting.
 */
@Composable
private fun mediaSettingLabel(setting: String): String = when (setting) {
    ZplGenerator.PRINTER_SETTING -> stringResource(R.string.zpl_editor_media_printer_setting)
    ZplGenerator.MEDIA_THERMAL_DIRECT -> stringResource(R.string.zpl_editor_media_thermal_direct)
    ZplGenerator.MEDIA_THERMAL_TRANSFER -> stringResource(R.string.zpl_editor_media_thermal_transfer)
    ZplGenerator.TRACKING_GAP -> stringResource(R.string.zpl_editor_media_gap)
    ZplGenerator.TRACKING_CONTINUOUS -> stringResource(R.string.zpl_editor_media_continuous)
    ZplGenerator.TRACKING_MARK -> stringResource(R.string.zpl_editor_media_mark)
    else -> setting
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LabelSettingsDialog(
    labelWidth: Int,
    labelLength: Int,
    mediaType: String,
    mediaGap: String,
    defaultDpi: Int,
    onConfirm: (labelWidth: Int, labelLength: Int, mediaType: String, mediaGap: String, dpi: Int) -> Unit,
    onDismiss: () -> Unit,
    onReadFromDevice: (suspend () -> LabelSettings?)?
) {
    var localDpi by remember { mutableStateOf(defaultDpi.toString()) }
    var isManualDpi by remember { mutableStateOf(defaultDpi != 203 && defaultDpi != 300) }
    var localWidthInches by remember {
        mutableStateOf(
            String.format(
                "%.2f",
                labelWidth.toFloat() / defaultDpi
            )
        )
    }
    var localHeightInches by remember {
        mutableStateOf(
            String.format(
                "%.2f",
                labelLength.toFloat() / defaultDpi
            )
        )
    }
    var localMediaType by remember { mutableStateOf(mediaType) }
    var localMediaGap by remember { mutableStateOf(mediaGap) }
    var readStatus by remember { mutableStateOf<String?>(null) }
    var readFailed by remember { mutableStateOf(false) }
    var isReading by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    // Only connects to the printer when the user asks, then fills the fields with its settings
    fun readFromDevice(read: suspend () -> LabelSettings?) {
        if (isReading) return
        scope.launch {
            isReading = true
            readStatus = null
            val settings = withContext(Dispatchers.IO) { read() }
            isReading = false

            if (settings == null) {
                readFailed = true
                readStatus = context.getString(R.string.zpl_editor_could_not_read)
                return@launch
            }

            val dpi = settings.dpi ?: localDpi.toIntOrNull() ?: defaultDpi
            localDpi = dpi.toString()
            isManualDpi = dpi != 203 && dpi != 300
            localWidthInches = String.format("%.2f", settings.labelWidth.toFloat() / dpi)
            localHeightInches = String.format("%.2f", settings.labelLength.toFloat() / dpi)
            localMediaType = settings.mediaType
            localMediaGap = settings.mediaGap

            readFailed = false
            readStatus = context.getString(
                R.string.zpl_editor_dots_display_format,
                settings.labelWidth,
                settings.labelLength,
                dpi
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.zpl_editor_label_settings)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SelectAllTextField(
                    value = localWidthInches,
                    onValueChange = { text ->
                        localWidthInches = text.filter { it.isDigit() || it == '.' }
                    },
                    label = { Text(stringResource(R.string.zpl_editor_label_width)) },
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.fillMaxWidth()
                )
                SelectAllTextField(
                    value = localHeightInches,
                    onValueChange = { text ->
                        localHeightInches = text.filter { it.isDigit() || it == '.' }
                    },
                    label = { Text(stringResource(R.string.zpl_editor_label_length)) },
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.fillMaxWidth()
                )
                var dpiExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = dpiExpanded,
                    onExpandedChange = { dpiExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = if (isManualDpi) stringResource(R.string.zpl_editor_dpi_manual) else localDpi,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.zpl_editor_printer_dpi)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dpiExpanded) },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = dpiExpanded,
                        onDismissRequest = { dpiExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        val manualLabel = stringResource(R.string.zpl_editor_dpi_manual)
                        listOf("203", "300", manualLabel).forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    if (option == manualLabel) isManualDpi = true else {
                                        isManualDpi = false; localDpi = option
                                    }; dpiExpanded = false
                                })
                        }
                    }
                }
                if (isManualDpi) {
                    SelectAllTextField(
                        value = localDpi,
                        onValueChange = { text -> localDpi = text.filter { it.isDigit() } },
                        label = { Text(stringResource(R.string.zpl_editor_manual_dpi)) },
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                //val dpiValue = localDpi.toIntOrNull() ?: defaultDpi
                //val widthDots = ((localWidthInches.toFloatOrNull() ?: 0f) * dpiValue).toInt()
                //val heightDots = ((localHeightInches.toFloatOrNull() ?: 0f) * dpiValue).toInt()
                var mediaTypeExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = mediaTypeExpanded,
                    onExpandedChange = { mediaTypeExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = mediaSettingLabel(localMediaType),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.zpl_editor_media_type)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = mediaTypeExpanded) },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = mediaTypeExpanded,
                        onDismissRequest = { mediaTypeExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        listOf(
                            ZplGenerator.PRINTER_SETTING,
                            ZplGenerator.MEDIA_THERMAL_DIRECT,
                            ZplGenerator.MEDIA_THERMAL_TRANSFER
                        ).forEach { value ->
                            DropdownMenuItem(
                                text = { Text(mediaSettingLabel(value)) },
                                onClick = { localMediaType = value; mediaTypeExpanded = false })
                        }
                    }
                }
                var mediaGapExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = mediaGapExpanded,
                    onExpandedChange = { mediaGapExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = mediaSettingLabel(localMediaGap),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.zpl_editor_media_tracking)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = mediaGapExpanded) },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = mediaGapExpanded,
                        onDismissRequest = { mediaGapExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        listOf(
                            ZplGenerator.PRINTER_SETTING,
                            ZplGenerator.TRACKING_GAP,
                            ZplGenerator.TRACKING_CONTINUOUS,
                            ZplGenerator.TRACKING_MARK
                        ).forEach { value ->
                            DropdownMenuItem(
                                text = { Text(mediaSettingLabel(value)) },
                                onClick = { localMediaGap = value; mediaGapExpanded = false })
                        }
                    }
                }
                if (onReadFromDevice != null) {
                    OutlinedButton(
                        onClick = { readFromDevice(onReadFromDevice) },
                        enabled = !isReading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.zpl_editor_read_from_printer))
                    }
                    if (isReading) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.zpl_editor_reading_printer),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (readStatus != null) {
                        Text(
                            text = readStatus!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (readFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val dpi = localDpi.toIntOrNull() ?: defaultDpi
                val w = ((localWidthInches.toFloatOrNull() ?: 0f) * dpi).toInt().coerceAtLeast(1)
                val h = ((localHeightInches.toFloatOrNull() ?: 0f) * dpi).toInt().coerceAtLeast(1)
                onConfirm(w, h, localMediaType, localMediaGap, dpi)
            }) { Text(stringResource(R.string.dialog_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddElementDialog(
    nextTextIndex: Int,
    nextBarcodeIndex: Int,
    nextQrCodeIndex: Int,
    labelWidth: Int,
    onConfirm: (LabelDesignElement) -> Unit,
    onDismiss: () -> Unit
) {
    var elementType by remember { mutableStateOf(LabelDesignElementType.TEXT) }
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var fontSize by remember { mutableIntStateOf(DEFAULT_FONT_SIZE) }
    var blockWidth by remember { mutableIntStateOf(0) }
    var magnification by remember { mutableIntStateOf(DEFAULT_MAGNIFICATION) }
    var barcodeHeight by remember { mutableIntStateOf(DEFAULT_BARCODE_HEIGHT) }
    var moduleWidth by remember { mutableIntStateOf(DEFAULT_MODULE_WIDTH) }
    var typeExpanded by remember { mutableStateOf(false) }

    val hasInvalidChars = remember(prefix, suffix) {
        prefix.hasInvalidTemplateChars() ||
                suffix.hasInvalidTemplateChars()
    }

    val placeholderId = when (elementType) {
        LabelDesignElementType.TEXT -> "{text$nextTextIndex}"
        LabelDesignElementType.DATE -> LabelDesignElementType.DATE_PLACEHOLDER
        LabelDesignElementType.QR_CODE -> "{qrcode$nextQrCodeIndex}"
        LabelDesignElementType.BARCODE_128 -> "{barcode$nextBarcodeIndex}"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.zpl_editor_add_element)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExposedDropdownMenuBox(
                    expanded = typeExpanded,
                    onExpandedChange = { typeExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = when (elementType) {
                            LabelDesignElementType.TEXT -> stringResource(R.string.zpl_editor_element_text)
                            LabelDesignElementType.DATE -> stringResource(R.string.zpl_editor_element_date)
                            LabelDesignElementType.QR_CODE -> stringResource(R.string.zpl_editor_element_qr)
                            LabelDesignElementType.BARCODE_128 -> stringResource(R.string.zpl_editor_element_barcode)
                        },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.zpl_editor_element_type)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = typeExpanded,
                        onDismissRequest = { typeExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.zpl_editor_element_text)) },
                            onClick = {
                                elementType = LabelDesignElementType.TEXT; typeExpanded = false
                            })
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.zpl_editor_element_date)) },
                            onClick = {
                                elementType = LabelDesignElementType.DATE; typeExpanded = false
                            })
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.zpl_editor_element_qr)) },
                            onClick = {
                                elementType = LabelDesignElementType.QR_CODE; typeExpanded = false
                            })
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.zpl_editor_element_barcode)) },
                            onClick = {
                                elementType = LabelDesignElementType.BARCODE_128; typeExpanded =
                                false
                            })
                    }
                }
                when (elementType) {
                    LabelDesignElementType.TEXT, LabelDesignElementType.DATE -> {
                        PrefixSuffixFields(
                            prefix = prefix,
                            onPrefixChange = { prefix = it },
                            suffix = suffix,
                            onSuffixChange = { suffix = it }
                        )
                        FontSizeSlider(fontSize = fontSize, onFontSizeChange = { fontSize = it })
                        WrapWidthSlider(
                            blockWidth = blockWidth,
                            labelWidth = labelWidth,
                            onBlockWidthChange = { blockWidth = it }
                        )
                    }

                    LabelDesignElementType.QR_CODE -> MagnificationSlider(
                        magnification = magnification,
                        onMagnificationChange = { magnification = it }
                    )

                    LabelDesignElementType.BARCODE_128 -> {
                        BarcodeHeightSlider(
                            barcodeHeight = barcodeHeight,
                            onBarcodeHeightChange = { barcodeHeight = it }
                        )
                        ModuleWidthSlider(
                            moduleWidth = moduleWidth,
                            onModuleWidthChange = { moduleWidth = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val element = when (elementType) {
                        LabelDesignElementType.TEXT, LabelDesignElementType.DATE -> LabelDesignElement(
                            id = "",
                            type = elementType,
                            x = 0,
                            y = 0,
                            placeholder = placeholderId,
                            prefix = prefix,
                            suffix = suffix,
                            fontSize = fontSize,
                            blockWidth = blockWidth
                        )

                        LabelDesignElementType.QR_CODE -> LabelDesignElement(
                            id = "",
                            type = LabelDesignElementType.QR_CODE,
                            x = 0,
                            y = 0,
                            placeholder = placeholderId,
                            magnification = magnification
                        )

                        LabelDesignElementType.BARCODE_128 -> LabelDesignElement(
                            id = "",
                            type = LabelDesignElementType.BARCODE_128,
                            x = 0,
                            y = 0,
                            placeholder = placeholderId,
                            barcodeHeight = barcodeHeight,
                            moduleWidth = moduleWidth
                        )
                    }
                    onConfirm(element)
                },
                enabled = !hasInvalidChars
            ) { Text(stringResource(R.string.dialog_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditElementDialog(
    element: LabelDesignElement,
    onConfirm: (LabelDesignElement) -> Unit,
    onDismiss: () -> Unit
) {
    var prefix by remember { mutableStateOf(element.prefix) }
    var suffix by remember { mutableStateOf(element.suffix) }
    var fontSize by remember { mutableIntStateOf(element.fontSize) }
    var magnification by remember { mutableIntStateOf(element.magnification) }
    var barcodeHeight by remember { mutableIntStateOf(element.barcodeHeight) }
    var moduleWidth by remember { mutableIntStateOf(element.moduleWidth) }

    val hasInvalidChars = remember(prefix, suffix) {
        prefix.hasInvalidTemplateChars() ||
                suffix.hasInvalidTemplateChars()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                when (element.type) {
                    LabelDesignElementType.TEXT -> stringResource(R.string.zpl_editor_edit_text)
                    LabelDesignElementType.DATE -> stringResource(R.string.zpl_editor_edit_date)
                    LabelDesignElementType.QR_CODE -> stringResource(R.string.zpl_editor_edit_qr)
                    LabelDesignElementType.BARCODE_128 -> stringResource(R.string.zpl_editor_edit_barcode)
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (element.type) {
                    LabelDesignElementType.TEXT, LabelDesignElementType.DATE -> {
                        PrefixSuffixFields(
                            prefix = prefix,
                            onPrefixChange = { prefix = it },
                            suffix = suffix,
                            onSuffixChange = { suffix = it }
                        )
                        FontSizeSlider(fontSize = fontSize, onFontSizeChange = { fontSize = it })
                    }

                    LabelDesignElementType.QR_CODE -> MagnificationSlider(
                        magnification = magnification,
                        onMagnificationChange = { magnification = it }
                    )

                    LabelDesignElementType.BARCODE_128 -> {
                        BarcodeHeightSlider(
                            barcodeHeight = barcodeHeight,
                            onBarcodeHeightChange = { barcodeHeight = it }
                        )
                        ModuleWidthSlider(
                            moduleWidth = moduleWidth,
                            onModuleWidthChange = { moduleWidth = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val updated = when (element.type) {
                        LabelDesignElementType.TEXT, LabelDesignElementType.DATE -> element.copy(
                            prefix = prefix,
                            suffix = suffix
                        ).withFontSize(fontSize)

                        LabelDesignElementType.QR_CODE -> element.copy(
                            magnification = magnification
                        )

                        LabelDesignElementType.BARCODE_128 -> element.copy(
                            barcodeHeight = barcodeHeight,
                            moduleWidth = moduleWidth
                        )
                    }
                    onConfirm(updated)
                },
                enabled = !hasInvalidChars
            ) { Text(stringResource(R.string.dialog_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } }
    )
}

@Composable
private fun PrefixSuffixFields(
    prefix: String,
    onPrefixChange: (String) -> Unit,
    suffix: String,
    onSuffixChange: (String) -> Unit
) {
    AffixTextField(prefix, onPrefixChange, stringResource(R.string.zpl_editor_prefix))
    AffixTextField(suffix, onSuffixChange, stringResource(R.string.zpl_editor_suffix))
}

@Composable
private fun AffixTextField(value: String, onValueChange: (String) -> Unit, label: String) {
    val invalid = value.hasInvalidTemplateChars()
    SelectAllTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        isError = invalid,
        // only reserve space for the error when there is one, so valid fields stay evenly spaced
        supportingText = if (invalid) {
            { Text(stringResource(R.string.zpl_editor_invalid_chars)) }
        } else null,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun FontSizeSlider(fontSize: Int, onFontSizeChange: (Int) -> Unit) {
    CompactSlider(
        label = stringResource(R.string.zpl_editor_font_size),
        value = fontSize,
        onValueChange = onFontSizeChange,
        range = MIN_FONT_SIZE..MAX_FONT_SIZE,
        step = FONT_SIZE_STEP
    )
}

/**
 * Text block width, from 0 (no wrapping) up to the label's width.
 */
@Composable
private fun WrapWidthSlider(blockWidth: Int, labelWidth: Int, onBlockWidthChange: (Int) -> Unit) {
    val max = (labelWidth / WRAP_WIDTH_STEP * WRAP_WIDTH_STEP).coerceAtLeast(WRAP_WIDTH_STEP)
    CompactSlider(
        label = stringResource(R.string.zpl_editor_block_width),
        valueText = if (blockWidth == 0) stringResource(R.string.zpl_editor_no_wrapping)
        else blockWidth.toString(),
        value = blockWidth,
        onValueChange = onBlockWidthChange,
        range = 0..max,
        step = WRAP_WIDTH_STEP
    )
}

@Composable
private fun MagnificationSlider(magnification: Int, onMagnificationChange: (Int) -> Unit) {
    CompactSlider(
        label = stringResource(R.string.zpl_editor_magnification),
        value = magnification,
        onValueChange = onMagnificationChange,
        range = MIN_MAGNIFICATION..MAX_MAGNIFICATION,
        step = 1
    )
}

@Composable
private fun BarcodeHeightSlider(barcodeHeight: Int, onBarcodeHeightChange: (Int) -> Unit) {
    CompactSlider(
        label = stringResource(R.string.zpl_editor_barcode_height),
        value = barcodeHeight,
        onValueChange = onBarcodeHeightChange,
        range = MIN_BARCODE_HEIGHT..MAX_BARCODE_HEIGHT,
        step = BARCODE_HEIGHT_STEP
    )
}

@Composable
private fun ModuleWidthSlider(moduleWidth: Int, onModuleWidthChange: (Int) -> Unit) {
    CompactSlider(
        label = stringResource(R.string.zpl_editor_module_width),
        value = moduleWidth,
        onValueChange = onModuleWidthChange,
        range = MIN_MODULE_WIDTH..MAX_MODULE_WIDTH,
        step = 1
    )
}

/**
 * Labeled integer slider that snaps to multiples of [step] within [range], with a thinner track
 * and thumb than the Material3 defaults, and no tick marks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactSlider(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    step: Int,
    valueText: String = value.toString()
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column {
        Text("$label: $valueText", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            // steps counts the stops between the two ends
            steps = (range.last - range.first) / step - 1,
            interactionSource = interactionSource,
            thumb = {
                SliderDefaults.Thumb(
                    interactionSource = interactionSource,
                    thumbSize = DpSize(4.dp, 24.dp)
                )
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(6.dp),
                    drawTick = { _, _ -> }
                )
            }
        )
    }
}

/**
 * Single line [OutlinedTextField] that selects its text when it gains focus, so tapping the
 * field and typing replaces the value. The keyboard's done action clears focus, which leaves
 * the cursor at the end of the text.
 */
@Composable
private fun SelectAllTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    val focusManager = LocalFocusManager.current
    var fieldValue by remember { mutableStateOf(TextFieldValue(value)) }
    // the tap that focuses the field places the cursor right after, which would drop the selection
    var ignoreNextSelection by remember { mutableStateOf(false) }

    // follow changes made outside the field, like resetting the editor
    val current = if (fieldValue.text == value) fieldValue
    else TextFieldValue(value, TextRange(value.length))

    OutlinedTextField(
        value = current,
        onValueChange = { newValue ->
            val selectionOnly = newValue.text == current.text
            if (!(ignoreNextSelection && selectionOnly)) {
                fieldValue = newValue
                if (!selectionOnly) onValueChange(newValue.text)
            }
            ignoreNextSelection = false
        },
        label = label,
        placeholder = placeholder,
        isError = isError,
        supportingText = supportingText,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier.onFocusChanged { state ->
            // select from the start so the cursor sits at the end of the selection
            val selection =
                if (state.isFocused) TextRange(0, current.text.length)
                else TextRange(current.text.length)
            fieldValue = current.copy(selection = selection)
            ignoreNextSelection = state.isFocused
        }
    )
}
