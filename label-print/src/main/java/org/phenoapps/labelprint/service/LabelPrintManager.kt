package org.phenoapps.labelprint.service

import java.text.SimpleDateFormat
import java.util.*

/**
 * Template placeholder helpers for label printing: finding placeholders in a ZPL template
 * and filling them with values.
 */
object LabelPrintManager {

    /** Prints the current date, as a placeholder or as the field assigned to another one. */
    const val DATE_PLACEHOLDER = "{date}"

    /**
     * Regex pattern matching template placeholders.
     * Supports both formats:
     * - Single-brace: {text1}, {qrcode1}, {barcode1}
     * - Double-brace: {{F1}}, {{B1}}, {{Q1}}
     */
    internal val PLACEHOLDER_PATTERN = Regex("""\{\{[^}]+\}\}|\{[^}]+\}""")

    /**
     * Extracts all unique placeholder names from a ZPL template string.
     */
    fun extractPlaceholders(templateZpl: String): List<String> {
        val placeholders = mutableListOf<String>()
        for (match in PLACEHOLDER_PATTERN.findAll(templateZpl)) {
            val placeholder = match.value
            if (placeholder !in placeholders && !placeholder.startsWith("{date")) {
                placeholders.add(placeholder)
            }
        }
        return placeholders
    }

    /** Field data between ^FD and ^FS, where placeholders live. */
    private val FIELD_DATA_PATTERN = Regex("""\^FD(.*?)\^FS""", RegexOption.DOT_MATCHES_ALL)

    /** A QR code or barcode field with nothing to encode. */
    private val EMPTY_CODE_PATTERN =
        Regex("""\^B[CQ][^^]*(?:\^FH[^^]*)?\^FD(?:[HQML]?A,)?\^FS""")

    /** Hex escape indicator used with ^FH (the ZPL default). */
    private const val HEX_INDICATOR = '_'

    /**
     * Resolves all placeholders in a ZPL template using the provided assignments map,
     * date placeholders resolve to the current date. Unassigned placeholders are left as is.
     * QR codes and barcodes that end up empty are removed.
     *
     * Values are data, so ZPL command characters in them (^ and ~) are hex escaped:
     * the field gets ^FH, and underscores already in the field are escaped to keep their meaning.
     */
    fun applyPlaceholderAssignments(templateZpl: String, assignments: Map<String, String>): String {
        val dateStr = currentDateString()

        fun valueFor(placeholder: String): String? =
            assignments[placeholder] ?: if (placeholder.startsWith("{date")) dateStr else null

        return FIELD_DATA_PATTERN.replace(templateZpl) { field ->
            val data = field.groupValues[1]
            val placeholders = PLACEHOLDER_PATTERN.findAll(data).toList()
            val values = placeholders.mapNotNull { valueFor(it.value) }
            if (values.isEmpty()) return@replace field.value

            val precedingZpl = templateZpl.substring(0, field.range.first).trimEnd()
            val alreadyHex = precedingZpl.endsWith("^FH") || precedingZpl.endsWith("^FH$HEX_INDICATOR")
            val addHex = !alreadyHex && values.any { it.hasZplCommandChars() }
            val escapeValues = alreadyHex || addHex

            val resolved = StringBuilder()
            var index = 0
            for (match in placeholders) {
                val literal = data.substring(index, match.range.first)
                resolved.append(if (addHex) literal.hexEscape(onlyIndicator = true) else literal)

                val value = valueFor(match.value)
                resolved.append(
                    when {
                        value == null -> match.value
                        escapeValues -> value.hexEscape()
                        else -> value
                    }
                )
                index = match.range.last + 1
            }
            val tail = data.substring(index)
            resolved.append(if (addHex) tail.hexEscape(onlyIndicator = true) else tail)

            (if (addHex) "^FH^FD" else "^FD") + resolved + "^FS"
        }.replace(EMPTY_CODE_PATTERN, "^FS")
    }

    private fun String.hasZplCommandChars() = contains('^') || contains('~')

    /**
     * Escapes characters for a ^FH field: the indicator itself, and optionally ^ and ~.
     */
    private fun String.hexEscape(onlyIndicator: Boolean = false): String = buildString {
        for (c in this@hexEscape) {
            val escape = c == HEX_INDICATOR || (!onlyIndicator && (c == '^' || c == '~'))
            if (escape) append(HEX_INDICATOR).append("%02X".format(c.code)) else append(c)
        }
    }

    /**
     * Returns the current date formatted as yyyy-MM-dd.
     */
    fun currentDateString(): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        return dateFormat.format(Calendar.getInstance().time)
    }
}
