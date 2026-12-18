package app.accounting.backup

import app.accounting.data.AccountEntity
import app.accounting.data.CategoryEntity
import app.accounting.data.CryptoTransferEntity
import app.accounting.data.ExpenseEntity
import app.accounting.data.PriceEntity
import app.accounting.data.RuleEntity
import app.accounting.data.TradeEntity
import app.accounting.model.AssetClass
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/** Synthetic data only: every name, note and amount is invented. */
class BackupXlsxTest {

    private fun bytesOf(data: BackupData): ByteArray = ByteArrayOutputStream().also { BackupXlsx.write(it, data) }.toByteArray()

    private fun readBytes(bytes: ByteArray, current: Int = 6): BackupData =
        BackupXlsx.read(ByteArrayInputStream(bytes), current)

    private fun sample() = BackupData(
        databaseVersion = 6,
        created = "2031-03-07T10:00:00",
        appVersion = "1.3.0",
        categories = listOf(
            CategoryEntity(id = 1, key = "SYNTH_A", customName = null, kind = CategoryKind.EXPENSE),
            CategoryEntity(id = 2, key = null, customName = "Synthetic & <income> \"name\" 'x'", kind = CategoryKind.INCOME),
            CategoryEntity(id = 3, key = "SYNTH_C", customName = "Caffè", kind = CategoryKind.EXPENSE),
        ),
        expenses = listOf(
            ExpenseEntity(
                id = 1, date = LocalDate.of(2031, 1, 5), amountCents = 123456789012L,
                description = "Synthetic caffè & \"quotes\" 'x' <tag>", categoryId = 1, store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
            ),
            ExpenseEntity(
                id = 2, date = LocalDate.of(2031, 2, 10), amountCents = -4500L, description = "  padded text  ",
                categoryId = 3, store = Store.CASH, method = PaymentMethod.CREDIT_CARD, source = Source.IMPORT,
                sourceRef = "SYNTH-REF-1", kind = TxKind.EXPENSE,
            ),
            ExpenseEntity(
                id = 3, date = LocalDate.of(2031, 2, 11), amountCents = 250000L, description = "Synthetic income",
                categoryId = 2, store = Store.POSTAL, method = PaymentMethod.DIRECT, source = Source.MANUAL,
                sourceRef = null, kind = TxKind.INCOME,
            ),
            ExpenseEntity(
                id = 4, date = LocalDate.of(2031, 3, 1), amountCents = -10000L, description = "007",
                categoryId = null, store = Store.BANK, method = PaymentMethod.CORPORATE_CARD, source = Source.TUTORIAL,
                sourceRef = null, kind = TxKind.TRANSFER,
            ),
            ExpenseEntity(
                id = 5, date = LocalDate.of(2031, 3, 2), amountCents = 77000L, description = "Opening",
                categoryId = null, store = Store.CASH, method = PaymentMethod.DIRECT, source = Source.IMPORT,
                sourceRef = "SYNTH-OPEN", kind = TxKind.OPENING,
            ),
            ExpenseEntity(
                id = 6, date = LocalDate.of(2031, 3, 3), amountCents = -50000L, description = "SYNTH ×10",
                categoryId = null, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL,
                sourceRef = null, kind = TxKind.TRANSFER,
            ),
            ExpenseEntity(
                id = 7, date = LocalDate.of(2031, 3, 4), amountCents = -2000L, description = "Synthetic move",
                categoryId = null, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL,
                sourceRef = null, kind = TxKind.TRANSFER, peerId = 8,
            ),
            ExpenseEntity(
                id = 8, date = LocalDate.of(2031, 3, 4), amountCents = 2000L, description = "Synthetic move",
                categoryId = null, store = Store.POSTAL, method = PaymentMethod.DIRECT, source = Source.MANUAL,
                sourceRef = null, kind = TxKind.TRANSFER, peerId = 7,
            ),
        ),
        rules = listOf(
            RuleEntity(id = 1, pattern = "synthetic", categoryId = 1),
            RuleEntity(id = 2, pattern = "giroconto", categoryId = null),
        ),
        trades = listOf(
            TradeEntity(
                id = 1, date = LocalDate.of(2031, 3, 3), ticker = "SYNTH", side = TradeSide.BUY, quantity = 10.0,
                amountCents = 50000L, note = "", source = Source.MANUAL, movementId = 6, asset = AssetClass.STOCK,
            ),
            TradeEntity(
                id = 2, date = LocalDate.of(2031, 4, 1), ticker = "COIN", side = TradeSide.BUY, quantity = 0.00012345,
                amountCents = 12345L, note = "caffè & tè", source = Source.MANUAL, movementId = null, asset = AssetClass.CRYPTO,
            ),
            TradeEntity(
                id = 3, date = LocalDate.of(2031, 4, 2), ticker = "COIN", side = TradeSide.SELL, quantity = 1.0E-8,
                amountCents = 1L, note = " spaced ", source = Source.IMPORT, movementId = null, asset = AssetClass.CRYPTO,
            ),
            TradeEntity(
                id = 4, date = LocalDate.of(2031, 4, 3), ticker = "SYNTH", side = TradeSide.SELL, quantity = 12.5,
                amountCents = 90000L, note = "", source = Source.IMPORT, movementId = null, asset = AssetClass.STOCK,
            ),
            TradeEntity(
                id = 5, date = LocalDate.of(2031, 4, 4), ticker = "SYNTH", side = TradeSide.BUY, quantity = 3.0,
                amountCents = 3000L, note = "say \"hi\" & 'bye'", source = Source.MANUAL, movementId = null,
                asset = AssetClass.STOCK,
            ),
        ),
        prices = listOf(
            PriceEntity(ticker = "SYNTH", priceCents = 1234L, updated = LocalDate.of(2031, 4, 5)),
            PriceEntity(ticker = "COIN", priceCents = 5L, updated = LocalDate.of(2031, 4, 5)),
        ),
        cryptoTransfers = listOf(
            CryptoTransferEntity(
                id = 1, date = LocalDate.of(2031, 3, 5), amountCents = 100000L, note = "", source = Source.MANUAL,
                movementId = 6,
            ),
            CryptoTransferEntity(
                id = 2, date = LocalDate.of(2031, 3, 6), amountCents = -2500L, note = "Synthetic withdrawal",
                source = Source.IMPORT, movementId = null,
            ),
        ),
        accounts = listOf(
            AccountEntity(store = Store.POSTAL, name = null),
            AccountEntity(store = Store("ACCOUNT_1"), name = "Synthetic savings", closed = true),
            AccountEntity(store = Store("ACCOUNT_2"), name = "Synthetic prepaid"),
        ),
    )

