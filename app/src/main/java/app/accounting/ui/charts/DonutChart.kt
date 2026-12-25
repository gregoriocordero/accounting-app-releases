package app.accounting.ui.charts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.accounting.ui.appColors
import app.accounting.ui.formatCents
import app.accounting.ui.mainCurrencyCode
import app.accounting.ui.components.commonLabelSize
import app.accounting.ui.components.dimCents
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToLong

data class DonutSlice(val label: String, val valueCents: Long, val color: Color)

private val RING_WIDTH = 12.dp
private val SLICE_GAP = 3.dp
private val DONUT_SIZE = 232.dp
internal const val MORPH_MILLIS = 450

/** What the ring draws at one moment: its slices and the centre total in cents. */
internal data class DonutFrame(val slices: List<DonutSlice>, val cents: Long)

/**
 * Thin ring of slices, 232 dp square, clockwise from 12 o'clock, in the order given (use [donutSlices]).
 * The total sits in the hole, shrunk to fit it. Slice identity is in the legend the screen draws;
 * the semantics description lists label and amount.
 *
 * When [slices] or [centerCents] change, the ring morphs over about 450 ms: each slot (rank) keeps its
 * colour and its arc grows or shrinks; a new slot grows from 0, a gone one shrinks to 0. With [centerCents]
 * set, the centre counts from the old total to the new one (shown as [formatCents]). The semantics
 * description always holds the final values. [currency] is the one every figure is written in (the main currency by default).
 */
@Composable
fun DonutChart(
    slices: List<DonutSlice>,
    centerTop: String,
    centerValue: String,
    modifier: Modifier = Modifier,
    centerCents: Long? = null,
    currency: String = mainCurrencyCode,
) {
    val colors = appColors()
    val drawn = slices.filter { it.valueCents > 0 }
    val description = buildString {
        append(centerTop).append(' ').append(centerValue)
        drawn.forEach { append(". ").append(it.label).append(' ').append(formatCents(it.valueCents, currency = currency)) }
    }
    val target = remember(slices, centerCents) { DonutFrame(slices, centerCents ?: 0L) }
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        // Restart from what is drawn now, so a morph cut short by a new period goes on from there.
        from = donutFrameBetween(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(MORPH_MILLIS, easing = FastOutSlowInEasing))
    }
    val frame = donutFrameBetween(from, to, progress.value)
    // The ring's fill: 1 while the ring holds slices, 0 when empty; it fades between the two sides.
    val fill = lerpFloat(if (from.slices.hasValue()) 1f else 0f, if (to.slices.hasValue()) 1f else 0f, progress.value)
    val centerShown = if (centerCents != null) formatCents(frame.cents, currency = currency) else centerValue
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
            val shown = frame.slices.filter { it.valueCents > 0 }
            val total = shown.sumOf { it.valueCents }.toDouble()
            if (fill < 1f) {
                drawArc(colors.separator, -90f, 360f, false, topLeft, arcSize, alpha = 1f - fill, style = ringStyle)
            }
            if (total == 0.0 || fill <= 0f) return@Canvas
            // The gap is an arc length of SLICE_GAP at the ring's centre line; with one slice there is none.
            val gapDeg = if (shown.size > 1) (SLICE_GAP.toPx() / radius * 180.0 / PI).toFloat() else 0f
            var start = -90f
            shown.forEach { slice ->
                val sweep = (360.0 * slice.valueCents / total).toFloat() * fill
                val drawnSweep = sweep - gapDeg
                if (drawnSweep > 0f) {
                    drawArc(slice.color, start + gapDeg / 2f, drawnSweep, false, topLeft, arcSize, style = ringStyle)
                }
                start += sweep
            }
        }
        // Inside the ring, with a margin on both sides of the hole.
        val valueStyle = MaterialTheme.typography.displaySmall.copy(fontSize = 32.sp, lineHeight = 36.sp, fontFeatureSettings = "tnum")
        val valueSize = commonLabelSize(listOf(centerShown), valueStyle, maxWidth - 48.dp)
        Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                centerTop,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal),
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Text(
                dimCents(centerShown, colors.textSecondary),
                style = valueStyle.copy(fontSize = valueSize),
                color = colors.textPrimary,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun List<DonutSlice>.hasValue(): Boolean = any { it.valueCents > 0 }

private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** The frame [t] of the way from [from] to [to] (0 = from, 1 = to). */
internal fun donutFrameBetween(from: DonutFrame, to: DonutFrame, t: Float): DonutFrame = DonutFrame(
    slices = interpolateSlices(from.slices, to.slices, t),
    cents = (from.cents + (to.cents - from.cents) * t.toDouble()).roundToLong(),
)

/**
 * Slices on the way from [from] to [to] at [t] (0 = from, 1 = to). Slot i is the i-th slice of each list, so a
 * slot keeps its rank colour and the colour morphs when a slot changes hands. A slot missing on one side
 * starts or ends at 0 cents, in the colour of the other side.
 */
internal fun interpolateSlices(from: List<DonutSlice>, to: List<DonutSlice>, t: Float): List<DonutSlice> =
    List(maxOf(from.size, to.size)) { i ->
        val a = from.getOrNull(i)
        val b = to.getOrNull(i)
        val fromCents = a?.valueCents ?: 0L
        val toCents = b?.valueCents ?: 0L
        DonutSlice(
            label = (b ?: a)?.label.orEmpty(),
            valueCents = (fromCents + (toCents - fromCents) * t.toDouble()).roundToLong(),
            color = lerp((a ?: b)?.color ?: Color.Transparent, (b ?: a)?.color ?: Color.Transparent, t),
        )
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
