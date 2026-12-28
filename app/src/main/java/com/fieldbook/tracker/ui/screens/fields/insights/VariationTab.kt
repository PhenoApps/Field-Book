package com.fieldbook.tracker.ui.screens.fields.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fieldbook.tracker.R
import com.fieldbook.tracker.insights.AxisDomain
import com.fieldbook.tracker.insights.FieldInsightsData
import com.fieldbook.tracker.insights.GroupCategoryCounts
import com.fieldbook.tracker.insights.GroupComparison
import com.fieldbook.tracker.insights.GroupNumericSummary
import com.fieldbook.tracker.insights.GroupSort
import com.fieldbook.tracker.insights.InsightObservation
import com.fieldbook.tracker.insights.InsightStats
import com.fieldbook.tracker.insights.InsightTrait
import com.fieldbook.tracker.insights.InsightTraitKind
import com.fieldbook.tracker.ui.theme.AppTheme
import kotlin.math.max

/** Groupings with more distinct values than this are almost certainly plot identifiers. */
private const val MAX_GROUPS = 300

private const val LABEL_WEIGHT = 0.3f
private const val PLOT_WEIGHT = 0.5f
private const val VALUE_WEIGHT = 0.2f

/** Inside the card's own padding; just enough for the highlight behind a selected row. */
private val rowPadding = 4.dp
private val boxHeight = 12.dp

private enum class GroupingKind { ATTRIBUTE, COLLECTOR, DAY }

private data class Grouping(val key: String, val label: String, val kind: GroupingKind)

/** How much one grouping explains of a trait, and the groups behind it. */
private class GroupingResult(
    val grouping: Grouping,
    /**
     * From 0 to 1: omega squared for numbers and dates, bias-corrected Cramér's V for categories.
     * Both allow for the number of groups, so groupings of different sizes rank fairly. Null when
     * it can't be measured, as with a single group.
     */
    val effect: Double?,
    val groupCount: Int,
    /** Numeric and date traits. */
    val comparison: GroupComparison?,
    /** Categorical traits. */
    val categoryGroups: List<GroupCategoryCounts>
)

/**
 * What explains a trait: every way of grouping the field, ranked by how much of the trait's
 * variation it accounts for. The groupings are the field's attributes, such as rep, treatment or
 * entry, along with who collected each value and on which day. Tapping a grouping shows its groups
 * side by side; their order is the card's own setting.
 */
@Composable
fun VariationTab(
    data: FieldInsightsData,
    trait: InsightTrait,
    sort: GroupSort,
    onSortChange: (GroupSort) -> Unit,
    onTraitChange: (InsightTrait) -> Unit
) {
    val collectorLabel = stringResource(R.string.field_insights_group_collector)
    val dayLabel = stringResource(R.string.field_insights_group_day)
    val unknownCollector = stringResource(R.string.field_insights_collector_unknown)

    val groupings = remember(data, collectorLabel, dayLabel) {
        data.attributes
            .filter { (_, values) -> values.values.toSet().size.let { it in 2..MAX_GROUPS && it < values.size } }
            .keys
            .map { Grouping("attribute:$it", it, GroupingKind.ATTRIBUTE) } +
                Grouping("collector", collectorLabel, GroupingKind.COLLECTOR) +
                Grouping("day", dayLabel, GroupingKind.DAY)
    }

    Column(modifier = Modifier.fillMaxSize()) {

        FilterRow {
            TraitDropdown(data.traits, trait, onTraitChange, Modifier.fillMaxWidth())
        }

        if (trait.kind == InsightTraitKind.OTHER) {
            InsightMessage(stringResource(R.string.field_insights_not_chartable))
            return@Column
        }

        val results = rememberOffMain(data, trait, groupings, unknownCollector) {
            rankGroupings(data, trait, groupings, unknownCollector)
        }

        if (results == null) ComputingIndicator() else GroupingRanking(trait, results, sort, onSortChange)
    }
}

@Composable
private fun GroupingRanking(
    trait: InsightTrait,
    results: List<GroupingResult>,
    sort: GroupSort,
    onSortChange: (GroupSort) -> Unit
) {
    val palette = LocalInsightColors.current
    var expanded by rememberSaveable(trait.id) { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = PaddingValues(8.dp)) {

        item {
            InsightSection(
                title = stringResource(R.string.field_insights_variation_title),
                settings = { SortSetting(sort, onSortChange) }
            ) {
                // Groupings and their groups are both capped, so the card lays them out together
                // rather than lazily.
                Column {
                    results.forEachIndexed { index, result ->
                        key(result.grouping.key) {
                            if (index > 0) HorizontalDivider(color = palette.gridline)
                            val open = expanded == result.grouping.key
                            GroupingRow(result, open) {
                                expanded = if (open) null else result.grouping.key
                            }
                            if (open) GroupingDetail(trait, result, sort)
                        }
                    }
                }
            }
        }
    }
}

