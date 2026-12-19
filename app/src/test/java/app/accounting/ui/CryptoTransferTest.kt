package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.CryptoTransferEntity
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The crypto cash page, the deposit or withdrawal form and its routing from Activity, on Robolectric.
 * Synthetic data only: coin "Coinone", amounts in round euros.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CryptoTransferTest {

    companion object {
        // Runs before the activity starts (test e): no update check, and the first-run tour stays out of the way.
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
    private val day = LocalDate.of(2026, 3, 1)

    @After
    fun tearDown() {
        // The screen leaves composition before the database closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    /** Shows the edit form for [id] (null: a new transfer) and returns whether onDone was called. */
    private fun showEdit(id: Long?): () -> Boolean {
        var done = false
        composeRule.setContent { AppTheme { CryptoTransferEditScreen(repo, id, onDone = { done = true }) } }
        composeRule.waitForIdle()
        return { done }
    }

    /** Typed text of the Nth text field (amount, then note). */
    private fun fieldText(index: Int): String? =
        composeRule.onAllNodes(hasSetTextAction())[index].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun save() {
        composeRule.onNodeWithText(str(R.string.inv_save)).performScrollTo().performClick()
    }

    private fun allTransfers(): List<CryptoTransferEntity> = runBlocking { db.cryptoTransferDao().observeAll().first() }

    @Test
    fun cashPageShowsTotalsAndRows() {
        var addCalled = false
        runBlocking {
            repo.addCryptoTransfer(day, 100_000, "", Store.BANK)
            repo.addCryptoTransfer(day.plusDays(1), -20_000, "", Store.CASH)
            repo.addCryptoTrade(day.plusDays(2), "Coinone", TradeSide.BUY, 1.0, 30_000, "")
        }
        composeRule.setContent {
            AppTheme {
                CryptoCashScreen(repo, onBack = {}, onOpenTransfer = {}, onAddTransfer = { addCalled = true })
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_deposit)), timeoutMillis = 10_000)

        composeRule.onNodeWithText(formatCents(100_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(20_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(30_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(50_000)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_crypto_withdrawal)).assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.inv_crypto_add_transfer)).performClick()
        composeRule.waitForIdle()
        assertTrue(addCalled)
    }

    @Test
    fun newTransferSavesManualDepositWithMovement() {
        val done = showEdit(null)
        composeRule.onNodeWithText(str(R.string.inv_crypto_add_transfer)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("500")
        composeRule.onNodeWithText(str(R.string.store_cash)).performClick()
        save()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val transfers = allTransfers()
        assertEquals(1, transfers.size)
        val transfer = transfers.single()
        assertEquals(50_000L, transfer.amountCents)
        assertEquals(Source.MANUAL, transfer.source)
        val movement = runBlocking { repo.getExpense(requireNotNull(transfer.movementId)) }
        assertNotNull(movement)
        assertEquals(TxKind.TRANSFER, movement!!.kind)
        assertEquals(-50_000L, movement.amountCents)
        assertEquals(Store.CASH, movement.store)
    }

    @Test
    fun editingTransferToWithdrawalFlipsSignAndMovement() {
        val id = runBlocking { repo.addCryptoTransfer(day, 50_000, "", Store.CASH) }
        val done = showEdit(id)
        // Prefilled once the transfer has loaded.
        composeRule.waitUntil(timeoutMillis = 10_000) { fieldText(0) == "500.00" }
        composeRule.onNodeWithText(str(R.string.inv_crypto_withdrawal)).performClick()
        save()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val transfer = runBlocking { repo.getCryptoTransfer(id) }!!
        assertEquals(-50_000L, transfer.amountCents)
        val movement = runBlocking { repo.getExpense(requireNotNull(transfer.movementId)) }!!
        assertEquals(50_000L, movement.amountCents)
        assertEquals(Store.CASH, movement.store)
    }

    @Test
    fun importedTransferIsReadOnlyAndDeletable() {
        val id = runBlocking {
            db.cryptoTransferDao().insert(
                CryptoTransferEntity(date = day, amountCents = 40_000, note = "", source = Source.IMPORT, movementId = null),
            )
        }
        val done = showEdit(id)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_imported_note)), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        composeRule.onAllNodes(hasText(str(R.string.inv_save))).assertCountEquals(0)

        composeRule.onNodeWithText(str(R.string.inv_delete)).performScrollTo().performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_delete_imported_transfer)), timeoutMillis = 10_000)
        // The pill behind the dialog has the same label: the dialog's Delete is the last one.
        composeRule.onNode(hasText(str(R.string.inv_delete)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        assertTrue(allTransfers().isEmpty())
    }

    @Test
    fun activityOpensTransferFormAndBackReturnsToActivity() {
        runBlocking { repo.addCryptoTransfer(LocalDate.now(), 10_000, "", Store.BANK) }
        composeRule.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("Crypto") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText("Crypto") and hasClickAction()).performClick()

        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_edit_transfer)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_crypto_edit_transfer)).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.inv_crypto_edit_transfer)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.activity_title)) and !hasClickAction()).assertIsDisplayed()
        // The Activity rows load again from Room after Back.
        composeRule.waitUntilAtLeastOneExists(hasText("Crypto"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Crypto").assertIsDisplayed()
    }
}
