package app.accounting.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Settings page on its own: the About section and the Investments switch. Synthetic version only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeUriHandler : UriHandler {
        var opened: String? = null
        override fun openUri(uri: String) {
            opened = uri
        }
    }

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun str(id: Int): String = context.getString(id)

    private fun strf(id: Int, arg: String): String = context.getString(id, arg)

    private val releasesUrl = "https://github.com/gregoriocordero/accounting-app-releases"

    /** Shows the page with a fake link handler; the Investments switch state is kept by the test itself. */
    private fun show(fake: FakeUriHandler, initialOn: Boolean = true): () -> Boolean {
        var state by mutableStateOf(initialOn)
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalUriHandler provides fake) {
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
                        investmentsTab = state,
                        onInvestmentsTab = { state = it },
                        onShowTour = {},
                    )
                }
            }
        }
        return { state }
    }

    @Test
    fun aboutShowsVersionAndReleasesLink() {
        show(FakeUriHandler())
        composeRule.onNodeWithText(str(R.string.settings_about)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.app_name)).performScrollTo().assertIsDisplayed()
        // The version is shown once, on the app name row; Check for updates does not repeat it.
        composeRule.onAllNodesWithText(strf(R.string.update_version, "9.8.7")).assertCountEquals(1)
        composeRule.onNodeWithText(str(R.string.update_check)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.settings_releases)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("github.com/gregoriocordero/accounting-app-releases").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.settings_data_local)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun releasesRowOpensReleasesUrl() {
        val fake = FakeUriHandler()
        show(fake)
        composeRule.onNode(hasText(str(R.string.settings_releases)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(releasesUrl, fake.opened)
    }

    @Test
    fun manualUrlPointsAtTheVersionedReleaseAsset() {
        assertEquals(
            "https://github.com/gregoriocordero/accounting-app-releases/releases/download/v2.0.0/how-to.pdf",
            manualUrl("2.0.0", "how-to.pdf"),
        )
    }

    @Test
    fun userManualRowOpensItsPdf() {
        val fake = FakeUriHandler()
        show(fake)
        composeRule.onNode(hasText(str(R.string.settings_manual)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("https://github.com/gregoriocordero/accounting-app-releases/releases/download/v9.8.7/how-to.pdf", fake.opened)
    }

    @Test
    fun investmentsSwitchTogglesTheWholeRow() {
        val on = show(FakeUriHandler(), initialOn = true)
        val row = composeRule.onNode(hasText(str(R.string.settings_investments_tab)) and isToggleable())
        row.performScrollTo().assertIsOn()
        composeRule.onNodeWithText(str(R.string.settings_investments_tab_supporting)).performClick()
        composeRule.waitForIdle()
        row.assertIsOff()
        assertFalse(on())
        row.performClick()
        composeRule.waitForIdle()
        row.assertIsOn()
    }
}
