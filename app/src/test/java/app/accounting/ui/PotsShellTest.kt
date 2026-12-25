package app.accounting.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.update.UpdateChecker
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The Pots tab and its Settings switch: off by default and hidden, on shows the tab last, the swipe reaches it, the
 * Settings page and the first-start options dialog show the switch. Synthetic data only (an empty ledger).
 * The pot pages are stubs until the pots screens land, so no test opens a pot.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalTestApi::class)
class PotsShellTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
        Tutorial.autoStartEnabled = false
        UpdateChecker.autoCheckEnabled = false
    }

    // The composition is disposed first, so its Flow collectors do not query the closed database.
    @After
    fun tearDown() {
        Tutorial.autoStartEnabled = false
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    private fun launch() {
        composeRule.activity.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitForIdle()
    }

    private fun awaitHome() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun openSettings() {
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_pots)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    private fun potsSwitchRow() = composeRule.onNode(hasText(str(R.string.settings_pots)) and isToggleable())

    private fun potsTab() = composeRule.onNode(hasText(str(R.string.pots_title)) and isSelectable())

    /** Turns the Pots switch on or off in Settings, then goes back to Home. */
    private fun setPotsSwitch(on: Boolean) {
        awaitHome()
        openSettings()
        potsSwitchRow().performScrollTo().also { if (PotsSetting.isOn(context) != on) it.performClick() }
        composeRule.waitForIdle()
        back()
        awaitHome()
    }

    @Test
    fun switchIsOffByDefaultAndTheTabIsHidden() {
        launch()
        awaitHome()
        assertFalse(PotsSetting.isOn(context))
        openSettings()
        potsSwitchRow().performScrollTo().assertIsOff()
        back()
        awaitHome()
        composeRule.onAllNodesWithText(str(R.string.pots_title)).assertCountEquals(0)
    }

    @Test
    fun switchOnShowsThePotsTabAndSwitchOffHidesIt() {
        launch()
        setPotsSwitch(on = true)
        assertTrue(PotsSetting.isOn(context))
        potsTab().assertIsDisplayed()

        setPotsSwitch(on = false)
        assertFalse(PotsSetting.isOn(context))
        composeRule.onAllNodesWithText(str(R.string.pots_title)).assertCountEquals(0)
    }

    @Test
    fun potsTabIsTheLastTabAndOpensOnTap() {
        launch()
        setPotsSwitch(on = true)
        val investments = composeRule.onNode(hasText(str(R.string.inv_title)) and isSelectable()).fetchSemanticsNode()
        val pots = potsTab().fetchSemanticsNode()
        assertTrue("Pots must be right of Investments", pots.boundsInRoot.left > investments.boundsInRoot.left)
        potsTab().performClick()
        composeRule.waitForIdle()
        potsTab().assertIsSelected()
    }

    @Test
    fun swipeLeftFromInvestmentsReachesPots() {
        launch()
        setPotsSwitch(on = true)
        composeRule.onNode(hasText(str(R.string.inv_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bottom-tabs").performTouchInput {
            val y = centerY
            swipe(Offset(width - 16f, y), Offset(16f, y))
        }
        composeRule.waitForIdle()
        potsTab().assertIsSelected()
    }

    @Test
    fun settingsShowsThePotsSwitchUnderBudgets() {
        launch()
        awaitHome()
        openSettings()
        val budgets = composeRule.onNode(hasText(str(R.string.settings_budgets)) and isToggleable()).fetchSemanticsNode()
        val pots = potsSwitchRow().performScrollTo().fetchSemanticsNode()
        assertTrue("Pots switch must sit under Budgets", pots.boundsInRoot.top > budgets.boundsInRoot.top)
        potsSwitchRow().assertIsOff()
        back()
    }

    /** First start, Skip: the options dialog lists the Pots switch, and a change applies at once. */
    @Test
    fun optionsDialogShowsThePotsSwitch() {
        Tutorial.autoStartEnabled = true
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tutorial_skip)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.tutorial_skip)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tutorial_options_title)), timeoutMillis = 10_000)

        composeRule.onNode(hasText(str(R.string.settings_pots)) and isToggleable()).assertIsOff()
        composeRule.onNode(hasText(str(R.string.settings_pots)) and isToggleable()).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText(str(R.string.settings_pots)) and isToggleable()).assertIsOn()
        assertTrue(PotsSetting.isOn(context))

        composeRule.onNodeWithText(str(R.string.tutorial_continue)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.tutorial_options_title)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        composeRule.onNode(hasText(str(R.string.pots_title)) and isSelectable()).assertIsDisplayed()
    }
}
