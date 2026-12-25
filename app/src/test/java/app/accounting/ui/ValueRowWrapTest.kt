package app.accounting.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotMoveEntity
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.ui.components.ValueRow
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * [ValueRow] wraps a long value instead of squeezing its label: the label stays on one line and the value stays whole
 * inside the screen. Real text measurement (NATIVE graphics). Synthetic data only: the pot is "Synthetic pot for car repairs"
 * (30 characters), the account is Bank, the amount is invented.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class ValueRowWrapTest {

    companion object {
        private const val POT = "Synthetic pot for car repairs!" // 30 characters
        private const val AMOUNT = "€1,234,567.89"
        private const val LONG_LABEL = "Synthetic label that is long enough to need more than one line"

        init {
            UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val today = LocalDate.now()

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun layoutOf(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single()
    }

    private fun screenWidth(): Float = composeRule.onRoot().fetchSemanticsNode().size.width.toFloat()

    /** The label is one line, and the value is not cut and ends inside the screen. */
    private fun assertLabelOneLineAndValueWhole(label: String, value: String) {
        assertEquals("lines of \"$label\"", 1, layoutOf(composeRule.onNode(hasText(label), useUnmergedTree = true)).lineCount)
        val valueNode = composeRule.onNode(hasText(value), useUnmergedTree = true)
        val layout = layoutOf(valueNode)
        val bounds = valueNode.fetchSemanticsNode().boundsInRoot
        assertTrue("value \"$value\" is cut: lines=${layout.lineCount} end=${layout.getLineEnd(layout.lineCount - 1)} length=${value.length} bounds=$bounds", notCut(layout, value))
        assertTrue("value ends at ${bounds.right}, screen is ${screenWidth()}", bounds.right <= screenWidth())
    }

    /** The last line ends at the end of the text: nothing is ellipsized or dropped. */
    private fun notCut(layout: TextLayoutResult, text: String): Boolean =
        layout.getLineEnd(layout.lineCount - 1) == text.length

    /** Runs [content] with the font scale [fontScale] (1 is the default). */
    private fun setScaled(fontScale: Float, content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.activity.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) { AppTheme { content() } }
        }
        composeRule.waitForIdle()
    }

    /** Income 1000.00 in Bank, and a pot holding 300.00 of it. Returns the pot id. */
    private fun seedPot(): Long = runBlocking {
        repo.ensureDefaultCategories()
        val income = db.categoryDao().findByKey(OTHER_INCOME_CATEGORY_KEY)!!.id
        repo.addExpense(
            ExpenseEntity(
                date = today, amountCents = 100000L, description = "Synthetic pay", categoryId = income, store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.INCOME,
            ),
        )
        val pot = repo.addPot(POT)
        repo.addPotMove(PotMoveEntity(potId = pot, date = today, cents = 30000L, store = Store.BANK, currency = "EUR"))
        pot
    }

    /** The expense form for [id] (null: a new row) with the pots switch on. */
    private fun showForm(id: Long? = null, fontScale: Float = 1f) {
        runBlocking { repo.ensureDefaultCategories() }
        setScaled(fontScale) {
            TransactionEditScreen(repo, id, TxKind.EXPENSE, onDone = {}, onDuplicate = { _, _ -> }, potsOn = true)
        }
    }

    private fun seedCarExpense(): Long = runBlocking {
        repo.ensureDefaultCategories()
        val car = db.categoryDao().findByKey("CAR")!!.id
        repo.addExpense(
            ExpenseEntity(
                date = today, amountCents = 1000L, description = "Synthetic repair", categoryId = car, store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
            ),
        )
    }

    private fun carLabelStaysOnOneLine(fontScale: Float = 1f) {
        val id = seedCarExpense()
        showForm(id, fontScale)
        val car = str(R.string.category_car)
        assertLabelOneLineAndValueWhole(str(R.string.edit_category), car)
    }

    private fun potNameOnPaidFrom(fontScale: Float = 1f) {
        assertEquals(30, POT.length)
        seedPot()
        showForm(null, fontScale)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_none)), 10_000)
        composeRule.onNode(hasText(str(R.string.pot_paid_from))).performClick()
        composeRule.onNode(isSelectable() and hasText(POT, substring = true)).performClick()
        composeRule.waitForIdle()
        assertLabelOneLineAndValueWhole(str(R.string.pot_paid_from), POT)
    }

    private fun amountStaysOnOneLine(fontScale: Float = 1f) {
        setScaled(fontScale) { ValueRow(label = LONG_LABEL, value = AMOUNT) }
        val layout = layoutOf(composeRule.onNode(hasText(AMOUNT), useUnmergedTree = true))
        assertEquals("lines of the amount", 1, layout.lineCount)
        assertTrue("amount is cut", notCut(layout, AMOUNT))
    }

    // The expense form, Car category: label on one line, value whole.

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    fun carLabelStaysOnOneLineEnglish320() = carLabelStaysOnOneLine()

    @Test
    fun carLabelStaysOnOneLineEnglish411() = carLabelStaysOnOneLine()

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h891dp-xxhdpi")
    fun carLabelStaysOnOneLineItalian320() = carLabelStaysOnOneLine()

    @Test
    @Config(qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
    fun carLabelStaysOnOneLineItalian411() = carLabelStaysOnOneLine()

    // A 30-character pot name on "Paid from".

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    fun potNameOnPaidFromEnglish320() = potNameOnPaidFrom()

    @Test
    fun potNameOnPaidFromEnglish411() = potNameOnPaidFrom()

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h891dp-xxhdpi")
    fun potNameOnPaidFromItalian320() = potNameOnPaidFrom()

    @Test
    @Config(qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
    fun potNameOnPaidFromItalian411() = potNameOnPaidFrom()

    // An amount of 1,234,567.89 with a long label: the amount stays on one line.

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    fun amountStaysOnOneLineEnglish320() = amountStaysOnOneLine()

    @Test
    fun amountStaysOnOneLineEnglish411() = amountStaysOnOneLine()

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h891dp-xxhdpi")
    fun amountStaysOnOneLineItalian320() = amountStaysOnOneLine()

    @Test
    @Config(qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
    fun amountStaysOnOneLineItalian411() = amountStaysOnOneLine()

    // Font scale 1.3 at 320 dp.

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    fun carLabelStaysOnOneLineFontScale13At320() = carLabelStaysOnOneLine(fontScale = 1.3f)

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    fun potNameOnPaidFromFontScale13At320() = potNameOnPaidFrom(fontScale = 1.3f)

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    fun amountStaysOnOneLineFontScale13At320() = amountStaysOnOneLine(fontScale = 1.3f)
}
