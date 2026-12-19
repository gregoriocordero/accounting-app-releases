package app.accounting.move

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import app.accounting.AccountingApp
import app.accounting.backup.AutoBackup
import app.accounting.backup.BackupZip
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Hands the data to the new app, which reads it here (calls: "settings", "done"; file: "backup").
 * Exported without a permission, so every entry point first checks that the caller is signed with this app's key.
 */
class MoveProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        requireSameSigner()
        return when (method) {
            METHOD_SETTINGS -> {
                awaitApplicationStart()
                settingsBundle()
            }
            METHOD_DONE -> {
                awaitApplicationStart()
                done()
                Bundle.EMPTY
            }
            else -> throw IllegalArgumentException("Unknown method: $method")
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        requireSameSigner()
        if (uri.authority != AUTHORITY || uri.path != "/$PATH_BACKUP" || mode != "r") {
            throw FileNotFoundException("Not available: $uri ($mode)")
        }
        awaitApplicationStart()
        return backupDescriptor()
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        requireSameSigner()
        return null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        requireSameSigner()
        return null
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        requireSameSigner()
        return 0
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        requireSameSigner()
        return 0
    }

    override fun getType(uri: Uri): String? {
        requireSameSigner()
        return null
    }

    private fun requireSameSigner() {
        if (!isSameSigner(checkNotNull(context).packageManager, Binder.getCallingUid(), Process.myUid())) {
            throw SecurityException("Caller is not signed with this app's key")
        }
    }

    /** The settings of this app's three preference files. Booleans and strings keep their type; any other type is skipped, so one unknown setting never stops the move. */
    private fun settingsBundle(): Bundle = Bundle().apply {
        SETTINGS_FILES.forEach { name -> putBundle(name, preferencesBundle(name)) }
    }

    private fun preferencesBundle(name: String): Bundle {
        val prefs = checkNotNull(context).getSharedPreferences(name, Context.MODE_PRIVATE)
        return Bundle().apply {
            prefs.all.forEach { (key, value) ->
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is String -> putString(key, value)
                    else -> Unit // no such setting today; an older version may have left one
                }
            }
        }
    }

    /** The same zip as Export. Written to a new cache file, opened read-only and deleted at once: the descriptor keeps the data. */
    private fun backupDescriptor(): ParcelFileDescriptor {
        val context = checkNotNull(context)
        val repository = (context.applicationContext as AccountingApp).repository
        val file = File(context.cacheDir, "move-${UUID.randomUUID()}.zip")
        try {
            runBlocking {
                // Practice rows are not data: exportBackup takes every row, so they go first (every start deletes them anyway).
                repository.deleteTutorialRows()
                val created = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                file.outputStream().use { BackupZip.write(it, repository, UpdateChecker.currentVersion(context), created) }
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            file.delete()
        }
    }

    /** The new app has restored and compared everything: the notice switches to done, and the automatic backup is switched off so it never overwrites the file the new app may share. */
    private fun done() {
        val context = checkNotNull(context)
        MoveState.markDone(context)
        AutoBackup.disable(context)
    }

    companion object {
        const val AUTHORITY = "app.accounting.move"
        const val METHOD_SETTINGS = "settings"
        const val METHOD_DONE = "done"
        const val PATH_BACKUP = "backup"
        private val SETTINGS_FILES = listOf("settings", "trends", "market_symbols")

        /** PackageManager.checkSignatures. Robolectric always answers SIGNATURE_MATCH, so the tests replace it. */
        internal var checkSignatures: (PackageManager, Int, Int) -> Int = { pm, uid, myUid -> pm.checkSignatures(uid, myUid) }

        /** Only an app signed with the same key may use the provider (it has no permission). */
        internal fun isSameSigner(packageManager: PackageManager, callingUid: Int, myUid: Int): Boolean =
            checkSignatures(packageManager, callingUid, myUid) == PackageManager.SIGNATURE_MATCH

        /**
         * A provider can run before Application.onCreate (DatabaseBackup must run first, before the database opens):
         * wait for the main thread once. Binder threads only, never the main thread.
         */
        internal var awaitApplicationStart: () -> Unit = { runBlocking { withContext(Dispatchers.Main) {} } }
    }
}
