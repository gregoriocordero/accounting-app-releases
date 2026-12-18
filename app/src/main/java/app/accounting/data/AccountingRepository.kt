package app.accounting.data

import androidx.room.withTransaction
import app.accounting.backup.BackupData
import app.accounting.importer.CashewRow
import app.accounting.importer.ImportedExpense
import app.accounting.importer.Rule
import app.accounting.model.AssetClass
import app.accounting.model.CategoryKind
import app.accounting.model.CryptoCash
import app.accounting.model.CryptoTransfer
import app.accounting.model.DEFAULT_CATEGORY_KEYS
import app.accounting.model.DEFAULT_INCOME_CATEGORY_KEYS
import app.accounting.model.INVESTMENT_INCOME_CATEGORY_KEY
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.Holding
import app.accounting.model.PortfolioTotals
import app.accounting.model.SaleGain
import app.accounting.model.saleGains
import app.accounting.model.otherInvestmentKind
import app.accounting.model.TRANSFER_RULE_TARGET
import app.accounting.model.Trade
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import app.accounting.model.computeHoldings
import app.accounting.model.cryptoCash
import app.accounting.model.portfolioTotals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** A sale's realized gain and the store of its account movement (null when the trade has none). */
data class SaleGainRow(val gain: SaleGain, val store: Store?)

/** Stored description of the account movement of a crypto deposit or withdrawal. */
private const val CRYPTO_MOVEMENT_TEXT = "Crypto"

/** Longest name of an account the user adds (after trimming). */
const val MAX_ACCOUNT_NAME = 30

/** A transfer between two accounts, as the form shows it: money leaves [from] and enters [to]. */
data class AccountTransfer(val date: LocalDate, val amountCents: Long, val description: String, val from: Store, val to: Store)

class AccountingRepository(private val db: AppDatabase) {
    private val categoryDao = db.categoryDao()
    private val expenseDao = db.expenseDao()
    private val ruleDao = db.ruleDao()
    private val tradeDao = db.tradeDao()
    private val priceDao = db.priceDao()
    private val cryptoTransferDao = db.cryptoTransferDao()
    private val accountDao = db.accountDao()

    /** Inserts the default categories only into an empty table: a deleted default stays deleted. */
    suspend fun ensureDefaultCategories() = db.withTransaction {
        if (categoryDao.getAll().isEmpty()) {
            categoryDao.insertAll(
                DEFAULT_CATEGORY_KEYS.map { CategoryEntity(key = it, customName = null, kind = CategoryKind.EXPENSE) } +
                    DEFAULT_INCOME_CATEGORY_KEYS.map { CategoryEntity(key = it, customName = null, kind = CategoryKind.INCOME) },
            )
        }
    }

    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeAll()

    fun observeCategories(kind: CategoryKind): Flow<List<CategoryEntity>> = categoryDao.observeByKind(kind)

    /** Expense rows only; see ExpenseDao.observeRange. */
    fun observeExpenses(from: LocalDate, to: LocalDate, categoryId: Long?, store: Store?): Flow<List<ExpenseEntity>> =
        expenseDao.observeRange(from, to, categoryId, store)

    /** Every row of the month, all kinds, newest first (Activity screen). */
    fun observeMonthRows(year: Int, month: Int): Flow<List<ExpenseEntity>> {
        val ym = YearMonth.of(year, month)
        return expenseDao.observeAllRange(ym.atDay(1), ym.atEndOfMonth())
    }

    /** Every row of every month, newest first (see [ExpenseDao.observeAll]). */
    fun observeAllRows(): Flow<List<ExpenseEntity>> = expenseDao.observeAll()

    fun observeTotalsByCategory(from: LocalDate, to: LocalDate): Flow<List<CategoryTotal>> =
        expenseDao.observeTotalsByCategory(from, to)

    /** Rows behind a total (see [ExpenseDao.observeMovements]); an empty [methods] means every method. */
    fun observeMovements(from: LocalDate, to: LocalDate, store: Store?, expensesOnly: Boolean, methods: List<PaymentMethod>): Flow<List<ExpenseEntity>> =
        expenseDao.observeMovements(from, to, store, expensesOnly, methods.isEmpty(), methods)

    /** Entries of one category group (Spending or Earnings legend row) between [from] and [to], newest first. */
    fun observeEntries(kind: TxKind, from: LocalDate, to: LocalDate, categoryIds: List<Long>): Flow<List<ExpenseEntity>> =
        expenseDao.observeKindInCategories(kind, from, to, categoryIds)

    /** Income rows per category: the Earnings screen. The realized gains of sales in the range add to Investment income. */
    fun observeIncomeTotalsByCategory(from: LocalDate, to: LocalDate): Flow<List<CategoryTotal>> =
        combine(expenseDao.observeIncomeTotalsByCategory(from, to), observeSaleGains(), categoryDao.observeAll()) { totals, gains, categories ->
            val id = gainCategoryId(categories)
            val gainSum = gains.filter { it.gain.date in from..to }.sumOf { it.gain.gainCents }
            if (id == null || gainSum == 0L) {
                totals
            } else {
                totals.filter { it.categoryId != id } + CategoryTotal(id, (totals.firstOrNull { it.categoryId == id }?.total ?: 0L) + gainSum)
            }
        }

    /** The sale gains of the range that show in the income categories [categoryIds] (the Investment income row), newest first. */
    fun observeGainEntries(from: LocalDate, to: LocalDate, categoryIds: List<Long>): Flow<List<SaleGainRow>> =
        combine(observeSaleGains(), categoryDao.observeAll()) { gains, categories ->
            val id = gainCategoryId(categories)
            if (id == null || id !in categoryIds) {
                emptyList()
            } else {
                gains.filter { it.gain.date in from..to }.reversed()
            }
        }

