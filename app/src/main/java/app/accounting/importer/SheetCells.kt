package app.accounting.importer

import java.text.Normalizer
import java.util.Locale

/** Cell text trimmed; empty for null. */
internal fun normalizeCellText(value: Any?): String = value?.toString()?.trim().orEmpty()

/** Cell text trimmed, accent-normalized (NFC) and lowercased: the form used to match header texts. */
internal fun normalizeText(value: Any?): String =
    Normalizer.normalize(normalizeCellText(value), Normalizer.Form.NFC).lowercase(Locale.ROOT)

/** True for a missing cell or a text cell with only spaces. */
internal fun isBlank(value: Any?): Boolean = value == null || (value is String && value.isBlank())

/** Column number (1-based) to its letters: 1 is "A", 27 is "AA". */
internal fun columnLetters(col: Int): String {
    var n = col
    val sb = StringBuilder()
    while (n > 0) {
        sb.insert(0, 'A' + (n - 1) % 26)
        n = (n - 1) / 26
    }
    return sb.toString()
}

/** First row after [after] whose cells contain all [required] header texts (accent-normalized, case-insensitive). */
internal fun findHeaderRow(sheet: Sheet, required: List<String>, after: Int): Int? =
    sheet.rows.keys.sorted().firstOrNull { row ->
        row > after && columnsOf(sheet, row).keys.containsAll(required)
    }

/** Normalized header text to column; the leftmost column wins when a text repeats (side blocks sit to the right). */
internal fun columnsOf(sheet: Sheet, row: Int): Map<String, Int> {
    val cols = mutableMapOf<String, Int>()
    for (col in sheet.rows[row].orEmpty().keys.sorted()) {
        val text = normalizeText(sheet.cell(row, col))
        if (text.isNotEmpty()) cols.putIfAbsent(text, col)
    }
    return cols
}
