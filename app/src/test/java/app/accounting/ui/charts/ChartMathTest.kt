package app.accounting.ui.charts

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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

    @Test
    fun interpolateSlicesShrinksAGoneCategoryToZero() {
        val from = listOf(DonutSlice("Food", 6_000, Color.Red), DonutSlice("Gone", 4_000, Color.Blue))
        val to = listOf(DonutSlice("Food", 2_000, Color.Red))
        assertEquals(listOf(6_000L, 4_000L), values(interpolateSlices(from, to, 0f)))
        assertEquals(listOf(4_000L, 2_000L), values(interpolateSlices(from, to, 0.5f)))
        assertEquals(listOf(2_000L, 0L), values(interpolateSlices(from, to, 1f)))
    }

    @Test
    fun interpolateSlicesGrowsANewCategoryFromZero() {
        val from = listOf(DonutSlice("Food", 6_000, Color.Red))
        val to = listOf(DonutSlice("Food", 2_000, Color.Red), DonutSlice("New", 8_000, Color.Green))
        assertEquals(listOf(6_000L, 0L), values(interpolateSlices(from, to, 0f)))
        assertEquals(listOf(4_000L, 4_000L), values(interpolateSlices(from, to, 0.5f)))
        assertEquals(listOf(2_000L, 8_000L), values(interpolateSlices(from, to, 1f)))
    }

    @Test
    fun interpolateSlicesKeepsSlotColoursAndMorphsThem() {
        val from = listOf(DonutSlice("Food", 6_000, Color.Red))
        val to = listOf(DonutSlice("Food", 2_000, Color.Blue), DonutSlice("New", 8_000, Color.Green))
        assertEquals(Color.Red.toArgb(), interpolateSlices(from, to, 0f)[0].color.toArgb())
        assertEquals(Color.Blue.toArgb(), interpolateSlices(from, to, 1f)[0].color.toArgb())
        // The new slot has no colour on the old side: it takes its own colour at every step.
        assertEquals(Color.Green.toArgb(), interpolateSlices(from, to, 0.5f)[1].color.toArgb())
    }
}
