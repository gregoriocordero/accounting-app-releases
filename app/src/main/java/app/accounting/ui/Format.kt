package app.accounting.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.accounting.R
import app.accounting.data.AccountEntity
import app.accounting.data.AccountingRepository
import app.accounting.data.CategoryEntity
import app.accounting.data.displayName
import app.accounting.market.CURRENCY_CODES
import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** Main currency of the totals, set from Settings; every screen that formats money follows it. */
var mainCurrencyCode by mutableStateOf("EUR")
    internal set

/** [cents] (hundredths of [currency]) as money; a currency without decimals is shown without them, rounded half up. */
fun formatCents(cents: Long, locale: Locale = Locale.getDefault(), currency: String = mainCurrencyCode): String =
    formatMoney(BigDecimal.valueOf(cents, 2), currency, locale)
        .replace('-', '−') // U+2212, like Activity; display only, never parsed back

/**
 * [amount] in [currency] as [locale] writes money: symbol and separators by the locale, [decimals] fraction digits
 * (the currency's own by default), rounded half up. Every money text goes through here.
 */
fun formatMoney(
    amount: BigDecimal,
    currency: String,
    locale: Locale = Locale.getDefault(),
    decimals: Int = Currency.getInstance(currency).defaultFractionDigits,
): String {
    val code = Currency.getInstance(currency)
    val format = NumberFormat.getCurrencyInstance(locale)
    format.currency = code
    format.minimumFractionDigits = decimals
    format.maximumFractionDigits = decimals
    format.roundingMode = RoundingMode.HALF_UP
    symbolShownAsCode(code.currencyCode, locale)?.let { symbol ->
        (format as DecimalFormat).decimalFormatSymbols = format.decimalFormatSymbols.apply { currencySymbol = symbol }
    }
    return format.format(amount)
}

/** The symbol [formatCents] shows for [code] (the code when another offered currency has the same symbol). */
fun currencySymbol(code: String, locale: Locale = Locale.getDefault()): String =
    symbolShownAsCode(code, locale) ?: Currency.getInstance(code).getSymbol(locale)

/** The code, not the symbol, when another offered currency has the same symbol in [locale]; never for the locale's own currency. */
private fun symbolShownAsCode(code: String, locale: Locale): String? {
    val local = runCatching { Currency.getInstance(locale).currencyCode }.getOrNull()
    if (code == local) return null
    val symbol = Currency.getInstance(code).getSymbol(locale)
    val clash = CURRENCY_CODES.any { it != code && Currency.getInstance(it).getSymbol(locale) == symbol }
    return if (clash) code else null
}

/** Localized name of a currency with a capital first letter: "US Dollar", "Dollaro statunitense". */
fun currencyName(code: String, locale: Locale): String =
    Currency.getInstance(code).getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }

/** Symbols and codes of the offered currencies, longest first so that "US$" goes before "$". */
private val currencyMarks: List<String> by lazy {
    val locales = listOf(Locale.US, Locale.UK, Locale.ITALY, Locale.getDefault())
    CURRENCY_CODES.flatMap { code -> listOf(code) + locales.map { Currency.getInstance(code).getSymbol(it) } }
        .distinct().sortedByDescending { it.length }
}

/** [text] without the symbols and codes of the offered currencies, trimmed. Amount parsers read the result. */
internal fun stripCurrencyMarks(text: String): String {
    var s = text
    for (mark in currencyMarks) s = s.replace(mark, "", ignoreCase = true)
    return s.trim()
}

/**
 * Parses a user amount into cents. The last '.' or ',' followed by 1-2 digits at the end is the
 * decimal separator; other '.' or ',' are thousands separators. Returns null if invalid or not positive.
 */
fun parseAmountToCents(text: String): Long? {
    val s = stripCurrencyMarks(text)
    if (s.isEmpty() || s.any { it !in '0'..'9' && it != '.' && it != ',' }) return null
    val last = s.indexOfLast { it == '.' || it == ',' }
    val hasDecimals = last >= 0 && s.length - last - 1 in 1..2
    val whole = if (hasDecimals) s.substring(0, last) else s
    val fraction = if (hasDecimals) s.substring(last + 1).padEnd(2, '0') else "00"

    val groups = whole.split('.', ',')
    if (groups.any { it.isEmpty() }) return null
    if (groups.size > 1 && (groups[0].length !in 1..3 || groups.drop(1).any { it.length != 3 })) return null

    val euros = groups.joinToString("").toLongOrNull()?.takeIf { it <= Long.MAX_VALUE / 100 } ?: return null
    val cents = euros * 100 + fraction.toLong()
    return cents.takeIf { it > 0 }
}

