package com.eli.lan.ui.browser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.eli.lan.ui.TabViewModel

@Composable
fun FindInPageBar(tabViewModel: TabViewModel) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = tabViewModel.findQuery.value,
                onValueChange = { tabViewModel.findInPage(it) },
                placeholder = { Text("Find in page...") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                shape = RoundedCornerShape(16.dp)
            )

            Spacer(modifier = Modifier.width(8.dp))

            val current = tabViewModel.findCurrentMatch.intValue
            val total = tabViewModel.findTotalMatches.intValue
            Text(
                text = if (total > 0) "$current/$total" else "0/0",
                style = MaterialTheme.typography.labelMedium
            )

            IconButton(onClick = { tabViewModel.findNext(forward = false) }) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
            }

            IconButton(onClick = { tabViewModel.findNext(forward = true) }) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
            }

            IconButton(onClick = { tabViewModel.clearFindInPage() }) {
                Icon(Icons.Default.Close, contentDescription = "Close search")
            }
        }
    }
}
