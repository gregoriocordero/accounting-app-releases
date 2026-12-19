package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.isGift
import app.accounting.model.AssetClass
import app.accounting.model.Source
import app.accounting.model.TradeSide
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The "Received as a gift" switch of the stock trade form, on Robolectric. Synthetic data only: stock "AAA". */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class StockGiftFormTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    @After
    fun tearDown() {
        // The screen leaves composition before the database closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    /** Shows the new-trade form and returns whether onDone was called. */
    private fun show(): () -> Boolean {
        var done = false
        composeRule.activity.setContent { AppTheme { TradeEditScreen(repo, null, onDone = { done = true }) } }
        composeRule.waitForIdle()
        return { done }
    }

    @Test
    fun giftIsSavedAsAPurchaseWithoutAccount() {
        val done = show()
        // Stock is the default; text fields in order: ticker, quantity, price, note.
        composeRule.onNodeWithText(str(R.string.inv_gift_switch)).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(str(R.string.inv_account))).assertCountEquals(0)
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("AAA")
        fields[1].performTextInput("2")
        fields[2].performTextInput("12.5")
        save()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trades = runBlocking { db.tradeDao().observeAll().first() }
        assertEquals(1, trades.size)
        val trade = trades.single()
        assertTrue(trade.isGift)
        assertEquals(Source.MANUAL, trade.source)
        assertEquals(AssetClass.STOCK, trade.asset)
        assertNull(trade.movementId)
        assertEquals(2_500L, trade.amountCents)
        assertEquals(2.0, trade.quantity, 0.0)
        assertEquals(0, runBlocking { db.expenseDao().getAll() }.size)
    }

    @Test
    fun giftSwitchHidesAccountAndIsNotOfferedForSale() {
        show()
        composeRule.onNodeWithText(str(R.string.inv_account)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_gift_switch)).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(str(R.string.inv_account))).assertCountEquals(0)

        // Switching it off brings the account section back.
        composeRule.onNodeWithText(str(R.string.inv_gift_switch)).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(str(R.string.inv_account)).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.inv_sell)).performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(str(R.string.inv_gift_switch))).assertCountEquals(0)
        composeRule.onNodeWithText(str(R.string.inv_account)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_save)).performScrollTo().assertIsEnabled()
    }

    private fun save() {
        composeRule.onNodeWithText(str(R.string.inv_save)).performScrollTo().assertIsEnabled().performClick()
    }
}
