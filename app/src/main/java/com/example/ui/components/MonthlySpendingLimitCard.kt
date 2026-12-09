package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.preferences.UserPreferences
import com.example.data.repository.ExpenseDataSupport
import com.example.ui.viewmodel.MonthlySpendingLimitStatus
import java.util.Locale

@Composable
fun MonthlySpendingLimitCard(
    status: MonthlySpendingLimitStatus,
    onUpdateLimit: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    var showEditDialog by remember { mutableStateOf(false) }

    val accentColor = when {
        status.isExceeded -> MaterialTheme.colorScheme.error
        status.isWarning -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }
    val statusContainerColor = when {
        status.isExceeded -> MaterialTheme.colorScheme.errorContainer
        status.isWarning -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val statusContentColor = when {
        status.isExceeded -> MaterialTheme.colorScheme.onErrorContainer
        status.isWarning -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val statusLabel = when {
        status.isExceeded -> stringResource(R.string.spending_limit_status_exceeded)
        status.isWarning -> stringResource(R.string.spending_limit_status_warning)
        else -> stringResource(R.string.spending_limit_status_ok)
    }

    val animatedFraction by animateFloatAsState(
        targetValue = status.clampedProgress,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "monthly_spending_limit_progress"
    )

    val monthLabel = remember(status.monthKey) {
        formatMonthLabel(status.monthKey.ifBlank { "ALL" })
    }

    val barDescription = remember(status, monthLabel, statusLabel) {
        "Límite mensual de $monthLabel: ${formatCurrencyWithCode(status.spentAmount, status.currency)} " +
            "de ${formatCurrencyWithCode(status.limitAmount, status.currency)}. " +
            "${status.percentageUsed} por ciento usado. Estado: $statusLabel."
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("monthly_spending_limit_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (status.isExceeded) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.22f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (status.isExceeded) 1.5.dp else 1.dp,
            color = if (status.isExceeded) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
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
                            .background(accentColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (status.isExceeded || status.isWarning) {
                                Icons.Rounded.WarningAmber
                            } else {
                                Icons.Rounded.AccountBalanceWallet
                            },
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.spending_limit_title),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Mes actual • $monthLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(
                    onClick = { showEditDialog = true },
                    modifier = Modifier.testTag("edit_monthly_limit_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.spending_limit_edit_cd),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (status.isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .testTag("monthly_spending_limit_loading")
                )
            } else if (status.errorMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("monthly_spending_limit_error")
                ) {
                    Text(
                        text = status.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = formatCurrencyWithCode(status.spentAmount, status.currency),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (status.isExceeded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("spending_limit_spent_amount")
                        )
                        Text(
                            text = "de ${formatCurrencyWithCode(status.limitAmount, status.currency)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("spending_limit_target_amount")
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        color = statusContainerColor,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("spending_limit_status_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TrendingUp,
                                contentDescription = null,
                                tint = statusContentColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${status.percentageUsed}%",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = statusContentColor,
                                modifier = Modifier.testTag("spending_limit_percentage")
                            )
                        }
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .semantics { contentDescription = barDescription }
                        .testTag("monthly_spending_limit_progress")
                ) {
                    val fillFraction = animatedFraction.coerceIn(0f, 1f)
                    if (fillFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fillFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(50))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            accentColor.copy(alpha = 0.85f),
                                            accentColor
                                        )
                                    )
                                )
                        )
                    }

                    // 80% caution threshold marker
                    Box(
                        modifier = Modifier
                            .offset(x = maxWidth * 0.8f)
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (status.isExceeded) {
                            "Excedido por ${formatCurrencyWithCode(status.exceededAmount, status.currency)}"
                        } else {
                            "Disponible: ${formatCurrencyWithCode(status.remainingAmount, status.currency)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (status.isExceeded) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (status.isExceeded) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("spending_limit_remaining_text")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                }

                if (status.otherCurrencyTotals.isNotEmpty()) {
                    val otherSummary = status.otherCurrencyTotals.entries
                        .sortedBy { it.key }
                        .joinToString(" • ") { (code, total) ->
                            formatCurrencyWithCode(total, code)
                        }
                    Text(
                        text = "Otros gastos en el mes (sin conversión): $otherSummary",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("spending_limit_other_currencies")
                    )
                }
            }
        }
    }

    if (showEditDialog) {
        MonthlyLimitEditDialog(
            currency = status.currency,
            currentLimit = status.limitAmount,
            onDismiss = { showEditDialog = false },
            onSave = { newLimit ->
                showEditDialog = false
                onUpdateLimit(newLimit)
            }
        )
    }
}

@Composable
private fun MonthlyLimitEditDialog(
    currency: String,
    currentLimit: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    val initialText = remember(currentLimit) {
        if (currentLimit % 1.0 == 0.0) {
            currentLimit.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", currentLimit)
        }
    }
    var limitText by remember(currentLimit) { mutableStateOf(initialText) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val errorMsg = stringResource(R.string.spending_limit_input_error)

    val quickPresets = remember(currency) {
        when (currency.uppercase(Locale.US)) {
            "UYU", "ARS", "MXN", "CLP", "COP" -> listOf(15_000.0, 25_000.0, 50_000.0, 80_000.0)
            else -> listOf(500.0, 1_000.0, 2_500.0, 5_000.0)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.spending_limit_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.spending_limit_dialog_subtitle, currency),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = limitText,
                    onValueChange = {
                        limitText = it
                        validationError = null
                    },
                    label = { Text(stringResource(R.string.spending_limit_input_label, currency)) },
                    singleLine = true,
                    isError = validationError != null,
                    supportingText = validationError?.let { msg -> { Text(msg) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("monthly_limit_input")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickPresets.forEach { preset ->
                        SuggestionChip(
                            onClick = {
                                limitText = preset.toLong().toString()
                                validationError = null
                            },
                            label = { Text(formatCurrencyWithCode(preset, currency)) },
                            modifier = Modifier.testTag("monthly_limit_preset_${preset.toLong()}")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = ExpenseDataSupport.parseDecimalAmount(limitText)
                    if (parsed == null || parsed <= 0.0 || parsed > UserPreferences.MAX_MONTHLY_SPENDING_LIMIT) {
                        validationError = errorMsg
                    } else {
                        onSave(parsed)
                    }
                },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_monthly_limit_button")
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
