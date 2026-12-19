package app.accounting.ui

import android.content.Context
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
import app.accounting.update.Outcome
import app.accounting.update.UpdateChecker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The update check at start (switch off by default) and the weekly reminder, with a fake checker that counts calls.
 * Synthetic data only; no network.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalTestApi::class)
class UpdateReminderTest {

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

    /** Sets the last reminder (and optionally the last check) to [daysAgo] days before now. */
    private fun setDatesDaysAgo(daysAgo: Long, key: String = UpdateChecker.KEY_LAST_REMINDER) {
        context.getSharedPreferences("updates", Context.MODE_PRIVATE).edit()
            .putLong(key, System.currentTimeMillis() - daysAgo * day).commit()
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
    fun firstStartShowsNoReminderAndRecordsTheDate() {
        launch()
        settle()
        assertAbsent(str(R.string.update_reminder_title))
        val recorded = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
            .getLong(UpdateChecker.KEY_LAST_REMINDER, 0L)
        assertTrue(recorded > 0L)
        assertEquals(0, checks)
    }

    @Test
    fun oldReminderShowsDialogAndCheckNowRunsTheCheckOnce() {
        setDatesDaysAgo(8)
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.update_reminder_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.update_reminder_text)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.update_reminder_check)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { checks == 1 }
        composeRule.waitForIdle()
        assertEquals(1, checks)
        assertAbsent(str(R.string.update_reminder_title))
    }

    @Test
    fun laterRecordsTheDateAndTheDialogDoesNotComeBackOnTheNextStart() {
        setDatesDaysAgo(8)
        launch()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.update_reminder_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.update_later)).performClick()
        composeRule.waitForIdle()
        assertAbsent(str(R.string.update_reminder_title))
        assertEquals(0, checks)
        val recorded = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
            .getLong(UpdateChecker.KEY_LAST_REMINDER, 0L)
        assertTrue(System.currentTimeMillis() - recorded < day)

        launch()
        settle()
        assertAbsent(str(R.string.update_reminder_title))
        assertEquals(0, checks)
    }

    @Test
    fun aRecentCheckPreventsTheReminderEvenWithAnOldReminderDate() {
        setDatesDaysAgo(30, UpdateChecker.KEY_LAST_REMINDER)
        // A check a day ago (manual or automatic): the later of check and reminder is recent, so no reminder.
        setDatesDaysAgo(1, UpdateChecker.KEY_LAST_CHECK)
        launch()
        settle()
        assertAbsent(str(R.string.update_reminder_title))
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
