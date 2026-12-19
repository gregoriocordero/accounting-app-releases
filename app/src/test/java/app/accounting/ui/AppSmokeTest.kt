package app.accounting.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isSelectable
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** End-to-end smoke test on Robolectric. All labels come from the string resources (English by default). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class AppSmokeTest {

    companion object {
        // Runs before the activity starts: the daily update check must not reach the network in tests.
        init {
            app.accounting.update.UpdateChecker.autoCheckEnabled = false
            // The tour's welcome dialog would cover the tabs; the tour has its own test.
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun strf(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    /** Bottom tab by its label. The label is also the title of the tab's page; only the clickable tab matches. */
    private fun tab(labelId: Int) {
        composeRule.onNode(hasText(str(labelId)) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    /** Back arrow of a full-screen page. */
    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    private fun awaitHome() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** An amount is shown somewhere on the current page (Home shows it on the account row and in the total). */
    private fun assertAmountShown(amount: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(amount), timeoutMillis = 10_000)
        assertTrue("expected $amount on screen", composeRule.onAllNodesWithText(amount).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun walksEveryTabAndAddsRowsAndATrade() {
        val saveLabel = str(R.string.edit_save)

        // Home opens first; every tab shows its page on an empty ledger.
        composeRule.onNodeWithText(str(R.string.home_total)).assertIsDisplayed()
        tab(R.string.summary_title)
        composeRule.onNodeWithText(str(R.string.tab_month)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.earned_label)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.earnings_empty)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.earnings_empty)).performScrollTo().assertIsDisplayed()
        tab(R.string.trends_title)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.trends_empty)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.trends_empty)).assertIsDisplayed()
        tab(R.string.activity_title)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.activity_empty)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.activity_empty)).assertIsDisplayed()
        tab(R.string.inv_title)
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).assertIsDisplayed()
        tab(R.string.tab_home)
        awaitHome()

        // Add an expense from Home: 12,50 from the bank account.
        composeRule.onNodeWithText(str(R.string.add_expense)).performClick()
        composeRule.onNodeWithText(str(R.string.edit_title_add)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("12,50")
        composeRule.waitUntilAtLeastOneExists(hasText(saveLabel) and isEnabled(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(saveLabel).performScrollTo().assertIsEnabled().performClick()
        awaitHome()
        assertAmountShown(formatCents(-1250))

        // Add an earning from Home: 1000,00 into the bank account.
        composeRule.onNodeWithContentDescription(str(R.string.home_add_earning)).performClick()
        composeRule.onNodeWithText(str(R.string.edit_title_add_income)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("1000")
        composeRule.waitUntilAtLeastOneExists(hasText(saveLabel) and isEnabled(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(saveLabel).performScrollTo().assertIsEnabled().performClick()
        awaitHome()
        assertAmountShown(formatCents(98750))

        // Investments: buy 3 AAA at 33,33 each (total 99,99) from the bank account.
        composeRule.onNode(hasText(str(R.string.home_investments)) and !isSelectable()).performScrollTo().performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_title)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        // The title (not the bottom tab label, which is clickable) is shown.
        composeRule.onNode(hasText(str(R.string.inv_title)) and hasClickAction().not()).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_add_trade)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).assertIsDisplayed()
        // Text fields in order: ticker, quantity, price per share, note.
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("AAA")
        fields[1].performTextInput("3")
        fields[2].performTextInput("33.33")
        composeRule.onNodeWithText(saveLabel).performScrollTo().assertIsEnabled().performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_title)), timeoutMillis = 10_000)
        val tradeLabel = strf(R.string.inv_trade_label, str(R.string.inv_buy), "AAA")
        composeRule.waitUntilAtLeastOneExists(hasText(tradeLabel), timeoutMillis = 10_000)
        composeRule.onNodeWithText(tradeLabel).performScrollTo().assertIsDisplayed()
        // Saving returns to the Investments tab.
        tab(R.string.tab_home)
        awaitHome()

        // The bank balance moved by the trade: 1000,00 - 12,50 - 99,99.
        assertAmountShown(formatCents(88751))

        // Refund 5,00 from the bank account (added after the balance checks above): balance goes up by 5,00.
        composeRule.onNodeWithText(str(R.string.add_expense)).performClick()
        composeRule.onNodeWithText(str(R.string.edit_title_add)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.edit_type_refund)).performClick()
        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("5.00")
        composeRule.waitUntilAtLeastOneExists(hasText(saveLabel) and isEnabled(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(saveLabel).performScrollTo().assertIsEnabled().performClick()
        awaitHome()
        assertAmountShown(formatCents(89251))

        // The trade's account movement opens the trade, not a plain transaction form.
        tab(R.string.activity_title)
        composeRule.waitUntilAtLeastOneExists(hasText("AAA ×3"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("AAA ×3").performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_title_edit)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_title_edit)).assertIsDisplayed()
        back()

        // Settings, from the gear on Home: Categories, Opening balances, Import; each one goes back to Settings.
        tab(R.string.tab_home)
        awaitHome()
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.onNodeWithText(str(R.string.opening_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.categories)).performClick()
        composeRule.onNodeWithText(str(R.string.cat_title)).assertIsDisplayed()
        // Rows arrive from Room after the first frame; a bin button marks the first loaded row.
        composeRule.waitUntilAtLeastOneExists(
            hasContentDescription(composeRule.activity.getString(R.string.cat_delete_named, "").trim(), substring = true),
            timeoutMillis = 10_000,
        )
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(str(R.string.category_other)))
        composeRule.onNodeWithText(str(R.string.category_other)).assertIsDisplayed()
        back()

        composeRule.onNodeWithText(str(R.string.opening_title)).performClick()
        composeRule.onNodeWithText(str(R.string.opening_help)).assertIsDisplayed()
        back()

        composeRule.onNodeWithText(str(R.string.import_from_excel)).performClick()
        composeRule.onNodeWithText(str(R.string.import_from_excel)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.onNodeWithText(str(R.string.opening_title)).assertIsDisplayed()

        // Import from Cashew, below Import from Excel, then back to Settings.
        composeRule.onNodeWithText(str(R.string.cashew_title)).performScrollTo().performClick()
        composeRule.onNodeWithText(str(R.string.cashew_intro)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.onNodeWithText(str(R.string.opening_title)).assertIsDisplayed()

        // Export and restore, then back to Settings.
        composeRule.onNodeWithText(str(R.string.backup_title)).performScrollTo().performClick()
        composeRule.onNodeWithText(str(R.string.backup_restore)).assertIsDisplayed()
        back()
        // The main currency row sits above Backup: scroll to it.
        composeRule.onNodeWithText(str(R.string.backup_title)).performScrollTo().assertIsDisplayed()

        // Back from Settings returns to Home.
        back()
        awaitHome()
    }
}
