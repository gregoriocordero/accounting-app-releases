package app.accounting.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.model.Store
import org.junit.After
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Before
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Home's buttons on Robolectric, with synthetic data only. The tour is off here (its own test covers it). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class HomeScreenTest {

    companion object {
        init {
            app.accounting.update.UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

    // The app's database is a singleton that outlives a test: each test starts and ends with an empty one.
    @Before
    fun clearLedger() = clear()

    @After
    fun clearLedgerAfter() {
        clear()
    }

    private fun clear() = runBlocking(Dispatchers.IO) {
        AppDatabase.get(ApplicationProvider.getApplicationContext()).clearAllTables()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun awaitHome() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private val repo by lazy { AccountingRepository(AppDatabase.get(ApplicationProvider.getApplicationContext())) }

    /** A quiet Home button, found by its full name (its text is the short label). */
    private fun quietButton(labelId: Int) = composeRule.onNode(hasContentDescription(str(labelId)) and hasClickAction())

    private fun quietIds(investments: Boolean) =
        if (investments) listOf(R.string.home_add_earning, R.string.transfer_title_add, R.string.inv_add_trade)
        else listOf(R.string.home_add_earning, R.string.transfer_title_add)

    private fun assertButtonsShown(investments: Boolean = true) {
        composeRule.onNode(hasText(str(R.string.add_expense)) and hasClickAction()).assertIsDisplayed()
        for (labelId in quietIds(investments)) quietButton(labelId).assertIsDisplayed()
    }

    @Test
    fun gearOpensSettingsAndBackReturnsHome() {
        awaitHome()
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.opening_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.opening_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        awaitHome()
    }

    @Test
    fun investmentsRowSelectsTheInvestmentsTab() {
        awaitHome()
        composeRule.onNode(hasText(str(R.string.home_investments)) and !isSelectable()).performScrollTo().performClick()
        // The page title (not the clickable tab label) and the tab's Add trade button; Home is gone.
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_title)) and hasClickAction().not(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.inv_title)) and hasClickAction().not()).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).assertIsDisplayed()
        composeRule.onAllNodesWithText(str(R.string.home_total)).assertCountEquals(0)
        composeRule.onNode(hasText(str(R.string.tab_home)) and hasClickAction()).performClick()
        awaitHome()
    }

    @Test
    fun addTradeOpensTheFormAndSavesBackToHome() {
        awaitHome()
        quietButton(R.string.inv_add_trade).performClick()
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).assertIsDisplayed()

        // Text fields in order: ticker, quantity, price per share, note. Total 2 x 10 = 20,00.
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("SYN")
        fields[1].performTextInput("2")
        fields[2].performTextInput("10")
        val saveLabel = str(R.string.edit_save)
        composeRule.waitUntilAtLeastOneExists(hasText(saveLabel) and isEnabled(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(saveLabel).performScrollTo().performClick()

        awaitHome()
        // The trade is booked on the bank account, the default store of the form.
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(-2000)), timeoutMillis = 10_000)
        assertTrue(composeRule.onAllNodesWithText(formatCents(-2000)).fetchSemanticsNodes().isNotEmpty())

        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText(str(R.string.activity_filter_moves)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("SYN ×2"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("SYN ×2").assertIsDisplayed()
    }

    /** Small portrait phone: the buttons are stacked, each still 52dp tall. */
    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun buttonsAreStackedOnASmallPhoneAndTallEnough() {
        awaitHome()
        assertButtonsShown()
        val minHeight = with(composeRule.density) { 52.dp.toPx() }
        for (labelId in quietIds(investments = true)) {
            val button = quietButton(labelId).fetchSemanticsNode().boundsInRoot
            assertTrue("${str(labelId)} height ${button.height}px is below 52dp ($minHeight px)", button.height >= minHeight)
        }
    }

    /** Landscape phone: the buttons share one row, each still 52dp tall. */
    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun buttonsShareOneRowInLandscape() {
        awaitHome()
        assertButtonsShown()
        val minHeight = with(composeRule.density) { 52.dp.toPx() }
        val tops = (listOf(R.string.home_add_earning, R.string.transfer_title_add, R.string.inv_add_trade)).map { labelId ->
            val button = quietButton(labelId).fetchSemanticsNode().boundsInRoot
            assertTrue("${str(labelId)} height ${button.height}px is below 52dp ($minHeight px)", button.height >= minHeight)
            button.top
        }
        val expense = composeRule.onNode(hasText(str(R.string.add_expense)) and hasClickAction()).fetchSemanticsNode().boundsInRoot.top
        assertTrue("buttons are not in one row: tops $tops, expense $expense", (tops + expense).all { kotlin.math.abs(it - tops[0]) < 1f })
    }

    /** Wide screen with the Investments setting off: the two quiet buttons are still found and share the row. */
    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun twoQuietButtonsWithInvestmentsOffOnAWideScreen() {
        awaitHome()
        turnInvestmentsOff()
        awaitHome()
        assertButtonsShown(investments = false)
        val earning = quietButton(R.string.home_add_earning).fetchSemanticsNode().boundsInRoot.top
        val transfer = quietButton(R.string.transfer_title_add).fetchSemanticsNode().boundsInRoot.top
        assertTrue("quiet buttons are not in one row: $earning, $transfer", kotlin.math.abs(earning - transfer) < 1f)
        composeRule.onAllNodesWithContentDescription(str(R.string.inv_add_trade)).assertCountEquals(0)
    }

    /** Settings: the Investments switch off, then Back to Home. */
    private fun turnInvestmentsOff() {
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_investments_tab)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.settings_investments_tab)) and isToggleable()).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    /** Italian on a 360 dp phone: every quiet label is one line (real font metrics). */
    @Test
    @Config(qualifiers = "it-w360dp-h640dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun quietButtonTextIsOneLineInItalianOn360dp() {
        awaitHome()
        for (labelId in quietIds(investments = true)) {
            val layouts = mutableListOf<TextLayoutResult>()
            quietButton(labelId).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            assertTrue("no text layout for ${str(labelId)}", layouts.isNotEmpty())
            assertTrue("text wraps: ${layouts.map { it.lineCount }}", layouts.all { it.lineCount == 1 })
        }
    }

    /** A user's account has a row with its name and balance. */
    @Test
    fun userAccountHasARow() {
        val store = runBlocking { repo.addAccount("Synthetic savings").also { repo.setOpeningBalance(it, 12_345, LocalDate.now()) } }
        awaitHome()
        composeRule.waitUntilAtLeastOneExists(hasText("Synthetic savings"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Synthetic savings").performScrollTo().assertIsDisplayed()
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(12_345)), timeoutMillis = 10_000)
        assertTrue(store.name.startsWith("ACCOUNT_"))
    }

    /** A closed account is hidden while its balance is zero and listed again once it has a balance. */
    @Test
    fun closedAccountIsHiddenAtZeroAndShownWhileItHasABalance() {
        val store = runBlocking { repo.addAccount("Synthetic card").also { repo.closeAccount(it) } }
        awaitHome()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Synthetic card").assertCountEquals(0)

        runBlocking { repo.setOpeningBalance(store, 500, LocalDate.now()) }
        composeRule.waitUntilAtLeastOneExists(hasText("Synthetic card"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Synthetic card").performScrollTo().assertIsDisplayed()
    }

    /** The total is the sum of every balance, closed accounts included: bank 1.000,00 plus a closed account 50,00. */
    @Test
    fun totalIncludesEveryAccount() {
        runBlocking {
            repo.setOpeningBalance(Store.BANK, 100_000, LocalDate.now())
            val store = repo.addAccount("Synthetic savings")
            repo.closeAccount(store)
            repo.setOpeningBalance(store, 5_000, LocalDate.now())
        }
        awaitHome()
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(105_000)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(105_000)).assertIsDisplayed()
    }
}
