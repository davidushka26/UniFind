package ru.unifind

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlin.math.abs

private val threshold = 80.dp

private enum class RefreshBadge(
    val label: String,
) {
    Pull("Потяните вниз"),
    Release("Отпустите для обновления"),
    Updating("Обновляем…"),
    Updated("Обновлено"),
}

// Mouse drags on Desktop do not participate in touch-based nested scrolling.
private fun Modifier.mousePull(
    enabled: Boolean,
    atTop: () -> Boolean,
    progress: MutableFloatState,
    refresh: () -> Unit,
): Modifier =
    pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val distance = threshold.toPx()
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed || !atTop()) return@awaitEachGesture
                val slop = viewConfiguration.touchSlop
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        val delta = change.position - down.position
                        if (!change.pressed) {
                            if (progress.floatValue > 0f) {
                                change.consume()
                                if (delta.y >= distance && atTop()) refresh()
                            }
                            break
                        }
                        if (progress.floatValue == 0f) {
                            if (delta.getDistance() < slop) continue
                            if (delta.y <= abs(delta.x) || change.isConsumed || !atTop()) break
                        }
                        change.consume()
                        progress.floatValue = (delta.y / distance).coerceIn(0f, 1f)
                    }
                } finally {
                    progress.floatValue = 0f
                }
            }
        } finally {
            progress.floatValue = 0f
        }
    }

@Composable
internal fun RefreshArea(
    m: ClientModel,
    screen: Screen,
    atTop: () -> Boolean,
    content: @Composable () -> Unit,
) {
    if (!screen.refreshable) {
        content()
        return
    }
    val current = m.screen == screen
    val phase = if (current) m.refreshState.value else RefreshState.Idle
    LaunchedEffect(phase) {
        if (phase == RefreshState.Updated) {
            delay(1500)
            if (m.screen == screen && m.refreshState.value == phase) m.refreshState.value = RefreshState.Idle
        }
    }
    PullArea(phase, current && !m.loading.value && !m.writing, atTop, m::requestRefresh, content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PullArea(
    phase: RefreshState,
    enabled: Boolean,
    atTop: () -> Boolean,
    refresh: () -> Unit,
    content: @Composable () -> Unit,
) {
    val updating = phase == RefreshState.Updating
    val touch = rememberPullToRefreshState()
    val mouse = remember { mutableFloatStateOf(0f) }
    val gesture =
        if (AndroidLayout.current) {
            Modifier.pullToRefresh(isRefreshing = updating, state = touch, enabled = enabled, threshold = threshold, onRefresh = refresh)
        } else {
            Modifier.mousePull(enabled, atTop, mouse, refresh)
        }

    Box(Modifier.fillMaxSize().then(gesture)) {
        content()
        val progress = maxOf(touch.distanceFraction, mouse.floatValue)
        val badge =
            when {
                updating -> RefreshBadge.Updating
                phase == RefreshState.Updated && mouse.floatValue == 0f -> RefreshBadge.Updated
                !enabled -> null
                progress >= 1f -> RefreshBadge.Release
                progress > .04f -> RefreshBadge.Pull
                else -> null
            }
        AnimatedContent(
            targetState = badge,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            contentAlignment = Alignment.TopCenter,
            transitionSpec = { (fadeIn(tween(110)) togetherWith fadeOut(tween(90))).using(null) },
        ) { state ->
            if (state == null) return@AnimatedContent
            val done = state == RefreshBadge.Updated
            val color = if (done) Mint else Purple
            Surface(shape = CircleShape, shadowElevation = 4.dp, color = White, contentColor = color) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        done -> Icon(Icons.Rounded.CheckCircle, null, Modifier.size(19.dp))
                        state == RefreshBadge.Updating -> CircularProgressIndicator(Modifier.size(18.dp), color = color, strokeWidth = 2.dp)
                        else -> Icon(Icons.Rounded.Refresh, null, Modifier.size(19.dp).rotate(progress * 270f))
                    }
                    Text(state.label, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
