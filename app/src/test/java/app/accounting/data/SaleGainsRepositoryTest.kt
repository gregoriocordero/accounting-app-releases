package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.Store
import app.accounting.model.TradeSide
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Realized gains of sales count as Investment income and in Trends earned; balances do not change. Synthetic data only. */
@RunWith(RobolectricTestRunner::class)
class SaleGainsRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private val march = LocalDate.of(2026, 3, 10)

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

    private suspend fun investmentId() = db.categoryDao().findByKey("INVESTMENT_INCOME")!!.id

    private suspend fun seedBuyAndSell(sellCents: Long) {
        repo.ensureDefaultCategories()
        repo.addTrade(LocalDate.of(2026, 1, 10), "SYN", TradeSide.BUY, 10.0, 10_000, "", Store.BANK)
        repo.addTrade(march, "SYN", TradeSide.SELL, 10.0, sellCents, "", Store.BANK)
    }

    @Test
    fun saleProfitIsInvestmentIncomeOfItsMonthAndBalancesStay() = runTest {
        seedBuyAndSell(15_000)

        val earnings = repo.observeIncomeTotalsByCategory(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31)).first()
        assertEquals(5_000L, earnings.single { it.categoryId == investmentId() }.total)
        val january = repo.observeIncomeTotalsByCategory(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31)).first()
        assertTrue(january.none { it.categoryId == investmentId() })

        val monthly = repo.observeMonthlyLedger(2026, null).first()
        assertEquals(5_000L, monthly[2].earnedCents)
        assertEquals(5_000L, monthly[2].endBalanceCents)
        assertEquals(0L, monthly[2].spentCents)
        assertEquals(5_000L, repo.observeYearlyLedger(null).first().single().earnedCents)
        assertEquals(5_000L, repo.observeBalances().first()[Store.BANK])
    }

    @Test
    fun lossLowersInvestmentIncome() = runTest {
        seedBuyAndSell(8_000)

        val earnings = repo.observeIncomeTotalsByCategory(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31)).first()
        assertEquals(-2_000L, earnings.single { it.categoryId == investmentId() }.total)
        assertEquals(-2_000L, repo.observeMonthlyLedger(2026, null).first()[2].earnedCents)
        assertEquals(-2_000L, repo.observeBalances().first()[Store.BANK])
    }

    @Test
    fun trendsStoreFilterCountsOnlyGainsOfThatStore() = runTest {
        seedBuyAndSell(15_000)

        assertEquals(5_000L, repo.observeMonthlyLedger(2026, Store.BANK).first()[2].earnedCents)
        assertEquals(0L, repo.observeMonthlyLedger(2026, Store.CASH).first()[2].earnedCents)
        assertTrue(repo.observeYearlyLedger(Store.CASH).first().all { it.earnedCents == 0L })
    }

    @Test
    fun categoryTrendOfInvestmentIncomeAddsSaleGainsOfItsMonth() = runTest {
        seedBuyAndSell(15_000)

        val monthly = repo.observeCategoryTrend(investmentId(), yearly = false, year = 2026).first()
        assertEquals(5_000L, monthly[2].totalCents)
        assertEquals(0L, monthly[0].totalCents)
        assertEquals(listOf(CategoryPeriodTotal(2026, 5_000L)), repo.observeCategoryTrend(investmentId(), yearly = true, year = 2026).first())
        // Gains never count in another category.
        val home = db.categoryDao().findByKey("HOME")!!.id
        assertTrue(repo.observeCategoryTrend(home, yearly = false, year = 2026).first().all { it.totalCents == 0L })
    }

    @Test
    fun entriesListGainsOnlyInTheInvestmentIncomeRow() = runTest {
        seedBuyAndSell(15_000)
        val range = LocalDate.of(2026, 3, 1) to LocalDate.of(2026, 3, 31)

        val gains = repo.observeGainEntries(range.first, range.second, listOf(investmentId())).first()
        assertEquals(listOf(5_000L), gains.map { it.gain.gainCents })
        assertEquals(Store.BANK, gains.single().store)
        assertTrue(repo.observeGainEntries(range.first, range.second, listOf(-1L)).first().isEmpty())
    }
}
