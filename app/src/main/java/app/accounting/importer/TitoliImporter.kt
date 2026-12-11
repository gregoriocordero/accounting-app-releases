package app.accounting.importer

import app.accounting.model.Trade
import app.accounting.model.TradeSide
import java.math.BigDecimal
import java.math.RoundingMode

/** [rows] is parallel to [trades]: the Titoli sheet row each trade was read from. */
data class TitoliResult(val trades: List<Trade>, val skippedRows: List<String>, val rows: List<Int> = emptyList())

/**
 * Reads the "Titoli" sheet: a purchases block (header row with Data, Ticker, Investito, Quantità)
 * followed by a sales block (header row with Data, Ticker, Importo, Quantità). Headers are found by text.
 */
object TitoliImporter {
    private val purchaseHeaders = listOf("data", "ticker", "investito", "quantità")
    private val saleHeaders = listOf("data", "ticker", "importo", "quantità")

    fun import(workbook: Workbook): TitoliResult {
        val sheet = workbook.sheets.firstOrNull { it.name.trim().equals("Titoli", ignoreCase = true) }
            ?: return TitoliResult(emptyList(), emptyList())
        val lastRow = sheet.rows.keys.maxOrNull() ?: return TitoliResult(emptyList(), emptyList())
        val skipped = mutableListOf<String>()
        val trades = mutableListOf<Trade>()
        val tradeRows = mutableListOf<Int>()

        val purchaseHeaderRow = findHeaderRow(sheet, purchaseHeaders, after = 0) ?: return TitoliResult(emptyList(), emptyList())
        val saleHeaderRow = findHeaderRow(sheet, saleHeaders, after = purchaseHeaderRow)
        val purchaseEnd = (saleHeaderRow ?: (lastRow + 1)) - 1

        val purchaseCols = columnsOf(sheet, purchaseHeaderRow)
        for (row in purchaseHeaderRow + 1..purchaseEnd) {
            readTrade(sheet, workbook.date1904, row, purchaseCols, TradeSide.BUY, "Investito", "Causale", skipped)
                ?.let { trades += it; tradeRows += row }
        }

        if (saleHeaderRow != null) {
            val saleCols = columnsOf(sheet, saleHeaderRow)
            for (row in saleHeaderRow + 1..lastRow) {
                readTrade(sheet, workbook.date1904, row, saleCols, TradeSide.SELL, "Importo", null, skipped)
                    ?.let { trades += it; tradeRows += row }
            }
        }
        return TitoliResult(trades, skipped, tradeRows)
    }

    /** Returns null for rows without a date and ticker (formula filler, labels, blanks). */
    private fun readTrade(
        sheet: Sheet,
        date1904: Boolean,
        row: Int,
        cols: Map<String, Int>,
        side: TradeSide,
        amountHeader: String,
        noteHeader: String?,
        skipped: MutableList<String>,
    ): Trade? {
        val dateCol = cols.getValue("data")
        val tickerCol = cols.getValue("ticker")
        val quantityCol = cols.getValue("quantità")
        val amountCol = cols.getValue(normalizeText(amountHeader))
        val dateCell = sheet.cell(row, dateCol)
        val ticker = normalizeCellText(sheet.cell(row, tickerCol))
        if (isBlank(dateCell) || ticker.isEmpty()) return null

        val date = (dateCell as? Double)?.let { excelSerialToDate(it, date1904) }
        if (date == null) {
            skipped += cellRef(dateCol, row)
            return null
        }
        val amount = centsOrNull(sheet.cell(row, amountCol))
        if (amount == null) {
            skipped += cellRef(amountCol, row)
            return null
        }
        val quantity = (sheet.cell(row, quantityCol) as? Double)?.takeIf { it > 0.0 }
        if (quantity == null) {
            skipped += cellRef(quantityCol, row)
            return null
        }
        val note = noteHeader?.let { cols[normalizeText(it)] }?.let { normalizeCellText(sheet.cell(row, it)) }.orEmpty()
        return Trade(date, ticker, side, quantity, amount, note)
    }

    private fun centsOrNull(value: Any?): Long? {
        val amount = value as? Double ?: return null
        if (amount <= 0.0) return null
        return BigDecimal(amount.toString()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
    }

    private fun cellRef(col: Int, row: Int): String = "Titoli!${columnLetters(col)}$row"
}
