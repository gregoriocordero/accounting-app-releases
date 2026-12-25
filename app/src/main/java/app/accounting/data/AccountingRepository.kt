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
import app.accounting.model.DEFAULT_MAIN_CURRENCY
import app.accounting.model.DEFAULT_INCOME_CATEGORY_KEYS
import app.accounting.model.INVESTMENT_INCOME_CATEGORY_KEY
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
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
import app.accounting.market.CURRENCY_CODES
import app.accounting.market.DayRate
import app.accounting.market.fetchUsdRates
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/** A sale's realized gain and the store of its account movement (null when the trade has none). */
data class SaleGainRow(val gain: SaleGain, val store: Store?)

/** Stored description of the account movement of a crypto deposit or withdrawal. */
private const val CRYPTO_MOVEMENT_TEXT = "Crypto"

/** Longest name of an account the user adds (after trimming). */
const val MAX_ACCOUNT_NAME = 30

/**
 * A transfer between two accounts, as the form shows it: money leaves [from] and enters [to].
 * [amountCents] is the main-currency amount of each side that has no [sent] or [received] amount; those give the
 * amount in another currency of the sending or receiving side. [from] and [to] may be the same account if the two
 * currencies differ.
 */
data class AccountTransfer(
    val date: LocalDate,
    val amountCents: Long,
    val description: String,
    val from: Store,
    val to: Store,
    val sent: ForeignAmount? = null,
    val received: ForeignAmount? = null,
)

/** Money fields of a row, as [AccountingRepository.settle] resolves them. */
private class Money(val amountCents: Long, val currency: String?, val nativeCents: Long?, val rateState: RateState?) {
    fun negated() = Money(-amountCents, currency, nativeCents?.let { -it }, rateState)

    /** A purchase takes money out of the account, a sale puts it in. */
    fun forSide(side: TradeSide) = if (side == TradeSide.BUY) negated() else this
}

/** Currency of the workbook amounts: an import with another main currency converts them from it. */
private const val WORKBOOK_CURRENCY = "EUR"

/** Rates are dated and refreshed by the day in London (the exchange's zone), not on the phone. */
private val EXCHANGE_ZONE: ZoneId = ZoneId.of("Europe/London")

/** Fetches the daily rates of one currency per USD from [from] to [today]; null when the request failed. */
typealias RateFetch = suspend (currency: String, from: LocalDate, today: LocalDate) -> List<DayRate>?

internal val defaultRateFetch: RateFetch = { currency, from, today -> fetchUsdRates(currency, from, today) }

/** Balance in the main currency and the currencies with a balance but no stored rate (left out of [cents]). */
data class TotalBalance(val cents: Long, val missing: Set<String>)

/**
 * Cash on the crypto exchange per currency ([byCurrency], native amounts; the main currency under its code), its total in
 * the main currency at the newest rates, and the currencies with cash but no rate (left out of [totalCents]).
 */
data class ExchangeCash(val byCurrency: Map<String, CryptoCash>, val totalCents: Long, val missing: Set<String>)

/** Main-currency cents of [nativeCents] when 1 unit of the currency is [perUsd] and 1 unit of the main currency is [mainPerUsd]. */
private fun toMainCents(nativeCents: Long, perUsd: Double, mainPerUsd: Double): Long =
    convertCents(nativeCents, rateOf(perUsd, mainPerUsd))

/** A row's amount of its own currency: the native amount when it has one, else the main amount. Its sign is the direction. */
private fun ExpenseEntity.ownAmount(): Long = nativeCents ?: amountCents

/** Thrown inside the transaction of [AccountingRepository.changeMainCurrency] when a rate is missing: everything rolls back. */
private class MissingRates(val codes: Set<String>) : Exception()

/** Month rows of a store filter with the rates they need, grouped by currency. */
private class LedgerRows(val rows: List<MonthFlow>, val ratesByCode: Map<String, List<RateEntity>>, val main: String)

class AccountingRepository(private val db: AppDatabase) {
    private val categoryDao = db.categoryDao()
    private val expenseDao = db.expenseDao()
    private val ruleDao = db.ruleDao()
    private val tradeDao = db.tradeDao()
    private val priceDao = db.priceDao()
    private val cryptoTransferDao = db.cryptoTransferDao()
    private val accountDao = db.accountDao()
    private val accountCurrencyDao = db.accountCurrencyDao()
    private val currencyDao = db.currencyDao()
    private val rateDao = db.rateDao()
    private val potDao = db.potDao()
    private val potMoveDao = db.potMoveDao()
    private val refreshLock = Mutex()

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

    /**
     * Hides an account. Refused unless the balance of every currency is zero; its entries stay. The money set aside
     * there is taken out of its pots, one move per part dated [today].
     */
    suspend fun closeAccount(store: Store, today: LocalDate = LocalDate.now()) = db.withTransaction {
        val existing = findAccount(store)
        require(expenseDao.nativeBalancesOf(store).all { it.total == 0L }) { "Account ${store.name} has a balance; bring it to zero first" }
        for (part in currentParts().filter { it.store == store }) {
            potMoveDao.insert(PotMoveEntity(potId = part.potId, date = today, cents = -part.cents, store = store, currency = part.currency))
        }
        accountDao.update(existing.copy(closed = true))
    }

    suspend fun reopenAccount(store: Store) = db.withTransaction {
        accountDao.update(findAccount(store).copy(closed = false))
    }

    /**
     * Removes an account that has no rows. Its pot moves go too: an account with no rows can still have parts (its entries
     * were removed after money was set aside), and account keys are reused, so those moves must not show up in a new account.
     */
    suspend fun deleteAccount(store: Store) = db.withTransaction {
        val existing = findAccount(store)
        require(expenseDao.countForStore(store) == 0) { "Account ${store.name} has entries; close it instead" }
        potMoveDao.deleteForStore(store)
        accountCurrencyDao.deleteForStore(store)
        accountDao.delete(existing)
    }

    // ---- Pots: money set aside in accounts. Balances, Home and Summary never change because of them.

    fun observePots(): Flow<List<PotEntity>> = potDao.observeAll()

    /** The parts of every pot, zero parts left out. A row without currency counts in the main currency. */
    fun observePotParts(): Flow<List<PotPart>> =
        combine(potMoveDao.observeAll(), expenseDao.observePotted(), observeMainCurrency()) { moves, expenses, main ->
            potParts(moves, expenses, main)
        }

    fun observePotMoves(potId: Long): Flow<List<PotMoveEntity>> = potMoveDao.observeForPot(potId)

    fun observePotExpenses(potId: Long): Flow<List<ExpenseEntity>> = expenseDao.observePotExpenses(potId)

    suspend fun getPotMove(id: Long): PotMoveEntity? = potMoveDao.getById(id)

    /** Adds a pot. The name is trimmed, must not be blank, and must be unique ignoring case. */
    suspend fun addPot(name: String): Long = db.withTransaction {
        potDao.insert(PotEntity(name = validPotName(name, exceptId = null)))
    }

    suspend fun renamePot(id: Long, name: String) = db.withTransaction {
        val existing = requirePot(id)
        potDao.update(existing.copy(name = validPotName(name, exceptId = id)))
    }

    /** Deletes a pot and its moves. Its expenses stay, with their amount and account, and are no longer paid from it. */
    suspend fun deletePot(id: Long) = db.withTransaction {
        requirePot(id)
        potMoveDao.deleteForPot(id)
        expenseDao.clearPot(id)
        potDao.deleteById(id)
    }

    /** Puts money into a pot (cents > 0) or takes it out (cents < 0). Refused when [potMoveProblem] says so. */
    suspend fun addPotMove(move: PotMoveEntity): Long = db.withTransaction {
        requirePot(move.potId)
        require(move.cents != 0L) { "A pot move must not be zero" }
        val problem = potMoveProblem(balancesFor(move.store), currentParts(), old = null, new = move)
        require(problem == null) { "Pot move refused: $problem" }
        potMoveDao.insert(move)
    }

