package app.accounting.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GainColorTest {

    private val neutral = Color(0xFF123456)

    @Test
    fun positiveIsGainNegativeIsLossZeroIsNeutralInBothThemes() {
        for (t in listOf(LightTokens, DarkTokens)) {
            assertEquals(t.gain, t.gainColor(12.5, neutral))
            assertEquals(t.loss, t.gainColor(-0.1, neutral))
            assertEquals(neutral, t.gainColor(0.0, neutral))
        }
    }

    @Test
    fun gainAndLossDifferFromTextInBothThemes() {
        for (t in listOf(LightTokens, DarkTokens)) {
            assertNotEquals(t.textPrimary, t.gain)
            assertNotEquals(t.textPrimary, t.loss)
        }
    }

    @Test
    fun joinedPartsColourOnlyTheirOwnRanges() {
        val text = joinColoredParts(
            listOf(
                "3 shares" to null,
                "+€35.00" to Color(0xFF006C10),
                "+35.0%" to Color(0xFF006C10),
            ),
        )
        assertEquals("3 shares · +€35.00 · +35.0%", text.text)
        // The amount is chars 11 to 18 and the percent 21 to 27; "3 shares" stays unstyled.
        assertEquals(listOf(11 to 18, 21 to 27), text.spanStyles.map { it.start to it.end })
        assertEquals(listOf(SpanStyle(color = Color(0xFF006C10)), SpanStyle(color = Color(0xFF006C10))), text.spanStyles.map { it.item })
    }
}
