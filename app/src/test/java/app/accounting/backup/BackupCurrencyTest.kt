package app.accounting.backup

import app.accounting.data.AccountCurrencyEntity
import app.accounting.data.AccountEntity
import app.accounting.data.CategoryEntity
import app.accounting.data.CryptoTransferEntity
import app.accounting.data.CurrencyEntity
import app.accounting.data.ExpenseEntity
import app.accounting.data.RateEntity
import app.accounting.data.TradeEntity
import app.accounting.model.AssetClass
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/** Synthetic data only: names, rates and amounts are invented. */
class BackupCurrencyTest {
    private val store = Store("ACCOUNT_1")

    private fun bytesOf(data: BackupData): ByteArray = ByteArrayOutputStream().also { BackupXlsx.write(it, data) }.toByteArray()

    private fun read(bytes: ByteArray) = BackupXlsx.read(ByteArrayInputStream(bytes), currentDatabaseVersion = 9)

    private fun currencyData(expenses: List<ExpenseEntity> = emptyList(), crypto: List<CryptoTransferEntity> = emptyList()) = BackupData(
        databaseVersion = 9,
        created = "2031-03-07T10:00:00",
        appVersion = "2.5.0",
        categories = listOf(CategoryEntity(id = 1, key = "SYNTH_A", customName = null, kind = CategoryKind.EXPENSE)),
        expenses = expenses,
        rules = emptyList(),
        trades = listOf(
            TradeEntity(
                id = 1, date = LocalDate.of(2031, 2, 3), ticker = "SYNTH", side = TradeSide.BUY, quantity = 2.5,
                amountCents = 4_000, note = "synthetic", source = Source.MANUAL, movementId = null, asset = AssetClass.STOCK,
                currency = "GBP", nativeCents = 5_000, rateState = RateState.MANUAL,
            ),
        ),
        prices = emptyList(),
        cryptoTransfers = crypto,
        accounts = listOf(AccountEntity(store, "Synthetic account")),
        currencies = listOf(
            CurrencyEntity("EUR", main = true, ratesThrough = LocalDate.of(2031, 1, 20)),
            CurrencyEntity("USD", main = false, ratesThrough = null),
        ),
        accountCurrencies = listOf(AccountCurrencyEntity(store, "USD", 0), AccountCurrencyEntity(store, "EUR", 1)),
        rates = listOf(
            RateEntity("USD", LocalDate.of(2031, 1, 19), 1.0),
            RateEntity("EUR", LocalDate.of(2031, 1, 19), 0.9),
            RateEntity("GBP", LocalDate.of(2031, 1, 19), 0.8),
        ),
    )

    @Test
    fun currencyDataRoundTrips() {
        val data = currencyData(
            expenses = listOf(
                ExpenseEntity(
                    id = 1, date = LocalDate.of(2031, 1, 5), amountCents = 9_000, description = "synthetic",
                    categoryId = 1, store = store, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
                    kind = TxKind.EXPENSE, currency = "USD", nativeCents = 10_000, rateState = RateState.FINAL,
                ),
                ExpenseEntity(
                    id = 2, date = LocalDate.of(2031, 1, 6), amountCents = -1_200, description = "synthetic refund",
                    categoryId = 1, store = store, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
                    kind = TxKind.EXPENSE, currency = "USD", nativeCents = -1_333, rateState = RateState.PROVISIONAL,
                ),
            ),
            crypto = listOf(
                CryptoTransferEntity(
                    id = 1, date = LocalDate.of(2031, 1, 7), amountCents = 2_000, note = "synthetic",
                    source = Source.MANUAL, movementId = null, currency = "USD", nativeCents = 2_500, rateState = RateState.PROVISIONAL,
                ),
            ),
        )
        assertEquals(data, read(bytesOf(data)))
    }