    /** Replaces a stored move with [move] (same id). Refused when [potMoveProblem] says so. */
    suspend fun updatePotMove(move: PotMoveEntity) = db.withTransaction {
        val old = requireNotNull(potMoveDao.getById(move.id)) { "Unknown pot move ${move.id}" }
        requirePot(move.potId)
        require(move.cents != 0L) { "A pot move must not be zero" }
        val problem = potMoveProblem(balancesFor(old.store, move.store), currentParts(), old = old, new = move)
        require(problem == null) { "Pot move refused: $problem" }
        potMoveDao.update(move)
    }

    /** Deletes a stored move. Refused when the pot would go below zero (its money already left) or the account would not cover it. */
    suspend fun deletePotMove(id: Long) = db.withTransaction {
        val old = potMoveDao.getById(id) ?: return@withTransaction
        val problem = potMoveProblem(balancesFor(old.store), currentParts(), old = old, new = null)
        require(problem == null) { "Pot move refused: $problem" }
        potMoveDao.deleteById(id)
    }

    private suspend fun requirePot(id: Long): PotEntity = requireNotNull(potDao.getById(id)) { "Unknown pot $id" }

    /** Trims [name]; rejects blank and too long names and names equal to another pot's (ignoring case). */
    private suspend fun validPotName(name: String, exceptId: Long?): String {
        val clean = name.trim()
        require(clean.isNotBlank()) { "Pot name must not be blank" }
        require(clean.length <= MAX_ACCOUNT_NAME) { "Pot name is longer than $MAX_ACCOUNT_NAME characters" }
        val duplicate = potDao.getAll().any { it.id != exceptId && it.name.equals(clean, ignoreCase = true) }
        require(!duplicate) { "A pot named \"$clean\" already exists" }
        return clean
    }

    /** The parts now, read inside the caller's transaction. */
    private suspend fun currentParts(): List<PotPart> = potParts(potMoveDao.getAll(), expenseDao.getPotted(), mainCurrency())

    /** Native balances of the given accounts, as [potMoveProblem] reads them (same rule as [observeCurrencyBalances]). */
    private suspend fun balancesFor(vararg stores: Store): Map<Store, Map<String, Long>> {
        val main = mainCurrency()
        return stores.distinct().associateWith { store ->
            val map = mutableMapOf<String, Long>()
            accountCurrencyDao.getForStore(store).forEach { map.putIfAbsent(it.currency, 0L) }
            expenseDao.nativeBalancesOf(store).forEach { map.merge(it.currency ?: main, it.total, Long::plus) }
            map
        }
    }

    /** The main currency: the code of the currency row marked main, else [DEFAULT_MAIN_CURRENCY]. */
    fun observeMainCurrency(): Flow<String> = currencyDao.observeMainCode().map { it ?: DEFAULT_MAIN_CURRENCY }

    private suspend fun mainCurrency(): String = currencyDao.mainCode() ?: DEFAULT_MAIN_CURRENCY

    /**
     * Native balance per account and currency (a row without currency counts in the main currency). A currency listed
     * for the account with no entries shows as 0. Accounts with neither are absent.
     */
    fun observeCurrencyBalances(): Flow<Map<Store, Map<String, Long>>> =
        combine(expenseDao.observeNativeBalances(), observeMainCurrency(), accountCurrencyDao.observeAll()) { rows, main, listed ->
            val result = mutableMapOf<Store, MutableMap<String, Long>>()
            for (row in rows) {
                result.getOrPut(row.store) { mutableMapOf() }.merge(row.currency ?: main, row.total, Long::plus)
            }
            for (row in listed) {
                result.getOrPut(row.store) { mutableMapOf() }.putIfAbsent(row.currency, 0L)
            }
            result.mapValues { it.value.toMap() }
        }

    /** Currencies that have entries in each account (a currency whose entries sum to zero counts too). */
    fun observeEntryCurrencies(): Flow<Map<Store, Set<String>>> =
        combine(expenseDao.observeNativeBalances(), observeMainCurrency()) { rows, main ->
            rows.groupBy({ it.store }, { it.currency ?: main }).mapValues { it.value.toSet() }
        }

    /** Currencies of each account in the order of their position. An account without rows is absent (it has the main currency only). */
    fun observeAccountCurrencies(): Flow<Map<Store, List<String>>> =
        accountCurrencyDao.observeAll().map { rows -> rows.groupBy({ it.store }, { it.currency }) }

    /**
     * Sets the currencies of an account; the first one is the form's default. Stores no rows when the result is the
     * main currency alone. A currency with entries in the account cannot be dropped. One transaction.
     */
    suspend fun setAccountCurrencies(store: Store, codes: List<String>) = db.withTransaction {
        require(codes.isNotEmpty()) { "An account needs at least one currency" }
        require(codes.distinct().size == codes.size) { "A currency is listed twice" }
        require(codes.all { CURRENCY_CODE.matches(it) }) { "Currency codes are three uppercase letters" }
        if (store != Store.BANK && store != Store.CASH) findAccount(store)
        val main = mainCurrency()
        val old = accountCurrencyDao.getForStore(store).map { it.currency }.ifEmpty { listOf(main) }
        for (code in old - codes.toSet()) {
            require(expenseDao.countInCurrency(store, code, main) == 0) { "Account ${store.name} has entries in $code; they must be removed first" }
        }
        accountCurrencyDao.deleteForStore(store)
        if (codes != listOf(main)) {
            accountCurrencyDao.insertAll(codes.mapIndexed { i, code -> AccountCurrencyEntity(store, code, i) })
        }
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
        val out = transferRow(transfer, transfer.from, outgoing = true)
        val outId = expenseDao.insert(out)
        val inId = expenseDao.insert(transferRow(transfer, transfer.to, outgoing = false).copy(peerId = outId))
        expenseDao.update(out.copy(id = outId, peerId = inId))
    }

    /** Rewrites both rows of the transfer that [rowId] belongs to (either row). Ids and links stay. */
    suspend fun updateAccountTransfer(rowId: Long, transfer: AccountTransfer) = db.withTransaction {
        checkAccountTransfer(transfer)
        val (out, into) = transferPair(rowId)
        expenseDao.update(transferRow(transfer, transfer.from, outgoing = true).copy(id = out.id, peerId = out.peerId))
        expenseDao.update(transferRow(transfer, transfer.to, outgoing = false).copy(id = into.id, peerId = into.peerId))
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
        val (out, into) = if (row.ownAmount() < 0) row to peer else peer to row
        val amountCents = if (into.currency == null) into.amountCents else -out.amountCents
        return AccountTransfer(out.date, amountCents, out.description, out.store, into.store, legOf(out), legOf(into))
    }

    /** The foreign amount of a transfer row, positive; null for a row in the main currency. */
    private fun legOf(row: ExpenseEntity): ForeignAmount? {
        val currency = row.currency ?: return null
        val native = row.nativeCents ?: return null
        return ForeignAmount(currency, abs(native), if (row.rateState == RateState.MANUAL) abs(row.amountCents) else null)
    }

    /** Row id to the store on the other side, for the rows of transfers between accounts. */
    fun observeTransferPeers(): Flow<Map<Long, Store>> =
        expenseDao.observePeers().map { rows -> rows.associate { it.id to it.store } }

    private suspend fun checkAccountTransfer(transfer: AccountTransfer) {
        val main = mainCurrency()
        val sentCode = transfer.sent?.currency ?: main
        val receivedCode = transfer.received?.currency ?: main
        require(transfer.from != transfer.to || sentCode != receivedCode) {
            "A transfer needs two different accounts, or two currencies within one account"
        }
        if (transfer.sent == null || transfer.received == null) {
            require(transfer.amountCents > 0) { "Transfer amount must be positive" }
        }
        for (leg in listOfNotNull(transfer.sent, transfer.received)) {
            require(leg.nativeCents > 0 && (leg.mainCents ?: 1L) > 0) { "Transfer amount must be positive" }
        }
    }

    /** The row of one side of [transfer]: out of [AccountTransfer.from] (negative) or into [AccountTransfer.to]. */
    private suspend fun transferRow(transfer: AccountTransfer, store: Store, outgoing: Boolean): ExpenseEntity {
        val leg = (if (outgoing) transfer.sent else transfer.received)?.let { if (outgoing) it.negated() else it }
        val money = moneyOf(
            amountCents = if (outgoing) -transfer.amountCents else transfer.amountCents,
            date = transfer.date,
            foreign = leg,
        )
        return movementRow(transfer.date, store, transfer.description.trim(), money)
    }

