package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import java.math.MathContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.accounting.R
import app.accounting.data.ExpenseEntity
import app.accounting.data.RateFetch
import app.accounting.data.RateQuote
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.ui.components.FormField
import app.accounting.ui.components.ValueRow
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

/** Category set of a row kind: EXPENSE and INCOME have one, balance-only kinds have none. */
internal fun categoryKindOf(kind: TxKind): CategoryKind? = when (kind) {
    TxKind.EXPENSE -> CategoryKind.EXPENSE
    TxKind.INCOME -> CategoryKind.INCOME
    TxKind.TRANSFER, TxKind.OPENING -> null
}

/**
 * Builds the row from the form fields, or null if the amount is invalid or a category is missing.
 * [base] null means a new MANUAL row; otherwise the copy keeps id, source and sourceRef.
 * EXPENSE and INCOME take a positive amount text; [refund] negates an EXPENSE. TRANSFER and OPENING
 * take a signed amount text (leading minus = money out) and ignore [refund].
 * Method is kept only for a bank EXPENSE; every other row is DIRECT.
 * [foreign] is the currency of the amount when it is not the main one. Its main amount is the rate's on the
 * date (the repository settles the row), unless [typedMainCents] (positive, the value typed by the user) gives it.
 * [potId] is the pot that pays the expense; the repository decides the cover ([ExpenseEntity.potCents]), so the form never sets it.
 */
fun buildExpense(
    base: ExpenseEntity?,
    kind: TxKind,
    amountText: String,
    refund: Boolean,
    description: String,
    categoryId: Long?,
    store: Store,
    method: PaymentMethod,
    date: LocalDate,
    foreign: String? = null,
    typedMainCents: Long? = null,
    potId: Long? = null,
): ExpenseEntity? {
    val cents = amountCentsFor(kind, amountText, refund) ?: return null
    val category = if (categoryKindOf(kind) == null) null else categoryId ?: return null
    val finalMethod = if (kind == TxKind.EXPENSE && store == Store.BANK) method else PaymentMethod.DIRECT
    val clean = description.trim()
    val typed = typedMainCents?.takeIf { foreign != null }?.let { if (cents < 0) -it else it }
    val money = ForeignFields(
        amountCents = typed ?: cents,
        currency = foreign,
        nativeCents = if (foreign != null) cents else null,
        rateState = if (typed != null) RateState.MANUAL else null,
    )
    return if (base == null) {
        ExpenseEntity(
            id = 0,
            date = date,
            amountCents = money.amountCents,
            description = clean,
            categoryId = category,
            store = store,
            method = finalMethod,
            source = Source.MANUAL,
            sourceRef = null,
            kind = kind,
            currency = money.currency,
            nativeCents = money.nativeCents,
            rateState = money.rateState,
            potId = potId,
        )
    } else {
        base.copy(
            date = date,
            amountCents = money.amountCents,
            description = clean,
            categoryId = category,
            store = store,
            method = finalMethod,
            kind = kind,
            currency = money.currency,
            nativeCents = money.nativeCents,
            rateState = money.rateState,
            potId = potId,
            potCents = null,
        )
    }
}

/** The money fields of a row that [buildExpense] sets together. */
private class ForeignFields(val amountCents: Long, val currency: String?, val nativeCents: Long?, val rateState: RateState?)

/** Fetches no rate: a form that is not given a fetch only uses the rates already stored. */
internal val NO_NETWORK: RateFetch = { _, _, _ -> null }

/** A value typed in the main currency for [native] (signed) in [currency] on [date]; [cents] is positive. */
internal data class TypedMain(val cents: Long, val native: Long, val currency: String, val date: LocalDate)

/** The typed value, if it was typed for this amount, currency and date (then it counts); null otherwise. */
internal fun TypedMain?.forAmount(native: Long?, currency: String, date: LocalDate): Long? =
    this?.takeIf { it.native == native && it.currency == currency && it.date == date }?.cents

/** True when the text has a decimal part ("12.50", "12,5"); "1.200" is a thousands separator. */
fun hasDecimalPart(text: String): Boolean {
    val s = stripCurrencyMarks(text)
    val last = s.indexOfLast { it == '.' || it == ',' }
    return last >= 0 && s.length - last - 1 in 1..2
}

/** Digits of a currency without decimals (yen): the amount field shows whole units. */
fun isWholeCurrency(code: String): Boolean = Currency.getInstance(code).defaultFractionDigits == 0

/**
 * The main-currency value of a foreign amount as a row: the value under the amount, what the rate is (or why there is
 * none), and a tap that types the value ([onTap] opens [TypedMainDialog]).
 */
@Composable
internal fun MainValueRow(
    currency: String,
    mainCode: String,
    value: Long?,
    quote: RateQuote?,
    typed: Boolean,
    checking: Boolean,
    /** Null when there is no value to type (an empty or zero amount): no tap, no chevron. */
    onTap: (() -> Unit)?,
) {
    val locale = remember { Locale.getDefault() }
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val supporting = when {
        checking -> stringResource(R.string.edit_rate_checking)
        typed -> stringResource(R.string.edit_rate_typed)
        quote == null -> stringResource(R.string.edit_rate_none, mainCode)
        else -> {
            val line = stringResource(
                R.string.edit_rate_line,
                currency,
                rateText(quote.rate, mainCode, locale),
                dateFormat.format(quote.day),
            )
            if (quote.state == RateState.PROVISIONAL) "$line · ${stringResource(R.string.edit_rate_provisional)}" else line
        }
    }
    ValueRow(
        label = stringResource(R.string.edit_in_main, mainCode),
        value = value?.let { formatCents(it, locale, mainCode) }.orEmpty(),
        supporting = supporting,
        onClick = onTap,
        chevron = onTap != null,
    )
}