    @Test
    fun versionSevenFileReadsAsMainCurrencyOnly() {
        val data = read(workbook(legacySheets()))
        assertEquals(1, data.expenses.size)
        assertEquals(listOf(null, null, null), data.expenses.single().let { listOf(it.currency, it.nativeCents, it.rateState) })
        assertTrue(data.currencies.isEmpty())
        assertTrue(data.accountCurrencies.isEmpty())
        assertTrue(data.rates.isEmpty())
    }

    @Test
    fun brokenMoneyFieldsAreRefused() {
        fun expense(currency: String?, nativeCents: Long?, rate: RateState?, amount: Long) = ExpenseEntity(
            id = 1, date = LocalDate.of(2031, 1, 5), amountCents = amount, description = "synthetic", categoryId = 1,
            store = store, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
            currency = currency, nativeCents = nativeCents, rateState = rate,
        )
        listOf(
            expense("USD", null, RateState.FINAL, 900),
            expense("USD", 1_000, null, 900),
            expense("USD", 1_000, RateState.FINAL, -900),
            expense("EUR", 1_000, RateState.MANUAL, 900),
        ).forEach { row ->
            assertThrows(BackupFormatException::class.java) { read(bytesOf(currencyData(expenses = listOf(row)))) }
        }
    }

    @Test
    fun amountRoundedToZeroIsAcceptedButZeroNativeIsRefused() {
        fun expense(nativeCents: Long, amount: Long) = ExpenseEntity(
            id = 1, date = LocalDate.of(2031, 1, 5), amountCents = amount, description = "synthetic", categoryId = 1,
            store = store, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
            currency = "VND", nativeCents = nativeCents, rateState = RateState.FINAL,
        )
        val rounded = currencyData(expenses = listOf(expense(nativeCents = 100, amount = 0)))
        assertEquals(rounded, read(bytesOf(rounded)))
        assertThrows(BackupFormatException::class.java) { read(bytesOf(currencyData(expenses = listOf(expense(nativeCents = 0, amount = 0))))) }
    }

    /** A version 7 backup: no currency columns and no currency sheets, as the app wrote it before this version. */
    private fun legacySheets(): Map<String, List<List<Any?>>> = linkedMapOf(
        "Backup" to listOf(
            listOf("key", "value"),
            listOf("format", BackupXlsx.FORMAT),
            listOf("backupVersion", 1L),
            listOf("databaseVersion", 7L),
            listOf("appVersion", "2.4.0"),
            listOf("created", "2031-03-07T10:00:00"),
        ),
        "categories" to listOf(
            listOf("id", "key", "customName", "kind", "budgetCents"),
            listOf(1L, "SYNTH_A", null, "EXPENSE", null),
        ),
        "expenses" to listOf(
            listOf("id", "date", "amountCents", "description", "categoryId", "store", "method", "source", "sourceRef", "kind", "peerId"),
            listOf(1L, "2031-01-05", 1_200L, "synthetic shop", 1L, "BANK", "DIRECT", "MANUAL", null, "EXPENSE", null),
        ),
        "rules" to listOf(listOf("id", "pattern", "categoryId"), listOf(1L, "synthetic", 1L)),
        "trades" to listOf(
            listOf("id", "date", "ticker", "side", "quantity", "amountCents", "note", "source", "movementId", "asset"),
            listOf(1L, "2031-03-03", "SYNTH", "BUY", 2.0, 20_000L, "", "MANUAL", null, "STOCK"),
        ),
        "prices" to listOf(listOf("ticker", "priceCents", "updated"), listOf("SYNTH", 1_000L, "2031-03-04")),
        "crypto_transfers" to listOf(
            listOf("id", "date", "amountCents", "note", "source", "movementId"),
            listOf(1L, "2031-03-05", 5_000L, "", "MANUAL", null),
        ),
        "accounts" to listOf(listOf("store", "name", "closed")),
    )

    private fun workbook(sheets: Map<String, List<List<Any?>>>): ByteArray {
        val out = ByteArrayOutputStream()
        XlsxWriter.write(out, sheets.map { it.key to it.value })
        return out.toByteArray()
    }
}
