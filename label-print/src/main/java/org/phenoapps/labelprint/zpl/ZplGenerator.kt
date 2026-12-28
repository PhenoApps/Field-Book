package org.phenoapps.labelprint.zpl

import org.phenoapps.labelprint.model.LabelDesignElement
import org.phenoapps.labelprint.model.LabelDesignElementType
import org.phenoapps.labelprint.service.LabelPrintManager

/**
 * Generates formatted ZPL from a list of visual design elements and label dimensions.
 */
object ZplGenerator {

    const val NORMALIZED_DPI = 203

    const val WIDTH_3X2 = 609
    const val HEIGHT_3X2 = 406
    const val WIDTH_2X1 = 406
    const val HEIGHT_2X1 = 203

    /** Leaves the media type or tracking out of the template, so the printer's own setting applies. */
    const val PRINTER_SETTING = "Printer Setting"

    const val MEDIA_THERMAL_DIRECT = "Direct Thermal"
    const val MEDIA_THERMAL_TRANSFER = "Thermal Transfer"

    const val TRACKING_GAP = "Gap/Notch"
    const val TRACKING_CONTINUOUS = "Continuous"
    const val TRACKING_MARK = "Mark"

    /** ^PO setting that prints the label upside down, which new templates use. */
    const val ORIENTATION_INVERTED = "I"

    /**
     * Generates the template's ZPL.
     *
     * @param printOrientation the ^PO setting, blank to leave the command out
     * @param extraCommands label-wide commands kept as they were written, like ^CI28
     */
    fun generate(
        elements: List<LabelDesignElement>,
        labelWidthDots: Int = WIDTH_3X2,
        labelHeightDots: Int = HEIGHT_3X2,
        mediaType: String = PRINTER_SETTING,
        mediaGap: String = PRINTER_SETTING,
        printOrientation: String = ORIENTATION_INVERTED,
        extraCommands: List<String> = emptyList()
    ): String {
        val lines = mutableListOf<String>()
        lines.add("^XA")
        if (printOrientation.isNotEmpty()) lines.add("^PO$printOrientation")
        when (mediaType) {
            MEDIA_THERMAL_DIRECT -> lines.add("^MTD")
            MEDIA_THERMAL_TRANSFER -> lines.add("^MTT")
        }
        when (mediaGap) {
            TRACKING_GAP -> lines.add("^MNY")
            TRACKING_CONTINUOUS -> lines.add("^MNN")
            TRACKING_MARK -> lines.add("^MNM")
        }
        lines.add("^PW$labelWidthDots")
        lines.add("^LL${labelHeightDots.toString().padStart(4, '0')}")
        lines.addAll(extraCommands)

        for (element in elements) {
            lines.add("^FO${element.x},${element.y}")
            when (element.type) {
                LabelDesignElementType.TEXT, LabelDesignElementType.DATE -> {
                    if (element.blockWidth > 0) {
                        lines.add("^FB${element.blockWidth}${element.blockOptions}")
                    }
                    val fontWidth = if (element.fontWidth > 0) element.fontWidth.toString() else ""
                    lines.add("^A${element.font},${element.fontSize},$fontWidth")
                    lines.add("^FD${element.prefix}${element.placeholder}${element.suffix}^FS")
                }
                LabelDesignElementType.QR_CODE -> {
                    lines.add("^BQ${element.qrModel},${element.magnification}${element.qrOptions}")
                    lines.add("^FD${element.qrDataPrefix}${element.placeholder}^FS")
                }
                LabelDesignElementType.BARCODE_128 -> {
                    lines.add("^BY${element.moduleWidth}${element.moduleOptions}")
                    lines.add("^BC${element.barcodeOrientation},${element.barcodeHeight}${element.barcodeOptions}")
                    lines.add("^FD${element.placeholder}^FS")
                }
            }
        }

        lines.add("^XZ")
        return lines.joinToString("\n")
    }

    /**
     * @param droppedCommands commands in the ZPL that the visual editor can't represent, which
     * are lost when the template is generated again from its elements
     */
    data class ParsedTemplate(
        val elements: List<LabelDesignElement>,
        val labelWidth: Int,
        val labelHeight: Int,
        val mediaType: String = PRINTER_SETTING,
        val mediaGap: String = PRINTER_SETTING,
        val printOrientation: String = ORIENTATION_INVERTED,
        val extraCommands: List<String> = emptyList(),
        val droppedCommands: List<String> = emptyList()
    )

