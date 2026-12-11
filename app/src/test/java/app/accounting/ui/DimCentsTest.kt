package app.accounting.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import app.accounting.ui.components.dimCents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Decimals of an amount are dimmed; the plain text is unchanged. Synthetic amounts only. */
class DimCentsTest {
    private val dim = Color(0xFF888888)

    /** The single dimmed range, as (start, end) of the decimals; null when nothing is dimmed. */
    private fun dimmedRange(annotated: AnnotatedString): Pair<Int, Int>? {
        assertTrue(annotated.spanStyles.size <= 1)
        val span = annotated.spanStyles.firstOrNull() ?: return null
        assertEquals(dim, span.item.color)
        return span.start to span.end
    }

    @Test
    fun englishDecimalsAreDimmedToTheEnd() {
        val annotated = dimCents("€45,349.00", dim)
        assertEquals("€45,349.00", annotated.text)
        assertEquals(7 to 10, dimmedRange(annotated))
    }

    @Test
    fun italianDecimalsAreDimmedToTheEnd() {
        val annotated = dimCents("45.349,00 €", dim)
        assertEquals("45.349,00 €", annotated.text)
        assertEquals(6 to 11, dimmedRange(annotated))
    }

    @Test
    fun negativeAmountKeepsItsSignAndDimsOnlyTheDecimals() {
        val annotated = dimCents("-€12.50", dim)
        assertEquals("-€12.50", annotated.text)
        assertEquals(4 to 7, dimmedRange(annotated))
    }

    @Test
    fun textWithoutDecimalsIsUnchanged() {
        assertEquals(null, dimmedRange(dimCents("€45,349", dim)))
        assertEquals(null, dimmedRange(dimCents("45.349 €", dim)))
        assertEquals(null, dimmedRange(dimCents("€1,234.5", dim)))
        assertEquals("€45,349", dimCents("€45,349", dim).text)
    }
}
