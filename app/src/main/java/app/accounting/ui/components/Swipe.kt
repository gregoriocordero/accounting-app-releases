package app.accounting.ui.components

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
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

/** Length of the slide between two pages (tabs and periods). */
private const val SLIDE_MILLIS = 280

/**
 * Slide between two pages: [forward] brings the new page in from the right and sends the old one out to the left;
 * backwards is the mirror. A light fade goes with the move.
 */
fun slideTransform(forward: Boolean): ContentTransform {
    val sign = if (forward) 1 else -1
    return (slideInHorizontally(tween(SLIDE_MILLIS)) { it * sign } + fadeIn(tween(SLIDE_MILLIS))) togetherWith
        (slideOutHorizontally(tween(SLIDE_MILLIS)) { -it * sign } + fadeOut(tween(SLIDE_MILLIS)))
}

/** A plain fade, for a change of view that is not a step through pages (month to year). */
fun fadeTransform(): ContentTransform = fadeIn(tween(SLIDE_MILLIS)) togetherWith fadeOut(tween(SLIDE_MILLIS))
