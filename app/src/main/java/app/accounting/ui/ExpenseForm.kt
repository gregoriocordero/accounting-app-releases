package app.accounting.ui

import app.accounting.ui.components.tapHaptics
import androidx.compose.ui.Modifier
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.accounting.R
import app.accounting.data.ExpenseEntity
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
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
): ExpenseEntity? {
    val cents = amountCentsFor(kind, amountText, refund) ?: return null
    val category = if (categoryKindOf(kind) == null) null else categoryId ?: return null
    val finalMethod = if (kind == TxKind.EXPENSE && store == Store.BANK) method else PaymentMethod.DIRECT
    val clean = description.trim()
    return if (base == null) {
        ExpenseEntity(
            id = 0,
            date = date,
            amountCents = cents,
            description = clean,
            categoryId = category,
            store = store,
            method = finalMethod,
            source = Source.MANUAL,
            sourceRef = null,
            kind = kind,
        )
    } else {
        base.copy(
            date = date,
            amountCents = cents,
            description = clean,
            categoryId = category,
            store = store,
            method = finalMethod,
            kind = kind,
        )
    }
}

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
    val t = text.replace("€", "").trim()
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
