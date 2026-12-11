package app.accounting.ui

import app.accounting.importer.Rule
import app.accounting.importer.SkipReason
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.Trade
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Synthetic workbook and rules only. Nothing here comes from real data. */
class ImportLogicTest {

    private val ns = """xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
        """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships""""

    private fun serial(date: LocalDate): String =
        ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), date).toString()

    private fun text(ref: String, value: String) =
        """<c r="$ref" t="inlineStr"><is><t>$value</t></is></c>"""

    private fun number(ref: String, value: String) = """<c r="$ref"><v>$value</v></c>"""

    /** One sheet "2026": header row, then three synthetic rows (two expenses, one income). */
    /** Synthetic Titoli sheet: two purchases (one with no quantity, so skipped) and one sale. */
    private fun titoliSheetXml(): String {
        val rows = """<row r="2">${text("A2", "Data")}${text("B2", "Ticker")}${text("C2", "Causale")}${text("D2", "Investito")}${text("E2", "Quantità")}</row>""" +
            """<row r="3">${number("A3", serial(LocalDate.of(2026, 1, 10)))}${text("B3", "SYNTH")}${number("D3", "1000")}${number("E3", "10")}</row>""" +
            """<row r="4">${number("A4", serial(LocalDate.of(2026, 2, 1)))}${text("B4", "SYNTH")}${number("D4", "500")}</row>""" +
            """<row r="6">${text("A6", "Data")}${text("B6", "Ticker")}${text("C6", "Importo")}${text("D6", "Quantità")}</row>""" +
            """<row r="7">${number("A7", serial(LocalDate.of(2026, 4, 1)))}${text("B7", "SYNTH")}${number("C7", "400")}${number("D7", "3")}</row>"""
        return """<?xml version="1.0" encoding="UTF-8"?><worksheet $ns><sheetData>$rows</sheetData></worksheet>"""
    }

    private fun workbookBytes(titoli: String? = null): ByteArray {
        val header = """<row r="1">${text("B1", "Conto Corrente")}${text("C1", "Causale")}</row>"""
        val rows = """<row r="2">${number("A2", serial(LocalDate.of(2026, 3, 5)))}${number("B2", "-10.5")}${text("C2", "Supermercato Alfa")}</row>""" +
            """<row r="3">${number("A3", serial(LocalDate.of(2026, 3, 6)))}${number("B3", "-20")}${text("C3", "Ristorante Gamma carta di credito")}</row>""" +
            """<row r="4">${number("A4", serial(LocalDate.of(2026, 3, 7)))}${number("B4", "100")}${text("C4", "Stipendio test")}</row>"""
        val sheet = """<?xml version="1.0" encoding="UTF-8"?><worksheet $ns><sheetData>$header$rows</sheetData></worksheet>"""
        val sheetEntries = """<sheet name="2026" sheetId="1" r:id="rId1"/>""" +
            (if (titoli != null) """<sheet name="Titoli" sheetId="2" r:id="rId2"/>""" else "")
        val relEntries = """<Relationship Id="rId1" Type="worksheet" Target="worksheets/sheet1.xml"/>""" +
            (if (titoli != null) """<Relationship Id="rId2" Type="worksheet" Target="worksheets/sheet2.xml"/>""" else "")
        val files = mapOf(
            "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8"?><workbook $ns><sheets>$sheetEntries</sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$relEntries</Relationships>""",
            "xl/worksheets/sheet1.xml" to sheet,
        ) + listOfNotNull(titoli?.let { "xl/worksheets/sheet2.xml" to it })
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            for ((name, body) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private val csv = "pattern;category\nsupermercato;Spesa alimentare e casa\nristorante;Ristorazione\n"

    @Test
    fun rulesFromFile_areUsed_andImportCountIsRight() {
        val plan = analyzeImport(ByteArrayInputStream(workbookBytes()), csv, savedRules = emptyList())

        assertTrue(plan.rulesFromFile)
        assertEquals(
            listOf(Rule("supermercato", "Spesa alimentare e casa"), Rule("ristorante", "Ristorazione")),
            plan.rules,
        )
        assertEquals(3, plan.result.summary.imported)
        assertEquals(2, plan.result.summary.countsByKind[TxKind.EXPENSE])
        assertEquals(1, plan.result.summary.countsByKind[TxKind.INCOME])
        assertEquals(emptyMap<SkipReason, Int>(), plan.result.summary.skipped)
        assertEquals(1050L, plan.result.expenses[0].amountCents)
        assertEquals("Ristorazione", plan.result.expenses[1].categoryTarget)
        // "Stipendio test" matches no rule: OTHER_INCOME. The expense rules do not apply to it.
        assertEquals(OTHER_INCOME_CATEGORY_KEY, plan.result.expenses[2].categoryTarget)
        assertEquals(1, plan.result.summary.unmatched)
    }

    @Test
    fun withoutRulesFile_savedRulesAreUsed() {
        val saved = listOf(Rule("alfa", "Altro"))
        val plan = analyzeImport(ByteArrayInputStream(workbookBytes()), null, savedRules = saved)

        assertFalse(plan.rulesFromFile)
        assertEquals(saved, plan.rules)
        assertEquals(3, plan.result.summary.imported)
        // "Ristorante Gamma" and "Stipendio test" match no saved rule.
        assertEquals(2, plan.result.summary.unmatched)
    }

    @Test
    fun incomeNames_arePassedThrough() {
        val saved = listOf(Rule("stipendio", "Lavoro"))
        val plan = analyzeImport(ByteArrayInputStream(workbookBytes()), null, savedRules = saved, incomeNames = setOf("lavoro"))

        assertEquals(TxKind.INCOME, plan.result.expenses[2].kind)
        assertEquals("Lavoro", plan.result.expenses[2].categoryTarget)
    }

    @Test
    fun badCsvLine_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            analyzeImport(ByteArrayInputStream(workbookBytes()), "pattern;category\nnot a valid line\n", emptyList())
        }
    }

    @Test
    fun titoliSheet_yieldsTradesAndSkippedRowsInPlan() {
        val plan = analyzeImport(ByteArrayInputStream(workbookBytes(titoliSheetXml())), null, savedRules = emptyList())

        assertEquals(
            listOf(
                Trade(LocalDate.of(2026, 1, 10), "SYNTH", TradeSide.BUY, 10.0, 100_000L, ""),
                Trade(LocalDate.of(2026, 4, 1), "SYNTH", TradeSide.SELL, 3.0, 40_000L, ""),
            ),
            plan.trades,
        )
        assertEquals(listOf("Titoli!E4"), plan.titoliSkippedRows)
        // The ledger import ignores the Titoli sheet: still the three rows of the year sheet.
        assertEquals(3, plan.result.summary.imported)
        // No Kraken sheet in this workbook: the crypto fields stay empty.
        assertTrue(plan.cryptoTrades.isEmpty() && plan.cryptoTransfers.isEmpty() && plan.krakenSkippedRows.isEmpty())
    }

    @Test
    fun notAnXlsx_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            analyzeImport(ByteArrayInputStream("plain text".toByteArray()), null, emptyList())
        }
    }
}
