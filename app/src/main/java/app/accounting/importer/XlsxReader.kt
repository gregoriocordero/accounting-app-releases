package app.accounting.importer

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.SAXException
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

/** Pure-Kotlin xlsx reader: zip + DOM only, so it runs on Android and on the JVM. Reads cached values only. */
object XlsxReader {

    fun read(input: InputStream): Workbook = try {
        parseWorkbook(input)
    } catch (e: IOException) {
        throw IllegalArgumentException("Not a readable xlsx file: ${e.message}", e)
    } catch (e: SAXException) {
        throw IllegalArgumentException("Malformed xlsx XML: ${e.message}", e)
    }

    private fun parseWorkbook(input: InputStream): Workbook {
        val parts = unzip(input)
        val builder = newBuilder()
        val wbRoot = parse(builder, parts, "xl/workbook.xml").documentElement
        val date1904 = wbRoot.children("workbookPr").firstOrNull()
            ?.getAttribute("date1904")?.let { it == "1" || it == "true" } ?: false

        val relsRoot = parse(builder, parts, "xl/_rels/workbook.xml.rels").documentElement
        val targets = relsRoot.children("Relationship").associate { it.getAttribute("Id") to it.getAttribute("Target") }

        val sharedStrings = parts["xl/sharedStrings.xml"]?.let { bytes ->
            parseDoc(builder, bytes, "xl/sharedStrings.xml").documentElement.children("si").map { richText(it) }
        } ?: emptyList()

        val sheets = wbRoot.children("sheets").flatMap { it.children("sheet") }.map { el ->
            val name = el.getAttribute("name")
            val rId = attrByLocalName(el, "id")
                ?: throw IllegalArgumentException("Sheet '$name' has no relationship id")
            val target = targets[rId]
                ?: throw IllegalArgumentException("Sheet '$name': relationship $rId not found in workbook.xml.rels")
            val path = resolveTarget(target)
            val bytes = parts[path] ?: throw IllegalArgumentException("Sheet '$name': $path not found in the file")
            val root = parseDoc(builder, bytes, path).documentElement
            val (rows, formulas) = parseRows(name, root, sharedStrings)
            Sheet(name, rows, formulas)
        }
        return Workbook(sheets, date1904)
    }

    /** Reads every zip entry into memory; the caller's stream is left open. */
    private fun unzip(input: InputStream): Map<String, ByteArray> {
        val parts = LinkedHashMap<String, ByteArray>()
        val zip = ZipInputStream(input)
        while (true) {
            val entry = zip.nextEntry ?: break
            if (!entry.isDirectory) parts[entry.name] = zip.readBytes()
        }
        if (parts.isEmpty()) throw IllegalArgumentException("Not an xlsx file: no zip entries found")
        if (!parts.containsKey("xl/workbook.xml")) {
            throw IllegalArgumentException("Not an xlsx file: xl/workbook.xml is missing")
        }
        return parts
    }