    @Test
    fun roundTripKeepsEveryValue() {
        val data = sample()
        assertEquals(data, readBytes(bytesOf(data)))
    }

    @Test
    fun cashewSourceSurvivesRoundTrip() {
        val data = sample().let { s ->
            s.copy(expenses = s.expenses + ExpenseEntity(
                id = 9, date = LocalDate.of(2031, 3, 9), amountCents = 1250L, description = "Synthetic cashew",
                categoryId = 1, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.CASHEW,
                sourceRef = "Cashew!2", kind = TxKind.EXPENSE,
            ))
        }
        assertEquals(Source.CASHEW, readBytes(bytesOf(data)).expenses.last().source)
    }

    @Test
    fun categoryBudgetSurvivesRoundTrip() {
        val data = sample().let { s ->
            s.copy(categories = s.categories.map { if (it.id == 1L) it.copy(budgetCents = 45_000L) else it })
        }
        val read = readBytes(bytesOf(data))
        assertEquals(45_000L, read.categories.first { it.id == 1L }.budgetCents)
        assertEquals(null, read.categories.first { it.id == 3L }.budgetCents)
    }

    @Test
    fun version5FileWithoutBudgetColumnReadsNoBudget() {
        val data = readBytes(workbook(baseSheets()))
        assertEquals(listOf(null), data.categories.map { it.budgetCents })
    }

    @Test
    fun version6FileWithoutBudgetColumnReadsNoBudget() {
        assertEquals(listOf(null), readBytes(workbook(v6Sheets())).categories.map { it.budgetCents })
    }

