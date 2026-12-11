package app.accounting.importer

object RulesCsv {
    private const val BOM = "﻿"
    private const val HEADER = "pattern;category"

    /** Parses `pattern;target` lines. Throws IllegalArgumentException naming the 1-based line on bad input. */
    fun parse(text: String): List<Rule> {
        val rules = mutableListOf<Rule>()
        text.removePrefix(BOM).lines().forEachIndexed { index, raw ->
            val line = raw.trim()
            if (index == 0 && line.equals(HEADER, ignoreCase = true)) return@forEachIndexed
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val parts = line.split(";")
            require(parts.size == 2) { "Line ${index + 1}: expected 'pattern;target'" }
            val pattern = parts[0].trim()
            val target = parts[1].trim()
            require(pattern.isNotEmpty() && target.isNotEmpty()) { "Line ${index + 1}: empty field" }
            rules += Rule(pattern, target)
        }
        return rules
    }

    /** Writes the rules as `pattern;target` lines. A rule the parser could not read back is skipped (it stays in the xlsx). */
    fun write(rules: List<Rule>): String = buildString {
        append(HEADER).append('\n')
        rules.filter { r ->
            r.pattern.none { it == ';' || it == '\r' || it == '\n' } &&
                r.target.none { it == ';' || it == '\r' || it == '\n' } &&
                !r.pattern.startsWith("#")
        }.forEach { append(it.pattern).append(';').append(it.target).append('\n') }
    }
}
