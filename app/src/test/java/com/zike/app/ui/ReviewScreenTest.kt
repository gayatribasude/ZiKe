package com.zike.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.zike.app.core.srs.Rating
import com.zike.app.core.srs.ReviewCard
import com.zike.app.core.srs.SrsCard
import com.zike.app.ui.theme.ZiKeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.junit.Test

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReviewScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val card = ReviewCard(
        cardId = 1,
        wordId = 1,
        hanzi = "银行",
        pinyin = "yínháng",
        pinyinPlain = "yinhang",
        gloss = "bank",
        skill = "read",
        state = SrsCard(),
    )

    @Test
    fun `hides the answer until asked`() {
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = card),
                    onReveal = {},
                    onSpeak = {},
                    onRate = {},
                    onRetire = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("银行").assertIsDisplayed()
        compose.onNodeWithText("yínháng").assertDoesNotExist()
        compose.onNodeWithText("Show answer").assertIsDisplayed()
    }

    @Test
    fun `revealed card shows pinyin, gloss and four ratings`() {
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = card, revealed = true),
                    onReveal = {},
                    onSpeak = {},
                    onRate = {},
                    onRetire = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("yínháng").assertIsDisplayed()
        compose.onNodeWithText("bank").assertIsDisplayed()
        listOf("Again", "Hard", "Good", "Easy").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
    }

    @Test
    fun `rating buttons report the chosen rating`() {
        var rated: Rating? = null
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = card, revealed = true),
                    onReveal = {},
                    onSpeak = {},
                    onRate = { rated = it },
                    onRetire = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Good").performClick()
        assertEquals(Rating.GOOD, rated)
    }

    @Test
    fun `play button reports a speak request`() {
        var plays = 0
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = card),
                    onReveal = {},
                    onSpeak = { plays++ },
                    onRate = {},
                    onRetire = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Play audio").performClick()
        assertEquals(1, plays)
    }

    @Test
    fun `reading card shows the hanzi without needing audio`() {
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = card),
                    onReveal = {},
                    onSpeak = {},
                    onRate = {},
                    onRetire = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("银行").assertIsDisplayed()
        compose.onNodeWithText("Play audio").assertIsDisplayed()
    }

    @Test
    fun `listening card hides the hanzi and plays audio instead`() {
        val listen = card.copy(skill = "listen")
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = listen),
                    onReveal = {},
                    onSpeak = {},
                    onRate = {},
                    onRetire = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("银行").assertDoesNotExist()
        compose.onNodeWithText("?").assertIsDisplayed()
        compose.onNodeWithText("Play audio").assertIsDisplayed()
    }

    @Test
    fun `listening card admits when the device has no Chinese voice`() {
        val listen = card.copy(skill = "listen")
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(
                        screen = Screen.REVIEW,
                        card = listen,
                        audioAvailable = false,
                    ),
                    onReveal = {},
                    onSpeak = {},
                    onRate = {},
                    onRetire = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("No Chinese voice on this device — install one in Android's text-to-speech settings.")
            .assertIsDisplayed()
    }

    @Test
    fun `revealed listening card shows the word and offers a replay`() {
        val listen = card.copy(skill = "listen")
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = listen, revealed = true),
                    onReveal = {},
                    onSpeak = {},
                    onRate = {},
                    onRetire = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("银行").assertIsDisplayed()
        compose.onNodeWithText("Play again").assertIsDisplayed()
    }

    @Test
    fun `empty queue says so instead of showing a ghost card`() {
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = null, reviewed = 2),
                    onReveal = {},
                    onSpeak = {},
                    onRate = {},
                    onRetire = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Nothing due right now.").assertIsDisplayed()
        compose.onNodeWithText("Reviewed 2 card(s).").assertIsDisplayed()
    }
}
