package app.accounting.data

/** Chart point for a month (1..12) or a year, in cents. [endBalanceCents] is the balance at the end of the period. */
data class PeriodTotals(
    val period: Int,
    val earnedCents: Long,
    val spentCents: Long,
    val endBalanceCents: Long,
)

/** Saved in the period: earned minus spent (refunds already reduce spent); negative when spending is higher. */
fun PeriodTotals.savedCents(): Long = earnedCents - spentCents

/** Chart point of one category for a month (1..12) or a year, in cents. */
data class CategoryPeriodTotal(
    val period: Int,
    val totalCents: Long,
)

/** Chart point of card spending for a month or a year, in cents. */
data class CardTotals(
    val period: Int,
    val creditCardCents: Long,
    val corporateCardCents: Long,
)
