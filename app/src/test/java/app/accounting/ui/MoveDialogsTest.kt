package app.accounting.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.move.MoveNotice
import app.accounting.update.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The three move notice dialogs and the update dialog's data note for 3.0.0. No network, synthetic release. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalTestApi::class)
class MoveDialogsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun str(id: Int): String = ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)

    private fun assertAbsent(text: String) {
        assertTrue("$text is shown", composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun notInstalledOffersDownloadAndLater() {
        var downloads = 0
        var laters = 0
        composeRule.setContent {
            AppTheme { MoveNoticeDialog(MoveNotice.NOT_INSTALLED, onDownload = { downloads++ }, onOpenNewApp = {}, onLater = { laters++ }) }
        }
        composeRule.onNodeWithText(str(R.string.move_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.move_not_installed_text)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.update_download)).performClick()
        composeRule.onNodeWithText(str(R.string.update_later)).performClick()
        assertEquals(1, downloads)
        assertEquals(1, laters)
    }

    @Test
    fun installedOffersOpenTheNewAppAndLater() {
        var opens = 0
        composeRule.setContent {
            AppTheme { MoveNoticeDialog(MoveNotice.INSTALLED, onDownload = {}, onOpenNewApp = { opens++ }, onLater = {}) }
        }
        composeRule.onNodeWithText(str(R.string.move_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.move_installed_text)).assertIsDisplayed()
        assertAbsent(str(R.string.update_download))
        composeRule.onNodeWithText(str(R.string.move_open_new_app)).performClick()
        assertEquals(1, opens)
    }

    @Test
    fun doneShowsItsOwnTitleAndTextWithTheSameButtons() {
        composeRule.setContent {
            AppTheme { MoveNoticeDialog(MoveNotice.DONE, onDownload = {}, onOpenNewApp = {}, onLater = {}) }
        }
        composeRule.onNodeWithText(str(R.string.move_done_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.move_done_text)).assertIsDisplayed()
        assertAbsent(str(R.string.move_title))
        composeRule.onNodeWithText(str(R.string.move_open_new_app)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.update_later)).assertIsDisplayed()
    }

    @Test
    fun updateToVersionThreeSaysTheNewAppTakesTheData() {
        composeRule.setContent {
            AppTheme { UpdateDialog(Release("v3.0.0", "", "https://github.com/gregoriocordero/accounting-app-releases/x"), "2.5.2", {}, {}) }
        }
        composeRule.onNodeWithText(str(R.string.update_data_note_new)).assertIsDisplayed()
        assertAbsent(str(R.string.update_data_note))
    }

    @Test
    fun updateWithinVersionTwoKeepsTheDataNote() {
        composeRule.setContent {
            AppTheme { UpdateDialog(Release("v2.5.3", "", "https://github.com/gregoriocordero/accounting-app-releases/x"), "2.5.2", {}, {}) }
        }
        composeRule.onNodeWithText(str(R.string.update_data_note)).assertIsDisplayed()
        assertAbsent(str(R.string.update_data_note_new))
    }
}
