package com.fieldbook.tracker.insights

/** How the map colors its plots. */
enum class MapColorMode {
    /** By the plot's value. */
    VALUE,

    /** By how far the plot sits above or below the field mean. */
    DEVIATION
}

/** The order of the groups on the Variation tab. */
enum class GroupSort {
    /** By the groups' values, largest first. */
    VALUE,

    /** By the groups' names. */
    NAME
}

/**
 * Display choices for the insights tabs, set from the settings on the cards they change. Saved
 * once for every field rather than per field, so attribute choices are kept by name.
 */
data class InsightSettings(
    /** The attribute laid out down the map; a field without it falls back to its detected one. */
    val rowAttribute: String? = null,
    /** The attribute laid out across the map; a field without it falls back to its detected one. */
    val columnAttribute: String? = null,
    val mapColorMode: MapColorMode = MapColorMode.VALUE,
    val groupSort: GroupSort = GroupSort.VALUE
) {

    /**
     * The map's row and column attributes for one field: the saved ones where the field has
     * them, its detected ones otherwise. The two never come out the same, which would leave no
     * grid to draw.
     */
    fun mapAttributesFor(data: FieldInsightsData): Pair<String?, String?> {

        val names = data.attributes.keys

        val row = rowAttribute?.takeIf { it in names } ?: data.defaultRowAttribute
        val column = columnAttribute?.takeIf { it in names && it != row }
            ?: data.defaultColumnAttribute?.takeIf { it != row }
            ?: data.defaultRowAttribute?.takeIf { it != row }

        return row to column
    }
}