    private fun newBuilder(): DocumentBuilder {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        } catch (e: Exception) {
            // Parser does not support the feature; entity expansion is still disabled below.
        }
        factory.isExpandEntityReferences = false
        return factory.newDocumentBuilder()
    }

    private fun parse(builder: DocumentBuilder, parts: Map<String, ByteArray>, path: String): Document =
        parseDoc(builder, parts[path] ?: throw IllegalArgumentException("Not an xlsx file: $path is missing"), path)

    private fun parseDoc(builder: DocumentBuilder, bytes: ByteArray, path: String): Document {
        try {
            return builder.parse(ByteArrayInputStream(bytes))
        } catch (e: SAXException) {
            throw IllegalArgumentException("Malformed xlsx XML in $path: ${e.message}", e)
        }
    }

    /** Relationship targets are relative to xl/ or absolute from the package root. */
    private fun resolveTarget(target: String): String {
        if (target.startsWith("/")) return target.substring(1)
        val out = ArrayList<String>()
        for (segment in ("xl/$target").split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (out.isNotEmpty()) out.removeAt(out.size - 1)
                else -> out.add(segment)
            }
        }
        return out.joinToString("/")
    }

    private fun parseRows(
        sheetName: String,
        root: Element,
        sst: List<String>,
    ): Pair<Map<Int, Map<Int, Any>>, Map<Int, Map<Int, String>>> {
        val rows = sortedMapOf<Int, MutableMap<Int, Any>>()
        val formulas = sortedMapOf<Int, MutableMap<Int, String>>()
        var prevRow = 0
        for (row in root.children("sheetData").flatMap { it.children("row") }) {
            val rAttr = row.getAttribute("r")
            val rowNum = if (rAttr.isEmpty()) prevRow + 1
            else rAttr.toIntOrNull() ?: throw IllegalArgumentException("Sheet '$sheetName': invalid row '$rAttr'")
            prevRow = rowNum
            var prevCol = 0
            for (c in row.children("c")) {
                val ref = c.getAttribute("r")
                val (r, col) = if (ref.isEmpty()) rowNum to prevCol + 1 else parseRef(sheetName, ref)
                prevCol = col
                // shortcut: shared-formula followers are not translated; implement if a linked cell is ever a follower
                c.children("f").firstOrNull()?.textContent?.takeIf { it.isNotEmpty() }?.let {
                    formulas.getOrPut(r) { mutableMapOf() }[col] = it
                }
                val value = cellValue(sheetName, c, ref, sst) ?: continue
                rows.getOrPut(r) { mutableMapOf() }[col] = value
            }
        }
        return rows to formulas
    }

    /** Returns null for empty, error and unsupported cells. */
    private fun cellValue(sheetName: String, c: Element, ref: String, sst: List<String>): Any? {
        val type = c.getAttribute("t")
        if (type == "e") return null
        if (type == "inlineStr") return c.children("is").firstOrNull()?.let { richText(it) }?.takeIf { it.isNotEmpty() }
        // Formula cells carry their cached result in <v>; without it there is nothing to read.
        val raw = c.children("v").firstOrNull()?.textContent ?: return null
        if (raw.isEmpty()) return null
        val where = "Sheet '$sheetName' cell $ref"
        return when (type) {
            "s" -> {
                val index = raw.trim().toIntOrNull()?.takeIf { it in sst.indices }
                    ?: throw IllegalArgumentException("$where: shared string index '$raw' out of range")
                sst[index].takeIf { it.isNotEmpty() }
            }
            "str" -> raw
            "b" -> when (raw.trim()) {
                "1", "true" -> true
                "0", "false" -> false
                else -> throw IllegalArgumentException("$where: invalid boolean '$raw'")
            }
            "n", "" -> raw.trim().toDoubleOrNull() ?: throw IllegalArgumentException("$where: invalid number '$raw'")
            else -> null // unsupported type (e.g. ISO date "d"): skipped
        }
    }

    /** Concatenates <t> text of an <si> or <is>, including rich-text runs but not phonetic <rPh> runs. */
    private fun richText(si: Element): String {
        val sb = StringBuilder()
        for (child in si.elements()) {
            when (child.local) {
                "t" -> sb.append(child.textContent)
                "r" -> child.children("t").forEach { sb.append(it.textContent) }
            }
        }
        return sb.toString()
    }

    /** "AA5" -> (row 5, column 27). */
    private fun parseRef(sheetName: String, ref: String): Pair<Int, Int> {
        val m = Regex("([A-Za-z]+)(\\d+)").matchEntire(ref)
            ?: throw IllegalArgumentException("Sheet '$sheetName': invalid cell reference '$ref'")
        val col = m.groupValues[1].uppercase().fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) }
        return m.groupValues[2].toInt() to col
    }

    private fun attrByLocalName(el: Element, local: String): String? {
        val attrs = el.attributes
        for (i in 0 until attrs.length) {
            val node = attrs.item(i)
            if (node.localName == local) return node.nodeValue
        }
        return null
    }

    private val Node.local: String get() = localName ?: nodeName.substringAfter(':')

    private fun Element.elements(): List<Element> {
        val out = ArrayList<Element>()
        var n = firstChild
        while (n != null) {
            if (n is Element) out.add(n)
            n = n.nextSibling
        }
        return out
    }

    private fun Element.children(name: String): List<Element> = elements().filter { it.local == name }
}
