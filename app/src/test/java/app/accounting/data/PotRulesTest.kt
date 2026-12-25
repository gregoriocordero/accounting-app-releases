package app.accounting.data

import app.accounting.model.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Pure rules of the pots. Synthetic numbers only. */
class PotRulesTest {
    private val balances: Map<Store, Map<String, Long>> = mapOf(
        Store.BANK to mapOf("EUR" to 100_000L, "GBP" to 0L),
        Store.CASH to mapOf("EUR" to 0L),
    )

    private fun move(potId: Long = 1L, store: Store = Store.BANK, cents: Long, currency: String = "EUR") =
        PotMoveEntity(potId = potId, date = LocalDate.of(2032, 1, 5), cents = cents, store = store, currency = currency)

    private fun partsOf(vararg moves: PotMoveEntity) = moves.map { PotPart(it.potId, it.store, it.currency, it.cents) }

    @Test
    fun addingWithinTheFreeMoneyIsAllowedAndAboveItIsRefused() {
        assertNull(potMoveProblem(balances, emptyList(), old = null, new = move(cents = 100_000)))
        assertEquals(PotProblem.NOT_ENOUGH_FREE, potMoveProblem(balances, emptyList(), old = null, new = move(cents = 100_001)))
        val parts = partsOf(move(cents = 60_000))
        assertEquals(PotProblem.NOT_ENOUGH_FREE, potMoveProblem(balances, parts, old = null, new = move(cents = 40_001)))
        assertNull(potMoveProblem(balances, parts, old = null, new = move(cents = 40_000)))
    }

    @Test
    fun takingOutIsAllowedUpToWhatThePotHolds() {
        val parts = partsOf(move(cents = 60_000))
        assertNull(potMoveProblem(balances, parts, old = null, new = move(cents = -10_000)))
        assertEquals(PotProblem.NOT_ENOUGH_IN_POT, potMoveProblem(balances, parts, old = null, new = move(cents = -60_001)))
    }

    @Test
    fun editingAcrossAccountsNeedsFreeMoneyInTheNewAccount() {
        val old = move(store = Store.BANK, cents = 30_000)
        val parts = partsOf(old)
        val toCash = move(store = Store.CASH, cents = 30_000)
        assertEquals(PotProblem.NOT_ENOUGH_FREE, potMoveProblem(balances, parts, old = old, new = toCash))
        val richer = balances + (Store.CASH to mapOf("EUR" to 50_000L))
        assertNull(potMoveProblem(richer, parts, old = old, new = toCash))
    }

    @Test
    fun deletingMoneyThePotAlreadySpentIsRefused() {
        val old = move(cents = 30_000)
        assertEquals(PotProblem.NOT_ENOUGH_IN_POT, potMoveProblem(balances, listOf(PotPart(1L, Store.BANK, "EUR", 5_000)), old = old, new = null))
        assertNull(potMoveProblem(balances, partsOf(old), old = old, new = null))
    }

    @Test
    fun loweringAPartIsNeverRefusedForLackOfFreeMoney() {
        val zeroBank = mapOf(Store.BANK to mapOf("EUR" to 0L))
        assertNull(potMoveProblem(zeroBank, partsOf(move(cents = 60_000)), old = move(cents = 60_000), new = move(cents = 30_000)))
    }

    @Test
    fun currenciesAreKeptApart() {
        val parts = partsOf(move(cents = 60_000))
        assertEquals(PotProblem.NOT_ENOUGH_FREE, potMoveProblem(balances, parts, old = null, new = move(cents = 1, currency = "GBP")))
        assertEquals(60_000L, setAsideCents(parts, Store.BANK, "EUR"))
        assertEquals(0L, setAsideCents(parts, Store.BANK, "GBP"))
    }

    @Test
    fun negativeBalanceGivesNoFreeMoneyAndAllIsUncovered() {
        val negative = mapOf(Store.BANK to mapOf("EUR" to -5_000L))
        assertEquals(PotProblem.NOT_ENOUGH_FREE, potMoveProblem(negative, emptyList(), old = null, new = move(cents = 1)))
        assertEquals(0L, freeCents(-5_000L, 0L))
        assertEquals(3_000L, uncoveredCents(-5_000L, 3_000L))
        assertEquals(2_000L, uncoveredCents(1_000L, 3_000L))
        assertEquals(0L, uncoveredCents(5_000L, 3_000L))
        assertEquals(2_000L, freeCents(5_000L, 3_000L))
    }

    @Test
    fun potCoverIsWhatThePotHoldsCappedAtTheExpense() {
        assertEquals(20_000L, potCover(50_000L, 20_000L))
        assertEquals(20_000L, potCover(20_000L, 50_000L))
        assertEquals(0L, potCover(50_000L, -1L))
        assertEquals(0L, potCover(0L, 0L))
    }

    @Test
    fun noChangeIsNoProblem() {
        assertNull(potMoveProblem(balances, emptyList(), old = null, new = null))
    }
}
