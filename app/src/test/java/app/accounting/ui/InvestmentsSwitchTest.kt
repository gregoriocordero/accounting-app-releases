package app.accounting.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isSelectable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.model.Store
import app.accounting.model.TradeSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The Settings switch that shows or hides the Investments tab and its Home entries. Synthetic data only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class InvestmentsSwitchTest {

    companion object {
        init {
            app.accounting.update.UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before
    fun clearLedger() = clear()

    @After
    fun clearLedgerAfter() = clear()

    private fun clear() = runBlocking(Dispatchers.IO) {
        AppDatabase.get(context).clearAllTables()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun awaitHome() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** Bottom tabs: each one is a Role.Tab node. */
    private fun tabCount(): Int =
        composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().size

    private fun openSettings() {
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_investments_tab)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    private fun switchRow() = composeRule.onNode(hasText(str(R.string.settings_investments_tab)) and isToggleable())

    private fun toggleSwitch() {
        switchRow().performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun assertInvestmentsShown() {
        assertEquals(5, tabCount())
        composeRule.onNode(hasText(str(R.string.inv_title)) and isSelectable()).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(str(R.string.inv_add_trade)).assertIsDisplayed()
        composeRule.onNode(hasText(str(R.string.home_investments)) and !isSelectable()).performScrollTo().assertIsDisplayed()
    }

    private fun assertInvestmentsHidden() {
        assertEquals(4, tabCount())
        composeRule.onAllNodes(hasText(str(R.string.inv_title)) and isSelectable()).assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription(str(R.string.inv_add_trade)).assertCountEquals(0)
        composeRule.onAllNodesWithText(str(R.string.home_investments)).assertCountEquals(0)
        // The other Home entries stay.
        composeRule.onNodeWithText(str(R.string.add_expense)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(str(R.string.home_add_earning)).assertIsDisplayed()
    }

    @Test
    fun defaultIsOnWithFiveTabsAndTradeButton() {
        awaitHome()
        assertTrue(InvestmentsSetting.isOn(context))
        assertInvestmentsShown()
    }

    @Test
    fun switchOffHidesTabAndHomeEntries() {
        awaitHome()
        openSettings()
        switchRow().performScrollTo().assertIsOn()
        toggleSwitch()
        switchRow().assertIsOff()
        assertFalse(InvestmentsSetting.isOn(context))
        back()
        awaitHome()
        assertInvestmentsHidden()
    }

    @Test
    fun offIsKeptAfterRecreate() {
        awaitHome()
        openSettings()
        toggleSwitch()
        back()
        awaitHome()
        composeRule.activityRule.scenario.recreate()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        assertFalse(InvestmentsSetting.isOn(context))
        assertInvestmentsHidden()
    }

    @Test
    fun switchOnAgainShowsTheTab() {
        awaitHome()
        openSettings()
        toggleSwitch()
        back()
        awaitHome()
        openSettings()
        toggleSwitch()
        switchRow().assertIsOn()
        back()
        awaitHome()
        assertTrue(InvestmentsSetting.isOn(context))
        assertInvestmentsShown()
    }

    @Test
    fun tradeMovementStillOpensTheTradeWhenOff() {
        runBlocking {
            val repo = AccountingRepository(AppDatabase.get(context))
            repo.ensureDefaultCategories()
            repo.addTrade(LocalDate.now(), "SYNTH", TradeSide.BUY, 2.0, 2_000, "", Store.BANK)
        }
        awaitHome()
        openSettings()
        toggleSwitch()
        back()
        awaitHome()
        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.waitUntilAtLeastOneExists(hasText("SYNTH ×2"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("SYNTH ×2").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_title_edit)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_title_edit)).assertIsDisplayed()
        back()
        composeRule.waitUntilAtLeastOneExists(hasText("SYNTH ×2"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("SYNTH ×2").assertIsDisplayed()
    }
}