    /** The two rows of the transfer of [rowId], the one out (negative) first. */
    private suspend fun transferPair(rowId: Long): Pair<ExpenseEntity, ExpenseEntity> {
        val row = requireNotNull(expenseDao.getById(rowId)) { "Unknown row $rowId" }
        val peerId = requireNotNull(row.peerId) { "Row $rowId is not a transfer between accounts" }
        val peer = requireNotNull(expenseDao.getById(peerId)) { "Missing peer of row $rowId" }
        return if (row.ownAmount() < 0) row to peer else peer to row
    }

    /**
     * Month rows of a store filter. The rates are read only when a row is in another currency, so a ledger without foreign
     * rows queries the same as before.
     */
    private fun ledgerRows(store: Store?): Flow<LedgerRows> =
        expenseDao.observeMonthFlows(store).flatMapLatest { rows ->
            if (rows.all { it.currency == null }) {
                flowOf(LedgerRows(rows, emptyMap(), DEFAULT_MAIN_CURRENCY))
            } else {
                combine(rateDao.observeAll(), observeMainCurrency()) { rates, main ->
                    LedgerRows(rows, rates.groupBy { it.currency }, main)
                }
            }
        }

    /**
     * Balance at the end of [end]: per account and currency, the native balance times the rate on or before [end]
     * (the booked amounts where no rate is stored), so the last point equals [observeTotalBalance].
     */
    private fun balanceAt(ledger: LedgerRows, end: LocalDate): Long {
        val upTo = monthKey(end.year, end.monthValue)
        return ledger.rows.filter { it.month <= upTo }
            .groupBy { it.store to it.currency }
            .entries.sumOf { (key, list) ->
                val currency = key.second
                val booked = list.sumOf { it.delta }
                if (currency == null) {
                    booked
                } else {
                    val perUsd = perUsdOn(ledger.ratesByCode, currency, end)
                    val mainPerUsd = perUsdOn(ledger.ratesByCode, ledger.main, end)
                    if (perUsd != null && mainPerUsd != null) toMainCents(list.sumOf { it.nativeDelta }, perUsd, mainPerUsd) else booked
                }
            }
    }

    /** Twelve months of [year]; [store] null means all stores. Balances: see [balanceAt]. */
    fun observeMonthlyLedger(year: Int, store: Store?): Flow<List<PeriodTotals>> =
        combine(ledgerRows(store), observeSaleGains()) { ledger, gains ->
            val byMonth = ledger.rows.groupBy { it.month }
            val gainByMonth = gains.filter { store == null || it.store == store }
                .groupBy { monthKey(it.gain.date.year, it.gain.date.monthValue) }
                .mapValues { e -> e.value.sumOf { it.gain.gainCents } }
            (1..12).map { m ->
                val key = monthKey(year, m)
                val months = byMonth[key].orEmpty()
                val gained = gainByMonth[key] ?: 0L
                PeriodTotals(
                    m,
                    months.sumOf { it.earned } + gained,
                    months.sumOf { it.spent },
                    balanceAt(ledger, YearMonth.of(year, m).atEndOfMonth()),
                )
            }
        }

    /** One entry per year from the first to the last year with any row; empty if there are no rows. Balances: see [balanceAt]. */
    fun observeYearlyLedger(store: Store?): Flow<List<PeriodTotals>> =
        combine(ledgerRows(store), observeSaleGains()) { ledger, gains ->
            val byYear = ledger.rows.groupBy { it.month.substring(0, 4).toInt() }
            val gainsByYear = gains.filter { store == null || it.store == store }.groupBy { it.gain.date.year }
            val years = byYear.keys + gainsByYear.keys
            if (years.isEmpty()) {
                emptyList()
            } else {
                (years.min()..years.max()).map { y ->
                    val months = byYear[y].orEmpty()
                    val gained = gainsByYear[y].orEmpty().sumOf { it.gain.gainCents }
                    PeriodTotals(
                        y,
                        months.sumOf { it.earned } + gained,
                        months.sumOf { it.spent },
                        balanceAt(ledger, LocalDate.of(y, 12, 31)),
                    )
                }
            }
        }

    /** The rate of [code] per USD on or before [date] (USD is 1); null when none is stored. */
    private fun perUsdOn(ratesByCode: Map<String, List<RateEntity>>, code: String, date: LocalDate): Double? =
        if (code == USD) 1.0 else ratesByCode[code].orEmpty().filter { !it.date.isAfter(date) }.maxByOrNull { it.date }?.perUsd

    /**
     * The balance of every account and currency at today's newest rates, in the main currency. A currency with a
     * non-zero balance and no rate is listed in [TotalBalance.missing] and left out of the total.
     */
    fun observeTotalBalance(): Flow<TotalBalance> =
        combine(observeCurrencyBalances(), rateDao.observeLatest(), observeMainCurrency()) { balances, latest, main ->
            val perUsd = latest.associate { it.currency to it.perUsd } + (USD to 1.0)
            var cents = 0L
            val missing = mutableSetOf<String>()
            for (byCode in balances.values) {
                for ((code, native) in byCode) {
                    if (code == main) {
                        cents += native
                        continue
                    }
                    val codePerUsd = perUsd[code]
                    val mainPerUsd = perUsd[main]
                    if (codePerUsd != null && mainPerUsd != null) {
                        cents += toMainCents(native, codePerUsd, mainPerUsd)
                    } else if (native != 0L) {
                        missing += code
                    }
                }
            }
            TotalBalance(cents, missing)
        }

    /** Codes in use: every code the data uses, plus the main currency when another is in use; empty when all is in the main currency. */
    private fun inUse(used: List<String>, main: String): Set<String> {
        val others = used.toSet() - main
        return if (others.isEmpty()) emptySet() else others + main
    }

    /** Every currency the data uses (see [inUse]); empty when everything is in the main currency. */
    suspend fun currenciesInUse(): Set<String> = inUse(currencyDao.observeUsedCodes().first(), mainCurrency())

    /** The oldest day up to which the rates of the currencies in use (USD excluded) are known; null if one was never read. */
    fun observeRatesDate(): Flow<LocalDate?> =
        combine(currencyDao.observeUsedCodes(), currencyDao.observeAll(), observeMainCurrency()) { used, rows, main ->
            val codes = inUse(used, main) - USD
            val byCode = rows.associateBy { it.code }
            val dates = codes.map { byCode[it]?.ratesThrough }
            if (dates.isEmpty() || dates.any { it == null }) null else dates.filterNotNull().min()
        }

    /**
     * Fetches the rates of every currency in use (USD needs no request) and stores them in one transaction: the rates,
     * ratesThrough = [today] for each answer, then [recomputeProvisional]. History is asked from 10 days before the
     * stored end, or further back when the history does not reach the oldest foreign row, or back 400 days for a
     * currency with no rates. At most 4 requests run at once; two refreshes never interleave. Returns the codes whose
     * request failed (null answer, or an empty one while nothing is stored): they stay as they were.
     */
    suspend fun refreshRates(today: LocalDate = LocalDate.now(EXCHANGE_ZONE), fetch: RateFetch = defaultRateFetch): Set<String> =
        refreshLock.withLock {
            val main = mainCurrency()
            val codes = inUse(currencyDao.observeUsedCodes().first(), main) - USD
            if (codes.isEmpty()) return@withLock emptySet()
            val oldest = currencyDao.oldestForeignRowDate() ?: today
            val answers = fetchHistory(codes.associateWith { historyStart(it, oldest, today) }, today, fetch)
            val failed = failedCodes(answers)
            db.withTransaction {
                storeHistory(answers, failed, today, main)
                recomputeProvisional()
            }
            failed
        }

    /**
     * Makes sure the stored rates of [codes] reach back to 10 days before [oldest] and forward to [today], fetching what
     * does not. Call it before a bulk write that converts rows dated from [oldest] (the workbook import). Returns the codes
     * whose request failed; they keep what they had. USD needs no rates.
     */
    suspend fun ensureHistory(
        codes: Set<String>,
        oldest: LocalDate,
        today: LocalDate = LocalDate.now(EXCHANGE_ZONE),
        fetch: RateFetch = defaultRateFetch,
    ): Set<String> = refreshLock.withLock {
        val answers = fetchHistory(historyStarts(codes, oldest, today), today, fetch)
        val failed = failedCodes(answers)
        db.withTransaction {
            storeHistory(answers, failed, today, mainCurrency())
            recomputeProvisional()
        }
        failed
    }

