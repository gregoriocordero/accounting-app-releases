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
import app.accounting.data.PriceEntity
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
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.channels.WritableByteChannel
import java.nio.channels.ReadableByteChannel
import java.nio.channels.FileLock
import java.nio.channels.FileChannel
import java.nio.MappedByteBuffer
import java.nio.ByteBuffer
import java.io.RandomAccessFile
import java.io.IOException
import org.junit.Assert.assertThrows
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Synthetic data only: the expense is invented. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AutoBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val uri = OneFileProvider.URI
    private val file = File(context.cacheDir, "target.zip")
    private val scheduler get() = context.getSystemService(JobScheduler::class.java)

    @Before
    fun setUp() {
        context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE).edit().clear().commit()
        scheduler.cancel(AutoBackup.JOB_ID)
        file.writeBytes(ByteArray(0))
        OneFileProvider.install(file)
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
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)

        val ok = runBlocking { AutoBackup.run(context, repo, "9.9.9") }

        assertTrue(ok)
        val data = read()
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
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)
        assertTrue(run())
        val before = file.readBytes()

        // A database that is closed: the export throws before anything is written.
        val closed = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        closed.close()
        val ok = runBlocking { AutoBackup.run(context, AccountingRepository(closed), "9.9.9") }

        assertFalse(ok)
        assertArrayEquals(before, file.readBytes())
        assertNotNull(AutoBackup.lastFailure(context))
    }

    @Test
    fun shorterBackupOverALongerFileIsCutToLength() {
        runBlocking { repo.addExpense(synthetic(1, "Synthetic one")) }
        file.writeBytes(ByteArray(200_000) { 'x'.code.toByte() })
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)

        assertTrue(run())

        assertTrue(file.length() < 200_000)
        assertEquals(1, read().expenses.size)
    }

    @Test
    fun providerThatOnlyStreamsIsWrittenToo() {
        runBlocking { repo.addExpense(synthetic(1, "Synthetic one")) }
        file.writeBytes(ByteArray(200_000) { 'x'.code.toByte() })
        OneFileProvider.streamsOnly = true
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)

        assertTrue(run())

        assertEquals(1, read().expenses.size)
    }

    // An app with nothing of the person's (after a reinstall, on a new phone) must not replace a backup that holds entries.

    private fun assertKept(old: ByteArray) {
        file.writeBytes(old)
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)
        assertFalse(run())
        assertArrayEquals(old, file.readBytes())
        assertNull(AutoBackup.lastSuccess(context))
        assertNull(AutoBackup.lastFailure(context))
        assertNotNull(AutoBackup.kept(context))
    }

    @Test
    fun emptyAppKeepsTheBackupInTheFile() = assertKept(zip(data()))

    @Test
    fun appWithOnlyPracticeRowsKeepsTheBackupInTheFile() {
        runBlocking { repo.addExpense(synthetic(1, "Practice").copy(source = Source.TUTORIAL)) }
        assertKept(zip(data()))
    }

    @Test
    fun emptyAppKeepsAnOlderPlainXlsxBackup() =
        assertKept(ByteArrayOutputStream().also { BackupXlsx.write(it, data()) }.toByteArray())

    @Test
    fun emptyAppKeepsABackupFromANewerVersion() =
        assertKept(zip(data().copy(databaseVersion = AppDatabase.VERSION + 1)))

    @Test
    fun emptyAppKeepsABackupThatHoldsOnlyAPrice() = assertKept(
        zip(data().copy(expenses = emptyList(), prices = listOf(PriceEntity("SYN", 100, LocalDate.of(2031, 1, 5))))),
    )

    private fun assertReplaced(old: ByteArray) {
        file.writeBytes(old)
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, uri)
        assertTrue(run())
        read()
        assertNotNull(AutoBackup.lastSuccess(context))
    }

    @Test
    fun emptyAppReplacesAForeignFile() = assertReplaced("not a backup".toByteArray())

    @Test
    fun emptyAppReplacesADamagedZip() = assertReplaced(zip(data()).copyOf(60))

    @Test
    fun emptyAppReplacesABackupWithOnlyPracticeRows() =
        assertReplaced(zip(data().copy(expenses = listOf(synthetic(1, "Practice").copy(source = Source.TUTORIAL)))))

    @Test
    fun theKeptMarkGoesAwayWithTheNextBackup() {
        assertKept(zip(data()))
        runBlocking { repo.addExpense(synthetic(1, "Synthetic shop")) }
        assertTrue(run())
        assertNull(AutoBackup.kept(context))
    }

    /** A disk that fills up past the old end: the old content must stay whole. */
    @Test
    fun aFullDiskLeavesTheOldContent() {
        val old = ByteArray(1_000) { 'x'.code.toByte() }
        file.writeBytes(old)
        RandomAccessFile(file, "rw").use { real ->
            assertThrows(IOException::class.java) { AutoBackup.overwrite(FullDisk(real.channel), ByteArray(5_000)) }
        }
        assertArrayEquals(old, file.readBytes())
    }

    /** A provider whose file cannot be cut: the in-place write gives up, so that the truncating write takes over. */
    @Test
    fun aFileThatCannotBeCutIsReportedForTheTruncatingWrite() {
        file.writeBytes(ByteArray(5_000) { 'x'.code.toByte() })
        RandomAccessFile(file, "rw").use { real ->
            assertEquals(false, AutoBackup.overwrite(NoTruncate(real.channel), ByteArray(1_000)))
        }
    }

    private fun run() = runBlocking { AutoBackup.run(context, repo, "9.9.9") }

    private fun read() = BackupZip.read(ByteArrayInputStream(file.readBytes()), AppDatabase.VERSION)

    /** A backup with one invented expense. */
    private fun data() = runBlocking { repo.exportBackup("1.2.3", "2031-02-03T04:05:06") }
        .copy(expenses = listOf(synthetic(7, "Synthetic from the file")))

    private fun zip(data: BackupData) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use {
            it.putNextEntry(ZipEntry(BackupZip.XLSX_ENTRY))
            BackupXlsx.write(it, data)
        }
    }.toByteArray()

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