/** One grouping: its name, its share as a bar, and how many groups it has. */
@Composable
private fun GroupingRow(result: GroupingResult, open: Boolean, onClick: () -> Unit) {
    val palette = LocalInsightColors.current
    val effect = result.effect

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = result.grouping.label,
                modifier = Modifier.weight(0.35f),
                style = AppTheme.typography.bodyStyle,
                color = AppTheme.colors.text.primary,
                fontWeight = if (open) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .weight(0.45f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.gridline)
            ) {
                if (effect != null && effect > 0.0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(effect.toFloat())
                            .fillMaxHeight()
                            .background(palette.series)
                    )
                }
            }
            Text(
                text = effect?.let { InsightFormat.percent(it * 100) } ?: "–",
                modifier = Modifier.weight(0.2f),
                style = AppTheme.typography.bodyStyle,
                color = AppTheme.colors.text.primary,
                maxLines = 1,
                textAlign = TextAlign.End
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                painter = painterResource(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = AppTheme.colors.surface.iconTint
            )
        }
        Text(
            text = pluralStringResource(
                R.plurals.field_insights_variation_groups,
                result.groupCount,
                InsightFormat.count(result.groupCount)
            ),
            style = axisTextStyle(),
            maxLines = 1
        )
    }
}

/** The groups of an opened grouping, side by side, in the order the card's setting asks for. */
@Composable
private fun GroupingDetail(trait: InsightTrait, result: GroupingResult, sort: GroupSort) {
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        val comparison = result.comparison
        when {
            comparison != null -> NumericGroups(trait, comparison, sort)
            result.categoryGroups.isNotEmpty() -> CategoryGroups(trait, result.categoryGroups, sort)
            else -> InsightNote(stringResource(R.string.field_insights_no_values))
        }
    }
}

@Composable
private fun NumericGroups(trait: InsightTrait, comparison: GroupComparison, sort: GroupSort) {
    val resources = LocalResources.current
    val format = { value: Double -> InsightFormat.traitValue(trait, value) }

    val groups = remember(comparison, sort) {
        when (sort) {
            GroupSort.VALUE -> comparison.groups.sortedByDescending { it.stats.mean }
            GroupSort.NAME -> InsightStats.sortLabels(comparison.groups.map { it.group })
                .let { order -> comparison.groups.sortedBy { order.indexOf(it.group) } }
        }
    }
    val domain = remember(comparison) { InsightStats.niceDomain(comparison.overall.min, comparison.overall.max, 4) }
    var selected by remember(comparison) { mutableStateOf<String?>(null) }

    AxisHeader(domain, format)

    groups.forEach { summary ->
        key(summary.group) {
            GroupRangeRow(
                summary = summary,
                domain = domain,
                overallMean = comparison.overall.mean,
                format = format,
                detail = if (summary.group != selected) null else resources.getString(
                    R.string.field_insights_group_readout,
                    InsightFormat.count(summary.stats.n),
                    format(summary.stats.mean),
                    format(summary.stats.median),
                    format(summary.stats.min),
                    format(summary.stats.max)
                ),
                onClick = { selected = if (selected == summary.group) null else summary.group }
            )
        }
    }
}

@Composable
private fun CategoryGroups(trait: InsightTrait, groups: List<GroupCategoryCounts>, sort: GroupSort) {
    val palette = LocalInsightColors.current
    val other = stringResource(R.string.field_insights_other)
    val colors = remember(trait, groups, palette) { CategoryColors(trait, groups.flatMap { it.counts.keys }.toSet(), palette) }

    // Sorting by value ranks groups by their share of the field's most common category.
    val leading = remember(groups) {
        groups.flatMap { it.counts.entries }
            .groupBy({ it.key }, { it.value })
            .maxByOrNull { (_, counts) -> counts.sum() }
            ?.key
    }
    val sorted = remember(groups, sort, leading) {
        when (sort) {
            GroupSort.VALUE -> groups.sortedByDescending { (it.counts[leading] ?: 0).toDouble() / it.total }
            GroupSort.NAME -> InsightStats.sortLabels(groups.map { it.group })
                .let { order -> groups.sortedBy { order.indexOf(it.group) } }
        }
    }
    var selected by remember(groups) { mutableStateOf<String?>(null) }

    SwatchLegend(
        colors.order.filterNot(colors::isOther).map { LegendItem(it, colors.colorOf(it)) } +
                (if (colors.hasOther) listOf(LegendItem(other, palette.other)) else emptyList())
    )

    sorted.forEach { group ->
        key(group.group) {
            GroupShareRow(
                group = group,
                colors = colors,
                detail = if (group.group != selected) null else colors.order
                    .filter { (group.counts[it] ?: 0) > 0 }
                    .joinToString(", ") {
                        val count = group.counts[it] ?: 0
                        "$it ${InsightFormat.count(count)} (${InsightFormat.percent(count * 100.0 / group.total)})"
                    },
                onClick = { selected = if (selected == group.group) null else group.group }
            )
        }
    }
}