    /** The codes of [codes] (USD excluded) whose stored history does not reach back to [oldest] and forward to [today], with the day each fetch starts from. */
    private suspend fun historyStarts(codes: Set<String>, oldest: LocalDate, today: LocalDate): Map<String, LocalDate> =
        codes.filter { it != USD && !covered(it, oldest, today) }.associateWith { historyStart(it, oldest, today) }

    /** True when the stored history of [code] reaches back to 10 days before [oldest] and forward to [today]. */
    private suspend fun covered(code: String, oldest: LocalDate, today: LocalDate): Boolean {
        val first = rateDao.firstDate(code) ?: return false
        val through = currencyDao.ratesThrough(code) ?: return false
        return !first.isAfter(oldest.minusDays(10)) && !through.isBefore(today)
    }

    /**
     * The day a fetch of [code] starts from: 10 days before [oldest] when the stored history does not reach it, else
     * 10 days before the stored end; at most 400 days back for a currency with no rates. Never after [today].
     */
    private suspend fun historyStart(code: String, oldest: LocalDate, today: LocalDate): LocalDate {
        val first = rateDao.firstDate(code)
        val through = currencyDao.ratesThrough(code)
        val back = oldest.minusDays(10)
        val from = when {
            first == null || through == null -> minOf(back, today.minusDays(400))
            first.isAfter(back) -> minOf(through.minusDays(10), back)
            else -> through.minusDays(10)
        }
        return minOf(from, today)
    }

    /** One request per code, four at a time, each from its start day to [today]. A null answer is a failed request. */
    private suspend fun fetchHistory(starts: Map<String, LocalDate>, today: LocalDate, fetch: RateFetch): Map<String, List<DayRate>?> =
        coroutineScope {
            val gate = Semaphore(4)
            starts.map { (code, from) ->
                code to async { gate.withPermit { fetch(code, minOf(from, today), today) } }
            }.associate { (code, job) -> code to job.await() }
        }

    /** Codes whose answer is missing, or empty while nothing is stored for them: they keep what they had. */
    private suspend fun failedCodes(answers: Map<String, List<DayRate>?>): Set<String> =
        answers.filter { (code, days) -> days == null || (days.isEmpty() && rateDao.firstDate(code) == null) }.keys

    /**
     * Stores the answers that are not [failed], each with ratesThrough = [today]. The caller runs it in a transaction.
     * An empty answer deletes nothing.
     */
    private suspend fun storeHistory(answers: Map<String, List<DayRate>?>, failed: Set<String>, today: LocalDate, main: String) {
        for ((code, days) in answers) {
            if (code in failed) continue
            if (!days.isNullOrEmpty()) storeDays(code, days)
            currencyDao.upsertAll(listOf(CurrencyEntity(code, main = code == main, ratesThrough = today)))
        }
    }

    /**
     * The answer replaces what is stored from its first day on: a live price kept for a day Yahoo has since closed, or
     * dropped, must not stay. Rows before that day stay.
     */
    private suspend fun storeDays(code: String, days: List<DayRate>) {
        rateDao.deleteFrom(code, days.minOf { it.date })
        rateDao.upsertAll(days.map { RateEntity(code, it.date, it.perUsd) })
    }

    /**
     * For the forms: makes sure a rate before [date] is stored for [currency] and for the main currency, asking for the
     * history from 10 days before [date] only when one is missing. True when [convert] works for [currency] on [date].
     */
    suspend fun ensureRates(
        currency: String,
        date: LocalDate,
        today: LocalDate = LocalDate.now(EXCHANGE_ZONE),
        fetch: RateFetch = defaultRateFetch,
    ): Boolean = refreshLock.withLock {
        val main = mainCurrency()
        for (code in listOf(currency, main).distinct().filter { it != USD }) {
            if (rateDao.lastBefore(code, date) != null) continue
            // An entry dated after today asks from today, not from a day in the future.
            val days = fetch(code, minOf(date, today).minusDays(10), today) ?: return@withLock false
            if (days.isNotEmpty()) db.withTransaction { storeDays(code, days) }
        }
        convert(currency, 1L, date) != null
    }

    /** Date and currency (null = main) of every stored row that has money in it: expenses, trades, crypto transfers. */
    private suspend fun storedRows(): List<Pair<LocalDate, String?>> =
        expenseDao.getAll().map { it.date to it.currency } +
            tradeDao.getAll().map { it.date to it.currency } +
            cryptoTransferDao.getAll().map { it.date to it.currency }

    /** A budget or a price is stored: it is converted too, so the rates of the old main currency are needed. */
    private suspend fun hasBudgetOrPrice(): Boolean =
        categoryDao.getAll().any { it.budgetCents != null } || priceDao.getAll().isNotEmpty()

    /** True when a row, a trade, a crypto transfer, a budget or a price is stored: a change of the main currency then asks first. */
    suspend fun hasStoredData(): Boolean = storedRows().isNotEmpty() || hasBudgetOrPrice() || potDao.getAll().isNotEmpty()

    /**
     * Makes [code] the main currency. Each row keeps its own amount: a row in the old main currency becomes a row in it
     * (its amount is the native one), a row in [code] loses its currency, any other row is converted again at its date.
     * A transfer with one side in [code] books that side's amount on the other side, typed (MANUAL). Budgets and prices
     * move at the newest rates, never below 1 cent. Accounts with entries and no list get the old main currency.
     *
     * The rates are read first, from 10 days before the oldest row. Returns the codes whose rates failed to load or are
     * missing: then nothing has changed. Otherwise the change is one transaction and the result is empty. Nothing stored
     * yet: no request, only the choice is stored. An unknown code is refused.
     */
    suspend fun changeMainCurrency(code: String, today: LocalDate = LocalDate.now(EXCHANGE_ZONE), fetch: RateFetch = defaultRateFetch): Set<String> =
        refreshLock.withLock {
            require(code in CURRENCY_CODES) { "Unknown currency $code" }
            val old = mainCurrency()
            if (code == old) return@withLock emptySet()
            val dated = storedRows()
            val plans = hasBudgetOrPrice()
            val needed = if (dated.isEmpty() && !plans) {
                emptySet()
            } else {
                val oldInUse = dated.any { it.second == null } || plans
                (dated.mapNotNullTo(mutableSetOf()) { it.second } + listOfNotNull(old.takeIf { oldInUse }) + code) - USD
            }
            val answers = fetchHistory(historyStarts(needed, dated.minOfOrNull { it.first } ?: today, today), today, fetch)
            val failed = failedCodes(answers)
            if (failed.isNotEmpty()) return@withLock failed
            try {
                db.withTransaction {
                    storeHistory(answers, emptySet(), today, old)
                    switchMainCurrency(old, code)
                }
                emptySet()
            } catch (e: MissingRates) {
                e.codes
            }
        }

