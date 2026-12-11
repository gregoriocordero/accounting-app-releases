package app.accounting.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback

/** True when a pressed button vibrates (Settings switch "Button vibration"). AppShell provides it. */
val LocalTapHaptics = compositionLocalOf { false }

/**
 * Vibrates once for each tap that a child control takes: a button, row, tab, switch or chart bar.
 * It only observes (Final pass, nothing consumed): a tap counts when a child consumed its up event and no move
 * of the gesture was consumed before it (a scroll or drag consumes the moves). Taps on empty space and scrolls stay silent.
 * Dialogs and menus are separate windows, so each one needs this modifier too.
 */
fun Modifier.tapHaptics(): Modifier = composed {
    val enabled = LocalTapHaptics.current
    val haptic = LocalHapticFeedback.current
    if (!enabled) Modifier else Modifier.pointerInput(haptic) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                if (change.changedToUpIgnoreConsumed()) {
                    if (change.isConsumed) haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    break
                }
                if (change.isConsumed) break
            }
        }
    }
}
