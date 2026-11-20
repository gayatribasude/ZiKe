package com.zike.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zike.app.core.srs.Rating

@Composable
fun ReviewScreen(
    state: UiState,
    onReveal: () -> Unit,
    onRate: (Rating) -> Unit,
    onRetire: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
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

        Spacer(Modifier.height(24.dp))
        Text(card.skill, fontSize = 11.sp, letterSpacing = 2.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Text(card.hanzi, fontSize = 56.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(18.dp))

        if (!state.revealed) {
            Button(onClick = onReveal, modifier = Modifier.fillMaxWidth()) {
                Text("Show answer")
            }
        } else {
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

fun Rating.label(): String = when (this) {
    Rating.AGAIN -> "Again"
    Rating.HARD -> "Hard"
    Rating.GOOD -> "Good"
    Rating.EASY -> "Easy"
}
