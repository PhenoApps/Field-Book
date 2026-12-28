package com.fieldbook.tracker.database

object SpectralProtocolTable {
    const val TABLE_NAME = "spectral_dim_protocol"
    const val ID = "id"
    const val EXTERNAL_ID = "external_id"
    const val TITLE = "title"
    const val DESCRIPTION = "description"
    const val WAVELENGTH_START = "wave_start"
    const val WAVELENGTH_END = "wave_end"
    const val WAVELENGTH_STEP = "wave_step"
}

object SpectralDeviceTable {
    const val TABLE_NAME = "spectral_dim_device"
    const val ID = "id"
    const val ADDRESS = "address"
    const val NAME = "name"
}

object SpectralUriTable {
    const val TABLE_NAME = "spectral_dim_uri"
    const val ID = "id"
    const val URI = "uri"
}

object SpectralFactTable {
    const val TABLE_NAME = "facts_spectral"
    const val ID = "id"
    const val PROTOCOL_ID = "protocol_id"
    const val URI_ID = "uri_id"
    const val DEVICE_ID = "device_id"
    const val OBSERVATION_ID = "observation_id"
    const val DATA = "data"
    const val COLOR = "color"
    const val COMMENT = "comment"
    const val CREATED_AT = "created_at"
}

object GroupsTable {
    const val TABLE_NAME = "groups"
    const val ID = "id"
    const val GROUP_NAME = "group_name"
    const val IS_EXPANDED = "is_expanded"
    const val GROUP_TYPE = "group_type"

    const val FK = "group_id"

    object Type {
        const val STUDY = "study"

        fun getTableName(groupType: String): String {
            return when (groupType) {
                STUDY -> "studies"
                else -> throw IllegalArgumentException("Unknown group type: $groupType")
            }
        }
    }
}

object LabelTemplateTable {
    const val TABLE_NAME = "label_templates"
    const val ID = "id"
    const val NAME = "name"
    const val ZPL = "zpl"
}

object ObservationVariableAttributeDetailsView {
    const val VIEW_NAME = "observation_variable_attribute_details_view"
    const val INTERNAL_ID = "internal_id_observation_variable"
    const val VARIABLE_NAME = "observation_variable_name"
    const val VALID_VALUES_MAX = "validValuesMax"
    const val VALID_VALUES_MIN = "validValuesMin"
    const val CATEGORY = "category"
    const val CLOSE_KEYBOARD_ON_OPEN = "closeKeyboardOnOpen"
    const val CROP_IMAGE = "cropImage"
    const val SAVE_IMAGE = "saveImage"
    const val USE_DAY_OF_YEAR = "useDayOfYear"
    const val CATEGORY_DISPLAY_VALUE = "categoryDisplayValue"
    const val RESOURCE_FILE = "resourceFile"
    const val DECIMAL_PLACES_REQUIRED = "decimalPlacesRequired"
    const val MATH_SYMBOLS_ENABLED = "mathSymbolsEnabled"
    const val ALLOW_MULTICAT = "allowMulticat"
    const val REPEATED_MEASURES = "repeatedMeasure"
    const val AUTO_SWITCH_PLOT = "autoSwitchPlot"
    const val UNIT = "unit"
    const val INVALID_VALUES = "allowInvalidValues"
    const val ATTACH_PHOTO = "attachPhoto"
    const val ATTACH_VIDEO = "attachVideo"
    const val ATTACH_AUDIO = "attachAudio"
    const val ALLOW_OTHER = "allowOther"
    const val CANOPY_SENSITIVITY = "canopySensitivity"
    const val DURATION = "duration"
    const val CAPTURE_VIDEO = "captureVideo"
    const val OUTLIER_DETECTION = "outlierDetection"
    const val AUTO_ADVANCE_DIGITS = "autoAdvanceDigits"
    const val CAMERA_EXPOSURE_MODE = "cameraExposureMode"
    const val CAMERA_ISO = "cameraIso"
    const val CAMERA_EXPOSURE_TIME = "cameraExposureTimeNs"
    const val CAMERA_AWB_LOCK = "cameraAwbLock"
    const val CAMERA_SAVE_RAW = "cameraSaveRaw"
    const val CAMERA_ZOOM_RATIO = "cameraZoomRatio"
    const val PRINT_TEMPLATE_ID = "printTemplateId"
}