package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.PieChartOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.PaymentDirection
import com.example.data.parser.FormatUtils
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.BudgetOverview
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class SpendingChartMode {
    SHARE,
    VS_LIMIT
}

data class SpendingSlice(
    val id: String,
    val label: String,
    val spentCents: Long,
    val limitCents: Long,
    val transactionCount: Int,
    val shareRatio: Float,
    val budgetRatio: Float,
    val icon: CategoryIcon,
    val color: CategoryColor,
    val isNavigableCategory: Boolean
)

data class SpendingSliceArc(
    val slice: SpendingSlice,
    val startAngleDeg: Float,
    val sweepAngleDeg: Float
)

data class SpendingSummaryChartData(
    val monthKey: String,
    val totalSpentCents: Long,
    val slices: List<SpendingSlice>,
    val arcs: List<SpendingSliceArc>
)

object SpendingChartCalculator {

    private const val UNCATEGORIZED_SLICE_ID = "__uncategorized__"

    fun buildChartData(overview: BudgetOverview): SpendingSummaryChartData {
        val knownCategoryIds = overview.categoryProgress.map { it.category.id }.toSet()
        val uncategorizedTxns = overview.monthTransactions.filter {
            it.resolvedDirection == PaymentDirection.OUTGOING && it.categoryId !in knownCategoryIds
        }
        val uncategorizedSpent = uncategorizedTxns.sumOf { it.amountCents }

        val activeCategorySpent = overview.categoryProgress.sumOf { it.spentCents }
        val totalSpent = (activeCategorySpent + uncategorizedSpent).coerceAtLeast(0L)

        val rawSlices = buildList {
            overview.categoryProgress.forEach { progress ->
                if (progress.spentCents > 0L || progress.limitCents > 0L) {
                    add(
                        SpendingSlice(
                            id = progress.category.id,
                            label = progress.category.name,
                            spentCents = progress.spentCents,
                            limitCents = progress.limitCents,
                            transactionCount = progress.transactionCount,
                            shareRatio = if (totalSpent > 0L) {
                                progress.spentCents.toFloat() / totalSpent.toFloat()
                            } else {
                                0f
                            },
                            budgetRatio = progress.ratio,
                            icon = progress.category.resolvedIcon,
                            color = progress.category.resolvedColor,
                            isNavigableCategory = true
                        )
                    )
                }
            }
            if (uncategorizedSpent > 0L) {
                add(
                    SpendingSlice(
                        id = UNCATEGORIZED_SLICE_ID,
                        label = "Other Expenses",
                        spentCents = uncategorizedSpent,
                        limitCents = 0L,
                        transactionCount = uncategorizedTxns.size,
                        shareRatio = if (totalSpent > 0L) {
                            uncategorizedSpent.toFloat() / totalSpent.toFloat()
                        } else {
                            0f
                        },
                        budgetRatio = 0f,
                        icon = CategoryIcon.PAYMENTS,
                        color = CategoryColor.SLATE,
                        isNavigableCategory = false
                    )
                )
            }
        }.sortedWith(
            compareByDescending<SpendingSlice> { it.spentCents }
                .thenByDescending { it.limitCents }
                .thenBy { it.label }
        )

        val positiveSlices = rawSlices.filter { it.spentCents > 0L }
        val arcs = computeArcs(positiveSlices)

        return SpendingSummaryChartData(
            monthKey = overview.monthKey,
            totalSpentCents = totalSpent,
            slices = rawSlices,
            arcs = arcs
        )
    }

    fun computeArcs(positiveSlices: List<SpendingSlice>): List<SpendingSliceArc> {
        if (positiveSlices.isEmpty()) return emptyList()
        val total = positiveSlices.sumOf { it.spentCents }.coerceAtLeast(1L)
        val gapDeg = if (positiveSlices.size > 1) 2.4f else 0f
        var cursorDeg = -90f
        return positiveSlices.mapIndexed { index, slice ->
            val rawSweep = (slice.spentCents.toFloat() / total.toFloat()) * 360f
            val sweep = if (positiveSlices.size == 1) {
                360f
            } else {
                (rawSweep - gapDeg).coerceAtLeast(1.5f)
            }
            val arc = SpendingSliceArc(
                slice = slice,
                startAngleDeg = cursorDeg,
                sweepAngleDeg = sweep
            )
            cursorDeg += if (index == positiveSlices.lastIndex) 0f else rawSweep
            arc
        }
    }

