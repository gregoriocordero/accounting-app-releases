package app.accounting.backup

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.RuleEntity
import app.accounting.importer.RulesCsv
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Synthetic rows only: names, amounts and notes are invented. */
@RunWith(RobolectricTestRunner::class)
class BackupZipTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = AccountingRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** One expense, one custom category and one rule that points at it. */
    private suspend fun seed() {
        val categoryId = repo.addCategory("Synthetic category", CategoryKind.EXPENSE)
        db.ruleDao().insertAll(listOf(RuleEntity(pattern = "SYNTHETIC SHOP", categoryId = categoryId)))
        repo.addExpense(
            ExpenseEntity(
                id = 1, date = LocalDate.of(2031, 1, 5), amountCents = 1_250L, description = "Synthetic shop",
                categoryId = categoryId, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL,
                sourceRef = null, kind = TxKind.EXPENSE,
            ),
        )
    }

    private fun entries(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry: ZipEntry = zip.nextEntry ?: break
                out[entry.name] = zip.readBytes()
            }
        }
        return out
    }

    @Test
    fun writeThenReadGivesTheDatabaseRows() = runTest {
        seed()
        val out = ByteArrayOutputStream()
        BackupZip.write(out, repo, "9.9.9", "2031-02-03T04:05:06")

        val data = BackupZip.read(ByteArrayInputStream(out.toByteArray()), AppDatabase.VERSION)
        val expected = repo.exportBackup("9.9.9", "2031-02-03T04:05:06")
        assertEquals(1, data.expenses.size)
        assertEquals(1, data.categories.size)
        assertEquals(1, data.rules.size)
        assertEquals(expected.expenses, data.expenses)
        assertEquals(expected.categories, data.categories)
        assertEquals(expected.rules, data.rules)
        assertEquals(listOf(BackupZip.XLSX_ENTRY, BackupZip.RULES_ENTRY), entries(out.toByteArray()).keys.toList())
    }

    @Test
    fun rulesCsvEntryParsesToTheCurrentRules() = runTest {
        seed()
        val out = ByteArrayOutputStream()
        BackupZip.write(out, repo, "9.9.9", "2031-02-03T04:05:06")

        val csv = entries(out.toByteArray()).getValue(BackupZip.RULES_ENTRY).toString(Charsets.UTF_8)
        assertEquals(repo.currentRules(), RulesCsv.parse(csv))
    }

    @Test
    fun plainXlsxFromAnOlderVersionStillReads() = runTest {
        seed()
        val xlsx = ByteArrayOutputStream().also { BackupXlsx.write(it, repo.exportBackup("1.0.0", "2031-02-03T04:05:06")) }
        val data = BackupZip.read(ByteArrayInputStream(xlsx.toByteArray()), AppDatabase.VERSION)
        assertEquals(1, data.expenses.size)
        assertEquals("1.0.0", data.appVersion)
    }

    @Test
    fun zipWithoutABackupIsRejected() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("x.txt"))
            zip.write("hello".toByteArray())
            zip.closeEntry()
        }
        assertThrows(BackupFormatException::class.java) {
            BackupZip.read(ByteArrayInputStream(out.toByteArray()), AppDatabase.VERSION)
        }
    }
}
