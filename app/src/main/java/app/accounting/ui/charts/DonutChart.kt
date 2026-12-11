package app.accounting.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.accounting.ui.appColors
import app.accounting.ui.formatCents
import app.accounting.ui.components.commonLabelSize
import app.accounting.ui.components.dimCents
import kotlin.math.PI
import kotlin.math.min

data class DonutSlice(val label: String, val valueCents: Long, val color: Color)

private val RING_WIDTH = 12.dp
private val SLICE_GAP = 3.dp
private val DONUT_SIZE = 232.dp

/**
 * Thin ring of slices, 232 dp square, clockwise from 12 o'clock, in the order given (use [donutSlices]).
 * The total sits in the hole, shrunk to fit it. Slice identity is in the legend the screen draws;
 * the semantics description lists label and amount.
 */
@Composable
fun DonutChart(
    slices: List<DonutSlice>,
    centerTop: String,
    centerValue: String,
    modifier: Modifier = Modifier,
) {
    val colors = appColors()
    val drawn = slices.filter { it.valueCents > 0 }
    val description = buildString {
        append(centerTop).append(' ').append(centerValue)
        drawn.forEach { append(". ").append(it.label).append(' ').append(formatCents(it.valueCents)) }
    }
    BoxWithConstraints(
        modifier
            .size(DONUT_SIZE)
            .semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = RING_WIDTH.toPx()
            val radius = (min(size.width, size.height) - stroke) / 2f
            val topLeft = Offset(size.width / 2f - radius, size.height / 2f - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            val ringStyle = Stroke(width = stroke)
            val total = drawn.sumOf { it.valueCents }.toDouble()
            if (total == 0.0) {
                drawArc(colors.separator, -90f, 360f, false, topLeft, arcSize, style = ringStyle)
                return@Canvas
            }
            // The gap is an arc length of SLICE_GAP at the ring's centre line; with one slice there is none.
            val gapDeg = if (drawn.size > 1) (SLICE_GAP.toPx() / radius * 180.0 / PI).toFloat() else 0f
            var start = -90f
            drawn.forEach { slice ->
                val sweep = (360.0 * slice.valueCents / total).toFloat()
                val drawnSweep = sweep - gapDeg
                if (drawnSweep > 0f) {
                    drawArc(slice.color, start + gapDeg / 2f, drawnSweep, false, topLeft, arcSize, style = ringStyle)
                }
                start += sweep
            }
        }
        // Inside the ring, with a margin on both sides of the hole.
        val valueStyle = MaterialTheme.typography.displaySmall.copy(fontSize = 32.sp, lineHeight = 36.sp, fontFeatureSettings = "tnum")
        val valueSize = commonLabelSize(listOf(centerValue), valueStyle, maxWidth - 48.dp)
        Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                centerTop,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal),
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Text(
                dimCents(centerValue, colors.textSecondary),
                style = valueStyle.copy(fontSize = valueSize),
                color = colors.textPrimary,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Pure: drops non-positive values, sorts descending, keeps the top (maxSlices - 1) and folds the rest
 * into one [otherLabel] slice (only when there is a rest). Slice i takes colors[i]; "other" takes [otherColor].
 */
fun donutSlices(
    items: List<Pair<String, Long>>,
    otherLabel: String,
    maxSlices: Int = 6,
    colors: List<Color>,
    otherColor: Color,
): List<DonutSlice> {
    require(maxSlices >= 2) { "maxSlices must be at least 2" }
    val sorted = items.filter { it.second > 0 }.sortedByDescending { it.second }
    val keep = maxSlices - 1
    val named = sorted.take(keep)
    val rest = sorted.drop(keep)
    require(colors.size >= named.size) { "need at least ${named.size} colors, got ${colors.size}" }
    val result = named.mapIndexed { i, (label, value) -> DonutSlice(label, value, colors[i]) }
    return if (rest.isEmpty()) result else result + DonutSlice(otherLabel, rest.sumOf { it.second }, otherColor)
}
