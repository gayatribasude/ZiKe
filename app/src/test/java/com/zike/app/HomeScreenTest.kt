package com.zike.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Runs the real Compose UI on the JVM. This is the "does it actually start"
 * check that would otherwise need a device.
 *
 * The rule launches MainActivity for real, so every assertion below also proves
 * onCreate → theme → HomeScreen composes without crashing.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HomeScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun activityLaunchesAndShowsHeader() {
        compose.onNodeWithText("字课").assertIsDisplayed()
        compose.onNodeWithText("Notes in, correct cards out.").assertIsDisplayed()
    }

    @Test
    fun drawsEveryPipelineStage() {
        listOf("Scaffold", "Dictionary", "Pinyin", "Import", "Review").forEach { stage ->
            // LazyColumn only composes what fits on screen, so scroll to each row
            // before asserting — otherwise the last stages legitimately do not exist.
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(stage))
            compose.onNodeWithText(stage).assertIsDisplayed()
        }
    }

    @Test
    fun showsCardSkills() {
        compose.onNodeWithText("HSK · personal").assertIsDisplayed()
        compose.onNodeWithText("CC-CEDICT 125,446 entries").assertIsDisplayed()
    }
}
