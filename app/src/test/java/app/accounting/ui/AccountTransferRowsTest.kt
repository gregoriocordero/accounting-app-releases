package app.accounting.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.AccountTransfer
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.model.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * A transfer between two accounts in Activity and in the bank movements list: both rows show their title, a tap
 * opens the transfer form, and Back returns to the list. Synthetic data only; the tour is off.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class AccountTransferRowsTest {

    companion object {
        init {
            app.accounting.update.UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

    private val repo by lazy { AccountingRepository(AppDatabase.get(ApplicationProvider.getApplicationContext())) }

    @Before
    fun clearLedger() = clear()

    @After
    fun clearLedgerAfter() = clear()

    private fun clear() = runBlocking(Dispatchers.IO) {
        AppDatabase.get(ApplicationProvider.getApplicationContext()).clearAllTables()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private val toCash get() = composeRule.activity.getString(R.string.transfer_row_to, str(R.string.edit_seg_cash))
    private val fromBank get() = composeRule.activity.getString(R.string.transfer_row_from, str(R.string.edit_seg_bank))

    /** One move of 40,00 from the bank account to cash, dated today (Activity shows the current month). */
    private fun seedTransfer() = runBlocking {
        repo.addAccountTransfer(AccountTransfer(LocalDate.now(), 4_000, "", Store.BANK, Store.CASH))
    }

    private fun awaitHome() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun backToList() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun activityShowsBothRowsAndATapOpensTheFormAndBackReturns() {
        awaitHome()
        seedTransfer()
        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(toCash), timeoutMillis = 10_000)
        composeRule.onNodeWithText(toCash).assertIsDisplayed()
        composeRule.onNodeWithText(fromBank).assertIsDisplayed()

        composeRule.onNodeWithText(toCash).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.transfer_title_edit)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.transfer_title_edit)).assertIsDisplayed()

        backToList()
        composeRule.waitUntilAtLeastOneExists(hasText(toCash), timeoutMillis = 10_000)
        composeRule.onNodeWithText(fromBank).assertIsDisplayed()
    }

    @Test
    fun bankMovementsShowTheTransferAndATapOpensTheForm() {
        awaitHome()
        seedTransfer()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.store_bank)) and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.store_bank)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(toCash), timeoutMillis = 10_000)
        composeRule.onNodeWithText(toCash).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.transfer_title_edit)), timeoutMillis = 10_000)

        backToList()
        composeRule.waitUntilAtLeastOneExists(hasText(toCash), timeoutMillis = 10_000)
    }
}
