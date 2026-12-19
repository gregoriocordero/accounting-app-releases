package app.accounting.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.accounting.ui.charts.BarChart
import app.accounting.ui.charts.BarGroup
import app.accounting.ui.charts.BarSeries
import app.accounting.ui.components.horizontalSwipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A horizontal drag on a scrollable chart scrolls the chart and is not a swipe of the area around it.
 * The control area (no chart) does fire the swipe. Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class ChartSwipeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Composable
    private fun SwipeArea(onLeft: () -> Unit, onRight: () -> Unit) {
        // 60 groups of 20 dp are wider than the 360 dp area, so the chart scrolls and starts at its end.
        val groups = List(60) { BarGroup("g$it", listOf(100L * (it + 1))) }
        Column(Modifier.size(360.dp, 500.dp).horizontalSwipe(onSwipeLeft = onLeft, onSwipeRight = onRight)) {
            Box(Modifier.size(360.dp, 100.dp).testTag("plain"))
            BarChart(
                groups = groups,
                series = listOf(BarSeries("Spent", Color.Red)),
                formatValue = { it.toString() },
                title = "Chart",
            )
        }
    }

    @Test
    fun dragOnAPlainAreaIsASwipe() {
        var left = 0
        var right = 0
        composeRule.setContent { SwipeArea(onLeft = { left++ }, onRight = { right++ }) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("plain").performTouchInput {
            swipe(Offset(width * 0.1f, centerY), Offset(width * 0.9f, centerY))
        }
        composeRule.waitForIdle()
        assertEquals(0, left)
        assertEquals(1, right)
    }

    @Test
    fun dragOnAScrollingChartScrollsItAndIsNotASwipe() {
        var left = 0
        var right = 0
        composeRule.setContent { SwipeArea(onLeft = { left++ }, onRight = { right++ }) }
        composeRule.waitForIdle()
        val before = composeRule.onNodeWithTag("bar-chart").fetchSemanticsNode().positionInRoot.x
        // The chart starts scrolled to its last group, so the finger moves right to scroll back over the visible part.
        composeRule.onNodeWithTag("bar-chart").performTouchInput {
            swipe(Offset(width * 0.75f, centerY), Offset(width * 0.95f, centerY))
        }
        composeRule.waitForIdle()
        val after = composeRule.onNodeWithTag("bar-chart").fetchSemanticsNode().positionInRoot.x
        assertNotEquals("the chart did not scroll", before, after)
        assertEquals(0, left)
        assertEquals(0, right)
    }
}
