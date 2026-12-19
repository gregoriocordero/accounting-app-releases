package app.accounting.backup

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.data.AccountEntity
import app.accounting.data.AccountTransfer
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.RuleEntity
import app.accounting.model.AssetClass
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/** Synthetic rows only: names, coins, amounts and notes are invented. */
@RunWith(RobolectricTestRunner::class)
class BackupRepositoryTest {
    private lateinit var source: AppDatabase
    private lateinit var target: AppDatabase
    private lateinit var sourceRepo: AccountingRepository
    private lateinit var targetRepo: AccountingRepository
    private val day = LocalDate.of(2031, 4, 1)

    @Before
    fun setUp() {
        source = inMemory()
        target = inMemory()
        sourceRepo = AccountingRepository(source)
        targetRepo = AccountingRepository(target)
    }

    @After
    fun tearDown() {
        source.close()
        target.close()
    }

    private fun inMemory() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        AppDatabase::class.java,
    ).allowMainThreadQueries().build()

    /** Every table, read with the DAOs. */
    private suspend fun AppDatabase.tables(): List<Any> = listOf(
        categoryDao().getAll(),
        expenseDao().getAll(),
        ruleDao().getAll(),
        tradeDao().getAll(),
        priceDao().getAll(),
        cryptoTransferDao().getAll(),
        accountDao().getAll(),
    )

    private suspend fun seedSource() {
        sourceRepo.ensureDefaultCategories()
        // The postal rows need their account, as the 5 -> 6 migration gives a database that has them.
        source.accountDao().insert(AccountEntity(Store.POSTAL, null))
        val savings = sourceRepo.addAccount("Synthetic")
        sourceRepo.renameAccount(savings, "Synthetic savings")
        val card = sourceRepo.addAccount("Synthetic card")
        sourceRepo.closeAccount(card)
        sourceRepo.addAccountTransfer(AccountTransfer(day, 2_500, "Synthetic move", Store.BANK, savings))
        val categories = source.categoryDao().getAll()
        val expenseCategory = categories.first { it.kind == CategoryKind.EXPENSE }
        val incomeCategory = categories.first { it.kind == CategoryKind.INCOME }
        sourceRepo.addExpense(
            ExpenseEntity(
                date = day, amountCents = 4_200, description = "Synthetic shop", categoryId = expenseCategory.id,
                store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
            ),
        )
        sourceRepo.addExpense(
            ExpenseEntity(
                date = day, amountCents = -1_000, description = "Synthetic refund", categoryId = expenseCategory.id,
                store = Store.CASH, method = PaymentMethod.CREDIT_CARD, source = Source.MANUAL, sourceRef = null,
            ),
        )
        sourceRepo.addExpense(
            ExpenseEntity(
                date = day, amountCents = 300_000, description = "Synthetic pay", categoryId = incomeCategory.id,
                store = Store.POSTAL, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
                kind = TxKind.INCOME,
            ),
        )
        sourceRepo.addTrade(day, "SYNTH", TradeSide.BUY, 4.0, 40_000, "synthetic", Store.BANK)
        sourceRepo.addTrade(day.plusDays(1), "SYNTH", TradeSide.SELL, 1.5, 9_000, "synthetic sale", Store.BANK)
        sourceRepo.addCryptoTrade(day, "COIN", TradeSide.BUY, 0.5, 9_000, "synthetic")
        sourceRepo.addCryptoTransfer(day, 50_000, "synthetic deposit", Store.BANK)
        sourceRepo.setPrice("SYNTH", 1_100, day)
        source.ruleDao().insertAll(listOf(RuleEntity(pattern = "synthetic", categoryId = expenseCategory.id)))
    }

    private suspend fun seedTarget() {
        targetRepo.ensureDefaultCategories()
        val category = target.categoryDao().getAll().first()
        targetRepo.addExpense(
            ExpenseEntity(
                date = LocalDate.of(2030, 1, 1), amountCents = 99, description = "Other synthetic row",
                categoryId = category.id, store = Store.CASH, method = PaymentMethod.DIRECT, source = Source.MANUAL,
                sourceRef = null,
            ),
        )
        targetRepo.addTrade(LocalDate.of(2030, 1, 2), "OTHER", TradeSide.BUY, 1.0, 1_000, "", Store.POSTAL)
        targetRepo.setPrice("OTHER", 2_000, LocalDate.of(2030, 1, 2))
    }

    private fun toBytes(data: BackupData): ByteArray = ByteArrayOutputStream().also { BackupXlsx.write(it, data) }.toByteArray()

    private fun fromBytes(bytes: ByteArray): BackupData = BackupXlsx.read(ByteArrayInputStream(bytes), AppDatabase.VERSION)

    @Test
    fun exportWriteReadRestoreReproducesEveryTable() = runTest {
        seedSource()
        seedTarget()

        val bytes = toBytes(sourceRepo.exportBackup("1.3.0", "2031-04-02T09:00:00"))
        targetRepo.restoreBackup(fromBytes(bytes))

        assertEquals(source.tables(), target.tables())
    }

    @Test
    fun restoredDatabaseGivesTheSameFigures() = runTest {
        seedSource()
        seedTarget()

        targetRepo.restoreBackup(fromBytes(toBytes(sourceRepo.exportBackup("1.3.0", "2031-04-02T09:00:00"))))

        assertEquals(sourceRepo.observeBalances().first(), targetRepo.observeBalances().first())
        assertEquals(sourceRepo.observeHoldings(AssetClass.STOCK).first(), targetRepo.observeHoldings(AssetClass.STOCK).first())
        assertEquals(sourceRepo.observeHoldings(AssetClass.CRYPTO).first(), targetRepo.observeHoldings(AssetClass.CRYPTO).first())
        assertEquals(sourceRepo.observeExchangeCash().first(), targetRepo.observeExchangeCash().first())
        assertTrue(sourceRepo.observeHoldings(AssetClass.STOCK).first().isNotEmpty())
    }

    @Test
    fun failedRestoreRollsBackAndKeepsPreviousRows() = runTest {
        seedSource()
        seedTarget()
        val before = target.tables()

        val broken = sourceRepo.exportBackup("1.3.0", "2031-04-02T09:00:00").let { data ->
            data.copy(expenses = data.expenses + data.expenses.first().copy(id = 900, categoryId = 999))
        }
        try {
            targetRepo.restoreBackup(broken)
            fail("restore with a missing category must throw")
        } catch (expected: IllegalArgumentException) {
            // expected: the restore is refused
        }

        assertEquals(before, target.tables())
    }
}
