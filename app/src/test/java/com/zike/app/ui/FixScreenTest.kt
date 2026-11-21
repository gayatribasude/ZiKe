package com.zike.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.ingest.Issue
import com.zike.app.core.ingest.PendingRow
import com.zike.app.ui.theme.ZiKeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class FixScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val row = PendingRow(
        id = 7,
        lessonId = 1,
        hanzi = "行",
        pinyinRaw = "xue2 sheng5",
        gloss = "row",
        issues = listOf(Issue.PINYIN_MISMATCH),
        alternatives = listOf("xing2", "hang2"),
        lineNo = 4,
    )

    private fun show(
        state: UiState = UiState(pending = listOf(row), pendingCount = 1),
        onFix: (PendingRow, String, String, String) -> Unit = { _, _, _, _ -> },
        onDiscard: (PendingRow) -> Unit = {},
    ) {
        compose.setContent {
            ZiKeTheme {
                FixScreen(state, onFix = onFix, onDiscard = onDiscard, onBack = {})
            }
        }
    }

    @Test
    fun `shows the malformed row, its issue and the dictionary readings`() {
        show()

        compose.onNodeWithText("line 4 · pinyin doesn't match the characters").assertIsDisplayed()
        compose.onNodeWithText("行 · xue2 sheng5").assertIsDisplayed()
        compose.onNodeWithText("xing2").assertIsDisplayed()
        compose.onNodeWithText("hang2").assertIsDisplayed()
    }

    @Test
    fun `tapping a reading fills the pinyin field and Add sends it`() {
        var captured: Triple<String, String, String>? = null
        show(onFix = { _, hanzi, pinyin, gloss -> captured = Triple(hanzi, pinyin, gloss) })

        compose.onNodeWithText("hang2").performClick()
        compose.onNode(hasSetTextAction() and hasText("hang2")).assertExists()

        compose.onNodeWithText("Add").performClick()

        assertNotNull(captured)
        assertEquals("行", captured!!.first)
        assertEquals("hang2", captured!!.second)
        assertEquals("row", captured!!.third)
    }

    @Test
    fun `a rejected fix shows its reason on the row`() {
        val message = "Still needs a reading — choose one: xing2, hang2."
        show(
            state = UiState(
                pending = listOf(row),
                pendingCount = 1,
                pendingErrors = mapOf(row.id to message),
            ),
        )

        compose.onNodeWithText(message).assertIsDisplayed()
    }

    @Test
    fun `the discard button reports the row`() {
        var discarded: PendingRow? = null
        show(onDiscard = { discarded = it })

        compose.onNodeWithText("Discard").performClick()

        assertNotNull(discarded)
        assertEquals(7L, discarded!!.id)
    }

    @Test
    fun `an empty shelf explains itself`() {
        show(state = UiState())

        compose.onNodeWithText("Nothing to fix.").assertIsDisplayed()
    }
}
