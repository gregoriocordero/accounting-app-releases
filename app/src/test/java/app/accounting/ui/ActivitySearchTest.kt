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
}
