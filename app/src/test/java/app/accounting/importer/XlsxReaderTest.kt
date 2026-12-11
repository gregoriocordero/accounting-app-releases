package app.accounting.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Synthetic xlsx files built in memory. No real data. */
class XlsxReaderTest {

    private class Part(val name: String, val file: String, val rows: String, val hidden: Boolean = false)

    private val mainNs = """xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
        """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships""""

    private fun sheetXml(rows: String) =
        """<?xml version="1.0" encoding="UTF-8"?><worksheet $mainNs><sheetData>$rows</sheetData></worksheet>"""

    private fun zipOf(files: Map<String, String>): InputStream {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            for ((name, body) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(bos.toByteArray())
    }

    /** Minimal package. Sheets are listed in workbook order; rIds follow that order, files may differ. */
    private fun book(
        sheets: List<Part>,
        date1904: Boolean = false,
        sharedStrings: String? = null,
        absoluteTargets: Boolean = false,
    ): InputStream {
        val pr = if (date1904) """<workbookPr date1904="1"/>""" else "<workbookPr/>"
        val sheetEls = sheets.mapIndexed { i, s ->
            val hidden = if (s.hidden) """ state="hidden"""" else ""
            """<sheet name="${s.name}" sheetId="${i + 1}"$hidden r:id="rId${i + 1}"/>"""
        }.joinToString("")
        val files = LinkedHashMap<String, String>()
        files["xl/workbook.xml"] =
            """<?xml version="1.0" encoding="UTF-8"?><workbook $mainNs>$pr<sheets>$sheetEls</sheets></workbook>"""
        val rels = sheets.mapIndexed { i, s ->
            val target = if (absoluteTargets) "/xl/worksheets/${s.file}" else "worksheets/${s.file}"
            """<Relationship Id="rId${i + 1}" Type="worksheet" Target="$target"/>"""
        }.joinToString("")
        files["xl/_rels/workbook.xml.rels"] =
            """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels</Relationships>"""
        for (s in sheets) files["xl/worksheets/${s.file}"] = sheetXml(s.rows)
        if (sharedStrings != null) files["xl/sharedStrings.xml"] =
            """<?xml version="1.0" encoding="UTF-8"?><sst $mainNs>$sharedStrings</sst>"""
        return zipOf(files)
    }

    private fun one(rows: String, date1904: Boolean = false): Sheet =
        XlsxReader.read(book(listOf(Part("Dati", "sheet1.xml", rows)), date1904 = date1904)).sheets.single()

    @Test
    fun sharedString_isReadByIndex() {
        val sst = """<si><t>Affitto</t></si><si><t>Spesa</t></si>"""
        val sheet = XlsxReader.read(
            book(listOf(Part("Dati", "sheet1.xml", """<row r="1"><c r="A1" t="s"><v>1</v></c></row>""")), sharedStrings = sst),
        ).sheets.single()
        assertEquals("Spesa", sheet.cell(1, 1))
    }

    @Test
    fun richTextSharedString_joinsRunsAndIgnoresPhoneticRuns() {
        val sst = """<si><r><t>Spesa </t></r><r><t>casa</t></r><rPh sb="0" eb="1"><t>XYZ</t></rPh></si>"""
        val sheet = XlsxReader.read(
            book(listOf(Part("Dati", "sheet1.xml", """<row r="1"><c r="A1" t="s"><v>0</v></c></row>""")), sharedStrings = sst),
        ).sheets.single()
        assertEquals("Spesa casa", sheet.cell(1, 1))
    }

    @Test
    fun inlineString_isRead() {
        val sheet = one("""<row r="1"><c r="A1" t="inlineStr"><is><t>ciao</t></is></c></row>""")
        assertEquals("ciao", sheet.cell(1, 1))
    }

    @Test
    fun number_isDouble() {
        val sheet = one("""<row r="2"><c r="B2"><v>12.5</v></c></row>""")
        assertEquals(12.5, sheet.cell(2, 2))
    }

    @Test
    fun formula_usesCachedNumber() {
        val sheet = one("""<row r="3"><c r="C3"><f>B2*2</f><v>25</v></c></row>""")
        assertEquals(25.0, sheet.cell(3, 3))
    }

    @Test
    fun formula_stringResult_usesCachedValue() {
        val sheet = one("""<row r="4"><c r="D4" t="str"><f>A1</f><v>ciao</v></c></row>""")
        assertEquals("ciao", sheet.cell(4, 4))
    }

    @Test
    fun boolean_isRead() {
        val sheet = one("""<row r="5"><c r="E5" t="b"><v>1</v></c></row><row r="6"><c r="E6" t="b"><v>0</v></c></row>""")
        assertEquals(true, sheet.cell(5, 5))
        assertEquals(false, sheet.cell(6, 5))
    }

    @Test
    fun errorCell_isSkipped() {
        val sheet = one("""<row r="1"><c r="F1" t="e"><v>#DIV/0!</v></c><c r="G1"><v>1</v></c></row>""")
        assertNull(sheet.cell(1, 6))
        assertEquals(1.0, sheet.cell(1, 7))
    }

    @Test
    fun formulaText_isKeptPerCell_andSharedFollowerHasNone() {
        val sheet = one("""<row r="5"><c r="B5"><f>-Titoli!E5</f><v>-100</v></c><c r="C5"><f t="shared" si="0"/><v>-2</v></c></row>""")
        assertEquals("-Titoli!E5", sheet.formula(5, 2))
        assertEquals(-100.0, sheet.cell(5, 2))
        assertNull(sheet.formula(5, 3))
    }

    @Test
    fun formulaWithoutCachedValue_isSkipped() {
        val sheet = one("""<row r="1"><c r="A1"><f>B1+1</f></c></row>""")
        assertNull(sheet.cell(1, 1))
    }

    @Test
    fun dateSerial_convertsWithExcelSerialToDate() {
        val sheet = one("""<row r="1"><c r="H1" s="1"><v>46000</v></c></row>""")
        val serial = sheet.cell(1, 8) as Double
        assertEquals(46000.0, serial, 0.0)
        // Serial 45658 is 2025-01-01; 46000 is 342 days later, which is 2025-12-09.
        assertEquals(LocalDate.of(2025, 12, 9), excelSerialToDate(serial, false))
    }

    @Test
    fun date1904_flagIsRead_andSerialUsesThe1904Epoch() {
        val wb = XlsxReader.read(
            book(listOf(Part("Dati", "sheet1.xml", """<row r="1"><c r="A1"><v>1</v></c></row>""")), date1904 = true),
        )
        assertTrue(wb.date1904)
        assertEquals(LocalDate.of(1904, 1, 2), excelSerialToDate(wb.sheets.single().cell(1, 1) as Double, wb.date1904))
    }

    @Test
    fun defaultDateSystem_is1900() {
        val wb = XlsxReader.read(book(listOf(Part("Dati", "sheet1.xml", ""))))
        assertFalse(wb.date1904)
    }

    @Test
    fun absoluteRelationshipTarget_isResolved() {
        val wb = XlsxReader.read(
            book(listOf(Part("Dati", "sheet1.xml", """<row r="1"><c r="A1"><v>5</v></c></row>""")), absoluteTargets = true),
        )
        assertEquals(5.0, wb.sheets.single().cell(1, 1))
    }

    @Test
    fun columnAA_isColumn27() {
        val sheet = one("""<row r="1"><c r="AA1"><v>7</v></c><c r="Z1"><v>6</v></c></row>""")
        assertEquals(7.0, sheet.cell(1, 27))
        assertEquals(6.0, sheet.cell(1, 26))
    }

    @Test
    fun cellsAndRowsWithoutReference_takeNextPosition() {
        val sheet = one(
            """<row><c><v>1</v></c><c t="e"><v>#N/A</v></c><c><v>3</v></c></row>""" +
                """<row><c><v>4</v></c></row>""" +
                """<row r="5"><c><v>9</v></c></row><row><c><v>8</v></c></row>""",
        )
        assertEquals(1.0, sheet.cell(1, 1))
        assertNull(sheet.cell(1, 2))
        assertEquals(3.0, sheet.cell(1, 3))
        assertEquals(4.0, sheet.cell(2, 1))
        assertEquals(9.0, sheet.cell(5, 1))
        assertEquals(8.0, sheet.cell(6, 1))
    }

    @Test
    fun sheets_areInWorkbookOrder_notFileOrder() {
        val wb = XlsxReader.read(
            book(
                listOf(
                    Part("Gennaio", "sheet2.xml", """<row r="1"><c r="A1"><v>1</v></c></row>"""),
                    Part("Febbraio", "sheet1.xml", """<row r="1"><c r="A1"><v>2</v></c></row>"""),
                ),
            ),
        )
        assertEquals(listOf("Gennaio", "Febbraio"), wb.sheets.map { it.name })
        assertEquals(1.0, wb.sheets[0].cell(1, 1))
        assertEquals(2.0, wb.sheets[1].cell(1, 1))
    }

    @Test
    fun hiddenSheet_isIncluded() {
        val wb = XlsxReader.read(
            book(
                listOf(
                    Part("Visibile", "sheet1.xml", """<row r="1"><c r="A1"><v>1</v></c></row>"""),
                    Part("Nascosto", "sheet2.xml", """<row r="1"><c r="A1"><v>2</v></c></row>""", hidden = true),
                ),
            ),
        )
        assertEquals(listOf("Visibile", "Nascosto"), wb.sheets.map { it.name })
        assertEquals(2.0, wb.sheets[1].cell(1, 1))
    }

    @Test
    fun nonZipInput_throwsIllegalArgumentException() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            XlsxReader.read(ByteArrayInputStream("not a zip file at all".toByteArray()))
        }
        assertTrue(e.message!!.contains("xlsx"))
    }

    @Test
    fun zipWithoutWorkbook_throwsIllegalArgumentException() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            XlsxReader.read(zipOf(mapOf("readme.txt" to "hello")))
        }
        assertTrue(e.message!!.contains("xl/workbook.xml"))
    }

    @Test
    fun prefixedElementNames_areRead() {
        val sst = """<x:si><x:t>Stipendio</x:t></x:si>"""
        val sheetWithPrefix = """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<x:worksheet xmlns:x="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<x:sheetData><x:row r="1"><x:c r="A1" t="s"><x:v>0</x:v></x:c>""" +
            """<x:c r="B1"><x:v>42</x:v></x:c></x:row></x:sheetData></x:worksheet>"""
        val files = mapOf(
            "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8"?>""" +
                """<x:workbook xmlns:x="http://schemas.openxmlformats.org/spreadsheetml/2006/main" $mainNs>""" +
                """<x:sheets><x:sheet name="Dati" sheetId="1" r:id="rId1"/></x:sheets></x:workbook>""",
            "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>""" +
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                """<Relationship Id="rId1" Type="worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/worksheets/sheet1.xml" to sheetWithPrefix,
            "xl/sharedStrings.xml" to """<?xml version="1.0" encoding="UTF-8"?>""" +
                """<x:sst xmlns:x="http://schemas.openxmlformats.org/spreadsheetml/2006/main">$sst</x:sst>""",
        )
        val sheet = XlsxReader.read(zipOf(files)).sheets.single()
        assertEquals("Stipendio", sheet.cell(1, 1))
        assertEquals(42.0, sheet.cell(1, 2))
    }
}
