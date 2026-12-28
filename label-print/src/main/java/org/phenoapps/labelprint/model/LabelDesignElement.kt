package org.phenoapps.labelprint.model

import org.phenoapps.labelprint.service.LabelPrintManager

/**
 * The type of element on the visual label design canvas.
 */
enum class LabelDesignElementType {
    TEXT,
    DATE,
    QR_CODE,
    BARCODE_128;

    /**
     * Text and date elements share the same ZPL (^A0 + ^FD) and font/prefix/suffix settings,
     * a date element's placeholder is always [DATE_PLACEHOLDER].
     */
    val isTextLike: Boolean get() = this == TEXT || this == DATE

    companion object {
        const val DATE_PLACEHOLDER = LabelPrintManager.DATE_PLACEHOLDER
    }
}

/**
 * A mutable element in the visual label editor.
 * Each element maps to one or more ZPL commands and can be dragged on the canvas.
 */
data class LabelDesignElement(
    val id: String,
    val type: LabelDesignElementType,
    val x: Int,
    val y: Int,
    val placeholder: String,
    val fontSize: Int = 28,
    val magnification: Int = 5,
    val blockWidth: Int = 0,
    val barcodeHeight: Int = 80,
    val moduleWidth: Int = 2,
    val prefix: String = "",
    val suffix: String = "",

    // Options the editor has no controls for, written back as they were in the template.

    /** Font name and orientation, e.g. 0 or 0N. */
    val font: String = "0",
    /** Character width, 0 to keep the font's proportions. */
    val fontWidth: Int = 0,
    /** ^FB parameters after the width: max lines, line spacing, justification and indent. */
    val blockOptions: String = ",2,0,C,0",
    /** ^BQ orientation and model, before the magnification. */
    val qrModel: String = ",",
    /** ^BQ parameters after the magnification. */
    val qrOptions: String = "",
    /** Error correction and input mode at the start of a QR code's data. */
    val qrDataPrefix: String = "MA,",
    /** ^BY parameters after the module width. */
    val moduleOptions: String = "",
    val barcodeOrientation: String = "N",
    /** ^BC parameters after the height: whether and where the text under the bars prints. */
    val barcodeOptions: String = ",Y,N,N"
) {

    /** Changes the font size, scaling an explicit character width with it. */
    fun withFontSize(size: Int) =
        copy(fontSize = size, fontWidth = if (fontSize > 0) fontWidth * size / fontSize else fontWidth)
}
