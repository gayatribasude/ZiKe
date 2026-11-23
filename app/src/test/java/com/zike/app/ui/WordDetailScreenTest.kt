package com.zike.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.srs.Phase
import com.zike.app.core.srs.SkillProgress
import com.zike.app.core.srs.WordSummary
import com.zike.app.ui.theme.ZiKeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WordDetailScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun word(gloss: String? = "student") = WordSummary(
        wordId = 1,
        hanzi = "学生",
        pinyin = "xuésheng",
        pinyinPlain = "xuesheng",
        gloss = gloss,
        status = "ok",
        skills = listOf(
            SkillProgress(
                cardId = 1,
                skill = "read",
                phase = Phase.NEW,
                dueAt = Instant.parse("2026-11-20T09:00:00Z"),
                reps = 0,
                lapses = 0,
                stability = null,
                suspended = false,
            ),
        ),
    )

    private fun setScreen(
        word: WordSummary = word(),
        onEditWord: (String, String, String) -> Unit = { _, _, _ -> },
    ) {
        compose.setContent {
            ZiKeTheme {
                WordDetailScreen(
                    state = UiState(word = word),
                    onPractice = {},
                    onBack = {},
                    onEditWord = onEditWord,
                )
            }
        }
    }

    @Test
    fun `editing word saves hanzi pinyin and meaning`() {
        var saved: Triple<String, String, String>? = null
        setScreen(onEditWord = { h, p, g -> saved = Triple(h, p, g) })

        compose.onNodeWithText("Edit word").performClick()
        compose.onNodeWithText("Hanzi (leave empty for pinyin-only)").performTextClearance()
        compose.onNodeWithText("Hanzi (leave empty for pinyin-only)").performTextInput("华人")
        compose.onNodeWithText("Pinyin").performTextClearance()
        compose.onNodeWithText("Pinyin").performTextInput("huaren")
        compose.onNodeWithText("Meaning").performTextClearance()
        compose.onNodeWithText("Meaning").performTextInput("ethnic Chinese person")
        compose.onNodeWithText("Save").performClick()

        assertEquals(Triple("华人", "huaren", "ethnic Chinese person"), saved)
        compose.onNodeWithText("Edit word").assertIsDisplayed()
    }

    @Test
    fun `cancel discards word edits`() {
        var saved: Triple<String, String, String>? = null
        setScreen(onEditWord = { h, p, g -> saved = Triple(h, p, g) })

        compose.onNodeWithText("Edit word").performClick()
        compose.onNodeWithText("Meaning").performTextClearance()
        compose.onNodeWithText("Meaning").performTextInput("learner")
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(null, saved)
        compose.onNodeWithText("Edit word").assertIsDisplayed()
    }

    @Test
    fun `shows prompt when word has no meaning`() {
        setScreen(word = word(gloss = null))

        compose.onNodeWithText("No meaning yet").assertIsDisplayed()
        compose.onNodeWithText("Edit word").assertIsDisplayed()
    }
}
