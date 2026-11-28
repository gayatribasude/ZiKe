package com.zike.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
        ScreenHeader(
            title = "Review",
            onBack = onBack,
            trailing = {
                if (state.reviewed > 0) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            "${state.reviewed} reviewed",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            },
        )

        val card = state.card
        if (card == null) {
            Spacer(Modifier.height(48.dp))
            Card(
                modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("All caught up", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (state.reviewed > 0) "You reviewed ${state.reviewed} card(s) this session."
                        else "Nothing is due right now. Import notes or practice from Words.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = onBack) { Text("Back to Home") }
                }
            }
            return@Column
        }

        val listening = card.skill == "listen"
        val producing = card.skill == "produce"

        Spacer(Modifier.height(16.dp))
        Card(
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ReviewSkillChip(skill = card.skill)
                if (card.skill != "produce" || state.revealed) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        skillHint(card.skill),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                if (producing && !state.revealed) {
                    var answer by rememberSaveable(card.cardId) { mutableStateOf("") }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        card.gloss ?: "no gloss",
                        fontSize = 30.sp,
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
                    Spacer(Modifier.height(20.dp))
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
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { onCheckProduce(answer) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = answer.isNotBlank(),
                    ) { Text("Check") }
                    TextButton(onClick = onReveal) { Text("Show answer") }
                } else {
                    Spacer(Modifier.height(20.dp))
                    if (listening && !state.revealed) {
                        Text("?", fontSize = 64.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onSpeak, modifier = Modifier.fillMaxWidth()) { Text("Play audio") }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (state.audioAvailable) "Listen, then show the answer."
                            else "No Chinese voice on this device — install one in Android's text-to-speech settings.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        if (card.hanzi.isNotBlank()) {
                            Text(card.hanzi, fontSize = 60.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                            TextButton(onClick = onSpeak) { Text(if (listening) "Play again" else "Play audio") }
                        } else {
                            Text(
                                "Pinyin only",
                                fontSize = 12.sp,
                                letterSpacing = 1.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    if (!state.revealed) {
                        Button(onClick = onReveal, modifier = Modifier.fillMaxWidth()) { Text("Show answer") }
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
                                Spacer(Modifier.height(12.dp))
                            }
                        }

                        Text(card.pinyin, fontSize = 24.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            card.gloss ?: "no gloss",
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(24.dp))

                        Text(
                            "How well did you recall it?",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Rating.entries.forEach { rating ->
                                val isAgain = rating == Rating.AGAIN
                                Button(
                                    onClick = { onRate(rating) },
                                    modifier = Modifier.weight(1f),
                                    colors = if (isAgain) ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ) else ButtonDefaults.buttonColors(),
                                ) { Text(rating.label(), fontSize = 12.sp) }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onRetire, modifier = Modifier.fillMaxWidth()) {
                            Text("Retire this card")
                        }
                    }
                }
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

@Composable
private fun ReviewSkillChip(skill: String) {
    val (label, container, content) = when (skill) {
        "listen" -> Triple("LISTEN", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        "produce" -> Triple("TYPE PINYIN", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        "read" -> Triple("READ", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        else -> Triple(skill.uppercase(), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(shape = MaterialTheme.shapes.small, color = container) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            color = content,
        )
    }
}

private fun skillHint(skill: String): String = when (skill) {
    "read" -> "See the word, recall its reading and meaning."
    "listen" -> "Hear the audio, recall the word."
    "produce" -> "See the English meaning, then type the pinyin reading."
    else -> skill.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}
