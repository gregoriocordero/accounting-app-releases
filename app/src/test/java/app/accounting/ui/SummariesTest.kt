package app.accounting.ui

import app.accounting.data.AccountEntity
import app.accounting.data.StoreMethodTotal
import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummariesTest {
    private val bank = AccountEntity(Store.BANK, null)
    private val cash = AccountEntity(Store.CASH, null)
    private val postal = AccountEntity(Store("POSTAL"), null)
    private val savings = AccountEntity(Store("ACCOUNT_1"), "Savings")
    private val oldCard = AccountEntity(Store("ACCOUNT_2"), "Old card", closed = true)
    private val accounts = listOf(bank, cash, postal, savings)

    private fun rowsOf(totals: List<StoreMethodTotal>, accounts: List<AccountEntity> = listOf(bank, cash)) =
        paymentBuckets(totals, accounts)

    @Test
    fun emptyTotalsGiveTheBankMethodsAndCashAtZero() {
        assertEquals(
            listOf(
                PaymentBucket(Store.BANK, PaymentMethod.DIRECT) to 0L,
                PaymentBucket(Store.BANK, PaymentMethod.CREDIT_CARD) to 0L,
                PaymentBucket(Store.BANK, PaymentMethod.CORPORATE_CARD) to 0L,
                PaymentBucket(Store.CASH, null) to 0L,
            ),
            rowsOf(emptyList()),
        )
    }

    @Test
    fun rowsFollowTheDisplayOrderOfTheAccounts() {
        val rows = rowsOf(emptyList(), accounts + listOf(oldCard)).map { it.first }
        assertEquals(
            listOf(
                PaymentBucket(Store.BANK, PaymentMethod.DIRECT),
                PaymentBucket(Store.BANK, PaymentMethod.CREDIT_CARD),
                PaymentBucket(Store.BANK, PaymentMethod.CORPORATE_CARD),
                PaymentBucket(Store.CASH, null),
                PaymentBucket(Store("POSTAL"), null),
                PaymentBucket(Store("ACCOUNT_1"), null),
            ),
            rows,
        )
    }

    @Test
    fun bankMethodsAreSplitAndOtherAccountsSumEveryMethod() {
        val rows = rowsOf(
            listOf(
                StoreMethodTotal(Store.BANK, PaymentMethod.DIRECT, 1000),
                StoreMethodTotal(Store.BANK, PaymentMethod.CREDIT_CARD, 200),
                StoreMethodTotal(Store.BANK, PaymentMethod.CORPORATE_CARD, 30),
                StoreMethodTotal(Store.CASH, PaymentMethod.DIRECT, 4),
                StoreMethodTotal(Store("POSTAL"), PaymentMethod.DIRECT, 500),
                StoreMethodTotal(Store("POSTAL"), PaymentMethod.CREDIT_CARD, 7),
            ),
            accounts,
        ).toMap()
        assertEquals(1000L, rows[PaymentBucket(Store.BANK, PaymentMethod.DIRECT)])
        assertEquals(200L, rows[PaymentBucket(Store.BANK, PaymentMethod.CREDIT_CARD)])
        assertEquals(30L, rows[PaymentBucket(Store.BANK, PaymentMethod.CORPORATE_CARD)])
        assertEquals(4L, rows[PaymentBucket(Store.CASH, null)])
        assertEquals(507L, rows[PaymentBucket(Store("POSTAL"), null)])
    }

    @Test
    fun aUserAccountShowsItsSpending() {
        val rows = rowsOf(listOf(StoreMethodTotal(Store("ACCOUNT_1"), PaymentMethod.DIRECT, 900)), accounts).toMap()
        assertEquals(900L, rows[PaymentBucket(Store("ACCOUNT_1"), null)])
    }

    @Test
    fun anOpenAccountWithoutSpendingIsStillListed() {
        val rows = rowsOf(emptyList(), accounts).map { it.first.store }
        assertTrue(Store("ACCOUNT_1") in rows)
    }

    @Test
    fun aClosedAccountIsListedOnlyWithSpending() {
        val without = rowsOf(emptyList(), listOf(bank, cash, oldCard)).map { it.first.store }
        assertFalse(Store("ACCOUNT_2") in without)

        val with = rowsOf(listOf(StoreMethodTotal(Store("ACCOUNT_2"), PaymentMethod.DIRECT, 350)), listOf(bank, cash, oldCard))
        assertEquals(PaymentBucket(Store("ACCOUNT_2"), null) to 350L, with.last())
    }

    @Test
    fun percentRoundsAndHandlesZeroTotal() {
        assertEquals(0, percent(5, 0))
        assertEquals(0, percent(0, 100))
        assertEquals(33, percent(1, 3))
        assertEquals(67, percent(2, 3))
        assertEquals(100, percent(250, 250))
    }
}