    /**
     * Realized gain of every stock sale, computed from the trades (never stored), in date order.
     * The store is that of the trade's account movement.
     */
    fun observeSaleGains(): Flow<List<SaleGainRow>> = tradeDao.observeWithStore().map { all ->
        // Crypto gains stay out of Earnings and Trends: only stock trades count here.
        val rows = all.filter { it.trade.asset == AssetClass.STOCK }
        val storeById = rows.associate { it.trade.id to it.store }
        saleGains(
            rows.map { with(it.trade) { Trade(date, ticker, side, quantity, amountCents, note, id) } },
        ).map { SaleGainRow(it, storeById[it.tradeId]) }
    }

    fun observeTotalsByStoreMethod(from: LocalDate, to: LocalDate): Flow<List<StoreMethodTotal>> =
        expenseDao.observeTotalsByStoreMethod(from, to)

    /** Balance per store: income + transfers + opening - expenses (refunds add back). Bank and cash are always present, then the accounts and any other store with rows. */
    fun observeBalances(): Flow<Map<Store, Long>> =
        combine(expenseDao.observeStoreBalances(), accountDao.observeAll()) { rows, accounts ->
            val byStore = rows.associate { it.store to it.total }
            val stores = listOf(Store.BANK, Store.CASH) + accounts.map { it.store }
            (stores + byStore.keys.filter { it !in stores }).associateWith { byStore[it] ?: 0L }
        }

    /** Bank and cash, then the user's accounts in the order they were added, closed ones included. */
    fun observeAccounts(): Flow<List<AccountEntity>> =
        accountDao.observeAll().map { listOf(AccountEntity(Store.BANK, null), AccountEntity(Store.CASH, null)) + it }

    /** Stores that have at least one row. */
    fun observeUsedStores(): Flow<Set<Store>> = expenseDao.observeUsedStoreNames().map { names -> names.map { Store(it) }.toSet() }

