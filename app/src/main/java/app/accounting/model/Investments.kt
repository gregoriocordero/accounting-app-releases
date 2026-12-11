package app.accounting.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

enum class TradeSide { BUY, SELL }

/** Kind of a trade: a stock (or fund) or a crypto coin. */
enum class AssetClass { STOCK, CRYPTO }

/** Investment words of the workbook: a transfer row with one of them is an investment (importer and Investments tab). */
val INVESTMENT_REGEX = Regex("\\b(pac|kraken|fondo pensione|titoli|azioni|etf|compravendita)\\b", RegexOption.IGNORE_CASE)

/** Investments that are not stock trades: transfer rows recognised by their words, see [otherInvestmentKind]. */
enum class OtherInvestmentKind { PENSION_FUND, CRYPTO, OTHER_SECURITIES }

/** Kind of a transfer row by its description: fondo pensione, kraken, else another investment word; null if none. */
fun otherInvestmentKind(description: String): OtherInvestmentKind? {
    val words = INVESTMENT_REGEX.findAll(description).map { it.value.lowercase() }.toSet()
    return when {
        words.isEmpty() -> null
        "fondo pensione" in words -> OtherInvestmentKind.PENSION_FUND
        "kraken" in words -> OtherInvestmentKind.CRYPTO
        else -> OtherInvestmentKind.OTHER_SECURITIES
    }
}

/** Money paid in (out of the owner's accounts) and taken out (back into them) of one kind; net = paid in − taken out. */
data class OtherInvestmentTotal(val kind: OtherInvestmentKind, val paidInCents: Long, val takenOutCents: Long) {
    val netCents: Long get() = paidInCents - takenOutCents
}

/** Totals per kind present in [movements] (description, signed amount: negative is money out), in enum order. */
fun otherInvestmentTotals(movements: List<Pair<String, Long>>): List<OtherInvestmentTotal> {
    val byKind = movements.mapNotNull { (description, amount) -> otherInvestmentKind(description)?.let { it to amount } }
        .groupBy({ it.first }, { it.second })
    return OtherInvestmentKind.entries.mapNotNull { kind ->
        val amounts = byKind[kind] ?: return@mapNotNull null
        OtherInvestmentTotal(
            kind = kind,
            paidInCents = amounts.filter { it < 0 }.sumOf { -it },
            takenOutCents = amounts.filter { it > 0 }.sumOf { it },
        )
    }
}

/** [amountCents] is always positive: cost for BUY, proceeds for SELL. [id] is 0 for trades not stored in the app. */
data class Trade(
    val date: LocalDate,
    val ticker: String,
    val side: TradeSide,
    val quantity: Double,
    val amountCents: Long,
    val note: String,
    val id: Long = 0,
)

/** Realized gain of one SELL trade (sale price minus average cost), see [saleGains]. */
data class SaleGain(val tradeId: Long, val date: LocalDate, val ticker: String, val gainCents: Long)

/** Open or closed position for one ticker. Closed: quantity 0, costCents 0, realized gain kept. */
data class Holding(
    val ticker: String,
    val quantity: Double,
    val costCents: Long,
    val realizedGainCents: Long,
    val priceCents: Long?,
    val marketValueCents: Long?,
    val unrealizedGainCents: Long?,
    /** Average cost of all the shares sold: the base of the realized gain. */
    val realizedCostCents: Long = 0L,
)

data class PortfolioTotals(
    val openCostCents: Long,
    /** Sum over open holdings with a price; unpriced open holdings add 0, see [hasUnpricedOpen]. */
    val marketValueCents: Long,
    /** Cost of the open holdings without a price; the Home figure counts it at cost. */
    val unpricedCostCents: Long,
    val hasUnpricedOpen: Boolean,
    val realizedGainCents: Long,
)

private const val EPS = 1e-9

/** Key shared by the trades of one stock: tickers match ignoring case and outer spaces. */
internal fun normalizeTicker(ticker: String): String = ticker.trim().lowercase()

private fun BigDecimal.toCents(): Long = setScale(0, RoundingMode.HALF_UP).longValueExact()

/**
 * Average-cost walk of one ticker's trades in date order; equal dates keep the order of entry (id), whatever the input order. [onSell] gets each SELL with its
 * realized gain. Selling more than held is clamped to the held quantity; the full proceeds still count as realized.
 * Returns the open quantity and cost after the last trade.
 */
