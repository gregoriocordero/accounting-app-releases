package app.accounting.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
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

/**
 * The first-run tour on Robolectric, with synthetic rows only. The activity is re-set with setContent,
 * which starts a new composition (like a relaunch) on the same database and preferences.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalTestApi::class)
class TutorialTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
        Tutorial.autoStartEnabled = true
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
    }

    // JUnit runs this inside the compose rule, so the composition is still alive here: dispose it first,
    // or its Flow collectors query the closed database ("connection pool has been closed").
    @After
    fun tearDown() {
        Tutorial.autoStartEnabled = false
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    /** Starts (or restarts) the app on the test database. */
    private fun launch() {
        composeRule.activity.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitForIdle()
    }

    private fun awaitText(text: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun assertAbsent(text: String) {
        assertTrue(composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty())
    }

    private fun assertPresent(text: String) {
        assertTrue("$text is not shown", composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty())
    }

    private fun assertSelectedTab(labelId: Int) {
        composeRule.onNode(hasText(str(labelId)) and isSelectable()).assertIsSelected()
    }

    /** A real touch on a bottom tab by its label: a tab the tour does not allow ignores it. */
    private fun touchTab(labelId: Int) {
        composeRule.onAllNodesWithText(str(labelId)).onFirst().performClick()
        composeRule.waitForIdle()
    }

    /** Lets a row open (it loads on a background thread) before a check that nothing opened. */
    private fun settle() {
        Thread.sleep(1_500)
        composeRule.waitForIdle()
    }

    /** A real swipe on the bottom tab bar (as in SwipeNavigationTest): left goes to the next tab. */
    private fun swipeBar(left: Boolean) {
        composeRule.onNodeWithTag("bottom-tabs").performTouchInput {
            val y = centerY
            val from = if (left) Offset(width - 16f, y) else Offset(16f, y)
            val to = if (left) Offset(16f, y) else Offset(width - 16f, y)
            swipe(from, to)
        }
        composeRule.waitForIdle()
    }

    /** The stops of the first-run tour with every tab on but Pots (off by default), budgets on and market prices off (the defaults of a first start). */
    private fun tourStops(): List<TourStop> = fullTourStops(Tab.entries.filter { it != Tab.POTS }, marketPricesOn = false, budgetsOn = true)

    /** The card counts the Add expense and Fill form steps too: "Step x of N" with N = stops + 2. */
    private fun tourTotal(): Int = tourStops().size + 2

    /** Fresh first start, Add expense, the practice row saved: the tour is on its first stop (Home). */
    private fun tourToStopOne() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)
        continueOptions()
        awaitText(str(R.string.tutorial_add_expense))
        composeRule.onNodeWithText(str(R.string.add_expense)).performSemanticsAction(SemanticsActions.OnClick)
        awaitText(str(R.string.tutorial_fill_form))
        typeAndSave("12,50")
        assertStop(0)
    }

    /** The card shows stop [i]: its text, "Step i+3 of N", and the tab of the stop selected. */
    private fun assertStop(i: Int) {
        val stop = tourStops()[i]
        awaitText(str(stop.text))
        assertPresent(strf(R.string.tutorial_step, i + 3, tourTotal()))
        assertSelectedTab(stop.tab.labelRes)
    }

    private fun tourNext() {
        composeRule.onNodeWithText(str(R.string.tour_next)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun tourBack() {
        composeRule.onNodeWithText(str(R.string.tour_back)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** From stop 0, Next to stop [i], checking each stop on the way. */
    private fun tourNextTo(i: Int) {
        for (k in 1..i) {
            tourNext()
            assertStop(k)
        }
    }

    /** Next to the last stop, then Finish: the tour is marked done (the practice rows are gone by then). */
    private fun finishTour() {
        tourNextTo(tourStops().lastIndex)
        composeRule.onNodeWithText(str(R.string.tutorial_finish)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 10_000) { Tutorial.isDone(context) }
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.tour_end)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun tab(labelId: Int) {
        composeRule.onNode(hasText(str(labelId)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun rows(): List<ExpenseEntity> = runBlocking { db.expenseDao().getAll() }

    /** A synthetic row of the given source, saved before the app starts. */
    private fun seed(source: Source) = runBlocking {
        repo.ensureDefaultCategories()
        val other = checkNotNull(db.categoryDao().findByKey(OTHER_CATEGORY_KEY))
        repo.addExpense(
            ExpenseEntity(
                date = LocalDate.now(),
                amountCents = 4_200,
                description = "Synthetic",
                categoryId = other.id,
                store = Store.BANK,
                method = PaymentMethod.DIRECT,
                source = source,
                sourceRef = null,
            ),
        )
    }

    /** Fills the form (already open) with [amount], then taps Save once it is enabled. */
    private fun typeAndSave(amount: String) {
        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextInput(amount)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)) and isEnabled(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.edit_save)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    @Test
    fun tourAddsPracticeExpenseAndEndsWithBlankSheet() {
        tourToStopOne()
        // Stop 1 on Home: the practice row is there, tagged as TUTORIAL.
        assertEquals(listOf(Source.TUTORIAL), rows().map { it.source })

        // Every stop, Next by Next, then Finish.
        finishTour()

        // Blank sheet, tour done.
        assertTrue(rows().isEmpty())

        // A relaunch starts without the welcome.
        launch()
        awaitText(str(R.string.home_total))
        assertAbsent(str(R.string.tutorial_start))
    }

    /** Back returns one stop; the first stop offers no Back. */
    @Test
    fun nextAndBackMoveOneStopAtATime() {
        tourToStopOne()
        tourNextTo(1)
        tourBack()
        assertStop(0)
        assertTrue(composeRule.onAllNodes(hasText(str(R.string.tour_back))).fetchSemanticsNodes().isEmpty())
        tourNextTo(2)
    }

    /** Skip ends the tour at any stop: the practice rows go and the tour never opens again. */
    @Test
    fun skipEndsTheTourAtAnyStop() {
        tourToStopOne()
        tourNextTo(7)
        composeRule.onNodeWithText(str(R.string.tutorial_skip)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 10_000) { Tutorial.isDone(context) }
        composeRule.waitUntil(timeoutMillis = 10_000) { rows().isEmpty() }
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.tour_summary_budgets)), timeoutMillis = 10_000)
        assertAbsent(str(R.string.tutorial_add_expense))
    }

    @Test
    fun skipOnWelcomeEndsTheTourForGood() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_skip)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.tutorial_start)), timeoutMillis = 10_000)
        continueOptions()
        assertTrue(Tutorial.isDone(context))

        launch()
        awaitText(str(R.string.home_total))
        assertAbsent(str(R.string.tutorial_start))
    }

    @Test
    fun existingLedgerSkipsTheTourAndIsMarkedDone() {
        seed(Source.MANUAL)
        launch()
        awaitText(str(R.string.home_total))
        composeRule.waitUntil(timeoutMillis = 10_000) { Tutorial.isDone(context) }
        assertAbsent(str(R.string.tutorial_start))
        assertEquals(listOf(Source.MANUAL), rows().map { it.source })
    }

    @Test
    fun showTheTourFromSettingsKeepsManualRows() {
        seed(Source.MANUAL)
        Tutorial.markDone(context)
        launch()
        awaitText(str(R.string.home_total))

        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText(str(R.string.settings_tutorial)).performSemanticsAction(SemanticsActions.OnClick)
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)

        awaitText(str(R.string.tutorial_add_expense))
        composeRule.onNodeWithText(str(R.string.add_expense)).performSemanticsAction(SemanticsActions.OnClick)
        awaitText(str(R.string.tutorial_fill_form))
        typeAndSave("3,00")
        assertStop(0)
        finishTour()

        // The real row stays; only the practice row is gone.
        composeRule.waitUntil(timeoutMillis = 10_000) { rows().size == 1 }
        assertEquals(listOf(Source.MANUAL), rows().map { it.source })
    }

    @Test
    fun leftoverPracticeRowIsDeletedAtStart() {
        seed(Source.MANUAL)
        seed(Source.TUTORIAL)
        Tutorial.markDone(context)
        launch()
        awaitText(str(R.string.home_total))
        composeRule.waitUntil(timeoutMillis = 10_000) { rows().size == 1 }
        assertEquals(listOf(Source.MANUAL), rows().map { it.source })
    }

    /** The hint card must sit below the Home buttons, never over them (the tab content shrinks instead). */
    @Test
    fun hintDoesNotCoverHomeButtons() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)
        continueOptions()
        awaitText(str(R.string.tutorial_add_expense))

        val hint = composeRule.onNodeWithTag("tutorial_hint").fetchSemanticsNode().boundsInRoot
        val expense = composeRule.onNode(hasText(str(R.string.add_expense)) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val earning = composeRule.onNode(hasContentDescription(str(R.string.home_add_earning)) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val trade = composeRule.onNode(hasContentDescription(str(R.string.inv_add_trade)) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("Add expense (bottom ${expense.bottom}) overlaps the hint (top ${hint.top})", expense.bottom <= hint.top)
        assertTrue("Add earning (bottom ${earning.bottom}) overlaps the hint (top ${hint.top})", earning.bottom <= hint.top)
        assertTrue("Add trade (bottom ${trade.bottom}) overlaps the hint (top ${hint.top})", trade.bottom <= hint.top)
    }

    /** In landscape the Home buttons keep their 52dp height (label not clipped) and stay clear of the hint. */
    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun landscapeHomeButtonsKeepHeightAndClearTheHint() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)
        continueOptions()
        awaitText(str(R.string.tutorial_add_expense))

        val minHeight = with(composeRule.density) { 52.dp.toPx() }
        val hint = composeRule.onNodeWithTag("tutorial_hint").fetchSemanticsNode().boundsInRoot
        for (labelId in listOf(R.string.add_expense, R.string.home_add_earning, R.string.inv_add_trade)) {
            val name = str(labelId)
            // The quiet buttons carry their full name as the content description; their text is the short label.
            val matcher = if (labelId == R.string.add_expense) hasText(name) else hasContentDescription(name)
            val button = composeRule.onNode(matcher and hasClickAction()).fetchSemanticsNode().boundsInRoot
            assertTrue("$name height ${button.height}px is below 52dp ($minHeight px)", button.height >= minHeight)
            assertTrue("$name (bottom ${button.bottom}) overlaps the hint (top ${hint.top})", button.bottom <= hint.top)
        }
    }

    /** The options dialog after Start or Skip on the first start: wait for it, then Continue. */
    private fun continueOptions() {
        awaitText(str(R.string.tutorial_options_title))
        composeRule.onNodeWithText(str(R.string.tutorial_continue)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** The options dialog after Skip: the switches show their defaults, and a change applies at once. */
    @Test
    fun skipShowsTheOptionsOnceAndEndsTheTour() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_skip)).performSemanticsAction(SemanticsActions.OnClick)

        awaitText(str(R.string.tutorial_options_title))
        composeRule.onNode(hasText(str(R.string.settings_investments_tab)) and isToggleable()).assertIsOn()
        composeRule.onNode(hasText(str(R.string.settings_button_haptics)) and isToggleable()).assertIsOn()
        composeRule.onNode(hasText(str(R.string.settings_app_lock)) and isToggleable()).assertIsOff()

        composeRule.onNode(hasText(str(R.string.settings_button_haptics)) and isToggleable()).performClick()
        composeRule.waitForIdle()
        assertFalse(ButtonHapticsSetting.isOn(context))
        composeRule.onNode(hasText(str(R.string.settings_button_haptics)) and isToggleable()).assertIsOff()

        composeRule.onNodeWithText(str(R.string.tutorial_continue)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.tutorial_options_title)), timeoutMillis = 10_000)
        composeRule.waitUntil(timeoutMillis = 10_000) { Tutorial.isDone(context) }
        composeRule.waitForIdle()
        assertAbsent(str(R.string.tutorial_add_expense))
    }

    /** Start: the options dialog comes first, then Continue starts the tour on Home. */
    @Test
    fun startShowsTheOptionsThenTheTour() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)

        continueOptions()
        awaitText(str(R.string.tutorial_add_expense))
        assertAbsent(str(R.string.tutorial_options_title))
    }

    /** Turning the Investments tab off in the options hides the tab at once, after Continue too. */
    @Test
    fun turningOffTheInvestmentsTabInTheOptionsHidesTheTab() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_skip)).performSemanticsAction(SemanticsActions.OnClick)
        awaitText(str(R.string.tutorial_options_title))

        composeRule.onNode(hasText(str(R.string.settings_investments_tab)) and isToggleable()).performClick()
        composeRule.waitForIdle()
        assertFalse(InvestmentsSetting.isOn(context))
        composeRule.onNodeWithText(str(R.string.tutorial_continue)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.tutorial_options_title)), timeoutMillis = 10_000)
        composeRule.waitForIdle()

        // The bottom bar is there (Home is listed), and the Investments tab is not.
        assertTrue(composeRule.onAllNodes(hasText(str(R.string.tab_home)) and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
        assertAbsent(str(R.string.inv_title))
    }

    /** Show the tour from Settings: no options dialog, only the Welcome and then the tour. */
    @Test
    fun replayingTheTourFromSettingsHasNoOptions() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_skip)).performSemanticsAction(SemanticsActions.OnClick)
        continueOptions()
        composeRule.waitUntil(timeoutMillis = 10_000) { Tutorial.isDone(context) }

        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText(str(R.string.settings_tutorial)).performSemanticsAction(SemanticsActions.OnClick)
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)

        awaitText(str(R.string.tutorial_add_expense))
        assertAbsent(str(R.string.tutorial_options_title))
    }

    /** Step 1 (Add expense): every tab, bar swipe and Home button except Add expense is ignored. */
    @Test
    fun addExpenseStepIgnoresEverythingButAddExpense() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)
        continueOptions()
        awaitText(str(R.string.tutorial_add_expense))

        touchTab(R.string.summary_title)
        touchTab(R.string.trends_title)
        touchTab(R.string.activity_title)
        swipeBar(left = true)
        swipeBar(left = false)
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.onNode(hasContentDescription(str(R.string.home_add_earning)) and hasClickAction()).performClick()
        composeRule.waitForIdle()

        // Still Home and still step 1: no tab, no form, no Settings.
        assertPresent(str(R.string.tutorial_add_expense))
        assertPresent(str(R.string.add_expense))
        assertAbsent(str(R.string.tutorial_fill_form))
        assertAbsent(str(R.string.settings_tutorial))
        assertTrue(rows().isEmpty())
    }

    /** The Add expense step lights its button and lets a real touch through: the form opens, the other Home buttons do not. */
    @Test
    fun addExpenseStepTouchOpensTheForm() {
        launch()
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)
        continueOptions()
        awaitText(str(R.string.tutorial_add_expense))
        composeRule.onNodeWithText(str(R.string.add_expense)).performClick()
        awaitText(str(R.string.tutorial_fill_form))
    }

    /** During the tour the bottom tabs, the swipes and the content take no touch; only the card answers. */
    @Test
    fun tourTakesNoTabSwipeOrTouch() {
        tourToStopOne()
        touchTab(R.string.summary_title)
        touchTab(R.string.activity_title)
        swipeBar(left = true)
        swipeBar(left = false)
        composeRule.onNodeWithText(str(R.string.add_expense)).performClick()
        settle()
        assertStop(0)
        assertAbsent(str(R.string.tutorial_fill_form))
    }

    /** A tap on an entry in Activity opens nothing while its stop is shown. */
    @Test
    fun tourTapOnAnEntryOpensNothing() {
        // A real row makes the Activity list show an entry to tap; the ledger is not empty, so the tour is replayed.
        seed(Source.MANUAL)
        Tutorial.markDone(context)
        launch()
        awaitText(str(R.string.home_total))
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText(str(R.string.settings_tutorial)).performSemanticsAction(SemanticsActions.OnClick)
        awaitText(str(R.string.tutorial_start))
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)
        awaitText(str(R.string.tutorial_add_expense))
        composeRule.onNodeWithText(str(R.string.add_expense)).performSemanticsAction(SemanticsActions.OnClick)
        awaitText(str(R.string.tutorial_fill_form))
        typeAndSave("3,00")
        assertStop(0)
        val activityStop = tourStops().indexOfFirst { it.tab == Tab.ACTIVITY }
        tourNextTo(activityStop)

        awaitText("Synthetic")
        composeRule.onNodeWithText("Synthetic").performClick()
        settle()
        // The entry did not open: the same stop is still shown, and both rows are there.
        assertStop(activityStop)
        assertEquals(2, rows().size)
    }

    /** After Finish every tab, swipe and button works again. */
    @Test
    fun afterTheTourEveryTabAndButtonWorksAgain() {
        tourToStopOne()
        finishTour()
        assertTrue(rows().isEmpty())

        touchTab(R.string.trends_title)
        assertSelectedTab(R.string.trends_title)
        swipeBar(left = false)
        swipeBar(left = false)
        assertPresent(str(R.string.add_expense))
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitForIdle()
        assertPresent(str(R.string.settings_tutorial))
    }

    private fun strf(id: Int, vararg args: Any): String = context.getString(id, *args)
}
