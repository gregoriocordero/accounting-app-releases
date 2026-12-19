package app.accounting.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The help button of each tab runs that tab's tour (the first-run tour is off here). Synthetic data only:
 * an empty ledger in an in-memory database.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalTestApi::class)
class TabTourTest {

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
        Tutorial.markDone(context)
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
    }

    // Disposes the composition first, so its flows do not query the closed database.
    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    private fun strf(id: Int, vararg args: Any): String = context.getString(id, *args)

    /** Starts (or restarts) the app on the test database, on Home. */
    private fun launch() {
        composeRule.activity.setContent { AppTheme { AppShell(repo, fetchPrices = { emptyMap() }) } }
        composeRule.waitForIdle()
    }

    private fun awaitText(text: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun assertPresent(text: String) {
        assertTrue("$text is not shown", composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty())
    }

    /** A bottom tab by its label (the bar only, so a row on Home with the same name is not chosen). */
    private fun goToTab(labelId: Int) {
        composeRule.onNode(
            hasText(str(labelId)) and hasClickAction() and hasAnyAncestor(hasTestTag("bottom-tabs")),
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun openTabTour() {
        composeRule.onNodeWithContentDescription(str(R.string.tour_tab_open)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun tourButton(labelId: Int) {
        composeRule.onNodeWithText(str(labelId)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** The card shows stop [i] of [stops]: its text and "Step i+1 of n". */
    private fun assertStop(stops: List<Int>, i: Int) {
        awaitText(str(stops[i]))
        assertPresent(strf(R.string.tutorial_step, i + 1, stops.size))
    }

    /** The stop texts of a tab's tour, as the app builds them (market prices and budgets as given). */
    private fun stopsOf(tab: Tab, marketPricesOn: Boolean = false): List<Int> =
        tabTourStops(tab, marketPricesOn = marketPricesOn, budgetsOn = true).map { it.text }

    @Test
    fun helpButtonOpensEachTabsTourAtItsFirstStop() {
        launch()
        for (tab in listOf(Tab.HOME, Tab.SUMMARY, Tab.TRENDS, Tab.ACTIVITY, Tab.INVESTMENTS)) {
            if (tab != Tab.HOME) goToTab(tab.labelRes)
            openTabTour()
            val stops = stopsOf(tab)
            assertStop(stops, 0)
            if (stops.size > 1) {
                tourButton(R.string.tour_next)
                assertStop(stops, 1)
                tourButton(R.string.tour_back)
                assertStop(stops, 0)
            }
            tourButton(R.string.tour_close)
            composeRule.waitUntilDoesNotExist(hasText(str(stops[0])), timeoutMillis = 10_000)
        }
    }

    @Test
    fun lastStopOfATabTourSaysDoneAndCloses() {
        launch()
        goToTab(Tab.ACTIVITY.labelRes)
        openTabTour()
        val stops = stopsOf(Tab.ACTIVITY)
        for (i in 1 until stops.size) {
            tourButton(R.string.tour_next)
            assertStop(stops, i)
        }
        tourButton(R.string.tour_done)
        composeRule.waitUntilDoesNotExist(hasText(str(stops.last())), timeoutMillis = 10_000)
        assertTrue(composeRule.onAllNodes(hasText(str(R.string.tour_done))).fetchSemanticsNodes().isEmpty())
    }

    /** While a tab tour is open the bottom tabs take no tap: the tab does not change. */
    @Test
    fun tabTourKeepsTheTabWhileItIsOpen() {
        launch()
        goToTab(Tab.SUMMARY.labelRes)
        openTabTour()
        assertStop(stopsOf(Tab.SUMMARY), 0)

        goToTab(Tab.ACTIVITY.labelRes)
        composeRule.onAllNodesWithText(str(Tab.TRENDS.labelRes)).onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText(str(Tab.SUMMARY.labelRes)) and hasAnyAncestor(hasTestTag("bottom-tabs"))).assertIsSelected()
        assertStop(stopsOf(Tab.SUMMARY), 0)
    }

    /** The Investments tour shows the price-off line while Market prices is off (the default). */
    @Test
    fun investmentsTourShowsThePriceOffLine() {
        launch()
        goToTab(Tab.INVESTMENTS.labelRes)
        openTabTour()
        tourButton(R.string.tour_next)
        tourButton(R.string.tour_next)
        awaitText(str(R.string.tour_inv_prices_off))
        assertPresent(strf(R.string.tutorial_step, 3, 4))
    }

    /** With Market prices on, the same stop explains the price line. */
    @Test
    fun investmentsTourShowsThePriceLineWhenMarketPricesIsOn() {
        MarketPricesSetting.set(context, true)
        launch()
        goToTab(Tab.INVESTMENTS.labelRes)
        openTabTour()
        tourButton(R.string.tour_next)
        tourButton(R.string.tour_next)
        awaitText(str(R.string.tour_inv_prices))
        assertPresent(strf(R.string.tutorial_step, 3, 4))
    }

    /** System Back closes an open tab tour and keeps the tab. */
    @Test
    fun systemBackClosesATabTour() {
        launch()
        goToTab(Tab.TRENDS.labelRes)
        openTabTour()
        val stops = stopsOf(Tab.TRENDS)
        assertStop(stops, 0)

        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitUntilDoesNotExist(hasText(str(stops[0])), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        composeRule.onNode(hasText(str(Tab.TRENDS.labelRes)) and hasAnyAncestor(hasTestTag("bottom-tabs"))).assertIsSelected()
    }
}
