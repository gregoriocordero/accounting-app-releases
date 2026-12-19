package app.accounting.move

import android.app.job.JobScheduler
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.AccountingApp
import app.accounting.backup.AutoBackup
import app.accounting.backup.AutoBackupFrequency
import app.accounting.backup.BackupZip
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder
import java.io.FileNotFoundException
import java.time.LocalDate

/** Synthetic data only. Robolectric's main thread is the test thread, so the wait for the main thread is switched off here. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class MoveProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app get() = context.applicationContext as AccountingApp
    private val provider: MoveProvider =
        Robolectric.buildContentProvider(MoveProvider::class.java).create(MoveProvider.AUTHORITY).get()
    private val backupUri = Uri.parse("content://${MoveProvider.AUTHORITY}/backup")
    private val otherUid = 10_777
    private val defaultWait = MoveProvider.awaitApplicationStart
    private val defaultCheck = MoveProvider.checkSignatures
    private val scheduler get() = context.getSystemService(JobScheduler::class.java)

    @Before
    fun setUp() {
        MoveProvider.awaitApplicationStart = {}
        // Robolectric answers match for every uid: the other uid gets a different key here.
        MoveProvider.checkSignatures = { _, uid, _ ->
            if (uid == otherUid) PackageManager.SIGNATURE_UNKNOWN_PACKAGE else PackageManager.SIGNATURE_MATCH
        }
        for (name in listOf("move", "auto_backup", "settings", "trends", "market_symbols")) {
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        scheduler.cancel(AutoBackup.JOB_ID)
        // The backup file names this app's version; the test app has none unless it is given one.
        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = context.packageName; versionName = "2.5.2" })
        ShadowBinder.setCallingUid(Process.myUid())
    }

    @After
    fun tearDown() {
        MoveProvider.awaitApplicationStart = defaultWait
        MoveProvider.checkSignatures = defaultCheck
        ShadowBinder.reset()
        scheduler.cancel(AutoBackup.JOB_ID)
    }

    private fun seed() = runBlocking {
        val repo = app.repository
        repo.addExpense(
            ExpenseEntity(
                id = 1, date = LocalDate.of(2031, 1, 5), amountCents = 1_250L, description = "Synthetic shop",
                categoryId = null, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL,
                sourceRef = null, kind = TxKind.EXPENSE,
            ),
        )
        repo.addExpense(
            ExpenseEntity(
                id = 2, date = LocalDate.of(2031, 1, 6), amountCents = 300L, description = "Practice row",
                categoryId = null, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.TUTORIAL,
                sourceRef = null, kind = TxKind.EXPENSE,
            ),
        )
    }

    @Test
    fun settingsKeepEachValueWithItsType() {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("budgets", false).putString("name", "synthetic").commit()
        context.getSharedPreferences("trends", Context.MODE_PRIVATE).edit().putBoolean("lines", true).commit()
        context.getSharedPreferences("market_symbols", Context.MODE_PRIVATE).edit().putString("SYNTH", "SYNTH.DE").commit()

        val bundle = provider.call("settings", null, null)!!

        assertEquals(setOf("settings", "trends", "market_symbols"), bundle.keySet())
        val settings = bundle.getBundle("settings")!!
        assertFalse(settings.getBoolean("budgets", true))
        assertEquals("synthetic", settings.getString("name"))
        assertTrue(bundle.getBundle("trends")!!.getBoolean("lines", false))
        assertEquals("SYNTH.DE", bundle.getBundle("market_symbols")!!.getString("SYNTH"))
    }

    @Test
    fun settingOfAnotherTypeIsSkippedAndTheRestStillMoves() {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("old_setting", 3).putBoolean("budgets", false).commit()
        context.getSharedPreferences("market_symbols", Context.MODE_PRIVATE).edit().putString("SYNTH", "SYNTH.DE").commit()

        val bundle = provider.call("settings", null, null)!!

        val settings = bundle.getBundle("settings")!!
        assertFalse(settings.containsKey("old_setting"))
        assertFalse(settings.getBoolean("budgets", true))
        assertEquals("SYNTH.DE", bundle.getBundle("market_symbols")!!.getString("SYNTH"))
    }

    @Test
    fun backupReadsBackWithoutPracticeRowsAndLeavesNoFile() {
        seed()

        val pfd = provider.openFile(backupUri, "r")
        val data = ParcelFileDescriptor.AutoCloseInputStream(pfd).use { BackupZip.read(it, AppDatabase.VERSION) }

        assertEquals(listOf("Synthetic shop" to 1_250L), data.expenses.map { it.description to it.amountCents })
        val left = context.cacheDir.listFiles { f -> f.name.startsWith("move-") }.orEmpty()
        assertTrue(left.isEmpty())
    }

    @Test
    fun doneSetsTheFlagAndSwitchesTheAutomaticBackupOff() {
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, Uri.parse("content://test.backup/accounting-backup.xlsx"))

        val result: Bundle? = provider.call("done", null, null)

        assertTrue(result!!.isEmpty)
        assertTrue(MoveState.isDone(context))
        assertEquals(AutoBackupFrequency.OFF, AutoBackup.frequency(context))
        assertNull(AutoBackup.uri(context))
        assertNull(scheduler.getPendingJob(AutoBackup.JOB_ID))
    }

    @Test
    fun wrongMethodPathOrModeIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { provider.call("nothing", null, null) }
        assertThrows(FileNotFoundException::class.java) { provider.openFile(Uri.parse("content://${MoveProvider.AUTHORITY}/other"), "r") }
        assertThrows(FileNotFoundException::class.java) { provider.openFile(backupUri, "w") }
        assertThrows(FileNotFoundException::class.java) { provider.openFile(backupUri, "rw") }
    }

    @Test
    fun callerWithAnotherSignatureIsRefusedOnEveryEntryPoint() {
        AutoBackup.enable(context, AutoBackupFrequency.WEEKLY, Uri.parse("content://test.backup/accounting-backup.xlsx"))
        ShadowBinder.setCallingUid(otherUid)

        assertThrows(SecurityException::class.java) { provider.call("settings", null, null) }
        assertThrows(SecurityException::class.java) { provider.call("done", null, null) }
        assertThrows(SecurityException::class.java) { provider.openFile(backupUri, "r") }
        assertThrows(SecurityException::class.java) { provider.query(backupUri, null, null, null, null) }
        assertThrows(SecurityException::class.java) { provider.insert(backupUri, null) }
        assertThrows(SecurityException::class.java) { provider.update(backupUri, null, null, null) }
        assertThrows(SecurityException::class.java) { provider.delete(backupUri, null, null) }
        assertThrows(SecurityException::class.java) { provider.getType(backupUri) }
        assertFalse(MoveState.isDone(context))
        assertEquals(AutoBackupFrequency.WEEKLY, AutoBackup.frequency(context))
    }

    @Test
    fun signatureCheckAcceptsOwnKeyAndRefusesOtherKeys() {
        val pm = context.packageManager
        assertTrue(MoveProvider.isSameSigner(pm, Process.myUid(), Process.myUid()))
        assertFalse(MoveProvider.isSameSigner(pm, otherUid, Process.myUid()))
    }

    @Test
    fun otherEntryPointsReturnEmptyResultsForTheSameSigner() {
        assertNull(provider.query(backupUri, null, null, null, null))
        assertNull(provider.insert(backupUri, null))
        assertEquals(0, provider.update(backupUri, null, null, null))
        assertEquals(0, provider.delete(backupUri, null, null))
        assertNull(provider.getType(backupUri))
    }
}
