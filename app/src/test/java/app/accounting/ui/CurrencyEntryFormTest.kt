package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.printToLog
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.CurrencyEntity
import app.accounting.data.ExpenseEntity
import app.accounting.data.RateEntity
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The entry form in several currencies, on Robolectric. Synthetic data only: the accounts are "Synthetic dollars" and
 * "Synthetic both", and the rates are invented. Rates are stored as units per USD, so USD to EUR is the EUR rate itself.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CurrencyEntryFormTest {

    companion object {
        init {
            UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val today = LocalDate.now()
    private val yesterdayText = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
        .format(LocalDate.now().minusDays(1))
    private val yesterday = today.minusDays(1)

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private val save get() = str(R.string.edit_save)
    private val delete get() = str(R.string.edit_delete)
    private val bank get() = str(R.string.edit_seg_bank)
    private val inEuro get() = str(R.string.edit_in_main, "EUR")
    private val noRate get() = str(R.string.edit_rate_none, "EUR")

    /** Stores the closes of [currency] (units per USD) and marks them final to the end of 2031. EUR is the main currency. */
    private fun seedRates(currency: String, vararg closes: Pair<LocalDate, Double>) = runBlocking {
        db.rateDao().upsertAll(closes.map { RateEntity(currency, it.first, it.second) })
        db.currencyDao().upsertAll(listOf(CurrencyEntity(currency, main = currency == "EUR", ratesThrough = LocalDate.of(2031, 12, 31))))
    }

    private fun categoryId(key: String): Long = runBlocking {
        repo.ensureDefaultCategories()
        db.categoryDao().findByKey(key)!!.id
    }

    private fun seed(entry: ExpenseEntity): Long = runBlocking { repo.addExpense(entry) }

    private fun allRows(): List<ExpenseEntity> = runBlocking { db.expenseDao().getAll() }

    private fun row(
        description: String,
        amountCents: Long,
        store: Store,
        date: LocalDate,
        currency: String? = null,
        native: Long? = null,
        kind: TxKind = TxKind.EXPENSE,
        state: RateState? = null,
    ) = ExpenseEntity(
        date = date,
        amountCents = amountCents,
        description = description,
        categoryId = categoryId(if (kind == TxKind.INCOME) OTHER_INCOME_CATEGORY_KEY else "GROCERIES"),
        store = store,
        method = PaymentMethod.DIRECT,
        source = Source.MANUAL,
        sourceRef = null,
        kind = kind,
        currency = currency,
        nativeCents = native,
        rateState = state,
    )

    /** An account holding the given currencies, in that order. */
    private fun account(name: String, vararg codes: String): Store = runBlocking {
        repo.addAccount(name).also { repo.setAccountCurrencies(it, codes.toList()) }
    }

    private var pages = 0

    /** Shows the form for [id] (null: a new row), a copy of [copyOf], or an earning; [ensure] stands for ensureRates. */
    private fun showEdit(
        id: Long? = null,
        kind: TxKind = TxKind.EXPENSE,
        copyOf: Long? = null,
        ensure: suspend (String, LocalDate) -> Boolean = { _, _ -> true },
    ): () -> Boolean {
        var done = false
        runBlocking { repo.ensureDefaultCategories() }
        // A new page each time, as in AppShell: a form does not write again after its onDone.
        val page = ++pages
        composeRule.activity.setContent {
            AppTheme {
                key(page) { TransactionEditScreen(repo, id, kind, onDone = { done = true }, copyOf = copyOf, ensureRates = ensure) }
            }
        }
        composeRule.waitForIdle()
        return { done }
    }

    private fun chips(text: String) = composeRule.onAllNodes(hasText(text) and isSelectable())

    /** Typed text of the Nth text field of the form (the amount is the first). */
    private fun fieldText(index: Int): String? =
        composeRule.onAllNodes(hasSetTextAction())[index].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun typeAmount(text: String) {
        composeRule.onAllNodes(hasSetTextAction())[0].performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun tapSave() {
        composeRule.onNodeWithText(save).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    /** Opens the value row under the amount (the one in the main currency). Tests with a dialog run in a 320 dp window: a wider one never goes idle (see AccountsScreenTest). */
    private fun openInEuro() {
        composeRule.onNode(hasText(inEuro) and hasClickAction()).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).assertExists()
    }

    /** Types [text] in the dialog that shows the value in the main currency, then taps its Save. */
    private fun typeValueInDialog(text: String) {
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement(text)
        composeRule.onNode(hasText(save) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
    }

    @Test
    fun fiftyDollarsOnDecember18UsesTheCloseOfDecember17() {
        seedRates("EUR", LocalDate.of(2031, 12, 17) to 0.9371, LocalDate.of(2031, 12, 18) to 0.9999)
        val dollars = account("Synthetic dollars", "EUR", "USD")
        val id = seed(row("Synthetic dollar buy", 5_000, dollars, LocalDate.of(2031, 12, 18), currency = "USD", native = 5_000))
        assertEquals(RateState.FINAL, allRows().single { it.id == id }.rateState)
        showEdit(id)
        composeRule.waitUntilAtLeastOneExists(hasText(delete), timeoutMillis = 10_000)

        composeRule.onNodeWithText("€46.86").assertIsDisplayed()
        composeRule.onNodeWithText("1 USD = €0.9371 · Dec 17, 2031").assertIsDisplayed()
        composeRule.onNodeWithText(inEuro).assertIsDisplayed()
    }

    @Test
    fun mondayUsesTheCloseOfFriday() {
        // No Saturday close is stored: the Monday takes Friday's, the last close before it.
        seedRates("EUR", LocalDate.of(2031, 1, 10) to 0.9)
        val dollars = account("Synthetic dollars", "EUR", "USD")
        val id = seed(row("Synthetic dollar buy", 5_000, dollars, LocalDate.of(2031, 1, 13), currency = "USD", native = 5_000))
        assertEquals(4_500L, allRows().single { it.id == id }.amountCents)
        showEdit(id)
        composeRule.waitUntilAtLeastOneExists(hasText(delete), timeoutMillis = 10_000)
        composeRule.onNodeWithText("€45.00").assertIsDisplayed()
        composeRule.onNodeWithText("1 USD = €0.9000 · Jan 10, 2031").assertIsDisplayed()
    }

    @Test
    fun newDollarEntryIsConvertedAndSaved() {
        seedRates("EUR", yesterday to 0.9371)
        val dollars = account("Synthetic dollars", "EUR", "USD")
        val done = showEdit(null)
        composeRule.onNodeWithText(str(R.string.edit_title_add)).assertIsDisplayed()
        composeRule.onNode(hasText("Synthetic dollars") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        chips("USD").onFirst().performClick()
        composeRule.waitForIdle()
        typeAmount("50")
        composeRule.waitUntilAtLeastOneExists(hasText("€46.86"), timeoutMillis = 10_000)
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val saved = allRows().single()
        assertEquals(dollars, saved.store)
        assertEquals("USD", saved.currency)
        assertEquals(5_000L, saved.nativeCents)
        assertEquals(4_686L, saved.amountCents)
        assertEquals(RateState.FINAL, saved.rateState)
    }

    @Test
    fun refundInDollarsIsNegativeAndAnEarningIsPositive() {
        seedRates("EUR", yesterday to 0.9371)
        account("Synthetic dollars", "EUR", "USD")
        var done = showEdit(null)
        composeRule.onNodeWithText(str(R.string.edit_title_add)).assertIsDisplayed()
        composeRule.onNode(hasText("Synthetic dollars") and hasClickAction()).performClick()
        chips(str(R.string.edit_type_refund))[0].performClick()
        chips("USD").onFirst().performClick()
        typeAmount("10")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        val refund = allRows().single()
        assertEquals(-1_000L, refund.nativeCents)
        assertEquals(-937L, refund.amountCents)

        done = showEdit(null, kind = TxKind.INCOME)
        composeRule.onNodeWithText(str(R.string.edit_title_add_income)).assertIsDisplayed()
        composeRule.onNode(hasText("Synthetic dollars") and hasClickAction()).performClick()
        chips("USD").onFirst().performClick()
        typeAmount("20")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        val earning = allRows().single { it.kind == TxKind.INCOME }
        assertEquals(2_000L, earning.nativeCents)
        assertEquals(1_874L, earning.amountCents)
    }

    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    @Test
    fun noRateAsksForTheValueAndStoresItAsManual() {
        val dollars = account("Synthetic dollars", "EUR", "USD")
        val done = showEdit(null, ensure = { _, _ -> false })
        composeRule.onNode(hasText("Synthetic dollars") and hasClickAction()).performClick()
        chips("USD").onFirst().performClick()
        typeAmount("50")
        composeRule.onNodeWithText(noRate).assertIsDisplayed()
        composeRule.onNodeWithText(save).assertIsNotEnabled()

        openInEuro()
        typeValueInDialog("45,10")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_rate_typed)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(save).assertIsEnabled()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val saved = allRows().single()
        assertEquals(dollars, saved.store)
        assertEquals(4_510L, saved.amountCents)
        assertEquals(5_000L, saved.nativeCents)
        assertEquals(RateState.MANUAL, saved.rateState)
    }

    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    @Test
    fun useTheRateGivesTheConvertedValueBack() {
        seedRates("EUR", yesterday to 0.9371)
        account("Synthetic dollars", "EUR", "USD")
        showEdit(null)
        composeRule.onNode(hasText("Synthetic dollars") and hasClickAction()).performClick()
        chips("USD").onFirst().performClick()
        typeAmount("50")
        openInEuro()
        typeValueInDialog("40")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_rate_typed)), timeoutMillis = 10_000)

        openInEuro()
        composeRule.onNodeWithText(str(R.string.edit_rate_use)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("€46.86"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("1 USD = €0.9371 · $yesterdayText").assertIsDisplayed()
    }

    @Test
    fun renamingKeepsTheStoredValue() {
        seedRates("EUR", LocalDate.of(2031, 12, 17) to 0.9371)
        val dollars = account("Synthetic dollars", "EUR", "USD")
        val final = seed(row("Synthetic final", 5_000, dollars, LocalDate.of(2031, 12, 18), currency = "USD", native = 5_000))
        val manual = seed(
            row("Synthetic typed", 4_510, dollars, LocalDate.of(2031, 12, 18), currency = "USD", native = 5_000, state = RateState.MANUAL),
        )

        var done = showEdit(manual)
        composeRule.waitUntilAtLeastOneExists(hasText(delete), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.edit_rate_typed)).assertIsDisplayed()
        composeRule.onNode(hasText(str(R.string.edit_description))).performTextReplacement("Synthetic renamed")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        assertEquals(4_510L, allRows().single { it.id == manual }.amountCents)
        assertEquals(RateState.MANUAL, allRows().single { it.id == manual }.rateState)

        done = showEdit(final)
        composeRule.waitUntilAtLeastOneExists(hasText(delete), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.edit_description))).performTextReplacement("Synthetic renamed too")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        assertEquals(4_686L, allRows().single { it.id == final }.amountCents)
    }

    @Test
    fun aRefundThatRoundsToZeroInMainStillOpensAsARefund() {
        // Synthetic rate: 100 dong is under half a cent of euro, so the stored main amount is 0.
        // The entry is dated yesterday, so its rates are those of the day before (strict lookup).
        seedRates("EUR", yesterday.minusDays(1) to 0.9371)
        seedRates("VND", yesterday.minusDays(1) to 1_000_000.0)
        val store = account("Synthetic dong", "EUR", "VND")
        val id = seed(row("Synthetic dong refund", 0, store, yesterday, currency = "VND", native = -10_000, state = RateState.FINAL))
        val done = showEdit(id)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        assertEquals("100", fieldText(0))
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        val saved = allRows().single()
        assertEquals(-10_000L, saved.nativeCents)
        assertEquals("VND", saved.currency)
    }

    @Test
    fun changingTheDateChangesTheValueToTheRateOfThatDay() {
        // Rates: the day before yesterday closes at 0.9, yesterday at 0.9371. Today's entry uses yesterday's; an entry on
        // yesterday uses the day before's.
        val dayBefore = today.minusDays(2)
        seedRates("EUR", dayBefore to 0.9, yesterday to 0.9371)
        account("Synthetic dollars", "EUR", "USD")
        val done = showEdit(null)
        composeRule.onNode(hasText("Synthetic dollars") and hasClickAction()).performClick()
        chips("USD").onFirst().performClick()
        typeAmount("50")
        composeRule.waitUntilAtLeastOneExists(hasText("€46.86"), timeoutMillis = 10_000)

        composeRule.onNode(hasText(str(R.string.edit_date)) and hasClickAction()).performScrollTo().performClick()
        // The day cell is found in the unmerged tree: its text is not merged into the cell.
        // The day cell is a button inside the dialog; its text is a substring match of the day number.
        composeRule.onAllNodes(hasText(yesterday.dayOfMonth.toString(), substring = true) and hasAnyAncestor(isDialog()), useUnmergedTree = true).onFirst().performClick()
        composeRule.onNode(hasText(str(R.string.edit_ok)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("€45.00"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("1 USD = €0.9000 · ${dayBefore.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))}").assertIsDisplayed()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        val saved = allRows().single()
        assertEquals(4_500L, saved.amountCents)
        assertEquals(yesterday, saved.date)
    }

    @Test
    fun aStoredManualValueSurvivesRecreationAndRename() {
        seedRates("EUR", yesterday.minusDays(1) to 0.9371)
        val dollars = account("Synthetic dollars", "EUR", "USD")
        val id = seed(row("Synthetic dollar buy", 4_000, dollars, yesterday, currency = "USD", native = 5_000, state = RateState.MANUAL))
        runBlocking { repo.ensureDefaultCategories() }
        var done = false
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            AppTheme { TransactionEditScreen(repo, id, TxKind.EXPENSE, onDone = { done = true }, ensureRates = { _, _ -> true }) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        tester.emulateSavedInstanceStateRestore()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)

        composeRule.onAllNodes(hasSetTextAction())[1].performTextReplacement("Renamed buy")
        composeRule.waitForIdle()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done }
        val saved = allRows().single()
        assertEquals("Renamed buy", saved.description)
        assertEquals(RateState.MANUAL, saved.rateState)
        assertEquals(4_000L, saved.amountCents)
        assertEquals(5_000L, saved.nativeCents)
    }

    @Test
    fun aCopyOfAClosedAccountMovesToBankWithItsMainValue() {
        seedRates("EUR", yesterday.minusDays(1) to 0.9371)
        val dollars = account("Synthetic dollars", "EUR", "USD")
        val original = seed(row("Synthetic dollar buy", 4_686, dollars, yesterday, currency = "USD", native = 5_000, state = RateState.FINAL))
        // A refund of the same amount brings the account to zero, which closing needs.
        seed(row("Synthetic dollar refund", -4_686, dollars, yesterday, currency = "USD", native = -5_000, state = RateState.FINAL))
        runBlocking { repo.closeAccount(dollars) }
        val done = showEdit(copyOf = original)
        // Bank lists euro: the copy is in euro and shows the stored euro value, not the dollars.
        composeRule.waitUntilAtLeastOneExists(hasText("46.86"), timeoutMillis = 10_000)
        assertEquals("46.86", fieldText(0))
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        val copy = allRows().single { it.store == Store.BANK }
        assertEquals(4_686L, copy.amountCents)
        assertEquals(null, copy.currency)
    }

    @Test
    fun aCopyOfAClosedAccountIntoAForeignBankCurrencyStartsEmpty() {
        seedRates("EUR", yesterday.minusDays(1) to 0.9371)
        val dollars = account("Synthetic dollars", "EUR", "USD")
        val original = seed(row("Synthetic dollar buy", 4_686, dollars, yesterday, currency = "USD", native = 5_000, state = RateState.FINAL))
        // A refund of the same amount brings the account to zero, which closing needs.
        seed(row("Synthetic dollar refund", -4_686, dollars, yesterday, currency = "USD", native = -5_000, state = RateState.FINAL))
        runBlocking {
            repo.setAccountCurrencies(Store.BANK, listOf("GBP"))
            repo.closeAccount(dollars)
        }
        showEdit(copyOf = original)
        // Bank lists only pounds: the dollar value is not carried over, the amount field starts empty.
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_rate_none, "EUR")), timeoutMillis = 10_000)
        assertEquals("", fieldText(0))
        composeRule.onNodeWithText(save).assertIsNotEnabled()
    }

    @Test
    fun yenHasNoDecimals() {
        seedRates("EUR", yesterday to 0.9371)
        seedRates("JPY", yesterday to 150.0)
        account("Synthetic yen", "EUR", "JPY")
        val done = showEdit(null)
        composeRule.onNode(hasText("Synthetic yen") and hasClickAction()).performClick()
        chips("JPY").onFirst().performClick()
        typeAmount("12.50")
        composeRule.onNodeWithText(str(R.string.edit_amount_no_decimals)).assertIsDisplayed()
        composeRule.onNodeWithText(save).assertIsNotEnabled()

        composeRule.onAllNodes(hasSetTextAction())[0].performTextReplacement("1200")
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(str(R.string.edit_amount_no_decimals))).assertCountEquals(0)
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        val saved = allRows().single()
        assertEquals("JPY", saved.currency)
        assertEquals(120_000L, saved.nativeCents)
    }

    @Test
    fun duplicateCopiesTheCurrencyAndTheOwnAmountAndUsesTheNewDate() {
        seedRates("EUR", LocalDate.of(2031, 12, 17) to 0.9371, yesterday to 0.9)
        val dollars = account("Synthetic dollars", "EUR", "USD")
        val original = seed(row("Synthetic copy", 4_686, dollars, LocalDate.of(2031, 12, 18), currency = "USD", native = 5_000))
        val done = showEdit(copyOf = original)
        composeRule.waitUntilAtLeastOneExists(hasText("€45.00"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("€45.00").assertIsDisplayed()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val copy = allRows().single { it.id != original }
        assertEquals(today, copy.date)
        assertEquals("USD", copy.currency)
        assertEquals(5_000L, copy.nativeCents)
        assertEquals(4_500L, copy.amountCents)
        assertEquals(RateState.FINAL, copy.rateState)
    }

    @Test
    fun aFormWithOnlyTheMainCurrencyShowsNoNewElement() {
        showEdit(null)
        composeRule.onNodeWithText(str(R.string.edit_amount_label, "€")).assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.edit_currency))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(inEuro)).assertCountEquals(0)
        composeRule.onNode(hasText(bank) and isSelectable()).assertIsSelected()
    }

}
