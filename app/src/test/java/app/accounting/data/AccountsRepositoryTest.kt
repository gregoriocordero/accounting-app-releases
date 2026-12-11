package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.importer.ImportedExpense
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Synthetic account data only: names and amounts are invented. */
@RunWith(RobolectricTestRunner::class)
class AccountsRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private val day = LocalDate.of(2032, 1, 5)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** Runs [block] and fails unless it throws an [IllegalArgumentException]. */
    private suspend fun refused(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return
        }
        fail("Expected the change to be refused")
    }

    private fun row(store: Store, cents: Long) = ExpenseEntity(
        date = day, amountCents = cents, description = "synthetic", categoryId = null, store = store,
        method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.TRANSFER,
    )

    private suspend fun names() = repo.observeAccounts().first().map { it.store.name to it.name }

    @Test
    fun addAccountTrimsNameAndNumbersTheKey() = runTest {
        assertEquals(Store("ACCOUNT_1"), repo.addAccount("  Savings  "))
        assertEquals(
            listOf(Store.BANK.name to null, Store.CASH.name to null, "ACCOUNT_1" to "Savings"),
            names(),
        )
    }

    @Test
    fun keysCountUpPastAnyKeyUsedByEntries() = runTest {
        repo.addExpense(row(Store("ACCOUNT_5"), 100))
        assertEquals(Store("ACCOUNT_6"), repo.addAccount("First"))
        assertEquals(Store("ACCOUNT_7"), repo.addAccount("Second"))
    }

    @Test
    fun renameKeepsKeyAndAllowsItsOwnNameInAnotherCase() = runTest {
        val store = repo.addAccount("Savings")
        repo.renameAccount(store, "SAVINGS")
        assertEquals("SAVINGS", names().last().second)
        assertEquals(store, Store("ACCOUNT_1"))
    }

    @Test
    fun blankNameIsRefused() = runTest {
        refused { repo.addAccount("   ") }
        assertEquals(2, names().size)
    }

    @Test
    fun nameOfThirtyCharactersIsAcceptedAndLongerIsRefused() = runTest {
        repo.addAccount("a".repeat(MAX_ACCOUNT_NAME))
        refused { repo.addAccount("b".repeat(MAX_ACCOUNT_NAME + 1)) }
        assertEquals("a".repeat(MAX_ACCOUNT_NAME), names().last().second)
    }

    @Test
    fun duplicateNameIgnoringCaseIsRefusedEvenWhenClosed() = runTest {
        val store = repo.addAccount("Savings")
        refused { repo.addAccount("savings") }
        repo.closeAccount(store)
        refused { repo.addAccount("SAVINGS") }
        val other = repo.addAccount("Card")
        refused { repo.renameAccount(other, "savings") }
        repo.renameAccount(other, "card")
        assertEquals("card", names().last().second)
    }

    @Test
    fun closeIsRefusedWithABalanceAndAllowedAtZero() = runTest {
        val store = repo.addAccount("Savings")
        repo.addExpense(row(store, 500))
        refused { repo.closeAccount(store) }
        repo.addExpense(row(store, -500))
        repo.closeAccount(store)
        assertTrue(repo.observeAccounts().first().single { it.store == store }.closed)
    }

    @Test
    fun reopenShowsTheAccountAgain() = runTest {
        val store = repo.addAccount("Savings")
        repo.closeAccount(store)
        repo.reopenAccount(store)
        assertTrue(!repo.observeAccounts().first().single { it.store == store }.closed)
    }

    @Test
    fun deleteIsRefusedWithRowsAndAllowedWithout() = runTest {
        val withRows = repo.addAccount("Savings")
        repo.addExpense(row(withRows, 500))
        refused { repo.deleteAccount(withRows) }

        val empty = repo.addAccount("Card")
        repo.deleteAccount(empty)
        assertEquals(listOf(Store.BANK.name, Store.CASH.name, withRows.name), names().map { it.first })
    }

    @Test
    fun bankAndCashAreRefusedForEveryChange() = runTest {
        for (store in listOf(Store.BANK, Store.CASH)) {
            refused { repo.renameAccount(store, "Other") }
            refused { repo.closeAccount(store) }
            refused { repo.reopenAccount(store) }
            refused { repo.deleteAccount(store) }
        }
        assertEquals(listOf(Store.BANK.name, Store.CASH.name), names().map { it.first })
    }

    @Test
    fun balancesFollowAccountOrderWithTotalsAndExtraStores() = runTest {
        val a = repo.addAccount("A")
        val b = repo.addAccount("B")
        repo.addExpense(row(Store.BANK, 1_000))
        repo.addExpense(row(Store.CASH, 200))
        repo.addExpense(row(b, -300))
        repo.addExpense(row(a, 50))
        repo.addExpense(row(Store("ORPHAN"), -10))

        val balances = repo.observeBalances().first()
        assertEquals(listOf(Store.BANK, Store.CASH, a, b, Store("ORPHAN")), balances.keys.toList())
        assertEquals(1_000L + 200L + 50L - 300L - 10L, balances.values.sum())
        assertEquals(listOf(1_000L, 200L, 50L, -300L, -10L), balances.values.toList())
    }

    @Test
    fun usedStoresAreTheStoresWithRows() = runTest {
        assertTrue(repo.observeUsedStores().first().isEmpty())
        repo.addExpense(row(Store.BANK, 100))
        repo.addExpense(row(Store("ACCOUNT_3"), 100))
        assertEquals(setOf(Store.BANK, Store("ACCOUNT_3")), repo.observeUsedStores().first())
    }

    @Test
    fun replaceImportedCreatesThePostalAccountOnlyWhenThereArePostalRows() = runTest {
        repo.replaceImported(listOf(imported(Store.BANK, 100)), emptyList())
        assertEquals(listOf(Store.BANK.name, Store.CASH.name), names().map { it.first })

        repo.replaceImported(listOf(imported(Store.BANK, 100), imported(Store.POSTAL, 300)), emptyList())
        assertEquals(listOf(Store.BANK.name, Store.CASH.name, Store.POSTAL.name), names().map { it.first })
        assertEquals(null, names().last().second)
    }

    @Test
    fun replaceImportedKeepsARenamedAndAClosedPostalAccount() = runTest {
        repo.replaceImported(listOf(imported(Store.POSTAL, 300)), emptyList())
        repo.renameAccount(Store.POSTAL, "Post office")
        repo.replaceImported(listOf(imported(Store.POSTAL, 300)), emptyList())
        assertEquals("Post office", names().last().second)

        repo.addExpense(row(Store.POSTAL, -300))
        repo.closeAccount(Store.POSTAL)
        repo.replaceImported(listOf(imported(Store.POSTAL, 300)), emptyList())
        assertTrue(repo.observeAccounts().first().last().closed)
    }

    @Test
    fun replaceImportedKeepsManualTransfers() = runTest {
        val store = repo.addAccount("Savings")
        repo.addAccountTransfer(AccountTransfer(day, 700, "Synthetic move", Store.BANK, store))
        repo.replaceImported(emptyList(), emptyList())
        assertEquals(2, db.expenseDao().getAll().size)
    }

    private fun imported(store: Store, cents: Long) = ImportedExpense(
        date = day,
        amountCents = cents,
        description = "synthetic",
        categoryTarget = null,
        store = store,
        method = PaymentMethod.DIRECT,
        sourceRef = "synthetic!${store.name}${cents}",
        kind = TxKind.OPENING,
    )
}
