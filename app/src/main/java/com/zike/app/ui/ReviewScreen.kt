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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zike.app.core.produce.ProduceVerdict
import com.zike.app.core.srs.Rating

@Composable
fun ReviewScreen(
    state: UiState,
    onReveal: () -> Unit,
    onSpeak: () -> Unit,
    onCheckProduce: (String) -> Unit,
    onRate: (Rating) -> Unit,
    onRetire: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack) { Text("Back") }
            Text(
                if (state.reviewed > 0) "reviewed ${state.reviewed}" else "review",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val card = state.card
        if (card == null) {
            Spacer(Modifier.height(60.dp))
            Text("Nothing due right now.", fontSize = 20.sp, fontWeight = FontWeight.Medium)
            Text(
                if (state.reviewed > 0) "Reviewed ${state.reviewed} card(s)." else "Import a lecture to create cards.",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onBack) { Text("Home") }
            return@Column
        }

        // A listening card hides its answer text until reveal; showing the hanzi
        // would turn "did you understand the audio" into a reading question.
        val listening = card.skill == "listen"
        val producing = card.skill == "produce"

        // A produce card starts from the English gloss. Neither the hanzi nor
        // the pinyin may appear before the answer is checked.
        if (producing && !state.revealed) {
            var answer by rememberSaveable(card.cardId) { mutableStateOf("") }

            Spacer(Modifier.height(24.dp))
            Text(
                "produce",
                fontSize = 11.sp,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                card.gloss ?: "no gloss",
                fontSize = 28.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Type the pinyin. Tones are optional.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))

            OutlinedTextField(
                value = answer,
                onValueChange = { answer = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Pinyin") },
                placeholder = { Text("xuesheng") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { if (answer.isNotBlank()) onCheckProduce(answer) },
                ),
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { onCheckProduce(answer) },
                modifier = Modifier.fillMaxWidth(),
                enabled = answer.isNotBlank(),
            ) {
                Text("Check")
            }
            TextButton(onClick = onReveal) { Text("Show answer") }
            return@Column
        }

        Spacer(Modifier.height(24.dp))
        Text(card.skill, fontSize = 11.sp, letterSpacing = 2.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))

        if (listening && !state.revealed) {
            Text("?", fontSize = 56.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(14.dp))
            Button(onClick = onSpeak, modifier = Modifier.fillMaxWidth()) {
                Text("Play audio")
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (state.audioAvailable) {
                    "Listen, then show the answer."
                } else {
                    "No Chinese voice on this device — install one in Android's text-to-speech settings."
                },
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        } else {
            if (card.hanzi.isNotBlank()) {
                Text(card.hanzi, fontSize = 56.sp, fontWeight = FontWeight.Medium)
                TextButton(onClick = onSpeak) {
                    Text(if (listening) "Play again" else "Play audio")
                }
            } else {
                // Pinyin-only notes have nothing to show or speak; the answer
                // below is the reading itself.
                Text(
                    "pinyin only",
                    fontSize = 11.sp,
                    letterSpacing = 2.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(18.dp))

        if (!state.revealed) {
            Button(onClick = onReveal, modifier = Modifier.fillMaxWidth()) {
                Text("Show answer")
            }
        } else {
            if (producing) {
                state.produceVerdict?.let { verdict ->
                    Text(
                        verdict.message(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (verdict == ProduceVerdict.CORRECT) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }

            Text(card.pinyin, fontSize = 22.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                card.gloss ?: "no gloss",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Rating.entries.forEach { rating ->
                    Button(
                        onClick = { onRate(rating) },
                        modifier = Modifier.weight(1f),
                    ) { Text(rating.label(), fontSize = 12.sp) }
                }
            }

            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onRetire, modifier = Modifier.fillMaxWidth()) {
                Text("Retire this card")
            }
        }
    }
}

fun ProduceVerdict.message(): String = when (this) {
    ProduceVerdict.CORRECT -> "Correct."
    ProduceVerdict.TONES -> "Right syllables — check the tones."
    ProduceVerdict.WRONG -> "Not quite. The answer is below."
    ProduceVerdict.EMPTY -> "Type the pinyin first."
}

fun Rating.label(): String = when (this) {
    Rating.AGAIN -> "Again"
    Rating.HARD -> "Hard"
    Rating.GOOD -> "Good"
    Rating.EASY -> "Easy"
}
