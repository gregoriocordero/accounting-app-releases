package app.accounting.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.update.UpdateChecker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
import org.robolectric.shadows.ShadowToast

/** The app lock on the screens: the lock screen, unlocking, the switch in Settings. Synthetic data only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class AppLockScreenTest {

    companion object {
        // Runs before the activity starts: no update check, and the first-run tour stays out of the way.
        init {
            UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    @Before
    fun setUp() {
        AppLockState.reset()
        AppLockSetting.set(context, false)
    }

    @After
    fun tearDown() {
        // Dispose the app first, so no collector reads the database while it closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
        AppLockState.reset()
        AppLockSetting.set(context, false)
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun showApp() {
        composeRule.setContent { AppTheme { AppShell(repo) } }
    }

    private fun waitForHome() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun exists(text: String) = composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun lockedAppShowsOnlyTheUnlockButton() {
        AppLockSetting.set(context, true)
        showApp()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.app_lock_unlock)), timeoutMillis = 10_000)
        assertTrue(exists(str(R.string.app_lock_unlock)))
        assertFalse(exists(str(R.string.tab_home)))
    }

    @Test
    fun unlockingShowsTheAppAgain() {
        AppLockSetting.set(context, true)
        showApp()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.app_lock_unlock)), timeoutMillis = 10_000)
        AppLockState.unlock()
        composeRule.waitForIdle()
        waitForHome()
        assertTrue(exists(str(R.string.tab_home)))
        assertFalse(exists(str(R.string.app_lock_unlock)))
    }

    @Test
    fun appWithLockOffShowsHomeWithoutUnlock() {
        showApp()
        waitForHome()
        assertTrue(exists(str(R.string.tab_home)))
        assertFalse(exists(str(R.string.app_lock_unlock)))
    }

    @Test
    fun settingsSwitchReportsTheNewValue() {
        var received: Boolean? = null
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
                    onBackup = {},
                    onCheckUpdates = {},
                    investmentsTab = true,
                    onInvestmentsTab = {},
                    appLock = false,
                    onAppLock = { received = it },
                    onShowTour = {},
                )
            }
        }
        composeRule.onNode(hasText(str(R.string.settings_app_lock)) and isToggleable()).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(true, received)
    }

    @Test
    fun turningOnWithoutAScreenLockShowsAToastAndStaysOff() {
        // Robolectric reports a usable screen lock by default; the shadow makes the phone report none.
        Shadow.extract<ShadowBiometricManager>(context.getSystemService(Context.BIOMETRIC_SERVICE)).setCanAuthenticate(false)
        assertFalse("the shadow must report no screen lock", canUseAppLock(context))
        showApp()
        waitForHome()
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_app_lock)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.settings_app_lock)) and isToggleable()).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(str(R.string.app_lock_no_screen_lock), ShadowToast.getTextOfLatestToast())
        assertFalse(AppLockSetting.isOn(context))
    }
}
