package com.example.ui.modules.gesture

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/**
 * Isolated two-finger pinch-to-zoom gesture modifier module.
 * Responsibility: Detect multi-touch (2+ pointers) pinch gestures and emit zoom multipliers
 * without intercepting single-finger scroll or cursor placement touches.
 */
fun Modifier.twoFingerPinchZoom(
    key: Any? = Unit,
    onZoomFactor: (Float) -> Unit
): Modifier = this.pointerInput(key) {
    awaitEachGesture {
        do {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val pressedPointers = event.changes.count { it.pressed }
            if (pressedPointers >= 2) {
                val zoomChange = event.calculateZoom()
                if (!zoomChange.isNaN() && zoomChange > 0f && abs(zoomChange - 1f) > 0.004f) {
                    onZoomFactor(zoomChange)
                    event.changes.forEach { change ->
                        change.consume()
                    }
                }
            }
        } while (event.changes.any { it.pressed })
    }
}
