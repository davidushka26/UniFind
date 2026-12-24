package ru.unifind

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.awt.event.MouseWheelEvent
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

internal actual fun Modifier.feedWheel(state: LazyGridState): Modifier {
    if (!System.getProperty("os.name").startsWith("Windows")) return this
    return pointerInput(state) {
        coroutineScope {
            val ticks = Channel<Float>(Channel.UNLIMITED)
            launch {
                for (first in ticks) {
                    // A gesture or keyboard scroll can cancel this animation without disabling the wheel.
                    launch { state.smoothWheel(first, ticks, density) }.join()
                }
            }
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type != PointerEventType.Scroll || event.changes.any { it.isConsumed }) continue
                    val rotation =
                        event.changes
                            .first()
                            .scrollDelta.y
                    if (rotation == 0f) continue
                    val wheel = event.awtEventOrNull as? MouseWheelEvent
                    val step =
                        if (wheel?.scrollType == MouseWheelEvent.WHEEL_BLOCK_SCROLL) {
                            size.height.toFloat()
                        } else {
                            size.height * (wheel?.scrollAmount ?: 1) / 20f
                        }
                    ticks.trySend(rotation * step)
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }
}

// Discard movement past the real first/last row before calculating the next frame.
private fun LazyGridLayoutInfo.limitDistance(distance: Float): Float {
    val first = visibleItemsInfo.firstOrNull() ?: return 0f
    val last = visibleItemsInfo.last()
    val start = if (first.index == 0) first.offset.y - viewportStartOffset else -viewportSize.height
    val end =
        if (last.index == totalItemsCount - 1) {
            visibleItemsInfo.maxOf { it.offset.y + it.size.height } + afterContentPadding - viewportEndOffset
        } else {
            viewportSize.height
        }
    return distance.coerceIn(start.coerceAtMost(0).toFloat(), end.coerceAtLeast(0).toFloat())
}

private suspend fun LazyGridState.smoothWheel(
    first: Float,
    ticks: Channel<Float>,
    density: Float,
) = scroll(MutatePriority.UserInput) {
    var remaining = first
    var previous = 0L
    var speed = 0f
    do {
        val now = withFrameNanos { it }
        val dt = if (previous == 0L) 16f else ((now - previous) / 1_000_000f).coerceIn(1f, 22f)
        previous = now
        while (true) {
            val tick = ticks.tryReceive().getOrNull() ?: break
            if (tick * remaining < 0f) {
                remaining = 0f
                speed = 0f
            }
            remaining += tick
        }
        remaining = layoutInfo.limitDistance(remaining)
        if (abs(remaining) < .5f) break
        // Ramp up to 1.7 dp/ms. Ease out during the last 45 ms of travel.
        speed = minOf(speed + dt * .045f * density, 1.7f * density, abs(remaining) / 45f)
        val step = sign(remaining) * minOf(abs(remaining), (speed * dt).coerceAtLeast(1f)).roundToInt()
        val moved = scrollBy(step)
        if (abs(moved - step) > .5f) break
        remaining -= moved
    } while (abs(remaining) >= .5f)
}
