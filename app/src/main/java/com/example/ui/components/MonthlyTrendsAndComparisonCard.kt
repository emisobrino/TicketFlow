package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CurrencyTrendsData
import java.util.Locale
import kotlin.math.abs

@Composable
fun MonthlyTrendsAndComparisonCard(
    currencyTrends: List<CurrencyTrendsData>,
    modifier: Modifier = Modifier
) {
    if (currencyTrends.isEmpty()) return

    var selectedCurrency by remember(currencyTrends) {
        mutableStateOf(currencyTrends.first().currency)
    }
    val activeTrend = remember(currencyTrends, selectedCurrency) {
        currencyTrends.firstOrNull { it.currency == selectedCurrency } ?: currencyTrends.first()
    }

    var selectedMonthKey by remember(activeTrend.currency, activeTrend.lastSixMonths) {
        mutableStateOf(activeTrend.lastSixMonths.lastOrNull()?.monthKey.orEmpty())
    }
    val selectedPoint = remember(activeTrend.lastSixMonths, selectedMonthKey) {
        activeTrend.lastSixMonths.firstOrNull { it.monthKey == selectedMonthKey }
            ?: activeTrend.lastSixMonths.lastOrNull()
    }

    val comparison = activeTrend.comparison

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("monthly_trends_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BarChart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.trends_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.trends_month_vs_prev),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = activeTrend.currency,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (currencyTrends.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    currencyTrends.forEach { trend ->
                        FilterChip(
                            selected = trend.currency == activeTrend.currency,
                            onClick = { selectedCurrency = trend.currency },
                            label = { Text(trend.currency) },
                            modifier = Modifier.testTag("trends_currency_chip_${trend.currency}")
                        )
                    }
                }
            }

            // Month-over-month comparison tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ComparisonMonthTile(
                    title = formatMonthLabel(comparison.currentMonthKey),
                    amountText = formatCurrencyWithCode(comparison.currentMonthTotal, comparison.currency),
                    subtitle = "${comparison.currentReceiptCount} ${if (comparison.currentReceiptCount == 1) "recibo" else "recibos"}",
                    highlighted = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("trends_current_month_tile")
                )
                ComparisonMonthTile(
                    title = formatMonthLabel(comparison.previousMonthKey),
                    amountText = formatCurrencyWithCode(comparison.previousMonthTotal, comparison.currency),
                    subtitle = "${comparison.previousReceiptCount} ${if (comparison.previousReceiptCount == 1) "recibo" else "recibos"}",
                    highlighted = false,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("trends_previous_month_tile")
                )
            }

            // Variation badge
            val isIncrease = comparison.deltaAmount > 0.01
            val isDecrease = comparison.deltaAmount < -0.01
            val deltaContainer = when {
                isIncrease -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                isDecrease -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            val deltaContent = when {
                isIncrease -> MaterialTheme.colorScheme.onErrorContainer
                isDecrease -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val deltaIcon = when {
                isIncrease -> Icons.AutoMirrored.Rounded.TrendingUp
                isDecrease -> Icons.AutoMirrored.Rounded.TrendingDown
                else -> Icons.AutoMirrored.Rounded.TrendingFlat
            }
            val sign = if (comparison.deltaAmount > 0.0) "+" else if (comparison.deltaAmount < 0.0) "-" else ""
            val pctText = comparison.deltaPercentage?.let { pct ->
                val pctSign = if (pct > 0.0) "+" else ""
                " ($pctSign${String.format(Locale.US, "%.1f", pct)}%)"
            } ?: if (comparison.currentMonthTotal > 0.0) " (sin base previa)" else ""

            Surface(
                color = deltaContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("trends_delta_banner")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = deltaIcon,
                            contentDescription = null,
                            tint = deltaContent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Variación: $sign${formatCurrencyWithCode(abs(comparison.deltaAmount), comparison.currency)}$pctText",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = deltaContent
                        )
                    }
                    comparison.topCategoryDelta?.let { topCat ->
                        val catSign = if (topCat.deltaAmount >= 0.0) "+" else "-"
                        Text(
                            text = "Mayor cambio: ${topCat.category.labelEs} ($catSign${formatCurrencyWithCode(abs(topCat.deltaAmount), comparison.currency)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = deltaContent,
                            modifier = Modifier.testTag("trends_top_category_delta")
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                text = stringResource(R.string.trends_six_months_title),
                style = MaterialTheme.typography.titleSmall
            )

            // 6-Month Bar + Trend Line Chart
            val primaryColor = MaterialTheme.colorScheme.primary
            val mutedBarColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            val trendLineColor = MaterialTheme.colorScheme.secondary
            val trackLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            val nodeInnerColor = MaterialTheme.colorScheme.surface

            val maxAmount = remember(activeTrend.lastSixMonths) {
                activeTrend.lastSixMonths.maxOfOrNull { it.totalAmount }?.takeIf { it > 0.0 } ?: 1.0
            }
            val chartDescription = remember(activeTrend) {
                val points = activeTrend.lastSixMonths.joinToString(", ") {
                    "${it.shortLabel}: ${formatCurrencyWithCode(it.totalAmount, activeTrend.currency)}"
                }
                "Tendencia de gasto de los últimos 6 meses en ${activeTrend.currency}. $points"
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .semantics { contentDescription = chartDescription }
                    .testTag("monthly_trends_chart_canvas")
            ) {
                val count = activeTrend.lastSixMonths.size.coerceAtLeast(1)
                val slotWidth = size.width / count
                val barWidth = (slotWidth * 0.44f).coerceIn(12.dp.toPx(), 34.dp.toPx())
                val topPad = 12.dp.toPx()
                val bottomPad = 10.dp.toPx()
                val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                val baselineY = size.height - bottomPad

                // Baseline & mid guide
                drawLine(
                    color = trackLineColor,
                    start = Offset(0f, baselineY),
                    end = Offset(size.width, baselineY),
                    strokeWidth = 1.dp.toPx()
                )
                drawLine(
                    color = trackLineColor.copy(alpha = 0.45f),
                    start = Offset(0f, topPad + chartHeight * 0.5f),
                    end = Offset(size.width, topPad + chartHeight * 0.5f),
                    strokeWidth = 1.dp.toPx()
                )

                val linePoints = mutableListOf<Offset>()
                activeTrend.lastSixMonths.forEachIndexed { idx, point ->
                    val centerX = slotWidth * idx + slotWidth / 2f
                    val ratio = (point.totalAmount / maxAmount).toFloat().coerceIn(0f, 1f)
                    val barHeight = if (point.totalAmount > 0.0) {
                        (chartHeight * ratio).coerceAtLeast(6.dp.toPx())
                    } else {
                        2.dp.toPx()
                    }
                    val barTop = baselineY - barHeight
                    val isSelected = point.monthKey == selectedPoint?.monthKey

                    drawRoundRect(
                        color = if (isSelected) primaryColor else mutedBarColor,
                        topLeft = Offset(centerX - barWidth / 2f, barTop),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                    linePoints.add(Offset(centerX, barTop))
                }

                if (linePoints.size > 1) {
                    val path = Path().apply {
                        moveTo(linePoints.first().x, linePoints.first().y)
                        for (i in 1 until linePoints.size) {
                            lineTo(linePoints[i].x, linePoints[i].y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = trendLineColor,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                linePoints.forEachIndexed { idx, center ->
                    val isSelected = activeTrend.lastSixMonths[idx].monthKey == selectedPoint?.monthKey
                    drawCircle(
                        color = trendLineColor,
                        radius = if (isSelected) 5.dp.toPx() else 3.5.dp.toPx(),
                        center = center
                    )
                    drawCircle(
                        color = nodeInnerColor,
                        radius = if (isSelected) 2.dp.toPx() else 1.5.dp.toPx(),
                        center = center
                    )
                }
            }

            // Clickable month labels for inspecting each bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                activeTrend.lastSixMonths.forEach { point ->
                    val isSelected = point.monthKey == selectedPoint?.monthKey
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                else MaterialTheme.colorScheme.surface
                            )
                            .clickable { selectedMonthKey = point.monthKey }
                            .padding(vertical = 8.dp, horizontal = 2.dp)
                            .testTag("trend_month_button_${point.monthKey}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = point.shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }

            selectedPoint?.let { point ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("trends_selected_month_pill")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${formatMonthLabel(point.monthKey)} • ${point.receiptCount} ${if (point.receiptCount == 1) "recibo" else "recibos"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatCurrencyWithCode(point.totalAmount, activeTrend.currency),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonMonthTile(
    title: String,
    amountText: String,
    subtitle: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = amountText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
