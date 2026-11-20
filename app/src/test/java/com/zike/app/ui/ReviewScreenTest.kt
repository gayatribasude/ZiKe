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
    fun `empty queue says so instead of showing a ghost card`() {
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = null, reviewed = 2),
                    onReveal = {},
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
