package app.accounting.backup

import java.io.OutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal xlsx writer (zip + string building, no dependency). Cells: String (inline text), Long, Int, Double; null is an
 * empty cell. Works on Android and on the JVM. Does not close [OutputStream]: the caller owns it.
 */
object XlsxWriter {
    private const val NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val XML_HEAD = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" + "\n"

    fun write(out: OutputStream, sheets: List<Pair<String, List<List<Any?>>>>) {
        val zip = ZipOutputStream(out)
        fun part(name: String, text: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        part("[Content_Types].xml", contentTypes(sheets.size))
        part("_rels/.rels", rootRels())
        part("xl/workbook.xml", workbook(sheets.map { it.first }))
        part("xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
        part("xl/styles.xml", styles())
        sheets.forEachIndexed { i, (_, rows) -> part("xl/worksheets/sheet${i + 1}.xml", sheet(rows)) }
        zip.finish()
    }

    private fun contentTypes(sheetCount: Int) = XML_HEAD +
        """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
        """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
        """<Default Extension="xml" ContentType="application/xml"/>""" +
        """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
        (1..sheetCount).joinToString("") {
            """<Override PartName="/xl/worksheets/sheet$it.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
        } +
        """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
        "</Types>"

    private fun rootRels() = XML_HEAD +
        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
        """<Relationship Id="rId1" Type="$REL_NS/officeDocument" Target="xl/workbook.xml"/>""" +
        "</Relationships>"

    private fun workbook(names: List<String>): String {
        val sheets = names.mapIndexed { i, name ->
            """<sheet name="${escape(name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>"""
        }.joinToString("")
        return XML_HEAD + """<workbook xmlns="$NS" xmlns:r="$REL_NS"><sheets>$sheets</sheets></workbook>"""
    }

    private fun workbookRels(sheetCount: Int): String {
        val sheets = (1..sheetCount).joinToString("") {
            """<Relationship Id="rId$it" Type="$REL_NS/worksheet" Target="worksheets/sheet$it.xml"/>"""
        }
        val styles = """<Relationship Id="rId${sheetCount + 1}" Type="$REL_NS/styles" Target="styles.xml"/>"""
        return XML_HEAD +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$sheets$styles</Relationships>"""
    }

    private fun styles() = XML_HEAD +
        """<styleSheet xmlns="$NS">""" +
        """<fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>""" +
        """<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>""" +
        """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
        """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
        """<cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs>""" +
        """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
        "</styleSheet>"

    private fun sheet(rows: List<List<Any?>>): String {
        val sb = StringBuilder(XML_HEAD).append("""<worksheet xmlns="$NS"><sheetData>""")
        rows.forEachIndexed { r, cells ->
            val rowNumber = r + 1
            sb.append("""<row r="$rowNumber">""")
            cells.forEachIndexed { c, value ->
                val ref = columnLetters(c + 1) + rowNumber
                when (value) {
                    null -> Unit
                    is String -> sb.append(
                        """<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${escape(value)}</t></is></c>""",
                    )
                    is Long, is Int -> sb.append("""<c r="$ref"><v>$value</v></c>""")
                    is Double -> {
                        require(value.isFinite()) { "Cannot write a non-finite number at $ref" }
                        sb.append("""<c r="$ref"><v>${BigDecimal(value.toString()).toPlainString()}</v></c>""")
                    }
                    else -> throw IllegalArgumentException("Unsupported cell type at $ref: ${value::class.simpleName}")
                }
            }
            sb.append("</row>")
        }
        return sb.append("</sheetData></worksheet>").toString()
    }

    /** 1 is "A", 27 is "AA". */
    private fun columnLetters(col: Int): String {
        var n = col
        val sb = StringBuilder()
        while (n > 0) {
            sb.insert(0, 'A' + (n - 1) % 26)
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    /** Escapes the XML specials and drops code points that XML 1.0 does not allow. */
    private fun escape(text: String): String {
        val sb = StringBuilder(text.length)
        text.codePoints().forEach { cp ->
            when {
                cp == '&'.code -> sb.append("&amp;")
                cp == '<'.code -> sb.append("&lt;")
                cp == '>'.code -> sb.append("&gt;")
                cp == '"'.code -> sb.append("&quot;")
                cp == '\''.code -> sb.append("&apos;")
                // Readers turn a raw carriage return into a line feed; the character reference keeps it.
                cp == 0xD -> sb.append("&#13;")
                cp == 0x9 || cp == 0xA || cp in 0x20..0xD7FF || cp in 0xE000..0xFFFD || cp in 0x10000..0x10FFFF ->
                    sb.appendCodePoint(cp)
            }
        }
        return sb.toString()
    }
}
