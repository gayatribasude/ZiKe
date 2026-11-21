package com.zike.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zike.app.core.ingest.ValidatedWord
import com.zike.app.core.ingest.WordStatus

@Composable
fun PasteScreen(
    state: UiState,
    onPreview: (String) -> Unit,
    onImport: (String) -> Unit,
    onBack: () -> Unit,
    onFix: () -> Unit = {},
) {
    var text by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Paste notes", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text("Back") }
        }
        Text(
            "Markdown tables, tab-separated rows, hanzi lines, or `pinyin - meaning` " +
                "(juede - to think). Pinyin is optional when hanzi is present.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Actions sit above the box: a long paste must never push them below
        // the fold, because Import is the thing the learner came here to press.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onImport(text) },
                enabled = text.isNotBlank(),
                modifier = Modifier.weight(1f),
            ) { Text("Import") }
            OutlinedButton(onClick = { onPreview(text) }) { Text("Preview") }
        }

        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 220.dp),
            label = { Text("Lecture text") },
            placeholder = { Text("| 银行 | yínháng | bank |") },
        )

        state.error?.let { message ->
            Card(Modifier.fillMaxWidth()) {
                Text(
                    message,
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                )
            }
        }

        state.lastImport?.let { result ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (result.alreadyImported) {
                            "Already imported — nothing changed."
                        } else {
                            "Imported ${result.insertedWords} new · " +
                                "${result.updatedWords} known · " +
                                "${result.cardsCreated} cards created"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    if (result.skipped > 0) {
                        Text(
                            "${result.skipped} rows need review and were not added.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.pendingCount > 0) {
                        TextButton(onClick = onFix) {
                            Text(
                                if (state.pendingCount == 1) {
                                    "Fix the row"
                                } else {
                                    "Fix ${state.pendingCount} rows"
                                },
                            )
                        }
                    }
                }
            }
        }

        state.preview?.let { preview ->
            Text(
                "${preview.totalCandidates} rows · ${preview.items.size} words · " +
                    "${preview.duplicatesMerged} merged · ${preview.rejected} rejected",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WordStatus.entries.forEach { status ->
                    val count = preview.count(status)
                    if (count > 0) Text("${status.label()} $count", fontSize = 12.sp)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(preview.items) { word -> WordRow(word) }
            }
        }
    }
}

@Composable
private fun WordRow(word: ValidatedWord) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (word.hanzi.isBlank()) {
                    Text(word.forms.display, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "pinyin only",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(word.hanzi, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Text(
                        word.forms.display,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(word.gloss ?: "—", fontSize = 13.sp)
                Text(
                    word.status.label(),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (word.issues.isNotEmpty()) {
                Text(
                    word.issues.joinToString(", ") { it.name.lowercase().replace('_', ' ') },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

fun WordStatus.label(): String = when (this) {
    WordStatus.OK -> "ok"
    WordStatus.FIXED -> "fixed"
    WordStatus.UNVERIFIED -> "unverified"
    WordStatus.NEEDS_REVIEW -> "needs review"
    WordStatus.REJECTED -> "rejected"
}