/** The card's setting: the order of the groups within an opened grouping. */
@Composable
private fun SortSetting(sort: GroupSort, onSortChange: (GroupSort) -> Unit) {
    SettingsChoice(stringResource(R.string.field_insights_sort_by)) {
        ChoiceChips(
            options = listOf(
                GroupSort.VALUE to stringResource(R.string.field_insights_sort_value),
                GroupSort.NAME to stringResource(R.string.field_insights_sort_name)
            ),
            selected = sort,
            onSelect = onSortChange
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Computation
// ---------------------------------------------------------------------------------------------

/**
 * Every grouping measured against the trait, strongest first; those that can't be measured, such
 * as a field with a single collector, go last.
 *
 * Attributes describe the plot, so they are measured on one value per plot: counting a plot's
 * repeated measures as separate values would overstate how sure the comparison is. Collector and
 * day describe each observation, so those are measured as recorded.
 */
private fun rankGroupings(
    data: FieldInsightsData,
    trait: InsightTrait,
    groupings: List<Grouping>,
    unknownCollector: String
): List<GroupingResult> {

    val observations = data.observationsByTrait[trait.id].orEmpty()

    return groupings.map { grouping ->

        val plotGroup = data.attributes[grouping.label].orEmpty()
        val groupOfPlot = { unit: String -> plotGroup[unit]?.trim()?.ifEmpty { null } }
        val groupOfObservation = { observation: InsightObservation ->
            when (grouping.kind) {
                GroupingKind.ATTRIBUTE -> null
                GroupingKind.COLLECTOR -> observation.collector.ifBlank { unknownCollector }
                // ISO dates sort in date order as text.
                GroupingKind.DAY -> observation.collectedOn?.toString()
            }
        }

        if (trait.kind == InsightTraitKind.CATEGORICAL) {

            // Each plot's or observation's categories with its group; multicat values carry several.
            val sources: List<Pair<String, List<String>>> = if (grouping.kind == GroupingKind.ATTRIBUTE) {
                data.plotCategories[trait.id].orEmpty().mapNotNull { (unit, categories) ->
                    groupOfPlot(unit)?.let { it to categories }
                }
            } else {
                observations.mapNotNull { observation ->
                    groupOfObservation(observation)?.let { it to observation.categories }
                }
            }
            val groups = InsightStats.compareCategoryGroups(
                sources.flatMap { (group, categories) -> categories.map { group to it } }
            )

            GroupingResult(
                grouping = grouping,
                effect = InsightStats.categoryAssociation(groups),
                groupCount = groups.size,
                comparison = null,
                categoryGroups = groups
            )

        } else {

            val pairs = if (grouping.kind == GroupingKind.ATTRIBUTE) {
                data.plotNumeric[trait.id].orEmpty().mapNotNull { (unit, value) ->
                    groupOfPlot(unit)?.let { it to value }
                }
            } else {
                observations.mapNotNull { observation ->
                    val value = observation.numeric ?: return@mapNotNull null
                    groupOfObservation(observation)?.let { it to value }
                }
            }
            val comparison = InsightStats.compareGroups(pairs)

            GroupingResult(
                grouping = grouping,
                effect = comparison?.omegaSquared,
                groupCount = comparison?.groups?.size ?: 0,
                comparison = comparison,
                categoryGroups = emptyList()
            )
        }
    }.sortedWith(compareByDescending<GroupingResult> { it.effect != null }.thenByDescending { it.effect ?: 0.0 })
}

// ---------------------------------------------------------------------------------------------
// Group rows
// ---------------------------------------------------------------------------------------------

/** Tick labels lined up over the plotting column of the rows below. */
@Composable
private fun AxisHeader(domain: AxisDomain, format: (Double) -> String) {
    val measurer = rememberTextMeasurer()
    val style = axisTextStyle()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = rowPadding)
            .height(20.dp)
    ) {
        Spacer(modifier = Modifier.weight(LABEL_WEIGHT))
        Canvas(
            modifier = Modifier
                .weight(PLOT_WEIGHT)
                .fillMaxHeight()
        ) {
            var lastRight = Float.NEGATIVE_INFINITY
            domain.ticks.forEach { tick ->
                val layout = measurer.measure(format(tick), style)
                val x = fraction(tick, domain) * size.width
                val left = (x - layout.size.width / 2f).coerceIn(0f, max(0f, size.width - layout.size.width))
                if (left < lastRight + 4.dp.toPx()) return@forEach
                drawText(layout, topLeft = Offset(left, (size.height - layout.size.height) / 2f))
                lastRight = left + layout.size.width
            }
        }
        Spacer(modifier = Modifier.weight(VALUE_WEIGHT))
    }
}

/**
 * One group as a range strip: the whisker spans min to max, the box the middle half, with a tick
 * at the median and a dot at the mean. The vertical rule is the mean of all groups.
 */
@Composable
private fun GroupRangeRow(
    summary: GroupNumericSummary,
    domain: AxisDomain,
    overallMean: Double,
    format: (Double) -> String,
    detail: String?,
    onClick: () -> Unit
) {
    val palette = LocalInsightColors.current
    val stats = summary.stats

    GroupRow(
        label = summary.group,
        value = format(stats.mean),
        detail = detail,
        onClick = onClick
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val half = boxHeight.toPx() / 2f
            fun x(value: Double) = fraction(value, domain) * size.width

            domain.ticks.forEach { tick ->
                drawLine(palette.gridline, Offset(x(tick), 0f), Offset(x(tick), size.height), 1.dp.toPx())
            }
            drawLine(palette.ink.copy(alpha = 0.5f), Offset(x(overallMean), 0f), Offset(x(overallMean), size.height), 1.5.dp.toPx())

            drawLine(palette.other, Offset(x(stats.min), centerY), Offset(x(stats.max), centerY), 1.5.dp.toPx())

            val boxLeft = x(stats.q1)
            val boxWidth = max(x(stats.q3) - boxLeft, 1f)
            drawRect(palette.series.copy(alpha = 0.25f), Offset(boxLeft, centerY - half), Size(boxWidth, half * 2))
            drawRect(palette.series, Offset(boxLeft, centerY - half), Size(boxWidth, half * 2), style = Stroke(1.dp.toPx()))
            drawLine(palette.series, Offset(x(stats.median), centerY - half), Offset(x(stats.median), centerY + half), 2.dp.toPx())

            drawCircle(palette.surface, 5.dp.toPx(), Offset(x(stats.mean), centerY))
            drawCircle(palette.ink, 4.dp.toPx(), Offset(x(stats.mean), centerY))
        }
    }
}

