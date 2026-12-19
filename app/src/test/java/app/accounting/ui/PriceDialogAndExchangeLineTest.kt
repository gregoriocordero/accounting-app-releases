package app.accounting.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.ExchangeCash
import app.accounting.model.CryptoCash
import app.accounting.model.Holding
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The price dialog's decimals per main currency, and the cash line with a foreign currency. Synthetic data only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w600dp-h1600dp")
@OptIn(ExperimentalTestApi::class)
class PriceDialogAndExchangeLineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val holding = Holding("AAA", 1.0, 0, 0, null, null, null)

    @After
    fun tearDown() {
        mainCurrencyCode = "EUR"
    }

    private fun priceDialog(label: String, saved: (Long) -> Unit) = composeRule.setContent {
        AppTheme { PriceDialog(holding, label, onDismiss = {}, onSave = saved) }
    }

    @Test
    fun aEuroPriceKeepsTheDecimalsAndRoundsThemToCents() {
        mainCurrencyCode = "EUR"
        var saved: Long? = null
        priceDialog("Price (€)") { saved = it }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("12.345")
        composeRule.onNode(hasText(context.getString(R.string.inv_save)) and hasClickAction()).assertIsEnabled().performClick()
        // 12.345 euros is 1234.5 cents, rounded half up as before the currency change.
        assertEquals(1235L, saved)
    }

    @Test
    fun aYenPriceTakesWholeUnitsOnly() {
        mainCurrencyCode = "JPY"
        var saved: Long? = null
        priceDialog("Price (¥)") { saved = it }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("1500.5")
        composeRule.onNode(hasText(context.getString(R.string.inv_save)) and hasClickAction()).assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("1500")
        composeRule.onNode(hasText(context.getString(R.string.inv_save)) and hasClickAction()).assertIsEnabled().performClick()
        assertEquals(150_000L, saved)
    }

    @Test
    fun oneDollarCashIsShownInDollarsNotOnlyInTheMainCurrency() {
        mainCurrencyCode = "EUR"
        val cash = ExchangeCash(mapOf("USD" to CryptoCash(10_000, 0, 0, 0)), totalCents = 9_000, missing = emptySet())
        composeRule.setContent { AppTheme { Text(exchangeCashLine(cash, hasCrypto = false, main = "EUR").orEmpty()) } }
        composeRule.onNodeWithText(formatCents(10_000L, currency = "USD")).assertIsDisplayed()
    }

    @Test
    fun severalCurrenciesListTheMainOneFirstThenTheOthersByCode() {
        mainCurrencyCode = "EUR"
        val cash = ExchangeCash(
            mapOf(
                "USD" to CryptoCash(10_000, 0, 0, 0),
                "EUR" to CryptoCash(5_000, 0, 0, 0),
                "JPY" to CryptoCash(3_000, 0, 0, 0),
            ),
            totalCents = 0,
            missing = emptySet(),
        )
        composeRule.setContent { AppTheme { Text(exchangeCashLine(cash, hasCrypto = false, main = "EUR").orEmpty()) } }
        val expected = listOf(
            formatCents(5_000L, currency = "EUR"),
            formatCents(3_000L, currency = "JPY"),
            formatCents(10_000L, currency = "USD"),
        ).joinToString(" · ")
        composeRule.onNodeWithText(expected).assertIsDisplayed()
    }
}