    @Test
    fun version7FileWithoutBudgetColumnIsRefused() {
        val sheets = v6Sheets()
        sheets["Backup"] = sheets.getValue("Backup").map { if (it[0] == "databaseVersion") listOf("databaseVersion", 7L) else it }
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets), current = 7) }
    }

    @Test
    fun carriageReturnsSurvive() {
        val data = sample().let { s ->
            s.copy(expenses = s.expenses.map { if (it.id == 1L) it.copy(description = "line1\r\nline2") else it })
        }
        assertEquals(data, readBytes(bytesOf(data)))
    }

    @Test
    fun emptyTablesRoundTrip() {
        val data = BackupData(
            databaseVersion = 6, created = "2031-01-01T00:00:00", appVersion = "1.0.0", categories = emptyList(),
            expenses = emptyList(), rules = emptyList(), trades = emptyList(), prices = emptyList(),
            cryptoTransfers = emptyList(), accounts = emptyList(),
        )
        assertEquals(data, readBytes(bytesOf(data)))
    }

    /** A valid workbook built by hand, one row per table. Failure tests change one part of it. */
    private fun baseSheets(): LinkedHashMap<String, List<List<Any?>>> = linkedMapOf(
        "Backup" to listOf(
            listOf("key", "value"),
            listOf("format", BackupXlsx.FORMAT),
            listOf("backupVersion", 1L),
            listOf("databaseVersion", 5L),
            listOf("appVersion", "1.0.0"),
            listOf("created", "2031-03-07T10:00:00"),
        ),
        "categories" to listOf(listOf("id", "key", "customName", "kind"), listOf(1L, "SYNTH_A", null, "EXPENSE")),
        "expenses" to listOf(
            listOf("id", "date", "amountCents", "description", "categoryId", "store", "method", "source", "sourceRef", "kind"),
            listOf(1L, "2031-01-05", -1200L, "synthetic shop", 1L, "BANK", "DIRECT", "MANUAL", null, "EXPENSE"),
        ),
        "rules" to listOf(listOf("id", "pattern", "categoryId"), listOf(1L, "synthetic", 1L)),
        "trades" to listOf(
            listOf("id", "date", "ticker", "side", "quantity", "amountCents", "note", "source", "movementId", "asset"),
            listOf(1L, "2031-03-03", "SYNTH", "BUY", 2.0, 20000L, "", "MANUAL", null, "STOCK"),
        ),
        "prices" to listOf(listOf("ticker", "priceCents", "updated"), listOf("SYNTH", 1000L, "2031-03-04")),
        "crypto_transfers" to listOf(
            listOf("id", "date", "amountCents", "note", "source", "movementId"),
            listOf(1L, "2031-03-05", 5000L, "", "MANUAL", null),
        ),
    )

    private fun workbook(sheets: Map<String, List<List<Any?>>>): ByteArray {
        val out = ByteArrayOutputStream()
        XlsxWriter.write(out, sheets.map { it.key to it.value })
        return out.toByteArray()
    }

    @Test
    fun handmadeBaseWorkbookIsValid() {
        val data = readBytes(workbook(baseSheets()))
        assertEquals("1.0.0", data.appVersion)
        assertEquals(TxKind.EXPENSE, data.expenses.single().kind)
    }

    @Test
    fun missingBackupSheetIsRefused() {
        val sheets = baseSheets().apply { remove("Backup") }
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun wrongFormatIsRefused() {
        val sheets = baseSheets()
        sheets["Backup"] = sheets.getValue("Backup").map { if (it[0] == "format") listOf("format", "other-app") else it }
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun newerBackupVersionIsRefused() {
        val sheets = baseSheets()
        sheets["Backup"] = sheets.getValue("Backup").map { if (it[0] == "backupVersion") listOf("backupVersion", 2L) else it }
        assertThrows(BackupTooNewException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun databaseVersionHigherThanCurrentIsRefused() {
        val data = sample().copy(databaseVersion = 6)
        assertThrows(BackupTooNewException::class.java) { readBytes(bytesOf(data), current = 5) }
    }

    @Test
    fun missingRequiredColumnIsRefused() {
        val sheets = baseSheets()
        sheets["categories"] = listOf(listOf("id", "customName", "kind"), listOf(1L, null, "EXPENSE"))
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun unknownEnumNameIsRefused() {
        val sheets = baseSheets()
        sheets["expenses"] = listOf(
            listOf("id", "date", "amountCents", "description", "categoryId", "store", "method", "source", "sourceRef", "kind"),
            listOf(1L, "2031-01-05", -1200L, "synthetic shop", 1L, "BANK", "DIRECT", "MANUAL", null, "SPENDING"),
        )
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun badDateIsRefused() {
        val sheets = baseSheets()
        sheets["expenses"] = listOf(
            listOf("id", "date", "amountCents", "description", "categoryId", "store", "method", "source", "sourceRef", "kind"),
            listOf(1L, "05/01/2031", -1200L, "synthetic shop", 1L, "BANK", "DIRECT", "MANUAL", null, "EXPENSE"),
        )
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun duplicateIdIsRefused() {
        val sheets = baseSheets()
        sheets["categories"] = listOf(listOf("id", "key", "customName", "kind"), listOf(1L, "SYNTH_A", null, "EXPENSE"), listOf(1L, "SYNTH_B", null, "EXPENSE"))
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun expenseWithUnknownCategoryIsRefused() {
        val sheets = baseSheets()
        sheets["expenses"] = listOf(
            listOf("id", "date", "amountCents", "description", "categoryId", "store", "method", "source", "sourceRef", "kind"),
            listOf(1L, "2031-01-05", -1200L, "synthetic shop", 99L, "BANK", "DIRECT", "MANUAL", null, "EXPENSE"),
        )
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun tradeWithUnknownMovementIsRefused() {
        val sheets = baseSheets()
        sheets["trades"] = listOf(
            listOf("id", "date", "ticker", "side", "quantity", "amountCents", "note", "source", "movementId", "asset"),
            listOf(1L, "2031-03-03", "SYNTH", "BUY", 2.0, 20000L, "", "MANUAL", 99L, "STOCK"),
        )
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun columnsInAnyOrderAreReadByName() {
        val sheets = baseSheets()
        sheets["expenses"] = listOf(
            listOf("kind", "sourceRef", "source", "method", "store", "categoryId", "description", "amountCents", "date", "id"),
            listOf("EXPENSE", null, "MANUAL", "DIRECT", "BANK", 1L, "synthetic shop", -1200L, "2031-01-05", 1L),
        )
        val expense = readBytes(workbook(sheets)).expenses.single()
        assertEquals(ExpenseEntity(1, LocalDate.of(2031, 1, 5), -1200L, "synthetic shop", 1L, Store.BANK, PaymentMethod.DIRECT, Source.MANUAL, null, TxKind.EXPENSE), expense)
    }

    @Test
    fun missingOptionalAssetColumnGivesStock() {
        val sheets = baseSheets()
        sheets["trades"] = listOf(
            listOf("id", "date", "ticker", "side", "quantity", "amountCents", "note", "source", "movementId"),
            listOf(1L, "2031-03-03", "SYNTH", "SELL", 2.0, 20000L, "", "MANUAL", null),
        )
        assertEquals(AssetClass.STOCK, readBytes(workbook(sheets)).trades.single().asset)
    }

    @Test
    fun missingOptionalKindColumnsGiveDefaults() {
        val sheets = baseSheets()
        sheets["categories"] = listOf(listOf("id", "key", "customName"), listOf(1L, "SYNTH_A", null))
        sheets["expenses"] = listOf(
            listOf("id", "date", "amountCents", "description", "categoryId", "store", "method", "source", "sourceRef"),
            listOf(1L, "2031-01-05", -1200L, "synthetic shop", 1L, "BANK", "DIRECT", "MANUAL", null),
        )
        val data = readBytes(workbook(sheets))
        assertEquals(CategoryKind.EXPENSE, data.categories.single().kind)
        assertEquals(TxKind.EXPENSE, data.expenses.single().kind)
    }

    @Test
    fun emptyRequiredTextCellIsEmptyString() {
        val sheets = baseSheets()
        sheets["rules"] = listOf(listOf("id", "pattern", "categoryId"), listOf(1L, null, 1L))
        assertEquals("", readBytes(workbook(sheets)).rules.single().pattern)
    }

    private val expenseHeader = listOf(
        "id", "date", "amountCents", "description", "categoryId", "store", "method", "source", "sourceRef", "kind", "peerId",
    )

    /** A version 6 workbook: the accounts sheet and the peerId column are required. */
    private fun v6Sheets(): LinkedHashMap<String, List<List<Any?>>> {
        val sheets = baseSheets()
        sheets["Backup"] = sheets.getValue("Backup").map { if (it[0] == "databaseVersion") listOf("databaseVersion", 6L) else it }
        sheets["expenses"] = listOf(expenseHeader, listOf(1L, "2031-01-05", -1200L, "synthetic shop", 1L, "BANK", "DIRECT", "MANUAL", null, "EXPENSE", null))
        sheets["accounts"] = listOf(listOf("store", "name", "closed"), listOf("ACCOUNT_1", "Synthetic", 0L))
        return sheets
    }

    @Test
    fun version5FileWithPostalRowsGetsThePostalAccount() {
        val sheets = baseSheets()
        sheets["expenses"] = listOf(
            listOf("id", "date", "amountCents", "description", "categoryId", "store", "method", "source", "sourceRef", "kind"),
            listOf(1L, "2031-01-05", -1200L, "synthetic shop", 1L, "POSTAL", "DIRECT", "MANUAL", null, "EXPENSE"),
        )
        val data = readBytes(workbook(sheets))
        assertEquals(listOf(AccountEntity(Store.POSTAL, null)), data.accounts)
        assertEquals(null, data.expenses.single().peerId)
    }

    @Test
    fun version5FileWithoutPostalRowsHasNoAccounts() {
        assertEquals(emptyList<AccountEntity>(), readBytes(workbook(baseSheets())).accounts)
    }

    @Test
    fun version6FileWithoutAccountsSheetIsRefused() {
        val sheets = v6Sheets().apply { remove("accounts") }
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun version6FileWithoutPeerIdColumnIsRefused() {
        val sheets = v6Sheets()
        sheets["expenses"] = listOf(expenseHeader.dropLast(1), listOf(1L, "2031-01-05", -1200L, "synthetic shop", 1L, "BANK", "DIRECT", "MANUAL", null, "EXPENSE"))
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun version6FileReadsItsAccounts() {
        assertEquals(listOf(AccountEntity(Store("ACCOUNT_1"), "Synthetic", closed = false)), readBytes(workbook(v6Sheets())).accounts)
    }

    @Test
    fun expenseInUnknownAccountIsRefused() {
        val sheets = v6Sheets()
        sheets["expenses"] = listOf(expenseHeader, listOf(1L, "2031-01-05", -1200L, "synthetic shop", 1L, "ACCOUNT_9", "DIRECT", "MANUAL", null, "EXPENSE", null))
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun duplicateAccountKeyIsRefused() {
        val sheets = v6Sheets()
        sheets["accounts"] = listOf(listOf("store", "name", "closed"), listOf("ACCOUNT_1", "A", 0L), listOf("ACCOUNT_1", "B", 0L))
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun blankAccountKeyIsRefused() {
        val sheets = v6Sheets()
        sheets["accounts"] = listOf(listOf("store", "name", "closed"), listOf(null, "A", 0L))
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun bankOrCashAsAccountKeyIsRefused() {
        for (key in listOf("BANK", "CASH")) {
            val sheets = v6Sheets()
            sheets["accounts"] = listOf(listOf("store", "name", "closed"), listOf(key, "A", 0L))
            assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
        }
    }

    @Test
    fun closedOtherThanZeroOrOneIsRefused() {
        val sheets = v6Sheets()
        sheets["accounts"] = listOf(listOf("store", "name", "closed"), listOf("ACCOUNT_1", "A", 2L))
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun peerIdWithoutBackLinkIsRefused() {
        val sheets = v6Sheets()
        sheets["expenses"] = listOf(
            expenseHeader,
            listOf(1L, "2031-01-05", -1200L, "synthetic move", null, "BANK", "DIRECT", "MANUAL", null, "TRANSFER", 2L),
            listOf(2L, "2031-01-05", 1200L, "synthetic move", null, "ACCOUNT_1", "DIRECT", "MANUAL", null, "TRANSFER", null),
        )
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun peerIdOfItsOwnRowIsRefused() {
        val sheets = v6Sheets()
        sheets["expenses"] = listOf(
            expenseHeader,
            listOf(1L, "2031-01-05", -1200L, "synthetic move", null, "BANK", "DIRECT", "MANUAL", null, "TRANSFER", 1L),
        )
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }

    @Test
    fun peerIdOfMissingRowIsRefused() {
        val sheets = v6Sheets()
        sheets["expenses"] = listOf(
            expenseHeader,
            listOf(1L, "2031-01-05", -1200L, "synthetic move", null, "BANK", "DIRECT", "MANUAL", null, "TRANSFER", 9L),
        )
        assertThrows(BackupFormatException::class.java) { readBytes(workbook(sheets)) }
    }
}
