package app.accounting.backup

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.accounting.AccountingApp
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.model.Source
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

enum class AutoBackupFrequency(val days: Long) { OFF(0), DAILY(1), WEEKLY(7), MONTHLY(30) }

/** A backup found in a file; [data] is null when a newer app version made it. */
class BackupInFile(val data: BackupData?)

/** Automatic backup: one file the user picked, overwritten by a periodic JobScheduler job. */
object AutoBackup {
    const val JOB_ID = 1

    private const val PREFS = "auto_backup"
    private const val KEY_FREQUENCY = "frequency"
    private const val KEY_URI = "uri"
    private const val KEY_LAST_SUCCESS = "last_success"
    private const val KEY_LAST_FAILURE = "last_failure"
    private const val KEY_KEPT = "kept"
    private const val MAX_READ_BYTES = 64 * 1024 * 1024 // far above any real backup
    private const val RW_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun frequency(context: Context): AutoBackupFrequency {
        val name = prefs(context).getString(KEY_FREQUENCY, null)
        return AutoBackupFrequency.entries.firstOrNull { it.name == name } ?: AutoBackupFrequency.OFF
    }

    fun uri(context: Context): Uri? = prefs(context).getString(KEY_URI, null)?.let(Uri::parse)

    fun lastSuccess(context: Context): Long? = prefs(context).getLong(KEY_LAST_SUCCESS, 0L).takeIf { it > 0 }

    fun lastFailure(context: Context): Long? = prefs(context).getLong(KEY_LAST_FAILURE, 0L).takeIf { it > 0 }

    /** When a run last left the file alone because the app has no entries and the file does; null after any other run. */
    fun kept(context: Context): Long? = prefs(context).getLong(KEY_KEPT, 0L).takeIf { it > 0 }

    /** For a restore: the app has data again, so the line about the kept file no longer holds. */
    fun clearKept(context: Context) = prefs(context).edit().remove(KEY_KEPT).apply()

    /** Whether a run would find something to back up. */
    suspend fun appHoldsEntries(repository: AccountingRepository): Boolean = repository.exportBackup("", "").holdsEntries()

    /** Throws SecurityException when the picker did not grant write access to the file. */
    fun enable(context: Context, frequency: AutoBackupFrequency, uri: Uri) {
        require(frequency != AutoBackupFrequency.OFF) { "Use disable to turn the automatic backup off" }
        context.contentResolver.takePersistableUriPermission(uri, RW_FLAGS)
        val old = uri(context)
        if (old != null && old != uri) releaseQuietly(context, old)
        prefs(context).edit()
            .putString(KEY_FREQUENCY, frequency.name)
            .putString(KEY_URI, uri.toString())
            .remove(KEY_LAST_SUCCESS)
            .remove(KEY_LAST_FAILURE)
            .remove(KEY_KEPT)
            .apply()
        schedule(context, frequency)
    }

    fun setFrequency(context: Context, frequency: AutoBackupFrequency) {
        if (frequency == AutoBackupFrequency.OFF) return disable(context)
        uri(context) ?: return
        prefs(context).edit().putString(KEY_FREQUENCY, frequency.name).apply()
        schedule(context, frequency)
    }

    fun disable(context: Context) {
        context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
        uri(context)?.let { releaseQuietly(context, it) }
        prefs(context).edit().clear().apply()
    }

    /** Schedules the job only when it is missing: rescheduling an existing job would restart its timer. */
    fun ensureScheduled(context: Context) {
        val frequency = frequency(context)
        if (frequency == AutoBackupFrequency.OFF || uri(context) == null) return
        if (context.getSystemService(JobScheduler::class.java).getPendingJob(JOB_ID) == null) schedule(context, frequency)
    }

