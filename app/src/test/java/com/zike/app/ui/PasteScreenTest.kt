package com.zike.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.zike.app.core.ingest.CommitResult
import com.zike.app.core.ingest.IngestPreview
import com.zike.app.core.ingest.Issue
import com.zike.app.core.ingest.Limits
import com.zike.app.core.ingest.ValidatedWord
import com.zike.app.core.ingest.WordStatus
import com.zike.app.core.pinyin.PinyinForms
import com.zike.app.ui.theme.ZiKeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.junit.Test

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PasteScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val bank = ValidatedWord(
        hanzi = "银行",
        forms = PinyinForms("yínháng", "yinhang", "yin2 hang2"),
        gloss = "bank",
        status = WordStatus.OK,
        issues = emptyList(),
        entry = null,
    )

    private val broken = ValidatedWord(
        hanzi = "在见",
        forms = PinyinForms("zàijiàn", "zaijian", "zai4 jian4"),
        gloss = "goodbye",
        status = WordStatus.UNVERIFIED,
        issues = listOf(Issue.UNKNOWN_WORD),
        entry = null,
    )

    private val preview = IngestPreview(
        totalCandidates = 3,
        items = listOf(bank, broken),
        duplicatesMerged = 1,
        rejected = 0,
        limits = Limits(),
    )

    @Test
    fun `import is enabled as soon as there is text`() {
        compose.setContent {
            ZiKeTheme { PasteScreen(UiState(), onPreview = {}, onImport = {}, onBack = {}) }
        }
        compose.onNodeWithText("Import").assertIsNotEnabled()

        compose.onNode(hasSetTextAction()).performTextInput("juede - to think")
        compose.onNodeWithText("Import").assertIsEnabled()
        compose.onNodeWithText("Preview").assertIsEnabled()
    }

    @Test
    fun `preview receives the typed text`() {
        var captured = ""
        compose.setContent {
            ZiKeTheme { PasteScreen(UiState(), onPreview = { captured = it }, onImport = {}, onBack = {}) }
        }

        compose.onNode(hasSetTextAction()).performTextInput("| 银行 | yínháng | bank |")
        compose.onNodeWithText("Preview").performClick()

        assertEquals("| 银行 | yínháng | bank |", captured)
    }

    @Test
    fun `preview shows counts and per-word status`() {
        compose.setContent {
            ZiKeTheme {
                PasteScreen(UiState(preview = preview), onPreview = {}, onImport = {}, onBack = {})
            }
        }

        compose.onNodeWithText("3 rows · 2 words · 1 merged · 0 rejected").assertIsDisplayed()
        compose.onNodeWithText("银行").assertIsDisplayed()

        // The list is a LazyColumn; scroll like a user would.
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("在见"))
        compose.onNodeWithText("在见").assertIsDisplayed()
        // The status line sits under the word and can be clipped at the fold.
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("unverified"))
        compose.onNodeWithText("unverified").assertExists()

        // Import does not wait for a separate preview step.
        compose.onNode(hasSetTextAction()).performTextInput("juede - to think")
        compose.onNodeWithText("Import").assertIsEnabled()
    }

    @Test
    fun `import feedback appears in place so the screen never looks idle`() {
        val result = CommitResult(
            sourceId = 1,
            lessonId = 1,
            insertedWords = 13,
            updatedWords = 0,
            occurrences = 13,
            skipped = 0,
            cardsCreated = 13,
        )
        compose.setContent {
            ZiKeTheme {
                PasteScreen(
                    UiState(lastImport = result),
                    onPreview = {},
                    onImport = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Imported 13 new · 0 known · 13 cards created").assertIsDisplayed()
    }

    @Test
    fun `a long paste never pushes the actions off screen`() {
        compose.setContent {
            ZiKeTheme { PasteScreen(UiState(), onPreview = {}, onImport = {}, onBack = {}) }
        }

        val many = (1..120).joinToString("\n") { "$it. juede$it - to think $it" }
        compose.onNode(hasSetTextAction()).performTextInput(many)

        compose.onNodeWithText("Import").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("Preview").assertIsDisplayed()
        compose.onNodeWithText("Back").assertIsDisplayed()
    }

    @Test
    fun `a long preview list scrolls without moving the actions`() {
        val words = (1..40).map { bank.copy(hanzi = "银行$it") }
        val big = IngestPreview(
            totalCandidates = words.size,
            items = words,
            duplicatesMerged = 0,
            rejected = 0,
            limits = Limits(),
        )
        compose.setContent {
            ZiKeTheme { PasteScreen(UiState(preview = big), onPreview = {}, onImport = {}, onBack = {}) }
        }

        compose.onNodeWithText("Import").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("银行40"))
        compose.onNodeWithText("银行40").assertIsDisplayed()
        compose.onNodeWithText("Import").assertIsDisplayed()
    }

    @Test
    fun `errors are surfaced verbatim`() {
        val message = "Paste produced 501 word rows; the limit is 500."
        compose.setContent {
            ZiKeTheme {
                PasteScreen(UiState(error = message), onPreview = {}, onImport = {}, onBack = {})
            }
        }
        compose.onNodeWithText(message).assertIsDisplayed()
    }
}
