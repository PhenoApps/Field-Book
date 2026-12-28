package com.fieldbook.tracker.traits.formats.parameters

enum class Parameters {

    FORMAT, NAME, DEFAULT_VALUE, DETAILS, MAXIMUM, MINIMUM, CATEGORIES, CAMERA, CLOSE_KEYBOARD,
    CROP_IMAGE, SAVE_IMAGE, USE_DAY_OF_YEAR, DISPLAY_VALUE, RESOURCE_FILE,
    DECIMAL_PLACES,
    MATHEMATICAL_SYMBOLS,
    MULTIPLE_CATEGORIES,
    REPEATED_MEASURES,
    AUTO_SWITCH_PLOT,
    UNIT,
    INVALID_VALUE,
    SEVERITIES,
    ATTACH_MEDIA,
    ALLOW_OTHER,
    CANOPY_SENSITIVITY,
    DURATION,
    CAPTURE_VIDEO,
    OUTLIER_DETECTION,
    AUTO_ADVANCE_DIGITS,
    PRINT_TEMPLATE;

    companion object {

        val System = listOf(
            "validValuesMin",
            "validValuesMax",
            "category",
            "closeKeyboardOnOpen",
            "cropImage",
            "attachMedia",
            "allowOther",
            "printTemplate"
        )
    }
}