package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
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
import com.example.data.model.CategoryBreakdown
import com.example.data.model.CurrencySummary
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseSummary
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

private data class DonutSliceGeometry(
    val breakdown: CategoryBreakdown,
    val startAngle: Float,
    val sweepAngle: Float,
    val color: Color
)

@Composable
fun CategoryDonutChartCard(
    currentMonthKey: String,
    currentMonthSummary: ExpenseSummary,
    selectedCategory: ExpenseCategory? = null,
    onCategoryClick: (ExpenseCategory) -> Unit,
    modifier: Modifier = Modifier,
    selectedCategories: Set<ExpenseCategory> = setOfNotNull(selectedCategory)
) {
    val nonEmptySummaries = remember(currentMonthSummary) {
        currentMonthSummary.currencySummaries.filter { cs ->
            cs.categories.isNotEmpty() && cs.totalSpent > 0.0
        }
    }
    var selectedCurrency by remember(nonEmptySummaries) {
        mutableStateOf(nonEmptySummaries.firstOrNull()?.currency.orEmpty())
    }
    val activeSummary: CurrencySummary? = remember(nonEmptySummaries, selectedCurrency) {
        nonEmptySummaries.firstOrNull { it.currency == selectedCurrency }
            ?: nonEmptySummaries.firstOrNull()
    }
    val monthLabel = remember(currentMonthKey) {
        formatMonthLabel(currentMonthKey.ifBlank { "ALL" })
    }
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("current_month_donut_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.dashboard_donut_title),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selectedCategories.isNotEmpty() && activeSummary != null) {
                        Text(
                            text = stringResource(R.string.dashboard_donut_clear_filter),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("current_month_donut_month_badge")
                ) {
                    Text(
                        text = monthLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (activeSummary == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .testTag("current_month_donut_empty"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PieChart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.dashboard_donut_empty, monthLabel),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.dashboard_donut_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                if (nonEmptySummaries.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        nonEmptySummaries.forEach { cs ->
                            FilterChip(
                                selected = cs.currency == activeSummary.currency,
                                onClick = { selectedCurrency = cs.currency },
                                label = { Text("${cs.currency} (${cs.receiptCount})") },
                                modifier = Modifier.testTag("donut_currency_chip_${cs.currency}")
                            )
                        }
                    }
                }

                val slices = remember(activeSummary, isDarkSurface) {
                    buildDonutSlices(activeSummary.categories, isDarkSurface)
                }

                var revealStarted by remember(activeSummary.currency, activeSummary.categories) {
                    mutableStateOf(false)
                }
                LaunchedEffect(activeSummary.currency, activeSummary.categories) {
                    revealStarted = true
                }
                val sweepProgress by animateFloatAsState(
                    targetValue = if (revealStarted) 1f else 0f,
                    animationSpec = tween(durationMillis = 520),
                    label = "donut_sweep_animation"
                )

                val selectedBreakdown = remember(activeSummary, selectedCategories) {
                    if (selectedCategories.size == 1) {
                        val single = selectedCategories.first()
                        activeSummary.categories.firstOrNull { it.category == single }
                    } else {
                        null
                    }
                }

                val chartDescription = remember(activeSummary, monthLabel) {
                    val details = activeSummary.categories.joinToString(", ") { item ->
                        "${item.category.labelEs}: ${(item.fraction * 100).roundToInt()} por ciento"
                    }
                    "Gráfico circular de gastos en $monthLabel en ${activeSummary.currency}. $details"
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(188.dp)
                            .semantics { contentDescription = chartDescription }
                            .testTag("current_month_donut_canvas"),
                        contentAlignment = Alignment.Center
                    ) {
                        val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(slices) {
                                    detectTapGestures { offset ->
                                        val center = Offset(size.width / 2f, size.height / 2f)
                                        val dx = offset.x - center.x
                                        val dy = offset.y - center.y
                                        val distance = hypot(dx, dy)
                                        val outerRadius = minOf(size.width, size.height) / 2f
                                        val innerRadius = outerRadius * 0.42f
                                        if (distance in innerRadius..outerRadius) {
                                            val rawDegrees = (atan2(dy, dx) * 180.0 / PI).toFloat()
                                            val clockAngle = (rawDegrees + 450f) % 360f
                                            val hit = slices.firstOrNull { slice ->
                                                clockAngle >= slice.startAngle &&
                                                    clockAngle <= slice.startAngle + slice.sweepAngle
                                            }
                                            if (hit != null) {
                                                onCategoryClick(hit.breakdown.category)
                                            }
                                        }
                                    }
                                }
                        ) {
                            val baseStroke = 26.dp.toPx()
                            val selectedStroke = 32.dp.toPx()
                            val inset = selectedStroke / 2f + 2.dp.toPx()
                            val arcSize = Size(
                                width = (size.width - inset * 2f).coerceAtLeast(0f),
                                height = (size.height - inset * 2f).coerceAtLeast(0f)
                            )
                            val topLeft = Offset(inset, inset)

                            drawArc(
                                color = trackColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = baseStroke)
                            )

                            val gapDegrees = if (slices.size > 1) 2.5f else 0f
                            slices.forEach { slice ->
                                val isSliceSelected = slice.breakdown.category in selectedCategories
                                val isDimmed = selectedCategories.isNotEmpty() && !isSliceSelected
                                val visibleSweep = (slice.sweepAngle - gapDegrees).coerceAtLeast(1f) * sweepProgress
                                drawArc(
                                    color = if (isDimmed) slice.color.copy(alpha = 0.32f) else slice.color,
                                    startAngle = slice.startAngle - 90f + (gapDegrees / 2f),
                                    sweepAngle = visibleSweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(
                                        width = if (isSliceSelected) selectedStroke else baseStroke,
                                        cap = StrokeCap.Butt
                                    )
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            if (selectedBreakdown != null) {
                                Text(
                                    text = selectedBreakdown.category.labelEs,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatCurrencyWithCode(selectedBreakdown.totalAmount, activeSummary.currency),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${(selectedBreakdown.fraction * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Text(
                                    text = "Total mes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatCurrencyWithCode(activeSummary.totalSpent, activeSummary.currency),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${activeSummary.receiptCount} ${if (activeSummary.receiptCount == 1) "recibo" else "recibos"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    slices.forEach { slice ->
                        val item = slice.breakdown
                        val isSelected = item.category in selectedCategories
                        val pct = (item.fraction * 100).roundToInt()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else Color.Transparent
                                )
                                .clickable { onCategoryClick(item.category) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("donut_legend_row_${item.category.name}"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(slice.color)
                                )
                                Icon(
                                    imageVector = item.category.icon(),
                                    contentDescription = item.category.labelEs,
                                    tint = slice.color,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = item.category.labelEs,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatCurrencyWithCode(item.totalAmount, activeSummary.currency),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildDonutSlices(
    categories: List<CategoryBreakdown>,
    isDarkSurface: Boolean
): List<DonutSliceGeometry> {
    val positive = categories.filter { it.totalAmount > 0.0 }
    if (positive.isEmpty()) return emptyList()
    val totalFraction = positive.sumOf { it.fraction.toDouble() }.coerceAtLeast(0.0001)
    var currentAngle = 0f
    return positive.mapIndexed { index, breakdown ->
        val sweep = if (index == positive.lastIndex) {
            (360f - currentAngle).coerceAtLeast(0f)
        } else {
            ((breakdown.fraction / totalFraction.toFloat()) * 360f).coerceAtLeast(0f)
        }
        val slice = DonutSliceGeometry(
            breakdown = breakdown,
            startAngle = currentAngle,
            sweepAngle = sweep,
            color = breakdown.category.chartColor(isDarkSurface)
        )
        currentAngle += sweep
        slice
    }
}

fun ExpenseCategory.chartColor(isDarkSurface: Boolean): Color = when (this) {
    ExpenseCategory.FUEL -> if (isDarkSurface) Color(0xFFFFBA63) else Color(0xFFD97706)
    ExpenseCategory.TOOLS -> if (isDarkSurface) Color(0xFF7EC8E3) else Color(0xFF285F75)
    ExpenseCategory.MEALS -> if (isDarkSurface) Color(0xFFFF8A65) else Color(0xFFC2410C)
    ExpenseCategory.TRANSPORT -> if (isDarkSurface) Color(0xFFA5B4FC) else Color(0xFF4F46E5)
    ExpenseCategory.SERVICES -> if (isDarkSurface) Color(0xFF5EEAD4) else Color(0xFF0F766E)
    ExpenseCategory.RENT -> if (isDarkSurface) Color(0xFFC4B5FD) else Color(0xFF7C3AED)
    ExpenseCategory.COMMON_EXPENSES -> if (isDarkSurface) Color(0xFF7DD3FC) else Color(0xFF0284C7)
    ExpenseCategory.CLOTHING -> if (isDarkSurface) Color(0xFFF9A8D4) else Color(0xFFDB2777)
    ExpenseCategory.TECHNOLOGY -> if (isDarkSurface) Color(0xFF93C5FD) else Color(0xFF2563EB)
    ExpenseCategory.CARD_PAYMENT -> if (isDarkSurface) Color(0xFFFDA4AF) else Color(0xFFBE123C)
    ExpenseCategory.OTHER -> if (isDarkSurface) Color(0xFFB8C5BD) else Color(0xFF57606A)
}
