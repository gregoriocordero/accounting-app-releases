package app.accounting.ui

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.update.UpdateChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The status bar icon color follows the theme: dark icons on the light theme, light icons on the dark theme. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class SystemBarsTest {

    companion object {
        // Runs before the activity starts: no update check, and the first-run tour stays out of the way.
        init {
            UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

    private fun appearanceLight(): Boolean {
        val activity = composeRule.activity
        return WindowCompat.getInsetsController(activity.window, activity.window.decorView).isAppearanceLightStatusBars
    }

    @Test
    fun lightThemeUsesDarkStatusBarIcons() {
        assertTrue(appearanceLight())
    }

    @Test
    @Config(sdk = [36], qualifiers = "night")
    fun darkThemeUsesLightStatusBarIcons() {
        assertFalse(appearanceLight())
    }
}
