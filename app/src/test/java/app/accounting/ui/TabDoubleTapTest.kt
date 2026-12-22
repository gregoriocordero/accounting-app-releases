package app.accounting.ui

import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEditable
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A double tap on a bottom tab resets that tab to its default layout; a single tap, a slow pair of taps and a swipe
 * on the bar do not. Robolectric's clock does not move by itself: the slow cases advance it with ShadowSystemClock.
 * Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class TabDoubleTapTest {

    companion object {
        init {
            UpdateChecker.autoCheckEnabled = false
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

    /** A bottom tab: its label is selectable. */
    private fun tab(id: Int) = composeRule.onNode(hasText(str(id)) and isSelectable())

    private fun assertSelected(id: Int) {
        tab(id).assertIsSelected()
        composeRule.waitForIdle()
    }

    /** A segment of a control on the page (Spent, Month, Lines...): a selectable node with its text. */
    private fun segment(id: Int) = composeRule.onNode(hasText(str(id)) and isSelectable())

    private fun assertSegmentSelected(id: Int) {
        segment(id).assertIsSelected()
        composeRule.waitForIdle()
    }

    /** A segment shown as an icon (Bars, Lines): its label is the content description. */
    private fun iconSegment(id: Int) = composeRule.onNode(hasContentDescription(str(id)) and isSelectable())

    private fun click(id: Int) {
        segment(id).performClick()
        composeRule.waitForIdle()
    }

    /** Two taps on a bottom tab, as quick as the test clock allows. */
    private fun doubleTap(id: Int) {
        waitPastDoubleTap()
        tab(id).performClick()
        tab(id).performClick()
        composeRule.waitForIdle()
    }

    /** One tap on a bottom tab, which starts a new pair: the clock has moved on since the last tap. */
    private fun tap(id: Int) {
        waitPastDoubleTap()
        tab(id).performClick()
        composeRule.waitForIdle()
    }

    /** Swipes on the bottom tab bar, along its middle. Finger left is the next tab. */
    private fun swipeBar(left: Boolean) {
        composeRule.onNodeWithTag("bottom-tabs").performTouchInput {
            val y = centerY
            val from = if (left) Offset(width - 16f, y) else Offset(16f, y)
            val to = if (left) Offset(16f, y) else Offset(width - 16f, y)
            swipe(from, to)
        }
        composeRule.waitForIdle()
    }

    /** Swipes across the middle of the tab content: a point of the page, not the bar and not a title. */
    private fun swipePage(left: Boolean) {
        composeRule.onNodeWithTag("tab-content").performTouchInput {
            val y = height * 0.5f
            val from = if (left) Offset(width - 16f, y) else Offset(16f, y)
            val to = if (left) Offset(16f, y) else Offset(width - 16f, y)
            swipe(from, to)
        }
        composeRule.waitForIdle()
    }

    /** Lets the clock pass the double-tap time: the next tap is a first tap. */
    private fun waitPastDoubleTap() {
        ShadowSystemClock.advanceBy(Duration.ofMillis(ViewConfiguration.getDoubleTapTimeout().toLong() + 100))
    }

    private fun assertPresent(text: String) {
        assertTrue("$text is not shown", composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty())
    }

    private fun assertAbsent(text: String) {
        assertTrue("$text is shown", composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())
    }

    /** A synthetic expense of [date] in the Other category, saved before the app starts. */
    private fun seed(date: LocalDate, description: String = "Synthetic", cents: Long = 1_000) = runBlocking {
        val repo = AccountingRepository(AppDatabase.get(context))
        repo.ensureDefaultCategories()
        val other = checkNotNull(AppDatabase.get(context).categoryDao().findByKey(OTHER_CATEGORY_KEY))
        repo.addExpense(
            ExpenseEntity(
                date = date,
                amountCents = cents,
                description = description,
                categoryId = other.id,
                store = Store.BANK,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
            ),
        )
    }

    /** The day header of today in the Activity list, as the list shows it. */
    private fun todayHeader(): String {
        val format = DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())
        return LocalDate.now().format(format).replaceFirstChar { it.uppercaseChar() }
    }

    @Test
    fun doubleTapOnSummaryResetsToSpentMonthAndCurrentMonth() {
        val now = YearMonth.now()
        awaitHome()
        tap(R.string.summary_title)
        click(R.string.earned_label)
        click(R.string.tab_year)
        swipePage(left = false)
        assertPresent(now.minusYears(1).year.toString())
        doubleTap(R.string.summary_title)
        assertSelected(R.string.summary_title)
        assertSegmentSelected(R.string.spent_label)
        assertSegmentSelected(R.string.tab_month)
        assertPresent(monthShortLabel(now))
        assertAbsent(now.minusYears(1).year.toString())
    }

    @Test
    fun singleTapOnTheOpenTabChangesNothing() {
        awaitHome()
        tap(R.string.summary_title)
        click(R.string.earned_label)
        tap(R.string.summary_title)
        assertSelected(R.string.summary_title)
        assertSegmentSelected(R.string.earned_label)
    }

    @Test
    fun slowTapsOnTheSameTabDoNotReset() {
        awaitHome()
        tap(R.string.summary_title)
        click(R.string.earned_label)
        waitPastDoubleTap()
        tab(R.string.summary_title).performClick()
        composeRule.waitForIdle()
        assertSegmentSelected(R.string.earned_label)
    }

    @Test
    fun doubleTapOnTrendsKeepsLinesAndResetsTheRest() {
        val now = YearMonth.now()
        // Last year's data lets the monthly view step back a year.
        seed(LocalDate.now().minusYears(1))
        awaitHome()
        tap(R.string.trends_title)
        swipePage(left = false)
        composeRule.waitUntilAtLeastOneExists(hasText((now.year - 1).toString()), timeoutMillis = 10_000)
        iconSegment(R.string.trends_lines).performClick()
        composeRule.waitForIdle()
        click(R.string.tab_year)
        click(R.string.trends_cards)
        doubleTap(R.string.trends_title)
        assertSelected(R.string.trends_title)
        assertSegmentSelected(R.string.tab_month)
        assertSegmentSelected(R.string.trends_all)
        iconSegment(R.string.trends_lines).assertIsSelected()
        assertPresent(now.year.toString())
        assertAbsent((now.year - 1).toString())
    }

    @Test
    fun activityDoubleTapClosesSearchAndResetsMonthAndFilter() {
        val now = YearMonth.now()
        awaitHome()
        tap(R.string.activity_title)
        swipePage(left = true)
        assertPresent(monthShortLabel(now.plusMonths(1)))
        click(R.string.activity_filter_spent)
        composeRule.onNodeWithContentDescription(str(R.string.search_open)).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(isEditable()).performTextInput("Synthetic query")
        composeRule.waitForIdle()
        doubleTap(R.string.activity_title)
        assertSelected(R.string.activity_title)
        composeRule.onNodeWithContentDescription(str(R.string.search_open)).assertIsDisplayed()
        assertSegmentSelected(R.string.activity_filter_all)
        assertPresent(monthShortLabel(now))
        assertAbsent(monthShortLabel(now.plusMonths(1)))
        composeRule.onNodeWithContentDescription(str(R.string.search_open)).performClick()
        composeRule.waitForIdle()
        assertAbsent("Synthetic query")
    }

    @Test
    fun activityDoubleTapReturnsAScrolledListToItsTop() {
        seed(LocalDate.now(), "Synthetic row")
        for (i in 1..60) seed(LocalDate.now(), "Synthetic $i")
        awaitHome()
        tap(R.string.activity_title)
        composeRule.waitUntilAtLeastOneExists(hasText(todayHeader()), timeoutMillis = 10_000)
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(60)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(todayHeader()).assertIsNotDisplayed()
        doubleTap(R.string.activity_title)
        composeRule.onNodeWithText(todayHeader()).assertIsDisplayed()
    }

    @Test
    fun doubleTapOnAnotherTabOpensItInItsDefaultLayout() {
        awaitHome()
        tap(R.string.summary_title)
        click(R.string.earned_label)
        tap(R.string.tab_home)
        assertSelected(R.string.tab_home)
        doubleTap(R.string.summary_title)
        assertSelected(R.string.summary_title)
        assertSegmentSelected(R.string.spent_label)
    }

    @Test
    fun doubleTapOnInvestmentsGoesBackToStocks() {
        awaitHome()
        tap(R.string.inv_title)
        click(R.string.inv_section_crypto)
        doubleTap(R.string.inv_title)
        assertSelected(R.string.inv_title)
        assertSegmentSelected(R.string.inv_section_stocks)
    }

    @Test
    fun quickTapThenSwipeOnTheBarIsNotADoubleTap() {
        awaitHome()
        tap(R.string.summary_title)
        val firstTap = ShadowSystemClock.nanoTime()
        click(R.string.earned_label)
        // The slides would move the clock past the double-tap time before the last tap: the clock is held while they run.
        composeRule.mainClock.autoAdvance = false
        swipeBar(left = true)
        swipeBar(left = false)
        val gapMillis = (ShadowSystemClock.nanoTime() - firstTap) / 1_000_000
        assertTrue("the swipes took $gapMillis ms, past the double-tap time", gapMillis < ViewConfiguration.getDoubleTapTimeout())
        tab(R.string.summary_title).performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertSelected(R.string.summary_title)
        assertSegmentSelected(R.string.earned_label)
    }

    @Test
    fun nothingResetsWhileTheTabTourRuns() {
        awaitHome()
        tap(R.string.summary_title)
        click(R.string.earned_label)
        composeRule.onNodeWithContentDescription(str(R.string.tour_tab_open)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(str(R.string.tour_close)).assertIsDisplayed()
        doubleTap(R.string.summary_title)
        composeRule.onNodeWithText(str(R.string.tour_close)).performClick()
        composeRule.waitForIdle()
        assertSegmentSelected(R.string.earned_label)
    }

}