    /** The writes of [changeMainCurrency], in its transaction. Computes everything first and throws [MissingRates] before any write. */
    private suspend fun switchMainCurrency(old: String, new: String) {
        val table = rateTable()
        val missing = mutableSetOf<String>()
        val expenses = expenseDao.getAll()
        val byId = expenses.associateBy { it.id }
        val nextExpenses = expenses.map { row ->
            val peer = row.peerId?.let { byId[it] }
            // The side in the new main currency books its amount; the other side takes it, typed, with its own native amount.
            val money = if (peer != null && peer.currency == new && row.currency != new) {
                Money(-(peer.nativeCents ?: peer.amountCents), row.currency ?: old, row.nativeCents ?: row.amountCents, RateState.MANUAL)
            } else {
                row.money().toMain(row.date, old, new, table, missing)
            }
            row to money
        }
        val nextTrades = tradeDao.getAll().map { it to it.money().toMain(it.date, old, new, table, missing) }
        val nextTransfers = cryptoTransferDao.getAll().map { it to it.money().toMain(it.date, old, new, table, missing) }
        // Budgets and prices: at the newest rates, half up, never below 1 cent.
        val latestCents = { cents: Long ->
            table.convertLatest(old, new, cents) ?: run {
                missing += table.absentLatest(old, new)
                cents
            }
        }
        val budgets = categoryDao.getAll().mapNotNull { c -> c.budgetCents?.let { c.copy(budgetCents = maxOf(1L, latestCents(it))) } }
        val prices = priceDao.getAll().map { it.copy(priceCents = maxOf(1L, latestCents(it.priceCents))) }
        if (missing.isNotEmpty()) throw MissingRates(missing)

        for ((row, money) in nextExpenses) {
            requireMoney(new, money.currency, money.nativeCents, money.rateState, money.amountCents)
            expenseDao.update(row.withMoney(money))
        }
        for ((row, money) in nextTrades) {
            requireMoney(new, money.currency, money.nativeCents, money.rateState, money.amountCents)
            tradeDao.update(row.withMoney(money))
        }
        for ((row, money) in nextTransfers) {
            requireMoney(new, money.currency, money.nativeCents, money.rateState, money.amountCents)
            cryptoTransferDao.update(row.withMoney(money))
        }
        budgets.forEach { categoryDao.update(it) }
        prices.forEach { priceDao.upsert(it) }

        // An account with entries and no list gets the old main currency; a list of only the new one is stored as none.
        val lists = accountCurrencyDao.getAll().groupBy({ it.store }, { it.currency }).toMutableMap()
        for (store in expenses.map { it.store }.toSet()) if (store !in lists) lists[store] = listOf(old)
        accountCurrencyDao.deleteAll()
        for ((store, codes) in lists) {
            if (codes != listOf(new)) accountCurrencyDao.insertAll(codes.mapIndexed { i, c -> AccountCurrencyEntity(store, c, i) })
        }

        val currencies = currencyDao.getAll().associateBy { it.code }.mapValues { it.value.copy(main = false) }.toMutableMap()
        currencies[new] = (currencies[new] ?: CurrencyEntity(new, main = false, ratesThrough = null)).copy(main = true)
        currencyDao.upsertAll(currencies.values.toList())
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

    /**
     * Replaces the single manual opening row of [store] in [currency] (null = the main currency); [cents] 0 removes it.
     * Signed: positive is money in. [cents] is in [currency]; [mainCents] is its main-currency value when the user typed
     * it, otherwise the rate gives it.
     */
    suspend fun setOpeningBalance(store: Store, cents: Long, date: LocalDate, currency: String? = null, mainCents: Long? = null) = db.withTransaction {
        val main = mainCurrency()
        val foreign = currency?.takeIf { it != main }
        expenseDao.deleteManualOpening(store, foreign ?: main, main)
        if (cents != 0L) {
            expenseDao.insert(
                ExpenseEntity(
                    date = date,
                    amountCents = mainCents ?: cents,
                    description = "",
                    categoryId = null,
                    store = store,
                    method = PaymentMethod.DIRECT,
                    source = Source.MANUAL,
                    sourceRef = null,
                    kind = TxKind.OPENING,
                    currency = foreign,
                    nativeCents = foreign?.let { cents },
                    rateState = if (foreign != null && mainCents != null) RateState.MANUAL else null,
                ).settled(),
            )
        }
    }

    /** Manual opening balance per store and currency: the amount in that currency and its date. */
    fun observeManualOpenings(): Flow<Map<Store, Map<String, Pair<Long, LocalDate>>>> =
        combine(expenseDao.observeManualOpenings(), observeMainCurrency()) { rows, main ->
            rows.groupBy { it.store }.mapValues { (_, list) ->
                list.associate { (it.currency ?: main) to ((it.nativeCents ?: it.amountCents) to it.date) }
            }
        }

    /** The main-currency value a manual opening in [currency] was typed with; null when the rate gives it. */
    suspend fun manualOpeningMain(store: Store, currency: String): Long? {
        val main = mainCurrency()
        return expenseDao.observeManualOpenings().first()
            .firstOrNull { it.store == store && (it.currency ?: main) == currency && it.rateState == RateState.MANUAL }
            ?.amountCents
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
     * The workbook is in euro: with another main currency every amount becomes a euro row converted at its date, and the
     * accounts take euro in their list. Call [ensureHistory] first with euro and the main currency from the oldest row;
     * a row with no rate throws before anything is deleted.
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
        // Every amount is converted before anything is deleted: a missing rate leaves the data as it was.
        val main = mainCurrency()
        val table = if (main == WORKBOOK_CURRENCY) null else rateTable()
        val expenseMoney = expenses.map { importedMoney(it.amountCents, it.date, table, main) }
        val tradeMoney = trades.map { importedMoney(it.amountCents, it.date, table, main) }
        val cryptoTradeMoney = cryptoTrades.map { importedMoney(it.amountCents, it.date, table, main) }
        val cryptoTransferMoney = cryptoTransfers.map { importedMoney(it.amountCents, it.date, table, main) }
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
        // The workbook is the source of truth for a store whose euro opening balance it contains; other currencies stay.
        expenses.filter { it.kind == TxKind.OPENING }.map { it.store }.toSet()
            .forEach { expenseDao.deleteManualOpening(it, WORKBOOK_CURRENCY, main) }
        // A workbook store that has no account yet gets one (postal); existing accounts are left as they are.
        val known = accountDao.getAll().map { it.store }.toSet()
        expenses.map { it.store }.distinct()
            .filter { it != Store.BANK && it != Store.CASH && it !in known }
            .forEach { accountDao.insert(AccountEntity(store = it, name = null)) }
        if (table != null) expenses.map { it.store }.distinct().forEach { addAccountCurrencies(it, main, listOf(WORKBOOK_CURRENCY)) }
        val movementByTitoliRow = mutableMapOf<Int, Long>()
        for ((e, money) in expenses.zip(expenseMoney)) {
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
                ).withMoney(money),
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
                ).withMoney(tradeMoney[i])
            },
        )
        tradeDao.insertAll(
            cryptoTrades.mapIndexed { i, it ->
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
                ).withMoney(cryptoTradeMoney[i])
            },
        )
        cryptoTransferDao.insertAll(
            cryptoTransfers.mapIndexed { i, it ->
                CryptoTransferEntity(
                    date = it.date,
                    amountCents = it.amountCents,
                    note = it.note,
                    source = Source.IMPORT,
                    movementId = null,
                ).withMoney(cryptoTransferMoney[i])
            },
        )
    }

    /**
     * Replaces all CASHEW rows; every other row is kept. [accounts] maps each account name of [rows] (trimmed,
     * ignoring case) to its store, or null for a new account: a new account takes the name, or reuses an account
     * of that name. Categories resolve as in [replaceImported]. A row in a currency other than the main one is
     * converted at its date (call [ensureHistory] first); a row with no rate throws before anything is deleted.
     * An account takes the currencies of its rows after the ones it has. One transaction.
     */
    suspend fun replaceCashew(rows: List<CashewRow>, accounts: Map<String, Store?>) = db.withTransaction {
        val main = mainCurrency()
        val table = rateTable()
        // Every amount is checked and converted before anything is deleted.
        val money = rows.map { r ->
            require(
                when (r.kind) {
                    TxKind.EXPENSE, TxKind.TRANSFER -> r.amountCents != 0L
                    TxKind.INCOME -> r.amountCents > 0
                    TxKind.OPENING -> false
                },
            ) { "Cashew amount is not valid for ${r.kind}: Cashew!${r.row}" }
            ownMoney(r.currency, r.amountCents, r.date, table, main)
        }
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
        val currenciesOf = mutableMapOf<Store, MutableList<String>>()
        for ((r, m) in rows.zip(money)) {
            val categoryId = when (r.kind) {
                TxKind.TRANSFER, TxKind.OPENING -> null
                TxKind.EXPENSE -> categories.resolve(CategoryKind.EXPENSE, requireNotNull(r.category))
                TxKind.INCOME -> categories.resolve(CategoryKind.INCOME, requireNotNull(r.category))
            }
            val store = storeOf(r.account)
            val listed = currenciesOf.getOrPut(store) { mutableListOf() }
            if (r.currency !in listed) listed += r.currency
            expenseDao.insert(
                ExpenseEntity(
                    date = r.date,
                    amountCents = r.amountCents,
                    description = r.description,
                    categoryId = categoryId,
                    store = store,
                    method = PaymentMethod.DIRECT,
                    source = Source.CASHEW,
                    sourceRef = "Cashew!${r.row}",
                    kind = r.kind,
                ).withMoney(m),
            )
        }
        currenciesOf.forEach { (store, codes) -> if (codes.isNotEmpty()) addAccountCurrencies(store, main, codes) }
    }

    /** The store of the user's account named [name] (ignoring case), or a new one. Names are cut to [MAX_ACCOUNT_NAME]. */
    private suspend fun accountNamed(name: String): Store {
        val clean = cashewAccountName(name)
        return accountDao.getAll().firstOrNull { it.name?.equals(clean, ignoreCase = true) == true }?.store
            ?: addAccount(clean)
    }

    /**
     * Inserts a row. A row in another currency takes its main amount from the rate on its date, unless its rateState is
     * MANUAL (then [ExpenseEntity.amountCents] is kept). Refused without a rate or when the money fields break the invariant.
     * The pot cover ([ExpenseEntity.potId], [ExpenseEntity.potCents]) is decided here, whatever the caller passed.
     */
    suspend fun addExpense(expense: ExpenseEntity): Long = db.withTransaction {
        expenseDao.insert(expense.settled().covered(stored = null))
    }

    /** Converts [nativeCents] of [currency] on [date] to the main currency: see [rateOn]. Null when there is no rate. */
    suspend fun convert(currency: String, nativeCents: Long, date: LocalDate): Converted? {
        val main = mainCurrency()
        if (currency == main) return Converted(nativeCents, null)
        val quote = rateOn(currency, main, date) ?: return null
        return Converted(quote.mainCents(nativeCents), quote.state)
    }

    /** The rate [convert] uses for [currency] on [date]; null for the main currency or when none is stored. */
    suspend fun quote(currency: String, date: LocalDate): RateQuote? {
        val main = mainCurrency()
        return if (currency == main) null else rateOn(currency, main, date)
    }

    /** Value of 1 unit of [currency] in the main currency from the newest stored rate; null if there is none. */
    suspend fun latestRate(currency: String): Double? = observeLatestRates().first()[currency]

    /**
     * Value of 1 unit of each currency in the main currency, from the newest stored rates. The main currency is 1.0;
     * without a stored rate for the main currency (and when it is not USD) only that 1.0 is returned.
     */
    fun observeLatestRates(): Flow<Map<String, Double>> =
        combine(rateDao.observeLatest(), observeMainCurrency()) { rates, main ->
            val perUsd = rates.associate { it.currency to it.perUsd } + (USD to 1.0)
            val mainPerUsd = perUsd[main] ?: return@combine mapOf(main to 1.0)
            perUsd.mapValues { mainPerUsd / it.value }
        }

    /** Converts again every PROVISIONAL row with the rates stored now. A row without a rate keeps its amount. MANUAL and FINAL rows never change. */
    suspend fun recomputeProvisional() = db.withTransaction {
        val main = mainCurrency()
        val table = rateTable()
        expenseDao.getAll().filter { it.rateState == RateState.PROVISIONAL }.forEach { row ->
            val currency = row.currency ?: return@forEach
            val native = row.nativeCents ?: return@forEach
            val converted = table.convert(currency, main, native, row.date) ?: return@forEach
            expenseDao.update(row.copy(amountCents = converted.amountCents, rateState = converted.state))
        }
        tradeDao.getAll().filter { it.rateState == RateState.PROVISIONAL }.forEach { row ->
            val currency = row.currency ?: return@forEach
            val native = row.nativeCents ?: return@forEach
            val converted = table.convert(currency, main, native, row.date) ?: return@forEach
            tradeDao.update(row.copy(amountCents = converted.amountCents, rateState = converted.state))
        }
        cryptoTransferDao.getAll().filter { it.rateState == RateState.PROVISIONAL }.forEach { row ->
            val currency = row.currency ?: return@forEach
            val native = row.nativeCents ?: return@forEach
            val converted = table.convert(currency, main, native, row.date) ?: return@forEach
            cryptoTransferDao.update(row.copy(amountCents = converted.amountCents, rateState = converted.state))
        }
    }

    /** Every stored rate and currency row, for bulk conversions (see [RateTable]). */
    private suspend fun rateTable() = RateTable(rateDao.getAll(), currencyDao.getAll())

    /**
     * Rate from [from] to [to] on [date], as perUsd(to) / perUsd(from), each the last stored rate before [date]. Null if
     * either has none. The state is given by [rateBetween].
     */
    private suspend fun rateOn(from: String, to: String, date: LocalDate): RateQuote? {
        val fromRow = if (from == USD) null else rateDao.lastBefore(from, date) ?: return null
        val toRow = if (to == USD) null else rateDao.lastBefore(to, date) ?: return null
        val throughs = listOf(from, to).associateWith { currencyDao.ratesThrough(it) }
        val (rate, state) = rateBetween(from, to, date, fromRow?.perUsd ?: 1.0, toRow?.perUsd ?: 1.0, throughs)
        return RateQuote(rate, listOfNotNull(fromRow?.date, toRow?.date).max(), state)
    }

    /**
     * Resolves the money fields of a row whose main amount is [amountCents]. A row in the main currency is checked as it
     * is. A MANUAL row keeps its amount. Any other foreign row takes the main amount from the rate on [date].
     */
    private suspend fun settle(amountCents: Long, date: LocalDate, currency: String?, nativeCents: Long?, rateState: RateState?): Money {
        val main = mainCurrency()
        if (currency == null || rateState == RateState.MANUAL) {
            requireMoney(main, currency, nativeCents, rateState, amountCents)
            return Money(amountCents, currency, nativeCents, rateState)
        }
        val native = requireNotNull(nativeCents) { "A row in $currency needs its native amount" }
        val converted = convert(currency, native, date)
            ?: throw IllegalArgumentException("No exchange rate for $currency on $date; enter the amount in $main")
        requireMoney(main, currency, native, converted.state, converted.amountCents)
        return Money(converted.amountCents, currency, native, converted.state)
    }

    /** Money of a row whose main amount is [amountCents], unless [foreign] gives it. */
    private suspend fun moneyOf(amountCents: Long, date: LocalDate, foreign: ForeignAmount?): Money =
        settle(
            amountCents = foreign?.mainCents ?: amountCents,
            date = date,
            currency = foreign?.currency,
            nativeCents = foreign?.nativeCents,
            rateState = foreign?.let { if (it.mainCents != null) RateState.MANUAL else null },
        )

    private suspend fun ExpenseEntity.settled(): ExpenseEntity = withMoney(settle(amountCents, date, currency, nativeCents, rateState))

    /**
     * The pot cover of this row, settled. A refund or a non-expense row has none. A stored row with the same pot, account,
     * currency and native amount keeps its cover. Otherwise the cover is what the pot holds there (the stored row's own
     * cover included when it was in that pot), at most the native amount; the rest comes from the free money.
     */
    private suspend fun ExpenseEntity.covered(stored: ExpenseEntity?): ExpenseEntity {
        val pot = potId
        val native = nativeCents ?: amountCents
        if (kind != TxKind.EXPENSE || native <= 0L || pot == null) return copy(potId = null, potCents = null)
        requirePot(pot)
        val main = mainCurrency()
        val cur = currency ?: main
        val sameSlot = stored != null && stored.potId == pot && stored.store == store && (stored.currency ?: main) == cur
        if (sameSlot && (stored.nativeCents ?: stored.amountCents) == native) return copy(potId = pot, potCents = stored.potCents)
        var available = potPartCents(currentParts(), pot, store, cur)
        if (sameSlot) available += stored.potCents ?: 0L
        val cover = potCover(native, available)
        return if (cover == 0L) copy(potId = null, potCents = null) else copy(potId = pot, potCents = cover)
    }

    /** Removes the practice rows of the first-run tour; imported and manual rows are not touched. */
    suspend fun deleteTutorialRows() = expenseDao.deleteTutorialRows()

    /** True if the ledger has any row (used to decide whether the tour starts on its own). */
    suspend fun hasLedgerRows(): Boolean = expenseDao.countRows() > 0

    /** Refuses rows that are the account movement of a trade or a crypto transfer, or one side of a transfer between accounts: those change only through their owner. */
    suspend fun updateExpense(expense: ExpenseEntity) = db.withTransaction {
        refuseTradeMovement(expense.id)
        expenseDao.update(expense.settled().covered(stored = expenseDao.getById(expense.id)))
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
        foreign: ForeignAmount? = null,
    ): Long = db.withTransaction {
        val clean = checkTrade(ticker, quantity, foreign?.nativeCents ?: amountCents)
        val money = moneyOf(amountCents, date, foreign)
        val movementId = if (store == null) {
            require(side == TradeSide.BUY) { "Only a purchase can be a gift" }
            null
        } else {
            insertTradeMovement(date, clean, side, quantity, money, store)
        }
        tradeDao.insert(
            TradeEntity(
                date = date,
                ticker = clean,
                side = side,
                quantity = quantity,
                amountCents = money.amountCents,
                note = note.trim(),
                source = Source.MANUAL,
                movementId = movementId,
            ).withMoney(money),
        )
    }

    /** Balance-only movement of a manual trade on [store] (a purchase takes money out). Returns its id. */
    private suspend fun insertTradeMovement(date: LocalDate, clean: String, side: TradeSide, quantity: Double, money: Money, store: Store): Long =
        expenseDao.insert(movementRow(date, store, movementText(clean, quantity), money.forSide(side)))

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
        foreign: ForeignAmount? = null,
    ) = db.withTransaction {
        val existing = requireNotNull(tradeDao.getById(id)) { "Unknown trade $id" }
        require(existing.asset == AssetClass.STOCK) { "Crypto trades are changed with updateCryptoTrade" }
        require(existing.movementId != null || existing.source == Source.MANUAL) { "Imported trades cannot be changed" }
        require(store != null || side == TradeSide.BUY) { "Only a purchase can be a gift" }
        require(store != null || existing.source == Source.MANUAL) { "Imported trades cannot become gifts" }
        val clean = checkTrade(ticker, quantity, foreign?.nativeCents ?: amountCents)
        val money = moneyOf(amountCents, date, foreign)
        val oldMovementId = existing.movementId
        val movementId = when {
            oldMovementId == null -> store?.let { insertTradeMovement(date, clean, side, quantity, money, it) }
            store == null -> {
                expenseDao.deleteById(oldMovementId)
                null
            }
            else -> {
                val movement = requireNotNull(expenseDao.getById(oldMovementId)) { "Missing movement for trade $id" }
                expenseDao.update(
                    movement.copy(
                        date = date,
                        description = movementText(clean, quantity),
                        store = store,
                    ).withMoney(money.forSide(side)),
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
                amountCents = money.amountCents,
                note = note.trim(),
                movementId = movementId,
            ).withMoney(money),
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

    /**
     * Cash on the crypto exchange kept per currency: each amount is in its own currency (a row without one is the main
     * currency). The total converts each currency at the newest rates.
     */
    fun observeExchangeCash(): Flow<ExchangeCash> =
        combine(
            cryptoTransferDao.observeAll(),
            tradeDao.observeByAsset(AssetClass.CRYPTO),
            rateDao.observeAll(),
            currencyDao.observeAll(),
            observeMainCurrency(),
        ) { transfers, trades, rates, currencies, main ->
            val table = RateTable(rates, currencies)
            fun codeOf(currency: String?) = currency ?: main
            val byCurrency = (transfers.map { codeOf(it.currency) } + trades.map { codeOf(it.currency) }).distinct().associateWith { code ->
                cryptoCash(
                    transfers.filter { codeOf(it.currency) == code }.map { it.nativeCents ?: it.amountCents },
                    trades.filter { codeOf(it.currency) == code }.map {
                        Trade(it.date, it.ticker, it.side, it.quantity, it.nativeCents ?: it.amountCents, it.note, it.id)
                    },
                )
            }
            var total = 0L
            val missing = mutableSetOf<String>()
            for ((code, cash) in byCurrency) {
                val converted = table.convertLatest(code, main, cash.cashCents)
                if (converted != null) {
                    total += converted
                } else if (cash.cashCents != 0L) {
                    missing += code
                }
            }
            ExchangeCash(byCurrency, total, missing)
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
        foreign: ForeignAmount? = null,
    ): Long {
        val clean = checkTrade(coin, quantity, foreign?.nativeCents ?: amountCents)
        val money = moneyOf(amountCents, date, foreign)
        return tradeDao.insert(
            TradeEntity(
                date = date,
                ticker = clean,
                side = side,
                quantity = quantity,
                amountCents = money.amountCents,
                note = note.trim(),
                source = Source.MANUAL,
                movementId = null,
                asset = AssetClass.CRYPTO,
            ).withMoney(money),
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
        foreign: ForeignAmount? = null,
    ) = db.withTransaction {
        val existing = requireNotNull(tradeDao.getById(id)) { "Unknown trade $id" }
        require(existing.asset == AssetClass.CRYPTO) { "Trade $id is not a crypto trade" }
        require(existing.source != Source.IMPORT) { "Imported trades cannot be changed" }
        val clean = checkTrade(coin, quantity, foreign?.nativeCents ?: amountCents)
        val money = moneyOf(amountCents, date, foreign)
        tradeDao.update(
            existing.copy(
                date = date,
                ticker = clean,
                side = side,
                quantity = quantity,
                amountCents = money.amountCents,
                note = note.trim(),
            ).withMoney(money),
        )
    }

    /**
     * Records a manual crypto deposit (positive) or withdrawal (negative) with its balance-only movement on [store]
     * in one transaction: a deposit is money out of the account. Returns the transfer id.
     */
    suspend fun addCryptoTransfer(date: LocalDate, amountCents: Long, note: String, store: Store, foreign: ForeignAmount? = null): Long = db.withTransaction {
        require((foreign?.nativeCents ?: amountCents) != 0L) { "Crypto transfer amount must not be zero" }
        val money = moneyOf(amountCents, date, foreign)
        val movementId = expenseDao.insert(movementRow(date, store, CRYPTO_MOVEMENT_TEXT, money.negated()))
        cryptoTransferDao.insert(
            CryptoTransferEntity(
                date = date,
                amountCents = money.amountCents,
                note = note.trim(),
                source = Source.MANUAL,
                movementId = movementId,
            ).withMoney(money),
        )
    }

    /** Changes a manual crypto transfer and its movement together. Imported transfers have no movement, so they cannot change here. */
    suspend fun updateCryptoTransfer(id: Long, date: LocalDate, amountCents: Long, note: String, store: Store, foreign: ForeignAmount? = null) = db.withTransaction {
        require((foreign?.nativeCents ?: amountCents) != 0L) { "Crypto transfer amount must not be zero" }
        val existing = requireNotNull(cryptoTransferDao.getById(id)) { "Unknown crypto transfer $id" }
        val movementId = requireNotNull(existing.movementId) { "Imported crypto transfers cannot be changed" }
        val movement = requireNotNull(expenseDao.getById(movementId)) { "Missing movement for crypto transfer $id" }
        val money = moneyOf(amountCents, date, foreign)
        expenseDao.update(movement.copy(date = date, store = store).withMoney(money.negated()))
        cryptoTransferDao.update(existing.copy(date = date, note = note.trim()).withMoney(money))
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
        val main = mainCurrency()
        val table = if (main == WORKBOOK_CURRENCY) null else rateTable()
        val money = trades.map { importedMoney(it.amountCents, it.date, table, main) }
        tradeDao.deleteBySource(Source.IMPORT)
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
                    movementId = null,
                ).withMoney(money[i])
            },
        )
    }

    /**
     * Money of a workbook amount in euro: itself when the main currency is euro, else an euro row (see [ownMoney]).
     */
    private fun importedMoney(eur: Long, date: LocalDate, table: RateTable?, main: String): Money =
        if (table == null) Money(eur, null, null, null) else ownMoney(WORKBOOK_CURRENCY, eur, date, table, main)

    /**
     * Money of [cents] in [currency]: itself when [currency] is the main one, else a row of [currency] with its native
     * amount whose main amount comes from the rate on [date]. Throws when the rate is missing;
     * see [ensureHistory] for the history that makes it present.
     */
    private fun ownMoney(currency: String, cents: Long, date: LocalDate, table: RateTable, main: String): Money {
        if (currency == main) return Money(cents, null, null, null)
        val converted = table.convert(currency, main, cents, date)
            ?: throw IllegalArgumentException("No exchange rate for $currency or $main on $date; fetch the history first")
        return Money(converted.amountCents, currency, cents, converted.state)
    }

    /**
     * Adds [added] to the currencies of [store], after the ones it has. An account with no list has its main currency
     * (when it has rows in it) or nothing as its base. An account that ends with the main currency alone keeps no list.
     * Call it after the rows of the import are written, or before them when the store has none yet.
     */
    private suspend fun addAccountCurrencies(store: Store, main: String, added: Collection<String>) {
        val listed = accountCurrencyDao.getForStore(store).map { it.currency }
        val base = listed.ifEmpty { if (expenseDao.countInCurrency(store, main, main) > 0) listOf(main) else emptyList() }
        val next = base + added.distinct().filter { it !in base }
        if (next.size == base.size) return
        accountCurrencyDao.deleteForStore(store)
        if (next != listOf(main)) accountCurrencyDao.insertAll(next.mapIndexed { i, code -> AccountCurrencyEntity(store, code, i) })
    }

    /** Returns the trimmed ticker. */
    private fun checkTrade(ticker: String, quantity: Double, amountCents: Long): String {
        val clean = ticker.trim()
        require(clean.isNotBlank()) { "Ticker must not be blank" }
        require(quantity > 0.0 && quantity.isFinite()) { "Quantity must be positive" }
        require(amountCents > 0) { "Amount must be positive" }
        return clean
    }

    /** Balance-only row of a transfer-like movement on [store]. */
    private fun movementRow(date: LocalDate, store: Store, description: String, money: Money) = ExpenseEntity(
        date = date,
        amountCents = money.amountCents,
        description = description,
        categoryId = null,
        store = store,
        method = PaymentMethod.DIRECT,
        source = Source.MANUAL,
        sourceRef = null,
        kind = TxKind.TRANSFER,
        currency = money.currency,
        nativeCents = money.nativeCents,
        rateState = money.rateState,
    )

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
            currencies = currencyDao.getAll(),
            accountCurrencies = accountCurrencyDao.getAll(),
            rates = rateDao.getAll(),
            pots = potDao.getAll(),
            potMoves = potMoveDao.getAll(),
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
            accountCurrencyDao.deleteAll()
            currencyDao.deleteAll()
            rateDao.deleteAll()
            potMoveDao.deleteAll()
            potDao.deleteAll()
            val categoryIds = data.categories.map { it.id }.toSet()
            require(data.expenses.all { it.categoryId == null || it.categoryId in categoryIds }) { "Expense with a missing category" }
            require(data.rules.all { it.categoryId == null || it.categoryId in categoryIds }) { "Rule with a missing category" }
            val main = data.currencies.firstOrNull { it.main }?.code ?: DEFAULT_MAIN_CURRENCY
            data.expenses.forEach { requireMoney(main, it.currency, it.nativeCents, it.rateState, it.amountCents) }
            data.trades.forEach { requireMoney(main, it.currency, it.nativeCents, it.rateState, it.amountCents) }
            data.cryptoTransfers.forEach { requireMoney(main, it.currency, it.nativeCents, it.rateState, it.amountCents) }
            val potIds = data.pots.map { it.id }.toSet()
            require(data.potMoves.all { it.potId in potIds }) { "Pot move with a missing pot" }
            require(data.expenses.all { it.potId == null || it.potId in potIds }) { "Expense with a missing pot" }
            require(data.expenses.all { (it.potId == null) == (it.potCents == null) }) { "Expense with a pot but no covered amount" }
            categoryDao.insertAll(data.categories)
            accountDao.insertAll(data.accounts)
            currencyDao.upsertAll(data.currencies)
            accountCurrencyDao.insertAll(data.accountCurrencies)
            rateDao.upsertAll(data.rates)
            expenseDao.insertAll(data.expenses)
            ruleDao.insertAll(data.rules)
            tradeDao.insertAll(data.trades)
            priceDao.insertAll(data.prices)
            cryptoTransferDao.insertAll(data.cryptoTransfers)
            potDao.insertAll(data.pots)
            potMoveDao.insertAll(data.potMoves)
        }
    }
}

