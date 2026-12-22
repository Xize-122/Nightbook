package com.nazuna.nightbook.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors

@Composable
internal fun BillItemTitleField(
    title: String,
    onChange: (String) -> Unit,
    dao: NightbookDao,
    modifier: Modifier = Modifier,
) {
    var frequent by remember(dao) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(dao) { frequent = dao.recentFrequentItemTitles() }
    OutlinedTextField(
        value = title,
        onValueChange = { onChange(it.take(80)) },
        label = { Text(stringResource(R.string.bill_item_title)) },
        placeholder = {
            Text(
                stringResource(R.string.bill_item_placeholder),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = nightTextFieldColors(BeerGold),
        modifier = modifier.fillMaxWidth(),
    )
    if (frequent.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            frequent.forEach { item ->
                val selected = title == item
                FilterChip(
                    selected = selected,
                    onClick = { onChange(item.take(80)) },
                    label = { Text(item.take(20), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    shape = RoundedCornerShape(10.dp),
                    colors = nightChipColors(BeerGold),
                    border = nightChipBorder(selected, BeerGold),
                )
            }
        }
    }
}

@Composable
internal fun merchantItemTitleSuggestion(dao: NightbookDao, merchant: String, enabled: Boolean): String {
    val name = merchant.trim()
    var suggestion by remember(dao, name, enabled) { mutableStateOf("") }
    LaunchedEffect(dao, name, enabled) {
        if (enabled && name.isNotEmpty()) suggestion = dao.latestItemTitleForMerchant(name).orEmpty()
    }
    return suggestion
}
