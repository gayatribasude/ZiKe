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
    fun `import is disabled until a preview exists`() {
        compose.setContent {
            ZiKeTheme { PasteScreen(UiState(), onPreview = {}, onImport = {}, onBack = {}) }
        }
        compose.onNodeWithText("Import").assertIsNotEnabled()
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
        compose.onNodeWithText("Import").assertIsEnabled()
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
