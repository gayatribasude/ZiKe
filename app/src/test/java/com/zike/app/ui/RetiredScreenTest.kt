package com.zike.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class RetiredScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val retired = ReviewCard(
        cardId = 7,
        wordId = 3,
        hanzi = "打扰",
        pinyin = "dǎrǎo",
        pinyinPlain = "darao",
        gloss = "to disturb",
        skill = "read",
        state = SrsCard(phase = com.zike.app.core.srs.Phase.REVIEW, reps = 4),
    )

    @Test
    fun `empty shelf is explicit`() {
        compose.setContent {
            ZiKeTheme { RetiredScreen(UiState(retired = emptyList()), onRestore = {}, onBack = {}) }
        }
        compose.onNodeWithText("Nothing retired yet.").assertIsDisplayed()
    }

    @Test
    fun `retired words stay browsable and restorable`() {
        var restored: Long? = null
        compose.setContent {
            ZiKeTheme {
                RetiredScreen(
                    state = UiState(retired = listOf(retired)),
                    onRestore = { restored = it },
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("打扰").assertIsDisplayed()
        compose.onNodeWithText("to disturb").assertIsDisplayed()
        compose.onNodeWithText("Restore").performClick()
        assertEquals(7L, restored)
    }
}
