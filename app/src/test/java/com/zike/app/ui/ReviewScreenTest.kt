package com.zike.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.produce.ProduceVerdict
import com.zike.app.core.srs.Rating
import com.zike.app.core.srs.ReviewCard
import com.zike.app.core.srs.SrsCard
import com.zike.app.ui.theme.ZiKeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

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
        pinyinNum = "yin2 hang2",
    )

    private fun show(
        card: ReviewCard = this.card,
        revealed: Boolean = false,
        verdict: ProduceVerdict? = null,
        onReveal: () -> Unit = {},
        onSpeak: () -> Unit = {},
        onCheckProduce: (String) -> Unit = {},
        onRate: (Rating) -> Unit = {},
        onRetire: () -> Unit = {},
        onBack: () -> Unit = {},
    ) {
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(
                        screen = Screen.REVIEW,
                        card = card,
                        revealed = revealed,
                        produceVerdict = verdict,
                    ),
                    onReveal = onReveal,
                    onSpeak = onSpeak,
                    onCheckProduce = onCheckProduce,
                    onRate = onRate,
                    onRetire = onRetire,
                    onBack = onBack,
                )
            }
        }
    }

    @Test
    fun `hides the answer until asked`() {
        show()

        compose.onNodeWithText("银行").assertIsDisplayed()
        compose.onNodeWithText("yínháng").assertDoesNotExist()
        compose.onNodeWithText("Show answer").assertIsDisplayed()
    }

    @Test
    fun `revealed card shows pinyin, gloss and four ratings`() {
        show(revealed = true)

        compose.onNodeWithText("yínháng").assertIsDisplayed()
        compose.onNodeWithText("bank").assertIsDisplayed()
        listOf("Again", "Hard", "Good", "Easy").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
    }

    @Test
    fun `rating buttons report the chosen rating`() {
        var rated: Rating? = null
        show(revealed = true, onRate = { rated = it })

        compose.onNodeWithText("Good").performClick()
        assertEquals(Rating.GOOD, rated)
    }

    @Test
    fun `play button reports a speak request`() {
        var plays = 0
        show(onSpeak = { plays++ })

        compose.onNodeWithText("Play audio").performClick()
        assertEquals(1, plays)
    }

    @Test
    fun `reading card shows the hanzi without needing audio`() {
        show()

        compose.onNodeWithText("银行").assertIsDisplayed()
        compose.onNodeWithText("Play audio").assertIsDisplayed()
    }

    @Test
    fun `listening card hides the hanzi and plays audio instead`() {
        show(card = card.copy(skill = "listen"))

        compose.onNodeWithText("银行").assertDoesNotExist()
        compose.onNodeWithText("?").assertIsDisplayed()
        compose.onNodeWithText("Play audio").assertIsDisplayed()
    }

    @Test
    fun `listening card admits when the device has no Chinese voice`() {
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(
                        screen = Screen.REVIEW,
                        card = card.copy(skill = "listen"),
                        audioAvailable = false,
                    ),
                    onReveal = {},
                    onSpeak = {},
                    onCheckProduce = {},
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
        show(card = card.copy(skill = "listen"), revealed = true)

        compose.onNodeWithText("银行").assertIsDisplayed()
        compose.onNodeWithText("Play again").assertIsDisplayed()
    }

    @Test
    fun `produce card asks for pinyin from the gloss`() {
        show(card = card.copy(skill = "produce"))

        compose.onNodeWithText("bank").assertIsDisplayed()
        compose.onNodeWithText("银行").assertDoesNotExist()
        compose.onNodeWithText("yínháng").assertDoesNotExist()

        compose.onNode(hasSetTextAction()).performTextInput("yinhang")
        compose.onNodeWithText("Check").assertIsEnabled().performClick()
    }

    @Test
    fun `check reports the typed answer`() {
        var checked: String? = null
        show(card = card.copy(skill = "produce"), onCheckProduce = { checked = it })

        compose.onNode(hasSetTextAction()).performTextInput("yin hang")
        compose.onNodeWithText("Check").performClick()

        assertEquals("yin hang", checked)
    }

    @Test
    fun `correct produce answer is celebrated`() {
        show(
            card = card.copy(skill = "produce"),
            revealed = true,
            verdict = ProduceVerdict.CORRECT,
        )

        compose.onNodeWithText("Correct.").assertIsDisplayed()
        compose.onNodeWithText("银行").assertIsDisplayed()
        compose.onNodeWithText("yínháng").assertIsDisplayed()
    }

    @Test
    fun `wrong tone and wrong word read differently`() {
        show(
            card = card.copy(skill = "produce"),
            revealed = true,
            verdict = ProduceVerdict.TONES,
        )
        compose.onNodeWithText("Right syllables — check the tones.").assertIsDisplayed()
    }

    @Test
    fun `wrong produce answer points at the answer`() {
        show(
            card = card.copy(skill = "produce"),
            revealed = true,
            verdict = ProduceVerdict.WRONG,
        )
        compose.onNodeWithText("Not quite. The answer is below.").assertIsDisplayed()
    }

    @Test
    fun `a long gloss can be scrolled down to the check and reveal controls`() {
        show(
            card = card.copy(
                skill = "produce",
                gloss = "a deliberately long dictionary gloss ".repeat(12),
            ),
        )

        compose.onNodeWithText("Check").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Show answer").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `pinyin-only produce card shows its reading and skips audio`() {
        show(
            card = card.copy(
                skill = "produce",
                hanzi = "",
                pinyin = "yin hang",
                pinyinPlain = "yinhang",
                pinyinNum = "yin hang",
            ),
            revealed = true,
            verdict = ProduceVerdict.CORRECT,
        )

        compose.onNodeWithText("pinyin only").assertIsDisplayed()
        compose.onNodeWithText("yin hang").assertIsDisplayed()
        compose.onNodeWithText("Play again").assertDoesNotExist()
        compose.onNodeWithText("Play audio").assertDoesNotExist()
    }

    @Test
    fun `empty queue says so instead of showing a ghost card`() {
        compose.setContent {
            ZiKeTheme {
                ReviewScreen(
                    state = UiState(screen = Screen.REVIEW, card = null, reviewed = 2),
                    onReveal = {},
                    onSpeak = {},
                    onCheckProduce = {},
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
