package app.accounting.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Activity search matching (plain JVM): text fields, accents, amounts and the blank query. */
class ActivitySearchTest {
    private val lunch = SearchFields(
        description = "Lunch at Caffè Roma",
        category = "Groceries",
        where = "Cash",
        peer = null,
        amountCents = -1_250,
    )

    @Test
    fun descriptionMatchesIgnoringCase() {
        assertTrue(matchesSearch("LUNCH", lunch))
        assertTrue(matchesSearch("  roma ", lunch))
        assertFalse(matchesSearch("dinner", lunch))
    }

    @Test
    fun categoryAccountAndPeerAreMatched() {
        assertTrue(matchesSearch("groc", lunch))
        assertTrue(matchesSearch("cash", lunch))
        val transfer = SearchFields(description = "", category = null, where = "Bank", peer = "Savings", amountCents = 500)
        assertTrue(matchesSearch("sav", transfer))
        assertFalse(matchesSearch("sav", lunch))
    }

    @Test
    fun accentsAreIgnoredOnBothSides() {
        assertTrue(matchesSearch("caffe", lunch))
        assertTrue(matchesSearch("CAFFÈ", lunch))
        assertTrue(matchesSearch("Perche", SearchFields("Perché", null, null, null, 100)))
    }

    @Test
    fun amountMatchesTheAbsoluteValue() {
        assertTrue(matchesSearch("12,50", lunch))
        assertTrue(matchesSearch("12.50", lunch))
        assertTrue(matchesSearch("€ 12,5", lunch))
        assertFalse(matchesSearch("12,51", lunch))
        assertTrue(matchesSearch("12,50", SearchFields("Refund", null, null, null, 1_250)))
    }

    @Test
    fun blankQueryMatchesEveryRow() {
        assertTrue(matchesSearch("", lunch))
        assertTrue(matchesSearch("   ", lunch))
    }

    @Test
    fun foldRemovesCombiningMarks() {
        assertEquals("perche", foldForSearch("Perché"))
        assertEquals("abc", foldForSearch("ABC"))
    }

    @Test
    fun severalWordsMatchInAnyOrderAcrossTheFields() {
        assertTrue(matchesSearch("roma lunch", lunch))
        assertTrue(matchesSearch("cash lunch", lunch))
        assertTrue(matchesSearch("groc caffe", lunch))
        assertFalse(matchesSearch("lunch dinner", lunch))
        assertFalse(matchesSearch("cash roma dinner", lunch))
    }

    @Test
    fun starStandsForAnyTextIncludingNone() {
        assertTrue(matchesSearch("lu*ch", lunch))
        assertTrue(matchesSearch("c*a r*a", lunch))
        assertTrue(matchesSearch("*", lunch))
        assertTrue(matchesSearch("*", SearchFields("", null, null, null, 100)))
        assertFalse(matchesSearch("lu*xyz", lunch))
    }

    @Test
    fun questionMarkStandsForExactlyOneCharacter() {
        assertTrue(matchesSearch("lun?h", lunch))
        assertFalse(matchesSearch("lun??h", lunch))
        assertFalse(matchesSearch("lun?", SearchFields("lun", null, null, null, 100)))
    }

    @Test
    fun specialCharactersAreLiteralAndNeverThrow() {
        val pizza = SearchFields("Pizza (large) [x2].", null, null, null, 100)
        assertTrue(matchesSearch("(", pizza))
        assertTrue(matchesSearch("[x2]", pizza))
        assertTrue(matchesSearch(".", pizza))
        assertFalse(matchesSearch("pizz.", pizza))
        assertFalse(matchesSearch("(small", pizza))
        assertFalse(matchesSearch("+", pizza))
        assertFalse(matchesSearch("[(\\+{^$|", pizza))
        assertFalse(matchesSearch("\\", pizza))
    }

    @Test
    fun wildcardsAndSpecialCharactersWorkWithAccents() {
        assertTrue(matchesSearch("CAFFÈ ROMA", lunch))
        assertTrue(matchesSearch("caf?è", lunch))
        assertTrue(matchesSearch("caf*roma", lunch))
    }

    @Test
    fun amountCanBeOneWordAmongTheTexts() {
        val bar = SearchFields("Bar coffee", null, null, null, -350)
        assertTrue(matchesSearch("bar 3.50", bar))
        assertTrue(matchesSearch("3,50 coffee", bar))
        assertFalse(matchesSearch("bar 3.51", bar))
        assertTrue(matchesSearch("roma 12,50", lunch))
        assertFalse(matchesSearch("roma 12,51", lunch))
        assertTrue(matchesSearch("bar 3.50", SearchFields("Bar", null, null, null, -100, nativeCents = -350)))
    }

    @Test
    fun blankAndSpaceOnlyQueriesMatchEverything() {
        assertTrue(matchesSearch(" ", lunch))
        assertTrue(SearchPattern("").matches(listOf(null)))
    }

    @Test
    fun patternMatchesTheTextsOfAPickerLabel() {
        val pattern = SearchPattern("gro*hold")
        assertTrue(pattern.matches(listOf("Groceries and household")))
        assertFalse(pattern.matches(listOf("Health and pharmacy")))
        assertFalse(SearchPattern("pharm").matches(listOf(null)))
    }

    @Test(timeout = 30_000)
    fun manyStarsEndQuickly() {
        val text = "Monthly groceries at the market near the old station."
        for (query in listOf("********q", "*?*?*?*?*?*?*?q")) {
            val pattern = SearchPattern(query)
            repeat(5_000) { assertFalse(pattern.matches(listOf(text, "Groceries", "Bank"))) }
        }
    }

    @Test
    fun piecesMustComeInOrder() {
        assertTrue(SearchPattern("a*b").matches(listOf("ab")))
        assertFalse(SearchPattern("b*a").matches(listOf("ab")))
    }

    @Test
    fun piecesMayNotOverlap() {
        assertTrue(SearchPattern("aa*aa").matches(listOf("aaaa")))
        assertFalse(SearchPattern("aa*aa").matches(listOf("aaa")))
    }

    @Test
    fun questionMarkNeedsACharacter() {
        assertTrue(SearchPattern("shop?").matches(listOf("shops")))
        assertTrue(SearchPattern("a?b").matches(listOf("a\uD83D\uDE00b")))
        assertFalse(SearchPattern("shop?").matches(listOf("shop")))
    }
}
