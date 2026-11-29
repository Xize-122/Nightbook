package com.nazuna.nightbook.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.ui.NightInk
import java.time.LocalDate
import java.time.format.DateTimeParseException

@Composable
internal fun TodoDateChoices(today: LocalDate, date: String, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    val tomorrow = today.plusDays(1).toString()
    Text(
        text = if (date.isBlank()) "请选择日期" else "计划日期  $date",
        color = NightInk.muted,
        style = MaterialTheme.typography.labelSmall,
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(date == today.toString(), { onSelect(today.toString()) }, { Text("今天") })
        FilterChip(date == tomorrow, { onSelect(tomorrow) }, { Text("明天") })
        TextButton(onClick = {
            val initial = try {
                LocalDate.parse(date)
            } catch (_: DateTimeParseException) {
                today
            }
            DatePickerDialog(
                context,
                { _, year, month, day -> onSelect(LocalDate.of(year, month + 1, day).toString()) },
                initial.year, initial.monthValue - 1, initial.dayOfMonth,
            ).show()
        }) { Text("选日期") }
    }
}