/** Id of the income category that holds sale gains: Investment income, or Other income if that is gone. */
/** The parts of the pots from their moves and the expenses they paid (an expense without currency is in the main one). Zero parts left out. */
private fun potParts(moves: List<PotMoveEntity>, expenses: List<ExpenseEntity>, main: String): List<PotPart> {
    val sums = mutableMapOf<Triple<Long, Store, String>, Long>()
    for (move in moves) sums.merge(Triple(move.potId, move.store, move.currency), move.cents, Long::plus)
    for (row in expenses) {
        val pot = row.potId ?: continue
        sums.merge(Triple(pot, row.store, row.currency ?: main), -(row.potCents ?: 0L), Long::plus)
    }
    return sums.filterValues { it != 0L }.map { (key, cents) -> PotPart(key.first, key.second, key.third, cents) }
}

private fun gainCategoryId(categories: List<CategoryEntity>): Long? {
    val income = categories.filter { it.kind == CategoryKind.INCOME }
    return (income.firstOrNull { it.key == INVESTMENT_INCOME_CATEGORY_KEY } ?: income.firstOrNull { it.key == OTHER_INCOME_CATEGORY_KEY })?.id
}

private fun ForeignAmount.negated() = ForeignAmount(currency, -nativeCents, mainCents?.let { -it })

