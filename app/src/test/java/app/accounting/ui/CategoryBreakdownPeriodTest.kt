package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.defaultCategoryNameRes
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth

/**
 * The Summary breakdown when the month changes: an empty month shows the empty text, and a month with rows never does.
 * Only the final state is checked; the frames in between are not observed.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CategoryBreakdownPeriodTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    private fun str(id: Int): String = composeRule.activity.getString(id)

    /** Synthetic spending in home for each given date, with the default categories in place. */
    private fun seedHome(vararg dates: Pair<LocalDate, Long>) = runBlocking {
        repo.ensureDefaultCategories()
        val homeId = db.categoryDao().findByKey("HOME")!!.id
        for ((date, cents) in dates) {
            db.expenseDao().insert(
                ExpenseEntity(
                    date = date,
                    amountCents = cents,
                    description = "Synthetic",
                    categoryId = homeId,
                    store = Store.BANK,
                    method = PaymentMethod.DIRECT,
                    source = Source.MANUAL,
                    sourceRef = null,
                    kind = TxKind.EXPENSE,
                ),
            )
        }
    }

    private fun show(period: BreakdownPeriod) {
        composeRule.setContent {
            AppTheme {
                CategoryBreakdownScreen(
                    repository = repo,
                    kind = CategoryKind.EXPENSE,
                    period = period,
                    titleRes = R.string.summary_title,
                    centerRes = R.string.spent_label,
                    otherRes = R.string.spending_other,
                    emptyRes = R.string.spending_empty,
                    onOpenEntries = {},
                )
            }
        }
    }

    private fun emptyText(): SemanticsNodeInteractionCollection = composeRule.onAllNodes(hasText(str(R.string.spending_empty)))

    private fun homeRows(): SemanticsNodeInteractionCollection = composeRule.onAllNodes(hasText(categoryName("HOME")))

    @Test
    fun monthWithoutEntriesShowsTheEmptyTextAfterTheChange() {
        val now = YearMonth.now()
        seedHome(now.atDay(1) to 40_000L)
        val period = BreakdownPeriod(month = now)
        show(period)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            homeRows().fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.runOnIdle { period.month = now.minusMonths(1) }
        composeRule.waitUntil(timeoutMillis = 10_000) { emptyText().fetchSemanticsNodes().isNotEmpty() }
        homeRows().assertCountEquals(0)
    }

    @Test
    fun monthWithEntriesNeverShowsTheEmptyTextAfterTheChange() {
        val now = YearMonth.now()
        val previous = now.minusMonths(1)
        seedHome(now.atDay(1) to 40_000L, previous.atDay(1) to 7_000L)
        val period = BreakdownPeriod(month = now)
        show(period)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            homeRows().fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.runOnIdle { period.month = previous }
        // The previous month's total is 7000 cents: it shows once its rows have arrived.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(formatCents(7_000))).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        emptyText().assertCountEquals(0)
    }

    private fun categoryName(key: String): String = str(defaultCategoryNameRes(key)!!)
}
