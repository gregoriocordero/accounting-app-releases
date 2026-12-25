package app.accounting.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import app.accounting.model.AssetClass
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

data class CategoryTotal(val categoryId: Long, val total: Long)

data class StoreMethodTotal(val store: Store, val method: PaymentMethod, val total: Long)

/** Signed balance movement per store (all dates). */
data class StoreBalance(val store: Store, val total: Long)

/** Signed native balance of one store in one currency; [currency] null = the main currency. */
data class NativeBalance(val store: Store, val currency: String?, val total: Long)

/** One calendar month ("yyyy-MM") of a store filter: earned, spent (net of refunds) and the signed balance change. */
data class MonthFlow(
    val month: String,
    val store: Store,
    /** Null = the main currency. */
    val currency: String?,
    val earned: Long,
    val spent: Long,
    val delta: Long,
    /** The balance change in [currency] (the main amount for a null currency). */
    val nativeDelta: Long,
)

data class MonthMethodTotal(val month: String, val method: PaymentMethod, val total: Long)

/** One calendar month ("yyyy-MM") of one category: its total (expenses net of refunds). */
data class MonthTotal(val month: String, val total: Long)

/** A trade with the store of its account movement (null when the trade has none). */
data class TradeWithStore(@Embedded val trade: TradeEntity, val store: Store?)

/** The row id of one side of a transfer between accounts, and the store of the other side. */
data class TransferPeer(val id: Long, val store: Store)

/** Native balance per store and currency: the sign rule of [ExpenseDao.observeStoreBalances] on nativeCents (or amountCents). */
private const val NATIVE_BALANCE_SQL =
    "SELECT store, currency, SUM(CASE WHEN kind = 'EXPENSE' THEN -COALESCE(nativeCents, amountCents) " +
        "ELSE COALESCE(nativeCents, amountCents) END) AS total FROM expenses"

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY rowid")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY rowid")
    suspend fun getAll(): List<AccountEntity>

    @Insert
    suspend fun insert(account: AccountEntity)

    @Insert
    suspend fun insertAll(accounts: List<AccountEntity>)

    @Update
    suspend fun update(account: AccountEntity)

    @Delete
    suspend fun delete(account: AccountEntity)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY id")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE kind = :kind ORDER BY id")
    fun observeByKind(kind: CategoryKind): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Query("SELECT * FROM categories WHERE `key` = :key")
    suspend fun findByKey(key: String): CategoryEntity?

    @Insert
    suspend fun insert(category: CategoryEntity): Long

    @Insert
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
}

@Dao
interface ExpenseDao {
    /** Expenses only (not income or balance movements), newest first. Null filters mean "all". */
    @Query(
        """
        SELECT * FROM expenses
        WHERE kind = 'EXPENSE'
          AND date BETWEEN :from AND :to
          AND (:categoryId IS NULL OR categoryId = :categoryId)
          AND (:store IS NULL OR store = :store)
        ORDER BY date DESC, id DESC
        """,
    )
    fun observeRange(
        from: LocalDate,
        to: LocalDate,
        categoryId: Long?,
        store: Store?,
    ): Flow<List<ExpenseEntity>>

    /** Every kind (expenses, earnings, transfers, openings) between [from] and [to], newest first. */
    @Query("SELECT * FROM expenses WHERE date BETWEEN :from AND :to ORDER BY date DESC, id DESC")
    fun observeAllRange(from: LocalDate, to: LocalDate): Flow<List<ExpenseEntity>>

