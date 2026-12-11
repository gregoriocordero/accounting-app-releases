package app.accounting.importer

import app.accounting.model.Trade
import app.accounting.model.TradeSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class TitoliImporterTest {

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

    private fun purchaseHeader(quantityHeader: String = "Quantità", investedHeader: String = "Investito ") = mapOf(
        "A1" to "Acquisti",
        "A2" to "Data", "B2" to "Ticker", "C2" to "Causale", "D2" to investedHeader,
        "E2" to "Valore Mercato (EUR)", "F2" to "Cambio Medio", "G2" to "Valore Mercato (USD)",
        "H2" to "PMC (USD)", "I2" to "PMC (EUR)", "J2" to quantityHeader,
    )

    // Purchases in rows 3-8, filler in 5-6, side block in L2:O4, sales in rows 11-12.
    private fun titoliSheet(name: String = "Titoli"): Sheet = sheet(
        name,
        purchaseHeader() + mapOf(
            "A3" to serial(2026, 1, 10), "B3" to "AAA", "C3" to " first buy ", "D3" to 1000.0, "J3" to 10.0,
            "A4" to serial(2026, 2, 1), "B4" to "BBB", "D4" to 500.5, "J4" to 5.0,
            // Formula-only filler: no date, no ticker.
            "E5" to 12.0, "F5" to 1.1,
            "G6" to 3.0, "H6" to 4.0,
            "A7" to serial(2026, 3, 5), "B7" to " AAA ", "C7" to "note", "D7" to 250.0, "J7" to 2.0,
            // Side block, unrelated to the trades.
            "L2" to "Ticker", "M2" to "Investito", "N2" to "Quantità", "O2" to "Guadagno",
            "L3" to "AAA", "M3" to 1000.0, "N3" to 10.0, "O3" to 50.0,
            "L4" to "BBB", "M4" to 500.5, "N4" to 5.0, "O4" to -20.0,
            "A10" to "Vendite",
            "A11" to "Data", "B11" to "Ticker", "C11" to "Importo", "D11" to "Quantità",
            "A12" to serial(2026, 4, 1), "B12" to "AAA", "C12" to 400.0, "D12" to 3.0,
        ),
    )

    @Test
    fun `reads purchases and sales by header text`() {
        val result = TitoliImporter.import(Workbook(listOf(titoliSheet())))

        assertEquals(
            listOf(
                Trade(LocalDate.of(2026, 1, 10), "AAA", TradeSide.BUY, 10.0, 100_000L, "first buy"),
                Trade(LocalDate.of(2026, 2, 1), "BBB", TradeSide.BUY, 5.0, 50_050L, ""),
                Trade(LocalDate.of(2026, 3, 5), "AAA", TradeSide.BUY, 2.0, 25_000L, "note"),
                Trade(LocalDate.of(2026, 4, 1), "AAA", TradeSide.SELL, 3.0, 40_000L, ""),
            ),
            result.trades,
        )
        assertTrue(result.skippedRows.isEmpty())
        assertEquals(listOf(3, 4, 7, 12), result.rows)
    }

    @Test
    fun `missing sheet gives empty result`() {
        val other = sheet("2026", mapOf("A1" to "Data", "B1" to "Ticker"))
        val result = TitoliImporter.import(Workbook(listOf(other)))
        assertTrue(result.trades.isEmpty())
        assertTrue(result.skippedRows.isEmpty())
    }

    @Test
    fun `sheet name matches case-insensitively and trimmed`() {
        val result = TitoliImporter.import(Workbook(listOf(titoliSheet(" TITOLI "))))
        assertEquals(4, result.trades.size)
    }

    @Test
    fun `bad amount goes to skippedRows and is not imported`() {
        val s = sheet(
            "Titoli",
            purchaseHeader() + mapOf(
                "A3" to serial(2026, 1, 10), "B3" to "AAA", "D3" to 1000.0, "J3" to 10.0,
                "A4" to serial(2026, 1, 11), "B4" to "CCC", "D4" to "oops", "J4" to 1.0,
            ),
        )
        val result = TitoliImporter.import(Workbook(listOf(s)))
        assertEquals(listOf("AAA"), result.trades.map { it.ticker })
        assertEquals(listOf("Titoli!D4"), result.skippedRows)
    }

    @Test
    fun `missing quantity goes to skippedRows`() {
        val s = sheet(
            "Titoli",
            purchaseHeader() + mapOf("A3" to serial(2026, 1, 10), "B3" to "DDD", "D3" to 80.0),
        )
        val result = TitoliImporter.import(Workbook(listOf(s)))
        assertTrue(result.trades.isEmpty())
        assertEquals(listOf("Titoli!J3"), result.skippedRows)
    }

    @Test
    fun `header with decomposed accent is matched`() {
        val decomposed = "Quantità"
        val s = sheet(
            "Titoli",
            purchaseHeader(quantityHeader = decomposed) + mapOf(
                "A3" to serial(2026, 1, 10), "B3" to "AAA", "D3" to 100.0, "J3" to 1.0,
            ),
        )
        val result = TitoliImporter.import(Workbook(listOf(s)))
        assertEquals(1, result.trades.size)
        assertEquals(1.0, result.trades.single().quantity, 0.0)
    }

    @Test
    fun `date1904 workbook shifts serial dates`() {
        val s = sheet(
            "Titoli",
            purchaseHeader() + mapOf("A3" to 1.0, "B3" to "AAA", "D3" to 100.0, "J3" to 1.0),
        )
        val result = TitoliImporter.import(Workbook(listOf(s), date1904 = true))
        assertEquals(LocalDate.of(1904, 1, 2), result.trades.single().date)
    }
}
