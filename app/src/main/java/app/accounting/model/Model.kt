package app.accounting.model

/** Key of an account, stored as text in expenses.store. Bank and cash always exist; the others are rows of the accounts table. */
data class Store(val name: String) : java.io.Serializable {
    override fun toString() = name

    companion object {
        val BANK = Store("BANK")
        val CASH = Store("CASH")
        /** The postal account: the only extra account before 2.1.0, and the workbook's "Libretto Postale" column. */
        val POSTAL = Store("POSTAL")
    }
}

enum class PaymentMethod { DIRECT, CREDIT_CARD, CORPORATE_CARD }

/**
 * TUTORIAL: practice rows of the first-run tour; deleted when the tour ends and at every start.
 * CASHEW: rows of the Cashew import, replaced by the next Cashew import; the workbook import does not touch them.
 */
enum class Source { MANUAL, IMPORT, TUTORIAL, CASHEW }

/** Stable keys of the default categories. UI names: string resource "category_" + key.lowercase(). */
val DEFAULT_CATEGORY_KEYS = listOf(
    "HOME", "MORTGAGE", "CAR", "CAR_PURCHASE", "FUEL_TOLLS", "PUBLIC_TRANSPORT", "BICYCLE", "HEALTH", "SPORT",
    "CLOTHING", "PERSONAL_CARE", "ELECTRONICS", "SUBSCRIPTIONS", "BOOKS_STUDY", "EXTRA", "PETS",
    "GROCERIES", "DINING", "NIGHTS_OUT", "GIFTS", "TRAVEL", "DOCUMENTS", "BANK_FEES", "OTHER",
)

const val OTHER_CATEGORY_KEY = "OTHER"

/** What a row means for the account balances and the charts. */
enum class TxKind {
    /** Money spent; amountCents > 0 is spending, < 0 is a refund. */
    EXPENSE,
    /** Money earned; amountCents > 0. */
    INCOME,
    /** Balance-only movement (transfer, investment, loan); signed: > 0 money in. */
    TRANSFER,
    /** Opening balance or reconciliation adjustment; signed: > 0 money in. */
    OPENING,
}

enum class CategoryKind { EXPENSE, INCOME }

/** The currency the totals are kept in when no currency row says otherwise. */
const val DEFAULT_MAIN_CURRENCY = "EUR"

/** How the main-currency amount of a row in another currency was set: a final or provisional rate, or typed by the user. */
enum class RateState { FINAL, PROVISIONAL, MANUAL }

val DEFAULT_INCOME_CATEGORY_KEYS = listOf("SALARY", "SIDE_INCOME", "INVESTMENT_INCOME", "GRANTS", "GIFTS_RECEIVED", "OTHER_INCOME")
const val OTHER_INCOME_CATEGORY_KEY = "OTHER_INCOME"
/** Income category that holds the realized gains of stock sales (falls back to Other income if deleted). */
const val INVESTMENT_INCOME_CATEGORY_KEY = "INVESTMENT_INCOME"

/** Rule target that makes matching rows balance-only movements (TxKind.TRANSFER). */
const val TRANSFER_RULE_TARGET = "TRANSFER"
