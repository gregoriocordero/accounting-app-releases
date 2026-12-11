package app.accounting.data

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File

/**
 * Copies the database before an update opens it. A new versionCode is an update, so the copy is
 * kept under filesDir/db-backups/<previous versionCode>/ to restore from if the update goes wrong.
 */
object DatabaseBackup {
    const val DB_NAME = "accounting.db"
    const val PREFS_NAME = "db_guard"
    const val KEY_LAST_VERSION_CODE = "lastVersionCode"
    const val KEEP = 3
    private const val TAG = "DatabaseBackup"
    private val FILE_SUFFIXES = listOf("", "-wal", "-shm")

    /** Call before Room opens the database in this process. Never throws. */
    fun backupBeforeUpdate(context: Context) {
        try {
            val current = installedVersionCode(context)
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val dbFile = context.getDatabasePath(DB_NAME)
            // A database without a stored versionCode comes from a build before this guard existed.
            val last = when {
                prefs.contains(KEY_LAST_VERSION_CODE) -> prefs.getLong(KEY_LAST_VERSION_CODE, 0L)
                dbFile.exists() -> 0L
                else -> current
            }
            if (dbFile.exists() && last < current) {
                try {
                    val root = File(context.filesDir, "db-backups")
                    backupDatabaseFiles(dbFile, root, last)
                    pruneBackups(root, KEEP)
                } catch (e: Exception) {
                    Log.w(TAG, "Database backup failed; continuing", e)
                }
            }
            if (!prefs.contains(KEY_LAST_VERSION_CODE) || prefs.getLong(KEY_LAST_VERSION_CODE, 0L) != current) {
                prefs.edit().putLong(KEY_LAST_VERSION_CODE, current).commit()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Database guard skipped", e)
        }
    }

    /** Copies the database and its WAL and SHM files, when they exist, into backupRoot/<versionCode>/. */
    fun backupDatabaseFiles(dbFile: File, backupRoot: File, versionCode: Long): File {
        val target = File(backupRoot, versionCode.toString())
        val partial = File(backupRoot, "$versionCode.partial")
        partial.deleteRecursively()
        partial.mkdirs()
        FILE_SUFFIXES.forEach { suffix ->
            val source = File(dbFile.path + suffix)
            if (source.exists()) source.copyTo(File(partial, source.name), overwrite = true)
        }
        target.deleteRecursively()
        check(partial.renameTo(target)) { "Could not rename backup folder to ${target.name}" }
        return target
    }

    /** Keeps the [keep] folders with the highest versionCode; a higher versionCode is a newer app. */
    fun pruneBackups(backupRoot: File, keep: Int) {
        val folders = backupRoot.listFiles { f -> f.isDirectory && f.name.toLongOrNull() != null } ?: return
        folders.sortedByDescending { it.name.toLong() }.drop(keep).forEach { it.deleteRecursively() }
    }

    /** Read from PackageManager, not BuildConfig, so it matches the APK that is actually installed. */
    fun installedVersionCode(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
    }
}
