package app.accounting.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.accounting.ui.appColors
import app.accounting.ui.components.ChevronRightIcon
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BarSeries(val label: String, val color: Color)

/** BARS draws a bar per value; LINES draws a line through the group centres with a dot per value. */
enum class ChartStyle { BARS, LINES }

/** One value per series, in cents; may be negative. [label] is the axis label, [name] the period the header shows. */
data class BarGroup(val label: String, val values: List<Long>, val name: String = label)

private val MIN_GROUP_WIDTH = 20.dp // 12 monthly groups fit a 411dp screen; only many yearly groups scroll
private val MAX_BAR_WIDTH = 16.dp
private val BAR_GAP = 2.dp
private val BAR_RADIUS = 4.dp
private val CHART_HEIGHT = 180.dp
private val GROUP_BAND = 24.dp    // group labels under the plot, so bars that go down never reach them
private const val DIM_ALPHA_LIGHT = 0.35f
private const val DIM_ALPHA_DARK = 0.45f
private val LINE_WIDTH = 2.dp
private val DOT_RADIUS = 3.dp
private val SELECTED_DOT_RADIUS = 5.dp
private const val MIN_AXIS_SPAN = 100L // one currency unit, so an all-zero chart still has a scale

/**
 * Bars per group (1 or 2 series) on one zero baseline, with no gridlines or axis values. The header shows [title],
 * the selected group's period and its values. One group is always selected: the group at [lastPointIndex] (limited
 * to the last group) until another is tapped; tapping the selected group again keeps it. Wide charts scroll
 * horizontally and start with the selected group in view. [style] LINES draws lines instead of bars; only groups up
 * to [lastPointIndex] get lines and dots (labels stay). When both [openLabel] and [onOpen] are set, the whole header
 * is one button with [openLabel] as its click label; it calls [onOpen] with the selected group index.
 */
