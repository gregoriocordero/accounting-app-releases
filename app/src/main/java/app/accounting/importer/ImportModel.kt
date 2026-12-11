package app.accounting.importer

import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import app.accounting.model.TxKind
import java.time.LocalDate

/** Parsed xlsx. Cell values are String, Double or Boolean; formula cells hold their cached value. */
data class Workbook(val sheets: List<Sheet>, val date1904: Boolean = false)

/**
 * rows[row][column], both 1-based (column A = 1). Empty cells are absent.
 * formulas[row][column] is the formula text (no leading "="), for cells that have one.
 */
data class Sheet(
    val name: String,
    val rows: Map<Int, Map<Int, Any>>,
    val formulas: Map<Int, Map<Int, String>> = emptyMap(),
) {
    fun cell(row: Int, col: Int): Any? = rows[row]?.get(col)
    fun formula(row: Int, col: Int): String? = formulas[row]?.get(col)
}

// Serials below 61 are off by one day (Excel's 1900 leap-year bug); irrelevant for real ledgers.
fun excelSerialToDate(serial: Double, date1904: Boolean): LocalDate =
    (if (date1904) LocalDate.of(1904, 1, 1) else LocalDate.of(1899, 12, 30)).plusDays(serial.toLong())

/** Case-insensitive substring [pattern]; [target] is a category key, a custom category name, or TRANSFER_RULE_TARGET. */
data class Rule(val pattern: String, val target: String)

/**
 * One ledger row. [amountCents] is signed. EXPENSE: positive is spending, negative a refund.
 * INCOME, TRANSFER and OPENING: the signed row amount (positive is money in).
 * [categoryTarget] is null for TRANSFER and OPENING. [sourceRef] is the amount cell, e.g. "2026!B35".
 */
data class ImportedExpense(
    val date: LocalDate,
    val amountCents: Long,
    val description: String,
    val categoryTarget: String?,
    val store: Store,
    val method: PaymentMethod,
    val sourceRef: String,
    val kind: TxKind = TxKind.EXPENSE,
    /** Titoli row this cell is a formula of (purchase or sale); the cell is then a TRANSFER. */
    val titoliRow: Int? = null,
)

/** Cells that are not imported: unreadable amounts, and zero amounts (no money moved). */
enum class SkipReason { INVALID_AMOUNT, ZERO_AMOUNT }

/** Reconciliation row: the store's opening balance differed from the running balance by [cents]. */
data class OpeningAdjustment(val year: Int, val store: Store, val cents: Long)

data class ImportSummary(
    val imported: Int,
    val countsByKind: Map<TxKind, Int>,
    /** EXPENSE rows with a negative amount (refunds); included in countsByKind[EXPENSE]. */
    val refunds: Int,
    val openingAdjustments: List<OpeningAdjustment>,
    val skipped: Map<SkipReason, Int>,
    val dateFixes: List<String>,
    /** Rows with no matching rule (assigned to Other or Other income). */
    val unmatched: Int,
)

/**
 * [yearEndBalances]: per year sheet, the running balance per store after its rows (cents).
 * [totalsRow]: per year sheet, the sheet's totals row per store (cents), for comparison.
 */
data class ImportResult(
    val expenses: List<ImportedExpense>,
    val summary: ImportSummary,
    val yearEndBalances: Map<Int, Map<Store, Long>> = emptyMap(),
    val totalsRow: Map<Int, Map<Store, Long>> = emptyMap(),
)
