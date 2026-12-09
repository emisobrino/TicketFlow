package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.RecurringBillReminder
import com.example.data.model.RecurringReminderStatus

@Composable
fun RecurringRemindersCard(
    reminders: List<RecurringBillReminder>,
    onQuickRegister: (RecurringBillReminder) -> Unit,
    onEditAndRegister: (RecurringBillReminder) -> Unit,
    modifier: Modifier = Modifier
) {
    if (reminders.isEmpty()) return

    val pendingCount = reminders.count { it.isPendingAction }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("recurring_reminders_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (reminders.any { it.status == RecurringReminderStatus.OVERDUE }) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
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
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EventRepeat,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.recurring_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (pendingCount > 0) {
                                "$pendingCount ${if (pendingCount == 1) "pendiente" else "pendientes"} este mes"
                            } else {
                                "Todos los vencimientos del mes al día"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = if (pendingCount > 0) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("recurring_pending_badge")
                ) {
                    Text(
                        text = if (pendingCount > 0) "$pendingCount pend." else "Al día",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (pendingCount > 0) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            reminders.forEachIndexed { index, reminder ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                RecurringReminderRow(
                    reminder = reminder,
                    onQuickRegister = { onQuickRegister(reminder) },
                    onEditAndRegister = { onEditAndRegister(reminder) }
                )
            }
        }
    }
}

@Composable
private fun RecurringReminderRow(
    reminder: RecurringBillReminder,
    onQuickRegister: () -> Unit,
    onEditAndRegister: () -> Unit
) {
    val statusColors = when (reminder.status) {
        RecurringReminderStatus.OVERDUE ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        RecurringReminderStatus.DUE_SOON ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        RecurringReminderStatus.UPCOMING ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        RecurringReminderStatus.REGISTERED_THIS_MONTH ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    }

    val dueSubtitle = when (reminder.status) {
        RecurringReminderStatus.REGISTERED_THIS_MONTH ->
            "${reminder.category.labelEs} • Día ${reminder.dueDayOfMonth}"
        RecurringReminderStatus.OVERDUE -> {
            val lateDays = -reminder.daysUntilDue
            "${reminder.category.labelEs} • Venció hace $lateDays ${if (lateDays == 1) "día" else "días"} (día ${reminder.effectiveDueDayThisMonth})"
        }
        RecurringReminderStatus.DUE_SOON -> {
            when (reminder.daysUntilDue) {
                0 -> "${reminder.category.labelEs} • Vence hoy (día ${reminder.effectiveDueDayThisMonth})"
                1 -> "${reminder.category.labelEs} • Vence mañana (día ${reminder.effectiveDueDayThisMonth})"
                else -> "${reminder.category.labelEs} • Vence en ${reminder.daysUntilDue} días"
            }
        }
        RecurringReminderStatus.UPCOMING ->
            "${reminder.category.labelEs} • Vence el día ${reminder.effectiveDueDayThisMonth}"
    }

    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recurring_item_${reminder.templateExpense.id}")
    ) {
        val useInlineActions = maxWidth >= 340.dp && fontScale <= 1.15f
        val infoSection: @Composable (Modifier) -> Unit = { sectionModifier ->
            Row(
                modifier = sectionModifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(reminder.category.accentColor().copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = reminder.category.icon(),
                        contentDescription = reminder.category.labelEs,
                        tint = reminder.category.accentColor(),
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = reminder.merchantName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            color = statusColors.first,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("recurring_status_${reminder.templateExpense.id}")
                        ) {
                            Text(
                                text = reminder.status.labelEs,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = statusColors.second,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = dueSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatCurrencyWithCode(reminder.estimatedAmount, reminder.currency),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        val actionSection: @Composable () -> Unit = {
            if (reminder.isPendingAction) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onEditAndRegister,
                        modifier = Modifier.testTag("recurring_edit_${reminder.templateExpense.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.recurring_edit_cd),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    FilledTonalButton(
                        onClick = onQuickRegister,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("recurring_register_${reminder.templateExpense.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddTask,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.recurring_register_action),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = reminder.status.labelEs,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(24.dp)
                        .testTag("recurring_done_${reminder.templateExpense.id}")
                )
            }
        }

        if (useInlineActions || !reminder.isPendingAction) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                infoSection(Modifier.weight(1f))
                actionSection()
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                infoSection(Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    actionSection()
                }
            }
        }
    }
}
