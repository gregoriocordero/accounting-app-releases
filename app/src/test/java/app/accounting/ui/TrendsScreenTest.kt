package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextLayoutResult
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.defaultCategoryNameRes
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.YearMonth

/**
 * Trends on Robolectric with synthetic rows: the Saved chart shows for All and each account but not for Cards,
 * and the five account segments each fit on one line on a 360 dp phone.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class TrendsScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun seed() = runBlocking {
        repo.ensureDefaultCategories()
        val salary = db.categoryDao().findByKey("SALARY")!!.id
        val home = db.categoryDao().findByKey("HOME")!!.id
        val day = LocalDate.now().withDayOfMonth(1)
        suspend fun row(cents: Long, kind: TxKind, categoryId: Long?, method: PaymentMethod = PaymentMethod.DIRECT) =
            db.expenseDao().insert(
                ExpenseEntity(
                    date = day,
                    amountCents = cents,
                    description = "Synthetic",
                    categoryId = categoryId,
                    store = Store.BANK,
                    method = method,
                    source = Source.MANUAL,
                    sourceRef = null,
                    kind = kind,
                ),
            )
        row(100_000, TxKind.INCOME, salary)
        row(40_000, TxKind.EXPENSE, home)
        row(12_000, TxKind.EXPENSE, home, PaymentMethod.CREDIT_CARD)
    }

    private fun showScreen() {
        composeRule.setContent { AppTheme { TrendsScreen(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tab_month)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun selectAccount(labelId: Int) {
        composeRule.onNode(hasText(str(labelId)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun savedChartShowsForAllButNotForCards() {
        seed()
        showScreen()
        // All is the default account segment.
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.trends_saved)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.trends_saved)).performScrollTo().assertIsDisplayed()

        selectAccount(R.string.trends_cards)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.trends_cards_header)), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText(str(R.string.trends_saved))).assertCountEquals(0)
    }

    /** A user's account (open) and a closed one, with their keys; the chips show their names. */
    private data class Accounts(val savings: Store, val oldCard: Store)

    private fun seedAccounts(): Accounts = runBlocking {
        val savings = repo.addAccount("Savings")
        val oldCard = repo.addAccount("Old card")
        repo.closeAccount(oldCard)
        Accounts(savings, oldCard)
    }

    private fun checkAccountLabels(labels: List<String>) {
        seedAccounts()
        showScreen()
        // The chips are rebuilt when the accounts load, so wait for each label and read its layout again.
        for (text in labels) {
            composeRule.waitUntilAtLeastOneExists(hasText(text) and hasClickAction(), timeoutMillis = 10_000)
        }
        composeRule.waitForIdle()
        for (text in labels) {
            val segment = composeRule.onNode(hasText(text) and hasClickAction())
            segment.assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            val found = runCatching {
                composeRule.waitUntil(timeoutMillis = 10_000) {
                    layouts.clear()
                    composeRule.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().firstOrNull()
                        ?.config?.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                    layouts.isNotEmpty()
                }
            }
            assertTrue("no text layout for $text", found.isSuccess)
            layouts.forEach { layout ->
                assertTrue("\"$text\" wraps to ${layout.lineCount} lines", layout.lineCount == 1)
                assertFalse("\"$text\" is ellipsized", layout.isLineEllipsized(0))
                assertTrue(
                    "\"$text\" is ${layout.size.width}px, segment is ${layout.layoutInput.constraints.maxWidth}px",
                    layout.size.width <= layout.layoutInput.constraints.maxWidth,
                )
            }
        }
    }

    @Test
    fun englishAccountLabelsFitOnOneLine() = checkAccountLabels(
        listOf(str(R.string.trends_all), str(R.string.edit_seg_bank), str(R.string.edit_seg_cash), "Savings", "Old card", str(R.string.trends_cards)),
    )

    @Test
    @Config(sdk = [36], qualifiers = "it-w360dp-h640dp")
    fun italianAccountLabelsFitOnOneLine() = checkAccountLabels(
        listOf(str(R.string.trends_all), str(R.string.edit_seg_bank), str(R.string.edit_seg_cash), "Savings", "Old card", str(R.string.trends_cards)),
    )

    private fun linesSegment() = composeRule.onNode(hasContentDescription(str(R.string.trends_lines)) and hasClickAction())

    private fun prefsLines(): Boolean =
        context.getSharedPreferences("trends", android.content.Context.MODE_PRIVATE).getBoolean("lines", false)

    /** Stands in for the tab bar: "leave" removes the Trends composition, "return" creates a new one. */
    @Composable
    private fun TabHost(repo: AccountingRepository) {
        var onTrends by remember { mutableStateOf(true) }
        Column {
            Text("leave", Modifier.clickable { onTrends = false })
            if (onTrends) TrendsScreen(repo) else Text("other tab")
            Text("return", Modifier.clickable { onTrends = true })
        }
    }

    @Test
    fun linesSwitchSurvivesLeavingTheTab() {
        seed()
        composeRule.setContent { AppTheme { TabHost(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tab_month)), timeoutMillis = 10_000)
        linesSegment().performClick()
        composeRule.waitForIdle()
        linesSegment().assertIsSelected()
        composeRule.onNodeWithText(str(R.string.trends_flow)).performScrollTo().assertIsDisplayed()
        assertTrue(prefsLines())

        composeRule.onNodeWithText("leave").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("other tab").assertIsDisplayed()
        composeRule.onNodeWithText("return").performClick()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(str(R.string.trends_lines)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        linesSegment().assertIsSelected()
    }

    @Test
    fun barsIsTheDefaultChoice() {
        seed()
        showScreen()
        composeRule.onNode(hasContentDescription(str(R.string.trends_bars)) and hasClickAction()).assertIsSelected()
        assertFalse(prefsLines())
    }

    @Test
    @Config(sdk = [36], qualifiers = "it-w360dp-h640dp")
    fun italianBarsAndLinesLabels() {
        assertEquals("Barre", str(R.string.trends_bars))
        assertEquals("Linee", str(R.string.trends_lines))
        seed()
        showScreen()
        composeRule.onNode(hasContentDescription("Linee") and hasClickAction()).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Barre") and hasClickAction()).assertIsDisplayed()
    }

    /** The header buttons of the charts: each one carries [label] as its click label. */
    private fun openHeader(label: String) = composeRule.onAllNodes(
        SemanticsMatcher("click label is $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label },
    )

    @Test
    fun headerOpensTheCurrentMonthWithoutAnyTap() {
        seed()
        var target: MovementsTarget? = null
        composeRule.setContent { AppTheme { TrendsScreen(repo, onOpenMovements = { target = it }) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tab_month)), timeoutMillis = 10_000)
        composeRule.waitForIdle()

        // The first header is the Balance chart: it shows the current month of the current year.
        val now = YearMonth.now()
        openHeader(str(R.string.trends_see_movements))[0].assertTextContains(trendGroupName(now.monthValue, false, now.year))
        openHeader(str(R.string.trends_see_movements))[0].performScrollTo().performClick()
        composeRule.waitForIdle()

        val t = requireNotNull(target)
        assertEquals(now.atDay(1), t.from)
        assertEquals(now.atEndOfMonth(), t.to)
        assertEquals(monthLabel(now), t.title)
    }

    private fun categoryId(key: String): Long = runBlocking { db.categoryDao().findByKey(key)!!.id }

    private fun categoryName(key: String): String = str(defaultCategoryNameRes(key)!!)

    @Test
    fun byCategoryDropdownShowsTheChosenCategoryAndPicksAnotherInEveryAccount() {
        seed()
        composeRule.setContent { AppTheme { TrendsScreen(repo, TrendsState(categoryId = categoryId("HOME"))) } }
        composeRule.waitUntilAtLeastOneExists(hasText(categoryName("HOME")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.trends_by_category)).performScrollTo().assertIsDisplayed()

        // The field shows the name first; the chart title below it shows the same name.
        composeRule.onAllNodes(hasText(categoryName("HOME"))).onFirst().performScrollTo().performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(categoryName("SALARY")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(categoryName("SALARY")).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(categoryName("SALARY")).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText(categoryName("HOME")).assertCountEquals(0)

        // The category chart is shown under the Cards chart too: it ignores the account segment.
        selectAccount(R.string.trends_cards)
        composeRule.onNodeWithText(str(R.string.trends_by_category)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun categoryChartOpensTheEntriesOfTheTappedYear() {
        seed()
        val home = categoryId("HOME")
        var target: CategoryEntriesTarget? = null
        var period: BreakdownPeriod? = null
        composeRule.setContent {
            AppTheme {
                TrendsScreen(
                    repo,
                    TrendsState(yearly = true, categoryId = home),
                    onOpenCategoryEntries = { t, p -> target = t; period = p },
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(categoryName("HOME")), timeoutMillis = 10_000)
        // Three account charts and the category chart; the category chart is the last one and its only group is this year.
        val charts = composeRule.onAllNodes(hasTestTag("bar-chart"))
        composeRule.waitUntil(timeoutMillis = 10_000) { charts.fetchSemanticsNodes().size == 4 }
        charts[3].performScrollTo()
            .performTouchInput { click(Offset(width / 2f, height / 2f)) }
        composeRule.waitForIdle()
        openHeader(str(R.string.trends_see_movements)).get(3).performClick()
        composeRule.waitForIdle()

        val year = LocalDate.now().year
        val t = requireNotNull(target)
        assertEquals(CategoryKind.EXPENSE, t.kind)
        assertEquals(categoryName("HOME"), t.title)
        assertEquals(listOf(home), t.categoryIds)
        val p = requireNotNull(period)
        assertTrue(p.yearly)
        assertEquals(year, p.year)
        assertEquals(YearMonth.of(year, 1), p.month)
    }

    @Test
    fun yearChangeShowsTheNewYearInTheHeaderAndOpensItsMonth() {
        seed()
        val december = YearMonth.of(YearMonth.now().year - 1, 12)
        runBlocking {
            db.expenseDao().insert(
                ExpenseEntity(
                    date = december.atDay(15),
                    amountCents = 5_000,
                    description = "Synthetic",
                    categoryId = categoryId("HOME"),
                    store = Store.BANK,
                    method = PaymentMethod.DIRECT,
                    source = Source.MANUAL,
                    sourceRef = null,
                    kind = TxKind.EXPENSE,
                ),
            )
        }
        val state = TrendsState()
        var target: MovementsTarget? = null
        composeRule.setContent { AppTheme { TrendsScreen(repo, state, onOpenMovements = { target = it }) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tab_month)), timeoutMillis = 10_000)
        composeRule.waitForIdle()

        composeRule.runOnIdle { state.year = december.year }
        // The first header is the Balance chart: its selected group is December of the new year, with its value.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            // The short month no longer names the year, so wait for the new year's value too.
            runCatching { openHeader(str(R.string.trends_see_movements))[0].assertTextContains(formatCents(-5_000)) }.isSuccess
        }
        openHeader(str(R.string.trends_see_movements))[0].assertTextContains(trendGroupName(december.monthValue, false, december.year))
        openHeader(str(R.string.trends_see_movements))[0].performScrollTo().performClick()
        composeRule.waitForIdle()

        val t = requireNotNull(target)
        assertEquals(december.atDay(1), t.from)
        assertEquals(december.atEndOfMonth(), t.to)
        assertEquals(monthLabel(december), t.title)
    }

    private fun insertIncome(store: Store, cents: Long) = runBlocking {
        db.expenseDao().insert(
            ExpenseEntity(
                date = LocalDate.now().withDayOfMonth(1),
                amountCents = cents,
                description = "Synthetic",
                categoryId = categoryId("SALARY"),
                store = store,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = TxKind.INCOME,
            ),
        )
    }

    private fun accountChip(name: String) = composeRule.onNode(hasText(name) and hasClickAction())

    @Test
    fun accountChipsIncludeAUserAccountAndAClosedOne() {
        seed()
        seedAccounts()
        showScreen()
        accountChip("Savings").performScrollTo().assertIsDisplayed()
        accountChip("Old card").performScrollTo().performClick()
        composeRule.waitForIdle()
        accountChip("Old card").assertIsSelected()
    }

    @Test
    fun aUserAccountChartShowsItsOwnBalanceAndOpensItsMovements() {
        seed()
        val accounts = seedAccounts()
        insertIncome(accounts.savings, 30_000)
        var target: MovementsTarget? = null
        composeRule.setContent { AppTheme { TrendsScreen(repo, onOpenMovements = { target = it }) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tab_month)), timeoutMillis = 10_000)
        accountChip("Savings").performScrollTo().performClick()
        composeRule.waitForIdle()

        // The balance chart shows the account's own balance for the current month, not the bank's.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            runCatching { openHeader(str(R.string.trends_see_movements))[0].assertTextContains(formatCents(30_000)) }.isSuccess
        }
        openHeader(str(R.string.trends_see_movements))[0].performScrollTo().performClick()
        composeRule.waitForIdle()

        val now = YearMonth.now()
        val t = requireNotNull(target)
        assertEquals(accounts.savings, t.store)
        assertEquals("Savings", t.subtitle)
        assertEquals(now.atDay(1), t.from)
        assertEquals(monthLabel(now), t.title)
    }

    @Test
    fun goesBackToAllWhenTheChosenAccountIsDeleted() {
        seed()
        val accounts = seedAccounts()
        val state = TrendsState(store = accounts.savings)
        composeRule.setContent { AppTheme { TrendsScreen(repo, state) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tab_month)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        accountChip("Savings").assertIsSelected()

        runBlocking { repo.deleteAccount(accounts.savings) }
        composeRule.waitUntil(timeoutMillis = 10_000) { state.store == null }
        composeRule.waitForIdle()
        composeRule.onNode(hasText(str(R.string.trends_all)) and hasClickAction()).assertIsSelected()
    }

    @Test
    fun keepsTheChosenAccountWhileTheAccountsLoad() {
        seed()
        val accounts = seedAccounts()
        val state = TrendsState(store = accounts.savings)
        composeRule.setContent { AppTheme { TrendsScreen(repo, state) } }
        // Right after the first composition the accounts are not loaded yet: the choice must not change.
        assertEquals(accounts.savings, state.store)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tab_month)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        assertEquals(accounts.savings, state.store)
        accountChip("Savings").assertIsSelected()
    }

    @Test
    fun saverRoundTripKeepsAllCardsAndAnAccount() {
        fun roundTrip(state: TrendsState): TrendsState {
            val scope = SaverScope { true }
            val saved = with(TrendsState.Saver) { scope.save(state) }
            return requireNotNull(TrendsState.Saver.restore(requireNotNull(saved)))
        }

        val account = roundTrip(TrendsState(yearly = true, store = Store("ACCOUNT_3"), year = 2024, categoryId = 7L))
        assertEquals(Store("ACCOUNT_3"), account.store)
        assertFalse(account.cards)
        assertTrue(account.yearly)
        assertEquals(2024, account.year)
        assertEquals(7L, account.categoryId)

        val cards = roundTrip(TrendsState(cards = true))
        assertEquals(null, cards.store)
        assertTrue(cards.cards)

        val all = roundTrip(TrendsState())
        assertEquals(null, all.store)
        assertFalse(all.cards)
    }
}
