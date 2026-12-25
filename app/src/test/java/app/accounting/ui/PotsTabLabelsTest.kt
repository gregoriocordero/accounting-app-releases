package app.accounting.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The six bottom tab labels (Investments and Pots on) on a 320 dp phone: each fits on one line, unshortened, and all share
 * one font size (commonLabelSize). Real font metrics. The size is printed to the test log.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w320dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class PotsTabLabelsTest {

    companion object {
        init {
            app.accounting.update.UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

    private val labels = listOf(
        R.string.tab_home,
        R.string.summary_title,
        R.string.trends_title,
        R.string.activity_title,
        R.string.inv_title,
        R.string.pots_title,
    )

    /** Turns the Pots switch on in Settings, then goes back to Home. */
    private fun switchPotsOn() {
        composeRule.waitUntilAtLeastOneExists(hasText(composeRule.activity.getString(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.tab_settings)).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText(composeRule.activity.getString(R.string.settings_pots)) and isToggleable())
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    private fun checkLabels() {
        composeRule.waitUntilAtLeastOneExists(hasText(composeRule.activity.getString(R.string.home_total)), timeoutMillis = 10_000)
        for (labelId in labels) {
            val text = composeRule.activity.getString(labelId)
            val tab = composeRule.onNode(hasText(text) and isSelectable())
            tab.assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            tab.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            assertTrue("no text layout for $text", layouts.isNotEmpty())
            layouts.forEach { layout ->
                assertEquals("\"$text\" wraps to ${layout.lineCount} lines", 1, layout.lineCount)
                assertTrue("\"$text\" is ellipsized", !layout.isLineEllipsized(0))
                assertTrue(
                    "\"$text\" is ${layout.size.width}px, item is ${layout.layoutInput.constraints.maxWidth}px",
                    layout.size.width <= layout.layoutInput.constraints.maxWidth,
                )
            }
        }
    }

    /** Font size of each label, read from its layout. */
    private fun labelFontSizes(): List<TextUnit> = labels.map { labelId ->
        val text = composeRule.activity.getString(labelId)
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNode(hasText(text) and isSelectable()).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        assertTrue("no text layout for $text", layouts.isNotEmpty())
        layouts.first().layoutInput.style.fontSize
    }

    private fun checkSixTabs() {
        switchPotsOn()
        checkLabels()
        val sizes = labelFontSizes()
        println("POTS_TAB_LABEL_FONT_SIZE ${composeRule.activity.resources.configuration.locales[0]} $sizes")
        assertEquals("font sizes differ: $sizes", 1, sizes.distinct().size)
    }

    @Test
    fun englishSixLabelsFitOnOneLineAtThe320dpWidth() = checkSixTabs()

    @Test
    @Config(sdk = [36], qualifiers = "it-w320dp-h640dp")
    fun italianSixLabelsFitOnOneLineAtThe320dpWidth() = checkSixTabs()
}
