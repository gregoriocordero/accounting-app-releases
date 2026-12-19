package app.accounting.importer

import app.accounting.market.CURRENCY_CODES
import app.accounting.model.TxKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * One row of a Cashew export. [amountCents] is in [currency] (its own currency, a code of CURRENCY_CODES) and follows the
 * ledger convention: EXPENSE > 0 is spending, < 0 a refund; INCOME > 0; TRANSFER signed, > 0 money in. [category] is null
 * for TRANSFER. [row] is the record number (header = 1).
 */
data class CashewRow(
    val date: LocalDate,
    val amountCents: Long,
    val kind: TxKind,
    val description: String,
    val account: String,
    val category: String?,
    val row: Int,
    val currency: String,
)

/**
 * [accounts]: the account names of [rows], trimmed, distinct ignoring case, in file order. [otherCurrencies] counts the
 * rows whose currency code is not in CURRENCY_CODES (upper case), which are skipped.
 */
data class CashewFile(
    val rows: List<CashewRow>,
    val accounts: List<String>,
    val skipped: Map<SkipReason, Int>,
    val badDates: Int,
    val otherCurrencies: Map<String, Int>,
)

/** The file has no header with these columns; [missing] holds their names. */
class CashewFormatException(val missing: List<String>) :
    IllegalArgumentException("Not a Cashew export: missing columns ${missing.joinToString()}")

object CashewCsv {
    private const val BOM = "\uFEFF"
    private val REQUIRED = listOf("account", "amount", "currency", "date", "category name")
    private val BALANCE_CATEGORY_NAMES = setOf("balance correction", "correzione saldo")
    private val WHITESPACE = Regex("\\s+")

    fun parse(text: String): CashewFile {
        val records = records(text)
        val columns = records.firstOrNull().orEmpty().map { it.trim().lowercase() }.withIndex().associate { it.value to it.index }
        val missing = REQUIRED.filter { it !in columns }
        if (missing.isNotEmpty()) throw CashewFormatException(missing)

        val skipped = mutableMapOf<SkipReason, Int>()
        var badDates = 0
        val otherCurrencies = mutableMapOf<String, Int>()
        val entries = mutableListOf<Entry>()
        records.withIndex().drop(1).forEach { (index, record) ->
            if (record.all { it.isBlank() }) return@forEach
            fun cell(name: String): String = columns[name]?.let { record.getOrNull(it) }.orEmpty()

            val cents = runCatching {
                BigDecimal(cell("amount").trim()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
            }.getOrNull()
            if (cents == null) {
                skipped[SkipReason.INVALID_AMOUNT] = (skipped[SkipReason.INVALID_AMOUNT] ?: 0) + 1
                return@forEach
            }
            if (cents == 0L) {
                skipped[SkipReason.ZERO_AMOUNT] = (skipped[SkipReason.ZERO_AMOUNT] ?: 0) + 1
                return@forEach
            }
            val currency = cell("currency").trim().uppercase()
            if (currency !in CURRENCY_CODES) {
                otherCurrencies[currency] = (otherCurrencies[currency] ?: 0) + 1
                return@forEach
            }
            val dateText = cell("date").trim()
            val date = try {
                LocalDate.parse(dateText.take(10))
            } catch (e: DateTimeParseException) {
                badDates++
                return@forEach
            }
            // Cashew stores balance corrections at second 30 (negative) or 31 (positive): see the balance category rule below.
            val secondsOk = dateText.drop(17).take(2) == if (cents < 0) "30" else "31"
            entries += Entry(
                row = index + 1,
                date = date,
                cents = cents,
                currency = currency,
                account = cell("account").trim(),
                category = cell("category name").trim(),
                icon = cell("icon").trim(),
                type = cell("type").trim(),
                secondsOk = secondsOk,
                description = listOf(cell("title"), cell("subcategory name"), cell("note"))
                    .map { it.replace(WHITESPACE, " ").trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString(" · "),
            )
        }

        val balanceCategories = entries.groupBy { it.category.lowercase() }
            .filter { (name, rows) ->
                name in BALANCE_CATEGORY_NAMES || rows.all { it.icon.equals("charts.png", ignoreCase = true) && it.secondsOk }
            }
            .keys
        fun isTransfer(e: Entry) = e.category.lowercase() in balanceCategories ||
            e.type.endsWith(".credit", ignoreCase = true) || e.type.endsWith(".debt", ignoreCase = true)

        // A positive row in an expense category is a refund, unless the category has as many or more positive rows than negative ones.
        val rest = entries.filterNot(::isTransfer)
        val negatives = rest.filter { it.cents < 0 }.groupingBy { it.category.lowercase() }.eachCount()
        val positives = rest.filter { it.cents > 0 }.groupingBy { it.category.lowercase() }.eachCount()

        val rows = entries.map { e ->
            when {
                isTransfer(e) -> CashewRow(e.date, e.cents, TxKind.TRANSFER, e.description, e.account, null, e.row, e.currency)
                e.cents < 0 -> CashewRow(e.date, -e.cents, TxKind.EXPENSE, e.description, e.account, e.category, e.row, e.currency)
                (negatives[e.category.lowercase()] ?: 0) > (positives[e.category.lowercase()] ?: 0) ->
                    CashewRow(e.date, -e.cents, TxKind.EXPENSE, e.description, e.account, e.category, e.row, e.currency)
                else -> CashewRow(e.date, e.cents, TxKind.INCOME, e.description, e.account, e.category, e.row, e.currency)
            }
        }
        return CashewFile(
            rows = rows,
            accounts = rows.map { it.account }.distinctBy { it.lowercase() },
            skipped = skipped,
            badDates = badDates,
            otherCurrencies = otherCurrencies,
        )
    }

    private class Entry(
        val row: Int,
        val date: LocalDate,
        val cents: Long,
        val currency: String,
        val account: String,
        val category: String,
        val icon: String,
        val type: String,
        val secondsOk: Boolean,
        val description: String,
    )

    /** Splits the text into records of fields: RFC 4180 quotes, CRLF or LF ends, a leading BOM dropped. */
    private fun records(text: String): List<List<String>> {
        val s = text.removePrefix(BOM)
        val out = mutableListOf<List<String>>()
        var fields = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                quoted && c == '"' && s.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> field.append(c)
                c == '"' -> quoted = true
                c == ',' -> { fields += field.toString(); field.clear() }
                c == '\r' || c == '\n' -> {
                    if (c == '\r' && s.getOrNull(i + 1) == '\n') i++
                    fields += field.toString(); field.clear()
                    out += fields
                    fields = mutableListOf()
                }
                else -> field.append(c)
            }
            i++
        }
        require(!quoted) { "Cashew file has an unclosed quote" }
        if (field.isNotEmpty() || fields.isNotEmpty()) {
            fields += field.toString()
            out += fields
        }
        return out
    }
}
