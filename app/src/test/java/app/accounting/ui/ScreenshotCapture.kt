package app.accounting.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.onFirst
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.CurrencyEntity
import app.accounting.data.ForeignAmount
import app.accounting.data.RateEntity
import app.accounting.data.displayName
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotMoveEntity
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.RateState
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Opt-in: writes one PNG per key screen into $SCREENSHOTS_DIR (skipped when unset).
 * Synthetic data only, in an in-memory database: two years of rows, stock trades on tickers AAA, BBB, CCC,
 * crypto trades on the coins Alphacoin and Betacoin, and one deposit to the exchange.
 * Shots (PNG names in $SCREENSHOTS_DIR), 63 in all:
 * - 32 from [captureAllScreens] (incl. investments_crypto, crypto_cash, crypto_transfer_new, accounts, transfer_form).
 * - 11 from [captureHowToSteps] (incl. howto_crypto_trade_filled).
 * - 6 from [captureTutorial] (incl. tutorial_options, the options dialog after Start).
 * - 6 from [captureBudgetsSearchAndPrices]: budgets, summary_budgets, summary_budgets_year, activity_search, investments_prices, stock_market_symbol.
 * - 1 from [captureLanguageDialog]: settings_language.png, the Language dialog in Settings.
 * - 1 from [captureCashewImport]: import_cashew.png.
 * - 1 from [captureLockScreen]: lock_screen.png, the app lock screen.
 * - 7 currency shots: home_currencies, account_currencies, expense_currency, transfer_currency, opening_currency,
 *   trade_currency, exchange_cash_currencies.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class ScreenshotCapture {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    @Test
    fun captureAllScreens() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        seedLedger(repo, db, LocalDate.now())

        // Figures each shot waits for: a caption is on screen before its data, so waiting for captions is not enough.
        val homeTotal = formatCents(runBlocking { repo.observeBalances().first().values.sum() })
        val bankBalance = formatCents(runBlocking { repo.observeBalances().first().getValue(Store.BANK) })
        val cryptoCash = formatCents(runBlocking { repo.observeExchangeCash().first().totalCents })
        val prevMonth = YearMonth.from(LocalDate.now()).minusMonths(1)
        val monthBucket = formatCents(
            runBlocking {
                paymentBuckets(repo.observeTotalsByStoreMethod(prevMonth.atDay(1), prevMonth.atEndOfMonth()).first(), repo.observeAccounts().first())
            }.maxOf { it.second },
        )
        val yearBucket = formatCents(
            runBlocking {
                paymentBuckets(
                    repo.observeTotalsByStoreMethod(LocalDate.of(prevMonth.year, 1, 1), LocalDate.of(prevMonth.year, 12, 31)).first(),
                    repo.observeAccounts().first(),
                )
            }.maxOf { it.second },
        )
        val earnedYear = formatCents(
            runBlocking {
                repo.observeIncomeTotalsByCategory(LocalDate.of(prevMonth.year, 1, 1), LocalDate.of(prevMonth.year, 12, 31)).first().sumOf { it.total }
            },
        )
        val salaryName = runBlocking { db.categoryDao().getAll().first { it.key == "SALARY" }.displayName(context) }

        composeRule.setContent {
            AppTheme { AppShell(repo) }
        }

        // Home (starts here).
        awaitText(homeTotal)
        awaitAccounts()
        capture(outDir, "home.png")

        // Spending: the donut of the previous month, a complete month, then the year.
        tab(R.string.summary_title)
        awaitText(str(R.string.by_payment_method))
        composeRule.onNodeWithContentDescription(str(R.string.month_previous)).performClick()
        awaitText(monthBucket)
        awaitAccounts()
        capture(outDir, "spending_month.png")
        // Tap the largest category of the month: its entries (the first legend row is the largest).
        val largest = runBlocking {
            repo.observeTotalsByCategory(prevMonth.atDay(1), prevMonth.atEndOfMonth()).first().maxBy { it.total }
        }
        val largestName = runBlocking {
            db.categoryDao().getAll().first { it.id == largest.categoryId }.displayName(context)
        }
        composeRule.onNode(hasText(largestName) and hasClickAction()).performClick()
        // The first entry row and the total of the category (the seed's groceries rows) are both loaded.
        awaitText("Supermarket")
        awaitText(formatCents(largest.total))
        capture(outDir, "category_entries.png")
        back()
        segment(str(R.string.tab_year))
        awaitText(yearBucket)
        awaitAccounts()
        capture(outDir, "spending_year.png")

        // Earnings: the donut of the previous month (salary and side jobs), then the year. Same Summary tab, Earned segment.
        segment(str(R.string.tab_month))
        segment(str(R.string.earned_label))
        awaitText(salaryName)
        capture(outDir, "earnings_month.png")
        // The salary row is in the month view too: wait for the year's total, which only the year view shows.
        segment(str(R.string.tab_year))
        awaitText(earnedYear)
        capture(outDir, "earnings_year.png")

        // Trends: bank balance and flows per month, then per year, then card spending.
        tab(R.string.trends_title)
        awaitAccounts()
        awaitText(str(R.string.trends_flow))
        capture(outDir, "trends_monthly.png")
        // Same view as lines; switched back to bars so the views below stay bars.
        composeRule.onNodeWithContentDescription(str(R.string.trends_lines)).performClick()
        composeRule.waitForIdle()
        awaitText(str(R.string.trends_flow))
        capture(outDir, "trends_lines.png")
        composeRule.onNodeWithContentDescription(str(R.string.trends_bars)).performClick()
        composeRule.waitForIdle()
        awaitText(str(R.string.trends_flow))
        // The saved chart is below the fold: scroll to it, then back to the segments for the next view.
        // performScrollTo does nothing when the header is partly visible: scroll the column to its end instead.
        composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 4000f) }
        composeRule.waitForIdle()
        capture(outDir, "trends_saved.png")
        composeRule.onNode(hasText(str(R.string.tab_year)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForIdle()
        awaitYearlyTrends(LocalDate.now())
        capture(outDir, "trends_yearly.png")
        segment(str(R.string.tab_month))
        segment(str(R.string.trends_cards))
        awaitText(str(R.string.trends_cards_header))
        capture(outDir, "trends_cards.png")
        // By category, Monthly bars: the Cards view is the account segment, so All comes back first. Scroll to the bottom,
        // then choose Fuel (a row in every month) in the dropdown.
        segment(str(R.string.trends_all))
        composeRule.onNodeWithContentDescription(str(R.string.trends_bars)).performClick()
        awaitText(str(R.string.trends_flow))
        composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 4000f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(str(R.string.trends_by_category)).performScrollTo()
        composeRule.onNode(hasText(str(R.string.trends_category))).performClick()
        composeRule.waitForIdle()
        // The popup list is long: scroll the item into view before the tap.
        val fuel = str(R.string.category_fuel_tolls)
        composeRule.onNode(hasText(fuel) and hasClickAction()).performScrollTo().performClick()
        // Chosen: the field and the chart header (its title is the category) carry the name, the menu item is gone.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(fuel)).fetchSemanticsNodes().size == 2
        }
        composeRule.waitForIdle()
        // The popup has a scroll node too: scroll the page only after the menu closed. Then the chart is at the end.
        composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 4000f) }
        composeRule.waitForIdle()
        capture(outDir, "trends_category.png")

        // Activity: a complete month.
        tab(R.string.activity_title)
        composeRule.onNodeWithContentDescription(str(R.string.month_previous)).performClick()
        // Newest row of the previous month: waits for the asynchronous query, not only for idle.
        awaitText("Client lunch reimbursement")
        capture(outDir, "activity.png")

        // Expense form, empty.
        tab(R.string.tab_home)
        awaitText(str(R.string.home_total))
        composeRule.onNodeWithText(str(R.string.add_expense)).performClick()
        awaitText(str(R.string.edit_title_add))
        // The default category (Other) is loaded after the title: wait for it.
        awaitText("Other")
        awaitAccounts()
        capture(outDir, "expense_new.png")
        back()

        // Earning form, empty.
        composeRule.onNodeWithContentDescription(str(R.string.home_add_earning)).performClick()
        awaitText(str(R.string.edit_title_add_income))
        awaitAccounts()
        capture(outDir, "earning_new.png")
        back()

        // Settings, from the gear on Home.
        openSettings()
        awaitText(str(R.string.opening_title))
        capture(outDir, "settings.png")

        // Accounts page from Settings: bank, cash, the user's account, and a closed one in its own section.
        composeRule.onNode(hasText(str(R.string.acc_title)) and hasClickAction()).performScrollTo().performClick()
        awaitText(str(R.string.acc_closed))
        awaitText("Prepaid card")
        awaitAccounts()
        capture(outDir, "accounts.png")
        back()
        awaitText(str(R.string.opening_title))

        // Export and restore page; Back returns to Settings.
        composeRule.onNodeWithText(str(R.string.backup_title)).performScrollTo().performClick()
        awaitText(str(R.string.backup_restore))
        capture(outDir, "backup.png")
        back()
        awaitText(str(R.string.opening_title))

        // Automatic backup on (synthetic choice written to its prefs): the section with the file and the last backup.
        val autoPrefs = composeRule.activity.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)
        autoPrefs.edit()
            .putString("frequency", "WEEKLY")
            .putString("uri", "content://com.android.externalstorage.documents/document/primary%3ADownload%2Faccounting-backup.zip")
            .putLong("last_success", LocalDate.now().atTime(9, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            .commit()
        composeRule.onNodeWithText(str(R.string.backup_title)).performScrollTo().performClick()
        awaitText(str(R.string.backup_auto_change))
        composeRule.onNode(hasText(composeRule.activity.getString(R.string.backup_auto_last, "").trim(), substring = true)).performScrollTo()
        composeRule.waitForIdle()
        capture(outDir, "backup_auto.png")
        autoPrefs.edit().clear().commit()
        back()
        awaitText(str(R.string.opening_title))

        // Investments switch off: Home without Add trade and the Investments row, then back on for the pages below.
        composeRule.onNode(hasText(str(R.string.settings_investments_tab)) and isToggleable()).performClick()
        composeRule.waitForIdle()
        back()
        awaitText(homeTotal)
        awaitAccounts()
        capture(outDir, "home_no_investments.png")
        openSettings()
        awaitText(str(R.string.settings_investments_tab))
        composeRule.onNode(hasText(str(R.string.settings_investments_tab)) and isToggleable()).performClick()
        composeRule.waitForIdle()

        // Categories, earnings segment.
        composeRule.onNodeWithText(str(R.string.categories)).performClick()
        awaitText(str(R.string.cat_title))
        segment(str(R.string.cat_seg_expenses))
        // The list is lazy: scroll it to Mortgage so the row is composed and visible in the shot.
        // The list must be settled before the scroll looks for its last rows.
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(str(R.string.category_mortgage)))
        capture(outDir, "categories.png")
        back()

        // Opening balances.
        composeRule.onNodeWithText(str(R.string.opening_title)).performClick()
        awaitText(centsToInputText(250_000L))
        awaitAccounts()
        capture(outDir, "opening_balances.png")
        back()

        // Import, initial state.
        composeRule.onNodeWithText(str(R.string.import_from_excel)).performClick()
        awaitText(str(R.string.import_intro))
        capture(outDir, "import.png")
        back()
        back()
        awaitText(homeTotal)

        // Add transfer from Home: 300.00 from Bank to Savings (From is Bank by default).
        composeRule.onNodeWithContentDescription(str(R.string.transfer_title_add)).performClick()
        awaitText(str(R.string.transfer_title_add))
        awaitAccounts()
        typeInto(0, "300.00")
        typeInto(1, "Monthly savings")
        // Both sections offer every account: the second "Savings" chip is in To.
        composeRule.onAllNodes(hasText("Savings") and hasClickAction())[1].performClick()
        composeRule.waitForIdle()
        capture(outDir, "transfer_form.png")
        back()
        awaitText(homeTotal)

        // Home: tap the Bank account row, its movements; Back returns to Home.
        composeRule.onNode(hasText(str(R.string.store_bank)) and hasClickAction()).performClick()
        awaitText(str(R.string.movements_balance))
        // The rows load asynchronously: the total of the account is the last thing to show.
        awaitText(bankBalance)
        capture(outDir, "movements_account.png")
        back()
        awaitText(str(R.string.home_total))

        // Investments tab.
        tab(R.string.inv_title)
        awaitText(str(R.string.inv_holdings))
        capture(outDir, "investments.png")
        // Tap the holding AAA: its stock page; Back returns to the tab (at the top).
        composeRule.onNode(hasText("AAA") and hasClickAction()).performClick()
        awaitText(str(R.string.inv_price_label, "€"))
        // The trades of the stock load after its price row: wait for one of them.
        awaitText(str(R.string.inv_sell))
        capture(outDir, "investments_stock.png")
        back()
        awaitText(str(R.string.inv_holdings))
        // Other investments sit below the trades: scroll the column to its end.
        composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 4000f) }
        composeRule.waitForIdle()
        awaitText(str(R.string.inv_other_title))
        capture(outDir, "investments_other.png")

        // Crypto sub-tab: its section at the top of the page. The coin rows have no test tags: the cash row is found by its text.
        composeRule.onNode(sectionTab(str(R.string.inv_section_crypto))).performClick()
        composeRule.waitForIdle()
        awaitText(str(R.string.inv_crypto_cash))
        awaitText(cryptoCash)
        capture(outDir, "investments_crypto.png")
        // Cash on the exchange: the cash page with the deposits and withdrawals list.
        composeRule.onNode(hasText(str(R.string.inv_crypto_cash)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForIdle()
        awaitText(str(R.string.inv_crypto_transfers))
        awaitText(str(R.string.inv_crypto_deposit))
        awaitText(cryptoCash)
        capture(outDir, "crypto_cash.png")
        // Add deposit or withdrawal: the form; Back twice returns to the Investments tab.
        composeRule.onNodeWithText(str(R.string.inv_crypto_add_transfer)).performClick()
        awaitText(str(R.string.inv_crypto_account_note))
        awaitAccounts()
        capture(outDir, "crypto_transfer_new.png")
        back()
        awaitText(str(R.string.inv_crypto_transfers))
        back()
        awaitText(str(R.string.inv_crypto_cash))

        // New trade form on the Stocks sub-tab (Stock selected); Back returns to the tab.
        composeRule.onNode(sectionTab(str(R.string.inv_section_stocks))).performClick()
        composeRule.waitForIdle()
        awaitText(str(R.string.inv_holdings))
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).performClick()
        awaitText(str(R.string.inv_add_trade))
        awaitAccounts()
        capture(outDir, "trade_new.png")
        back()
    }

    /**
     * The category picker of the expense form for the how-to guide, on a 320 dp screen: the search field and the list.
     * The dialog with its text field only goes idle at 320 dp under Robolectric, so it has its own test.
     */
    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    @Test
    fun captureCategoryPickerHowTo() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        seedLedger(repo, db, LocalDate.now())

        composeRule.setContent {
            AppTheme { AppShell(repo) }
        }

        awaitText(str(R.string.home_total))
        composeRule.onNodeWithText(str(R.string.add_expense)).performClick()
        awaitText(str(R.string.edit_title_add))
        awaitAccounts()
        typeInto(0, "12.50")
        typeInto(1, "Supermarket")
        valueRow(R.string.edit_category)
        // The picker list is lazy: scroll it to Groceries so the row is composed.
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(str(R.string.category_groceries)))
        captureDialog(outDir, "howto_category_picker.png")
        db.close()
    }

    /** Step-by-step shots for the how-to guide; same seed and env var as [captureAllScreens], own database. */
    @Test
    fun captureHowToSteps() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        seedLedger(repo, db, LocalDate.now())

        composeRule.setContent {
            AppTheme { AppShell(repo) }
        }

        // Expense and earning are Duplicates of previous-month rows: the copy carries the category, so the picker dialog
        // is not opened at this width (it only goes idle at 320 dp, see captureCategoryPickerHowTo).
        tab(R.string.activity_title)
        composeRule.onNodeWithContentDescription(str(R.string.month_previous)).performClick()
        awaitText("Client lunch reimbursement")
        duplicateRow("Supermarket", str(R.string.category_groceries))
        typeInto(0, "12.50")
        typeInto(1, "Supermarket")
        segment(str(R.string.edit_seg_bank))
        segment(str(R.string.edit_seg_direct))
        capture(outDir, "howto_expense_filled.png")

        // Date picker over the same filled form, dismissed with Cancel.
        valueRow(R.string.edit_date)
        awaitText(str(R.string.edit_ok))
        captureDialog(outDir, "howto_date_picker.png")
        composeRule.onNodeWithText(str(R.string.edit_cancel)).performClick()
        back()
        tab(R.string.tab_home)

        // Refund: the Refund segment saves a negative expense.
        composeRule.onNodeWithText(str(R.string.add_expense)).performClick()
        awaitText(str(R.string.edit_title_add))
        awaitAccounts()
        segment(str(R.string.edit_type_refund))
        typeInto(0, "20.00")
        typeInto(1, "Returned item")
        capture(outDir, "howto_refund.png")
        back()

        // Earning: a Duplicate of the previous month's Salary row (category Salary and wages, Bank).
        tab(R.string.activity_title)
        duplicateRow("Salary", str(R.string.category_salary))
        typeInto(0, "1500.00")
        typeInto(1, "Salary")
        segment(str(R.string.edit_seg_bank))
        capture(outDir, "howto_earning_filled.png")
        back()

        // Edit an existing expense from Activity: previous month (still shown), the Supermarket row.
        awaitText("Client lunch reimbursement")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Supermarket"))
        composeRule.onNode(hasText("Supermarket") and hasClickAction()).performClick()
        awaitText(str(R.string.edit_delete))
        awaitAccounts()
        capture(outDir, "howto_edit_expense.png")
        back()

        // Activity, Transfers filter, on the most recent month with a cash withdrawal (months with monthValue % 3 == 1).
        segment(str(R.string.activity_filter_moves))
        var monthsBack = 1L
        while (LocalDate.now().minusMonths(monthsBack).monthValue % 3 != 1) monthsBack++
        // The screen is already one month back (the step above): one click less.
        repeat(monthsBack.toInt() - 1) {
            composeRule.onNodeWithContentDescription(str(R.string.month_previous)).performClick()
        }
        awaitText("Cash withdrawal")
        capture(outDir, "howto_activity_transfers.png")

        // Trade: Buy AAA, 10 shares at 25.00, total 250.00, Bank.
        tab(R.string.inv_title)
        awaitText(str(R.string.inv_holdings))
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).performClick()
        awaitText(str(R.string.inv_add_trade))
        awaitAccounts()
        segment(str(R.string.inv_buy))
        typeInto(0, "AAA")
        typeInto(1, "10")
        typeInto(2, "25.00")
        awaitText(formatCents(25_000L))
        capture(outDir, "howto_trade_filled.png")
        back()

        // Gift: a new stock buy with "Received as a gift" on, so the Account section is hidden. Back returns to the tab.
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).performClick()
        awaitText(str(R.string.inv_add_trade))
        awaitAccounts()
        segment(str(R.string.inv_asset_stock))
        segment(str(R.string.inv_buy))
        typeInto(0, "BBB")
        typeInto(1, "5")
        typeInto(2, "30.00")
        awaitText(formatCents(15_000L))
        composeRule.onNode(hasText(str(R.string.inv_gift_switch)) and isToggleable()).performScrollTo().performClick()
        composeRule.waitForIdle()
        capture(outDir, "howto_trade_gift.png")
        back()

        // Crypto trade: the Stock | Crypto switch, then Buy, Coin, Quantity and Amount (the price per coin is calculated).
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).performClick()
        awaitText(str(R.string.inv_add_trade))
        segment(str(R.string.inv_asset_crypto))
        segment(str(R.string.inv_buy))
        typeInto(0, "Alphacoin")
        typeInto(1, "0.01")
        typeInto(2, "260")
        // 260 euro for 0.01 coins: the price per coin is 26,000 euro (2_600_000 cents).
        awaitText(formatCents(2_600_000L))
        capture(outDir, "howto_crypto_trade_filled.png")
        back()

        // Settings from the gear: Opening balances, edit the bank amount (not saved).
        tab(R.string.tab_home)
        openSettings()
        awaitText(str(R.string.opening_title))
        composeRule.onNodeWithText(str(R.string.opening_title)).performClick()
        awaitText(centsToInputText(250_000L))
        awaitAccounts()
        typeInto(0, "2600.00")
        capture(outDir, "howto_opening_filled.png")
        back()
    }

    /**
     * Tour shots on an empty database: the welcome dialog, the options dialog after Start, step 1 on Home,
     * step 2 in the form, the Summary chart stop, the end stop.
     */
    /** Pots (synthetic): the Pots tab, a pot's page, the move form, the account page with its chart, the expense form. */
    @Test
    fun capturePots() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        val (emergency, repair) = seedPots(repo, db)
        try {
            // The Pots tab through AppShell: the bottom bar shows its six tabs, as on home.png.
            PotsSetting.set(context, true)
            composeRule.activity.setContent { AppTheme { AppShell(repo) } }
            awaitText(str(R.string.home_total))
            tab(R.string.pots_title)
            awaitText(str(R.string.pots_total))
            awaitText("Holiday")
            capture(outDir, "pots.png")

            composeRule.activity.setContent {
                AppTheme {
                    PotScreen(repo, emergency, onBack = {}, onAddMoney = {}, onTakeOut = {}, onOpenMove = {}, onOpenExpense = {})
                }
            }
            composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_part_of, formatCents(50_000), formatCents(80_000)), substring = true), timeoutMillis = 10_000)
            composeRule.waitForIdle()
            capture(outDir, "pot.png")

            composeRule.activity.setContent { AppTheme { PotMoveScreen(repo, emergency, null, takeOut = false, onDone = {}) } }
            awaitText(str(R.string.pot_free_in, str(R.string.edit_seg_bank), formatCents(50_000)))
            typeInto(0, "200")
            capture(outDir, "pot_add.png")

            composeRule.activity.setContent { AppTheme { MovementsScreen(repo, bankTarget(), onBack = {}, onOpen = {}, potsOn = true, onOpenPot = {}) } }
            awaitText(str(R.string.pot_free))
            capture(outDir, "account_pots.png")

            composeRule.activity.setContent {
                AppTheme { TransactionEditScreen(repo, id = repair, kind = TxKind.EXPENSE, onDone = {}, potsOn = true) }
            }
            awaitText(str(R.string.pot_covers_part, formatCents(50_000), formatCents(30_000)))
            capture(outDir, "expense_pot.png")

        } finally {
            PotsSetting.set(context, false)
            composeRule.activity.setContent { }
            composeRule.waitForIdle()
            db.close()
        }
    }

    private fun bankTarget() = MovementsTarget(
        title = str(R.string.edit_seg_bank), subtitle = "", from = MovementsTarget.FIRST_DAY, to = MovementsTarget.LAST_DAY,
        store = Store.BANK, expensesOnly = false, methods = emptyList(), totalLabel = str(R.string.movements_balance),
    )

    /**
     * Synthetic pots: Bank 2 000.00 and Cash 500.00. Emergency holds 500.00 from Bank and 300.00 from Cash. A car
     * repair of 800.00 paid from Emergency took only the 500.00 the Bank part held when it was saved (partly covered).
     * Holiday holds 200.00 from Bank. Returns the ids of Emergency and of the repair.
     */
    private fun seedPots(repo: AccountingRepository, db: AppDatabase): Pair<Long, Long> = runBlocking {
        val today = LocalDate.now()
        repo.setOpeningBalance(Store.BANK, 200_000, today.minusDays(10))
        repo.setOpeningBalance(Store.CASH, 50_000, today.minusDays(10))
        val emergency = repo.addPot("Emergency")
        val holiday = repo.addPot("Holiday")
        repo.addPotMove(PotMoveEntity(potId = emergency, date = today.minusDays(3), cents = 50_000, store = Store.BANK, currency = "EUR"))
        repo.addPotMove(PotMoveEntity(potId = emergency, date = today.minusDays(3), cents = 30_000, store = Store.CASH, currency = "EUR"))
        repo.ensureDefaultCategories()
        // CAR: the default category of car costs (Model.kt).
        val categoryId = db.categoryDao().findByKey("CAR")!!.id
        val repair = repo.addExpense(
            ExpenseEntity(
                date = today, amountCents = 80_000, description = "Car repair", categoryId = categoryId,
                store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
                kind = TxKind.EXPENSE, potId = emergency, potCents = 50_000,
            ),
        )
        repo.addPotMove(PotMoveEntity(potId = emergency, date = today, cents = 50_000, store = Store.BANK, currency = "EUR"))
        repo.addPotMove(PotMoveEntity(potId = holiday, date = today.minusDays(2), cents = 20_000, store = Store.BANK, currency = "EUR"))
        emergency to repair
    }

    @Test
    fun captureTutorial() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)

        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = true
        try {
            composeRule.setContent {
                AppTheme { AppShell(repo) }
            }
            awaitText(str(R.string.tutorial_start))
            captureDialog(outDir, "tutorial_welcome.png")

            // Start: step 1 on Home.
            composeRule.onNodeWithText(str(R.string.tutorial_start)).performSemanticsAction(SemanticsActions.OnClick)
            awaitText(str(R.string.tutorial_options_title))
            captureDialog(outDir, "tutorial_options.png")
            composeRule.onNodeWithText(str(R.string.tutorial_continue)).performSemanticsAction(SemanticsActions.OnClick)
            awaitText(str(R.string.tutorial_add_expense))
            capture(outDir, "tutorial_home.png")

            // Step 2: the form with an amount typed; the banner is at the top, Save stays below it.
            composeRule.onNodeWithText(str(R.string.add_expense)).performSemanticsAction(SemanticsActions.OnClick)
            awaitText(str(R.string.tutorial_fill_form))
            typeInto(0, "12.50")
            capture(outDir, "tutorial_form.png")

            // Save, then Next through every tab's tour stops; shots at the Summary chart and the end stop.
            composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)) and isEnabled(), timeoutMillis = 10_000)
            composeRule.onNodeWithText(str(R.string.edit_save)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            // After Save the tour walks every tab: Next until the Summary chart, then on to the last stop.
            awaitText(str(R.string.tour_home_accounts))
            tourNextUntil(R.string.tour_summary_chart)
            // The practice row loads after the title: wait for its category in the legend.
            awaitText("Other")
            capture(outDir, "tutorial_tour.png")
            tourNextUntil(R.string.tour_end)
            composeRule.waitForIdle()
            capture(outDir, "tutorial_finish.png")
        } finally {
            Tutorial.autoStartEnabled = false
        }
    }

    /** Import from Cashew: the preview of the synthetic Cashew export, with a fake file picker (no shot opens a real file). */
    @Test
    fun captureCashewImport() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        runBlocking { repo.addAccount("Savings") }
        val picker = CashewImportScreenTest.FakeFilePicker()
        val csv = File(context.cacheDir, "cashew-shot.csv")
            .apply { writeText(CashewImportScreenTest.FIXTURE, Charsets.UTF_8) }
        picker.picked = Uri.fromFile(csv)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = picker
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                AppTheme { CashewImportScreen(repo, onBack = {}) }
            }
        }
        awaitText(str(R.string.cashew_intro))
        composeRule.onNodeWithText(str(R.string.cashew_choose)).performClick()
        awaitText(str(R.string.cashew_accounts))
        capture(outDir, "import_cashew.png")
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    /** The lock screen of the app lock (Settings > App lock), as it shows behind the phone's unlock prompt. */
    @Test
    fun captureLockScreen() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        composeRule.setContent { AppTheme { LockScreen(onUnlock = {}) } }
        awaitText(str(R.string.app_lock_unlock))
        capture(outDir, "lock_screen.png")
    }

    /** Settings, App, Language: the choice dialog. Nothing is chosen, so the app is not restarted. */
    @Test
    fun captureLanguageDialog() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        composeRule.setContent { AppTheme { AppShell(repo) } }
        awaitText(str(R.string.home_total))
        openSettings()
        composeRule.onNode(hasText(str(R.string.settings_language)) and hasClickAction()).performScrollTo().performClick()
        awaitText(str(R.string.settings_language_it))
        captureDialog(outDir, "settings_language.png")
    }

    /**
     * Budgets, Activity search and market prices on a small synthetic ledger (this month and last month).
     * Market prices are on from the start with a fake fetch: no shot reaches the network.
     */
    @Test
    fun captureBudgetsSearchAndPrices() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        seedBudgetLedger(repo, db)
        // Fake prices: AAA has a price, the coin has none, so the status line reads "No price for: Alphacoin".
        val fakePrices: suspend (Collection<String>) -> Map<String, Long?> = { symbols ->
            symbols.associateWith { if (it == "AAA") 4_500L else null }
        }
        MarketPricesSetting.set(context, true)
        try {
            composeRule.setContent {
                AppTheme { AppShell(repo, fetchPrices = fakePrices) }
            }
            awaitText(str(R.string.home_total))

            // Budgets page: Settings (gear) > Monthly budgets. Back returns to Settings, then to Home.
            openSettings()
            composeRule.onNode(hasText(str(R.string.budgets_title)) and hasClickAction()).performScrollTo().performClick()
            awaitText(str(R.string.budgets_help))
            awaitText(formatCents(40_000))
            capture(outDir, "budgets.png")
            back()
            awaitText(str(R.string.opening_title))
            back()
            awaitText(str(R.string.home_total))

            // Summary, Spent, this month: scrolled to the end, so the Budgets rows (one category under, one over) are on screen.
            tab(R.string.summary_title)
            awaitText(str(R.string.budgets_title))
            composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 4000f) }
            composeRule.waitForIdle()
            capture(outDir, "summary_budgets.png")
            // Year: the yearly budgets (monthly budget times 12) against the year's spending, scrolled to the same place.
            composeRule.onNode(hasText(str(R.string.tab_year)) and hasClickAction()).performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 4000f) }
            composeRule.waitForIdle()
            awaitText(str(R.string.budgets_title_year))
            capture(outDir, "summary_budgets_year.png")
            composeRule.onNode(hasText(str(R.string.tab_month)) and hasClickAction()).performScrollTo().performClick()
            composeRule.waitForIdle()

            // Activity search: a query finds the bakery of last month and the one of this month.
            tab(R.string.activity_title)
            awaitText("Bakery bread")
            // A bakery in the previous year (10 June), so the search total spans two years: its year rows are opened for the shot.
            // It is filed under Groceries, not Other like the other bakeries, so the search shows the Category row with two categories.
            runBlocking {
                repo.addExpense(
                    ExpenseEntity(
                        date = LocalDate.of(LocalDate.now().year - 1, 6, 10),
                        amountCents = 1_000,
                        description = "Bakery",
                        categoryId = db.categoryDao().findByKey("GROCERIES")!!.id,
                        store = Store.BANK,
                        method = PaymentMethod.DIRECT,
                        source = Source.MANUAL,
                        sourceRef = null,
                        kind = TxKind.EXPENSE,
                    ),
                )
            }
            composeRule.onNodeWithContentDescription(str(R.string.search_open)).performClick()
            composeRule.waitForIdle()
            composeRule.onNode(hasSetTextAction()).performTextReplacement("bakery")
            awaitText("Bakery bread")
            awaitText("Bakery")
            val searchTotal = composeRule.activity.resources.getQuantityString(R.plurals.search_total, 3, 3)
            composeRule.onNode(hasText(searchTotal) and hasClickAction()).performClick()
            composeRule.waitForIdle()
            capture(outDir, "activity_search.png")
            composeRule.onNodeWithContentDescription(str(R.string.search_close)).performClick()
            composeRule.waitForIdle()

            // Investments with market prices on: the fetch runs on entry and the status line shows its result.
            tab(R.string.inv_title)
            awaitText(composeRule.activity.getString(R.string.inv_prices_missing, "Alphacoin"))
            awaitText(str(R.string.inv_holdings))
            capture(outDir, "investments_prices.png")

            // Stock page of AAA: the Market symbol row shows with the setting on.
            composeRule.onNode(hasText("AAA") and hasClickAction()).performClick()
            awaitText(str(R.string.inv_market_symbol))
            capture(outDir, "stock_market_symbol.png")
            back()
            awaitText(str(R.string.inv_holdings))
        } finally {
            MarketPricesSetting.set(context, false)
        }
    }

    /** A 50 USD entry on an account that holds EUR and USD: the converted value and its rate line. */
    @Test
    fun captureExpenseInCurrency() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        runBlocking {
            db.rateDao().upsertAll(listOf(app.accounting.data.RateEntity("EUR", LocalDate.now().minusDays(1), 0.9371)))
            db.currencyDao().upsertAll(listOf(app.accounting.data.CurrencyEntity("EUR", main = true, ratesThrough = LocalDate.of(2031, 12, 31))))
            repo.ensureDefaultCategories()
            repo.addAccount("Travel card").also { repo.setAccountCurrencies(it, listOf("EUR", "USD")) }
        }
        composeRule.activity.setContent {
            AppTheme { TransactionEditScreen(repo, null, TxKind.EXPENSE, onDone = {}, ensureRates = { _, _ -> true }) }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Travel card") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText("USD") and isSelectable())[0].performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextReplacement("50")
        composeRule.waitForIdle()
        // Locale-neutral: 46.86 reads 46,86 in Italian.
        composeRule.waitUntil(timeoutMillis = 10_000) { composeRule.onAllNodes(hasText("46", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
        capture(outDir, "expense_currency.png")
    }

    /** A USD to EUR transfer inside one account that holds both currencies, with the received value filled in. */
    @Test
    fun captureTransferInCurrency() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        runBlocking {
            db.rateDao().upsertAll(listOf(app.accounting.data.RateEntity("EUR", LocalDate.now().minusDays(1), 0.9371)))
            db.currencyDao().upsertAll(listOf(app.accounting.data.CurrencyEntity("EUR", main = true, ratesThrough = LocalDate.of(2031, 12, 31))))
            repo.addAccount("Travel card").also { repo.setAccountCurrencies(it, listOf("EUR", "USD")) }
        }
        composeRule.activity.setContent {
            AppTheme { AccountTransferEditScreen(repo, null, onDone = {}, ensureRates = { _, _ -> true }) }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText("Travel card") and isSelectable())[1].performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText("Travel card") and isSelectable())[0].performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextReplacement("100")
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) { composeRule.onAllNodes(hasText("106", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
        capture(outDir, "transfer_currency.png")
    }

    /** Opening balances with a EUR and a USD row for the same account, next to Bank and Cash. */
    @Test
    fun captureOpeningInCurrency() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        runBlocking {
            db.rateDao().upsertAll(listOf(app.accounting.data.RateEntity("EUR", LocalDate.now().minusDays(1), 0.9371)))
            db.currencyDao().upsertAll(listOf(app.accounting.data.CurrencyEntity("EUR", main = true, ratesThrough = LocalDate.of(2031, 12, 31))))
            repo.addAccount("Travel card").also { repo.setAccountCurrencies(it, listOf("EUR", "USD")) }
        }
        composeRule.activity.setContent {
            AppTheme { OpeningBalancesScreen(repo, onBack = {}, ensureRates = { _, _ -> true }) }
        }
        composeRule.waitForIdle()
        // Fields: Bank, Cash, then the card's EUR and USD.
        composeRule.onAllNodes(hasSetTextAction())[3].performTextReplacement("100")
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) { composeRule.onAllNodes(hasText("93", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
        capture(outDir, "opening_currency.png")
    }

    /** The made-up account of the currency screenshots: a card in euro and dollars, with 100.00 EUR of its own. */
    private fun seedTravelCard(repo: AccountingRepository, db: AppDatabase) = runBlocking {
        db.rateDao().upsertAll(listOf(app.accounting.data.RateEntity("EUR", LocalDate.now().minusDays(1), 0.9371)))
        db.currencyDao().upsertAll(listOf(app.accounting.data.CurrencyEntity("EUR", main = true, ratesThrough = LocalDate.of(2031, 12, 31))))
        repo.addAccount("Travel card").also { repo.setAccountCurrencies(it, listOf("EUR", "USD")) }
    }

    @Test
    fun captureTradeInCurrency() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        seedTravelCard(repo, db)
        composeRule.activity.setContent { AppTheme { TradeEditScreen(repo, null, onDone = {}) } }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Travel card").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText("USD") and isSelectable()).onFirst().performClick()
        composeRule.waitForIdle()
        // Fields: stock, quantity, price per share. The total is 250.00 USD, 234.28 EUR at the rate.
        typeInto(0, "AAA")
        typeInto(1, "10")
        typeInto(2, "25")
        composeRule.waitUntil(timeoutMillis = 10_000) { composeRule.onAllNodes(hasText("234", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
        capture(outDir, "trade_currency.png")
    }

    private fun typeInto(index: Int, text: String) {
        composeRule.onAllNodes(hasSetTextAction())[index].performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun valueRow(labelId: Int) {
        composeRule.onNode(hasText(str(labelId)) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    private fun str(id: Int, vararg args: Any): String = ApplicationProvider.getApplicationContext<android.content.Context>().getString(id, *args)
private fun strf(id: Int, vararg args: Any): String = checkNotNull(ApplicationProvider.getApplicationContext<Context>()).getString(id, *args)

    /** Bottom tab by its label: the tab is selectable; a row with the same words on Home is not. */
    private fun tab(labelId: Int) {
        composeRule.onNode(hasText(str(labelId)) and hasClickAction() and isSelectable()).performClick()
        composeRule.waitForIdle()
    }

    /** Settings is a full-screen page opened from the gear at the top right of Home. */
    private fun openSettings() {
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitForIdle()
    }

    private fun segment(label: String) {
        composeRule.onNode(hasText(label) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    /** Presses Next until the card shows [stopText]. */
    private fun tourNextUntil(stopText: Int) {
        while (composeRule.onAllNodes(hasText(str(stopText))).fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithText(str(R.string.tour_next)).performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
        }
        awaitText(str(stopText))
    }

    /**
     * Home with a dollar account: the account line shows its own amount and its euro value under it, and the rates
     * note sits under the total. The app background is drawn behind the page, as in the app, so dark theme is right.
     */
    @Test
    fun captureHomeCurrencies() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        val today = LocalDate.now()
        runBlocking {
            db.currencyDao().upsertAll(listOf(CurrencyEntity("EUR", main = true, ratesThrough = today)))
            db.rateDao().upsertAll(listOf(RateEntity("EUR", today, 0.92)))
            val bank = repo.addAccount("Savings")
            repo.setAccountCurrencies(bank, listOf("EUR", "USD"))
            repo.setOpeningBalance(bank, 150_000L, today.minusMonths(1))
            db.expenseDao().insert(
                ExpenseEntity(
                    date = today.minusMonths(1), amountCents = 46_000L, description = "", categoryId = null, store = bank,
                    method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.OPENING,
                    currency = "USD", nativeCents = 50_000L, rateState = RateState.MANUAL,
                ),
            )
            repo.setOpeningBalance(Store.CASH, 12_000L, today.minusMonths(1))
        }
        composeRule.setContent {
            AppTheme {
                Box(Modifier.fillMaxSize().background(appColors().background)) {
                    HomeScreen(
                        repository = repo,
                        onAddExpense = {},
                        onAddEarning = {},
                        onAddTransfer = {},
                        onAddTrade = {},
                        onOpenInvestments = {},
                        onOpenSettings = {},
                        onOpenMovements = {},
                    )
                }
            }
        }
        awaitText(str(R.string.home_total))
        awaitText("Savings")
        // The dollar amount sits in the account's supporting line, next to its euro value: wait for it as a part of the text.
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(50_000L, currency = "USD"), substring = true), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        capture(outDir, "home_currencies.png")
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    /** The account dialog's currency picker with a dollar account: euro and dollar, both marked as having entries. */
    @Test
    @Config(sdk = [36], qualifiers = "en-rUS-w320dp-h640dp-xxhdpi")
    fun captureAccountCurrencies() {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        val day = LocalDate.now().minusMonths(1)
        runBlocking {
            val savings = repo.addAccount("Savings")
            repo.setAccountCurrencies(savings, listOf("EUR", "USD"))
            repo.setOpeningBalance(savings, 150_000L, day)
            db.expenseDao().insert(
                ExpenseEntity(
                    date = day, amountCents = 46_000L, description = "", categoryId = null, store = savings,
                    method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.OPENING,
                    currency = "USD", nativeCents = 50_000L, rateState = RateState.MANUAL,
                ),
            )
        }
        composeRule.setContent {
            AppTheme { Box(Modifier.fillMaxSize().background(appColors().background)) { AccountsScreen(repo, onBack = {}) } } }
        awaitText("Savings")
        composeRule.onNode(hasText("Savings") and hasClickAction()).performClick()
        composeRule.onNodeWithText(str(R.string.cur_currencies)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.cur_has_entries), substring = true), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        captureDialog(outDir, "account_currencies.png")
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    @Test
    fun captureBackupDriveLight() = captureBackupDrive("")

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-night-xxhdpi")
    fun captureBackupDriveDark() = captureBackupDrive("_dark")

    @Test
    @Config(qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
    fun captureBackupDriveItalian() = captureBackupDrive("_it")

    /** The automatic section with a chosen file (backup_auto_now) and the Save to Google Drive guide, in one theme and language. */
    private fun captureBackupDrive(suffix: String) {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        // Synthetic choice written straight to the preferences: weekly, a file, a last backup at 09:30 today.
        val autoPrefs = context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)
        autoPrefs.edit()
            .putString("frequency", "WEEKLY")
            .putString("uri", "content://com.android.externalstorage.documents/document/primary%3ADownload%2Faccounting-backup.zip")
            .putLong("last_success", LocalDate.now().atTime(9, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            .commit()

        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "2.5.1", onBack = {}) } }
        awaitText(str(R.string.backup_auto_now))
        composeRule.onNodeWithText(str(R.string.backup_auto_now)).performScrollTo()
        capture(outDir, "backup_auto_now$suffix.png")

        composeRule.onNodeWithText(str(R.string.backup_drive_row)).performScrollTo().performClick()
        awaitText(str(R.string.backup_drive_step_1))
        captureDialog(outDir, "backup_drive_guide$suffix.png")

        composeRule.onNodeWithText(str(R.string.tour_close)).performClick()
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
        autoPrefs.edit().clear().commit()
    }

    private fun awaitText(text: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** The user's account "Savings" is on screen: account chips and rows start with bank and cash only, until the accounts load. */
    private fun awaitAccounts() = awaitText("Savings")

    /** Opens the stored row with this text in Activity, taps Duplicate and waits until the copy has its [category]. */
    private fun duplicateRow(text: String, category: String) {
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
        composeRule.onNode(hasText(text) and hasClickAction()).performClick()
        awaitText(str(R.string.edit_delete))
        awaitAccounts()
        composeRule.onNodeWithText(str(R.string.edit_duplicate)).performScrollTo().performClick()
        awaitText(category)
    }

    /**
     * The yearly charts are drawn when the yearly data arrives. Until then the monthly charts stay on screen, with
     * the month as the header of each chart. Wait for the current year as a chart header (only the yearly charts
     * show it without the year selector) and for no monthly header left.
     */
    private fun awaitYearlyTrends(today: LocalDate) {
        val year = today.year.toString()
        val monthHeader = trendGroupName(today.monthValue, yearly = false, year = today.year)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(year)).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodes(hasText(monthHeader)).fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
    }

    @Test
    @Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun captureExchangeCashLight() = shotExchangeCash("exchange_cash_currencies.png")

    /** The Crypto cash page with euro, dollars and yen (its euro value typed by hand, no rate): the total, then each currency. */
    private fun shotExchangeCash(name: String) {
        val dir = System.getenv("SCREENSHOTS_DIR")
        Assume.assumeTrue(dir != null)
        val outDir = File(checkNotNull(dir)).apply { mkdirs() }
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
        Tutorial.autoStartEnabled = false
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        val today = LocalDate.now()
        mainCurrencyCode = "EUR"
        runBlocking {
            db.rateDao().upsertAll((1..60).map { RateEntity("EUR", today.minusDays(it.toLong()), 0.92) })
            db.currencyDao().upsertAll(listOf(CurrencyEntity("EUR", main = false, ratesThrough = today)))
            repo.addCryptoTransfer(today.minusDays(40), 40_000, "Bank to exchange", Store.CASH)
            repo.addCryptoTransfer(today.minusDays(10), 0, "Dollars in", Store.CASH, foreign = ForeignAmount("USD", 25_000))
            repo.addCryptoTransfer(today.minusDays(3), 0, "Dollars out", Store.CASH, foreign = ForeignAmount("USD", -5_000))
            repo.addCryptoTransfer(today.minusDays(5), 0, "Yen in", Store.CASH, foreign = ForeignAmount("JPY", 500_000, mainCents = 3_000))
        }
        composeRule.setContent {
            AppTheme { CryptoCashScreen(repo, onBack = {}, onOpenTransfer = {}, onAddTransfer = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.movements_balance)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        capture(outDir, name)
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun capture(outDir: File, name: String) {
        composeRule.waitForIdle()
        // Draw the decor view directly: Compose captureToImage waits for a window redraw that never comes on Robolectric.
        val root = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File(outDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREENSHOT $name ${bitmap.width}x${bitmap.height}")
    }

    /** Draws the newest dialog window (dialogs are separate windows, not in the activity decor view). */
    private fun captureDialog(outDir: File, name: String) {
        composeRule.waitForIdle()
        val root = checkNotNull(ShadowDialog.getLatestDialog()).window!!.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File(outDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREENSHOT $name ${bitmap.width}x${bitmap.height}")
    }

    /** Budgets on three expense categories, a bakery in each of two months (search), and two holdings (prices). */
    private fun seedBudgetLedger(repo: AccountingRepository, db: AppDatabase) = runBlocking {
        repo.ensureDefaultCategories()
        val byKey = db.categoryDao().getAll().associateBy { it.key }
        fun categoryId(key: String): Long = checkNotNull(byKey[key]) { "missing category $key" }.id
        val thisMonth = YearMonth.now().atDay(1)
        suspend fun expense(date: LocalDate, cents: Long, description: String, key: String) = repo.addExpense(
            ExpenseEntity(
                date = date,
                amountCents = cents,
                description = description,
                categoryId = categoryId(key),
                store = Store.BANK,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = TxKind.EXPENSE,
            ),
        )
        // Groceries 300,00 of 400,00 (under); Dining 125,00 of 100,00 (over); Fuel nothing of 200,00.
        repo.setCategoryBudget(categoryId("GROCERIES"), 40_000)
        repo.setCategoryBudget(categoryId("DINING"), 10_000)
        repo.setCategoryBudget(categoryId("FUEL_TOLLS"), 20_000)
        expense(thisMonth, 30_000, "Supermarket", "GROCERIES")
        expense(thisMonth, 12_500, "Restaurant", "DINING")
        expense(YearMonth.now().minusMonths(1).atDay(10), 1_000, "Bakery", OTHER_CATEGORY_KEY)
        expense(thisMonth, 2_000, "Bakery bread", OTHER_CATEGORY_KEY)
        repo.addTrade(YearMonth.now().minusMonths(2).atDay(5), "AAA", TradeSide.BUY, 3.0, 10_000, "", Store.BANK)
        repo.addCryptoTrade(YearMonth.now().minusMonths(2).atDay(7), "Alphacoin", TradeSide.BUY, 0.5, 40_000, "")
    }

    /**
     * Synthetic ledger: opening balances on 1 January of the previous year, then every month up to today
     * with salary, expenses on the bank, cash and a user's account ("Savings") and payment methods (credit card,
     * corporate card, refunds), a cash withdrawal, a closed account ("Prepaid card", empty), and trades. Rows dated after today are not written.
     */
    private fun seedLedger(repo: AccountingRepository, db: AppDatabase, today: LocalDate) = runBlocking {
        repo.ensureDefaultCategories()
        val byKey = db.categoryDao().getAll().associateBy { it.key }
        fun categoryId(key: String): Long = checkNotNull(byKey[key]) { "missing category $key" }.id

        val start = LocalDate.of(today.year - 1, 1, 1)
        repo.setOpeningBalance(Store.BANK, 250_000L, start)
        repo.setOpeningBalance(Store.CASH, 20_000L, start)
        val savings = repo.addAccount("Savings")
        repo.setOpeningBalance(savings, 150_000L, start)
        repo.addAccount("Prepaid card").let { repo.closeAccount(it) }

        suspend fun row(
            date: LocalDate,
            cents: Long,
            description: String,
            key: String?,
            store: Store,
            method: PaymentMethod,
            kind: TxKind,
        ) {
            if (date.isAfter(today)) return
            repo.addExpense(
                ExpenseEntity(
                    date = date,
                    amountCents = cents,
                    description = description,
                    categoryId = key?.let { categoryId(it) },
                    store = store,
                    method = method,
                    source = Source.MANUAL,
                    sourceRef = null,
                    kind = kind,
                ),
            )
        }

        var month = start
        while (!month.isAfter(today)) {
            val m = month.monthValue
            fun on(day: Int): LocalDate = month.withDayOfMonth(minOf(day, month.lengthOfMonth()))

            row(on(27), 240_000, "Salary", "SALARY", Store.BANK, PaymentMethod.DIRECT, TxKind.INCOME)
            if (m % 3 == 0) row(on(15), 30_000, "Freelance invoice", "SIDE_INCOME", Store.BANK, PaymentMethod.DIRECT, TxKind.INCOME)

            row(on(8), 16_000 + (m % 4) * 2_000L, "Supermarket", "GROCERIES", Store.BANK, PaymentMethod.DIRECT, TxKind.EXPENSE)
            row(on(12), 6_000, "Fuel", "FUEL_TOLLS", Store.BANK, PaymentMethod.CREDIT_CARD, TxKind.EXPENSE)
            row(on(14), 4_500, "Restaurant", "DINING", Store.BANK, PaymentMethod.CREDIT_CARD, TxKind.EXPENSE)
            row(on(5), 2_200, "Train ticket", "PUBLIC_TRANSPORT", Store.BANK, PaymentMethod.DIRECT, TxKind.EXPENSE)
            row(on(2), 4_000, "Gym membership", "SPORT", Store.BANK, PaymentMethod.DIRECT, TxKind.EXPENSE)
            row(on(4), 2_500, "Phone plan", "SUBSCRIPTIONS", Store.BANK, PaymentMethod.CREDIT_CARD, TxKind.EXPENSE)
            row(on(9), 400, "Coffee", "DINING", Store.CASH, PaymentMethod.DIRECT, TxKind.EXPENSE)
            row(on(20), 3_500, "Pizza with friends", "NIGHTS_OUT", Store.CASH, PaymentMethod.DIRECT, TxKind.EXPENSE)
            row(on(19), 1_200, "Cinema", "NIGHTS_OUT", savings, PaymentMethod.DIRECT, TxKind.EXPENSE)
            row(on(16), 3_000, "Bookstore", "BOOKS_STUDY", Store.BANK, PaymentMethod.CORPORATE_CARD, TxKind.EXPENSE)
            row(on(13), 6_000, "Client lunch", "DINING", Store.BANK, PaymentMethod.CORPORATE_CARD, TxKind.EXPENSE)
            row(on(28), -6_000, "Client lunch reimbursement", "DINING", Store.BANK, PaymentMethod.CORPORATE_CARD, TxKind.EXPENSE)
            row(on(22), 1_500, "Pharmacy", "HEALTH", Store.BANK, PaymentMethod.DIRECT, TxKind.EXPENSE)
            if (m % 2 == 0) row(on(18), 9_000, "Clothing shop", "CLOTHING", Store.BANK, PaymentMethod.CREDIT_CARD, TxKind.EXPENSE)
            if (m == 2 || m == 7) row(on(25), -2_500, "Online order refund", "CLOTHING", Store.BANK, PaymentMethod.CREDIT_CARD, TxKind.EXPENSE)
            if (m == 3 || m == 9) row(on(21), 18_000, "Car service", "CAR", Store.BANK, PaymentMethod.DIRECT, TxKind.EXPENSE)
            if (m == 6 || m == 12) row(on(23), 3_000, "Birthday gift", "GIFTS", savings, PaymentMethod.DIRECT, TxKind.EXPENSE)
            if (m % 3 == 1) {
                row(on(6), -20_000, "Cash withdrawal", null, Store.BANK, PaymentMethod.DIRECT, TxKind.TRANSFER)
                row(on(6), 20_000, "Cash withdrawal", null, Store.CASH, PaymentMethod.DIRECT, TxKind.TRANSFER)
            }
            // Other investments: transfer rows with investment words (pension fund, crypto, other securities).
            if (m % 3 == 0) row(on(11), -10_000, "Versamento fondo pensione", null, Store.BANK, PaymentMethod.DIRECT, TxKind.TRANSFER)
            if (m == 4 || m == 10) row(on(17), -5_000, "Acquisto Kraken", null, Store.BANK, PaymentMethod.DIRECT, TxKind.TRANSFER)
            if (m == 8) row(on(24), 30_000, "Vendita azioni", null, Store.BANK, PaymentMethod.DIRECT, TxKind.TRANSFER)
            month = month.plusMonths(1)
        }

        val prev = today.year - 1
        suspend fun trade(date: LocalDate, ticker: String, side: TradeSide, quantity: Double, cents: Long) {
            if (!date.isAfter(today)) repo.addTrade(date, ticker, side, quantity, cents, "", Store.BANK)
        }
        trade(LocalDate.of(prev, 2, 10), "AAA", TradeSide.BUY, 10.0, 50_000L)
        trade(LocalDate.of(prev, 4, 5), "BBB", TradeSide.BUY, 5.0, 25_000L)
        trade(LocalDate.of(prev, 9, 14), "CCC", TradeSide.BUY, 20.0, 40_000L)
        trade(LocalDate.of(prev, 11, 20), "AAA", TradeSide.SELL, 4.0, 26_000L)
        trade(LocalDate.of(today.year, 1, 15), "BBB", TradeSide.BUY, 3.0, 15_000L)
        repo.setPrice("AAA", 6_200L, today)
        repo.setPrice("BBB", 3_800L, today)

        // Crypto: one deposit to the exchange, then trades on Alphacoin and Betacoin; all dates are in the past.
        repo.addCryptoTransfer(today.minusMonths(5), 200_000L, "", Store.BANK)
        repo.addCryptoTrade(today.minusMonths(4), "Alphacoin", TradeSide.BUY, 0.05, 120_000L, "")
        repo.addCryptoTrade(today.minusMonths(3), "Betacoin", TradeSide.BUY, 2.0, 40_000L, "")
        repo.addCryptoTrade(today.minusMonths(1), "Betacoin", TradeSide.SELL, 2.0, 46_000L, "")
        repo.setPrice("Alphacoin", 2_600_000L, today)
    }
}
