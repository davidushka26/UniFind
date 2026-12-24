package ru.unifind

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WheelTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rapidWheel() =
        runBlocking(Dispatchers.Main) {
            if (!System.getProperty("os.name").startsWith("Windows")) return@runBlocking
            val model = ClientModel()
            model.posts.value =
                List(9) {
                    Post("item-$it", "author", "FOUND", "KEYS", "Ключи", "Связка ключей", "Корпус", "Аудитория", "2026-01-01", "ACTIVE", "2026-01-01T10:00:00Z")
                }
            val state = LazyGridState()
            val scene =
                ImageComposeScene(1395, 889, Density(1.25f)) {
                    MaterialTheme { Feed(model, state) }
                }
            try {
                val t = System.nanoTime()
                val positions =
                    (0..109).map { frame ->
                        val now = t + frame * 16_666_667L
                        val delta =
                            when (frame) {
                                in 3..10 -> 3f
                                in 24..27 -> 3f
                                in 32..39 -> -3f
                                in 53..56 -> -3f
                                60 -> 24f
                                85 -> -24f
                                89 -> 24f
                                else -> 0f
                            }
                        if (delta != 0f) {
                            scene.sendPointerEvent(
                                PointerEventType.Scroll,
                                Offset(404f, 500f),
                                scrollDelta = Offset(0f, delta),
                                timeMillis = now / 1_000_000L,
                            )
                        }
                        scene.render(now).close()
                        if (frame in listOf(23, 83, 109)) check(!state.canScrollForward)
                        if (frame == 52) check(!state.canScrollBackward)
                        state.layoutInfo.visibleItemsInfo
                            .first { it.index == 5 }
                            .offset.y
                    }
                val steps = positions.zipWithNext { a, b -> a - b }
                assertTrue(positions.first() > positions[23])
                assertTrue(steps.slice(0..30).all { it in 0..36 })
                assertTrue(steps.slice(31..58).all { it in -36..0 })
                assertTrue(steps.slice(59..83).all { it in 0..36 })
                assertTrue(steps.slice(84..87).all { it < 0 })
                assertTrue(steps.slice(88..108).all { it in 0..36 })
                assertTrue((23..31).all { positions[it] == positions[23] })
                assertTrue((52..59).all { positions[it] == positions.first() })
                assertEquals(positions[23], positions.last())
            } finally {
                scene.close()
                model.close()
            }
        }
}