    /** Every row of every month, newest first (the Activity search). */
    @Query("SELECT * FROM expenses ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<ExpenseEntity>>

    /**
     * Rows between [from] and [to], newest first. [store] null means every store; [expensesOnly] keeps EXPENSE rows only;
     * [anyMethod] false keeps only the rows paid with one of [methods].
     */
    @Query(
        """
        SELECT * FROM expenses
        WHERE date BETWEEN :from AND :to
          AND (:store IS NULL OR store = :store)
          AND (:expensesOnly = 0 OR kind = 'EXPENSE')
          AND (:anyMethod = 1 OR method IN (:methods))
        ORDER BY date DESC, id DESC
        """,
    )
    fun observeMovements(
        from: LocalDate,
        to: LocalDate,
        store: Store?,
        expensesOnly: Boolean,
        anyMethod: Boolean,
        methods: List<PaymentMethod>,
    ): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses ORDER BY id")
    suspend fun getAll(): List<ExpenseEntity>

    @Query("DELETE FROM expenses")
    suspend fun deleteAll()

    /** Transfer rows that are not the account movement of a trade, newest first. */
    @Query(
        """
        SELECT * FROM expenses
        WHERE kind = 'TRANSFER'
          AND id NOT IN (SELECT movementId FROM trades WHERE movementId IS NOT NULL)
          AND peerId IS NULL
        ORDER BY date DESC, id DESC
        """,
    )
    fun observeTransfersOutsideTrades(): Flow<List<ExpenseEntity>>

    /** Each row of a transfer between accounts with the store of the other row. */
    @Query("SELECT e.id, p.store FROM expenses e JOIN expenses p ON p.id = e.peerId")
    fun observePeers(): Flow<List<TransferPeer>>

    @Query("SELECT COUNT(*) FROM expenses WHERE store = :store")
    suspend fun countForStore(store: Store): Int

    /** Native balance of each currency of one store (same sign rule as [observeStoreBalances]); none without rows. */
    @Query(NATIVE_BALANCE_SQL + " WHERE store = :store GROUP BY store, currency")
    suspend fun nativeBalancesOf(store: Store): List<NativeBalance>

    /** Native balance per store and currency; a row without currency is the main currency. */
    @Query(NATIVE_BALANCE_SQL + " GROUP BY store, currency")
    fun observeNativeBalances(): Flow<List<NativeBalance>>

    /** Rows of a store in one currency; [main] stands for the rows without a currency. */
    @Query("SELECT COUNT(*) FROM expenses WHERE store = :store AND COALESCE(currency, :main) = :currency")
    suspend fun countInCurrency(store: Store, currency: String, main: String): Int

    @Query("DELETE FROM expenses WHERE kind = 'OPENING' AND source = 'MANUAL' AND store = :store AND COALESCE(currency, :main) = :currency")
    suspend fun deleteManualOpening(store: Store, currency: String, main: String)

    /** Stores with at least one row (as stored names). */
    @Query("SELECT DISTINCT store FROM expenses")
    fun observeUsedStoreNames(): Flow<List<String>>

    @Query("SELECT DISTINCT store FROM expenses")
    suspend fun getUsedStoreNames(): List<String>

    /** Rows of one kind in the given categories between [from] and [to], newest first: a category's entries. */
    @Query(
        """
        SELECT * FROM expenses
        WHERE kind = :kind
          AND date BETWEEN :from AND :to
          AND categoryId IN (:categoryIds)
        ORDER BY date DESC, id DESC
        """,
    )
    fun observeKindInCategories(
        kind: TxKind,
        from: LocalDate,
        to: LocalDate,
        categoryIds: List<Long>,
    ): Flow<List<ExpenseEntity>>

    @Query(
        "SELECT categoryId, SUM(amountCents) AS total FROM expenses " +
            "WHERE kind = 'EXPENSE' AND date BETWEEN :from AND :to GROUP BY categoryId",
    )
    fun observeTotalsByCategory(from: LocalDate, to: LocalDate): Flow<List<CategoryTotal>>

    @Query(
        "SELECT categoryId, SUM(amountCents) AS total FROM expenses " +
            "WHERE kind = 'INCOME' AND date BETWEEN :from AND :to GROUP BY categoryId",
    )
    fun observeIncomeTotalsByCategory(from: LocalDate, to: LocalDate): Flow<List<CategoryTotal>>

    @Query("SELECT substr(date, 1, 7) AS month, SUM(amountCents) AS total FROM expenses WHERE categoryId = :categoryId GROUP BY month")
    fun observeCategoryMonthTotals(categoryId: Long): Flow<List<MonthTotal>>

    @Query(
        "SELECT store, method, SUM(amountCents) AS total FROM expenses " +
            "WHERE kind = 'EXPENSE' AND date BETWEEN :from AND :to GROUP BY store, method",
    )
    fun observeTotalsByStoreMethod(from: LocalDate, to: LocalDate): Flow<List<StoreMethodTotal>>

    @Query(
        """
        SELECT store, SUM(CASE WHEN kind = 'EXPENSE' THEN -amountCents ELSE amountCents END) AS total
        FROM expenses GROUP BY store
        """,
    )
    fun observeStoreBalances(): Flow<List<StoreBalance>>

    /** Flows per month, store and currency (sums of the booked and the native amounts). */
    @Query(
        """
        SELECT substr(date, 1, 7) AS month, store, currency,
               SUM(CASE WHEN kind = 'INCOME' THEN amountCents ELSE 0 END) AS earned,
               SUM(CASE WHEN kind = 'EXPENSE' THEN amountCents ELSE 0 END) AS spent,
               SUM(CASE WHEN kind = 'EXPENSE' THEN -amountCents ELSE amountCents END) AS delta,
               SUM(CASE WHEN kind = 'EXPENSE' THEN -COALESCE(nativeCents, amountCents) ELSE COALESCE(nativeCents, amountCents) END) AS nativeDelta
        FROM expenses
        WHERE (:store IS NULL OR store = :store)
        GROUP BY month, store, currency
        ORDER BY month
        """,
    )
    fun observeMonthFlows(store: Store?): Flow<List<MonthFlow>>

    @Query(
        "SELECT substr(date, 1, 7) AS month, method, SUM(amountCents) AS total FROM expenses " +
            "WHERE kind = 'EXPENSE' AND method IN ('CREDIT_CARD', 'CORPORATE_CARD') GROUP BY month, method",
    )
    fun observeMonthMethodTotals(): Flow<List<MonthMethodTotal>>

    @Query("SELECT DISTINCT CAST(substr(date, 1, 4) AS INTEGER) FROM expenses ORDER BY 1")
    fun observeYears(): Flow<List<Int>>

    @Query("SELECT * FROM expenses WHERE kind = 'OPENING' AND source = 'MANUAL'")
    fun observeManualOpenings(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getById(id: Long): ExpenseEntity?

    @Insert
    suspend fun insert(expense: ExpenseEntity): Long

    @Insert
    suspend fun insertAll(expenses: List<ExpenseEntity>)

    @Update
    suspend fun update(expense: ExpenseEntity)

    @Delete
    suspend fun delete(expense: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM expenses WHERE source = 'TUTORIAL'")
    suspend fun deleteTutorialRows()

    @Query("SELECT COUNT(*) FROM expenses")
    suspend fun countRows(): Int

    @Query("DELETE FROM expenses WHERE source = :source")
    suspend fun deleteBySource(source: Source)

    @Query("UPDATE expenses SET categoryId = :toId WHERE categoryId = :fromId")
    suspend fun moveCategory(fromId: Long, toId: Long)

    /** Rows paid from a pot, newest first: that pot's activity. */
    @Query("SELECT * FROM expenses WHERE potId = :potId ORDER BY date DESC, id DESC")
    fun observePotExpenses(potId: Long): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE potId IS NOT NULL")
    fun observePotted(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE potId IS NOT NULL")
    suspend fun getPotted(): List<ExpenseEntity>

    /** Frees the expenses a pot paid: they keep their amount and account. */
    @Query("UPDATE expenses SET potId = NULL, potCents = NULL WHERE potId = :potId")
    suspend fun clearPot(potId: Long)
}

@Dao
interface AccountCurrencyDao {
    @Query("SELECT * FROM account_currencies ORDER BY position")
    fun observeAll(): Flow<List<AccountCurrencyEntity>>

    @Query("SELECT * FROM account_currencies ORDER BY position")
    suspend fun getAll(): List<AccountCurrencyEntity>

    @Query("SELECT * FROM account_currencies WHERE store = :store ORDER BY position")
    suspend fun getForStore(store: Store): List<AccountCurrencyEntity>

    @Insert
    suspend fun insertAll(rows: List<AccountCurrencyEntity>)

    @Query("DELETE FROM account_currencies WHERE store = :store")
    suspend fun deleteForStore(store: Store)

    @Query("DELETE FROM account_currencies")
    suspend fun deleteAll()
}

@Dao
interface CurrencyDao {
    /** Code of the main currency, null while no row says so (the caller uses [DEFAULT_MAIN_CURRENCY]). */
    @Query("SELECT code FROM currencies WHERE main = 1 LIMIT 1")
    fun observeMainCode(): Flow<String?>

    @Query("SELECT code FROM currencies WHERE main = 1 LIMIT 1")
    suspend fun mainCode(): String?

    /** Day up to which the rates of [code] are final; null when there is no row. */
    @Query("SELECT ratesThrough FROM currencies WHERE code = :code")
    suspend fun ratesThrough(code: String): LocalDate?

    @Query("SELECT * FROM currencies ORDER BY code")
    suspend fun getAll(): List<CurrencyEntity>

    @Query("SELECT * FROM currencies ORDER BY code")
    fun observeAll(): Flow<List<CurrencyEntity>>

    /** Every currency code the data uses: accounts and the currency columns of the three tables (the main one included when present). */
    @Query(
        """
        SELECT currency FROM account_currencies
        UNION SELECT currency FROM expenses WHERE currency IS NOT NULL
        UNION SELECT currency FROM trades WHERE currency IS NOT NULL
        UNION SELECT currency FROM crypto_transfers WHERE currency IS NOT NULL
        """,
    )
    fun observeUsedCodes(): Flow<List<String>>

    /** Oldest date of a row in another currency, null when there is none. */
    @Query(
        """
        SELECT MIN(date) FROM (
            SELECT date, currency FROM expenses UNION ALL
            SELECT date, currency FROM trades UNION ALL
            SELECT date, currency FROM crypto_transfers
        ) WHERE currency IS NOT NULL
        """,
    )
    suspend fun oldestForeignRowDate(): LocalDate?

    @Upsert
    suspend fun upsertAll(currencies: List<CurrencyEntity>)

    @Query("DELETE FROM currencies")
    suspend fun deleteAll()
}

@Dao
interface RateDao {
    /** The last rate of [currency] before [date]: the entry's own day is never used. */
    @Query("SELECT * FROM rates WHERE currency = :currency AND date < :date ORDER BY date DESC LIMIT 1")
    suspend fun lastBefore(currency: String, date: LocalDate): RateEntity?

    /** The newest rate of every currency. */
    @Query(
        """
        SELECT r.* FROM rates r
        JOIN (SELECT currency, MAX(date) AS date FROM rates GROUP BY currency) m
          ON m.currency = r.currency AND m.date = r.date
        """,
    )
    fun observeLatest(): Flow<List<RateEntity>>

    @Query("SELECT * FROM rates ORDER BY currency, date")
    suspend fun getAll(): List<RateEntity>

    @Query("SELECT * FROM rates")
    fun observeAll(): Flow<List<RateEntity>>

    /** The oldest stored rate of [currency]; null when there is none. */
    @Query("SELECT MIN(date) FROM rates WHERE currency = :currency")
    suspend fun firstDate(currency: String): LocalDate?

    @Upsert
    suspend fun upsertAll(rates: List<RateEntity>)

    /** Removes the stored rates of [currency] from [from] on. */
    @Query("DELETE FROM rates WHERE currency = :currency AND date >= :from")
    suspend fun deleteFrom(currency: String, from: LocalDate)

    @Query("DELETE FROM rates")
    suspend fun deleteAll()
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules")
    suspend fun getAll(): List<RuleEntity>

    @Insert
    suspend fun insertAll(rules: List<RuleEntity>)

    @Query("DELETE FROM rules")
    suspend fun deleteAll()

    @Query("DELETE FROM rules WHERE categoryId = :categoryId")
    suspend fun deleteForCategory(categoryId: Long)
}

@Dao
interface TradeDao {
    @Query("SELECT * FROM trades ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<TradeEntity>>

    @Query("SELECT * FROM trades WHERE id = :id")
    suspend fun getById(id: Long): TradeEntity?

    @Query("SELECT * FROM trades ORDER BY id")
    suspend fun getAll(): List<TradeEntity>

    @Query("DELETE FROM trades")
    suspend fun deleteAll()

    @Query("SELECT trades.*, expenses.store AS store FROM trades LEFT JOIN expenses ON expenses.id = trades.movementId")
    fun observeWithStore(): Flow<List<TradeWithStore>>

    @Insert
    suspend fun insert(trade: TradeEntity): Long

    @Insert
    suspend fun insertAll(trades: List<TradeEntity>)

    @Update
    suspend fun update(trade: TradeEntity)

    @Query("SELECT id FROM trades WHERE movementId = :movementId")
    suspend fun idForMovement(movementId: Long): Long?

    @Query("DELETE FROM trades WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM trades WHERE source = :source")
    suspend fun deleteBySource(source: Source)

    /** Trades of one asset class (stock or crypto), newest first. */
    @Query("SELECT * FROM trades WHERE asset = :asset ORDER BY date DESC, id DESC")
    fun observeByAsset(asset: AssetClass): Flow<List<TradeEntity>>
}

/** Crypto exchange deposits and withdrawals. */
@Dao
interface CryptoTransferDao {
    @Query("SELECT * FROM crypto_transfers ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<CryptoTransferEntity>>

    @Query("SELECT * FROM crypto_transfers WHERE id = :id")
    suspend fun getById(id: Long): CryptoTransferEntity?

    @Query("SELECT * FROM crypto_transfers ORDER BY id")
    suspend fun getAll(): List<CryptoTransferEntity>

    @Query("DELETE FROM crypto_transfers")
    suspend fun deleteAll()

    @Insert
    suspend fun insert(transfer: CryptoTransferEntity): Long

    @Insert
    suspend fun insertAll(transfers: List<CryptoTransferEntity>)

    @Update
    suspend fun update(transfer: CryptoTransferEntity)

    @Query("DELETE FROM crypto_transfers WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM crypto_transfers WHERE source = :source")
    suspend fun deleteBySource(source: Source)

    @Query("SELECT id FROM crypto_transfers WHERE movementId = :movementId")
    suspend fun idForMovement(movementId: Long): Long?
}

@Dao
interface PriceDao {
    @Query("SELECT * FROM prices ORDER BY ticker")
    fun observeAll(): Flow<List<PriceEntity>>

    @Upsert
    suspend fun upsert(price: PriceEntity)

    @Query("SELECT * FROM prices ORDER BY ticker")
    suspend fun getAll(): List<PriceEntity>

    @Insert
    suspend fun insertAll(prices: List<PriceEntity>)

    @Query("DELETE FROM prices")
    suspend fun deleteAll()
}

@Dao
interface PotDao {
    @Query("SELECT * FROM pots ORDER BY id")
    fun observeAll(): Flow<List<PotEntity>>

    @Query("SELECT * FROM pots ORDER BY id")
    suspend fun getAll(): List<PotEntity>

    @Query("SELECT * FROM pots WHERE id = :id")
    suspend fun getById(id: Long): PotEntity?

    @Insert
    suspend fun insert(pot: PotEntity): Long

    @Insert
    suspend fun insertAll(pots: List<PotEntity>)

    @Update
    suspend fun update(pot: PotEntity)

    @Query("DELETE FROM pots WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pots")
    suspend fun deleteAll()
}

@Dao
interface PotMoveDao {
    @Query("SELECT * FROM pot_moves ORDER BY id")
    fun observeAll(): Flow<List<PotMoveEntity>>

    @Query("SELECT * FROM pot_moves ORDER BY id")
    suspend fun getAll(): List<PotMoveEntity>

    /** Moves of one pot, newest first. */
    @Query("SELECT * FROM pot_moves WHERE potId = :potId ORDER BY date DESC, id DESC")
    fun observeForPot(potId: Long): Flow<List<PotMoveEntity>>

    @Query("SELECT * FROM pot_moves WHERE id = :id")
    suspend fun getById(id: Long): PotMoveEntity?

    @Insert
    suspend fun insert(move: PotMoveEntity): Long

    @Insert
    suspend fun insertAll(moves: List<PotMoveEntity>)

    @Update
    suspend fun update(move: PotMoveEntity)

    @Query("DELETE FROM pot_moves WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pot_moves WHERE potId = :potId")
    suspend fun deleteForPot(potId: Long)

    @Query("DELETE FROM pot_moves WHERE store = :store")
    suspend fun deleteForStore(store: Store)

    @Query("DELETE FROM pot_moves")
    suspend fun deleteAll()
}
