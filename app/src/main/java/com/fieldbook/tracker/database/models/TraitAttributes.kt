package com.fieldbook.tracker.database.models

import com.fieldbook.tracker.database.ObservationVariableAttributeDetailsView

/**
 * Define the attributes here for ObservationVariables
 */
object TraitAttributes {
    val MIN_VALUE = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.VALID_VALUES_MIN,
        valueType = ValueType.STRING
    )

    val MAX_VALUE = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.VALID_VALUES_MAX,
        valueType = ValueType.STRING
    )

    val CATEGORIES = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CATEGORY,
        valueType = ValueType.STRING
    )

    val CLOSE_KEYBOARD = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CLOSE_KEYBOARD_ON_OPEN,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val CROP_IMAGE = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CROP_IMAGE,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val SAVE_IMAGE = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.SAVE_IMAGE,
        valueType = ValueType.BOOLEAN,
        defaultValue = "true"
    )

    val USE_DAY_OF_YEAR = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.USE_DAY_OF_YEAR,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val CATEGORY_DISPLAY_VALUE = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CATEGORY_DISPLAY_VALUE,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val RESOURCE_FILE = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.RESOURCE_FILE,
        valueType = ValueType.STRING,
    )

    val DECIMAL_PLACES_REQUIRED = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.DECIMAL_PLACES_REQUIRED,
        valueType = ValueType.STRING,
        defaultValue = "-1"
    )

    val MATH_SYMBOLS_ENABLED = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.MATH_SYMBOLS_ENABLED,
        valueType = ValueType.BOOLEAN,
        defaultValue = "true"
    )

    val ALLOW_MULTICAT = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.ALLOW_MULTICAT,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val REPEATED_MEASURES = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.REPEATED_MEASURES,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val AUTO_SWITCH_PLOT = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.AUTO_SWITCH_PLOT,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val UNIT = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.UNIT,
        valueType = ValueType.STRING,
    )

    val INVALID_VALUES = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.INVALID_VALUES,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val MULTI_MEDIA_PHOTO = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.ATTACH_PHOTO,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val MULTI_MEDIA_VIDEO = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.ATTACH_VIDEO,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val MULTI_MEDIA_AUDIO = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.ATTACH_AUDIO,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val ALLOW_OTHER = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.ALLOW_OTHER,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val CANOPY_SENSITIVITY = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CANOPY_SENSITIVITY,
        valueType = ValueType.STRING,
        defaultValue = ""
    )
    
    val DURATION = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.DURATION,
        valueType = ValueType.STRING
    )

    val CAPTURE_VIDEO = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CAPTURE_VIDEO,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val OUTLIER_DETECTION = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.OUTLIER_DETECTION,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val AUTO_ADVANCE_DIGITS = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.AUTO_ADVANCE_DIGITS,
        valueType = ValueType.STRING
    )

    val CAMERA_EXPOSURE_MODE = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CAMERA_EXPOSURE_MODE,
        valueType = ValueType.STRING,
        defaultValue = "auto"
    )

    val CAMERA_ISO = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CAMERA_ISO,
        valueType = ValueType.STRING,
        defaultValue = ""
    )

    val CAMERA_EXPOSURE_TIME = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CAMERA_EXPOSURE_TIME,
        valueType = ValueType.STRING,
        defaultValue = ""
    )

    val CAMERA_AWB_LOCK = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CAMERA_AWB_LOCK,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val CAMERA_SAVE_RAW = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CAMERA_SAVE_RAW,
        valueType = ValueType.BOOLEAN,
        defaultValue = "false"
    )

    val CAMERA_ZOOM_RATIO = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.CAMERA_ZOOM_RATIO,
        valueType = ValueType.STRING,
        defaultValue = ""
    )

    val PRINT_TEMPLATE_ID = AttributeDefinition(
        key = ObservationVariableAttributeDetailsView.PRINT_TEMPLATE_ID,
        valueType = ValueType.STRING
    )

    val ALL = listOf(MIN_VALUE, MAX_VALUE, CATEGORIES, CLOSE_KEYBOARD, CROP_IMAGE, SAVE_IMAGE,
        USE_DAY_OF_YEAR, CATEGORY_DISPLAY_VALUE, RESOURCE_FILE,
        DECIMAL_PLACES_REQUIRED, MATH_SYMBOLS_ENABLED, ALLOW_MULTICAT, REPEATED_MEASURES,
        AUTO_SWITCH_PLOT, UNIT, INVALID_VALUES, MULTI_MEDIA_AUDIO, MULTI_MEDIA_VIDEO, MULTI_MEDIA_PHOTO,
        ALLOW_OTHER, CANOPY_SENSITIVITY, DURATION, CAPTURE_VIDEO, OUTLIER_DETECTION, AUTO_ADVANCE_DIGITS,
        CAMERA_EXPOSURE_MODE, CAMERA_ISO, CAMERA_EXPOSURE_TIME, CAMERA_AWB_LOCK, CAMERA_SAVE_RAW,
        CAMERA_ZOOM_RATIO, PRINT_TEMPLATE_ID
    )

    fun byKey(key: String): AttributeDefinition? = ALL.find { it.key == key }
}

enum class ValueType {
    STRING, BOOLEAN
}

data class AttributeDefinition(
    val key: String,
    val valueType: ValueType,
    val defaultValue: String = ""
)