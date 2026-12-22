package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters

internal fun todoDateOr(date: String, fallback: LocalDate): LocalDate = try {
    LocalDate.parse(date)
} catch (_: DateTimeParseException) {
    fallback
}

@Composable
internal fun TodoDateChoices(today: LocalDate, date: String, onSelect: (String) -> Unit) {
    var customOpen by rememberSaveable { mutableStateOf(false) }
    val weekend = if (today.dayOfWeek == DayOfWeek.SUNDAY) today
    else today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
    val shortcuts = listOf(
        "今天" to today,
        "明天" to today.plusDays(1),
        "后天" to today.plusDays(2),
        "本周末" to weekend,
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "安排日期 · ${date.ifBlank { "请选择日期" }}",
            color = TextSecondary,
            style = MaterialTheme.typography.labelMedium,
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            shortcuts.forEach { (label, target) ->
                val isoDate = target.toString()
                val active = date == isoDate
                FilterChip(
                    selected = active,
                    onClick = { onSelect(isoDate) },
                    label = { Text(label) },
                    shape = RoundedCornerShape(10.dp),
                    colors = nightChipColors(NazunaViolet),
                    border = nightChipBorder(active, NazunaViolet),
                )
            }
            val customActive = date.isNotBlank() && shortcuts.none { it.second.toString() == date }
            FilterChip(
                selected = customActive,
                onClick = { customOpen = true },
                label = { Text("自选日期") },
                shape = RoundedCornerShape(10.dp),
                colors = nightChipColors(NazunaViolet),
                border = nightChipBorder(customActive, NazunaViolet),
            )
        }
    }
    if (customOpen) {
        NightDatePicker(todoDateOr(date, today), onDismiss = { customOpen = false }) {
            customOpen = false
            onSelect(it.toString())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NightDatePicker(initial: LocalDate, onDismiss: () -> Unit, onSelect: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = minOf(1, initial.year)..maxOf(9999, initial.year),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { millis ->
                        onSelect(Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate())
                    }
                },
                enabled = state.selectedDateMillis != null,
            ) { Text("确定", color = NazunaViolet) }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消", color = TextSecondary) } },
        colors = DatePickerDefaults.colors(containerColor = SurfaceElevated),
    ) {
        DatePicker(state = state)
    }
}
