package app.accounting.importer

import app.accounting.model.DEFAULT_INCOME_CATEGORY_KEYS
import app.accounting.model.INVESTMENT_REGEX
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import app.accounting.model.TRANSFER_RULE_TARGET
import app.accounting.model.TxKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.Locale

object SpreadsheetImporter {
    private val yearSheet = Regex("^\\d{4}$")
    private val transfer = Regex(
        "\\b(trasferiment\\w*|prelievo|prelievi|versament\\w*|spostament\\w*|giroconto|chiusura conto)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val loan = Regex("\\bprestit\\w*\\b", RegexOption.IGNORE_CASE)
    // A transfer-looking description that is really a bank fee (commission, stamp duty) falls through to rules.
    private val fee = Regex("commission|bollo", RegexOption.IGNORE_CASE)
    private val amex = Regex("\\bamex\\b", RegexOption.IGNORE_CASE)
    private val creditCard = Regex("car[td]a di credi\\w*", RegexOption.IGNORE_CASE)
    private val refundWord = Regex("rimbors|\\breso\\b|storno", RegexOption.IGNORE_CASE)
    private val spaces = Regex("\\s+")
    // Amount cell that is a formula of one Titoli row: "-Titoli!E<n>" (purchase) or "Titoli!D<n>" (sale).
    private val titoliLink = Regex("^-?Titoli!E(\\d+)$|^Titoli!D(\\d+)$")
    private const val OPENING_LABEL = "saldo iniziale"
    private const val TOTALS_LABEL = "totali"
    private val headerStores = mapOf(
        "conto corrente" to Store.BANK,
        "contanti" to Store.CASH,
        "libretto postale" to Store.POSTAL,
        "conto investimento" to Store.BANK,
    )

    /** The stores of the workbook's year sheets (the accounts the user adds are never in the workbook). */
    private val workbookStores = listOf(Store.BANK, Store.CASH, Store.POSTAL)

    private enum class RuleType { TRANSFER, INCOME, EXPENSE }

    private class Decision(val kind: TxKind, val target: String?, val unmatched: Boolean = false)

    /**
     * Full ledger import. [incomeNames] are custom INCOME category names (any case; compared lowercase).
     * Rows are classified in this order (see [classify]): transfer/investment/loan regex, then sign-aware rules.
     */
    fun import(workbook: Workbook, rules: List<Rule>, incomeNames: Set<String> = emptySet()): ImportResult {
        val incomeLower = incomeNames.mapTo(mutableSetOf()) { it.lowercase(Locale.ROOT) }
        // Stable sort: among equal pattern lengths the earliest rule stays first.
        val sortedRules = rules.filter { it.pattern.isNotBlank() }.sortedByDescending { it.pattern.length }

        val expenses = mutableListOf<ImportedExpense>()
        val counts = TxKind.entries.associateWith { 0 }.toMutableMap()
        val adjustments = mutableListOf<OpeningAdjustment>()
        var refunds = 0
        var invalid = 0
        var zero = 0
        val dateFixes = mutableListOf<String>()
        var unmatched = 0
        // Exact per-store sums: cells can hold sub-cent values (formulas), so cents come from rounding the running sum.
        val exact = workbookStores.associateWith { BigDecimal.ZERO }.toMutableMap()
        val running = workbookStores.associateWith { 0L }.toMutableMap()
        val yearEnd = mutableMapOf<Int, Map<Store, Long>>()
        val totals = mutableMapOf<Int, Map<Store, Long>>()

        for (sheet in workbook.sheets.filter { yearSheet.matches(it.name) }.sortedBy { it.name.toInt() }) {
            val sheetYear = sheet.name.toInt()
            val amountCols = sheet.rows[1].orEmpty().mapNotNull { (col, header) ->
                (header as? String)?.trim()?.lowercase(Locale.ROOT)?.let { headerStores[it] }?.let { col to it }
            }
            val lastRow = sheet.rows.keys.maxOrNull() ?: 1

            // Pass 1: opening balances per store (cents) and the totals row.
            val opening = mutableMapOf<Store, BigDecimal>()
            var totalsRow: Int? = null
            for (row in 2..lastRow) {
                val a = sheet.cell(row, 1)
                if (a is String && totalsRow == null && a.trim().equals(TOTALS_LABEL, ignoreCase = true)) totalsRow = row
                for ((col, store) in amountCols) {
                    val value = sheet.cell(row, col) as? Double ?: continue
                    if (cellText(sheet, row, col).equals(OPENING_LABEL, ignoreCase = true)) {
                        opening[store] = (opening[store] ?: BigDecimal.ZERO) + exactCents(value)
                    }
                }
            }
            totalsRow?.let { row ->
                val byStore = mutableMapOf<Store, BigDecimal>()
                for ((col, store) in amountCols) {
                    val value = sheet.cell(row, col) as? Double ?: continue
                    byStore[store] = (byStore[store] ?: BigDecimal.ZERO) + exactCents(value)
                }
                totals[sheetYear] = byStore.mapValues { it.value.roundCents() }
            }

            // Reconciliation: a store's running balance is moved to its sheet's opening balance.
            for (store in workbookStores) {
                val open = opening[store] ?: continue
                val openCents = open.roundCents()
                val adjustment = openCents - running.getValue(store)
                if (adjustment != 0L) {
                    expenses += ImportedExpense(
                        date = LocalDate.of(sheetYear, 1, 1),
                        amountCents = adjustment,
                        description = "Opening balance",
                        categoryTarget = null,
                        store = store,
                        method = PaymentMethod.DIRECT,
                        sourceRef = "${sheet.name}!opening:${store.name}",
                        kind = TxKind.OPENING,
                    )
                    adjustments += OpeningAdjustment(sheetYear, store, adjustment)
                    counts[TxKind.OPENING] = counts.getValue(TxKind.OPENING) + 1
                }
                running[store] = openCents
                exact[store] = open
            }

            // Pass 2: transaction rows.
            var previousDate: LocalDate? = null
            for (row in 2..lastRow) {
                val a = sheet.cell(row, 1)
                if (a is String) continue
                val cells = amountCols.mapNotNull { (col, store) -> sheet.cell(row, col)?.let { Triple(col, store, it) } }
                if (cells.isEmpty()) continue

                val date = if (a is Double) {
                    val d = excelSerialToDate(a, workbook.date1904)
                    if (d.year == sheetYear) {
                        d
                    } else {
                        dateFixes += "${sheet.name}!A$row"
                        d.withYear(sheetYear)
                    }
                } else {
                    dateFixes += "${sheet.name}!A$row"
                    previousDate ?: LocalDate.of(sheetYear, 1, 1)
                }
                previousDate = date

                for ((col, store, value) in cells) {
                    val amount = value as? Double
                    if (amount == null) {
                        invalid += 1
                        continue
                    }
                    val description = cellText(sheet, row, col)
                    if (description.equals(OPENING_LABEL, ignoreCase = true)) continue // counted in pass 1

                    val exactAmount = exactCents(amount)
                    if (exactAmount.signum() == 0) {
                        zero += 1
                        continue
                    }
                    val exactAfter = exact.getValue(store) + exactAmount
                    exact[store] = exactAfter
                    val runningAfter = exactAfter.roundCents()
                    val rowCents = runningAfter - running.getValue(store)
                    running[store] = runningAfter
                    if (rowCents == 0L) continue // sub-cent cell: no row, its value is already in the running sum
                    val method = when {
                        store != Store.BANK -> PaymentMethod.DIRECT
                        amex.containsMatchIn(description) -> PaymentMethod.CORPORATE_CARD
                        creditCard.containsMatchIn(description) -> PaymentMethod.CREDIT_CARD
                        else -> PaymentMethod.DIRECT
                    }
                    val base = if (method == PaymentMethod.CREDIT_CARD) description.replace(creditCard, "") else description
                    val stored = base.replace(spaces, " ").trim()

                    val titoliRow = titoliRowOf(sheet.formula(row, col))
                    val decision = if (titoliRow != null) {
                        Decision(TxKind.TRANSFER, null)
                    } else {
                        classify(
                            description, stored, positive = amount > 0.0, sortedRules, incomeLower,
                            keywordTransfers = method != PaymentMethod.CREDIT_CARD,
                        )
                    }
                    val cents = if (decision.kind == TxKind.EXPENSE) -rowCents else rowCents
                    if (decision.unmatched) unmatched += 1
                    if (decision.kind == TxKind.EXPENSE && cents < 0) refunds += 1
                    counts[decision.kind] = counts.getValue(decision.kind) + 1

                    expenses += ImportedExpense(
                        date = date,
                        amountCents = cents,
                        description = stored,
                        categoryTarget = decision.target,
                        store = store,
                        method = method,
                        sourceRef = "${sheet.name}!${columnLetters(col)}$row",
                        kind = decision.kind,
                        titoliRow = titoliRow,
                    )
                }
            }
            yearEnd[sheetYear] = running.toMap()
        }

        return ImportResult(
            expenses = expenses,
            summary = ImportSummary(
                imported = expenses.size,
                countsByKind = counts.toMap(),
                refunds = refunds,
                openingAdjustments = adjustments.toList(),
                skipped = buildMap {
                    if (invalid > 0) put(SkipReason.INVALID_AMOUNT, invalid)
                    if (zero > 0) put(SkipReason.ZERO_AMOUNT, zero)
                },
                dateFixes = dateFixes,
                unmatched = unmatched,
            ),
            yearEndBalances = yearEnd,
            totalsRow = totals,
        )
    }

    /**
     * Order: (a) transfer/investment/loan regex, fees excepted, gives TRANSFER (not for card rows: [keywordTransfers] false).
     * Negative row: expense or transfer rule, else EXPENSE in Other (unmatched). Income rules never apply.
     * Positive refund keyword (rimborso, reso, storno): expense or transfer rule, else refund in Other.
     * Other positive row: income or transfer rule, else expense rule as a refund, else INCOME in Other income.
     */
    private fun classify(
        raw: String,
        stored: String,
        positive: Boolean,
        rules: List<Rule>,
        incomeLower: Set<String>,
        keywordTransfers: Boolean,
    ): Decision {
        if (keywordTransfers && ((transfer.containsMatchIn(raw) && !fee.containsMatchIn(raw)) || INVESTMENT_REGEX.containsMatchIn(raw) || loan.containsMatchIn(raw))) {
            return Decision(TxKind.TRANSFER, null)
        }
        fun find(vararg types: RuleType): Rule? = if (stored.isBlank()) null else rules.firstOrNull {
            ruleType(it.target, incomeLower) in types && stored.contains(it.pattern, ignoreCase = true)
        }
        fun decide(rule: Rule): Decision = when (ruleType(rule.target, incomeLower)) {
            RuleType.TRANSFER -> Decision(TxKind.TRANSFER, null)
            RuleType.INCOME -> Decision(TxKind.INCOME, rule.target)
            RuleType.EXPENSE -> Decision(TxKind.EXPENSE, rule.target)
        }

        val refund = positive && refundWord.containsMatchIn(stored)
        if (!positive || refund) {
            find(RuleType.EXPENSE, RuleType.TRANSFER)?.let { return decide(it) }
            return Decision(TxKind.EXPENSE, OTHER_CATEGORY_KEY, unmatched = true)
        }
        find(RuleType.INCOME, RuleType.TRANSFER)?.let { return decide(it) }
        find(RuleType.EXPENSE)?.let { return decide(it) }
        return Decision(TxKind.INCOME, OTHER_INCOME_CATEGORY_KEY, unmatched = true)
    }

    private fun ruleType(target: String, incomeLower: Set<String>): RuleType = when {
        target == TRANSFER_RULE_TARGET -> RuleType.TRANSFER
        target in DEFAULT_INCOME_CATEGORY_KEYS || target.lowercase(Locale.ROOT) in incomeLower -> RuleType.INCOME
        else -> RuleType.EXPENSE
    }

    /** Titoli row of a formula such as "=-Titoli!E5" or "Titoli!D91" (spaces and '$' ignored), else null. */
    private fun titoliRowOf(formula: String?): Int? {
        if (formula == null) return null
        val text = formula.replace(" ", "").replace("$", "").removePrefix("=")
        val m = titoliLink.matchEntire(text) ?: return null
        return (m.groupValues[1].ifEmpty { m.groupValues[2] }).toInt()
    }

    private fun cellText(sheet: Sheet, row: Int, col: Int): String =
        sheet.cell(row, col + 1)?.let { (it as? String ?: it.toString()).trim() }.orEmpty()

    /** A cell's exact value in cents (no rounding). */
    private fun exactCents(amount: Double): BigDecimal = BigDecimal(amount.toString()).movePointRight(2)

    /** Rounds an exact cents value half up, keeping the sign. */
    private fun BigDecimal.roundCents(): Long = setScale(0, RoundingMode.HALF_UP).longValueExact()

    private fun columnLetters(col: Int): String {
        var n = col
        val sb = StringBuilder()
        while (n > 0) {
            sb.insert(0, 'A' + (n - 1) % 26)
            n = (n - 1) / 26
        }
        return sb.toString()
    }
}
