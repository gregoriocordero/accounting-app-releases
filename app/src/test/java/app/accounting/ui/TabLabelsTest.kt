package app.accounting.ui

import android.content.res.Configuration
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The five bottom tab labels on a small phone (360 dp wide): each one is shown and fits on one line.
 * Real font metrics (native graphics), so an ellipsis or a second line shows up as overflow.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class TabLabelsTest {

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
    )

    /** The four labels with the Investments switch off. */
    private val fourLabels = labels.filter { it != R.string.inv_title }

    /** Turns the Investments tab off in Settings and goes back to Home. */
    private fun switchInvestmentsOff() {
        composeRule.waitUntilAtLeastOneExists(hasText(composeRule.activity.getString(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.tab_settings)).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText(composeRule.activity.getString(R.string.settings_investments_tab)) and isToggleable())
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    private fun checkLabels(shown: List<Int> = labels) {
        composeRule.waitUntilAtLeastOneExists(hasText(composeRule.activity.getString(R.string.home_total)), timeoutMillis = 10_000)
        for (labelId in shown) {
            val text = composeRule.activity.getString(labelId)
            val tab = composeRule.onNode(hasText(text) and isSelectable())
            tab.assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            tab.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            assertTrue("no text layout for $text", layouts.isNotEmpty())
            layouts.forEach { layout ->
                // hasVisualOverflow reports a width overflow even when the one-line text fits (softWrap = false),
                // so the check uses the line count, the ellipsis and the measured width instead.
                assertTrue("\"$text\" wraps to ${layout.lineCount} lines", layout.lineCount == 1)
                assertFalse("\"$text\" is ellipsized", layout.isLineEllipsized(0))
                assertTrue(
                    "\"$text\" is ${layout.size.width}px, item is ${layout.layoutInput.constraints.maxWidth}px",
                    layout.size.width <= layout.layoutInput.constraints.maxWidth,
                )
            }
        }
    }

    /** Font size of each label's text, read from its layout. */
    private fun labelFontSizes(shown: List<Int> = labels): List<TextUnit> = shown.map { labelId ->
        val text = composeRule.activity.getString(labelId)
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNode(hasText(text) and isSelectable()).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        assertTrue("no text layout for $text", layouts.isNotEmpty())
        layouts.first().layoutInput.style.fontSize
    }

    /** Sets the system font scale of the running activity, as the Android settings do. */
    private fun setFontScale(scale: Float) {
        val activity = composeRule.activity
        val config = Configuration(activity.resources.configuration).apply { fontScale = scale }
        @Suppress("DEPRECATION")
        activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
        activity.onConfigurationChanged(config)
        composeRule.waitForIdle()
    }

    @Test
    fun englishLabelsFitOnOneLine() = checkLabels()

    /** Large system font: the labels shrink instead of being cut. */
    @Test
    fun englishLabelsFitAtFontScale2() {
        setFontScale(2f)
        checkLabels()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h891dp")
    fun englishLabelsFitAtFontScale2On411dp() {
        setFontScale(2f)
        checkLabels()
    }

    @Test
    fun englishLabelsShareOneFontSize() {
        composeRule.waitUntilAtLeastOneExists(hasText(composeRule.activity.getString(R.string.home_total)), timeoutMillis = 10_000)
        val sizes = labelFontSizes()
        assertEquals("font sizes differ: $sizes", 1, sizes.distinct().size)
    }

    @Test
    @Config(sdk = [36], qualifiers = "it-w360dp-h640dp")
    fun italianLabelsFitOnOneLine() = checkLabels()

    @Test
    @Config(sdk = [36], qualifiers = "it-w360dp-h640dp")
    fun italianLabelsFitAtFontScale2() {
        setFontScale(2f)
        checkLabels()
    }

    @Test
    @Config(sdk = [36], qualifiers = "it-w411dp-h891dp")
    fun italianLabelsFitAtFontScale2On411dp() {
        setFontScale(2f)
        checkLabels()
    }

    @Test
    @Config(sdk = [36], qualifiers = "it-w360dp-h640dp")
    fun italianLabelsShareOneFontSize() {
        composeRule.waitUntilAtLeastOneExists(hasText(composeRule.activity.getString(R.string.home_total)), timeoutMillis = 10_000)
        val sizes = labelFontSizes()
        assertEquals("font sizes differ: $sizes", 1, sizes.distinct().size)
    }

    @Test
    fun englishFourLabelsFitWhenInvestmentsOff() {
        switchInvestmentsOff()
        checkLabels(fourLabels)
    }

    @Test
    fun englishFourLabelsShareOneFontSizeWhenInvestmentsOff() {
        switchInvestmentsOff()
        val sizes = labelFontSizes(fourLabels)
        assertEquals("font sizes differ: $sizes", 1, sizes.distinct().size)
    }

    @Test
    @Config(sdk = [36], qualifiers = "it-w360dp-h640dp")
    fun italianFourLabelsFitWhenInvestmentsOff() {
        switchInvestmentsOff()
        checkLabels(fourLabels)
    }

    @Test
    @Config(sdk = [36], qualifiers = "it-w360dp-h640dp")
    fun italianFourLabelsShareOneFontSizeWhenInvestmentsOff() {
        switchInvestmentsOff()
        val sizes = labelFontSizes(fourLabels)
        assertEquals("font sizes differ: $sizes", 1, sizes.distinct().size)
    }
}
