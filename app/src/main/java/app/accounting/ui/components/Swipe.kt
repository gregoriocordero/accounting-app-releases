package app.accounting.ui.components

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Fires [onSwipeLeft] (finger moved left) or [onSwipeRight] once, when a horizontal drag ends past 48 dp.
 * The drag is consumed, so a parent swipe does not also fire. A child that scrolls consumes its own drag
 * first, so a scroll inside the area never fires the swipe.
 */
fun Modifier.horizontalSwipe(onSwipeLeft: () -> Unit, onSwipeRight: () -> Unit): Modifier = composed {
    val thresholdPx = with(LocalDensity.current) { 48.dp.toPx() }
    val left by rememberUpdatedState(onSwipeLeft)
    val right by rememberUpdatedState(onSwipeRight)
    pointerInput(thresholdPx) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onHorizontalDrag = { change, amount ->
                change.consume()
                total += amount
            },
            onDragEnd = {
                if (total <= -thresholdPx) left() else if (total >= thresholdPx) right()
            },
            onDragCancel = { total = 0f },
        )
    }
}
