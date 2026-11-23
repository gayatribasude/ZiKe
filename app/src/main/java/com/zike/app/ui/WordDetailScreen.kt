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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zike.app.core.srs.SkillProgress
import com.zike.app.core.srs.WordSummary
import java.time.Instant
import kotlin.math.roundToInt

/**
 * One word in full: reading, meaning, and the scheduling state of every card.
 * Also the one place that can start practice when nothing is due — otherwise
 * "0 due" would be a dead end with words sitting in the database.
 */
@Composable
fun WordDetailScreen(
    state: UiState,
    onPractice: () -> Unit,
    onBack: () -> Unit,
    onSaveGloss: (String) -> Unit = {},
    onEditWord: (String, String, String) -> Unit = { _, _, _ -> },
    now: Instant = Instant.now(),
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Word", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text("Back") }
        }

        val word = state.word
        if (word == null) {
            Text(
                "That word is no longer available.",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }

        Spacer(Modifier.height(8.dp))
        Headword(word)

        var editing by remember(word.wordId) { mutableStateOf(false) }
        var hanziDraft by remember(word.wordId) { mutableStateOf(word.hanzi) }
        var pinyinDraft by remember(word.wordId) { mutableStateOf(word.pinyin) }
        var glossDraft by remember(word.wordId) { mutableStateOf(word.gloss.orEmpty()) }

        if (editing) {
            OutlinedTextField(
                value = hanziDraft,
                onValueChange = { hanziDraft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Hanzi (leave empty for pinyin-only)") },
                singleLine = true,
            )
            OutlinedTextField(
                value = pinyinDraft,
                onValueChange = { pinyinDraft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Pinyin") },
                singleLine = true,
            )
            OutlinedTextField(
                value = glossDraft,
                onValueChange = { glossDraft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Meaning") },
                minLines = 1,
                maxLines = 4,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    onEditWord(hanziDraft, pinyinDraft, glossDraft)
                    editing = false
                }) { Text("Save") }
                OutlinedButton(onClick = {
                    hanziDraft = word.hanzi
                    pinyinDraft = word.pinyin
                    glossDraft = word.gloss.orEmpty()
                    editing = false
                }) { Text("Cancel") }
            }
        } else {
            Text(
                word.gloss?.ifBlank { null } ?: "No meaning yet",
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = {
                hanziDraft = word.hanzi
                pinyinDraft = word.pinyin
                glossDraft = word.gloss.orEmpty()
                editing = true
            }) { Text("Edit word") }
        }

        Text(
            "status: ${word.status}",
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))
        Text("Cards", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (word.skills.isEmpty()) {
            Text(
                "No cards yet. Cards are created at import; restart the app to backfill old words.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            word.skills.forEach { progress -> SkillRow(progress, now) }
        }

        Spacer(Modifier.height(8.dp))
        val live = word.activeSkills.size
        val due = word.dueCount(now)
        Button(
            onClick = onPractice,
            modifier = Modifier.fillMaxWidth(),
            enabled = live > 0,
        ) {
            Text(
                when {
                    live == 0 -> "No active cards"
                    due == 0 -> "Practice all $live cards"
                    due == 1 -> "Review 1 due card"
                    else -> "Review $due due cards"
                },
            )
        }
        when {
            live > 0 && due == 0 -> Text(
                "Nothing is due yet. Practising ahead still updates the schedule.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            live == 0 && word.skills.isNotEmpty() -> Text(
                "All cards are retired. Restore one from the retired shelf.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Headword(word: WordSummary) {
    if (word.hanzi.isNotBlank()) {
        Text(word.hanzi, fontSize = 56.sp, fontWeight = FontWeight.Medium)
        Text(word.pinyin, fontSize = 18.sp)
    } else {
        Text(word.pinyin, fontSize = 34.sp, fontWeight = FontWeight.Medium)
        Text(
            "pinyin only",
            fontSize = 11.sp,
            letterSpacing = 2.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SkillRow(progress: SkillProgress, now: Instant) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    skillName(progress.skill),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "${phaseName(progress.phase)} · ${progress.reps} reviews · " +
                        "${progress.lapses} lapses",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (progress.suspended) "retired" else dueLabel(progress.dueAt, now),
                    fontSize = 13.sp,
                )
                progress.stability?.let {
                    Text(
                        "S ${it.roundToInt()}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
