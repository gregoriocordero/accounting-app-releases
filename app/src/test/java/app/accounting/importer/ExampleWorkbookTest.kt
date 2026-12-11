package app.accounting.importer

import app.accounting.model.PaymentMethod
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import app.accounting.model.computeHoldings
import app.accounting.model.cryptoCash
import app.accounting.model.saleGains
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Checks the shipped example workbook against the shipped example rules. Synthetic data only. */
class ExampleWorkbookTest {

    private fun exampleFile(name: String): File = listOf(
        File("../docs/examples/$name"),
        File("docs/examples/$name"),
    ).first { it.exists() }

    @Test
    fun `example workbook imports with the example rules and balances to the totals rows`() {
        val workbook = exampleFile("workbook-example.xlsx").inputStream().use { XlsxReader.read(it) }
        val rules = RulesCsv.parse(exampleFile("rules-example.csv").readText(Charsets.UTF_8))
        val result = SpreadsheetImporter.import(workbook, rules)
        val summary = result.summary

        assertEquals(0, summary.unmatched)
        assertEquals(23, summary.countsByKind[TxKind.EXPENSE])
        assertEquals(14, summary.countsByKind[TxKind.INCOME])
        assertEquals(12, summary.countsByKind[TxKind.TRANSFER])
        assertEquals(3, summary.countsByKind[TxKind.OPENING])
        assertEquals(52, summary.imported)
        assertEquals(1, summary.refunds)
        assertEquals(5, result.expenses.count { it.method == PaymentMethod.CREDIT_CARD })
        assertTrue(result.expenses.any { it.method == PaymentMethod.CREDIT_CARD })

        assertTrue(summary.dateFixes.isEmpty())
        assertEquals(emptyMap<SkipReason, Int>(), summary.skipped)

        assertEquals(setOf(2025, 2026), result.totalsRow.keys)
        for ((year, totals) in result.totalsRow) {
            val end = result.yearEndBalances.getValue(year)
            for ((store, expected) in totals) {
                assertEquals("year $year store $store", expected, end[store])
            }
        }
    }

    @Test
    fun `example workbook trades are read and linked to their bank rows`() {
        val workbook = exampleFile("workbook-example.xlsx").inputStream().use { XlsxReader.read(it) }
        val rules = RulesCsv.parse(exampleFile("rules-example.csv").readText(Charsets.UTF_8))
        val result = SpreadsheetImporter.import(workbook, rules)
        val titoli = TitoliImporter.import(workbook)

        assertEquals(3, titoli.trades.count { it.side == TradeSide.BUY })
        assertEquals(1, titoli.trades.count { it.side == TradeSide.SELL })
        assertEquals(titoli.trades.size, titoli.rows.size)
        val linked = result.expenses.mapNotNull { it.titoliRow }.toSet()
        assertTrue(titoli.rows.all { it in linked })

        val gains = saleGains(titoli.trades)
        assertEquals(1, gains.size)
        assertTrue(gains.single().gainCents > 0)
        assertEquals(10_000L, gains.single().gainCents)
    }

    @Test
    fun `example workbook crypto sheet is read`() {
        val workbook = exampleFile("workbook-example.xlsx").inputStream().use { XlsxReader.read(it) }
        val kraken = KrakenImporter.import(workbook)

        assertEquals(6, kraken.trades.size)
        assertEquals(4, kraken.trades.count { it.side == TradeSide.BUY })
        assertEquals(2, kraken.trades.count { it.side == TradeSide.SELL })
        assertEquals(listOf(100_000L, 50_000L), kraken.transfers.map { it.amountCents })
        assertEquals(2, kraken.datesFromAbove)
        assertEquals(emptyList<String>(), kraken.skippedRows)
        assertEquals(104_000L, cryptoCash(kraken.transfers.map { it.amountCents }, kraken.trades).cashCents)

        val holdings = computeHoldings(kraken.trades, emptyMap()).associateBy { it.ticker }
        val alpha = holdings.getValue("Alphacoin")
        assertEquals(0.015, alpha.quantity, 1e-9)
        assertEquals(6_000L, alpha.realizedGainCents)
        val beta = holdings.getValue("Betacoin")
        assertEquals(0.0, beta.quantity, 1e-9)
        assertEquals(3_000L, beta.realizedGainCents)
        val gamma = holdings.getValue("Gammacoin")
        assertEquals(12.5, gamma.quantity, 1e-9)
    }
}
