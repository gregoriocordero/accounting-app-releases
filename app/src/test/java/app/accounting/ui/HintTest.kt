package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.ui.components.BarChartIcon
import app.accounting.ui.components.IconSegmented
import app.accounting.ui.components.ListIcon
import app.accounting.ui.components.TopBarBack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.YearMonth

/**
 * The long-press hint on icon-only buttons ([app.accounting.ui.components.Hint]). Robolectric, rendered directly
 * with [AppTheme]; no database. Labels come from the string resources, as the buttons use them.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class HintTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun str(id: Int): String = composeRule.activity.getString(id)

    /** True while a hint message with [label] is in the tree. */
    private fun hintShown(label: String): Boolean =
        composeRule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun longPressOnNextMonthShowsItsNameAndKeepsTheMonth() {
        var month by mutableStateOf(YearMonth.of(2026, 3))
        composeRule.setContent { AppTheme { MonthSelector(month, onChange = { month = it }) } }
        composeRule.onNodeWithContentDescription(str(R.string.month_next)).performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(str(R.string.month_next)).assertIsDisplayed()
        assertEquals(YearMonth.of(2026, 3), month)
    }

    @Test
    fun hintDisappearsByItselfAfterATimeout() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { AppTheme { MonthSelector(YearMonth.of(2026, 3), onChange = {}) } }
        composeRule.onNodeWithContentDescription(str(R.string.month_next)).performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue(hintShown(str(R.string.month_next)))
        composeRule.mainClock.advanceTimeBy(10_000)
        composeRule.waitForIdle()
        assertFalse(hintShown(str(R.string.month_next)))
    }

    @Test
    fun tapOnNextMonthChangesTheMonthAndShowsNoHint() {
        var month by mutableStateOf(YearMonth.of(2026, 3))
        composeRule.setContent { AppTheme { MonthSelector(month, onChange = { month = it }) } }
        composeRule.onNodeWithContentDescription(str(R.string.month_next)).performClick()
        composeRule.waitForIdle()
        assertEquals(YearMonth.of(2026, 4), month)
        assertFalse(hintShown(str(R.string.month_next)))
    }

    @Test
    fun longPressOnDisabledYearArrowShowsItsNameWithoutCrashing() {
        composeRule.setContent { AppTheme { YearSelector(2026, onChange = {}, canPrev = false) } }
        composeRule.onNodeWithContentDescription(str(R.string.year_previous)).performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue(hintShown(str(R.string.year_previous)))
    }

    @Test
    fun longPressOnBackArrowShowsItsNameAndDoesNotGoBack() {
        var back = false
        composeRule.setContent { AppTheme { TopBarBack(title = "Page", onBack = { back = true }) } }
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue(hintShown(str(R.string.edit_back)))
        assertFalse(back)
    }

    @Test
    fun tapOnBackArrowStillGoesBack() {
        var back = false
        composeRule.setContent { AppTheme { TopBarBack(title = "Page", onBack = { back = true }) } }
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
        assertTrue(back)
    }

    @Test
    fun longPressOnSegmentChipShowsItsLabelAndDoesNotSelect() {
        var selected by mutableStateOf(0)
        composeRule.setContent {
            AppTheme {
                IconSegmented(
                    icons = listOf(ListIcon, BarChartIcon),
                    labels = listOf("First view", "Second view"),
                    selected = selected,
                    onSelect = { selected = it },
                )
            }
        }
        composeRule.onNodeWithContentDescription("Second view").performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue(hintShown("Second view"))
        assertEquals(0, selected)
    }
}
