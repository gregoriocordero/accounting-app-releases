package app.accounting.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.accounting.model.AssetClass
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import java.time.LocalDate

@Entity(tableName = "categories", indices = [Index(value = ["key"], unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String?,
    val customName: String?,
    @ColumnInfo(defaultValue = "'EXPENSE'") val kind: CategoryKind = CategoryKind.EXPENSE,
    /** Monthly budget in cents; null = no budget. Only EXPENSE categories use it. */
    val budgetCents: Long? = null,
)

@Entity(
    tableName = "expenses",
    indices = [Index(value = ["date"]), Index(value = ["categoryId"])],
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
        ),
    ],
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    /**
     * Sign depends on [kind]: EXPENSE and INCOME are positive (a negative EXPENSE is a refund);
     * TRANSFER and OPENING are signed, positive meaning money in.
     */
    val amountCents: Long,
    val description: String,
    /** Null for TRANSFER and OPENING rows. */
    val categoryId: Long?,
    val store: Store,
    val method: PaymentMethod,
    val source: Source,
    val sourceRef: String?,
    @ColumnInfo(defaultValue = "'EXPENSE'") val kind: TxKind = TxKind.EXPENSE,
    /** The other row of a transfer between two accounts (each row holds the id of the other); null otherwise. */
    val peerId: Long? = null,
    /** Currency of [nativeCents]; null (with the two below) = the main currency. [amountCents] is always in the main currency. */
    val currency: String? = null,
    val nativeCents: Long? = null,
    val rateState: RateState? = null,
    /** The pot that paid this row (EXPENSE only), and how much of the native amount it covered. Both null or both set. */
    val potId: Long? = null,
    val potCents: Long? = null,
)

/** An account the user added. Bank and cash have no row: they always exist. */
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val store: Store,
    /** Null means the localized default: bank, cash, or the postal account until the user renames it. */
    val name: String?,
    /** Closed: hidden on Home (while its balance is zero) and in the forms; its entries stay. */
    val closed: Boolean = false,
)

@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    /** Null means TRANSFER_RULE_TARGET: matching rows become balance-only movements. */
    val categoryId: Long?,
)

/**
 * Stock or crypto trade. [movementId] is the linked TRANSFER row in [ExpenseEntity] (balance-only, same store),
 * null for trades imported from the workbook, whose cash is already in the year sheets.
 * Crypto trades never have a movement: their money is the cash on the exchange ([CryptoTransferEntity] and trades).
 */
@Entity(tableName = "trades", indices = [Index(value = ["date"]), Index(value = ["ticker"])])
data class TradeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val ticker: String,
    val side: TradeSide,
    val quantity: Double,
    /** Positive: cost for BUY, proceeds for SELL. */
    val amountCents: Long,
    val note: String,
    val source: Source,
    val movementId: Long?,
    @ColumnInfo(defaultValue = "'STOCK'") val asset: AssetClass = AssetClass.STOCK,
    /** Currency of [nativeCents] (cost or proceeds); null = the main currency. See [ExpenseEntity.currency]. */
    val currency: String? = null,
    val nativeCents: Long? = null,
    val rateState: RateState? = null,
)

/** A stock received as a gift: a manual stock buy with no account movement (other manual stock trades always have one). */
val TradeEntity.isGift: Boolean get() = asset == AssetClass.STOCK && source == Source.MANUAL && movementId == null

/** Money moved into or out of the crypto exchange. Rows from the workbook have no [movementId]. */
@Entity(tableName = "crypto_transfers", indices = [Index(value = ["date"])])
data class CryptoTransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    /** Positive: money into the exchange (deposit); negative: money out of it (withdrawal). */
    val amountCents: Long,
    val note: String,
    val source: Source,
    /** The linked TRANSFER row in expenses (manual rows); null for imported rows. */
    val movementId: Long?,
    /** Currency of [nativeCents]; null = the main currency. See [ExpenseEntity.currency]. */
    val currency: String? = null,
    val nativeCents: Long? = null,
    val rateState: RateState? = null,
)

/** The currencies of an account, in the order the forms offer them. No rows = the main currency only. */
@Entity(tableName = "account_currencies", primaryKeys = ["store", "currency"])
data class AccountCurrencyEntity(
    val store: Store,
    val currency: String,
    /** 0 is the currency the forms start with. */
    val position: Int,
)

/** A currency the app knows. [main] marks the main currency; [ratesThrough] is the day up to which its rates are final. */
@Entity(tableName = "currencies")
data class CurrencyEntity(
    @PrimaryKey val code: String,
    val main: Boolean,
    val ratesThrough: LocalDate?,
)

/** Units of [currency] for 1 USD on [date] (the close of that day). USD has no rows. */
@Entity(tableName = "rates", primaryKeys = ["currency", "date"])
data class RateEntity(
    val currency: String,
    val date: LocalDate,
    val perUsd: Double,
)

/** Manual price per ticker (uppercase, trimmed). */
@Entity(tableName = "prices")
data class PriceEntity(
    @PrimaryKey val ticker: String,
    val priceCents: Long,
    val updated: LocalDate,
)

/** A pot: money set aside in one or more accounts under a name. Its parts are the sums of its [PotMoveEntity] rows less the expenses it paid. */
@Entity(tableName = "pots")
data class PotEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

/** Money put into a pot (cents > 0) or taken out (< 0), in the account's own [currency]: always a code, also for the main one, so a change of the main currency never touches it. */
@Entity(tableName = "pot_moves", indices = [Index(value = ["potId"])])
data class PotMoveEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val potId: Long,
    val date: LocalDate,
    val cents: Long,
    val store: Store,
    val currency: String,
)
