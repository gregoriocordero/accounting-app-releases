package app.accounting.backup

import app.accounting.data.AccountCurrencyEntity
import app.accounting.data.AccountEntity
import app.accounting.data.CURRENCY_CODE
import app.accounting.data.CategoryEntity
import app.accounting.data.CryptoTransferEntity
import app.accounting.data.CurrencyEntity
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotEntity
import app.accounting.data.PotMoveEntity
import app.accounting.data.PriceEntity
import app.accounting.data.RateEntity
import app.accounting.data.RuleEntity
import app.accounting.data.TradeEntity
import app.accounting.data.moneyProblem
import app.accounting.importer.Sheet
import app.accounting.importer.XlsxReader
import app.accounting.model.AssetClass
import app.accounting.model.DEFAULT_MAIN_CURRENCY
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.CategoryKind
import app.accounting.model.TxKind
import java.io.InputStream
import java.io.OutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.math.abs
import kotlin.math.floor

/** Every table of the app, as stored in the database. */
data class BackupData(
    val databaseVersion: Int,
    val created: String,
    val appVersion: String,
    val categories: List<CategoryEntity>,
    val expenses: List<ExpenseEntity>,
    val rules: List<RuleEntity>,
    val trades: List<TradeEntity>,
    val prices: List<PriceEntity>,
    val cryptoTransfers: List<CryptoTransferEntity>,
    val accounts: List<AccountEntity>,
    val currencies: List<CurrencyEntity> = emptyList(),
    val accountCurrencies: List<AccountCurrencyEntity> = emptyList(),
    val rates: List<RateEntity> = emptyList(),
    val pots: List<PotEntity> = emptyList(),
    val potMoves: List<PotMoveEntity> = emptyList(),
)

/** The file is not a backup this app can restore. The message is for logs and tests. */
open class BackupFormatException(message: String) : IllegalArgumentException(message)

/** The file comes from a newer app (backup format or database) than this one: update the app first. */
class BackupTooNewException(message: String) : BackupFormatException(message)

/**
 * Backup file: one xlsx with a `Backup` sheet (key/value) and one sheet per table, named like the Room table.
 * Row 1 of a table sheet is the header (the entity property names); columns are found by name.
 */
object BackupXlsx {
    const val FORMAT = "accounting-backup"
    const val BACKUP_VERSION = 1

    private const val BACKUP_SHEET = "Backup"
    private const val CATEGORIES = "categories"
    private const val EXPENSES = "expenses"
    private const val RULES = "rules"
    private const val TRADES = "trades"
    private const val PRICES = "prices"
    private const val CRYPTO_TRANSFERS = "crypto_transfers"
    private const val ACCOUNTS = "accounts"
    private const val ACCOUNT_CURRENCIES = "account_currencies"
    private const val CURRENCIES = "currencies"
    private const val RATES = "rates"
    private const val POTS = "pots"
    private const val POT_MOVES = "pot_moves"

    /** Database version that added the accounts table and expenses.peerId. */
    private const val ACCOUNTS_DATABASE_VERSION = 6

    /** Database version that added categories.budgetCents. */
    private const val BUDGET_DATABASE_VERSION = 7

    /** Database version that added the currency columns and the account_currencies, currencies and rates sheets. */
    private const val CURRENCY_DATABASE_VERSION = 8

    /** Database version that added the pots and pot_moves sheets and expenses.potId and potCents. */
    private const val POTS_DATABASE_VERSION = 9