/**
 * Types the main-currency value of a foreign amount (positive). [onUseRate] is shown only when the value is typed:
 * it drops the typed value, so the rate gives it again.
 */
@Composable
internal fun TypedMainDialog(
    mainCode: String,
    initial: String,
    onSave: (Long) -> Unit,
    onUseRate: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val cents = parseAmountToCents(text)
    AlertDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_typed_title, mainCode)) },
        text = {
            Column {
                FormField(
                    value = text,
                    onValueChange = { text = it },
                    label = mainCode,
                    error = if (text.isNotBlank() && cents == null) stringResource(R.string.edit_amount_invalid) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (onUseRate != null) {
                    TextButton(onClick = onUseRate) { Text(stringResource(R.string.edit_rate_use)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { cents?.let(onSave) }, enabled = cents != null) { Text(stringResource(R.string.edit_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel)) }
        },
    )
}

/**
 * A rate of [mainCode] as money: four significant digits (€0.9371, €0.9000, €0.000009371), never fewer than two decimals and
 * no rounding of the integer part (€155.23, €30,124.50). The symbol stands where the locale puts it (0,9371 € in Italian).
 */
internal fun rateText(rate: BigDecimal, mainCode: String, locale: Locale): String {
    val r = rate.round(MathContext(4, RoundingMode.HALF_UP))
    // Exponent of the leading digit of the rounded rate.
    val exponent = r.precision() - r.scale() - 1
    val digits = maxOf(2, 3 - exponent)
    return formatMoney(rate, mainCode, locale, digits)
}

/**
 * The currency a form takes for an account: [wanted] when the account lists it, else its first one. A new entry
 * passes null and gets the first one.
 */
internal fun currencyOfAccount(codes: List<String>, wanted: String?): String =
    if (wanted != null && wanted in codes) wanted else codes.first()

/** [cents] rounded half up to whole units of a currency without decimals (the stored amount is a multiple of 100). */
internal fun roundToWholeUnit(cents: Long): Long =
    BigDecimal.valueOf(cents).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)).longValueExact()

/** An amount for an input field: whole units for a currency without decimals, else with its cents. */
internal fun amountInputText(cents: Long, code: String): String =
    if (isWholeCurrency(code)) (cents / 100).toString() else centsToInputText(cents)

/** Keeps a [TypedMain] across recreation (rotation, app lock): a value typed by hand is not replaced by the rate. */
internal val TypedMainSaver = Saver<TypedMain?, Any>(
    save = { it?.let { t -> listOf<Any>(t.cents, t.native, t.currency, t.date.toEpochDay()) } },
    restore = { v ->
        (v as? List<*>)?.let { l ->
            TypedMain(l[0] as Long, l[1] as Long, l[2] as String, LocalDate.ofEpochDay(l[3] as Long))
        }
    },
)

/** Signed cents of the amount text for [kind]; null if invalid (zero is invalid for every kind). */
fun amountCentsFor(kind: TxKind, amountText: String, refund: Boolean): Long? = when (kind) {
    TxKind.TRANSFER, TxKind.OPENING -> parseSignedCents(amountText)?.takeIf { it != 0L }
    TxKind.EXPENSE -> parseAmountToCents(amountText)?.let { if (refund) -it else it }
    TxKind.INCOME -> parseAmountToCents(amountText)
}

/**
 * Signed amount for balance rows: a leading '-' or U+2212 makes it negative, blank and zero are 0,
 * anything else is parsed by [parseAmountToCents]. Null if invalid.
 */
fun parseSignedCents(text: String): Long? {
    val t = stripCurrencyMarks(text)
    if (t.isEmpty()) return 0L
    val negative = t.first() == '-' || t.first() == '−'
    val body = if (negative) t.drop(1).trim() else t
    val isZero = body.any { it == '0' } && body.all { it == '0' || it == '.' || it == ',' }
    val cents = if (isZero) 0L else parseAmountToCents(body) ?: return null
    return if (negative) -cents else cents
}

/** Amount as text parseable by [parseSignedCents], e.g. 1250 -> "12.50", -1250 -> "-12.50". */
fun centsToInputText(cents: Long): String =
    String.format(Locale.ROOT, "%s%d.%02d", if (cents < 0) "-" else "", abs(cents) / 100, abs(cents) % 100)

/** DatePicker works in UTC millis at start of day. */
fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun utcMillisToLocalDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

/** OK/Cancel date dialog; [onPicked] gets the chosen day only on OK. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDateDialog(initial: LocalDate, onPicked: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial.toUtcMillis())
    DatePickerDialog(
        modifier = Modifier.tapHaptics(),
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { onPicked(utcMillisToLocalDate(it)) }
                onDismiss()
            }) { Text(stringResource(R.string.edit_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel)) }
        },
    ) {
        DatePicker(state = pickerState)
    }
}
