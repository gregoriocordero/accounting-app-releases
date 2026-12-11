package app.accounting.importer

import app.accounting.model.CryptoTransfer
import app.accounting.model.Trade
import app.accounting.model.TradeSide
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlin.math.abs

/** [skippedRows]: cell refs (e.g. "Kraken!D7") of rows that could not be read; [datesFromAbove]: rows without a date that took the date of the row above. */
data class KrakenResult(
    val trades: List<Trade>,
    val transfers: List<CryptoTransfer>,
    val skippedRows: List<String>,
    val datesFromAbove: Int,
)

/**
 * Reads the "Kraken" sheet (the crypto exchange ledger). The header row holds Data, Movimento, Importo and
 * Corrispettivo (found by text; side tables to the right are ignored). Data rows follow until the first row
 * whose Movimento is blank. A row without a date takes the date of the row above.
 * Movimento "Deposito" or "Prelievo" is a transfer: Importo is signed (positive: into the exchange).
 * Any other Movimento is a coin: Importo negative is a purchase (euros spent), positive a sale (euros received),
 * and Corrispettivo is the coin quantity (its absolute value is used).
 */
object KrakenImporter {
    private val headers = listOf("data", "movimento", "importo", "corrispettivo")
    private val transferKinds = setOf("deposito", "prelievo")

    fun import(workbook: Workbook): KrakenResult {
        val sheet = workbook.sheets.firstOrNull { it.name.trim().equals("Kraken", ignoreCase = true) }
            ?: return KrakenResult(emptyList(), emptyList(), emptyList(), 0)
        val headerRow = findHeaderRow(sheet, headers, after = 0)
            ?: return KrakenResult(emptyList(), emptyList(), emptyList(), 0)
        val lastRow = sheet.rows.keys.maxOrNull() ?: headerRow
        val cols = columnsOf(sheet, headerRow)
        val dateCol = cols.getValue("data")
        val movementCol = cols.getValue("movimento")
        val amountCol = cols.getValue("importo")
        val quantityCol = cols.getValue("corrispettivo")

        val skipped = mutableListOf<String>()
        val trades = mutableListOf<Trade>()
        val transfers = mutableListOf<CryptoTransfer>()
        var datesFromAbove = 0
        var previousDate: LocalDate? = null

        for (row in headerRow + 1..lastRow) {
            val movement = normalizeCellText(sheet.cell(row, movementCol))
            if (movement.isEmpty()) break

            val dateCell = sheet.cell(row, dateCol)
            val fromAbove = isBlank(dateCell)
            val date = if (fromAbove) previousDate else (dateCell as? Double)?.let { excelSerialToDate(it, workbook.date1904) }
            if (date == null) {
                skipped += cellRef(dateCol, row)
                continue
            }
            val cents = (sheet.cell(row, amountCol) as? Double)?.takeIf { it.isFinite() && it != 0.0 }
                ?.let { BigDecimal(it.toString()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact() }
                ?.takeIf { it != 0L }
            if (cents == null) {
                skipped += cellRef(amountCol, row)
                continue
            }

            if (normalizeText(movement) in transferKinds) {
                transfers += CryptoTransfer(date, cents, note = "")
            } else {
                val quantity = (sheet.cell(row, quantityCol) as? Double)?.takeIf { it != 0.0 }
                if (quantity == null) {
                    skipped += cellRef(quantityCol, row)
                    continue
                }
                val side = if (cents < 0) TradeSide.BUY else TradeSide.SELL
                trades += Trade(date, movement, side, abs(quantity), abs(cents), note = "")
            }
            previousDate = date
            if (fromAbove) datesFromAbove++
        }
        return KrakenResult(trades, transfers, skipped, datesFromAbove)
    }

    private fun cellRef(col: Int, row: Int): String = "Kraken!${columnLetters(col)}$row"
}
