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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Pots in the repository. Synthetic data only: names and amounts are invented; rates are per USD. */
@RunWith(RobolectricTestRunner::class)
class PotsRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private val day = LocalDate.of(2032, 1, 5)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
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

    /** A transfer row: a balance change with no category. */
    private fun row(store: Store, cents: Long, date: LocalDate = day) = ExpenseEntity(
        date = date, amountCents = cents, description = "synthetic", categoryId = null, store = store,
        method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.TRANSFER,
    )

    /** An expense row, optionally paid from [pot]. The repository decides the cover. */
    private fun payment(store: Store, cents: Long, pot: Long? = null) =
        row(store, cents).copy(kind = TxKind.EXPENSE, potId = pot)

    private fun move(potId: Long, store: Store, cents: Long, currency: String = "EUR", date: LocalDate = day) =
        PotMoveEntity(potId = potId, date = date, cents = cents, store = store, currency = currency)

    /** Sum of the parts of [potId] in [store] and [currency]. */
    private suspend fun part(potId: Long, store: Store, currency: String = "EUR") =
        repo.observePotParts().first().filter { it.potId == potId && it.store == store && it.currency == currency }.sumOf { it.cents }

    @Test
    fun namesAreTrimmedUniqueIgnoringCaseAndBounded() = runTest {
        val id = repo.addPot("  Emergency  ")
        assertEquals("Emergency", repo.observePots().first().single().name)
        refused { repo.addPot("   ") }
        refused { repo.addPot("emergency") }
        refused { repo.addPot("x".repeat(MAX_ACCOUNT_NAME + 1)) }
        val other = repo.addPot("Holiday")
        refused { repo.renamePot(other, "EMERGENCY") }
        repo.renamePot(id, "emergency")
        assertEquals(listOf("emergency", "Holiday"), repo.observePots().first().map { it.name })
    }

    @Test
    fun movesAreRefusedWhenTheFreeMoneyOrThePotIsMissing() = runTest {
        repo.addExpense(row(Store.BANK, 100_000))
        val pot = repo.addPot("Emergency")
        repo.addPotMove(move(pot, Store.BANK, 60_000))
        assertEquals(60_000L, part(pot, Store.BANK))
        refused { repo.addPotMove(move(pot, Store.BANK, 50_000)) }
        assertEquals(60_000L, part(pot, Store.BANK))
        repo.addPotMove(move(pot, Store.BANK, 40_000))
        repo.addPotMove(move(pot, Store.BANK, -10_000))
        assertEquals(90_000L, part(pot, Store.BANK))
        refused { repo.addPotMove(move(pot, Store.BANK, -100_000)) }
        refused { repo.addPotMove(move(pot, Store.BANK, 0)) }
        refused { repo.addPotMove(move(999L, Store.BANK, 100)) }
        assertEquals(90_000L, part(pot, Store.BANK))
    }

    @Test
    fun editingAcrossAccountsAndDeletingAreChecked() = runTest {
        repo.addExpense(row(Store.BANK, 100_000))
        val cash = repo.addAccount("Wallet")
        val pot = repo.addPot("Emergency")
        val id = repo.addPotMove(move(pot, Store.BANK, 30_000))
        refused { repo.updatePotMove(repo.getPotMove(id)!!.copy(store = cash)) }
        assertEquals(30_000L, part(pot, Store.BANK))
        repo.addExpense(row(cash, 50_000))
        repo.updatePotMove(repo.getPotMove(id)!!.copy(store = cash))
        assertEquals(0L, part(pot, Store.BANK))
        assertEquals(30_000L, part(pot, cash))
        repo.updatePotMove(repo.getPotMove(id)!!.copy(cents = 10_000))
        assertEquals(10_000L, part(pot, cash))
        repo.addExpense(payment(cash, 8_000, pot))
        assertEquals(2_000L, part(pot, cash))
        refused { repo.deletePotMove(id) }
        assertEquals(2_000L, part(pot, cash))
    }

    @Test
    fun anExpenseIsCoveredUpToWhatThePotHoldsAndTheRestComesFromFreeMoney() = runTest {
        repo.addExpense(row(Store.BANK, 100_000))
        val pot = repo.addPot("Emergency")
        repo.addPotMove(move(pot, Store.BANK, 20_000))
        val id = repo.addExpense(payment(Store.BANK, 50_000, pot))
        val stored = repo.getExpense(id)!!
        assertEquals(pot, stored.potId)
        assertEquals(20_000L, stored.potCents)
        assertEquals(0L, part(pot, Store.BANK))
        assertEquals(50_000L, repo.observeBalances().first()[Store.BANK])

        val empty = repo.addPot("Holiday")
        val other = repo.addExpense(payment(Store.BANK, 5_000, empty))
        assertNull(repo.getExpense(other)!!.potId)
        assertNull(repo.getExpense(other)!!.potCents)
    }

    @Test
    fun editingOnlyTheDescriptionKeepsTheCoverAndEditingTheAmountRecomputesIt() = runTest {
        repo.addExpense(row(Store.BANK, 100_000))
        val pot = repo.addPot("Emergency")
        repo.addPotMove(move(pot, Store.BANK, 20_000))
        val id = repo.addExpense(payment(Store.BANK, 50_000, pot))
        repo.updateExpense(repo.getExpense(id)!!.copy(description = "renamed"))
        assertEquals(20_000L, repo.getExpense(id)!!.potCents)
        repo.updateExpense(repo.getExpense(id)!!.copy(amountCents = 15_000))
        assertEquals(15_000L, repo.getExpense(id)!!.potCents)
        assertEquals(5_000L, part(pot, Store.BANK))
    }

    @Test
    fun aRefundDropsThePot() = runTest {
        repo.addExpense(row(Store.BANK, 100_000))
        val pot = repo.addPot("Emergency")
        repo.addPotMove(move(pot, Store.BANK, 20_000))
        val id = repo.addExpense(payment(Store.BANK, 50_000, pot))
        repo.updateExpense(repo.getExpense(id)!!.copy(amountCents = -5_000))
        val refund = repo.getExpense(id)!!
        assertNull(refund.potId)
        assertNull(refund.potCents)
        assertEquals(20_000L, part(pot, Store.BANK))
    }

    @Test
    fun deletingAPotFreesItsExpenses() = runTest {
        repo.addExpense(row(Store.BANK, 100_000))
        val pot = repo.addPot("Emergency")
        repo.addPotMove(move(pot, Store.BANK, 20_000))
        val id = repo.addExpense(payment(Store.BANK, 50_000, pot))
        repo.deletePot(pot)
        val freed = repo.getExpense(id)!!
        assertNull(freed.potId)
        assertNull(freed.potCents)
        assertEquals(50_000L, freed.amountCents)
        assertTrue(repo.observePotMoves(pot).first().isEmpty())
        assertTrue(repo.observePots().first().isEmpty())
        assertEquals(50_000L, repo.observeBalances().first()[Store.BANK])
    }

    @Test
    fun closingAnAccountTakesItsPartsOut() = runTest {
        val acct = repo.addAccount("Savings")
        repo.addExpense(row(acct, 5_000))
        val pot = repo.addPot("Emergency")
        repo.addPotMove(move(pot, acct, 5_000))
        repo.addExpense(row(acct, -5_000))
        assertEquals(5_000L, part(pot, acct))
        repo.closeAccount(acct, today = day)
        assertTrue(repo.observePotParts().first().isEmpty())
        val newest = repo.observePotMoves(pot).first().first()
        assertEquals(-5_000L, newest.cents)
        assertEquals(day, newest.date)
        assertTrue(repo.observeAccounts().first().single { it.store == acct }.closed)
    }

    @Test
    fun closingIsRefusedWithABalance() = runTest {
        val acct = repo.addAccount("Savings")
        repo.addExpense(row(acct, 1_000))
        refused { repo.closeAccount(acct) }
    }

    @Test
    fun deletingAnAccountWithoutEntriesWorks() = runTest {
        val empty = repo.addAccount("Old")
        repo.deleteAccount(empty)
        assertTrue(repo.observeAccounts().first().none { it.store == empty })
    }

    @Test
    fun aForeignCurrencyAccountKeepsItsPartsApart() = runTest {
        db.rateDao().upsertAll(
            listOf(RateEntity("EUR", LocalDate.of(2031, 3, 1), 0.9), RateEntity("GBP", LocalDate.of(2031, 3, 1), 0.75)),
        )
        repo.setAccountCurrencies(Store.BANK, listOf("GBP", "EUR"))
        repo.addExpense(row(Store.BANK, 0).copy(currency = "GBP", nativeCents = 20_000))
        val pot = repo.addPot("Trip")
        repo.addPotMove(move(pot, Store.BANK, 5_000, currency = "GBP"))
        refused { repo.addPotMove(move(pot, Store.BANK, 100, currency = "EUR")) }
        assertEquals(mapOf("GBP" to 5_000L), repo.observePotParts().first().associate { it.currency to it.cents })
        assertEquals(mapOf("GBP" to 20_000L, "EUR" to 0L), repo.observeCurrencyBalances().first()[Store.BANK])
    }

    @Test
    fun changingTheMainCurrencyTwiceLeavesThePartsAndEveryCoverUnchanged() = runTest {
        db.rateDao().upsertAll(SCENARIO_RATES)
        val pot = repo.addMixedPots()
        val partsBefore = repo.observePotParts().first().toSet()
        val coversBefore = repo.potCovers(pot)
        assertEquals(3, coversBefore.size)
        assertEquals(listOf(10_000L, 4_000L, 30_000L), repo.observePotExpenses(pot).first().sortedBy { it.id }.map { it.potCents })

        assertTrue(repo.changeMainCurrency("USD", SCENARIO_TODAY, SCENARIO_FETCH).isEmpty())
        assertEquals("USD", repo.observeMainCurrency().first())
        assertEquals(partsBefore, repo.observePotParts().first().toSet())
        assertEquals(coversBefore, repo.potCovers(pot))

        assertTrue(repo.changeMainCurrency("EUR", SCENARIO_TODAY, SCENARIO_FETCH).isEmpty())
        assertEquals("EUR", repo.observeMainCurrency().first())
        assertEquals(partsBefore, repo.observePotParts().first().toSet())
        assertEquals(coversBefore, repo.potCovers(pot))
    }

    @Test
    fun setAsideMoneyDoesNotChangeBalancesOrTotals() = runTest {
        repo.addExpense(row(Store.BANK, 100_000))
        repo.addExpense(row(Store.CASH, 5_000))
        val balances = repo.observeBalances().first()
        val currencies = repo.observeCurrencyBalances().first()
        val total = repo.observeTotalBalance().first()
        val pot = repo.addPot("Emergency")
        repo.addPotMove(move(pot, Store.BANK, 40_000))
        assertEquals(40_000L, part(pot, Store.BANK))
        assertEquals(balances, repo.observeBalances().first())
        assertEquals(currencies, repo.observeCurrencyBalances().first())
        assertEquals(total, repo.observeTotalBalance().first())
    }

    @Test
    fun deletingAnAccountWithoutRowsRemovesItsPartsAndTheyDoNotReturn() = runTest {
        val acct = repo.addAccount("Temporary")
        val opening = repo.addExpense(row(acct, 5_000))
        val pot = repo.addPot("Emergency")
        repo.addPotMove(move(pot, acct, 5_000))
        // The entry is removed after the money was set aside: no rows left, but the pot still holds a part there.
        repo.deleteExpense(repo.getExpense(opening)!!)
        assertEquals(5_000L, part(pot, acct))
        repo.deleteAccount(acct)
        assertTrue(repo.observePotParts().first().isEmpty())
        assertTrue(repo.observePotMoves(pot).first().isEmpty())
        // The key is reused by the next account: the old part must not come back.
        val reused = repo.addAccount("Next")
        assertEquals(acct, reused)
        assertEquals(0L, part(pot, reused))
        assertTrue(repo.observePotParts().first().isEmpty())
    }

    @Test
    fun aPotCountsAsStoredData() = runTest {
        assertFalse(repo.hasStoredData())
        repo.addPot("Emergency")
        assertTrue(repo.hasStoredData())
    }
}