    private data class Font(val font: String, val height: Int, val width: Int)

    /** Label-wide commands that don't affect the design, kept as they were written. */
    private val EXTRA_COMMANDS = setOf("CI", "LH", "LS", "LT", "MD", "MM", "PQ", "PR")

    private val FONT_PATTERN = Regex("""([A-Z0-9][NRIB]?)(?:,(\d*))?(?:,(\d*))?""")
    private val DEFAULT_FONT_PATTERN = Regex("""([A-Z0-9])(?:,(\d*))?(?:,(\d*))?""")
    private val MODULE_PATTERN = Regex("""(\d+)(.*)""")

    /** Error correction and automatic input mode at the start of a QR code's data. */
    private val QR_DATA_PREFIX_PATTERN = Regex("""^[HQML]?A,""")

    // match the defaults the preview uses for values a template leaves out
    private const val DEFAULT_FONT_HEIGHT = 28
    private const val DEFAULT_MAGNIFICATION = 3
    private const val DEFAULT_BARCODE_HEIGHT = 100

    fun parseTemplate(zpl: String): ParsedTemplate {
        // a new template
        if (zpl.isBlank()) return ParsedTemplate(emptyList(), WIDTH_3X2, HEIGHT_3X2)

        val elements = mutableListOf<LabelDesignElement>()
        val extraCommands = linkedMapOf<String, String>()
        val dropped = linkedSetOf<String>()

        var labelWidth = WIDTH_3X2
        var labelHeight = HEIGHT_3X2
        var mediaType = PRINTER_SETTING
        var mediaGap = PRINTER_SETTING
        var printOrientation = ""
        var labelCount = 0

        // settings that apply to every following field
        var defaultFont: Font? = null
        var moduleWidth = 2
        var moduleOptions = ""
        var defaultBarcodeHeight = DEFAULT_BARCODE_HEIGHT

        // settings of the current field, reset after ^FS
        var x = 0
        var y = 0
        var font: Font? = null
        var blockWidth = 0
        var blockOptions: String? = null
        var codeCommand: String? = null
        var codeParams = emptyList<String>()

        // control commands (~) aren't tokenized
        Regex("""~[A-Z]{2}""").findAll(zpl).forEach { dropped.add(it.value) }

        val tokens = (ZplTokenizerImpl().tokenize(zpl) as? TokenizeResult.Success)?.tokens.orEmpty()

        for (token in tokens) {
            val params = token.parameters
            when (token.command) {
                "XA" -> if (++labelCount > 1) dropped.add("^XA")
                "XZ" -> Unit
                "PO" -> printOrientation = params
                "PW" -> labelWidth = params.toIntOrNull()?.takeIf { it > 0 } ?: labelWidth
                "LL" -> labelHeight = params.toIntOrNull()?.takeIf { it > 0 } ?: labelHeight
                "MT" -> when (params) {
                    "D" -> mediaType = MEDIA_THERMAL_DIRECT
                    "T" -> mediaType = MEDIA_THERMAL_TRANSFER
                    else -> dropped.add("^MT")
                }
                // N and V are continuous media, Y and W are both gap/notch sensing
                "MN" -> when (params) {
                    "N", "V" -> mediaGap = TRACKING_CONTINUOUS
                    "Y", "W" -> mediaGap = TRACKING_GAP
                    "M" -> mediaGap = TRACKING_MARK
                    else -> dropped.add("^MN")
                }
                "FO" -> {
                    val parts = params.split(",").map { it.trim() }
                    x = parts.getOrNull(0)?.toIntOrNull() ?: 0
                    y = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    // right or auto justified position
                    if (!parts.getOrNull(2).isNullOrEmpty() && parts[2] != "0") dropped.add("^FO")
                }
                "CF" -> {
                    val match = DEFAULT_FONT_PATTERN.matchEntire(params)
                    if (match != null) defaultFont = match.toFont(null) else dropped.add("^CF")
                }
                "A" -> {
                    val match = FONT_PATTERN.matchEntire(params)
                    if (match != null) font = match.toFont(defaultFont) else dropped.add("^A")
                }
                "FB" -> {
                    blockWidth = params.substringBefore(",").trim().toIntOrNull() ?: 0
                    blockOptions = params.substring(params.substringBefore(",").length)
                }
                "BY" -> {
                    val match = MODULE_PATTERN.matchEntire(params)
                    if (match != null) {
                        moduleWidth = match.groupValues[1].toIntOrNull() ?: moduleWidth
                        moduleOptions = match.groupValues[2]
                        defaultBarcodeHeight =
                            params.split(",").getOrNull(2)?.trim()?.toIntOrNull() ?: defaultBarcodeHeight
                    } else dropped.add("^BY")
                }
                "BQ", "BC" -> {
                    codeCommand = token.command
                    codeParams = params.split(",").map { it.trim() }
                }
                "FD" -> {
                    val id = "elem_${elements.size}"
                    when (codeCommand) {
                        "BQ" -> {
                            val dataPrefix = QR_DATA_PREFIX_PATTERN.find(params)?.value ?: ""
                            elements.add(
                                LabelDesignElement(
                                    id = id,
                                    type = LabelDesignElementType.QR_CODE,
                                    x = x,
                                    y = y,
                                    placeholder = params.removePrefix(dataPrefix),
                                    magnification = codeParams.getOrNull(2)?.toIntOrNull()
                                        ?: DEFAULT_MAGNIFICATION,
                                    qrModel = "${codeParams[0]},${codeParams.getOrElse(1) { "" }}",
                                    qrOptions = codeParams.drop(3).joinToString("") { ",$it" },
                                    qrDataPrefix = dataPrefix
                                )
                            )
                        }
                        "BC" -> elements.add(
                            LabelDesignElement(
                                id = id,
                                type = LabelDesignElementType.BARCODE_128,
                                x = x,
                                y = y,
                                placeholder = params,
                                barcodeHeight = codeParams.getOrNull(1)?.toIntOrNull()
                                    ?: defaultBarcodeHeight,
                                moduleWidth = moduleWidth,
                                moduleOptions = moduleOptions,
                                barcodeOrientation = codeParams[0],
                                barcodeOptions = codeParams.drop(2).joinToString("") { ",$it" }
                            )
                        )
                        else -> if (params.isNotEmpty()) {
                            val fieldFont = font ?: defaultFont
                            // the printer's own default font isn't the one the editor writes
                            if (fieldFont == null) dropped.add("^FD")
                            val text = textElement(id, x, y, params).copy(
                                font = fieldFont?.font ?: "0",
                                fontSize = fieldFont?.height ?: DEFAULT_FONT_HEIGHT,
                                fontWidth = fieldFont?.width ?: 0,
                                blockWidth = blockWidth
                            )
                            elements.add(blockOptions?.let { text.copy(blockOptions = it) } ?: text)
                        }
                    }
                }
                "FS" -> {
                    x = 0
                    y = 0
                    font = null
                    blockWidth = 0
                    blockOptions = null
                    codeCommand = null
                }
                in EXTRA_COMMANDS -> {
                    if (token.command in extraCommands) dropped.add("^${token.command}")
                    else extraCommands[token.command] = "^${token.command}$params"
                }
                else -> dropped.add("^${token.command}")
            }
        }

        return ParsedTemplate(
            elements = elements,
            labelWidth = labelWidth,
            labelHeight = labelHeight,
            mediaType = mediaType,
            mediaGap = mediaGap,
            printOrientation = printOrientation,
            extraCommands = extraCommands.values.toList(),
            droppedCommands = dropped.toList()
        )
    }

    private fun MatchResult.toFont(fallback: Font?) = Font(
        font = groupValues[1],
        height = groupValues[2].toIntOrNull()?.takeIf { it > 0 } ?: fallback?.height ?: DEFAULT_FONT_HEIGHT,
        width = groupValues[3].toIntOrNull() ?: 0
    )

    /**
     * Splits a field with one placeholder into its prefix, placeholder and suffix.
     * Fixed text and fields with several placeholders are kept whole.
     */
    private fun textElement(id: String, x: Int, y: Int, text: String): LabelDesignElement {
        val match = LabelPrintManager.PLACEHOLDER_PATTERN.findAll(text).singleOrNull()
            ?: return LabelDesignElement(id, LabelDesignElementType.TEXT, x, y, placeholder = text)

        return LabelDesignElement(
            id = id,
            type = if (match.value.startsWith("{date")) LabelDesignElementType.DATE else LabelDesignElementType.TEXT,
            x = x,
            y = y,
            placeholder = match.value,
            prefix = text.substring(0, match.range.first),
            suffix = text.substring(match.range.last + 1)
        )
    }
}
