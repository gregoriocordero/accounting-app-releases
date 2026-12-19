package app.accounting.ui

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.CurrencyEntity
import app.accounting.data.RateEntity
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.room.Room
import java.time.LocalDate

/**
 * The Import from Cashew page: preview, account targets, import and its confirm dialog. Robolectric.
 * Synthetic data only: the file is the fixture of [app.accounting.importer.CashewCsvTest] with invented names.
 * The file picker is a fake [ActivityResultRegistry] that returns the Uri of a temp file.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CashewImportScreenTest {

    companion object {
        // Runs before the activity starts: no update check, and the first-run tour stays out of the way.
        init {
            app.accounting.update.UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }

        val FIXTURE = listOf(
            "account,amount,currency,title,note,date,income,type,category name,subcategory name,color,icon,emoji,budget,objective",
            "Main Account,-12.5,EUR,Lunch,,2026-03-02 13:05:00.000,false,null,Food,Restaurants,0xff607d8b,cutlery.png,,,",
            "Main Account,-7.0,EUR,\"Coffee, \"\"big\"\" size\",,2026-03-03 08:30:00.000,false,null,Food,,0xff607d8b,cutlery.png,,,",
            "Main Account,4.0,EUR,Money back,,2026-03-03 09:30:00.000,true,null,Food,,0xff607d8b,cutlery.png,,,",
            "Main Account,1500.0,EUR,Salary,,2026-03-01 09:00:00.000,true,null,Work,,0xff4caf50,work.png,,,",
            "Main Account,-200.0,EUR,Main Account Transfer Out,\"Transferred Balance\nMain Account → Savings\",2026-03-04 10:00:30.000,false,null,Balance Correction,,0xff607d8b,charts.png,,,",
            "Savings,200.0,EUR,Savings Transfer In,\"Transferred Balance\nMain Account → Savings\",2026-03-04 10:00:31.000,true,null,Balance Correction,,0xff607d8b,charts.png,,,",
            "Travel Card,-42.75,zzz,Hotel,,2026-03-06 19:45:00.000,false,null,Travel,,0xff9c27b0,hotel.png,,,",
            "Main Account,900.0,EUR,Loan from a friend,,2026-03-07 12:00:00.000,true,TransactionSpecialType.debt,Loans,,0xff795548,,,,",
        ).joinToString("\r\n")
    }

    /** Returns [picked] for every launch of the file picker. */
    internal class FakeFilePicker : ActivityResultRegistry() {
        var picked: Uri? = null

        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            @Suppress("UNCHECKED_CAST")
            dispatchResult(requestCode, picked as O)
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    @get:Rule
    val files = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val picker = FakeFilePicker()
    private val owner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry = picker
    }

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun strf(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private fun accounts(): List<AccountEntity> = runBlocking { repo.observeAccounts().first() }

    private fun doneText(n: Int): String = composeRule.activity.resources.getQuantityString(R.plurals.cashew_done, n, n)

    private fun cashewRows() = runBlocking { db.expenseDao().getAll().filter { it.source == Source.CASHEW } }

    private fun storeNamed(name: String): Store = accounts().single { it.name == name }.store

    private fun showPage(history: HistoryFetch = { _, _ -> emptySet() }) {
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                AppTheme { CashewImportScreen(repo, onBack = {}, history = history) }
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.cashew_intro)), timeoutMillis = 10_000)
    }

    /** Writes [text] to a temp file, makes it the next file the picker returns, and chooses it. */
    private fun choose(text: String) {
        val file = files.newFile()
        file.writeText(text, Charsets.UTF_8)
        picker.picked = Uri.fromFile(file)
        composeRule.onNodeWithText(str(R.string.cashew_choose)).performClick()
    }

    private fun awaitPreview() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.cashew_accounts)), timeoutMillis = 10_000)
    }

    /** The Import button of the page, or the one of the confirm dialog. */
    private fun confirmImport() {
        composeRule.onNodeWithText(str(R.string.cashew_confirm)).assertIsDisplayed()
        composeRule.onNode(hasText(str(R.string.import_import)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
    }

    private fun dialogOption(label: String) =
        composeRule.onNode(hasText(label) and hasAnyAncestor(isDialog()))

    @Test
    fun previewShowsCountsSkippedRowsAndDefaultTargets() = runBlocking {
        repo.addAccount("Savings")
        showPage()
        choose(FIXTURE)
        awaitPreview()

        composeRule.onNodeWithText(strf(R.string.import_to_import, 7)).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.import_count_expenses, 3, 1)).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.import_count_income, 1)).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.cashew_count_transfers, 3)).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.cashew_other_currency, "ZZZ 1")).assertIsDisplayed()
        // "Main Account" has no app account of that name: New account. "Savings" matches the app account.
        assertEquals(1, composeRule.onAllNodesWithText(str(R.string.cashew_new_account)).fetchSemanticsNodes().size)
        // The Savings row is one clickable node (its name and its value merged).
        assertEquals(1, composeRule.onAllNodes(hasText("Savings") and hasClickAction()).fetchSemanticsNodes().size)
        // The account label lines up with the counts: both sit on the page margin.
        val countsLeft = composeRule.onNodeWithText(strf(R.string.import_to_import, 7), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
        val labelLeft = composeRule.onNodeWithText("Main Account", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
        assertEquals(countsLeft, labelLeft, 0.5f)
    }

    @Test
    fun changingATargetInTheDialogSendsTheRowsThere() {
        val savings = runBlocking { repo.addAccount("Savings") }
        showPage()
        choose(FIXTURE)
        awaitPreview()

        composeRule.onNodeWithText("Main Account").performClick()
        dialogOption("Savings").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText(str(R.string.cashew_new_account)).fetchSemanticsNodes().size)

        composeRule.onNodeWithText(str(R.string.import_import)).performClick()
        confirmImport()
        composeRule.waitUntil(timeoutMillis = 10_000) { cashewRows().size == 7 }
        assertTrue(cashewRows().all { it.store == savings })
        assertEquals(listOf("Savings"), accounts().mapNotNull { it.name })
    }

    @Test
    fun importStoresTheRowsAndShowsTheCount() {
        showPage()
        choose(FIXTURE)
        awaitPreview()
        composeRule.onNodeWithText(str(R.string.import_import)).performClick()
        confirmImport()
        composeRule.waitUntilAtLeastOneExists(hasText(doneText(7)), timeoutMillis = 10_000)

        val rows = cashewRows()
        assertEquals(7, rows.size)
        assertEquals(storeNamed("Main Account"), rows.first { it.description.startsWith("Lunch") }.store)
        val food = runBlocking { db.categoryDao().getAll().single { it.customName == "Food" } }
        assertEquals(food.id, rows.first { it.description.startsWith("Lunch") }.categoryId)
        assertEquals(1, runBlocking { db.categoryDao().getAll().count { it.customName == "Work" } })
    }

    @Test
    fun secondImportReplacesTheFirstWithoutDuplicates() {
        showPage()
        choose(FIXTURE)
        awaitPreview()
        composeRule.onNodeWithText(str(R.string.import_import)).performClick()
        confirmImport()
        composeRule.waitUntil(timeoutMillis = 10_000) { cashewRows().size == 7 }

        choose(FIXTURE)
        awaitPreview()
        composeRule.onNodeWithText(str(R.string.import_import)).performClick()
        confirmImport()
        composeRule.waitUntil(timeoutMillis = 10_000) { composeRule.onAllNodesWithText(doneText(7)).fetchSemanticsNodes().isNotEmpty() }

        assertEquals(7, cashewRows().size)
        assertEquals(2, accounts().count { it.name != null })
        assertEquals(1, runBlocking { db.categoryDao().getAll().count { it.customName == "Food" } })
    }

    @Test
    fun choosingTheSameFileAgainReadsItsNewContent() {
        showPage()
        val file = files.newFile()
        file.writeText(FIXTURE, Charsets.UTF_8)
        picker.picked = Uri.fromFile(file)
        composeRule.onNodeWithText(str(R.string.cashew_choose)).performClick()
        awaitPreview()
        composeRule.onNodeWithText(strf(R.string.import_to_import, 7)).assertIsDisplayed()

        // The same file, rewritten: the same Uri is chosen again, so the read must run again.
        val lines = FIXTURE.split("\r\n")
        file.writeText(listOf(lines[0], lines[1]).joinToString("\r\n"), Charsets.UTF_8)
        composeRule.onNodeWithText(str(R.string.cashew_choose)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(strf(R.string.import_to_import, 1)), timeoutMillis = 10_000)
    }

    @Test
    fun aChangedTargetSurvivesARecreation() {
        runBlocking { repo.addAccount("Main Account") }
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                AppTheme { CashewImportScreen(repo, onBack = {}) }
            }
        }
        choose(FIXTURE)
        awaitPreview()
        // Matched to "Main Account" at first; the user picks New account (a null choice).
        composeRule.onNodeWithText("Main Account").performClick()
        dialogOption(str(R.string.cashew_new_account)).performClick()
        composeRule.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        awaitPreview()
        // Two rows show New account: the kept choice for Main Account, and Savings, which has no account yet.
        assertEquals(2, composeRule.onAllNodesWithText(str(R.string.cashew_new_account)).fetchSemanticsNodes().size)
        composeRule.onAllNodesWithText("Main Account").fetchSemanticsNodes().size.let { assertEquals(1, it) }
    }

    @Test
    fun aLongOrBlankCashewNameFindsTheAccountOfTheFirstImport() {
        showPage()
        val header = FIXTURE.split("\r\n")[0]
        val text = listOf(
            header,
            "${"L".repeat(35)},-1.0,EUR,A,,2026-03-02 13:05:00.000,false,null,Food,,0x,,,,",
            ",-2.0,EUR,B,,2026-03-02 13:05:00.000,false,null,Food,,0x,,,,",
        ).joinToString("\r\n")
        choose(text)
        awaitPreview()
        composeRule.onNodeWithText(str(R.string.import_import)).performClick()
        confirmImport()
        composeRule.waitUntil(timeoutMillis = 10_000) { cashewRows().size == 2 }
        val accountsAfterFirst = accounts().size

        choose(text)
        awaitPreview()
        // The names are cut and cleaned the way the import cuts them, so both show their account, not New account.
        assertEquals(0, composeRule.onAllNodesWithText(str(R.string.cashew_new_account)).fetchSemanticsNodes().size)
        composeRule.onNodeWithText(str(R.string.import_import)).performScrollTo().performClick()
        confirmImport()
        composeRule.waitUntil(timeoutMillis = 10_000) { accounts().size == accountsAfterFirst && cashewRows().size == 2 }
        assertEquals(accountsAfterFirst, accounts().size)
    }

    @Test
    fun aFileThatIsNotCashewShowsTheMissingColumns() {
        showPage()
        choose("account,amount\r\nMain Account,-1.0")
        composeRule.waitUntilAtLeastOneExists(hasText(strf(R.string.cashew_not_cashew, "currency, date, category name")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.import_import)).assertIsNotEnabled()
    }

    @Test
    fun aFileWithOnlyForeignCurrencyRowsSaysEmptyAndCannotImport() {
        showPage()
        choose(
            listOf(
                "account,amount,currency,title,note,date,income,type,category name,subcategory name,color,icon,emoji,budget,objective",
                "Travel Card,-42.75,zzz,Hotel,,2026-03-06 19:45:00.000,false,null,Travel,,0xff9c27b0,hotel.png,,,",
            ).joinToString("\r\n"),
        )
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.cashew_empty)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(strf(R.string.cashew_other_currency, "ZZZ 1")).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.import_import)).assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
    fun italianCategoryNameUsesTheDefaultCategory() {
        runBlocking { repo.ensureDefaultCategories() }
        showPage()
        val groceriesName = str(R.string.category_groceries)
        choose(
            listOf(
                "account,amount,currency,title,note,date,income,type,category name,subcategory name,color,icon,emoji,budget,objective",
                "Main Account,-12.5,EUR,Spesa,,2026-03-02 13:05:00.000,false,null,\"$groceriesName\",,0xff607d8b,cutlery.png,,,",
            ).joinToString("\r\n"),
        )
        awaitPreview()
        composeRule.onNodeWithText(str(R.string.import_import)).performClick()
        confirmImport()
        composeRule.waitUntil(timeoutMillis = 10_000) { cashewRows().size == 1 }

        val groceries = runBlocking { db.categoryDao().findByKey("GROCERIES") }
        assertEquals(groceries?.id, cashewRows().single().categoryId)
        // The default category is used, so no custom category with its name is created.
        assertEquals(0, runBlocking { db.categoryDao().getAll().count { it.customName == groceriesName } })
    }

    @Test
    fun aCashewRowShowsTheCashewNoteInTheEditForm() {
        val store = runBlocking { repo.addAccount("Main Account") }
        val id = runBlocking {
            repo.replaceCashew(
                listOf(
                    app.accounting.importer.CashewRow(
                        LocalDate.of(2026, 3, 2), 1250, TxKind.EXPENSE, "Synthetic", "Main Account", "Food", 2, "EUR",
                    ),
                ),
                mapOf("Main Account" to store),
            )
            db.expenseDao().getAll().single { it.source == Source.CASHEW }.id
        }
        composeRule.setContent {
            AppTheme { TransactionEditScreen(repo, id = id, kind = TxKind.EXPENSE, onDone = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_cashew_note)), timeoutMillis = 10_000)
    }

    /** Records each rate request (codes and oldest date) and answers the codes in [failing] as failed. */
    private class FakeHistory(private val failing: Set<String> = emptySet()) {
        val calls = mutableListOf<Pair<Set<String>, LocalDate>>()
        val fetch: HistoryFetch = { codes, oldest ->
            calls += codes to oldest
            codes.filter { it in failing }.toSet()
        }
    }

    /** Two rows: dollars on 4 March, euro on 2 March. */
    private val mixedFile = listOf(
        "account,amount,currency,title,note,date,income,type,category name,subcategory name,color,icon,emoji,budget,objective",
        "Main Account,-10.0,USD,Dinner,,2026-03-04 19:00:00.000,false,null,Food,,0xff607d8b,cutlery.png,,,",
        "Main Account,-5.0,EUR,Lunch,,2026-03-02 13:05:00.000,false,null,Food,,0xff607d8b,cutlery.png,,,",
    ).joinToString("\r\n")

    @Test
    fun aFileInAnotherCurrencyAsksForItsRatesOnceAndImports() {
        // The euro rate is read already; the dollar needs none.
        runBlocking {
            db.rateDao().upsertAll(listOf(RateEntity("EUR", LocalDate.of(2026, 3, 1), 0.9)))
            db.currencyDao().upsertAll(listOf(CurrencyEntity("EUR", main = false, ratesThrough = LocalDate.of(2026, 3, 31))))
        }
        val history = FakeHistory()
        showPage(history.fetch)
        choose(mixedFile)
        awaitPreview()
        composeRule.onNodeWithText(str(R.string.cur_note)).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.cashew_account_currencies, "USD, EUR")).assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.import_import)).performClick()
        confirmImport()
        composeRule.waitUntil(timeoutMillis = 10_000) { cashewRows().size == 2 }
        assertEquals(listOf(setOf("USD", "EUR") to LocalDate.of(2026, 3, 2)), history.calls)
    }

    @Test
    fun aFailedRateRequestImportsNothingAndNamesTheCurrency() {
        val history = FakeHistory(failing = setOf("USD"))
        showPage(history.fetch)
        choose(mixedFile)
        awaitPreview()
        composeRule.onNodeWithText(str(R.string.import_import)).performClick()
        confirmImport()
        composeRule.waitUntilAtLeastOneExists(hasText(strf(R.string.import_rates_failed, "USD")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.import_import)).assertIsEnabled()
        assertEquals(0, cashewRows().size)
    }

    @Test
    fun aEuroFileAsksForNoRates() {
        val history = FakeHistory()
        showPage(history.fetch)
        choose(FIXTURE)
        awaitPreview()
        assertEquals(0, composeRule.onAllNodesWithText(str(R.string.cur_note)).fetchSemanticsNodes().size)
        composeRule.onNodeWithText(str(R.string.import_import)).performClick()
        confirmImport()
        composeRule.waitUntil(timeoutMillis = 10_000) { cashewRows().size == 7 }
        assertTrue(history.calls.isEmpty())
    }
}
