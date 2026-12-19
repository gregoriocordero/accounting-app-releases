package app.accounting.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import android.net.Uri
import app.accounting.backup.BackupZip
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.backup.AutoBackup
import app.accounting.backup.AutoBackupFrequency
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The Export and restore page and its row in Settings, on Robolectric. Synthetic data only (an empty database). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class BackupScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    @Before
    fun clearAutoBackup() {
        context.getSharedPreferences("auto_backup", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        // The screen leaves composition before the database closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
        clearAutoBackup()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    /** Turns automatic backup on with a file, written straight to the preferences (no system picker). */
    private fun enableAutoBackupForTest() {
        context.getSharedPreferences("auto_backup", android.content.Context.MODE_PRIVATE).edit()
            .putString("frequency", AutoBackupFrequency.WEEKLY.name)
            .putString("uri", "content://test.backup/accounting-backup.xlsx")
            .commit()
    }

    @Test
    fun automaticBackupShowsOffSelectedByDefault() {
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}) } }
        composeRule.onNodeWithText(str(R.string.backup_auto_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_auto_off)).performScrollTo().assertIsSelected()
        assertTrue(composeRule.onAllNodesWithText(str(R.string.backup_auto_change)).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText(str(R.string.backup_auto_now)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun automaticBackupOnShowsChangeFileAndNoBackupYet() {
        enableAutoBackupForTest()
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}) } }
        composeRule.onNodeWithText(str(R.string.backup_auto_change)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_auto_now)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_auto_none)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun backupNowWritesTheFileAndShowsTheMessageAndANewTime() {
        enableAutoBackupForTest()
        val file = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(Uri.parse("content://test.backup/accounting-backup.xlsx"), file)
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}) } }

        composeRule.onNodeWithText(str(R.string.backup_auto_now)).performScrollTo().performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.backup_auto_saved)), timeoutMillis = 10_000)

        BackupZip.read(ByteArrayInputStream(file.toByteArray()), AppDatabase.VERSION)
        composeRule.onNodeWithText(str(R.string.backup_auto_saved)).performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText(str(R.string.backup_auto_none)).fetchSemanticsNodes().isEmpty())
        // The time is in the line too, so a second backup on the same day is visible.
        val prefix = composeRule.activity.getString(R.string.backup_auto_last, "XX").substringBefore("XX")
        val shown = composeRule.onNode(hasText(prefix, substring = true)).fetchSemanticsNode()
            .config[SemanticsProperties.Text].single().text
        assertTrue(Regex("\\d{1,2}:\\d{2}").containsMatchIn(shown))
    }

    @Test
    fun backupNowWithAFailingFileShowsTheRedLineAndNoSuccess() {
        enableAutoBackupForTest() // no output stream is registered for the file, so the write fails
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}) } }

        composeRule.onNodeWithText(str(R.string.backup_auto_now)).performScrollTo().performClick()
        val failedPrefix = composeRule.activity.getString(R.string.backup_auto_failed, "XX").substringBefore("XX")
        composeRule.waitUntilAtLeastOneExists(hasText(failedPrefix, substring = true), timeoutMillis = 10_000)

        composeRule.onNode(hasText(failedPrefix, substring = true)).performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText(str(R.string.backup_auto_saved)).fetchSemanticsNodes().isEmpty())
    }

    private fun driveGuideOpensShowsTheStepsAndCloses() {
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}) } }
        composeRule.onNodeWithText(str(R.string.backup_drive_row)).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText(str(R.string.backup_drive_title)).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithText(str(R.string.backup_drive_step_1)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_drive_step_2)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_drive_step_3)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_drive_step_4)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_drive_note)).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.tour_close)).performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText(str(R.string.backup_drive_step_1)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun driveGuideOpensShowsTheStepsAndClosesInEnglish() = driveGuideOpensShowsTheStepsAndCloses()

    @Test
    @Config(qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
    fun driveGuideOpensShowsTheStepsAndClosesInItalian() = driveGuideOpensShowsTheStepsAndCloses()

    @Test
    fun choosingOffRemovesTheFileSectionAndTurnsItOff() {
        enableAutoBackupForTest()
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}) } }
        composeRule.onNodeWithText(str(R.string.backup_auto_off)).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText(str(R.string.backup_auto_change)).fetchSemanticsNodes().isEmpty())
        assertEquals(AutoBackupFrequency.OFF, AutoBackup.frequency(context))
    }

    @Test
    fun settingsRowOpensTheBackupPage() {
        var opened = false
        composeRule.setContent {
            AppTheme {
                SettingsScreen(
                    currentVersion = "9.8.7",
                    onBack = {},
                    onAccounts = {},
                    onCategories = {},
                    onOpeningBalances = {},
                    onImport = {},
                    onImportCashew = {},
                    onBackup = { opened = true },
                    onCheckUpdates = {},
                    investmentsTab = true,
                    onInvestmentsTab = {},
                    onShowTour = {},
                )
            }
        }
        composeRule.onNodeWithText(str(R.string.backup_title)).performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(opened)
    }

    @Test
    fun backupPageShowsExportAndRestoreAndBackGoesBack() {
        var back = false
        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = { back = true }) } }
        composeRule.onNodeWithText(str(R.string.backup_export_text)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_export)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_restore_text)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.backup_restore)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
        assertTrue(back)
    }

    @Test
    fun restoreConfirmShowsCountsAndReplacesTheData() {
        fun row(id: Long, description: String) = ExpenseEntity(
            id = id, date = LocalDate.of(2031, 1, 5), amountCents = 1_000L, description = description,
            categoryId = null, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL,
            sourceRef = null, kind = TxKind.TRANSFER,
        )
        runBlocking { repo.addExpense(row(1, "Synthetic before")) }
        val backup = runBlocking { repo.exportBackup("1.2.3", "2031-02-03T04:05:06") }
            .copy(expenses = listOf(row(7, "Synthetic from backup")))

        composeRule.setContent { AppTheme { BackupScreen(repo, appVersion = "9.8.7", onBack = {}, initialPending = backup) } }
        composeRule.onNodeWithText(str(R.string.backup_confirm_title)).assertIsDisplayed()
        val text = composeRule.activity.getString(R.string.backup_confirm_text, "2031-02-03", "1.2.3", 1, 0, 0, 0)
        composeRule.onNodeWithText(text).assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.backup_confirm_restore)).performClick()
        composeRule.waitUntil(5_000) { runBlocking { repo.getExpense(7) } != null }
        assertNull(runBlocking { repo.getExpense(1) })
        assertEquals("Synthetic from backup", runBlocking { repo.getExpense(7) }?.description)
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.backup_restored, 1)).performScrollTo().assertIsDisplayed()
    }
}