    /** Writes the backup to [out]. Does not close [out]. */
    fun write(out: OutputStream, data: BackupData) {
        val backup = listOf(
            listOf("key", "value"),
            listOf("format", FORMAT),
            listOf("backupVersion", BACKUP_VERSION),
            listOf("databaseVersion", data.databaseVersion),
            listOf("appVersion", data.appVersion),
            listOf("created", data.created),
        )
        val categories = listOf(listOf<Any?>("id", "key", "customName", "kind", "budgetCents")) + data.categories.map {
            listOf(it.id, it.key, it.customName, it.kind.name, it.budgetCents)
        }
        val expenses = listOf(
            listOf<Any?>(
                "id", "date", "amountCents", "description", "categoryId", "store", "method", "source", "sourceRef", "kind", "peerId",
                "currency", "nativeCents", "rateState", "potId", "potCents",
            ),
        ) + data.expenses.map {
            listOf(
                it.id, it.date.toString(), it.amountCents, it.description, it.categoryId, it.store.name,
                it.method.name, it.source.name, it.sourceRef, it.kind.name, it.peerId,
                it.currency, it.nativeCents, it.rateState?.name, it.potId, it.potCents,
            )
        }
        val rules = listOf(listOf<Any?>("id", "pattern", "categoryId")) + data.rules.map {
            listOf(it.id, it.pattern, it.categoryId)
        }
        val trades = listOf(
            listOf<Any?>(
                "id", "date", "ticker", "side", "quantity", "amountCents", "note", "source", "movementId", "asset",
                "currency", "nativeCents", "rateState",
            ),
        ) + data.trades.map {
            listOf(
                it.id, it.date.toString(), it.ticker, it.side.name, it.quantity, it.amountCents, it.note,
                it.source.name, it.movementId, it.asset.name, it.currency, it.nativeCents, it.rateState?.name,
            )
        }
        val prices = listOf(listOf<Any?>("ticker", "priceCents", "updated")) + data.prices.map {
            listOf(it.ticker, it.priceCents, it.updated.toString())
        }
        val cryptoTransfers = listOf(
            listOf<Any?>("id", "date", "amountCents", "note", "source", "movementId", "currency", "nativeCents", "rateState"),
        ) + data.cryptoTransfers.map {
            listOf(it.id, it.date.toString(), it.amountCents, it.note, it.source.name, it.movementId, it.currency, it.nativeCents, it.rateState?.name)
        }
        val accounts = listOf(listOf<Any?>("store", "name", "closed")) + data.accounts.map {
            listOf(it.store.name, it.name, if (it.closed) 1 else 0)
        }
        val accountCurrencies = listOf(listOf<Any?>("store", "currency", "position")) + data.accountCurrencies.map {
            listOf(it.store.name, it.currency, it.position)
        }
        val currencies = listOf(listOf<Any?>("code", "main", "ratesThrough")) + data.currencies.map {
            listOf(it.code, if (it.main) 1 else 0, it.ratesThrough?.toString())
        }
        val rates = listOf(listOf<Any?>("currency", "date", "perUsd")) + data.rates.map {
            listOf(it.currency, it.date.toString(), it.perUsd)
        }
        val pots = listOf(listOf<Any?>("id", "name")) + data.pots.map { listOf(it.id, it.name) }
        val potMoves = listOf(listOf<Any?>("id", "potId", "date", "cents", "store", "currency")) + data.potMoves.map {
            listOf(it.id, it.potId, it.date.toString(), it.cents, it.store.name, it.currency)
        }
        XlsxWriter.write(
            out,
            listOf(
                BACKUP_SHEET to backup,
                CATEGORIES to categories,
                EXPENSES to expenses,
                RULES to rules,
                TRADES to trades,
                PRICES to prices,
                CRYPTO_TRANSFERS to cryptoTransfers,
                ACCOUNTS to accounts,
                ACCOUNT_CURRENCIES to accountCurrencies,
                CURRENCIES to currencies,
                RATES to rates,
                POTS to pots,
                POT_MOVES to potMoves,
            ),
        )
    }

