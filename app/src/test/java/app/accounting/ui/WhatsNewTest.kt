package app.accounting.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.move.FakeOldApp
import app.accounting.update.Outcome
import app.accounting.update.Release
import app.accounting.update.UpdateChecker
import app.accounting.update.WhatsNew
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The What's new dialog at start, on Robolectric. The installed version is 3.0.1 (code 30001); the store texts come from the APK
 * assets, so the tests read them back from there. Synthetic data only; no network.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class WhatsNewTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private val checker: suspend (Context) -> Outcome = { Outcome.UpToDate }
    private val day = 24L * 60 * 60 * 1000
    private val updates get() = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
        Tutorial.autoStartEnabled = false
        UpdateChecker.autoCheckEnabled = true
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        updates.edit().clear().commit()
        setInstallTimes(first = 1_000L, last = 1_000L)
    }

    @After
    fun tearDown() {
        Tutorial.autoStartEnabled = false
        UpdateChecker.autoCheckEnabled = false
        FakeOldApp.tearDown()
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    /** A new installation has equal first-install and last-update times; an update has a later last-update time. Also this app's code 30001 (FakeOldApp.install writes a stand-in). */
    private fun setInstallTimes(first: Long, last: Long) {
        val info = shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName)
        info.firstInstallTime = first
        info.lastUpdateTime = last
        info.longVersionCode = 30001L
        info.versionName = "3.0.1" // the dialog title; the build is already newer
    }

    private fun storeSeen(code: Long) {
        updates.edit().putLong(WhatsNew.KEY_SEEN, code).commit()
    }

    private fun seen(): Long = updates.getLong(WhatsNew.KEY_SEEN, -1L)

    private fun launch() {
        composeRule.activity.setContent { AppTheme { AppShell(repo, checkUpdates = checker) } }
        composeRule.waitForIdle()
    }

    private fun settle() {
        Thread.sleep(1_000)
        composeRule.waitForIdle()
    }

    private fun shown(text: String): Boolean = composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun storeText(folder: String, code: Long): String =
        context.assets.open("changelogs/$folder/$code.txt").bufferedReader().use { it.readText().trim() }

    private fun awaitTitle(text: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 10_000)
    }

    @Test
    fun theAssetsHoldTheInstalledVersionTextInBothLanguages() {
        assertTrue(storeText("en-US", 30001).contains("Your data is kept."))
        assertTrue(storeText("it-IT", 30001).contains("I tuoi dati restano."))
        assertTrue(storeText("en-US", 30000).startsWith("This version has a new app ID"))
    }

    @Test
    fun anUpdateShowsTheNotesOnceAndOkStoresTheVersion() {
        setInstallTimes(first = 1_000L, last = 2_000L)
        storeSeen(30000)
        launch()
        awaitTitle("What's new in version 3.0.1")
        composeRule.onNodeWithText("Your data is kept.", substring = true).assertIsDisplayed()
        assertFalse(shown("3.0.0"))
        composeRule.onNodeWithText(str(R.string.whats_new_ok)).performClick()
        composeRule.waitForIdle()
        assertEquals(30001L, seen())
        assertFalse(shown("What's new in version 3.0.1"))

        launch()
        settle()
        assertFalse(shown("What's new in version 3.0.1"))
    }

    @Test
    fun skippedVersionsShowEveryNoteNewestFirst() {
        setInstallTimes(first = 1_000L, last = 2_000L)
        storeSeen(20502)
        launch()
        awaitTitle("What's new in version 3.0.1")
        composeRule.onNodeWithText("3.0.1").assertIsDisplayed()
        composeRule.onNodeWithText("3.0.0").assertIsDisplayed()
        composeRule.onNodeWithText("This version has a new app ID", substring = true).assertIsDisplayed()
    }

    @Test
    fun aNewInstallationShowsNothingAndStoresTheVersion() {
        launch()
        settle()
        assertFalse(shown("What's new in version 3.0.1"))
        assertEquals(30001L, seen())
    }

    @Test
    fun anUpdateFromAVersionWithoutTheFeatureShowsOnlyTheInstalledNotes() {
        setInstallTimes(first = 1_000L, last = 2_000L)
        launch()
        awaitTitle("What's new in version 3.0.1")
        composeRule.onNodeWithText("Your data is kept.", substring = true).assertIsDisplayed()
        assertFalse(shown("3.0.0"))
    }

    @Test
    fun theTourShowsNothingAndStoresTheVersion() {
        Tutorial.autoStartEnabled = true
        setInstallTimes(first = 1_000L, last = 2_000L)
        storeSeen(30000)
        launch()
        awaitTitle(str(R.string.tutorial_start))
        assertFalse(shown("What's new in version 3.0.1"))
        assertEquals(30001L, seen())
    }

    @Test
    fun theMoveOfferShowsNothingAndStoresTheVersion() {
        FakeOldApp.setUp()
        FakeOldApp.install(context, 20502)
        Tutorial.autoStartEnabled = true
        setInstallTimes(first = 1_000L, last = 2_000L)
        storeSeen(30000)
        launch()
        awaitTitle(str(R.string.move_offer_title))
        assertFalse(shown("What's new in version 3.0.1"))
        assertEquals(30001L, seen())
    }

    @Test
    fun theReminderWaitsForTheNextStart() {
        setInstallTimes(first = 1_000L, last = 2_000L)
        storeSeen(30000)
        updates.edit().putLong(UpdateChecker.KEY_LAST_REMINDER, System.currentTimeMillis() - 8 * day).commit()
        launch()
        awaitTitle("What's new in version 3.0.1")
        assertFalse(shown(str(R.string.update_reminder_title)))
        composeRule.onNodeWithText(str(R.string.whats_new_ok)).performClick()
        composeRule.waitForIdle()
        // Not recorded at this start, so the next start still finds it due.
        assertTrue(UpdateChecker.remindDue(context, autoOn = false))
    }

    @Test
    fun theUpdateOfferWaitsUntilTheNotesAreClosed() {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("update_check", true).commit()
        setInstallTimes(first = 1_000L, last = 2_000L)
        storeSeen(30000)
        val offer = Release(tag = "v9.0.0", notes = "", link = "https://github.com/gregoriocordero/accounting-app-releases/releases/tag/v9.0.0")
        composeRule.activity.setContent { AppTheme { AppShell(repo, checkUpdates = { Outcome.Newer(offer) }) } }
        awaitTitle("What's new in version 3.0.1")
        assertFalse(shown(str(R.string.update_title)))
        composeRule.onNodeWithText(str(R.string.whats_new_ok)).performClick()
        awaitTitle(str(R.string.update_title))
    }

    @Test
    @Config(sdk = [36], qualifiers = "it")
    fun italianPhoneGetsTheItalianNotes() {
        setInstallTimes(first = 1_000L, last = 2_000L)
        storeSeen(30000)
        launch()
        awaitTitle("Novità della versione 3.0.1")
        composeRule.onNodeWithText("I tuoi dati restano.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.whats_new_ok)).performClick()
        composeRule.waitForIdle()
        assertEquals(30001L, seen())
    }
}
