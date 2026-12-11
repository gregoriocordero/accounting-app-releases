package app.accounting.importer

import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.computeHoldings
import app.accounting.model.normalizeTicker
import app.accounting.model.portfolioTotals
import app.accounting.model.saleGains
import app.accounting.model.TxKind
import org.junit.Assume
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Opt-in local check against the owner's private file: runs only when env var REAL_XLSX is set.
 * Prints counts only, plus per year and store the difference in cents between the running balance
 * and the sheet totals row (every line starts with "REALCHECK "). Asserts nothing beyond not crashing.
 */
class RealFileImportCheck {

    @Test
    fun realFileCheck() {
        val path = System.getenv("REAL_XLSX")
        Assume.assumeTrue(path != null)
        val workbook = File(checkNotNull(path)).inputStream().use { XlsxReader.read(it) }
        val result = SpreadsheetImporter.import(workbook, emptyList())
        val summary = result.summary

        println("REALCHECK rows=${summary.imported}")
        for (kind in TxKind.entries) {
            println("REALCHECK kind ${kind.name}=${summary.countsByKind[kind] ?: 0}")
        }
        println("REALCHECK refunds=${summary.refunds}")
        println("REALCHECK openingAdjustments=${summary.openingAdjustments.size}")
        for (reason in SkipReason.entries) {
            println("REALCHECK skipped ${reason.name}=${summary.skipped[reason] ?: 0}")
        }
        println("REALCHECK dateFixes=${summary.dateFixes.size}")
        println("REALCHECK unmatched=${summary.unmatched}")

        // Trades whose Titoli row has a bank row (the bank row moves with the trade). Counts only.
        val titoli = TitoliImporter.import(workbook)
        val linkedRows = result.expenses.mapNotNull { it.titoliRow }.toSet()
        val linkedTrades = titoli.rows.count { it in linkedRows }
        println("REALCHECK linkedTrades=$linkedTrades")
        println("REALCHECK unlinkedTrades=${titoli.trades.size - linkedTrades}")

        // Kraken sheet: crypto trades and transfers. Counts and flags only.
        val kraken = KrakenImporter.import(workbook)
        println("REALCHECK crypto trades=${kraken.trades.size} buys=${kraken.trades.count { it.side == TradeSide.BUY }} " +
            "sells=${kraken.trades.count { it.side == TradeSide.SELL }} transfers=${kraken.transfers.size} " +
            "datesFromAbove=${kraken.datesFromAbove} skipped=${kraken.skippedRows.size}")
        val coins = kraken.trades.map { normalizeTicker(it.ticker) }.toSet()
        val openCoins = computeHoldings(kraken.trades, emptyMap()).count { it.quantity > 0.0 }
        println("REALCHECK crypto coins=${coins.size} open=$openCoins")
        val cash = kraken.transfers.sumOf { it.amountCents } -
            kraken.trades.filter { it.side == TradeSide.BUY }.sumOf { it.amountCents } +
            kraken.trades.filter { it.side == TradeSide.SELL }.sumOf { it.amountCents }
        println("REALCHECK crypto cashDiffCents=${sheetCashCents(workbook)?.let { cash - it } ?: "missing"}")

        // Realized gain of each sale (saleGains) must add up to the holdings' realized total. Counts and a flag only.
        val gains = saleGains(titoli.trades)
        val realized = portfolioTotals(computeHoldings(titoli.trades, emptyMap())).realizedGainCents
        println("REALCHECK saleGains n=${gains.size} matchesRealized=${gains.sumOf { it.gainCents } == realized}")

        // Difference (cents) between running balance and totals row, per year and store. Only when a totals row exists.
        for ((year, totals) in result.totalsRow.toSortedMap()) {
            val end = result.yearEndBalances[year].orEmpty()
            for (store in listOf(Store.BANK, Store.CASH, Store.POSTAL)) {
                val expected = totals[store] ?: continue
                println("REALCHECK diff year=$year store=${store.name} cents=${(end[store] ?: 0L) - expected}")
            }
        }

        // Optional: same import with the owner's private rules file. Counts only.
        val rulesPath = System.getenv("REAL_RULES")
        if (rulesPath != null) {
            val rules = RulesCsv.parse(File(rulesPath).readText(Charsets.UTF_8))
            val ruled = SpreadsheetImporter.import(workbook, rules)
            println("REALCHECK rules=${rules.size}")
            println("REALCHECK ruled unmatched=${ruled.summary.unmatched}")
            ruled.expenses.groupingBy { it.kind.name + ":" + (it.categoryTarget ?: "-") }.eachCount()
                .entries.sortedByDescending { it.value }
                .forEach { (target, count) -> println("REALCHECK category $target=$count") }
        }
    }

    /** Cents of the "Totale disponibile" row (Importo cell) of the Kraken sheet, or null if not found. Prints no values. */
    private fun sheetCashCents(workbook: Workbook): Long? {
        val sheet = workbook.sheets.firstOrNull { it.name.trim().equals("Kraken", ignoreCase = true) } ?: return null
        val header = findHeaderRow(sheet, listOf("data", "movimento", "importo", "corrispettivo"), after = 0) ?: return null
        val amountCol = columnsOf(sheet, header).getValue("importo")
        val row = sheet.rows.keys.sorted().firstOrNull { r ->
            sheet.rows[r].orEmpty().values.any { it is String && normalizeCellText(it).equals("Totale disponibile", ignoreCase = true) }
        } ?: return null
        val value = sheet.cell(row, amountCol) as? Double ?: return null
        return BigDecimal(value.toString()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
    }
}