    /**
     * Reads a backup. Throws [BackupFormatException] for any file that is not a complete, consistent backup
     * or that comes from a newer database than [currentDatabaseVersion].
     */
    fun read(input: InputStream, currentDatabaseVersion: Int): BackupData {
        val workbook = try {
            XlsxReader.read(input)
        } catch (e: IllegalArgumentException) {
            throw BackupFormatException("Not a readable backup file: ${e.message}")
        }
        val sheets = workbook.sheets.associateBy { it.name }

        val backupSheet = sheets[BACKUP_SHEET] ?: throw BackupFormatException("Sheet '$BACKUP_SHEET' is missing")
        val info = backupInfo(backupSheet)
        val format = info.text("format")
        if (format != FORMAT) throw BackupFormatException("Sheet '$BACKUP_SHEET' row ${info.row("format")}: not an accounting backup")
        val backupVersion = info.long("backupVersion")
        if (backupVersion > BACKUP_VERSION) {
            throw BackupTooNewException("Backup version $backupVersion is newer than $BACKUP_VERSION")
        }
        val databaseVersion = info.long("databaseVersion")
        if (databaseVersion > currentDatabaseVersion) {
            throw BackupTooNewException("Backup from database version $databaseVersion is newer than $currentDatabaseVersion")
        }

        val categories = table(sheets, CATEGORIES, "id", "key", "customName")
        // Before version 7 there is no budgetCents column: such files read as no budget.
        val fromV7 = databaseVersion >= BUDGET_DATABASE_VERSION
        val categoryRows = categories.rows { r ->
            CategoryEntity(
                id = categories.long(r, "id"),
                key = categories.nullableText(r, "key"),
                customName = categories.nullableText(r, "customName"),
                kind = categories.choice(r, "kind", CategoryKind.values(), CategoryKind.EXPENSE),
                budgetCents = when {
                    categories.has("budgetCents") -> categories.nullableLong(r, "budgetCents")
                    fromV7 -> throw BackupFormatException("Sheet '$CATEGORIES': required column 'budgetCents' is missing")
                    else -> null
                },
            )
        }
        // Before version 6 there is no accounts sheet and no peerId column; they are optional for those files only.
        val fromV6 = databaseVersion >= ACCOUNTS_DATABASE_VERSION
        // Before version 8 there are no currency columns or sheets: every row is in the main currency.
        val fromV8 = databaseVersion >= CURRENCY_DATABASE_VERSION
        // Before version 9 there are no pots: the sheets are optional and the expense columns are missing.
        val fromV9 = databaseVersion >= POTS_DATABASE_VERSION
        val expenses = table(
            sheets, EXPENSES, "id", "date", "amountCents", "description", "categoryId", "store", "method", "source",
            "sourceRef",
        )
        val expenseRows = expenses.rows { r ->
            val money = expenses.money(r, fromV8)
            ExpenseEntity(
                id = expenses.long(r, "id"),
                date = expenses.date(r, "date"),
                amountCents = expenses.long(r, "amountCents"),
                description = expenses.text(r, "description"),
                categoryId = expenses.nullableLong(r, "categoryId"),
                store = Store(expenses.text(r, "store")),
                method = expenses.choice(r, "method", PaymentMethod.values()),
                source = expenses.choice(r, "source", Source.values()),
                sourceRef = expenses.nullableText(r, "sourceRef"),
                kind = expenses.choice(r, "kind", TxKind.values(), TxKind.EXPENSE),
                peerId = when {
                    expenses.has("peerId") -> expenses.nullableLong(r, "peerId")
                    fromV6 -> throw BackupFormatException("Sheet '$EXPENSES': required column 'peerId' is missing")
                    else -> null
                },
                currency = money.currency,
                nativeCents = money.nativeCents,
                rateState = money.rateState,
                potId = when {
                    expenses.has("potId") -> expenses.nullableLong(r, "potId")
                    fromV9 -> throw BackupFormatException("Sheet '$EXPENSES': required column 'potId' is missing")
                    else -> null
                },
                potCents = when {
                    expenses.has("potCents") -> expenses.nullableLong(r, "potCents")
                    fromV9 -> throw BackupFormatException("Sheet '$EXPENSES': required column 'potCents' is missing")
                    else -> null
                },
            )
        }
        val rules = table(sheets, RULES, "id", "pattern", "categoryId")
        val ruleRows = rules.rows { r ->
            RuleEntity(
                id = rules.long(r, "id"),
                pattern = rules.text(r, "pattern"),
                categoryId = rules.nullableLong(r, "categoryId"),
            )
        }
        val trades = table(
            sheets, TRADES, "id", "date", "ticker", "side", "quantity", "amountCents", "note", "source", "movementId",
        )
        val tradeRows = trades.rows { r ->
            val money = trades.money(r, fromV8)
            TradeEntity(
                id = trades.long(r, "id"),
                date = trades.date(r, "date"),
                ticker = trades.text(r, "ticker"),
                side = trades.choice(r, "side", TradeSide.values()),
                quantity = trades.double(r, "quantity"),
                amountCents = trades.long(r, "amountCents"),
                note = trades.text(r, "note"),
                source = trades.choice(r, "source", Source.values()),
                movementId = trades.nullableLong(r, "movementId"),
                asset = trades.choice(r, "asset", AssetClass.values(), AssetClass.STOCK),
                currency = money.currency,
                nativeCents = money.nativeCents,
                rateState = money.rateState,
            )
        }
        val prices = table(sheets, PRICES, "ticker", "priceCents", "updated")
        val priceRows = prices.rows { r ->
            PriceEntity(
                ticker = prices.text(r, "ticker"),
                priceCents = prices.long(r, "priceCents"),
                updated = prices.date(r, "updated"),
            )
        }
        val cryptoTransfers = table(sheets, CRYPTO_TRANSFERS, "id", "date", "amountCents", "note", "source", "movementId")
        val cryptoRows = cryptoTransfers.rows { r ->
            val money = cryptoTransfers.money(r, fromV8)
            CryptoTransferEntity(
                id = cryptoTransfers.long(r, "id"),
                date = cryptoTransfers.date(r, "date"),
                amountCents = cryptoTransfers.long(r, "amountCents"),
                note = cryptoTransfers.text(r, "note"),
                source = cryptoTransfers.choice(r, "source", Source.values()),
                movementId = cryptoTransfers.nullableLong(r, "movementId"),
                currency = money.currency,
                nativeCents = money.nativeCents,
                rateState = money.rateState,
            )
        }

        val accountRows = accountsOf(sheets, fromV6, expenseRows.map { it.second.store })
        val currencyRows = optionalTable(sheets, CURRENCIES, fromV8, "code", "main", "ratesThrough")?.let { currencies ->
            currencies.rows { r ->
                CurrencyEntity(
                    code = currencies.code(r, "code"),
                    main = currencies.flag(r, "main"),
                    ratesThrough = currencies.nullableDate(r, "ratesThrough"),
                )
            }
        }.orEmpty()
        val accountCurrencyRows = optionalTable(sheets, ACCOUNT_CURRENCIES, fromV8, "store", "currency", "position")?.let { rows ->
            rows.rows { r ->
                AccountCurrencyEntity(
                    store = Store(rows.text(r, "store")),
                    currency = rows.code(r, "currency"),
                    position = rows.long(r, "position").toInt(),
                )
            }
        }.orEmpty()
        val rateRows = optionalTable(sheets, RATES, fromV8, "currency", "date", "perUsd")?.let { rows ->
            rows.rows { r ->
                RateEntity(
                    currency = rows.code(r, "currency"),
                    date = rows.date(r, "date"),
                    perUsd = rows.positive(r, "perUsd"),
                )
            }
        }.orEmpty()

        val potRows = optionalTable(sheets, POTS, fromV9, "id", "name")?.let { pots ->
            pots.rows { r -> PotEntity(id = pots.long(r, "id"), name = pots.text(r, "name")) }
        }.orEmpty()
        val potMoveRows = optionalTable(sheets, POT_MOVES, fromV9, "id", "potId", "date", "cents", "store", "currency")?.let { moves ->
            moves.rows { r ->
                PotMoveEntity(
                    id = moves.long(r, "id"),
                    potId = moves.long(r, "potId"),
                    date = moves.date(r, "date"),
                    cents = moves.long(r, "cents"),
                    store = Store(moves.text(r, "store")),
                    currency = moves.code(r, "currency"),
                )
            }
        }.orEmpty()

        // Integrity: ids unique, references point to rows of the file.
        val categoryIds = unique(categories.name, categoryRows, "id") { it.id }
        val expenseIds = unique(expenses.name, expenseRows, "id") { it.id }
        unique(rules.name, ruleRows, "id") { it.id }
        unique(trades.name, tradeRows, "id") { it.id }
        unique(cryptoTransfers.name, cryptoRows, "id") { it.id }
        unique(prices.name, priceRows, "ticker") { it.ticker }
        unique(CURRENCIES, currencyRows, "code") { it.code }
        if (currencyRows.count { it.second.main } > 1) throw BackupFormatException("Sheet '$CURRENCIES': more than one main currency")
        unique(ACCOUNT_CURRENCIES, accountCurrencyRows, "store, currency") { it.store to it.currency }
        unique(RATES, rateRows, "currency, date") { it.currency to it.date }
        val potIds = unique(POTS, potRows, "id") { it.id }
        unique(POT_MOVES, potMoveRows, "id") { it.id }
        potMoveRows.forEach { (r, m) ->
            if (m.potId !in potIds) throw BackupFormatException("Sheet '$POT_MOVES' row $r, column 'potId': no pot with id ${m.potId}")
            if (m.cents == 0L) throw BackupFormatException("Sheet '$POT_MOVES' row $r, column 'cents': a move cannot be zero")
        }
        expenseRows.forEach { (r, e) ->
            if ((e.potId == null) != (e.potCents == null)) {
                throw BackupFormatException("Sheet '$EXPENSES' row $r, columns 'potId' and 'potCents': set both or none")
            }
            val pot = e.potId ?: return@forEach
            if (pot !in potIds) throw BackupFormatException("Sheet '$EXPENSES' row $r, column 'potId': no pot with id $pot")
            val cents = e.potCents ?: return@forEach
            if (cents <= 0L || cents > (e.nativeCents ?: e.amountCents)) {
                throw BackupFormatException("Sheet '$EXPENSES' row $r, column 'potCents': not between 1 and the amount ($cents)")
            }
        }
        val main = currencyRows.firstOrNull { it.second.main }?.second?.code ?: DEFAULT_MAIN_CURRENCY
        expenseRows.forEach { (r, e) -> moneyCheck(EXPENSES, r, main, e.currency, e.nativeCents, e.rateState, e.amountCents) }
        tradeRows.forEach { (r, t) -> moneyCheck(TRADES, r, main, t.currency, t.nativeCents, t.rateState, t.amountCents) }
        cryptoRows.forEach { (r, c) -> moneyCheck(CRYPTO_TRANSFERS, r, main, c.currency, c.nativeCents, c.rateState, c.amountCents) }
        expenseRows.forEach { (r, e) -> reference(expenses, r, "categoryId", e.categoryId, categoryIds, "category") }
        ruleRows.forEach { (r, rule) -> reference(rules, r, "categoryId", rule.categoryId, categoryIds, "category") }
        tradeRows.forEach { (r, t) -> reference(trades, r, "movementId", t.movementId, expenseIds, "expense") }
        cryptoRows.forEach { (r, c) -> reference(cryptoTransfers, r, "movementId", c.movementId, expenseIds, "expense") }
        val accountStores = accountRows.map { it.store }.toSet() + setOf(Store.BANK, Store.CASH)
        expenseRows.forEach { (r, e) ->
            if (e.store !in accountStores) {
                throw BackupFormatException("Sheet '$EXPENSES' row $r, column 'store': no account '${e.store.name}'")
            }
        }
        val peers = expenseRows.associate { (r, e) -> e.id to (r to e.peerId) }
        expenseRows.forEach { (r, e) ->
            val peer = e.peerId ?: return@forEach
            if (peer == e.id) throw BackupFormatException("Sheet '$EXPENSES' row $r, column 'peerId': points to its own row")
            val (peerRow, back) = peers[peer]
                ?: throw BackupFormatException("Sheet '$EXPENSES' row $r, column 'peerId': no expense with id $peer")
            if (back != e.id) throw BackupFormatException("Sheet '$EXPENSES' row $peerRow, column 'peerId': does not point back to ${e.id}")
        }

        return BackupData(
            databaseVersion = databaseVersion.toInt(),
            created = info.text("created"),
            appVersion = info.text("appVersion"),
            categories = categoryRows.map { it.second },
            expenses = expenseRows.map { it.second },
            rules = ruleRows.map { it.second },
            trades = tradeRows.map { it.second },
            prices = priceRows.map { it.second },
            cryptoTransfers = cryptoRows.map { it.second },
            accounts = accountRows,
            currencies = currencyRows.map { it.second },
            accountCurrencies = accountCurrencyRows.map { it.second },
            rates = rateRows.map { it.second },
            pots = potRows.map { it.second },
            potMoves = potMoveRows.map { it.second },
        )
    }