private fun walkTicker(group: List<Trade>, onSell: (Trade, Long) -> Unit): Pair<Double, Long> {
    var quantity = 0.0
    var cost = 0L
    for (trade in group.sortedWith(compareBy({ it.date }, { it.id }))) {
        when (trade.side) {
            TradeSide.BUY -> {
                quantity += trade.quantity
                cost += trade.amountCents
            }
            TradeSide.SELL -> {
                val sold = minOf(trade.quantity, quantity)
                val removed = if (sold >= quantity - EPS) {
                    cost
                } else {
                    BigDecimal.valueOf(cost).multiply(BigDecimal.valueOf(sold))
                        .divide(BigDecimal.valueOf(quantity), 0, RoundingMode.HALF_UP).longValueExact()
                }
                quantity -= sold
                cost -= removed
                onSell(trade, trade.amountCents - removed)
                if (quantity <= EPS) {
                    quantity = 0.0
                    cost = 0L
                }
            }
        }
    }
    return quantity to cost
}

/**
 * Average-cost method, per ticker (case-insensitive, trimmed; output uses the first spelling seen).
 * Realized gains come from [walkTicker], the same walk as [saleGains].
 */
fun computeHoldings(trades: List<Trade>, pricesCents: Map<String, Long>): List<Holding> {
    val prices = pricesCents.mapKeys { normalizeTicker(it.key) }
    return trades.groupBy { normalizeTicker(it.ticker) }.toSortedMap().map { (key, group) ->
        var realized = 0L
        var realizedCost = 0L
        val (quantity, cost) = walkTicker(group) { trade, gain ->
            realized += gain
            // The cost removed by a sale is its proceeds minus its gain.
            realizedCost += trade.amountCents - gain
        }
        val price = prices[key]
        val marketValue = price?.let { BigDecimal.valueOf(quantity).multiply(BigDecimal.valueOf(it)).toCents() }
        Holding(
            ticker = group.first().ticker.trim(),
            quantity = quantity,
            costCents = cost,
            realizedGainCents = realized,
            priceCents = price,
            marketValueCents = marketValue,
            unrealizedGainCents = marketValue?.minus(cost),
            realizedCostCents = realizedCost,
        )
    }
}

/**
 * Average purchase price per share or coin of an open position: its remaining cost ÷ remaining quantity, to whole cents (HALF_UP).
 * Null when nothing is held or the average rounds to 0 cents. Only the stock page's price row uses it, when no price is set.
 */
fun averagePriceCents(costCents: Long, quantity: Double): Long? {
    if (quantity <= 0.0) return null
    val average = BigDecimal.valueOf(costCents).divide(BigDecimal.valueOf(quantity), 0, RoundingMode.HALF_UP).longValueExact()
    return average.takeIf { it > 0L }
}

/** Realized gain of every SELL in [trades] (average cost, see [computeHoldings]), in date order. */
fun saleGains(trades: List<Trade>): List<SaleGain> =
    trades.groupBy { normalizeTicker(it.ticker) }.values.flatMap { group ->
        val gains = mutableListOf<SaleGain>()
        walkTicker(group) { trade, gain -> gains += SaleGain(trade.id, trade.date, trade.ticker.trim(), gain) }
        gains
    }.sortedWith(compareBy({ it.date }, { it.tradeId }))

fun portfolioTotals(holdings: List<Holding>): PortfolioTotals {
    val open = holdings.filter { it.quantity > 0.0 }
    return PortfolioTotals(
        openCostCents = open.sumOf { it.costCents },
        marketValueCents = open.sumOf { it.marketValueCents ?: 0L },
        unpricedCostCents = open.filter { it.marketValueCents == null }.sumOf { it.costCents },
        hasUnpricedOpen = open.any { it.marketValueCents == null },
        realizedGainCents = holdings.sumOf { it.realizedGainCents },
    )
}

/** Money moved into the crypto exchange (positive, a deposit) or out of it (negative, a withdrawal); [id] is 0 for rows not stored in the app. */
data class CryptoTransfer(
    val date: LocalDate,
    val amountCents: Long,
    val note: String,
    val id: Long = 0,
)

/** Money on the crypto exchange that is not in coins. */
data class CryptoCash(val depositedCents: Long, val withdrawnCents: Long, val boughtCents: Long, val soldCents: Long) {
    val cashCents: Long get() = depositedCents - withdrawnCents - boughtCents + soldCents
}

/** Cash on the crypto exchange from its transfers ([transferAmounts], signed) and its crypto [trades]. */
fun cryptoCash(transferAmounts: List<Long>, trades: List<Trade>): CryptoCash = CryptoCash(
    depositedCents = transferAmounts.filter { it > 0 }.sum(),
    withdrawnCents = transferAmounts.filter { it < 0 }.sumOf { -it },
    boughtCents = trades.filter { it.side == TradeSide.BUY }.sumOf { it.amountCents },
    soldCents = trades.filter { it.side == TradeSide.SELL }.sumOf { it.amountCents },
)
