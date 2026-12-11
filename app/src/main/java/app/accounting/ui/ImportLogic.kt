package app.accounting.ui

import app.accounting.importer.ImportResult
import app.accounting.importer.KrakenImporter
import app.accounting.importer.Rule
import app.accounting.importer.RulesCsv
import app.accounting.importer.SpreadsheetImporter
import app.accounting.importer.TitoliImporter
import app.accounting.importer.XlsxReader
import app.accounting.model.CryptoTransfer
import app.accounting.model.Trade
import java.io.InputStream

/**
 * Result of analysing a workbook; nothing is stored until the user confirms.
 * [trades] and [titoliSkippedRows] come from the Titoli sheet. [tradeRows] is the Titoli row of each trade;
 * [linkedTrades] counts the trades whose Titoli row has a bank row (the bank row moves with the trade).
 * [cryptoTrades], [cryptoTransfers], [krakenSkippedRows] and [krakenDatesFromAbove] come from the Kraken sheet.
 */
data class ImportPlan(
    val result: ImportResult,
    val rules: List<Rule>,
    val rulesFromFile: Boolean,
    val trades: List<Trade> = emptyList(),
    val titoliSkippedRows: List<String> = emptyList(),
    val tradeRows: List<Int> = emptyList(),
    val linkedTrades: Int = 0,
    val cryptoTrades: List<Trade> = emptyList(),
    val cryptoTransfers: List<CryptoTransfer> = emptyList(),
    val krakenSkippedRows: List<String> = emptyList(),
    val krakenDatesFromAbove: Int = 0,
)

/**
 * Reads the workbook and builds the import preview. Rules come from [rulesCsv] when it is given,
 * otherwise from [savedRules]. Throws IllegalArgumentException on unreadable xlsx or bad CSV.
 */
fun analyzeImport(
    xlsx: InputStream,
    rulesCsv: String?,
    savedRules: List<Rule>,
    incomeNames: Set<String> = emptySet(),
): ImportPlan {
    val workbook = XlsxReader.read(xlsx)
    val rules = if (rulesCsv != null) RulesCsv.parse(rulesCsv) else savedRules
    val titoli = TitoliImporter.import(workbook)
    val result = SpreadsheetImporter.import(workbook, rules, incomeNames)
    val kraken = KrakenImporter.import(workbook)
    return ImportPlan(
        result = result,
        rules = rules,
        rulesFromFile = rulesCsv != null,
        trades = titoli.trades,
        titoliSkippedRows = titoli.skippedRows,
        tradeRows = titoli.rows,
        linkedTrades = titoli.rows.count { row -> result.expenses.any { it.titoliRow == row } },
        cryptoTrades = kraken.trades,
        cryptoTransfers = kraken.transfers,
        krakenSkippedRows = kraken.skippedRows,
        krakenDatesFromAbove = kraken.datesFromAbove,
    )
}