    private fun schedule(context: Context, frequency: AutoBackupFrequency) {
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, AutoBackupJob::class.java))
            .setPeriodic(TimeUnit.DAYS.toMillis(frequency.days))
            .setRequiresBatteryNotLow(true)
            .setPersisted(true) // survives a reboot; needs RECEIVE_BOOT_COMPLETED
            .build()
        context.getSystemService(JobScheduler::class.java).schedule(job)
    }

    private val runLock = Mutex() // the button and the scheduled job never write the file at the same time

    /**
     * Writes the backup over the saved file and reads it back. The zip is built in memory first, so an export that fails
     * or is cancelled leaves the old file untouched. Returns false when there is no file, when the write failed, and when
     * the file was kept (see [kept]) because the app has no entries and the file holds a backup.
     */
    suspend fun run(context: Context, repository: AccountingRepository, appVersion: String): Boolean = runLock.withLock {
        withContext(Dispatchers.IO) {
            val uri = uri(context) ?: return@withContext false
            try {
                val created = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                val buffer = ByteArrayOutputStream()
                val data = BackupZip.write(buffer, repository, appVersion, created)
                if (!data.holdsEntries() && backupIn(context, uri) != null) {
                    prefs(context).edit().remove(KEY_LAST_FAILURE).putLong(KEY_KEPT, System.currentTimeMillis()).apply()
                    return@withContext false
                }
                withContext(NonCancellable) {
                    write(context, uri, buffer.toByteArray())
                    prefs(context).edit().remove(KEY_KEPT).putLong(KEY_LAST_SUCCESS, System.currentTimeMillis()).apply()
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                prefs(context).edit().remove(KEY_KEPT).putLong(KEY_LAST_FAILURE, System.currentTimeMillis()).apply()
                false
            }
        }
    }

    private fun write(context: Context, uri: Uri, bytes: ByteArray) {
        val resolver = context.contentResolver
        // A real file can be overwritten in place; a provider that only streams gets a truncating write.
        val descriptor = runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()
        val inPlace = descriptor?.use { d ->
            d.statSize >= 0 && FileOutputStream(d.fileDescriptor).channel.use { overwrite(it, bytes) }
        } == true
        // Mode "wt" truncates: a plain "w" may keep old bytes after a shorter write, leaving a broken zip.
        if (!inPlace) {
            val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the backup file")
            out.use { it.write(bytes) }
        }
        val written = resolver.openInputStream(uri)?.use { it.readBytes() }
        if (!written.contentEquals(bytes)) throw IOException("The backup file does not read back")
    }

    /**
     * Replaces the content without emptying the file first. What goes past the old end is written first: on a full
     * disk that fails while the old content is still whole.
     * False when the file could not be cut to the new length: the caller then writes it with truncation. A write that
     * fails throws instead, so a full disk never leads to that.
     * shortcut: the app dying during the second write leaves a mix of old and new; a rename needs a folder permission.
     */
    internal fun overwrite(channel: FileChannel, bytes: ByteArray): Boolean {
        val old = channel.size()
        fun put(from: Int, to: Int) {
            val buffer = ByteBuffer.wrap(bytes, from, to - from)
            while (buffer.hasRemaining()) channel.write(buffer, buffer.position().toLong())
        }
        val kept = minOf(old, bytes.size.toLong()).toInt()
        try {
            put(kept, bytes.size)
            channel.force(true)
        } catch (e: IOException) {
            channel.truncate(old)
            throw e
        }
        put(0, kept)
        try {
            channel.truncate(bytes.size.toLong())
        } catch (e: IOException) {
            return false
        }
        channel.force(true)
        return channel.size() == bytes.size.toLong()
    }

    /**
     * The backup in [uri] that is worth keeping: one with entries, or one from a newer app version (its data is null).
     * Null for anything else, also a damaged or foreign file. Throws when the file cannot be read. Blocking.
     */
    internal fun backupIn(context: Context, uri: Uri): BackupInFile? {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the backup file")
        val bytes = input.use { readUpTo(it, MAX_READ_BYTES) } ?: return null
        return try {
            val data = BackupZip.read(ByteArrayInputStream(bytes), AppDatabase.VERSION)
            if (data.holdsEntries()) BackupInFile(data) else null
        } catch (e: BackupTooNewException) {
            BackupInFile(null)
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null // a foreign file that unzips to more than the memory holds
        }
    }

    /** At most [limit] bytes; null when there are more. */
    private fun readUpTo(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(chunk)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > limit) return null
            out.write(chunk, 0, n)
        }
    }

    /** The person's own data: default categories and the practice rows of the tour do not count. */
    private fun BackupData.holdsEntries(): Boolean =
        expenses.any { it.source != Source.TUTORIAL } || trades.any { it.source != Source.TUTORIAL } ||
            cryptoTransfers.any { it.source != Source.TUTORIAL } || accounts.isNotEmpty() || prices.isNotEmpty()

    private fun releaseQuietly(context: Context, uri: Uri) {
        try {
            context.contentResolver.releasePersistableUriPermission(uri, RW_FLAGS)
        } catch (e: SecurityException) {
            // Already released or never granted: nothing to do.
        }
    }
}

/** Runs the automatic backup in the background, when the battery is not low. */
class AutoBackupJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.IO).launch {
            AutoBackup.run(
                applicationContext,
                (application as AccountingApp).repository,
                UpdateChecker.currentVersion(applicationContext),
            )
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true // reschedule: the run was cut short
    }
}
