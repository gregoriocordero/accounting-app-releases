package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Synthetic transfer data only: amounts and descriptions are invented. */
@RunWith(RobolectricTestRunner::class)
class AccountTransferTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private val day = LocalDate.of(2032, 2, 3)
    private val savings = Store("ACCOUNT_1")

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

    private fun transfer(amount: Long = 1_000, from: Store = Store.BANK, to: Store = savings, text: String = "Synthetic move") =
        AccountTransfer(day, amount, text, from, to)

    /** Runs [block] and fails unless it throws: a bad amount or accounts is an IllegalArgumentException, a transfer row an IllegalStateException. */
    private suspend fun refused(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: RuntimeException) {
            return
        }
        fail("Expected the change to be refused")
    }

    private suspend fun rows() = db.expenseDao().getAll()

    private suspend fun balances() = repo.observeBalances().first()

    private suspend fun addSavings() = repo.addAccount("Savings").also { assertEquals(savings, it) }

    @Test
    fun addWritesTwoRowsAndMovesBothBalances() = runTest {
        addSavings()
        repo.addAccountTransfer(transfer(text = "  Synthetic move  "))

        val (out, into) = rows().let { it[0] to it[1] }
        assertEquals(listOf(-1_000L, 1_000L), rows().map { it.amountCents })
        assertEquals(listOf(Store.BANK, savings), rows().map { it.store })
        assertEquals(listOf(TxKind.TRANSFER, TxKind.TRANSFER), rows().map { it.kind })
        assertEquals(listOf(Source.MANUAL, Source.MANUAL), rows().map { it.source })
        assertEquals(listOf(null, null), rows().map { it.categoryId })
        assertEquals(listOf("Synthetic move", "Synthetic move"), rows().map { it.description })
        assertEquals(into.id, out.peerId)
        assertEquals(out.id, into.peerId)
        assertEquals(mapOf(Store.BANK to -1_000L, Store.CASH to 0L, savings to 1_000L), balances())
    }

    @Test
    fun theTransferReadsTheSameFromEitherRow() = runTest {
        addSavings()
        repo.addAccountTransfer(transfer())
        val expected = transfer()
        assertEquals(expected, repo.getAccountTransfer(rows()[0].id))
        assertEquals(expected, repo.getAccountTransfer(rows()[1].id))
    }

    @Test
    fun updateChangesBothRowsWhenStartedFromTheSecondRow() = runTest {
        addSavings()
        repo.addAccountTransfer(transfer())
        val second = rows()[1].id
        repo.updateAccountTransfer(second, transfer(amount = 400, to = Store.CASH, text = "Changed"))

        assertEquals(listOf(-400L, 400L), rows().map { it.amountCents })
        assertEquals(listOf(Store.BANK, Store.CASH), rows().map { it.store })
        assertEquals(listOf("Changed", "Changed"), rows().map { it.description })
        assertEquals(mapOf(Store.BANK to -400L, Store.CASH to 400L, savings to 0L), balances())
        assertEquals(transfer(amount = 400, to = Store.CASH, text = "Changed"), repo.getAccountTransfer(rows()[0].id))
    }

    @Test
    fun updateCanSwapTheAccounts() = runTest {
        addSavings()
        repo.addAccountTransfer(transfer())
        repo.updateAccountTransfer(rows()[0].id, transfer(from = savings, to = Store.BANK))

        assertEquals(mapOf(Store.BANK to 1_000L, Store.CASH to 0L, savings to -1_000L), balances())
        assertEquals(transfer(from = savings, to = Store.BANK), repo.getAccountTransfer(rows()[1].id))
    }

    @Test
    fun deleteRemovesBothRowsFromEitherRow() = runTest {
        addSavings()
        repo.addAccountTransfer(transfer())
        repo.deleteAccountTransfer(rows()[1].id)

        assertTrue(rows().isEmpty())
        assertEquals(mapOf(Store.BANK to 0L, Store.CASH to 0L, savings to 0L), balances())
    }

    @Test
    fun amountsNotPositiveAndSameAccountAreRefused() = runTest {
        addSavings()
        refused { repo.addAccountTransfer(transfer(amount = 0)) }
        refused { repo.addAccountTransfer(transfer(amount = -5)) }
        refused { repo.addAccountTransfer(transfer(from = Store.BANK, to = Store.BANK)) }
        repo.addAccountTransfer(transfer())
        val id = rows()[0].id
        refused { repo.updateAccountTransfer(id, transfer(amount = 0)) }
        refused { repo.updateAccountTransfer(id, transfer(from = savings, to = savings)) }
        assertEquals(2, rows().size)
    }

    @Test
    fun expenseChangesRefuseATransferRowEvenWithAPeerlessCopy() = runTest {
        addSavings()
        repo.addAccountTransfer(transfer())
        val stored = rows()[0]

        refused { repo.updateExpense(stored.copy(amountCents = 5)) }
        refused { repo.updateExpense(stored.copy(amountCents = 5, peerId = null)) }
        refused { repo.deleteExpense(stored) }
        refused { repo.deleteExpense(stored.copy(peerId = null)) }

        assertEquals(2, rows().size)
        assertEquals(mapOf(Store.BANK to -1_000L, Store.CASH to 0L, savings to 1_000L), balances())
    }

    @Test
    fun getAccountTransferIsNullForOtherRows() = runTest {
        addSavings()
        val plain = repo.addExpense(
            ExpenseEntity(
                date = day, amountCents = 300, description = "Synthetic", categoryId = null, store = Store.CASH,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.TRANSFER,
            ),
        )
        assertNull(repo.getAccountTransfer(plain))
        assertNull(repo.getAccountTransfer(999L))
    }

    @Test
    fun transferIsNeverAnOtherInvestmentEvenWithAnInvestmentWord() = runTest {
        addSavings()
        repo.addAccountTransfer(transfer(text = "fondo pensione"))
        assertTrue(repo.observeOtherInvestmentRows().first().isEmpty())

        // The same words on a plain transfer row do count: the rule is about the link, not the words.
        repo.addExpense(
            ExpenseEntity(
                date = day, amountCents = -300, description = "fondo pensione", categoryId = null, store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.TRANSFER,
            ),
        )
        assertEquals(1, repo.observeOtherInvestmentRows().first().size)
    }

    @Test
    fun earnedAndSpentDoNotChangeWithATransfer() = runTest {
        repo.addExpense(
            ExpenseEntity(
                date = day, amountCents = 50_000, description = "Synthetic pay", categoryId = null, store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.INCOME,
            ),
        )
        repo.addExpense(
            ExpenseEntity(
                date = day, amountCents = 20_000, description = "Synthetic spend", categoryId = null, store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
            ),
        )
        val before = repo.observeMonthlyLedger(2032, null).first()[1]
        addSavings()
        repo.addAccountTransfer(transfer())
        val after = repo.observeMonthlyLedger(2032, null).first()[1]

        assertEquals(50_000L, after.earnedCents)
        assertEquals(20_000L, after.spentCents)
        assertEquals(before.earnedCents, after.earnedCents)
        assertEquals(before.spentCents, after.spentCents)
    }
}