    fun hitTestArc(
        arcs: List<SpendingSliceArc>,
        tapOffset: Offset,
        center: Offset,
        innerRadiusPx: Float,
        outerRadiusPx: Float
    ): SpendingSlice? {
        if (arcs.isEmpty()) return null
        val dx = tapOffset.x - center.x
        val dy = tapOffset.y - center.y
        val distance = hypot(dx, dy)
        if (distance < innerRadiusPx || distance > outerRadiusPx) return null

        // atan2 gives [-180, 180] with 0 at 3 o'clock; convert so -90 (12 o'clock) maps cleanly
        var angleDeg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
        if (angleDeg < -90f) {
            angleDeg += 360f
        }
        return arcs.firstOrNull { arc ->
            val end = arc.startAngleDeg + arc.sweepAngleDeg
            angleDeg in arc.startAngleDeg..end
        }?.slice
    }

    fun formatSharePercent(shareRatio: Float): String {
        if (shareRatio <= 0f) return "0%"
        val pct = (shareRatio * 100f).roundToInt()
        return if (pct == 0) "<1%" else "$pct%"
    }
}

@Composable
fun MonthlySpendingSummaryChartCard(
    overview: BudgetOverview,
    onSelectCategoryForActivity: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val chartData = remember(overview) { SpendingChartCalculator.buildChartData(overview) }
    val spentSlices = remember(chartData) { chartData.slices.filter { it.spentCents > 0L } }

    var chartMode by remember { mutableStateOf(SpendingChartMode.SHARE) }
    var selectedSliceId by remember(overview.monthKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(chartData.slices) {
        if (selectedSliceId != null && chartData.slices.none { it.id == selectedSliceId }) {
            selectedSliceId = null
        }
    }

    val selectedSlice = remember(chartData, selectedSliceId) {
        chartData.slices.firstOrNull { it.id == selectedSliceId }
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("spending_summary_chart_card")
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.overview_spending_summary_title),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (spentSlices.isEmpty()) {
                            FormatUtils.formatMonthLabel(overview.monthKey)
                        } else {
                            val typeWord = if (spentSlices.size == 1) "expense type" else "expense types"
                            "${FormatUtils.formatMonthLabel(overview.monthKey)} • ${spentSlices.size} $typeWord"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            ChartModeToggle(
                mode = chartMode,
                onModeSelected = { chartMode = it }
            )

            Spacer(Modifier.height(16.dp))

            if (chartData.totalSpentCents <= 0L && chartData.slices.isEmpty()) {
                EmptySpendingChartState(monthKey = overview.monthKey)
            } else if (chartData.totalSpentCents <= 0L && chartMode == SpendingChartMode.SHARE) {
                EmptySpendingChartState(monthKey = overview.monthKey)
            } else {
                AnimatedContent(
                    targetState = chartMode,
                    label = "spending_chart_mode"
                ) { activeMode ->
                    when (activeMode) {
                        SpendingChartMode.SHARE -> {
                            DonutShareChartView(
                                chartData = chartData,
                                spentSlices = spentSlices,
                                selectedSlice = selectedSlice,
                                onToggleSelectSlice = { sliceId ->
                                    selectedSliceId = if (selectedSliceId == sliceId) null else sliceId
                                },
                                onOpenCategoryActivity = onSelectCategoryForActivity
                            )
                        }
                        SpendingChartMode.VS_LIMIT -> {
                            CategoryBudgetComparisonChartView(
                                slices = chartData.slices,
                                selectedSliceId = selectedSliceId,
                                onToggleSelectSlice = { sliceId ->
                                    selectedSliceId = if (selectedSliceId == sliceId) null else sliceId
                                },
                                onOpenCategoryActivity = onSelectCategoryForActivity
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartModeToggle(
    mode: SpendingChartMode,
    onModeSelected: (SpendingChartMode) -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChartModePill(
                label = stringResource(R.string.overview_chart_mode_share),
                icon = Icons.Rounded.DonutLarge,
                selected = mode == SpendingChartMode.SHARE,
                onClick = { onModeSelected(SpendingChartMode.SHARE) },
                testTag = "chart_mode_share_button",
                modifier = Modifier.weight(1f)
            )
            ChartModePill(
                label = stringResource(R.string.overview_chart_mode_budget),
                icon = Icons.Rounded.BarChart,
                selected = mode == SpendingChartMode.VS_LIMIT,
                onClick = { onModeSelected(SpendingChartMode.VS_LIMIT) },
                testTag = "chart_mode_budget_button",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ChartModePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DonutShareChartView(
    chartData: SpendingSummaryChartData,
    spentSlices: List<SpendingSlice>,
    selectedSlice: SpendingSlice?,
    onToggleSelectSlice: (String) -> Unit,
    onOpenCategoryActivity: (String?) -> Unit
) {
    val sweepProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 450),
        label = "donut_sweep"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val chartDescription = remember(chartData) {
        val breakdown = spentSlices.joinToString(", ") { slice ->
            "${slice.label} ${SpendingChartCalculator.formatSharePercent(slice.shareRatio)}"
        }
        "Monthly spending donut chart totalling ${FormatUtils.formatCents(chartData.totalSpentCents)}: $breakdown"
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(216.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(204.dp)
                    .semantics { contentDescription = chartDescription }
                    .testTag("spending_donut_canvas")
                    .pointerInput(chartData.arcs) {
                        detectTapGestures { offset ->
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val outerRadius = minOf(size.width, size.height).toFloat() / 2f
                            val strokePx = 28.dp.toPx()
                            val innerRadius = (outerRadius - strokePx * 1.45f).coerceAtLeast(0f)
                            val hit = SpendingChartCalculator.hitTestArc(
                                arcs = chartData.arcs,
                                tapOffset = offset,
                                center = center,
                                innerRadiusPx = innerRadius,
                                outerRadiusPx = outerRadius
                            )
                            if (hit != null) {
                                onToggleSelectSlice(hit.id)
                            }
                        }
                    }
            ) {
                val baseStrokeWidth = 26.dp.toPx()
                val selectedStrokeWidth = 33.dp.toPx()
                val padding = selectedStrokeWidth / 2f + 2.dp.toPx()
                val diameter = size.minDimension - padding * 2f
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)

                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = baseStrokeWidth)
                )

                val hasSelection = selectedSlice != null
                chartData.arcs.forEach { arc ->
                    val isSelected = selectedSlice?.id == arc.slice.id
                    val alpha = if (!hasSelection || isSelected) 1f else 0.34f
                    val strokeWidth = if (isSelected) selectedStrokeWidth else baseStrokeWidth
                    drawArc(
                        color = arc.slice.color.accent.copy(alpha = alpha),
                        startAngle = arc.startAngleDeg,
                        sweepAngle = arc.sweepAngleDeg * sweepProgress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 36.dp)
            ) {
                if (selectedSlice != null) {
                    Text(
                        text = selectedSlice.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = selectedSlice.color.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = FormatUtils.formatCents(selectedSlice.spentCents),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${SpendingChartCalculator.formatSharePercent(selectedSlice.shareRatio)} of spend",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Total Spent",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = FormatUtils.formatCents(chartData.totalSpentCents),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val topSlice = spentSlices.firstOrNull()
                    if (topSlice != null) {
                        Text(
                            text = "Top: ${topSlice.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (selectedSlice != null && selectedSlice.isNavigableCategory) {
            TextButton(
                onClick = { onOpenCategoryActivity(selectedSlice.id) },
                modifier = Modifier.testTag("chart_view_category_payments_button")
            ) {
                Text("View ${selectedSlice.label} payments")
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Spacer(Modifier.height(8.dp))
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            spentSlices.forEach { slice ->
                val isSelected = selectedSlice?.id == slice.id
                SpendingLegendRow(
                    slice = slice,
                    isSelected = isSelected,
                    onClick = { onToggleSelectSlice(slice.id) }
                )
            }
        }
    }
}

@Composable
private fun SpendingLegendRow(
    slice: SpendingSlice,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = if (isSelected) {
            slice.color.container.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("chart_legend_item_${slice.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(slice.color.accent)
            )
            Spacer(Modifier.width(10.dp))
            Icon(
                imageVector = slice.icon.icon,
                contentDescription = null,
                tint = slice.color.accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = slice.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (slice.transactionCount == 1) "1 payment" else "${slice.transactionCount} payments",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = CircleShape,
                color = slice.color.container
            ) {
                Text(
                    text = SpendingChartCalculator.formatSharePercent(slice.shareRatio),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = slice.color.accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = FormatUtils.formatCents(slice.spentCents),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun CategoryBudgetComparisonChartView(
    slices: List<SpendingSlice>,
    selectedSliceId: String?,
    onToggleSelectSlice: (String) -> Unit,
    onOpenCategoryActivity: (String?) -> Unit
) {
    val maxScaleCents = remember(slices) {
        slices.maxOfOrNull { maxOf(it.spentCents, it.limitCents) }?.coerceAtLeast(1L) ?: 1L
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("spending_bar_chart"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Actual spend vs. monthly limit per expense category",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        slices.forEach { slice ->
            val isSelected = selectedSliceId == slice.id
            val spentFraction by animateFloatAsState(
                targetValue = (slice.spentCents.toFloat() / maxScaleCents.toFloat()).coerceIn(0f, 1f),
                animationSpec = spring(stiffness = 280f),
                label = "bar_spent_${slice.id}"
            )
            val limitFraction = if (slice.limitCents > 0L) {
                (slice.limitCents.toFloat() / maxScaleCents.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val barColor = when {
                slice.limitCents > 0L && slice.spentCents > slice.limitCents -> MaterialTheme.colorScheme.error
                slice.limitCents > 0L && slice.budgetRatio >= 0.85f -> WarningAmber
                else -> slice.color.accent
            }
            val trackBg = MaterialTheme.colorScheme.surfaceContainerHigh
            val limitMarkerColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)

            Surface(
                onClick = { onToggleSelectSlice(slice.id) },
                shape = MaterialTheme.shapes.small,
                color = if (isSelected) slice.color.container.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("chart_bar_item_${slice.id}")
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = slice.icon.icon,
                                contentDescription = null,
                                tint = slice.color.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = slice.label,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (slice.limitCents > 0L) {
                                "${FormatUtils.formatCents(slice.spentCents)} / ${FormatUtils.formatCents(slice.limitCents)}"
                            } else {
                                FormatUtils.formatCents(slice.spentCents)
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                    ) {
                        val barHeight = 8.dp.toPx()
                        val barTop = (size.height - barHeight) / 2f
                        drawRoundRect(
                            color = trackBg,
                            topLeft = Offset(0f, barTop),
                            size = Size(size.width, barHeight),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(barHeight / 2f)
                        )
                        if (limitFraction > 0f) {
                            val limitWidth = (size.width * limitFraction).coerceAtLeast(barHeight)
                            drawRoundRect(
                                color = slice.color.container,
                                topLeft = Offset(0f, barTop),
                                size = Size(limitWidth, barHeight),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barHeight / 2f)
                            )
                        }
                        if (spentFraction > 0f) {
                            val spentWidth = (size.width * spentFraction).coerceAtLeast(barHeight)
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(0f, barTop),
                                size = Size(spentWidth, barHeight),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barHeight / 2f)
                            )
                        }
                        if (limitFraction > 0f) {
                            val markerX = (size.width * limitFraction).coerceIn(2f, size.width - 2f)
                            drawLine(
                                color = limitMarkerColor,
                                start = Offset(markerX, 0f),
                                end = Offset(markerX, size.height),
                                strokeWidth = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                            )
                        }
                    }

                    if (isSelected && slice.isNavigableCategory) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = "View payments →",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .clickable { onOpenCategoryActivity(slice.id) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySpendingChartState(monthKey: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.PieChartOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "No spending charted for ${FormatUtils.formatMonthLabel(monthKey)}",
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Add a payment or sync a UK bank alert/statement to visualize your category breakdown.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
