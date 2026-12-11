package app.accounting.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RulesCsvTest {

    @Test
    fun `strips BOM and ignores header line case-insensitively`() {
        val rules = RulesCsv.parse("﻿Pattern;Category\nalfa;CAT_A\n")
        assertEquals(listOf(Rule("alfa", "CAT_A")), rules)
    }

    @Test
    fun `ignores comments and blank lines and trims both fields`() {
        val text = "# a comment\n\n   \n  beta  ;  CAT_B \n# another\ngamma;CAT_C"
        assertEquals(listOf(Rule("beta", "CAT_B"), Rule("gamma", "CAT_C")), RulesCsv.parse(text))
    }

    @Test
    fun `accepts CRLF line endings`() {
        assertEquals(listOf(Rule("delta", "CAT_D")), RulesCsv.parse("delta;CAT_D\r\n"))
    }

    @Test
    fun `line without separator reports its 1-based line number`() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            RulesCsv.parse("# header comment\nalfa;CAT_A\nno separator here\n")
        }
        assertEquals(true, e.message!!.contains("Line 3"))
    }

    @Test
    fun `extra separator reports its line number`() {
        val e = assertThrows(IllegalArgumentException::class.java) { RulesCsv.parse("alfa;CAT_A;extra") }
        assertEquals(true, e.message!!.contains("Line 1"))
    }

    @Test
    fun `empty field reports its line number`() {
        val e = assertThrows(IllegalArgumentException::class.java) { RulesCsv.parse("alfa;CAT_A\n  ;CAT_B") }
        assertEquals(true, e.message!!.contains("Line 2"))
    }

    @Test
    fun `write then parse gives the same rules`() {
        val rules = listOf(Rule("alfa", "CAT_A"), Rule("beta gamma", "Synthetic TRANSFER"))
        assertEquals(rules, RulesCsv.parse(RulesCsv.write(rules)))
    }

    @Test
    fun `write skips a rule with a semicolon and a rule the parser would read as a comment`() {
        val text = RulesCsv.write(listOf(Rule("a;b", "CAT_A"), Rule("#note", "CAT_B"), Rule("ok", "CAT_C")))
        assertEquals("pattern;category\nok;CAT_C\n", text)
    }
}
