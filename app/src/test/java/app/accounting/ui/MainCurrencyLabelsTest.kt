package app.accounting.ui

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Locale

/** Labels, amounts and typed amounts with another main currency. Synthetic values only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class MainCurrencyLabelsTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before
    fun setUp() {
        mainCurrencyCode = "USD"
    }

    @After
    fun tearDown() {
        mainCurrencyCode = "EUR"
    }

    @Test
    fun theLabelsWithAFixedSymbolTakeTheSymbolOfTheMainCurrency() {
        assertEquals("$", currencySymbol(mainCurrencyCode, Locale.US))
        assertEquals("Monthly budget ($)", context.getString(R.string.budgets_amount_label, currencySymbol(mainCurrencyCode, Locale.US)))
        assertEquals("Price per coin ($)", context.getString(R.string.inv_crypto_price_label, currencySymbol(mainCurrencyCode, Locale.US)))
    }

    @Test
    fun amountsAreShownInTheMainCurrencyByDefault() {
        assertEquals("$12.50", formatCents(1_250L, Locale.US))
        assertEquals("−$12.50", formatCents(-1_250L, Locale.US))
    }

    @Test
    fun typedAmountsIgnoreTheMarksOfEveryCurrency() {
        assertEquals(BigDecimal("1234.50"), parseDecimalInput("US$ 1.234,50"))
        assertEquals(BigDecimal("12"), parseDecimalInput("\$12"))
        assertEquals(BigDecimal("12.50"), parseDecimalInput("12.50 USD"))
        assertEquals(1_250L, parseAmountToCents("US$12.50"))
    }

    @Test
    fun yenIsShownWithoutDecimalsAsFormatCentsDoes() {
        // Stored in hundredths: 1,500 yen is 150,000.
        assertEquals("¥1,500", formatCents(150_000L, Locale.US, currency = "JPY"))
    }
}
