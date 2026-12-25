package app.accounting.backup

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotMoveEntity
import app.accounting.data.SCENARIO_DAY
import app.accounting.data.SCENARIO_FETCH
import app.accounting.data.SCENARIO_RATES
import app.accounting.data.SCENARIO_TODAY
import app.accounting.data.addMixedPots
import app.accounting.data.potCovers
import app.accounting.model.CategoryKind
import app.accounting.model.DEFAULT_MAIN_CURRENCY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/** Synthetic rows only: pot names and amounts are invented. */
@RunWith(RobolectricTestRunner::class)
class BackupPotsRepositoryTest {
    private lateinit var source: AppDatabase
    private lateinit var target: AppDatabase
    private lateinit var sourceRepo: AccountingRepository
    private lateinit var targetRepo: AccountingRepository
    private val day = LocalDate.of(2031, 4, 1)
    private val created = "2031-04-02T10:00:00"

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

    private fun toBytes(data: BackupData): ByteArray =
        ByteArrayOutputStream().also { BackupXlsx.write(it, data) }.toByteArray()

    private fun fromBytes(bytes: ByteArray, current: Int = AppDatabase.VERSION) = BackupXlsx.read(ByteArrayInputStream(bytes), current)

    @Test
    fun potsMovesAndPartlyPaidExpenseSurviveABackup() = runTest {
        sourceRepo.ensureDefaultCategories()
        val category = source.categoryDao().getAll().first { it.kind == CategoryKind.EXPENSE }
        sourceRepo.setOpeningBalance(Store.BANK, 100_000, day)
        val pot = sourceRepo.addPot("Synthetic pot")
        sourceRepo.addPotMove(PotMoveEntity(potId = pot, date = day, cents = 30_000, store = Store.BANK, currency = DEFAULT_MAIN_CURRENCY))
        sourceRepo.addPotMove(PotMoveEntity(potId = pot, date = day, cents = -5_000, store = Store.BANK, currency = DEFAULT_MAIN_CURRENCY))
        val expense = sourceRepo.addExpense(
            ExpenseEntity(
                date = day, amountCents = 50_000, description = "Synthetic repair", categoryId = category.id,
                store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
                kind = TxKind.EXPENSE, potId = pot,
            ),
        )
        // The repository sets the covered amount: the pot holds 25 000 of the 50 000.
        assertEquals(25_000L, source.expenseDao().getAll().single { it.id == expense }.potCents)

        val exported = sourceRepo.exportBackup("3.2.0", created)
        assertEquals(1, exported.pots.size)
        assertEquals(2, exported.potMoves.size)
        val restored = fromBytes(toBytes(exported))
        targetRepo.restoreBackup(restored)
        assertEquals(exported, targetRepo.exportBackup("3.2.0", created))
    }

    /** Data of a file without pots (the sheets of a version 8 file are checked in BackupPotsTest) restores and clears pots. */
    @Test
    fun restoreWithoutPotsClearsThePots() = runTest {
        sourceRepo.ensureDefaultCategories()
        sourceRepo.setOpeningBalance(Store.BANK, 100_000, day)
        val pot = sourceRepo.addPot("Synthetic pot")
        sourceRepo.addPotMove(PotMoveEntity(potId = pot, date = day, cents = 1_000, store = Store.BANK, currency = DEFAULT_MAIN_CURRENCY))
        targetRepo.restoreBackup(fromBytes(toBytes(sourceRepo.exportBackup("3.2.0", created))))
        assertEquals(1, targetRepo.exportBackup("3.2.0", created).pots.size)
        val empty = sourceRepo.exportBackup("3.2.0", created).copy(pots = emptyList(), potMoves = emptyList())
        targetRepo.restoreBackup(fromBytes(toBytes(empty)))
        assertEquals(emptyList<Any>(), targetRepo.exportBackup("3.2.0", created).pots)
        assertEquals(emptyList<Any>(), targetRepo.exportBackup("3.2.0", created).potMoves)
    }

    /** Export after the change to USD, restore into an empty database: the parts and every cover are the same. */
    @Test
    fun partsAndCoversSurviveAnExportAfterTheChangeToUsd() = runTest {
        source.rateDao().upsertAll(SCENARIO_RATES)
        val pot = sourceRepo.addMixedPots(SCENARIO_DAY)
        assertTrue(sourceRepo.changeMainCurrency("USD", SCENARIO_TODAY, SCENARIO_FETCH).isEmpty())
        val partsBefore = sourceRepo.observePotParts().first().toSet()
        val coversBefore = sourceRepo.potCovers(pot)

        targetRepo.restoreBackup(fromBytes(toBytes(sourceRepo.exportBackup("3.2.0", created))))

        assertEquals("USD", targetRepo.observeMainCurrency().first())
        assertEquals(partsBefore, targetRepo.observePotParts().first().toSet())
        assertEquals(coversBefore, targetRepo.potCovers(pot))
    }
}