    /** Refuses money fields that break the invariant of [moneyProblem], naming the row. */
    private fun moneyCheck(sheet: String, row: Int, main: String, currency: String?, nativeCents: Long?, rateState: RateState?, amountCents: Long) {
        moneyProblem(main, currency, nativeCents, rateState, amountCents)?.let { throw BackupFormatException("Sheet '$sheet' row $row: $it") }
    }

    /** A sheet required from database version 8 on; in older files a missing sheet means no rows. */
    private fun optionalTable(sheets: Map<String, Sheet>, name: String, required: Boolean, vararg columns: String): Table? =
        if (required) table(sheets, name, *columns) else sheets[name]?.let { Table(name, it, columns.toList()) }

    /**
     * The accounts of the file. A file before version 6 without the sheet has the postal account only if an expense
     * uses it. Keys must be unique, not blank, and not bank or cash.
     */
    private fun accountsOf(sheets: Map<String, Sheet>, fromV6: Boolean, stores: List<Store>): List<AccountEntity> {
        if (!fromV6 && sheets[ACCOUNTS] == null) {
            return if (Store.POSTAL in stores) listOf(AccountEntity(Store.POSTAL, null)) else emptyList()
        }
        val accounts = table(sheets, ACCOUNTS, "store", "name", "closed")
        val rows = accounts.rows { r ->
            AccountEntity(
                store = Store(accounts.text(r, "store")),
                name = accounts.nullableText(r, "name"),
                closed = when (val value = accounts.long(r, "closed")) {
                    0L -> false
                    1L -> true
                    else -> throw BackupFormatException("Sheet '$ACCOUNTS' column 'closed': not 0 or 1 ($value)")
                },
            )
        }
        unique(ACCOUNTS, rows, "store") { it.store }
        rows.forEach { (r, a) ->
            if (a.store.name.isBlank() || a.store == Store.BANK || a.store == Store.CASH) {
                throw BackupFormatException("Sheet '$ACCOUNTS' row $r, column 'store': not an account key '${a.store.name}'")
            }
        }
        return rows.map { it.second }
    }

