package app.accounting.ui

import app.accounting.data.AccountEntity
import app.accounting.data.CategoryEntity
import app.accounting.data.CategoryTotal
import app.accounting.data.StoreMethodTotal
import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import kotlin.math.roundToInt

/** One row of "By payment method": a bank method, or an account (method null: every method of the account). */
data class PaymentBucket(val store: Store, val method: PaymentMethod?)

/**
 * The rows of "By payment method" with their totals, in display order: the three bank methods, cash, then the other
 * accounts in the order of [accounts]. A closed account is listed only when its total is not zero.
 */
fun paymentBuckets(totals: List<StoreMethodTotal>, accounts: List<AccountEntity>): List<Pair<PaymentBucket, Long>> {
    fun totalOf(store: Store, method: PaymentMethod? = null): Long =
        totals.filter { it.store == store && (method == null || it.method == method) }.sumOf { it.total }

    val bank = listOf(PaymentMethod.DIRECT, PaymentMethod.CREDIT_CARD, PaymentMethod.CORPORATE_CARD)
        .map { method -> PaymentBucket(Store.BANK, method) to totalOf(Store.BANK, method) }
    val cash = PaymentBucket(Store.CASH, null) to totalOf(Store.CASH)
    val others = accounts
        .filter { it.store != Store.BANK && it.store != Store.CASH }
        .map { it to totalOf(it.store) }
        .filter { (account, total) -> !account.closed || total != 0L }
        .map { (account, total) -> PaymentBucket(account.store, null) to total }
    return bank + cash + others
}

/** Categories with a positive total, largest first, paired with their amount. */
fun categoryRowsOf(
    totals: List<CategoryTotal>,
    categories: List<CategoryEntity>,
): List<Pair<CategoryEntity, Long>> {
    val byId = categories.associateBy { it.id }
    return totals
        .filter { it.total > 0 }
        .sortedByDescending { it.total }
        .mapNotNull { t -> byId[t.categoryId]?.let { it to t.total } }
}

/** A category with a budget: its spent amount in the period (never negative) and its budget for the period. */
data class BudgetUsage(val category: CategoryEntity, val spentCents: Long, val budgetCents: Long)

/**
 * The categories with a budget, the share of the budget used first. [months] is the period's length: the monthly
 * budget times [months] (12 for a year). A negative total (refunds larger than spending) counts as 0. A category
 * with no total still has a row. A budget of 0 or less is skipped (it cannot be divided by).
 */
fun budgetUsageOf(totals: List<CategoryTotal>, categories: List<CategoryEntity>, months: Int = 1): List<BudgetUsage> {
    val spent = totals.associate { it.categoryId to it.total }
    return categories
        .mapNotNull { c -> c.budgetCents?.takeIf { it > 0 }?.let { BudgetUsage(c, maxOf(0L, spent[c.id] ?: 0L), it * months) } }
        .sortedByDescending { it.spentCents.toDouble() / it.budgetCents }
}

/** [part] as a rounded percentage of [total]; 0 when [total] is 0. */
fun percent(part: Long, total: Long): Int =
    if (total == 0L) 0 else (part * 100.0 / total).roundToInt()
