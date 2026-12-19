package app.accounting.ui

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/** The main currency row of Settings and its dialogs, with a fake change (no network). Synthetic data only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class MainCurrencySettingsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun str(id: Int): String = context.getString(id)
    private fun strf(id: Int, vararg args: Any): String = context.getString(id, *args)
    private val dollar = currencyName("USD", Locale.getDefault())

    /** What the fake change saw. */
    private class Recorder {
        val changes = mutableListOf<String>()
        var backups = 0
    }

    @Before
    fun setUp() {
        mainCurrencyCode = "EUR"
    }

    @After
    fun tearDown() {
        mainCurrencyCode = "EUR"
    }

    /** Shows Settings; [hasData] says whether a change asks first, [lacking] are the codes the fake change cannot convert. */
    private fun show(rec: Recorder, hasData: Boolean, lacking: Set<String> = emptySet(), gate: CompletableDeferred<Unit>? = null) {
        composeRule.setContent {
            val scope = rememberCoroutineScope()
            AppTheme {
                SettingsScreen(
                    currentVersion = "9.8.7",
                    onBack = {},
                    onAccounts = {},
                    onCategories = {},
                    onOpeningBalances = {},
                    onImport = {},
                    onImportCashew = {},
                    onBackup = { rec.backups++ },
                    mainCurrency = MainCurrencyActions(
                        scope = scope,
                        hasStoredData = { hasData },
                        change = { code ->
                            gate?.await()
                            rec.changes += code
                            if (lacking.isEmpty()) mainCurrencyCode = code
                            lacking
                        },
                    ),
                    onCheckUpdates = {},
                    investmentsTab = true,
                    onInvestmentsTab = {},
                    onShowTour = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun openPickerAndChoose(code: String) {
        composeRule.onNodeWithText(str(R.string.settings_main_currency)).performClick()
        // The list is lazy: the search field brings the code to the top.
        composeRule.onNode(hasSetTextAction()).performTextInput(code)
        composeRule.onNodeWithText(currencyName(code, Locale.getDefault())).performClick()
    }

    @Test
    fun theRowShowsTheCodeAndAnEmptyAppChangesAtOnce() {
        val rec = Recorder()
        show(rec, hasData = false)
        composeRule.onNodeWithText(str(R.string.settings_main_currency)).assertIsDisplayed()
        composeRule.onNodeWithText("EUR").assertIsDisplayed()
        openPickerAndChoose("USD")
        composeRule.waitUntil { rec.changes == listOf("USD") }
        composeRule.waitForIdle()
        assertEquals("USD", mainCurrencyCode)
    }

    @Test
    fun choosingThePresentCurrencyClosesThePickerAndChangesNothing() {
        val rec = Recorder()
        show(rec, hasData = true)
        openPickerAndChoose("EUR")
        composeRule.waitForIdle()
        assertTrue(rec.changes.isEmpty())
        assertEquals(1, composeRule.onAllNodesWithText(str(R.string.settings_main_currency)).fetchSemanticsNodes().size)
    }

    @Test
    fun withStoredDataTheChangeIsConfirmedAndCancelChangesNothing() {
        val rec = Recorder()
        show(rec, hasData = true)
        openPickerAndChoose("USD")
        composeRule.onNodeWithText(strf(R.string.settings_main_change_title, "USD")).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.edit_cancel)).performClick()
        composeRule.waitForIdle()
        assertTrue(rec.changes.isEmpty())
        assertEquals("EUR", mainCurrencyCode)
    }

    @Test
    fun theBackupButtonOpensBackupAndChangesNothing() {
        val rec = Recorder()
        show(rec, hasData = true)
        openPickerAndChoose("USD")
        composeRule.onNodeWithText(str(R.string.settings_main_backup)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, rec.backups)
        assertTrue(rec.changes.isEmpty())
    }

    @Test
    fun whileConvertingTheDialogShowsProgressUntilTheChangeEnds() {
        val rec = Recorder()
        val gate = CompletableDeferred<Unit>()
        show(rec, hasData = true, gate = gate)
        openPickerAndChoose("USD")
        composeRule.onNodeWithText(str(R.string.settings_main_change)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_main_converting)), timeoutMillis = 10_000)
        gate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 10_000) { rec.changes == listOf("USD") }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText(str(R.string.settings_main_converting)).fetchSemanticsNodes().size)
        assertEquals("USD", mainCurrencyCode)
    }

    @Test
    fun aMissingRateNamesTheCodeAndChangesNothing() {
        val rec = Recorder()
        show(rec, hasData = false, lacking = setOf("USD"))
        openPickerAndChoose("USD")
        composeRule.waitUntilAtLeastOneExists(hasText(strf(R.string.settings_main_missing, "USD")), timeoutMillis = 10_000)
        assertEquals("EUR", mainCurrencyCode)
    }
}