private fun ExpenseEntity.withMoney(m: Money) =
    copy(amountCents = m.amountCents, currency = m.currency, nativeCents = m.nativeCents, rateState = m.rateState)

private fun TradeEntity.withMoney(m: Money) =
    copy(amountCents = m.amountCents, currency = m.currency, nativeCents = m.nativeCents, rateState = m.rateState)

private fun CryptoTransferEntity.withMoney(m: Money) =
    copy(amountCents = m.amountCents, currency = m.currency, nativeCents = m.nativeCents, rateState = m.rateState)

private fun ExpenseEntity.money() = Money(amountCents, currency, nativeCents, rateState)

private fun TradeEntity.money() = Money(amountCents, currency, nativeCents, rateState)

private fun CryptoTransferEntity.money() = Money(amountCents, currency, nativeCents, rateState)

/**
 * The money of a row once [new] is the main currency (see [AccountingRepository.changeMainCurrency]). A row in [new]
 * keeps its native amount as the main one. A row in the old main currency keeps its amount as its native one. A typed
 * (MANUAL) row keeps its currency and converts its old main value. Any other row converts its native amount at [date].
 * A rate that is missing is added to [missing], and the row keeps its money.
 */
private fun Money.toMain(date: LocalDate, old: String, new: String, table: RateTable, missing: MutableSet<String>): Money {
    if (currency == new) return Money(nativeCents ?: amountCents, null, null, null)
    // Zero is zero in every currency: a main-currency row of 0 has no native amount to keep.
    if (currency == null && amountCents == 0L) return this
    if (currency != null && rateState == RateState.MANUAL) {
        val converted = table.convert(old, new, amountCents, date) ?: run {
            missing += table.absent(old, new, date)
            return this
        }
        return Money(converted.amountCents, currency, nativeCents, RateState.MANUAL)
    }
    val from = currency ?: old
    val native = nativeCents ?: amountCents
    val converted = table.convert(from, new, native, date) ?: run {
        missing += table.absent(from, new, date)
        return this
    }
    return Money(converted.amountCents, from, native, converted.state)
}

/** The invariant of the money fields (see [moneyProblem]), as an exception. */
private fun requireMoney(main: String, currency: String?, nativeCents: Long?, rateState: RateState?, amountCents: Long) {
    moneyProblem(main, currency, nativeCents, rateState, amountCents)?.let { throw IllegalArgumentException(it) }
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
