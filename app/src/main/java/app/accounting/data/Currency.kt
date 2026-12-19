package app.accounting.data

import app.accounting.model.RateState
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import kotlin.math.sign

/** ISO 4217 code shape: three uppercase letters. */
internal val CURRENCY_CODE = Regex("[A-Z]{3}")

/** The dollar: its rate is always 1 and it has no stored rows. */
internal const val USD = "USD"

/**
 * An amount in a currency other than the main one. [mainCents] is the main-currency value the user typed (the row is
 * then MANUAL); null takes the main amount from the rate on the entry's date.
 */
data class ForeignAmount(val currency: String, val nativeCents: Long, val mainCents: Long? = null)

/** A main-currency amount from [AccountingRepository.convert]; [state] is null only for the main currency itself. */
data class Converted(val amountCents: Long, val state: RateState?)

/** Main-currency units per unit of a currency, from the close of [day] (the day before the entry); [state] as for [Converted]. */
data class RateQuote(val rate: BigDecimal, val day: LocalDate, val state: RateState) {
    /** [nativeCents] in the main currency, rounded half up. */
    fun mainCents(nativeCents: Long): Long = convertCents(nativeCents, rate)
}

/**
 * Why the money fields of a row break the invariant, or null if they hold. A row in the main currency has all three
 * fields null. Otherwise the currency is not the main one, the native amount is not zero, and [amountCents] is zero or
 * has the sign of the native amount.
 */
internal fun moneyProblem(main: String, currency: String?, nativeCents: Long?, rateState: RateState?, amountCents: Long): String? {
    if (currency == null) {
        return if (nativeCents == null && rateState == null) null else "A row in the main currency has no native amount or rate state"
    }
    if (!CURRENCY_CODE.matches(currency)) return "Currency '$currency' is not three uppercase letters"
    if (currency == main) return "A row in the main currency $main must not name a currency"
    if (nativeCents == null || rateState == null) return "A row in $currency needs its native amount and rate state"
    if (nativeCents == 0L) return "The $currency amount must not be zero"
    // A small amount can round to 0 in the main currency (100 VND is less than half a cent in euro).
    if (amountCents != 0L && nativeCents.sign != amountCents.sign) return "The $currency amount and its main-currency amount differ in sign"
    return null
}

/** Units of [to] per unit of [from] from their units per USD: perUsd(to) / perUsd(from). */
internal fun rateOf(fromPerUsd: Double, toPerUsd: Double): BigDecimal =
    BigDecimal.valueOf(toPerUsd).divide(BigDecimal.valueOf(fromPerUsd), MathContext.DECIMAL128)

/** [nativeCents] at [rate], half up to the cent. The one rounding of every conversion. */
internal fun convertCents(nativeCents: Long, rate: BigDecimal): Long =
    BigDecimal.valueOf(nativeCents).multiply(rate).setScale(0, RoundingMode.HALF_UP).longValueExact()

/**
 * The rate from [from] to [to] on [date] and its state: FINAL when [date] is not after the ratesThrough day of both
 * currencies ([throughs]; USD needs none), else PROVISIONAL.
 */
internal fun rateBetween(
    from: String,
    to: String,
    date: LocalDate,
    fromPerUsd: Double,
    toPerUsd: Double,
    throughs: Map<String, LocalDate?>,
): Pair<BigDecimal, RateState> {
    val final = listOf(from, to).filter { it != USD }.all { code -> throughs[code]?.let { !date.isAfter(it) } == true }
    return rateOf(fromPerUsd, toPerUsd) to if (final) RateState.FINAL else RateState.PROVISIONAL
}

/**
 * Every stored rate in memory, for bulk work. [convert] and [convertLatest] give what [AccountingRepository.convert]
 * and [AccountingRepository.observeLatestRates] give, without a query per row. [currencies] carries ratesThrough.
 */
internal class RateTable(rates: List<RateEntity>, currencies: List<CurrencyEntity>) {
    private val byCode = rates.groupBy { it.currency }.mapValues { (_, list) -> list.sortedBy { it.date } }
    private val throughs = currencies.associate { it.code to it.ratesThrough }

    /** Units of [code] for 1 USD on the last day before [date] (binary search); USD is 1. */
    private fun perUsd(code: String, date: LocalDate): Double? {
        if (code == USD) return 1.0
        val list = byCode[code] ?: return null
        var lo = 0
        var hi = list.size - 1
        var found: RateEntity? = null
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].date.isBefore(date)) {
                found = list[mid]
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found?.perUsd
    }

    /** Units of [code] for 1 USD at the newest stored rate; USD is 1. */
    private fun latest(code: String): Double? = if (code == USD) 1.0 else byCode[code]?.last()?.perUsd

    /** [nativeCents] of [from] in [to] on [date]; null when either currency has no rate before [date]. */
    fun convert(from: String, to: String, nativeCents: Long, date: LocalDate): Converted? {
        if (from == to) return Converted(nativeCents, null)
        val fromPerUsd = perUsd(from, date) ?: return null
        val toPerUsd = perUsd(to, date) ?: return null
        val (rate, state) = rateBetween(from, to, date, fromPerUsd, toPerUsd, throughs)
        return Converted(convertCents(nativeCents, rate), state)
    }

    /** [cents] of [from] in [to] at the newest stored rates; null when one of them has no rate. */
    fun convertLatest(from: String, to: String, cents: Long): Long? {
        if (from == to) return cents
        val fromPerUsd = latest(from) ?: return null
        val toPerUsd = latest(to) ?: return null
        return convertCents(cents, rateOf(fromPerUsd, toPerUsd))
    }

    /** The codes among [from] and [to] with no rate on [date]. */
    fun absent(from: String, to: String, date: LocalDate): Set<String> = listOf(from, to).filter { perUsd(it, date) == null }.toSet()

    /** The codes among [from] and [to] with no rate at all. */
    fun absentLatest(from: String, to: String): Set<String> = listOf(from, to).filter { latest(it) == null }.toSet()
}