/**
 * Parses a decimal typed in a trade field (quantity, price per share, crypto amount, price dialog).
 * Spaces, U+00A0 and U+202F and the currency marks ([stripCurrencyMarks]) are ignored; only digits, '.' and ',' are allowed.
 * - Both kinds present: the one that comes last is the decimal separator and appears once; the other
 *   is a thousands separator, only before it ("1.234,5678" = 1234.5678, "1,234.56" = 1234.56).
 * - One kind, once: the decimal separator ("12.345" = 12.345, "0,00012345" = 0.00012345).
 * - One kind, more than once: thousands separators ("1.234.567" = 1234567).
 * Thousands groups: first 1-3 digits, then exactly 3. Null if invalid, if there are more than
 * [maxDecimals] decimals, or if the value is not positive.
 */
fun parseDecimalInput(text: String, maxDecimals: Int = 8): BigDecimal? {
    val s = stripCurrencyMarks(text).filter { it !in "   " }
    if (s.none { it in '0'..'9' } || s.any { it !in '0'..'9' && it != '.' && it != ',' }) return null
    val lastSep = s.indexOfLast { it == '.' || it == ',' }
    // A separator that is last and appears once is the decimal one; the rest is grouping.
    val decimalSep = lastSep >= 0 && s.count { it == s[lastSep] } == 1
    val whole = if (decimalSep) s.substring(0, lastSep) else s
    val fraction = if (decimalSep) s.substring(lastSep + 1) else ""
    if (decimalSep && fraction.isEmpty() || fraction.length > maxDecimals) return null
    val groups = whole.split('.', ',')
    if (groups.any { it.isEmpty() }) return null
    if (groups.size > 1 && (groups[0].length !in 1..3 || groups.drop(1).any { it.length != 3 })) return null
    val number = if (decimalSep) "${groups.joinToString("")}.$fraction" else groups.joinToString("")
    return BigDecimal(number).takeIf { it.signum() > 0 }
}

/** Euros to cents, rounded half up; null if the result is not positive or does not fit in a Long. */
fun decimalToCents(euros: BigDecimal): Long? =
    euros.setScale(2, RoundingMode.HALF_UP).movePointRight(2)
        .takeIf { it.precision() <= 18 }?.longValueExact()?.takeIf { it > 0L }

/** Bank and cash: what the accounts are before the database answers. */
internal val startingAccounts = listOf(AccountEntity(Store.BANK, null), AccountEntity(Store.CASH, null))

/** Every account (see AccountingRepository.observeAccounts); [startingAccounts] until loaded. */
@Composable
internal fun rememberAccounts(repository: AccountingRepository): List<AccountEntity> {
    val accounts by remember { repository.observeAccounts() }.collectAsState(initial = startingAccounts)
    return accounts
}

/** The user's name of an account, else its localized default; [short] is the one-word default used in chips and rows. */
@Composable
fun storeLabel(store: Store, accounts: List<AccountEntity>, short: Boolean = false): String {
    val defaultRes = when (store) {
        Store.BANK -> if (short) R.string.edit_seg_bank else R.string.store_bank
        Store.CASH -> if (short) R.string.edit_seg_cash else R.string.store_cash
        Store.POSTAL -> if (short) R.string.edit_seg_postal else R.string.store_postal
        else -> null
    }
    return accounts.firstOrNull { it.store == store }?.name ?: defaultRes?.let { stringResource(it) }.orEmpty()
}

@Composable
fun methodLabel(method: PaymentMethod): String = stringResource(
    when (method) {
        PaymentMethod.DIRECT -> R.string.method_direct
        PaymentMethod.CREDIT_CARD -> R.string.method_credit_card
        PaymentMethod.CORPORATE_CARD -> R.string.method_corporate_card
    },
)

@Composable
fun categoryLabel(category: CategoryEntity): String = category.displayName(LocalContext.current)
