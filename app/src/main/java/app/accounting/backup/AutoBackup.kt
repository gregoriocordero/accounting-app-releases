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
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

enum class AutoBackupFrequency(val days: Long) { OFF(0), DAILY(1), WEEKLY(7), MONTHLY(30) }

/** Automatic backup: one file the user picked, overwritten by a periodic JobScheduler job. */
object AutoBackup {
    const val JOB_ID = 1

    private const val PREFS = "auto_backup"
    private const val KEY_FREQUENCY = "frequency"
    private const val KEY_URI = "uri"
    private const val KEY_LAST_SUCCESS = "last_success"
    private const val KEY_LAST_FAILURE = "last_failure"
    private const val RW_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun frequency(context: Context): AutoBackupFrequency {
        val name = prefs(context).getString(KEY_FREQUENCY, null)
        return AutoBackupFrequency.entries.firstOrNull { it.name == name } ?: AutoBackupFrequency.OFF
    }

    fun uri(context: Context): Uri? = prefs(context).getString(KEY_URI, null)?.let(Uri::parse)

    fun lastSuccess(context: Context): Long? = prefs(context).getLong(KEY_LAST_SUCCESS, 0L).takeIf { it > 0 }

    fun lastFailure(context: Context): Long? = prefs(context).getLong(KEY_LAST_FAILURE, 0L).takeIf { it > 0 }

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
     * Writes the backup over the saved file. Returns false when there is no file or the write failed.
     * The zip is built in memory first, so an export that fails or is cancelled leaves the old file untouched.
     */
    suspend fun run(context: Context, repository: AccountingRepository, appVersion: String): Boolean = runLock.withLock {
        withContext(Dispatchers.IO) {
            val uri = uri(context) ?: return@withContext false
            try {
                val created = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                val buffer = ByteArrayOutputStream()
                BackupZip.write(buffer, repository, appVersion, created)
                withContext(NonCancellable) {
                    // Mode "wt" truncates the file: a plain "w" may keep old bytes after a shorter write, leaving a broken zip.
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(buffer.toByteArray()) }
                        ?: throw IOException("Cannot open the backup file")
                    prefs(context).edit().putLong(KEY_LAST_SUCCESS, System.currentTimeMillis()).apply()
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                prefs(context).edit().putLong(KEY_LAST_FAILURE, System.currentTimeMillis()).apply()
                false
            }
        }
    }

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
