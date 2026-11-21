package com.zike.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.dict.DictEntry
import com.zike.app.ui.theme.ZiKeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WordsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setScreen(
        state: UiState,
        onAdd: (DictEntry) -> Unit = {},
    ) {
        compose.setContent {
            ZiKeTheme {
                WordsScreen(
                    state = state,
                    onSearch = {},
                    onOpen = {},
                    onAdd = onAdd,
                    onBack = {},
                )
            }
        }
    }

    @Test
    fun `shows dictionary hits and adds one to the collection`() {
        var added: DictEntry? = null
        val hit = DictionaryHit(
            entry = DictEntry("银行", "yin2 hang2", "bank/CL:家[jia1]"),
            displayGloss = "bank",
            alreadyAdded = false,
        )
        setScreen(UiState(dictionaryHits = listOf(hit)), onAdd = { added = it })

        compose.onNodeWithText("Add from dictionary").assertIsDisplayed()
        compose.onNodeWithText("银行").assertIsDisplayed()
        compose.onNodeWithText("yínháng").assertIsDisplayed()
        compose.onNodeWithText("bank").assertIsDisplayed()
        compose.onNodeWithText("Add").performClick()

        assertEquals("银行", added?.simp)
        assertEquals("yin2 hang2", added?.pinyinNum)
    }

    @Test
    fun `a word already in the collection is marked Added`() {
        var added: DictEntry? = null
        val hit = DictionaryHit(
            entry = DictEntry("银行", "yin2 hang2", "bank/CL:家[jia1]"),
            displayGloss = "bank",
            alreadyAdded = true,
        )
        setScreen(UiState(wordQuery = "bank", dictionaryHits = listOf(hit)), onAdd = { added = it })

        compose.onNodeWithText("Added").assertIsDisplayed()
        compose.onNodeWithText("Add").assertDoesNotExist()
        assertNull(added)
    }

    @Test
    fun `empty state suggests typing an English word`() {
        setScreen(UiState())

        compose.onNodeWithText("No words yet. Paste a lecture, or type an English word to add one.")
            .assertIsDisplayed()
    }
}
