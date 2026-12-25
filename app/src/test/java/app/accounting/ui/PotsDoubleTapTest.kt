package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.PotMoveEntity
import app.accounting.model.Store
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Two taps before the write finishes: the click action runs twice in one UI-thread turn, so no coroutine runs between
 * them. Save, Delete and New pot must write once and leave once. Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class PotsDoubleTapTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val day = LocalDate.of(2026, 1, 10)

    @After
    fun closeDatabase() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    /** Runs the click action of the node twice in one turn of the UI thread, as two quick taps do before a write ends. */
    private fun doubleTap(matcher: SemanticsMatcher) {
        val action = composeRule.onNode(matcher).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.action
        requireNotNull(action) { "no click action" }
        composeRule.runOnUiThread {
            action.invoke()
            action.invoke()
        }
        composeRule.waitForIdle()
    }

    private fun openBank(euros: Long) = runBlocking { repo.setOpeningBalance(Store.BANK, euros * 100, day.minusDays(1)) }

    private fun pot(name: String): Long = runBlocking { repo.addPot(name) }

    private fun put(potId: Long, euros: Long): Long = runBlocking {
        repo.addPotMove(PotMoveEntity(potId = potId, date = day, cents = euros * 100, store = Store.BANK, currency = "EUR"))
    }

    private fun moveCount(potId: Long): Int = runBlocking { repo.observePotMoves(potId).first().size }

    private fun potCount(): Int = runBlocking { repo.observePots().first().size }

    @Test
    fun saveTwiceWritesOneMoveAndLeavesOnce() {
        openBank(1000)
        val trip = pot("Trip")
        var done = 0
        composeRule.activity.setContent { AppTheme { PotMoveScreen(repo, trip, null, false, onDone = { done++ }) } }
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("120")
        doubleTap(hasText(str(R.string.edit_save)) and hasClickAction())
        assertEquals(1, moveCount(trip))
        assertEquals(1, done)
    }

    @Test
    fun deleteTwiceRemovesTheMoveAndLeavesOnce() {
        openBank(1000)
        val trip = pot("Trip")
        val move = put(trip, 50)
        var done = 0
        composeRule.activity.setContent { AppTheme { PotMoveScreen(repo, trip, move, false, onDone = { done++ }) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_delete)) and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.edit_delete)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(
            hasText(str(R.string.edit_delete)) and hasClickAction() and hasAnyAncestor(isDialog()),
            timeoutMillis = 10_000,
        )
        doubleTap(hasText(str(R.string.edit_delete)) and hasClickAction() and hasAnyAncestor(isDialog()))
        assertNull(runBlocking { repo.getPotMove(move) })
        assertEquals(1, done)
    }

    @Test
    fun newPotTwiceCreatesOnePotAndOpensItOnce() {
        openBank(1000)
        var opened = 0
        composeRule.activity.setContent { AppTheme { PotsScreen(repo, onOpenPot = { opened++ }) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pots_new)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.pots_new)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction() and hasAnyAncestor(isDialog()), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("Trip")
        doubleTap(hasText(str(R.string.edit_save)) and hasClickAction() and hasAnyAncestor(isDialog()))
        assertEquals(1, potCount())
        assertEquals(1, opened)
    }
}