/** Writing inside the file works; half of the first write past its end does, then the disk is full. */
private class FullDisk(private val real: FileChannel) : FileChannel() {
    private val limit = real.size()
    override fun write(src: ByteBuffer, position: Long): Int {
        if (position + src.remaining() <= limit) return real.write(src, position)
        if (position > limit) throw IOException("No space left on device")
        val half = src.slice()
        half.limit(half.remaining() / 2)
        val n = real.write(half, position)
        src.position(src.position() + n)
        return n
    }
    override fun size() = real.size()
    override fun truncate(size: Long): FileChannel = apply { real.truncate(size) }
    override fun force(metaData: Boolean) = real.force(metaData)
    override fun read(dst: ByteBuffer) = throw UnsupportedOperationException()
    override fun read(dsts: Array<out ByteBuffer>, offset: Int, length: Int) = throw UnsupportedOperationException()
    override fun read(dst: ByteBuffer, position: Long) = throw UnsupportedOperationException()
    override fun write(src: ByteBuffer) = throw UnsupportedOperationException()
    override fun write(srcs: Array<out ByteBuffer>, offset: Int, length: Int) = throw UnsupportedOperationException()
    override fun position() = throw UnsupportedOperationException()
    override fun position(newPosition: Long) = throw UnsupportedOperationException()
    override fun transferTo(position: Long, count: Long, target: WritableByteChannel) = throw UnsupportedOperationException()
    override fun transferFrom(src: ReadableByteChannel, position: Long, count: Long) = throw UnsupportedOperationException()
    override fun map(mode: MapMode, position: Long, size: Long): MappedByteBuffer = throw UnsupportedOperationException()
    override fun lock(position: Long, size: Long, shared: Boolean): FileLock = throw UnsupportedOperationException()
    override fun tryLock(position: Long, size: Long, shared: Boolean): FileLock = throw UnsupportedOperationException()
    override fun implCloseChannel() = Unit
}

/** Writes work, cutting the file does not. */
private class NoTruncate(private val real: FileChannel) : FileChannel() {
    override fun write(src: ByteBuffer, position: Long): Int = real.write(src, position)
    override fun size() = real.size()
    override fun truncate(size: Long): FileChannel = throw IOException("Invalid argument")
    override fun force(metaData: Boolean) = real.force(metaData)
    override fun read(dst: ByteBuffer) = throw UnsupportedOperationException()
    override fun read(dsts: Array<out ByteBuffer>, offset: Int, length: Int) = throw UnsupportedOperationException()
    override fun read(dst: ByteBuffer, position: Long) = throw UnsupportedOperationException()
    override fun write(src: ByteBuffer) = throw UnsupportedOperationException()
    override fun write(srcs: Array<out ByteBuffer>, offset: Int, length: Int) = throw UnsupportedOperationException()
    override fun position() = throw UnsupportedOperationException()
    override fun position(newPosition: Long) = throw UnsupportedOperationException()
    override fun transferTo(position: Long, count: Long, target: WritableByteChannel) = throw UnsupportedOperationException()
    override fun transferFrom(src: ReadableByteChannel, position: Long, count: Long) = throw UnsupportedOperationException()
    override fun map(mode: MapMode, position: Long, size: Long): MappedByteBuffer = throw UnsupportedOperationException()
    override fun lock(position: Long, size: Long, shared: Boolean): FileLock = throw UnsupportedOperationException()
    override fun tryLock(position: Long, size: Long, shared: Boolean): FileLock = throw UnsupportedOperationException()
    override fun implCloseChannel() = Unit
}
