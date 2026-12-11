package app.accounting.importer

import app.accounting.model.CryptoTransfer
import app.accounting.model.Trade
import app.accounting.model.TradeSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Synthetic Kraken sheet only: made-up coin names and round amounts. */
class KrakenImporterTest {

    // Synthetic sheet builder: cell refs like "B3" mapped to values.
    private fun sheet(name: String, cells: Map<String, Any>): Sheet {
        val rows = mutableMapOf<Int, MutableMap<Int, Any>>()
        for ((ref, value) in cells) {
            val m = Regex("([A-Z]+)(\\d+)").matchEntire(ref) ?: error("bad ref $ref")
            val col = m.groupValues[1].fold(0) { acc, c -> acc * 26 + (c - 'A' + 1) }
            rows.getOrPut(m.groupValues[2].toInt()) { mutableMapOf() }[col] = value
        }
        return Sheet(name, rows)
    }

    private fun serial(y: Int, m: Int, d: Int): Double =
        ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), LocalDate.of(y, m, d)).toDouble()

    // Headers in row 3, columns B-E; a side table in G-I with a second "Importo" that must be ignored.
    private val header = mapOf(
        "B3" to "Data", "C3" to "Movimento", "D3" to "Importo", "E3" to "Corrispettivo",
        "G3" to "Valuta", "H3" to "Investito", "I3" to "Importo",
        "G4" to "EUR", "H4" to 999.0, "I4" to 888.0,
    )

    private fun krakenSheet(extra: Map<String, Any>, name: String = "Kraken"): Sheet = sheet(name, header + extra)

    @Test
    fun `reads deposit, purchase and sale with headers in row 3 and side table ignored`() {
        val s = krakenSheet(
            mapOf(
                "B4" to serial(2026, 1, 5), "C4" to "Deposito", "D4" to 1000.0,
                "B5" to serial(2026, 1, 6), "C5" to "Coinone", "D5" to -250.5, "E5" to 0.12345678,
                "B6" to serial(2026, 1, 7), "C6" to "Coinone", "D6" to 100.0, "E6" to -0.05,
            ),
        )
        val result = KrakenImporter.import(Workbook(listOf(s)))

        assertEquals(listOf(CryptoTransfer(LocalDate.of(2026, 1, 5), 100_000L, "")), result.transfers)
        assertEquals(
            listOf(
                Trade(LocalDate.of(2026, 1, 6), "Coinone", TradeSide.BUY, 0.12345678, 25_050L, ""),
                Trade(LocalDate.of(2026, 1, 7), "Coinone", TradeSide.SELL, 0.05, 10_000L, ""),
            ),
            result.trades,
        )
        assertTrue(result.skippedRows.isEmpty())
        assertEquals(0, result.datesFromAbove)
    }

    @Test
    fun `row without date takes the date of the row above and is counted`() {
        val s = krakenSheet(
            mapOf(
                "B4" to serial(2026, 2, 1), "C4" to "Deposito", "D4" to 500.0,
                "C5" to "Coinone", "D5" to -100.0, "E5" to 4.0,
            ),
        )
        val result = KrakenImporter.import(Workbook(listOf(s)))

        assertEquals(listOf(Trade(LocalDate.of(2026, 2, 1), "Coinone", TradeSide.BUY, 4.0, 10_000L, "")), result.trades)
        assertEquals(1, result.datesFromAbove)
        assertTrue(result.skippedRows.isEmpty())
    }

    @Test
    fun `first data row without date is skipped`() {
        val s = krakenSheet(
            mapOf(
                "C4" to "Deposito", "D4" to 500.0,
                "B5" to serial(2026, 3, 2), "C5" to "Deposito", "D5" to 200.0,
            ),
        )
        val result = KrakenImporter.import(Workbook(listOf(s)))

        assertEquals(listOf("Kraken!B4"), result.skippedRows)
        assertEquals(listOf(CryptoTransfer(LocalDate.of(2026, 3, 2), 20_000L, "")), result.transfers)
        assertEquals(0, result.datesFromAbove)
    }

    @Test
    fun `a skipped row does not change the previous date`() {
        val s = krakenSheet(
            mapOf(
                "B4" to serial(2026, 3, 1), "C4" to "Deposito", "D4" to 500.0,
                "B5" to serial(2026, 3, 2), "C5" to "Deposito", "D5" to "oops",
                "C6" to "Deposito", "D6" to 200.0,
            ),
        )
        val result = KrakenImporter.import(Workbook(listOf(s)))

        assertEquals(listOf("Kraken!D5"), result.skippedRows)
        assertEquals(
            listOf(
                CryptoTransfer(LocalDate.of(2026, 3, 1), 50_000L, ""),
                CryptoTransfer(LocalDate.of(2026, 3, 1), 20_000L, ""),
            ),
            result.transfers,
        )
        assertEquals(1, result.datesFromAbove)
    }

    @Test
    fun `reading stops at the first blank movement and ignores totals below`() {
        val s = krakenSheet(
            mapOf(
                "B4" to serial(2026, 1, 5), "C4" to "Deposito", "D4" to 300.0,
                // Row 5 has no Movimento: the end of the data.
                "B5" to serial(2026, 1, 6), "D5" to 0.0,
                "B6" to serial(2026, 1, 7), "C6" to "Coinone", "D6" to -10.0, "E6" to 1.0,
                "C7" to "Totale disponibile", "D7" to 290.0,
                "B8" to "Totale", "C8" to "Coinone", "D8" to 5.0, "E8" to 2.0,
            ),
        )
        val result = KrakenImporter.import(Workbook(listOf(s)))

        assertEquals(listOf(CryptoTransfer(LocalDate.of(2026, 1, 5), 30_000L, "")), result.transfers)
        assertTrue(result.trades.isEmpty())
        assertTrue(result.skippedRows.isEmpty())
    }

    @Test
    fun `negative deposit or withdrawal is a withdrawal with negative cents`() {
        val s = krakenSheet(
            mapOf(
                "B4" to serial(2026, 4, 1), "C4" to " Prelievo ", "D4" to -20.0,
                "C5" to "deposito", "D5" to -1.5,
            ),
        )
        val result = KrakenImporter.import(Workbook(listOf(s)))

        assertEquals(
            listOf(
                CryptoTransfer(LocalDate.of(2026, 4, 1), -2_000L, ""),
                CryptoTransfer(LocalDate.of(2026, 4, 1), -150L, ""),
            ),
            result.transfers,
        )
        assertEquals(1, result.datesFromAbove)
    }

    @Test
    fun `coin row with zero amount or no quantity is skipped with its cell ref`() {
        val s = krakenSheet(
            mapOf(
                "B4" to serial(2026, 5, 1), "C4" to "Coinone", "D4" to 0.0, "E4" to 1.0,
                "B5" to serial(2026, 5, 2), "C5" to "Coinone", "D5" to -30.0,
                "B6" to serial(2026, 5, 3), "C6" to "Coinone", "D6" to -30.0, "E6" to 0.0,
            ),
        )
        val result = KrakenImporter.import(Workbook(listOf(s)))

        assertTrue(result.trades.isEmpty())
        assertEquals(listOf("Kraken!D4", "Kraken!E5", "Kraken!E6"), result.skippedRows)
    }

    @Test
    fun `missing sheet gives empty result`() {
        val other = krakenSheet(mapOf("B4" to serial(2026, 1, 5), "C4" to "Deposito", "D4" to 1.0), name = "2026")
        val result = KrakenImporter.import(Workbook(listOf(other)))

        assertEquals(KrakenResult(emptyList(), emptyList(), emptyList(), 0), result)
    }

    @Test
    fun `sheet name matches trimmed and ignoring case`() {
        val s = krakenSheet(mapOf("B4" to serial(2026, 1, 5), "C4" to "Deposito", "D4" to 1.0), name = " kRAKEN ")
        val result = KrakenImporter.import(Workbook(listOf(s)))

        assertEquals(1, result.transfers.size)
    }
}
