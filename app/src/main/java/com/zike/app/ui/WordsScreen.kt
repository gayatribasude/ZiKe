package com.zike.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zike.app.core.srs.WordSummary
import java.time.Instant

/**
 * Everything the app knows, browsable. Search is a plain substring match on
 * hanzi, toneless pinyin or gloss — enough for a personal vocabulary.
 */
@Composable
fun WordsScreen(
    state: UiState,
    onSearch: (String) -> Unit,
    onOpen: (Long) -> Unit,
    onBack: () -> Unit,
    now: Instant = Instant.now(),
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
            Text("Words (${state.wordCount})", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text("Back") }
        }

        OutlinedTextField(
            value = state.wordQuery,
            onValueChange = onSearch,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Search hanzi, pinyin or meaning") },
            singleLine = true,
        )

        if (state.words.isEmpty()) {
            Text(
                if (state.wordQuery.isBlank()) {
                    "No words yet. Paste a lecture, then review the needs-review shelf."
                } else {
                    "Nothing matches “${state.wordQuery.trim()}”."
                },
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.words, key = { it.wordId }) { word ->
                WordRow(word, now) { onOpen(word.wordId) }
            }
        }
    }
}

@Composable
private fun WordRow(word: WordSummary, now: Instant, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    word.hanzi.ifBlank { word.pinyin },
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (word.hanzi.isBlank()) {
                    Text(
                        "pinyin only",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        word.pinyin,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(word.gloss ?: "—", fontSize = 13.sp)
            Text(
                skillLine(word, now),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun skillLine(word: WordSummary, now: Instant): String {
    if (word.activeSkills.isEmpty()) {
        return if (word.skills.isEmpty()) "no cards yet" else "all cards retired"
    }
    return word.activeSkills.joinToString(" · ") { progress ->
        "${skillName(progress.skill)} ${dueLabel(progress.dueAt, now)}"
    }
}