    /** Key/value cells of the Backup sheet (keys in column A, values in column B). */
    private fun backupInfo(sheet: Sheet): Info {
        val entries = HashMap<String, Pair<Int, Any?>>()
        for (row in sheet.rows.keys.sorted()) {
            val key = (sheet.cell(row, 1) as? String)?.trim() ?: continue
            if (entries.put(key, row to sheet.cell(row, 2)) != null) {
                throw BackupFormatException("Sheet '$BACKUP_SHEET' row $row: duplicate key '$key'")
            }
        }
        return Info(entries)
    }

    private class Info(private val entries: Map<String, Pair<Int, Any?>>) {
        private fun cell(key: String): Pair<Int, Any?> = entries[key]
            ?: throw BackupFormatException("Sheet '$BACKUP_SHEET': key '$key' is missing")

        fun row(key: String): Int = cell(key).first
        fun text(key: String): String {
            val (row, value) = cell(key)
            return textOf("sheet '$BACKUP_SHEET' row $row, key '$key'", value)
                ?: throw BackupFormatException("Sheet '$BACKUP_SHEET' row $row: '$key' is empty")
        }
        fun long(key: String): Long {
            val (row, value) = cell(key)
            return longOf("sheet '$BACKUP_SHEET' row $row, key '$key'", value)
        }
    }

