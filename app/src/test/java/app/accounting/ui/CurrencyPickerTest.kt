package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.market.CURRENCY_CODES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * The currency picker on a 320 dp screen (a dialog with a text field needs it, see the test notes). Synthetic choices
 * only: the names come from the JDK, the results are the codes the test passes in.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CurrencyPickerTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var result: List<String>? = null
    private var dismissed = false

    private fun show(
        chosen: List<String> = listOf("EUR"),
        locked: Set<String> = emptySet(),
        single: Boolean = false,
    ) {
        result = null
        dismissed = false
        composeRule.setContent {
            AppTheme {
                CurrencyPickerDialog(
                    chosen = chosen,
                    locked = locked,
                    single = single,
                    onDone = { result = it },
                    onDismiss = { dismissed = true },
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun dialogButton(text: String) = composeRule.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog()))

    /** The names of the rows that are on screen, in order. */
    private fun shownNames(): List<String> =
        composeRule.onAllNodes(isSelectable()).fetchSemanticsNodes().map {
            it.config.getOrNull(SemanticsProperties.Text)!!.first().text
        }

    private fun name(code: String): String = currencyName(code, Locale.getDefault())

    /** The row of [code]; the list composes only the rows on screen, so a row further down is scrolled to first. */
    private fun row(code: String) = composeRule.onNode(hasText(name(code)) and isSelectable())

    private fun scrollTo(code: String) {
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(name(code)) and isSelectable())
    }

    @Test
    fun chosenCodesComeFirstInTheirOrderThenByName() {
        show(chosen = listOf("USD", "EUR"))
        val others = CURRENCY_CODES.filter { it != "USD" && it != "EUR" }.map { name(it) }.sorted()
        val names = shownNames()
        assertEquals(listOf(name("USD"), name("EUR"), others.first()), names.take(3))
    }

    @Test
    fun searchFindsByNameAndCodeIgnoringCase() {
        show()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("swiss")
        composeRule.waitForIdle()
        assertEquals(listOf(name("CHF")), shownNames())
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("gbp")
        composeRule.waitForIdle()
        assertEquals(listOf(name("GBP")), shownNames())
    }

    @Test
    fun lockedRowIsDisabledSaysHasEntriesAndCannotBeUnchosen() {
        show(chosen = listOf("EUR", "USD"), locked = setOf("USD"))
        composeRule.onNodeWithText(str(R.string.cur_has_entries), substring = true).assertIsDisplayed()
        row("USD").assertIsNotEnabled()
        row("USD").performClick()
        dialogButton(str(R.string.edit_save)).performClick()
        assertEquals(listOf("EUR", "USD"), result)
    }

    @Test
    fun saveReturnsTheChosenCodesInOrder() {
        show(chosen = listOf("EUR"))
        scrollTo("USD")
        row("USD").performClick()
        dialogButton(str(R.string.edit_save)).performClick()
        assertEquals(listOf("EUR", "USD"), result)
    }

    @Test
    fun saveNeedsAtLeastOneCode() {
        show(chosen = listOf("EUR"))
        row("EUR").performClick()
        dialogButton(str(R.string.edit_save)).assertIsNotEnabled()
    }

    @Test
    fun singleModeChoosesTheTappedCodeAtOnce() {
        show(chosen = listOf("EUR"), single = true)
        scrollTo("USD")
        row("USD").performClick()
        assertEquals(listOf("USD"), result)
    }

    @Test
    fun cancelDismissesWithoutAResult() {
        show()
        dialogButton(str(R.string.edit_cancel)).performClick()
        assertTrue(dismissed)
        assertEquals(null, result)
    }

    @Test
    fun keyboardOpenKeepsTheButtonsAndTheNoteOnScreen() {
        show()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.onNodeWithText(str(R.string.cur_note)).assertIsDisplayed()
        dialogButton(str(R.string.edit_save)).assertIsEnabled().assertIsDisplayed()
        dialogButton(str(R.string.edit_cancel)).assertIsDisplayed()
    }
}

/** The same picker in Italian: the search reads the Italian names, and the title is Valute. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "it-rIT-w320dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CurrencyPickerItalianTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun searchReadsTheItalianNames() {
        composeRule.setContent {
            AppTheme { CurrencyPickerDialog(chosen = listOf("EUR"), locked = emptySet(), single = false, onDone = {}, onDismiss = {}) }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Valute").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("STATUNITENSE")
        composeRule.waitForIdle()
        val names = composeRule.onAllNodes(isSelectable()).fetchSemanticsNodes().map {
            it.config.getOrNull(SemanticsProperties.Text)!!.first().text
        }
        assertEquals(listOf(currencyName("USD", Locale.ITALY)), names)
    }
}
