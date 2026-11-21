package com.zike.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
        Text(
            text = "HSK · personal",
            fontSize = 11.sp,
            letterSpacing = 2.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "字课 ZiKe",
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Paste a lecture, review what survives validation.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("words", state.wordCount, Modifier.weight(1f))
            Stat("due", state.dueCount, Modifier.weight(1f))
            Stat("retired", state.retiredCount, Modifier.weight(1f))
        }

        // Rows the validator refused are questions, not lost data. Keep them
        // one tap away instead of only in the import summary.
        if (state.pendingCount > 0) {
            OutlinedButton(onClick = onFix, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (state.pendingCount == 1) {
                        "1 row needs review"
                    } else {
                        "${state.pendingCount} rows need review"
                    },
                )
            }
        }

        if (state.lastImport != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Imported", fontWeight = FontWeight.Medium)
                    Text(
                        "${state.lastImport.insertedWords} new · " +
                            "${state.lastImport.updatedWords} known · " +
                            "${state.lastImport.cardsCreated} cards created" +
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
                        if (state.pendingCount > 0) {
                            OutlinedButton(onClick = onFix) { Text("Fix them") }
                        }
                        OutlinedButton(onClick = onDismissImport) { Text("Dismiss") }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Button(onClick = onPaste, modifier = Modifier.fillMaxWidth()) {
            Text("Paste lecture notes")
        }
        Button(
            onClick = onReview,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.ready,
        ) {
            Text(if (state.dueCount == 0) "Review (nothing due)" else "Review ${state.dueCount}")
        }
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
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(value.toString(), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(2.dp))
            }
        }
    }
}