    /** The currency columns of one row; a null currency is the main currency. */
    private class MoneyFields(val currency: String?, val nativeCents: Long?, val rateState: RateState?)

    private fun table(sheets: Map<String, Sheet>, name: String, vararg columns: String): Table {
        val sheet = sheets[name] ?: throw BackupFormatException("Sheet '$name' is missing")
        return Table(name, sheet, columns.toList())
    }

    /** Rows of one table sheet, with its columns found by header name. */
    private class Table(val name: String, private val sheet: Sheet, required: List<String>) {
        private val columns: Map<String, Int>
        private val dataRows: List<Int>

        init {
            val header = sheet.rows[1].orEmpty()
            val found = HashMap<String, Int>()
            for (col in header.keys.sorted()) {
                val text = (header.getValue(col) as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                if (found.put(text, col) != null) throw BackupFormatException("Sheet '$name' row 1: duplicate column '$text'")
            }
            columns = found
            for (column in required) {
                if (!found.containsKey(column)) throw BackupFormatException("Sheet '$name': required column '$column' is missing")
            }
            dataRows = sheet.rows.keys.sorted().filter { row ->
                row > 1 && sheet.rows.getValue(row).values.any { it !is String || it.isNotBlank() }
            }
        }

        /** Builds one entity per data row; each result is paired with its row number. */
        fun <T> rows(build: (Int) -> T): List<Pair<Int, T>> = dataRows.map { it to build(it) }

        fun has(column: String): Boolean = columns.containsKey(column)

        private fun raw(row: Int, column: String): Any? {
            val col = columns[column] ?: throw BackupFormatException("Sheet '$name': required column '$column' is missing")
            return sheet.cell(row, col)
        }

        private fun location(row: Int, column: String) = "sheet '$name' row $row, column '$column'"

        fun long(row: Int, column: String): Long = longOf(location(row, column), raw(row, column))

        fun nullableLong(row: Int, column: String): Long? {
            val value = raw(row, column) ?: return null
            return longOf(location(row, column), value)
        }

        fun double(row: Int, column: String): Double = doubleOf(location(row, column), raw(row, column))

        /** Non-null text: an empty cell is "". */
        fun text(row: Int, column: String): String = textOf(location(row, column), raw(row, column)) ?: ""

        fun nullableText(row: Int, column: String): String? = textOf(location(row, column), raw(row, column))

        fun nullableDate(row: Int, column: String): LocalDate? = if (raw(row, column) == null) null else date(row, column)

        /** Optional enum cell: an empty cell is null. */
        fun <E : Enum<E>> nullableChoice(row: Int, column: String, values: Array<E>): E? {
            val text = nullableText(row, column)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return values.firstOrNull { it.name == text } ?: throw BackupFormatException("${location(row, column)}: unknown value '$text'")
        }

        /** Currency code: three uppercase letters. */
        fun code(row: Int, column: String): String {
            val text = text(row, column)
            if (!CURRENCY_CODE.matches(text)) throw BackupFormatException("${location(row, column)}: not a currency code '$text'")
            return text
        }

        /** 0 or 1. */
        fun flag(row: Int, column: String): Boolean = when (val value = long(row, column)) {
            0L -> false
            1L -> true
            else -> throw BackupFormatException("${location(row, column)}: not 0 or 1 ($value)")
        }

        fun positive(row: Int, column: String): Double {
            val value = double(row, column)
            if (value <= 0.0) throw BackupFormatException("${location(row, column)}: not a positive rate ($value)")
            return value
        }

        /** The currency columns of a row (see [MoneyFields]). */
        fun money(row: Int, fromV8: Boolean): MoneyFields {
            if (!has("currency")) {
                if (fromV8) throw BackupFormatException("Sheet '$name': required column 'currency' is missing")
                return MoneyFields(null, null, null)
            }
            return MoneyFields(
                currency = nullableText(row, "currency"),
                nativeCents = nullableLong(row, "nativeCents"),
                rateState = nullableChoice(row, "rateState", RateState.values()),
            )
        }

        fun date(row: Int, column: String): LocalDate {
            val where = location(row, column)
            val text = (raw(row, column) as? String)?.trim()
                ?: throw BackupFormatException("$where: expected a date as text yyyy-MM-dd")
            return try {
                LocalDate.parse(text)
            } catch (e: DateTimeParseException) {
                throw BackupFormatException("$where: invalid date '$text'")
            }
        }

        /** An optional column (missing from the sheet) takes [default]; a present column must hold a value. */
        fun <E : Enum<E>> choice(row: Int, column: String, values: Array<E>, default: E? = null): E {
            if (default != null && !columns.containsKey(column)) return default
            val where = location(row, column)
            val text = (raw(row, column) as? String)?.trim()
                ?: throw BackupFormatException("$where: expected one of ${values.joinToString { it.name }}")
            return values.firstOrNull { it.name == text }
                ?: throw BackupFormatException("$where: unknown value '$text'")
        }
    }

