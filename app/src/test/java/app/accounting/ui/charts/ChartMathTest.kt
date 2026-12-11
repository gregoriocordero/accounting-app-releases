package app.accounting.ui.charts

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartMathTest {

    private val colors = listOf(Color.Red, Color.Green, Color.Blue, Color.Yellow, Color.Cyan)
    private val other = Color.Gray

    private fun labels(slices: List<DonutSlice>) = slices.map { it.label }
    private fun values(slices: List<DonutSlice>) = slices.map { it.valueCents }

    @Test
    fun donutSlicesDropsNonPositiveValues() {
        val result = donutSlices(
            listOf("a" to 0L, "b" to -5L, "c" to 10L),
            otherLabel = "Other",
            colors = colors,
            otherColor = other,
        )
        assertEquals(listOf("c"), labels(result))
        assertEquals(listOf(10L), values(result))
        assertEquals(colors[0], result[0].color)
    }

    @Test
    fun donutSlicesSortsDescendingWithColorsByRank() {
        val result = donutSlices(
            listOf("x" to 1L, "y" to 30L, "z" to 20L),
            otherLabel = "Other",
            colors = colors,
            otherColor = other,
        )
        assertEquals(listOf("y", "z", "x"), labels(result))
        assertEquals(listOf(colors[0], colors[1], colors[2]), result.map { it.color })
    }

    @Test
    fun donutSlicesFoldsRestIntoOther() {
        val result = donutSlices(
            listOf("a" to 50L, "b" to 40L, "c" to 30L, "d" to 20L, "e" to 10L),
            otherLabel = "Other",
            maxSlices = 3,
            colors = colors,
            otherColor = other,
        )
        assertEquals(listOf("a", "b", "Other"), labels(result))
        assertEquals(listOf(50L, 40L, 60L), values(result))
        assertEquals(other, result[2].color)
    }

    @Test
    fun donutSlicesHasNoOtherWhenNothingToFold() {
        val result = donutSlices(
            listOf("a" to 5L, "b" to 3L),
            otherLabel = "Other",
            maxSlices = 6,
            colors = colors,
            otherColor = other,
        )
        assertEquals(listOf("a", "b"), labels(result))
    }

    @Test
    fun donutSlicesEmptyInputGivesNoSlices() {
        assertEquals(emptyList<DonutSlice>(), donutSlices(emptyList(), "Other", colors = colors, otherColor = other))
    }

    @Test
    fun niceMaxRoundsUpToNiceSteps() {
        assertEquals(0L, niceMax(0))
        assertEquals(0L, niceMax(-3))
        assertEquals(10L, niceMax(1))
        assertEquals(10L, niceMax(7))
        assertEquals(10L, niceMax(10))
        assertEquals(12L, niceMax(11))
        assertEquals(12L, niceMax(12))
        assertEquals(15L, niceMax(13))
        assertEquals(80L, niceMax(79))
        assertEquals(100L, niceMax(99))
        assertEquals(120L, niceMax(101))
        assertEquals(1500L, niceMax(1234))
        assertEquals(50000L, niceMax(50000))
        assertEquals(60000L, niceMax(50001))
    }

    @Test
    fun axisRangeIncludesZeroAndNegativeMinimum() {
        assertEquals(0L to 1500L, axisRange(listOf(120L, 1234L, 0L)))
        assertEquals(-500L to 120L, axisRange(listOf(-420L, 101L)))
        assertEquals(0L to 100L, axisRange(listOf(0L, 0L)))
    }
}
