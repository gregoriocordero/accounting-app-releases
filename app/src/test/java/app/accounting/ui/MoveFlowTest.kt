package app.accounting.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.backup.BackupData
import app.accounting.backup.BackupXlsx
import app.accounting.backup.BackupZip
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.move.FakeOldApp
import app.accounting.move.OldAppState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/** The move from the previous app, on Robolectric: the flow, its failures and its entry points. Synthetic data only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class MoveFlowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val oldDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val oldRepo = AccountingRepository(oldDb)
    private val day = LocalDate.of(2031, 4, 1)

    @Before
    fun setUp() {
        FakeOldApp.setUp()
        Tutorial.autoStartEnabled = true
        listOf("settings", "tutorial", "auto_backup").forEach {
            context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        runBlocking { seed(oldRepo, oldDb) }
        FakeOldApp.settings = oldSettings()
        FakeOldApp.backup = oldBackup()
    }

    @After
    fun tearDown() {
        // The screen leaves composition before the databases close.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
        oldDb.close()
        AppLockState.reset()
        FakeOldApp.tearDown()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun shown(id: Int): Boolean = composeRule.onAllNodesWithText(str(id)).fetchSemanticsNodes().isNotEmpty()

    private fun press(id: Int) {
        composeRule.onNodeWithText(str(id)).performClick()
        composeRule.waitForIdle()
    }

    private fun awaitText(id: Int) {
        composeRule.waitUntil(10_000) { shown(id) }
        composeRule.waitForIdle()
    }

    /** The confirm dialog is the only one with a Cancel button. */
    private fun awaitConfirm() = awaitText(R.string.import_cancel)

    private suspend fun seed(repository: AccountingRepository, database: AppDatabase) {
        repository.ensureDefaultCategories()
        val category = database.categoryDao().getAll().first { it.kind == CategoryKind.EXPENSE }
        repository.addExpense(
            ExpenseEntity(
                date = day, amountCents = 4_200, description = "Synthetic shop", categoryId = category.id,
                store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
            ),
        )
    }

    private fun oldBackup(): ByteArray = ByteArrayOutputStream().also {
        runBlocking { BackupZip.write(it, oldRepo, APP_VERSION, CREATED) }
    }.toByteArray()

    private fun oldSettings(appLock: Boolean = false) = Bundle().apply {
        putBundle("settings", Bundle().apply {
            putBoolean("app_lock", appLock)
            putBoolean("budgets", false)
            putString("theme", "dark")
        })
        putBundle("auto_backup", Bundle().apply { putString("uri", "content://synthetic/never") })
    }

    private fun setFlow(state: OldAppState = OldAppState.READY, restore: (suspend (AccountingRepository, BackupData) -> Boolean)? = null) {
        composeRule.setContent {
            AppTheme { MoveFlow(state, repo, onClose = {}, restore = restore ?: { r, d -> restoreAndCompare(r, d) }) }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun wholeFlowMovesTheDataAndTellsThePreviousAppItIsDone() {
        FakeOldApp.install(context, 20502)
        setFlow()
        awaitText(R.string.move_offer_title)
        press(R.string.move_move)
        awaitConfirm()
        press(R.string.move_move)
        awaitText(R.string.move_done_title)

        assertEquals(runBlocking { oldRepo.exportBackup(APP_VERSION, CREATED) }, runBlocking { repo.exportBackup(APP_VERSION, CREATED) })
        assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("budgets", true))
        assertEquals("dark", context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("theme", null))
        assertTrue(Tutorial.isDone(context))
        assertEquals(listOf("settings", "done"), FakeOldApp.calls.filter { it == "settings" || it == "done" })
    }

    @Test
    fun existingDataShowsTheReplaceWarningAndCancelKeepsIt() {
        FakeOldApp.install(context, 20502)
        runBlocking { seed(repo, db) }
        val before = runBlocking { repo.exportBackup(APP_VERSION, CREATED) }
        setFlow()
        awaitText(R.string.move_offer_title)
        press(R.string.move_move)
        awaitConfirm()

        assertTrue(shown(R.string.backup_confirm_title))
        press(R.string.import_cancel)
        awaitText(R.string.move_offer_title)
        assertEquals(before, runBlocking { repo.exportBackup(APP_VERSION, CREATED) })
        assertFalse(FakeOldApp.calls.contains("done"))
    }

    @Test
    fun aProviderFailureChangesNothingAndSendsNoDone() {
        FakeOldApp.install(context, 20502)
        FakeOldApp.settings = null // the provider gives nothing
        runBlocking { seed(repo, db) }
        val before = runBlocking { repo.exportBackup(APP_VERSION, CREATED) }
        setFlow()
        awaitText(R.string.move_offer_title)
        press(R.string.move_move)
        awaitText(R.string.move_failed_title)

        assertEquals(before, runBlocking { repo.exportBackup(APP_VERSION, CREATED) })
        assertTrue(context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("budgets", true))
        assertFalse(FakeOldApp.calls.contains("done"))
    }

    @Test
    fun aDamagedZipFailsAndSendsNoDone() {
        FakeOldApp.install(context, 20502)
        FakeOldApp.backup = "not a zip file".toByteArray()
        setFlow()
        awaitText(R.string.move_offer_title)
        press(R.string.move_move)
        awaitText(R.string.move_failed_title)

        assertFalse(FakeOldApp.calls.contains("done"))
        assertTrue(context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("budgets", true))
    }

    @Test
    fun aBackupFromANewerDatabaseFailsWithTheNewerMessage() {
        FakeOldApp.install(context, 20502)
        val newer = runBlocking { oldRepo.exportBackup(APP_VERSION, CREATED) }.copy(databaseVersion = AppDatabase.VERSION + 1)
        FakeOldApp.backup = ByteArrayOutputStream().also { BackupXlsx.write(it, newer) }.toByteArray()
        setFlow()
        awaitText(R.string.move_offer_title)
        press(R.string.move_move)
        awaitText(R.string.move_failed_title)

        assertTrue(shown(R.string.backup_error_newer))
        assertFalse(FakeOldApp.calls.contains("done"))
    }

    @Test
    fun anUnequalCopyPutsTheOldDataBackAndSendsNoDone() {
        FakeOldApp.install(context, 20502)
        runBlocking { seed(repo, db) }
        val before = runBlocking { repo.exportBackup(APP_VERSION, CREATED) }
        // The database gives the categories back in id order, so a reversed list is not equal after the restore.
        setFlow(restore = { r, d -> restoreAndCompare(r, d.copy(categories = d.categories.reversed())) })
        awaitText(R.string.move_offer_title)
        press(R.string.move_move)
        awaitConfirm()
        press(R.string.move_move)
        awaitText(R.string.move_failed_title)

        assertEquals(before, runBlocking { repo.exportBackup(APP_VERSION, CREATED) })
        assertTrue(context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("budgets", true))
        assertFalse(FakeOldApp.calls.contains("done"))
    }

    @Test
    fun theDatabaseVersionOfThePreviousAppDoesNotMatterForTheComparison() = runBlocking {
        val data = oldRepo.exportBackup(APP_VERSION, CREATED)
        assertTrue(restoreAndCompare(repo, data.copy(databaseVersion = data.databaseVersion - 1)))
        assertEquals(data, repo.exportBackup(APP_VERSION, CREATED))
    }

    @Test
    fun aLockOfThePreviousAppIsNotBypassed() {
        FakeOldApp.install(context, 20502)
        FakeOldApp.settings = oldSettings(appLock = true)
        // The phone can unlock, but this activity is no FragmentActivity: the prompt cannot run, so the move stops.
        setFlow()
        awaitText(R.string.move_offer_title)
        press(R.string.move_move)
        awaitText(R.string.move_failed_title)

        assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("app_lock", false))
        assertTrue(context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("budgets", true))
        assertFalse(FakeOldApp.calls.contains("done"))
    }

    @Test
    fun tooOldShowsTheUpdateFirstDialog() {
        FakeOldApp.install(context, 20501)
        setFlow(state = OldAppState.TOO_OLD)
        awaitText(R.string.move_old_title)
        assertTrue(shown(R.string.move_open_old))
    }

    @Test
    fun notNowStartsTheWelcomeTour() {
        FakeOldApp.install(context, 20502)
        composeRule.setContent { AppTheme { AppShell(repo) } }
        awaitText(R.string.move_offer_title)
        press(R.string.move_not_now)
        awaitText(R.string.tutorial_welcome_title)

        assertFalse(Tutorial.isDone(context))
        assertFalse(runBlocking { repo.hasLedgerRows() })
    }

    @Test
    fun backFromTheUpdateOffersTheMoveWhenThePreviousAppIsNowCurrent() {
        FakeOldApp.install(context, 20501)
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}) } }
        composeRule.waitForIdle()
        press(R.string.move_row)
        awaitText(R.string.move_old_title)

        // The user installs 2.5.2 in the previous app, then comes back: the activity pauses and resumes.
        FakeOldApp.install(context, 20502)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        awaitText(R.string.move_offer_title)
        assertFalse(shown(R.string.move_old_title))

        // Opening the row again reads the version again, so the offer is shown from the start too.
        press(R.string.move_not_now)
        composeRule.waitForIdle()
        press(R.string.move_row)
        awaitText(R.string.move_offer_title)
    }

    @Test
    fun exportAndRestoreHasTheMoveRowOnlyWithThePreviousApp() {
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}) } }
        composeRule.waitForIdle()
        assertFalse(shown(R.string.move_row))
    }

    @Test
    fun exportAndRestoreOpensTheMoveWhenThePreviousAppIsThere() {
        FakeOldApp.install(context, 20502)
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}) } }
        composeRule.onNodeWithText(str(R.string.move_row)).performScrollTo().assertIsDisplayed()
        press(R.string.move_row)
        awaitText(R.string.move_offer_title)
    }

    private companion object {
        const val APP_VERSION = "2.5.2"
        const val CREATED = "2031-04-02T09:00:00"
    }
}
