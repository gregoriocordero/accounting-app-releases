package app.accounting.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The help button sits in its own row above the title, so the title row keeps its width: on a 411 dp phone the
 * search (Activity) and refresh (Investments) buttons stay on the title's line, in English and in Italian.
 * Synthetic data only: an empty ledger in an in-memory database.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalTestApi::class)
class TourHelpLayoutTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
        Tutorial.autoStartEnabled = false
        Tutorial.markDone(context)
        app.accounting.update.UpdateChecker.autoCheckEnabled = false
    }

    // Disposes the composition first, so its flows do not query the closed database.
    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    private fun launch() {
        composeRule.activity.setContent { AppTheme { AppShell(repo, fetchPrices = { emptyMap() }) } }
        composeRule.waitForIdle()
    }

    private fun goToTab(labelId: Int) {
        composeRule.waitUntilAtLeastOneExists(hasText(str(labelId)), timeoutMillis = 10_000)
        composeRule.onNode(
            hasText(str(labelId)) and hasClickAction() and hasAnyAncestor(hasTestTag("bottom-tabs")),
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** The page title: the heading with this text (the tab label of the same name is not a heading). */
    private fun titleBounds(titleId: Int): Rect =
        composeRule.onNode(hasText(str(titleId)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .fetchSemanticsNode().boundsInRoot

    /**
     * The control stays on the title's line, and the help button sits above the title (its own row), not beside it.
     * Robolectric measures the title text with a near-zero width, so the wrap itself is not reproduced: the help
     * button's position is the check that fails on the old inline layout.
     */
    private fun assertOnTitleLine(titleId: Int, controlDescriptionId: Int) {
        val title = titleBounds(titleId)
        val control = composeRule.onNodeWithContentDescription(str(controlDescriptionId)).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "control top ${control.top} is below the title bottom ${title.bottom}: the title row wrapped",
            control.top < title.bottom,
        )
        val help = composeRule.onNodeWithContentDescription(str(R.string.tour_tab_open)).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "help button bottom ${help.bottom} is below the title top ${title.top}: the help button shares the title row",
            help.bottom <= title.top,
        )
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun titleRowsStayOneLineInEnglish() {
        MarketPricesSetting.set(context, true)
        launch()
        goToTab(Tab.ACTIVITY.labelRes)
        assertOnTitleLine(R.string.activity_title, R.string.search_open)
        goToTab(Tab.INVESTMENTS.labelRes)
        assertOnTitleLine(R.string.inv_title, R.string.inv_refresh_prices)
    }

    @Test
    @Config(qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
    fun titleRowsStayOneLineInItalian() {
        MarketPricesSetting.set(context, true)
        launch()
        goToTab(Tab.ACTIVITY.labelRes)
        assertOnTitleLine(R.string.activity_title, R.string.search_open)
        goToTab(Tab.INVESTMENTS.labelRes)
        assertOnTitleLine(R.string.inv_title, R.string.inv_refresh_prices)
    }
}
