package app.accounting.ui

import android.content.Context
import android.content.pm.PackageInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.move.MoveNotice
import app.accounting.move.MoveState
import app.accounting.update.Outcome
import app.accounting.update.UpdateChecker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The update check at start (switch off by default) and the move notice at start, with a fake checker that counts calls.
 * Synthetic data only; no network.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalTestApi::class)
class UpdateStartTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private var checks = 0
    private val checker: suspend (Context) -> Outcome = {
        checks++
        Outcome.UpToDate
    }
    private val day = 24L * 60 * 60 * 1000

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
        Tutorial.autoStartEnabled = false
        // The real checker never runs here: the test passes its fake to AppShell.
        UpdateChecker.autoCheckEnabled = true
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("updates", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("move", Context.MODE_PRIVATE).edit().clear().commit()
        // Answered just now, so no notice shows unless a test asks for one.
        MoveState.recordAnswer(context)
    }

    @After
    fun tearDown() {
        Tutorial.autoStartEnabled = false
        UpdateChecker.autoCheckEnabled = false
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    /** Starts (or restarts) the app with the fake checker on the test database. */
    private fun launch() {
        composeRule.activity.setContent { AppTheme { AppShell(repo, checkUpdates = checker) } }
        composeRule.waitForIdle()
    }

    private fun settle() {
        Thread.sleep(1_000)
        composeRule.waitForIdle()
    }

    private fun assertAbsent(text: String) {
        assertTrue("$text is shown", composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty())
    }

    /** Makes the new app appear installed (the test has no real package). */
    private fun installNewApp() {
        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = MoveState.NEW_APP })
    }

    @Test
    fun switchOffMakesNoCheckAtStart() {
        launch()
        settle()
        assertEquals(0, checks)
    }

    @Test
    fun switchOnChecksAtStart() {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("update_check", true).commit()
        launch()
        composeRule.waitUntil(timeoutMillis = 10_000) { checks == 1 }
        assertEquals(1, checks)
    }

    @Test
    fun firstStartWithoutTheNewAppShowsTheNoticeAndDownloadChecksOnce() {
        context.getSharedPreferences("move", Context.MODE_PRIVATE).edit().clear().commit()
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.move_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.move_not_installed_text)).assertIsDisplayed()
        assertEquals(0, checks)
        composeRule.onNodeWithText(str(R.string.update_download)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { checks == 1 }
        composeRule.waitForIdle()
        assertAbsent(str(R.string.move_title))
    }

    @Test
    fun laterClosesTheNotice() {
        context.getSharedPreferences("move", Context.MODE_PRIVATE).edit().clear().commit()
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.move_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.update_later)).performClick()
        composeRule.waitForIdle()
        assertAbsent(str(R.string.move_title))
    }

    @Test
    fun aNoticeAnsweredLessThanAWeekAgoDoesNotShow() {
        MoveState.recordAnswer(context, System.currentTimeMillis() - 6 * day)
        launch()
        settle()
        assertAbsent(str(R.string.move_title))
    }

    @Test
    fun aNoticeAnsweredAWeekAgoShowsAgain() {
        MoveState.recordAnswer(context, System.currentTimeMillis() - 8 * day)
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.move_title)), timeoutMillis = 10_000)
        assertEquals(0, checks)
    }

    @Test
    fun aCheckDoesNotHideTheNotice() {
        context.getSharedPreferences("move", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("updates", Context.MODE_PRIVATE).edit()
            .putLong(UpdateChecker.KEY_LAST_CHECK, System.currentTimeMillis() - day).commit()
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.move_title)), timeoutMillis = 10_000)
    }

    @Test
    fun installedNewAppShowsItsNotice() {
        installNewApp()
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.move_installed_text)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.move_open_new_app)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.update_later)).performClick()
        composeRule.waitForIdle()
        assertAbsent(str(R.string.move_installed_text))
        assertEquals(0, checks)
    }

    @Test
    fun doneShowsTheDoneNotice() {
        installNewApp()
        MoveState.markDone(context)
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.move_done_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.move_done_text)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.update_later)).performClick()
        composeRule.waitForIdle()
        assertAbsent(str(R.string.move_done_title))
    }

    @Test
    fun doneWithoutTheNewAppFallsBackToTheInstallNotice() {
        MoveState.markDone(context)
        MoveState.recordAnswer(context, System.currentTimeMillis() - 8 * day)
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.move_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.move_not_installed_text)).assertIsDisplayed()
    }

    @Test
    fun tourStartShowsNoNoticeAndTheNextStartShowsIt() {
        context.getSharedPreferences("move", Context.MODE_PRIVATE).edit().clear().commit()
        Tutorial.autoStartEnabled = true
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tutorial_start)), timeoutMillis = 10_000)
        assertAbsent(str(R.string.move_title))
        // Nothing was recorded, so the next start (not the tour's) gets the notice.
        assertEquals(MoveNotice.NOT_INSTALLED, MoveState.noticeAtStart(context))
    }

    @Test
    fun settingsSwitchTogglesTheAutomaticCheck() {
        launch()
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.update_auto_title)), timeoutMillis = 10_000)
        val row = composeRule.onNode(hasText(str(R.string.update_auto_title)) and isToggleable())
        row.performScrollTo().assertIsOff()
        row.performClick()
        composeRule.waitForIdle()
        row.assertIsOn()
        assertTrue(AutoUpdateCheckSetting.isOn(context))
    }

    @Test
    fun optionsDialogOnFirstStartListsTheSwitch() {
        Tutorial.autoStartEnabled = true
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tutorial_start)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.tutorial_start)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.tutorial_options_text)), timeoutMillis = 10_000)
        val row = composeRule.onNode(hasText(str(R.string.update_auto_title)) and isToggleable())
        row.assertIsDisplayed().assertIsOff()
        assertEquals(1, composeRule.onAllNodesWithText(str(R.string.update_auto_title)).fetchSemanticsNodes().size)
    }
}