    private fun longOf(where: String, value: Any?): Long = when (value) {
        is Double -> if (value.isFinite() && value == floor(value) && abs(value) < 9.0E18) {
            value.toLong()
        } else {
            throw BackupFormatException("$where: not a whole number ($value)")
        }
        is String -> value.trim().toLongOrNull() ?: throw BackupFormatException("$where: not a whole number '$value'")
        null -> throw BackupFormatException("$where: empty cell, a number is required")
        else -> throw BackupFormatException("$where: not a number")
    }

    private fun doubleOf(where: String, value: Any?): Double {
        val number = when (value) {
            is Double -> value
            is String -> value.trim().toDoubleOrNull()
            else -> null
        }
        return number?.takeIf { it.isFinite() } ?: throw BackupFormatException("$where: not a number ($value)")
    }

    /** Text cell as text (a number cell becomes its plain text); null for an empty cell. */
    private fun textOf(where: String, value: Any?): String? = when (value) {
        null -> null
        is String -> value
        is Double -> BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
        else -> throw BackupFormatException("$where: not text")
    }

    /** Returns the ids of [rows] keyed by [id]; fails on a repeated value. */
    private fun <T> unique(table: String, rows: List<Pair<Int, T>>, column: String, id: (T) -> Any): Set<Any> {
        val seen = HashSet<Any>()
        for ((row, item) in rows) {
            val key = id(item)
            if (!seen.add(key)) throw BackupFormatException("Sheet '$table' row $row, column '$column': duplicate value $key")
        }
        return seen
    }

    private fun reference(table: Table, row: Int, column: String, target: Long?, ids: Set<Any>, what: String) {
        if (target != null && target !in ids) {
            throw BackupFormatException("Sheet '${table.name}' row $row, column '$column': no $what with id $target")
        }
    }
}