    /** Adds an account named [name] and returns its key, "ACCOUNT_<n>" with n one more than the highest number used. */
    suspend fun addAccount(name: String): Store = db.withTransaction {
        val clean = validAccountName(name, exceptStore = null)
        val used = accountDao.getAll().map { it.store.name } + expenseDao.getUsedStoreNames()
        val highest = used.mapNotNull { ACCOUNT_KEY.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0
        val store = Store("ACCOUNT_${highest + 1}")
        accountDao.insert(AccountEntity(store, clean))
        store
    }

    suspend fun renameAccount(store: Store, name: String) = db.withTransaction {
        val existing = findAccount(store)
        accountDao.update(existing.copy(name = validAccountName(name, exceptStore = store)))
    }

    /** Hides an account. Refused unless its balance is zero; its entries stay. */
    suspend fun closeAccount(store: Store) = db.withTransaction {
        val existing = findAccount(store)
        require(expenseDao.balanceOf(store) == 0L) { "Account ${store.name} has a balance; bring it to zero first" }
        accountDao.update(existing.copy(closed = true))
    }

    suspend fun reopenAccount(store: Store) = db.withTransaction {
        accountDao.update(findAccount(store).copy(closed = false))
    }

    /** Removes an account that has no rows. */
    suspend fun deleteAccount(store: Store) = db.withTransaction {
        val existing = findAccount(store)
        require(expenseDao.countForStore(store) == 0) { "Account ${store.name} has entries; close it instead" }
        accountDao.delete(existing)
    }

    /** One of the user's accounts (bank and cash have no row). */
    private suspend fun findAccount(store: Store): AccountEntity =
        requireNotNull(accountDao.getAll().firstOrNull { it.store == store }) { "Unknown account ${store.name}" }

    /** Trims [name]; rejects blank and too long names and names equal to another account's (ignoring case). */
    private suspend fun validAccountName(name: String, exceptStore: Store?): String {
        val clean = name.trim()
        require(clean.isNotBlank()) { "Account name must not be blank" }
        require(clean.length <= MAX_ACCOUNT_NAME) { "Account name is longer than $MAX_ACCOUNT_NAME characters" }
        val duplicate = accountDao.getAll().any { it.store != exceptStore && it.name?.equals(clean, ignoreCase = true) == true }
        require(!duplicate) { "An account named \"$clean\" already exists" }
        return clean
    }

    /**
     * Records a transfer between two accounts: two TRANSFER rows, one out of [AccountTransfer.from] and one into
     * [AccountTransfer.to], each holding the other's id in peerId. One transaction.
     */
    suspend fun addAccountTransfer(transfer: AccountTransfer) = db.withTransaction {
        checkAccountTransfer(transfer)
        val out = transferRow(transfer, transfer.from, -transfer.amountCents)
        val outId = expenseDao.insert(out)
        val inId = expenseDao.insert(transferRow(transfer, transfer.to, transfer.amountCents).copy(peerId = outId))
        expenseDao.update(out.copy(id = outId, peerId = inId))
    }

    /** Rewrites both rows of the transfer that [rowId] belongs to (either row). Ids and links stay. */
    suspend fun updateAccountTransfer(rowId: Long, transfer: AccountTransfer) = db.withTransaction {
        checkAccountTransfer(transfer)
        val (out, into) = transferPair(rowId)
        expenseDao.update(out.copy(date = transfer.date, amountCents = -transfer.amountCents, description = transfer.description.trim(), store = transfer.from))
        expenseDao.update(into.copy(date = transfer.date, amountCents = transfer.amountCents, description = transfer.description.trim(), store = transfer.to))
    }

    /** Deletes both rows of the transfer that [rowId] belongs to. */
    suspend fun deleteAccountTransfer(rowId: Long) = db.withTransaction {
        val (out, into) = transferPair(rowId)
        expenseDao.deleteById(out.id)
        expenseDao.deleteById(into.id)
    }

    /** The transfer of either of its rows, or null for any other row. */
    suspend fun getAccountTransfer(rowId: Long): AccountTransfer? {
        val row = expenseDao.getById(rowId) ?: return null
        val peerId = row.peerId ?: return null
        val peer = expenseDao.getById(peerId) ?: return null
        val (out, into) = if (row.amountCents < 0) row to peer else peer to row
        return AccountTransfer(out.date, into.amountCents, out.description, out.store, into.store)
    }

    /** Row id to the store on the other side, for the rows of transfers between accounts. */
    fun observeTransferPeers(): Flow<Map<Long, Store>> =
        expenseDao.observePeers().map { rows -> rows.associate { it.id to it.store } }

    private fun checkAccountTransfer(transfer: AccountTransfer) {
        require(transfer.amountCents > 0) { "Transfer amount must be positive" }
        require(transfer.from != transfer.to) { "A transfer needs two different accounts" }
    }

    private fun transferRow(transfer: AccountTransfer, store: Store, amountCents: Long) = ExpenseEntity(
        date = transfer.date,
        amountCents = amountCents,
        description = transfer.description.trim(),
        categoryId = null,
        store = store,
        method = PaymentMethod.DIRECT,
        source = Source.MANUAL,
        sourceRef = null,
        kind = TxKind.TRANSFER,
    )

    /** The two rows of the transfer of [rowId], the one out (negative) first. */
    private suspend fun transferPair(rowId: Long): Pair<ExpenseEntity, ExpenseEntity> {
        val row = requireNotNull(expenseDao.getById(rowId)) { "Unknown row $rowId" }
        val peerId = requireNotNull(row.peerId) { "Row $rowId is not a transfer between accounts" }
        val peer = requireNotNull(expenseDao.getById(peerId)) { "Missing peer of row $rowId" }
        return if (row.amountCents < 0) row to peer else peer to row
    }

    /** Twelve months of [year]; [store] null means all stores. */
    fun observeMonthlyLedger(year: Int, store: Store?): Flow<List<PeriodTotals>> =
        combine(expenseDao.observeMonthFlows(store), observeSaleGains()) { flows, gains ->
            val byMonth = flows.associateBy { it.month }
            val gainByMonth = gains.filter { store == null || it.store == store }
                .groupBy { monthKey(it.gain.date.year, it.gain.date.monthValue) }
                .mapValues { e -> e.value.sumOf { it.gain.gainCents } }
            var balance = flows.filter { it.month < "$year-01" }.sumOf { it.delta }
            (1..12).map { m ->
                val key = monthKey(year, m)
                val flow = byMonth[key]
                balance += flow?.delta ?: 0L
                PeriodTotals(m, (flow?.earned ?: 0L) + (gainByMonth[key] ?: 0L), flow?.spent ?: 0L, balance)
            }
        }

    /** One entry per year from the first to the last year with any row; empty if there are no rows. */
    fun observeYearlyLedger(store: Store?): Flow<List<PeriodTotals>> =
        combine(expenseDao.observeMonthFlows(store), observeSaleGains()) { flows, gains ->
            val byYear = flows.groupBy { it.month.substring(0, 4).toInt() }
            val gainsByYear = gains.filter { store == null || it.store == store }.groupBy { it.gain.date.year }
            val years = byYear.keys + gainsByYear.keys
            if (years.isEmpty()) {
                emptyList()
            } else {
                var balance = 0L
                (years.min()..years.max()).map { y ->
                    val months = byYear[y].orEmpty()
                    balance += months.sumOf { it.delta }
                    val gained = gainsByYear[y].orEmpty().sumOf { it.gain.gainCents }
                    PeriodTotals(y, months.sumOf { it.earned } + gained, months.sumOf { it.spent }, balance)
                }
            }
        }

    /** Twelve months of [year]: expense spending by card. */
    fun observeMonthlyCardSpending(year: Int): Flow<List<CardTotals>> =
        expenseDao.observeMonthMethodTotals().map { rows ->
            val byMonth = rows.groupBy { it.month }
            (1..12).map { m -> cardTotals(m, byMonth[monthKey(year, m)].orEmpty()) }
        }

    /** One entry per year from the first to the last year with card spending; empty if none. */
    fun observeYearlyCardSpending(): Flow<List<CardTotals>> =
        expenseDao.observeMonthMethodTotals().map { rows ->
            val byYear = rows.groupBy { it.month.substring(0, 4).toInt() }
            if (byYear.isEmpty()) {
                emptyList()
            } else {
                (byYear.keys.min()..byYear.keys.max()).map { y -> cardTotals(y, byYear[y].orEmpty()) }
            }
        }

    /** Distinct years with any row, ascending. */
    fun observeYears(): Flow<List<Int>> = expenseDao.observeYears()

    /**
     * Trend of one category. Monthly: months 1..12 of [year]. Yearly: one entry per year from the first to the last
     * year of [observeYears] (the years of the Trends selector), widened to any year with data for the category;
     * empty when there are no years. Expense totals are net of refunds. Sale gains count only for the Investment
     * income category (or Other income, see [gainCategoryId]), in every store, as the Earnings tab does.
     */
    fun observeCategoryTrend(categoryId: Long, yearly: Boolean, year: Int): Flow<List<CategoryPeriodTotal>> =
        combine(
            expenseDao.observeCategoryMonthTotals(categoryId),
            observeSaleGains(),
            categoryDao.observeAll(),
            observeYears(),
        ) { totals, gains, categories, years ->
            val gainMonths = if (gainCategoryId(categories) == categoryId) {
                gains.map { monthKey(it.gain.date.year, it.gain.date.monthValue) to it.gain.gainCents }
            } else {
                emptyList()
            }
            val byMonth = (totals.map { it.month to it.total } + gainMonths)
                .groupingBy { it.first }
                .fold(0L) { sum, e -> sum + e.second }
            if (yearly) {
                val byYear = byMonth.entries
                    .groupingBy { it.key.substring(0, 4).toInt() }
                    .fold(0L) { sum, e -> sum + e.value }
                val allYears = years + byYear.keys
                if (allYears.isEmpty()) {
                    emptyList()
                } else {
                    (allYears.min()..allYears.max()).map { CategoryPeriodTotal(it, byYear[it] ?: 0L) }
                }
            } else {
                (1..12).map { CategoryPeriodTotal(it, byMonth[monthKey(year, it)] ?: 0L) }
            }
        }

    /** Replaces the single manual opening row of [store]; [cents] 0 removes it. Signed: positive is money in. */
    suspend fun setOpeningBalance(store: Store, cents: Long, date: LocalDate) = db.withTransaction {
        expenseDao.deleteManualOpenings(store)
        if (cents != 0L) {
            expenseDao.insert(
                ExpenseEntity(
                    date = date,
                    amountCents = cents,
                    description = "",
                    categoryId = null,
                    store = store,
                    method = PaymentMethod.DIRECT,
                    source = Source.MANUAL,
                    sourceRef = null,
                    kind = TxKind.OPENING,
                ),
            )
        }
    }

    /** Manual opening balance per store: amount and date. */
    fun observeManualOpenings(): Flow<Map<Store, Pair<Long, LocalDate>>> =
        expenseDao.observeManualOpenings().map { rows ->
            rows.associate { it.store to (it.amountCents to it.date) }
        }

    suspend fun getExpense(id: Long): ExpenseEntity? = expenseDao.getById(id)

    /** Rules as importer input: a default category is its key, a custom one its name, no category is TRANSFER. */
    suspend fun currentRules(): List<Rule> {
        val categories = categoryDao.getAll().associateBy { it.id }
        return ruleDao.getAll().map { r ->
            val target = r.categoryId?.let { id ->
                val c = requireNotNull(categories[id]) { "Rule ${r.id} has no category" }
                c.key ?: c.customName.orEmpty()
            } ?: TRANSFER_RULE_TARGET
            Rule(r.pattern, target)
        }
    }

    suspend fun addCategory(name: String, kind: CategoryKind): Long = db.withTransaction {
        val clean = validName(name, exceptId = null)
        categoryDao.insert(CategoryEntity(key = null, customName = clean, kind = kind))
    }

    suspend fun renameCategory(id: Long, name: String) = db.withTransaction {
        val existing = categoryDao.getById(id)
        require(existing != null) { "Unknown category $id" }
        val clean = validName(name, exceptId = id)
        categoryDao.update(existing.copy(customName = clean))
    }

    /** Sets the monthly budget of an expense category; null removes it. Income categories have none. */
    suspend fun setCategoryBudget(categoryId: Long, budgetCents: Long?) = db.withTransaction {
        val existing = categoryDao.getById(categoryId)
        require(existing != null) { "Unknown category $categoryId" }
        require(existing.kind == CategoryKind.EXPENSE) { "Only expense categories have a budget" }
        require(budgetCents == null || budgetCents > 0) { "Budget must be positive" }
        categoryDao.update(existing.copy(budgetCents = budgetCents))
    }

    /**
     * Rows and rules of [id] move to or are deleted with it. Rows move to the Other category of the
     * category's kind; the two Other categories themselves are refused.
     */
    suspend fun deleteCategory(id: Long) = db.withTransaction {
        val category = categoryDao.getById(id)
        require(category != null) { "Unknown category $id" }
        require(category.key != OTHER_CATEGORY_KEY && category.key != OTHER_INCOME_CATEGORY_KEY) {
            "The Other categories cannot be deleted"
        }
        val otherKey = otherKey(category.kind)
        val other = categoryDao.findByKey(otherKey)
        require(other != null) { "Missing $otherKey category" }
        expenseDao.moveCategory(fromId = id, toId = other.id)
        ruleDao.deleteForCategory(id)
        categoryDao.deleteById(id)
    }

    /** Custom names of INCOME categories, lowercase, for the importer to classify rule targets. */
    suspend fun customIncomeNames(): Set<String> =
        categoryDao.getAll()
            .filter { it.kind == CategoryKind.INCOME }
            .mapNotNull { it.customName?.lowercase() }
            .toSet()

    /**
     * Replaces all IMPORT expenses and all rules; MANUAL expenses are kept, except the manual opening
     * balance of a store that has an imported OPENING row (it would count twice).
     * Category targets: a default key, else a custom name (ignoring case), else a new custom category,
     * looked up among categories of the row's kind. TRANSFER and OPENING rows have no category.
     * [trades] replace all IMPORT trades in the same transaction; [tradeRows] (parallel to [trades]) is the
     * Titoli row of each. A trade is linked to the first TRANSFER row with its Titoli row, so the bank
     * row moves with the trade. Trades without a matching row stay unlinked (not editable).
     * [cryptoTrades] and [cryptoTransfers] (Kraken sheet) replace the IMPORT crypto rows too; they have no account movement.
     */
    suspend fun replaceImported(
        expenses: List<ImportedExpense>,
        rules: List<Rule>,
        trades: List<Trade> = emptyList(),
        tradeRows: List<Int> = emptyList(),
        cryptoTrades: List<Trade> = emptyList(),
        cryptoTransfers: List<CryptoTransfer> = emptyList(),
    ) = db.withTransaction {
        require(trades.size == tradeRows.size) { "Each trade needs its Titoli row" }
        trades.forEach { checkTrade(it.ticker, it.quantity, it.amountCents) }
        cryptoTrades.forEach { checkTrade(it.ticker, it.quantity, it.amountCents) }
        cryptoTransfers.forEach { require(it.amountCents != 0L) { "Crypto transfer amount must not be zero" } }
        expenseDao.deleteBySource(Source.IMPORT)
        tradeDao.deleteBySource(Source.IMPORT)
        cryptoTransferDao.deleteBySource(Source.IMPORT)
        ruleDao.deleteAll()

        val categories = CategoryResolver(categoryDao.getAll())

        ruleDao.insertAll(
            rules.map { r ->
                val categoryId = when {
                    r.target == TRANSFER_RULE_TARGET -> null
                    categories.isIncome(r.target) -> categories.resolve(CategoryKind.INCOME, r.target)
                    else -> categories.resolve(CategoryKind.EXPENSE, r.target)
                }
                RuleEntity(pattern = r.pattern, categoryId = categoryId)
            },
        )
        // The workbook is the source of truth for a store whose opening balance it contains.
        expenses.filter { it.kind == TxKind.OPENING }.map { it.store }.toSet().forEach { expenseDao.deleteManualOpenings(it) }
        // A workbook store that has no account yet gets one (postal); existing accounts are left as they are.
        val known = accountDao.getAll().map { it.store }.toSet()
        expenses.map { it.store }.distinct()
            .filter { it != Store.BANK && it != Store.CASH && it !in known }
            .forEach { accountDao.insert(AccountEntity(store = it, name = null)) }
        val movementByTitoliRow = mutableMapOf<Int, Long>()
        for (e in expenses) {
            require(
                when (e.kind) {
                    // Negative EXPENSE is a refund: it lowers spending.
                    TxKind.EXPENSE, TxKind.TRANSFER, TxKind.OPENING -> e.amountCents != 0L
                    TxKind.INCOME -> e.amountCents > 0
                },
            ) { "Imported amount is not valid for ${e.kind}: ${e.sourceRef}" }
            val categoryId = when (e.kind) {
                TxKind.EXPENSE -> categories.resolve(CategoryKind.EXPENSE, requireNotNull(e.categoryTarget) { "No category: ${e.sourceRef}" })
                TxKind.INCOME -> categories.resolve(CategoryKind.INCOME, requireNotNull(e.categoryTarget) { "No category: ${e.sourceRef}" })
                TxKind.TRANSFER, TxKind.OPENING -> null
            }
            val id = expenseDao.insert(
                ExpenseEntity(
                    date = e.date,
                    amountCents = e.amountCents,
                    description = e.description,
                    categoryId = categoryId,
                    store = e.store,
                    method = e.method,
                    source = Source.IMPORT,
                    sourceRef = e.sourceRef,
                    kind = e.kind,
                ),
            )
            e.titoliRow?.let { movementByTitoliRow.putIfAbsent(it, id) }
        }
        tradeDao.insertAll(
            trades.mapIndexed { i, t ->
                TradeEntity(
                    date = t.date,
                    ticker = t.ticker.trim(),
                    side = t.side,
                    quantity = t.quantity,
                    amountCents = t.amountCents,
                    note = t.note,
                    source = Source.IMPORT,
                    movementId = movementByTitoliRow[tradeRows[i]],
                )
            },
        )
        tradeDao.insertAll(
            cryptoTrades.map {
                TradeEntity(
                    date = it.date,
                    ticker = it.ticker.trim(),
                    side = it.side,
                    quantity = it.quantity,
                    amountCents = it.amountCents,
                    note = it.note,
                    source = Source.IMPORT,
                    movementId = null,
                    asset = AssetClass.CRYPTO,
                )
            },
        )
        cryptoTransferDao.insertAll(
            cryptoTransfers.map {
                CryptoTransferEntity(
                    date = it.date,
                    amountCents = it.amountCents,
                    note = it.note,
                    source = Source.IMPORT,
                    movementId = null,
                )
            },
        )
    }

    /**
     * Replaces all CASHEW rows; every other row is kept. [accounts] maps each account name of [rows] (trimmed,
     * ignoring case) to its store, or null for a new account: a new account takes the name, or reuses an account
     * of that name. Categories resolve as in [replaceImported]. One transaction.
     */
    suspend fun replaceCashew(rows: List<CashewRow>, accounts: Map<String, Store?>) = db.withTransaction {
        expenseDao.deleteBySource(Source.CASHEW)
        val wanted = accounts.mapKeys { it.key.trim().lowercase() }
        val stores = mutableMapOf<String, Store>()
        suspend fun storeOf(account: String): Store {
            val key = account.trim().lowercase()
            require(key in wanted) { "No account given for \"$account\"" }
            stores[key]?.let { return it }
            val store = wanted.getValue(key) ?: accountNamed(account)
            stores[key] = store
            return store
        }

        val categories = CategoryResolver(categoryDao.getAll())
        for (r in rows) {
            require(
                when (r.kind) {
                    TxKind.EXPENSE, TxKind.TRANSFER -> r.amountCents != 0L
                    TxKind.INCOME -> r.amountCents > 0
                    TxKind.OPENING -> false
                },
            ) { "Cashew amount is not valid for ${r.kind}: Cashew!${r.row}" }
            val categoryId = when (r.kind) {
                TxKind.TRANSFER, TxKind.OPENING -> null
                TxKind.EXPENSE -> categories.resolve(CategoryKind.EXPENSE, requireNotNull(r.category))
                TxKind.INCOME -> categories.resolve(CategoryKind.INCOME, requireNotNull(r.category))
            }
            expenseDao.insert(
                ExpenseEntity(
                    date = r.date,
                    amountCents = r.amountCents,
                    description = r.description,
                    categoryId = categoryId,
                    store = storeOf(r.account),
                    method = PaymentMethod.DIRECT,
                    source = Source.CASHEW,
                    sourceRef = "Cashew!${r.row}",
                    kind = r.kind,
                ),
            )
        }
    }

    /** The store of the user's account named [name] (ignoring case), or a new one. Names are cut to [MAX_ACCOUNT_NAME]. */
    private suspend fun accountNamed(name: String): Store {
        val clean = cashewAccountName(name)
        return accountDao.getAll().firstOrNull { it.name?.equals(clean, ignoreCase = true) == true }?.store
            ?: addAccount(clean)
    }

    suspend fun addExpense(expense: ExpenseEntity): Long = expenseDao.insert(expense)

    /** Removes the practice rows of the first-run tour; imported and manual rows are not touched. */
    suspend fun deleteTutorialRows() = expenseDao.deleteTutorialRows()

    /** True if the ledger has any row (used to decide whether the tour starts on its own). */
    suspend fun hasLedgerRows(): Boolean = expenseDao.countRows() > 0

    /** Refuses rows that are the account movement of a trade or a crypto transfer, or one side of a transfer between accounts: those change only through their owner. */
    suspend fun updateExpense(expense: ExpenseEntity) {
        refuseTradeMovement(expense.id)
        expenseDao.update(expense)
    }

    /** Refuses rows that are the account movement of a trade or a crypto transfer, or one side of a transfer between accounts: those are deleted only with their owner. */
    suspend fun deleteExpense(expense: ExpenseEntity) {
        refuseTradeMovement(expense.id)
        expenseDao.delete(expense)
    }

    private suspend fun refuseTradeMovement(expenseId: Long) {
        // The stored row decides, whatever the caller passed: a copy with peerId = null is still a transfer.
        val stored = expenseDao.getById(expenseId)
        check(stored?.peerId == null) { "Row $expenseId is one side of a transfer between accounts; change or delete the transfer instead" }
        val trade = tradeIdForMovement(expenseId)
        check(trade == null) { "Row $expenseId is the account movement of trade $trade; change or delete the trade instead" }
        val transfer = cryptoTransferIdForMovement(expenseId)
        check(transfer == null) { "Row $expenseId is the account movement of crypto transfer $transfer; change or delete the transfer instead" }
    }

    /** One trade by id, or null if missing. */
    suspend fun getTrade(id: Long): TradeEntity? = tradeDao.getById(id)

    /** Id of the trade whose account movement is [movementId], or null if that row is not a trade movement. */
    suspend fun tradeIdForMovement(movementId: Long): Long? = tradeDao.idForMovement(movementId)

    /** Trades of one asset class (stock by default, or crypto), newest first. */
    fun observeTrades(asset: AssetClass = AssetClass.STOCK): Flow<List<TradeEntity>> = tradeDao.observeByAsset(asset)

    fun observePrices(): Flow<List<PriceEntity>> = priceDao.observeAll()

    /** Other investments: transfer rows outside trades whose description has an investment word, newest first. */
    fun observeOtherInvestmentRows(): Flow<List<ExpenseEntity>> =
        expenseDao.observeTransfersOutsideTrades().map { rows -> rows.filter { otherInvestmentKind(it.description) != null } }

    /** Average-cost holdings of one asset class (stock by default) and the manual prices. */
    fun observeHoldings(asset: AssetClass = AssetClass.STOCK): Flow<List<Holding>> =
        combine(tradeDao.observeByAsset(asset), priceDao.observeAll()) { trades, prices ->
            computeHoldings(
                trades.map { Trade(it.date, it.ticker, it.side, it.quantity, it.amountCents, it.note, it.id) },
                prices.associate { it.ticker to it.priceCents },
            )
        }

    fun observePortfolioTotals(): Flow<PortfolioTotals> = observeHoldings().map { portfolioTotals(it) }

    /**
     * Records a manual trade. With a [store] it also records a balance-only movement there, in one transaction:
     * BUY is money out of the store, SELL money in. A null [store] records a gift: a stock purchase with no movement
     * (see [isGift]), so only a BUY can be one. Returns the trade id.
     */
    suspend fun addTrade(
        date: LocalDate,
        ticker: String,
        side: TradeSide,
        quantity: Double,
        amountCents: Long,
        note: String,
        store: Store?,
    ): Long = db.withTransaction {
        val clean = checkTrade(ticker, quantity, amountCents)
        val movementId = if (store == null) {
            require(side == TradeSide.BUY) { "Only a purchase can be a gift" }
            null
        } else {
            insertTradeMovement(date, clean, side, quantity, amountCents, store)
        }
        tradeDao.insert(
            TradeEntity(
                date = date,
                ticker = clean,
                side = side,
                quantity = quantity,
                amountCents = amountCents,
                note = note.trim(),
                source = Source.MANUAL,
                movementId = movementId,
            ),
        )
    }

    /** Balance-only movement of a manual trade on [store]. Returns its id. */
    private suspend fun insertTradeMovement(
        date: LocalDate,
        clean: String,
        side: TradeSide,
        quantity: Double,
        amountCents: Long,
        store: Store,
    ): Long = expenseDao.insert(
        ExpenseEntity(
            date = date,
            amountCents = movementAmount(side, amountCents),
            description = movementText(clean, quantity),
            categoryId = null,
            store = store,
            method = PaymentMethod.DIRECT,
            source = Source.MANUAL,
            sourceRef = null,
            kind = TxKind.TRANSFER,
        ),
    )

    /**
     * Changes a trade and its movement together, in one transaction. A null [store] turns the trade into a gift
     * (its movement row is deleted); a store turns a gift into a trade with a movement on that store.
     * Imported trades (workbook rows) cannot change, nor become gifts. Crypto trades use [updateCryptoTrade].
     */
    suspend fun updateTrade(
        id: Long,
        date: LocalDate,
        ticker: String,
        side: TradeSide,
        quantity: Double,
        amountCents: Long,
        note: String,
        store: Store?,
    ) = db.withTransaction {
        val existing = requireNotNull(tradeDao.getById(id)) { "Unknown trade $id" }
        require(existing.asset == AssetClass.STOCK) { "Crypto trades are changed with updateCryptoTrade" }
        require(existing.movementId != null || existing.source == Source.MANUAL) { "Imported trades cannot be changed" }
        require(store != null || side == TradeSide.BUY) { "Only a purchase can be a gift" }
        require(store != null || existing.source == Source.MANUAL) { "Imported trades cannot become gifts" }
        val clean = checkTrade(ticker, quantity, amountCents)
        val oldMovementId = existing.movementId
        val movementId = when {
            oldMovementId == null -> store?.let { insertTradeMovement(date, clean, side, quantity, amountCents, it) }
            store == null -> {
                expenseDao.deleteById(oldMovementId)
                null
            }
            else -> {
                val movement = requireNotNull(expenseDao.getById(oldMovementId)) { "Missing movement for trade $id" }
                expenseDao.update(
                    movement.copy(
                        date = date,
                        amountCents = movementAmount(side, amountCents),
                        description = movementText(clean, quantity),
                        store = store,
                    ),
                )
                oldMovementId
            }
        }
        tradeDao.update(
            existing.copy(
                date = date,
                ticker = clean,
                side = side,
                quantity = quantity,
                amountCents = amountCents,
                note = note.trim(),
                movementId = movementId,
            ),
        )
    }

    /** Deletes a trade and its movement, which restores the store balance. */
    suspend fun deleteTrade(id: Long) = db.withTransaction {
        val existing = requireNotNull(tradeDao.getById(id)) { "Unknown trade $id" }
        existing.movementId?.let { expenseDao.deleteById(it) }
        tradeDao.deleteById(id)
    }

    /** Id of the crypto transfer whose account movement is [movementId], or null if that row is not one. */
    suspend fun cryptoTransferIdForMovement(movementId: Long): Long? = cryptoTransferDao.idForMovement(movementId)

    /** Crypto transfers (deposits and withdrawals), newest first. */
    fun observeCryptoTransfers(): Flow<List<CryptoTransferEntity>> = cryptoTransferDao.observeAll()

    /** Cash on the crypto exchange: transfers and crypto trades. */
    fun observeCryptoCash(): Flow<CryptoCash> =
        combine(cryptoTransferDao.observeAll(), tradeDao.observeByAsset(AssetClass.CRYPTO)) { transfers, trades ->
            cryptoCash(
                transfers.map { it.amountCents },
                trades.map { Trade(it.date, it.ticker, it.side, it.quantity, it.amountCents, it.note, it.id) },
            )
        }

    /** One crypto transfer by id, or null if missing. */
    suspend fun getCryptoTransfer(id: Long): CryptoTransferEntity? = cryptoTransferDao.getById(id)

    /** Records a manual crypto trade. It has no account movement: the money is the cash on the exchange. Returns the trade id. */
    suspend fun addCryptoTrade(
        date: LocalDate,
        coin: String,
        side: TradeSide,
        quantity: Double,
        amountCents: Long,
        note: String,
    ): Long {
        val clean = checkTrade(coin, quantity, amountCents)
        return tradeDao.insert(
            TradeEntity(
                date = date,
                ticker = clean,
                side = side,
                quantity = quantity,
                amountCents = amountCents,
                note = note.trim(),
                source = Source.MANUAL,
                movementId = null,
                asset = AssetClass.CRYPTO,
            ),
        )
    }

    /** Changes a manual crypto trade. Imported crypto trades and stock trades are refused. */
    suspend fun updateCryptoTrade(
        id: Long,
        date: LocalDate,
        coin: String,
        side: TradeSide,
        quantity: Double,
        amountCents: Long,
        note: String,
    ) = db.withTransaction {
        val existing = requireNotNull(tradeDao.getById(id)) { "Unknown trade $id" }
        require(existing.asset == AssetClass.CRYPTO) { "Trade $id is not a crypto trade" }
        require(existing.source != Source.IMPORT) { "Imported trades cannot be changed" }
        val clean = checkTrade(coin, quantity, amountCents)
        tradeDao.update(
            existing.copy(
                date = date,
                ticker = clean,
                side = side,
                quantity = quantity,
                amountCents = amountCents,
                note = note.trim(),
            ),
        )
    }

    /**
     * Records a manual crypto deposit (positive) or withdrawal (negative) with its balance-only movement on [store]
     * in one transaction: a deposit is money out of the account. Returns the transfer id.
     */
    suspend fun addCryptoTransfer(date: LocalDate, amountCents: Long, note: String, store: Store): Long = db.withTransaction {
        require(amountCents != 0L) { "Crypto transfer amount must not be zero" }
        val movementId = expenseDao.insert(
            ExpenseEntity(
                date = date,
                amountCents = -amountCents,
                description = CRYPTO_MOVEMENT_TEXT,
                categoryId = null,
                store = store,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = TxKind.TRANSFER,
            ),
        )
        cryptoTransferDao.insert(
            CryptoTransferEntity(
                date = date,
                amountCents = amountCents,
                note = note.trim(),
                source = Source.MANUAL,
                movementId = movementId,
            ),
        )
    }

    /** Changes a manual crypto transfer and its movement together. Imported transfers have no movement, so they cannot change here. */
    suspend fun updateCryptoTransfer(id: Long, date: LocalDate, amountCents: Long, note: String, store: Store) = db.withTransaction {
        require(amountCents != 0L) { "Crypto transfer amount must not be zero" }
        val existing = requireNotNull(cryptoTransferDao.getById(id)) { "Unknown crypto transfer $id" }
        val movementId = requireNotNull(existing.movementId) { "Imported crypto transfers cannot be changed" }
        val movement = requireNotNull(expenseDao.getById(movementId)) { "Missing movement for crypto transfer $id" }
        expenseDao.update(movement.copy(date = date, amountCents = -amountCents, store = store))
        cryptoTransferDao.update(existing.copy(date = date, amountCents = amountCents, note = note.trim()))
    }

    /** Deletes a crypto transfer and its movement, which restores the store balance. */
    suspend fun deleteCryptoTransfer(id: Long) = db.withTransaction {
        val existing = requireNotNull(cryptoTransferDao.getById(id)) { "Unknown crypto transfer $id" }
        existing.movementId?.let { expenseDao.deleteById(it) }
        cryptoTransferDao.deleteById(id)
    }

    /** Sets the manual price of [ticker] (stored uppercase, trimmed). */
    suspend fun setPrice(ticker: String, priceCents: Long, date: LocalDate) {
        val key = ticker.trim().uppercase()
        require(key.isNotBlank()) { "Ticker must not be blank" }
        require(priceCents > 0) { "Price must be positive" }
        priceDao.upsert(PriceEntity(ticker = key, priceCents = priceCents, updated = date))
    }

    /** Replaces the IMPORT trades; manual trades are kept. Imported trades have no balance movement. */
    suspend fun replaceImportedTrades(trades: List<Trade>) = db.withTransaction {
        trades.forEach { checkTrade(it.ticker, it.quantity, it.amountCents) }
        tradeDao.deleteBySource(Source.IMPORT)
        tradeDao.insertAll(
            trades.map {
                TradeEntity(
                    date = it.date,
                    ticker = it.ticker.trim(),
                    side = it.side,
                    quantity = it.quantity,
                    amountCents = it.amountCents,
                    note = it.note,
                    source = Source.IMPORT,
                    movementId = null,
                )
            },
        )
    }

    /** Returns the trimmed ticker. */
    private fun checkTrade(ticker: String, quantity: Double, amountCents: Long): String {
        val clean = ticker.trim()
        require(clean.isNotBlank()) { "Ticker must not be blank" }
        require(quantity > 0.0 && quantity.isFinite()) { "Quantity must be positive" }
        require(amountCents > 0) { "Amount must be positive" }
        return clean
    }

    private fun movementAmount(side: TradeSide, amountCents: Long) = if (side == TradeSide.BUY) -amountCents else amountCents

    /** Neutral label such as "SYNTH ×10". */
    private fun movementText(ticker: String, quantity: Double) =
        "$ticker ×${BigDecimal.valueOf(quantity).stripTrailingZeros().toPlainString()}"

    private fun otherKey(kind: CategoryKind) =
        if (kind == CategoryKind.INCOME) OTHER_INCOME_CATEGORY_KEY else OTHER_CATEGORY_KEY

    private fun defaultKeys(kind: CategoryKind) =
        if (kind == CategoryKind.INCOME) DEFAULT_INCOME_CATEGORY_KEYS else DEFAULT_CATEGORY_KEYS

    /** Finds or creates the category of a row, for one import transaction; [all] is the table before the import. */
    private inner class CategoryResolver(all: List<CategoryEntity>) {
        private val keyIds = mutableMapOf<Pair<CategoryKind, String>, Long>()
        private val nameIds = mutableMapOf<Pair<CategoryKind, String>, Long>()

        init {
            all.forEach { c -> c.key?.let { keyIds[c.kind to it] = c.id } }
            all.forEach { c -> c.customName?.let { nameIds.putIfAbsent(c.kind to it.lowercase(), c.id) } }
        }

        suspend fun resolve(kind: CategoryKind, target: String): Long {
            // Blank target: no name to create a category from, so it goes to the Other of its kind.
            if (target.isBlank()) return resolve(kind, otherKey(kind))
            keyIds[kind to target]?.let { return it }
            // A default key that was deleted is re-created, so the rule keeps its meaning.
            if (target in defaultKeys(kind)) {
                val id = categoryDao.insert(CategoryEntity(key = target, customName = null, kind = kind))
                keyIds[kind to target] = id
                return id
            }
            nameIds[kind to target.lowercase()]?.let { return it }
            val id = categoryDao.insert(CategoryEntity(key = null, customName = target, kind = kind))
            nameIds[kind to target.lowercase()] = id
            return id
        }

        fun isIncome(target: String) =
            target in DEFAULT_INCOME_CATEGORY_KEYS || (CategoryKind.INCOME to target.lowercase()) in nameIds
    }

    /** Trims [name]; rejects blank names and names equal to another custom name (ignoring case). */
    private suspend fun validName(name: String, exceptId: Long?): String {
        val clean = name.trim()
        require(clean.isNotBlank()) { "Category name must not be blank" }
        val duplicate = categoryDao.getAll().any {
            it.id != exceptId && it.customName?.equals(clean, ignoreCase = true) == true
        }
        require(!duplicate) { "A category named \"$clean\" already exists" }
        return clean
    }

    /** Every table, read in one transaction (a consistent snapshot), for a backup file. */
    suspend fun exportBackup(appVersion: String, created: String): BackupData = db.withTransaction {
        BackupData(
            databaseVersion = AppDatabase.VERSION,
            created = created,
            appVersion = appVersion,
            categories = categoryDao.getAll(),
            expenses = expenseDao.getAll(),
            rules = ruleDao.getAll(),
            trades = tradeDao.getAll(),
            prices = priceDao.getAll(),
            cryptoTransfers = cryptoTransferDao.getAll(),
            accounts = accountDao.getAll(),
        )
    }

    /**
     * Replaces every table with [data], keeping the original ids. One transaction: any exception (for example a
     * missing category) rolls back everything, so the data stays as it was.
     */
    suspend fun restoreBackup(data: BackupData) {
        db.withTransaction {
            cryptoTransferDao.deleteAll()
            tradeDao.deleteAll()
            priceDao.deleteAll()
            ruleDao.deleteAll()
            expenseDao.deleteAll()
            categoryDao.deleteAll()
            accountDao.deleteAll()
            val categoryIds = data.categories.map { it.id }.toSet()
            require(data.expenses.all { it.categoryId == null || it.categoryId in categoryIds }) { "Expense with a missing category" }
            require(data.rules.all { it.categoryId == null || it.categoryId in categoryIds }) { "Rule with a missing category" }
            categoryDao.insertAll(data.categories)
            accountDao.insertAll(data.accounts)
            expenseDao.insertAll(data.expenses)
            ruleDao.insertAll(data.rules)
            tradeDao.insertAll(data.trades)
            priceDao.insertAll(data.prices)
            cryptoTransferDao.insertAll(data.cryptoTransfers)
        }
    }
}

/** Id of the income category that holds sale gains: Investment income, or Other income if that is gone. */
private fun gainCategoryId(categories: List<CategoryEntity>): Long? {
    val income = categories.filter { it.kind == CategoryKind.INCOME }
    return (income.firstOrNull { it.key == INVESTMENT_INCOME_CATEGORY_KEY } ?: income.firstOrNull { it.key == OTHER_INCOME_CATEGORY_KEY })?.id
}

/** Key of an account the app numbered (see [AccountingRepository.addAccount]). */
private val ACCOUNT_KEY = Regex("ACCOUNT_(\\d+)")

/** The name a Cashew account gets in the app: trimmed, cut to [MAX_ACCOUNT_NAME], "Cashew" when blank. Used by the import and its preview. */
internal fun cashewAccountName(name: String): String = name.trim().take(MAX_ACCOUNT_NAME).trim().ifBlank { "Cashew" }

/** "yyyy-MM" key used by the month rows; built without String.format to avoid locale digits. */
private fun monthKey(year: Int, month: Int) = "$year-${month.toString().padStart(2, '0')}"

private fun cardTotals(period: Int, rows: List<MonthMethodTotal>) = CardTotals(
    period = period,
    creditCardCents = rows.filter { it.method == PaymentMethod.CREDIT_CARD }.sumOf { it.total },
    corporateCardCents = rows.filter { it.method == PaymentMethod.CORPORATE_CARD }.sumOf { it.total },
)
