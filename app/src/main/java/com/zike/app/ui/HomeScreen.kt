package com.zike.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeScreen(
    state: UiState,
    onPaste: () -> Unit,
    onReview: () -> Unit,
    onRetired: () -> Unit,
    onDismissImport: () -> Unit,
    onFix: () -> Unit = {},
    onWords: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "字课",
                fontSize = 34.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "ZiKe · your HSK vocabulary",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (state.dueCount > 0) "${state.dueCount} card${if (state.dueCount == 1) "" else "s"} due"
                    else "You're caught up",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (state.dueCount > 0) "Ready when you are." else "Nothing due now. Practice words or paste lecture notes.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onReview, enabled = state.ready, modifier = Modifier.weight(1f)) {
                        Text(if (state.dueCount == 0) "Practice" else "Review now")
                    }
                    OutlinedButton(onClick = onPaste, modifier = Modifier.weight(1f)) {
                        Text("Paste lecture notes")
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Words", state.wordCount, Modifier.weight(1f))
            Stat("Due", state.dueCount, Modifier.weight(1f))
            Stat("Needs review", state.pendingCount, Modifier.weight(1f))
        }

        if (state.pendingCount > 0) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Rows need review", fontWeight = FontWeight.Medium)
                        Text(
                            "${state.pendingCount} row${if (state.pendingCount == 1) "" else "s"} couldn't be imported safely.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onFix) { Text("Fix") }
                }
            }
        }

        if (state.lastImport != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Last import", fontWeight = FontWeight.Medium)
                    Text(
                        "${state.lastImport.insertedWords} new · " +
                            "${state.lastImport.updatedWords} known · " +
                            "${state.lastImport.cardsCreated} cards" +
                            if (state.lastImport.skipped > 0) " · ${state.lastImport.skipped} need review" else "",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.lastImport.alreadyImported) {
                        Text(
                            "This exact paste was already imported — nothing changed.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.lastImport.skipped > 0 && state.pendingCount > 0) {
                            TextButton(onClick = onFix) { Text("Fix them") }
                        }
                        TextButton(onClick = onDismissImport) { Text("Dismiss") }
                    }
                }
            }
        }

        Text("Library", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onWords, modifier = Modifier.fillMaxWidth()) {
            Text("Browse words (${state.wordCount})")
        }
        OutlinedButton(onClick = onRetired, modifier = Modifier.fillMaxWidth()) {
            Text("Retired shelf (${state.retiredCount})")
        }
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Backup & settings")
        }

        if (!state.ready) {
            Text(
                "Preparing dictionary…",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(value.toString(), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(
                label,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
