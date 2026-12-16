package com.eli.lan.ui.browser

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eli.lan.ui.TabViewModel
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffGlassIconButton

@Composable
fun FindInPageBar(tabViewModel: TabViewModel) {
    val current = tabViewModel.findCurrentMatch.intValue
    val total = tabViewModel.findTotalMatches.intValue
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StuffFloatingSearchBar(
            query = tabViewModel.findQuery.value,
            onQueryChange = { tabViewModel.findInPage(it) },
            placeholder = "Find in page...",
            modifier = Modifier.weight(1f),
            trailingContent = {
                Text(
                    text = if (total > 0) "$current/$total" else "0/0",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        )
        StuffGlassIconButton(
            icon = Icons.Rounded.KeyboardArrowUp,
            contentDescription = "Previous match",
            size = 42.dp,
            onClick = { tabViewModel.findNext(forward = false) }
        )
        StuffGlassIconButton(
            icon = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "Next match",
            size = 42.dp,
            onClick = { tabViewModel.findNext(forward = true) }
        )
        StuffGlassIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = "Close search",
            size = 42.dp,
            onClick = { tabViewModel.clearFindInPage() }
        )
    }
}
