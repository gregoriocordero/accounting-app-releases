package app.accounting.backup

import android.app.job.JobScheduler
import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Synthetic data only: the expense is invented. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AutoBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val uri = Uri.parse("content://test.backup/accounting-backup.xlsx")
    private val scheduler get() = context.getSystemService(JobScheduler::class.java)

    @Before
    fun setUp() {
        context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE).edit().clear().commit()
        scheduler.cancel(AutoBackup.JOB_ID)
    }

    @After
    fun tearDown() {
        scheduler.cancel(AutoBackup.JOB_ID)
        db.close()
    }

    @Test
    fun runWritesABackupThatReadsBack() {
        runBlocking {
            repo.addExpense(
                ExpenseEntity(
                    id = 1, date = LocalDate.of(2031, 1, 5), amountCents = 1_000L, description = "Synthetic shop",
                    categoryId = null, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL,
                    sourceRef = null, kind = TxKind.EXPENSE,
                ),
            )
        }
        val baos = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(uri, baos)
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)

        val ok = runBlocking { AutoBackup.run(context, repo, "9.9.9") }

        assertTrue(ok)
        val data = BackupZip.read(ByteArrayInputStream(baos.toByteArray()), AppDatabase.VERSION)
        assertEquals(1, data.expenses.size)
        assertNotNull(AutoBackup.lastSuccess(context))
        assertNull(AutoBackup.lastFailure(context))
    }

    @Test
    fun runWithoutRegisteredStreamFailsAndRecordsIt() {
        AutoBackup.enable(context, AutoBackupFrequency.DAILY, Uri.parse("content://test.backup/missing.xlsx"))

        val ok = runBlocking { AutoBackup.run(context, repo, "9.9.9") }

        assertFalse(ok)
        assertNotNull(AutoBackup.lastFailure(context))
        assertNull(AutoBackup.lastSuccess(context))
    }

    private fun synthetic(id: Long, description: String) = ExpenseEntity(
        id = id, date = LocalDate.of(2031, 1, 5), amountCents = 1_000L, description = description,
        categoryId = null, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL,
        sourceRef = null, kind = TxKind.EXPENSE,
    )

    @Test
    fun failedExportLeavesTheOldFileUntouchedAndRecordsTheFailure() {
        runBlocking { repo.addExpense(synthetic(1, "Synthetic shop")) }
        val old = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(uri, old)
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)
        assertTrue(runBlocking { AutoBackup.run(context, repo, "9.9.9") })
        val before = old.toByteArray()

        // A database that is closed: the export throws before anything is written.
        val closed = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        closed.close()
        val ok = runBlocking { AutoBackup.run(context, AccountingRepository(closed), "9.9.9") }

        assertFalse(ok)
        assertArrayEquals(before, old.toByteArray())
        assertNotNull(AutoBackup.lastFailure(context))
    }

    @Test
    fun shorterSecondBackupLeavesAReadableZip() {
        runBlocking {
            repo.addExpense(synthetic(1, "Synthetic one"))
            repo.addExpense(synthetic(2, "Synthetic two"))
            repo.addExpense(synthetic(3, "Synthetic three"))
        }
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)
        val first = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(uri, first)
        assertTrue(runBlocking { AutoBackup.run(context, repo, "9.9.9") })
        runBlocking {
            repo.deleteExpense(checkNotNull(repo.getExpense(2)))
            repo.deleteExpense(checkNotNull(repo.getExpense(3)))
        }

        // The provider truncates the file before the write; this run gets an empty stream.
        val second = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(uri, second)
        assertTrue(runBlocking { AutoBackup.run(context, repo, "9.9.9") })

        assertEquals(1, BackupZip.read(ByteArrayInputStream(second.toByteArray()), AppDatabase.VERSION).expenses.size)
    }

    @Test
    fun enableSchedulesTheWeeklyJob() {
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)

        val job = scheduler.getPendingJob(AutoBackup.JOB_ID)
        assertNotNull(job)
        assertEquals(TimeUnit.DAYS.toMillis(7), job!!.intervalMillis)
        assertTrue(job.isRequireBatteryNotLow)
        assertTrue(job.isPersisted)
    }

    @Test
    fun setFrequencyChangesTheIntervalAndDisableRemovesEverything() {
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)

        AutoBackup.setFrequency(context, AutoBackupFrequency.DAILY)
        assertEquals(TimeUnit.DAYS.toMillis(1), scheduler.getPendingJob(AutoBackup.JOB_ID)!!.intervalMillis)

        AutoBackup.disable(context)
        assertNull(scheduler.getPendingJob(AutoBackup.JOB_ID))
        assertEquals(AutoBackupFrequency.OFF, AutoBackup.frequency(context))
        assertNull(AutoBackup.uri(context))
    }

    @Test
    fun ensureScheduledSchedulesAgainWhenCancelledAndDoesNothingWhenOff() {
        AutoBackup.enable(context, AutoBackupFrequency.MONTHLY, uri)
        scheduler.cancel(AutoBackup.JOB_ID)

        AutoBackup.ensureScheduled(context)
        assertNotNull(scheduler.getPendingJob(AutoBackup.JOB_ID))

        AutoBackup.disable(context)
        AutoBackup.ensureScheduled(context)
        assertNull(scheduler.getPendingJob(AutoBackup.JOB_ID))
    }
}
