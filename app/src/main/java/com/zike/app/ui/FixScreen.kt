package com.zike.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import com.zike.app.core.ingest.PendingRow
import com.zike.app.core.ingest.humanName

/**
 * The shelf for rows the validator refused. Nothing here is scheduled; the
 * learner either fixes a row (it then goes through validation again) or
 * discards it. This exists so a typo in a pasted lecture never silently
 * disappears.
 */
@Composable
fun FixScreen(
    state: UiState,
    onFix: (PendingRow, String, String, String) -> Unit,
    onDiscard: (PendingRow) -> Unit,
    onBack: () -> Unit,
) {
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
            Text("Needs review", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text("Back") }
        }
        Text(
            "These rows were not imported. Fix a typo or tap a dictionary reading, then Add. " +
                "Leave pinyin blank to use the dictionary's own reading.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (state.pending.isEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Nothing to fix.", fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Text(
                "Every row was either imported or discarded.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onBack) { Text("Home") }
            return@Column
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.pending, key = { it.id }) { row ->
                PendingCard(
                    row = row,
                    error = state.pendingErrors[row.id],
                    onAdd = { hanzi, pinyin, gloss -> onFix(row, hanzi, pinyin, gloss) },
                    onDiscard = { onDiscard(row) },
                )
            }
        }
    }
}

@Composable
private fun PendingCard(
    row: PendingRow,
    error: String?,
    onAdd: (String, String, String) -> Unit,
    onDiscard: () -> Unit,
) {
    var hanzi by rememberSaveable(row.id) { mutableStateOf(row.hanzi) }
    var pinyin by rememberSaveable(row.id) { mutableStateOf(row.pinyinRaw) }
    var gloss by rememberSaveable(row.id) { mutableStateOf(row.gloss) }

    val where = if (row.lineNo > 0) "line ${row.lineNo} · " else ""
    val issues = row.issues.joinToString(", ") { it.humanName() }
    val header = listOf(row.hanzi, row.pinyinRaw)
        .filter { it.isNotBlank() }
        .joinToString(" · ")

    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "$where$issues",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (header.isNotBlank()) {
                Text(header, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            }
            if (row.gloss.isNotBlank()) {
                Text(
                    row.gloss,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (row.alternatives.isNotEmpty()) {
                Text(
                    "Dictionary readings",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    row.alternatives.forEach { reading ->
                        OutlinedButton(onClick = { pinyin = reading }) {
                            Text(reading, fontSize = 12.sp)
                        }
                    }
                }
            }

            FixField("Hanzi", hanzi) { hanzi = it }
            FixField("Pinyin", pinyin) { pinyin = it }
            FixField("Meaning", gloss) { gloss = it }

            if (error != null) {
                Text(
                    error,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { onAdd(hanzi, pinyin, gloss) },
                    modifier = Modifier.weight(1f),
                    enabled = hanzi.isNotBlank(),
                ) { Text("Add") }
                TextButton(onClick = onDiscard) { Text("Discard") }
            }
        }
    }
}

@Composable
private fun FixField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}
