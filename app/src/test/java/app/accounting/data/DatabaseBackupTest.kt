package app.accounting.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Synthetic bytes only; no real data. */
@RunWith(RobolectricTestRunner::class)
class DatabaseBackupTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        context.getDatabasePath(DatabaseBackup.DB_NAME).parentFile?.mkdirs()
    }

    @After
    fun tearDown() {
        context.deleteDatabase(DatabaseBackup.DB_NAME)
        File(context.filesDir, "db-backups").deleteRecursively()
        context.getSharedPreferences(DatabaseBackup.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun copiesDatabaseWithWalAndShmWhenPresent() {
        val db = File(tmp.root, "accounting.db").apply { writeText("db-bytes") }
        File(tmp.root, "accounting.db-wal").writeText("wal-bytes")
        File(tmp.root, "accounting.db-shm").writeText("shm-bytes")

        val folder = DatabaseBackup.backupDatabaseFiles(db, File(tmp.root, "backups"), 10100)

        assertEquals("10100", folder.name)
        assertEquals("db-bytes", File(folder, "accounting.db").readText())
        assertEquals("wal-bytes", File(folder, "accounting.db-wal").readText())
        assertEquals("shm-bytes", File(folder, "accounting.db-shm").readText())
    }

    @Test
    fun copiesOnlyTheFilesThatExist() {
        val db = File(tmp.root, "accounting.db").apply { writeText("db-bytes") }

        val folder = DatabaseBackup.backupDatabaseFiles(db, File(tmp.root, "backups"), 1)

        assertEquals(listOf("accounting.db"), folder.list()!!.toList())
    }

    @Test
    fun pruneKeepsTheThreeHighestVersionFolders() {
        val root = File(tmp.root, "backups")
        listOf(10000L, 10100L, 10200L, 10300L).forEach { File(root, it.toString()).mkdirs() }
        File(root, "10400.partial").mkdirs()

        DatabaseBackup.pruneBackups(root, DatabaseBackup.KEEP)

        assertEquals(listOf("10100", "10200", "10300"), root.list()!!.filter { it.endsWith(".partial").not() }.sorted())
        assertTrue(File(root, "10400.partial").exists())
    }

    @Test
    fun startUpBacksUpAnExistingDatabaseWhenVersionCodeGrew() {
        val version = DatabaseBackup.installedVersionCode(context)
        val db = context.getDatabasePath(DatabaseBackup.DB_NAME).apply { writeText("synthetic-db") }
        val prefs = context.getSharedPreferences(DatabaseBackup.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(DatabaseBackup.KEY_LAST_VERSION_CODE, version - 1).commit()

        DatabaseBackup.backupBeforeUpdate(context)

        val backup = File(File(File(context.filesDir, "db-backups"), (version - 1).toString()), db.name)
        assertEquals("synthetic-db", backup.readText())
        assertEquals(version, prefs.getLong(DatabaseBackup.KEY_LAST_VERSION_CODE, -1))
    }

    @Test
    fun freshInstallOnlyStoresTheVersionCode() {
        val version = DatabaseBackup.installedVersionCode(context)

        DatabaseBackup.backupBeforeUpdate(context)

        assertFalse(File(context.filesDir, "db-backups").exists())
        val prefs = context.getSharedPreferences(DatabaseBackup.PREFS_NAME, Context.MODE_PRIVATE)
        assertEquals(version, prefs.getLong(DatabaseBackup.KEY_LAST_VERSION_CODE, -1))
    }
}