/** One group as a full-width bar split by category share. */
@Composable
private fun GroupShareRow(
    group: GroupCategoryCounts,
    colors: CategoryColors,
    detail: String?,
    onClick: () -> Unit
) {
    GroupRow(
        label = group.group,
        value = "n = ${InsightFormat.count(group.total)}",
        detail = detail,
        onClick = onClick
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
        ) {
            val gap = 2.dp.toPx()
            var left = 0f
            colors.order.forEach { category ->
                val count = group.counts[category] ?: return@forEach
                val width = count.toFloat() / group.total * size.width
                drawRect(
                    colors.colorOf(category),
                    Offset(left, 0f),
                    Size(max(width - gap, 1f), size.height)
                )
                left += width
            }
        }
    }
}

/**
 * Label, plot and value columns shared by both kinds of group row. A tapped row is highlighted
 * and shows its [detail] underneath.
 */
@Composable
private fun GroupRow(
    label: String,
    value: String,
    detail: String?,
    onClick: () -> Unit,
    plot: @Composable () -> Unit
) {
    val selected = detail != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) AppTheme.colors.interactive.selectedItemBackground else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = rowPadding)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                modifier = Modifier
                    .weight(LABEL_WEIGHT)
                    .padding(end = 8.dp),
                style = AppTheme.typography.bodyStyle,
                color = AppTheme.colors.text.primary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End
            )
            Box(
                modifier = Modifier
                    .weight(PLOT_WEIGHT)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                plot()
            }
            Text(
                text = value,
                modifier = Modifier
                    .weight(VALUE_WEIGHT)
                    .padding(start = 8.dp),
                style = AppTheme.typography.bodyStyle,
                color = AppTheme.colors.text.secondary,
                maxLines = 1
            )
        }
        detail?.let {
            Text(
                text = it,
                modifier = Modifier.padding(bottom = 6.dp),
                style = AppTheme.typography.bodyStyle,
                color = AppTheme.colors.text.primary
            )
        }
    }
}

private fun fraction(value: Double, domain: AxisDomain): Float =
    if (domain.max == domain.min) 0.5f else ((value - domain.min) / (domain.max - domain.min)).toFloat()