@Composable
fun BarChart(
    groups: List<BarGroup>,
    series: List<BarSeries>,
    formatValue: (Long) -> String,
    title: String,
    modifier: Modifier = Modifier,
    style: ChartStyle = ChartStyle.BARS,
    lastPointIndex: Int = Int.MAX_VALUE,
    openLabel: String? = null,
    onOpen: ((Int) -> Unit)? = null,
) {
    require(series.isNotEmpty()) { "at least one series" }
    require(groups.all { it.values.size == series.size }) { "each group needs one value per series" }
    if (groups.isEmpty()) return

    val colors = appColors()
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.textSecondary)
    val valueStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    val dimAlpha = if (isSystemInDarkTheme()) DIM_ALPHA_DARK else DIM_ALPHA_LIGHT
    // A new group count or default (another year, account or mode) resets the selection to the default.
    val defaultIndex = lastPointIndex.coerceIn(0, groups.lastIndex)
    var selectedIndex by rememberSaveable(groups.size, defaultIndex) { mutableStateOf(defaultIndex) }
    val (axisMin, axisMax) = remember(groups) { axisRange(groups.flatMap { it.values }) }
    val summary = remember(groups, series) {
        groups.joinToString("; ") { g ->
            g.label + ": " + series.zip(g.values).joinToString(", ") { (s, v) -> s.label + " " + formatValue(v) }
        }
    }
    // Process death can restore an index from other data: the selection is kept inside the groups.
    val selected = selectedIndex.coerceIn(groups.indices)
    val group = groups[selected]
    val openable = openLabel != null && onOpen != null
    val header = Modifier
        .fillMaxWidth()
        .then(
            if (openable) {
                Modifier.clickable(role = Role.Button, onClickLabel = openLabel) { onOpen(selected) }
            } else {
                Modifier
            },
        )
        .heightIn(min = 48.dp)
        .padding(vertical = 12.dp)

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val groupWidth: Dp = max(MIN_GROUP_WIDTH.value, maxWidth.value / groups.size).dp
        val totalWidth = groupWidth * groups.size
        val scrollable = totalWidth > maxWidth
        val groupPx = with(density) { groupWidth.toPx() }
        val viewportPx = with(density) { maxWidth.toPx() }
        val scrollState = rememberScrollState()
        // Scroll so that the selected group is at the right edge. selectedIndex is not a key: a tap must not scroll,
        // but after a rotation the restored selection is scrolled to.
        LaunchedEffect(groups.size, defaultIndex, groupPx, viewportPx) {
            scrollState.scrollTo(max(0f, (selectedIndex + 1) * groupPx - viewportPx).roundToInt())
        }

        Column {
            Column(header) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            group.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (series.size == 1) {
                            Text(
                                formatValue(group.values[0]),
                                modifier = Modifier.padding(start = 8.dp),
                                style = valueStyle,
                                color = colors.textPrimary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        if (openable) {
                            Icon(
                                ChevronRightIcon,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.padding(start = 4.dp).size(20.dp),
                            )
                        }
                    }
                }
                if (series.size == 2) {
                    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        series.forEachIndexed { si, s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).background(s.color, CircleShape))
                                Text(
                                    s.label,
                                    modifier = Modifier.padding(start = 6.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                )
                                Text(
                                    formatValue(group.values[si]),
                                    modifier = Modifier.padding(start = 6.dp),
                                    style = valueStyle,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
            Box(if (scrollable) Modifier.horizontalScroll(scrollState) else Modifier) {
                Canvas(
                    Modifier
                        .width(totalWidth)
                        .height(CHART_HEIGHT)
                        .testTag("bar-chart")
                        .pointerInput(groups.size, groupPx) {
                            detectTapGestures { offset ->
                                selectedIndex = (offset.x / groupPx).toInt().coerceIn(groups.indices)
                            }
                        }
                        .semantics { contentDescription = summary },
                ) {
                    val groupBand = GROUP_BAND.toPx()
                    val plotHeight = size.height - groupBand
                    val span = (axisMax - axisMin).toFloat()
                    fun yOf(value: Long): Float = plotHeight * (axisMax - value).toFloat() / span

                    val zeroY = yOf(0L)
                    drawLine(colors.separator, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = colors.hairline.toPx())

                    val n = series.size
                    val gap = BAR_GAP.toPx()
                    val radius = BAR_RADIUS.toPx()
                    val barWidth = min(MAX_BAR_WIDTH.toPx(), (groupPx * 0.6f - gap * (n - 1)) / n)
                    groups.forEachIndexed { gi, g ->
                        val centerX = (gi + 0.5f) * groupPx
                        val alpha = if (gi == selected) 1f else dimAlpha
                        val left = centerX - (n * barWidth + (n - 1) * gap) / 2f
                        if (style == ChartStyle.BARS) g.values.forEachIndexed { si, value ->
                            if (value == 0L) return@forEachIndexed
                            val x = left + si * (barWidth + gap)
                            val end = yOf(value)
                            val top = min(end, zeroY)
                            val bottom = max(end, zeroY)
                            val r = min(radius, min(barWidth / 2f, (bottom - top) / 2f))
                            val rect = Rect(x, top, x + barWidth, bottom)
                            val rounded = if (value > 0) {
                                RoundRect(rect, CornerRadius(r), CornerRadius(r), CornerRadius.Zero, CornerRadius.Zero)
                            } else {
                                RoundRect(rect, CornerRadius.Zero, CornerRadius.Zero, CornerRadius(r), CornerRadius(r))
                            }
                            drawPath(
                                Path().apply { addRoundRect(rounded) },
                                color = series[si].color.copy(alpha = alpha),
                            )
                        }
                        val text = textMeasurer.measure(g.label, labelStyle)
                        drawText(
                            text,
                            topLeft = Offset(centerX - text.size.width / 2f, size.height - groupBand + 4.dp.toPx()),
                            color = if (gi == selected) colors.textPrimary else colors.textSecondary,
                        )
                    }
                    if (style == ChartStyle.LINES) {
                        val visible = groups.indices.filter { it <= lastPointIndex }
                        val stroke = Stroke(width = LINE_WIDTH.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        series.forEachIndexed { si, s ->
                            val points = visible.map { gi -> Offset((gi + 0.5f) * groupPx, yOf(groups[gi].values[si])) }
                            if (points.size > 1) {
                                val path = Path().apply {
                                    moveTo(points[0].x, points[0].y)
                                    points.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(path, color = s.color, style = stroke)
                            }
                            visible.forEachIndexed { k, gi ->
                                val alpha = if (gi == selected) 1f else dimAlpha
                                val r = if (gi == selected) SELECTED_DOT_RADIUS else DOT_RADIUS
                                drawCircle(s.color.copy(alpha = alpha), r.toPx(), points[k])
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Axis steps in tenths of a power of ten: 1, 1.2, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10. */
private val NICE_TENTHS = longArrayOf(10, 12, 15, 20, 25, 30, 40, 50, 60, 80, 100)

/**
 * Round up to the next nice step (1, 1.2, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10 times 10^n).
 * Steps start at 10, so every step is a whole number of cents. Returns 0 for values <= 0.
 */
fun niceMax(value: Long): Long {
    if (value <= 0L) return 0L
    var decade = 10L
    while (decade <= value / 10) decade *= 10
    for (tenth in NICE_TENTHS) {
        val candidate = tenth * decade / 10
        if (candidate >= value) return candidate
    }
    error("unreachable")
}

/**
 * Axis bounds covering all values, both on nice steps and always including zero.
 * All-zero values get the scale 0..[MIN_AXIS_SPAN] so the scale never degenerates.
 */
fun axisRange(values: List<Long>): Pair<Long, Long> {
    val hi = niceMax(values.maxOrNull() ?: 0L)
    val lo = -niceMax(-(values.minOrNull() ?: 0L).coerceAtMost(0L))
    return if (hi > lo) lo to hi else 0L to MIN_AXIS_SPAN
}
