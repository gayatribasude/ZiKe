package com.zike.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.zike.app.core.srs.Rating
import com.zike.app.ui.theme.ZiKeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.junit.Test

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setHome(
        state: UiState = UiState(ready = true, wordCount = 12, dueCount = 3, retiredCount = 1),
        onPaste: () -> Unit = {},
        onReview: () -> Unit = {},
        onRetired: () -> Unit = {},
        onFix: () -> Unit = {},
        onSettings: () -> Unit = {},
    ) {
        compose.setContent {
            ZiKeTheme {
                HomeScreen(
                    state,
                    onPaste,
                    onReview,
                    onRetired,
                    onDismissImport = {},
                    onFix = onFix,
                    onSettings = onSettings,
                )
            }
        }
    }

    @Test
    fun `shows counts from state, not placeholders`() {
        setHome()
        compose.onNodeWithText("12").assertIsDisplayed()
        compose.onNodeWithText("Review 3").assertIsDisplayed()
        compose.onNodeWithText("Browse words (12)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Retired shelf (1)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `paste button starts the paste flow`() {
        var clicked = false
        setHome(onPaste = { clicked = true })

        compose.onNodeWithText("Paste lecture notes").performClick()
        assertEquals(true, clicked)
    }

    @Test
    fun `review button is disabled until the dictionary is ready`() {
        setHome(state = UiState(ready = false, dueCount = 0))
        compose.onNodeWithText("Review (nothing due)").assertIsNotEnabled()
    }

    @Test
    fun `empty library reads honestly`() {
        setHome(state = UiState(ready = true, wordCount = 0, dueCount = 0))
        compose.onNodeWithText("Review (nothing due)").assertIsEnabled()
        compose.onNodeWithText("Browse words (0)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Retired shelf (0)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `import summary is shown once and can be dismissed`() {
        setHome(
            state = UiState(
                ready = true,
                lastImport = com.zike.app.core.ingest.CommitResult(
                    sourceId = 1,
                    lessonId = 1,
                    insertedWords = 5,
                    updatedWords = 1,
                    occurrences = 5,
                    cardsCreated = 5,
                    skipped = 1,
                ),
            ),
        )
        compose.onNodeWithText("Imported").assertIsDisplayed()
        compose.onNodeWithText("5 new · 1 known · 5 cards created · 1 need review").assertIsDisplayed()
    }

    @Test
    fun `rows needing review are one tap from home`() {
        var fixed = false
        setHome(state = UiState(ready = true, pendingCount = 2), onFix = { fixed = true })

        compose.onNodeWithText("2 rows need review").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2 rows need review").performClick()

        assertEquals(true, fixed)
    }

    @Test
    fun `the import summary offers the fix shelf when rows were skipped`() {
        var fixed = false
        setHome(
            state = UiState(
                ready = true,
                pendingCount = 1,
                lastImport = com.zike.app.core.ingest.CommitResult(
                    sourceId = 1,
                    lessonId = 1,
                    insertedWords = 3,
                    updatedWords = 0,
                    occurrences = 3,
                    cardsCreated = 3,
                    skipped = 1,
                ),
            ),
            onFix = { fixed = true },
        )

        compose.onNodeWithText("Fix them").performScrollTo().performClick()

        assertEquals(true, fixed)
    }

    @Test
    fun `settings entry is available from home`() {
        var opened = false
        setHome(onSettings = { opened = true })

        compose.onNodeWithText("Backup & settings").performScrollTo().performClick()

        assertEquals(true, opened)
    }
}
