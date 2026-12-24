package ru.unifind

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FilterTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun mobileFilters() =
        runBlocking(Dispatchers.Main) {
            val model = ClientModel()
            val scene =
                ImageComposeScene(380, 780, Density(1f)) {
                    MaterialTheme {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            FeedFilters(model, dropdown = true)
                        }
                    }
                }
            val start = System.nanoTime()
            val frames = generateSequence(start) { it + 16_666_667L }.iterator()

            fun settle() {
                repeat(24) { scene.render(frames.next()).close() }
            }

            fun tap(
                x: Float,
                y: Float,
            ) {
                val point = Offset(x, y)
                scene.sendPointerEvent(PointerEventType.Press, point)
                scene.sendPointerEvent(PointerEventType.Release, point)
                settle()
            }
            try {
                settle()
                tap(260f, 35f)
                assertTrue(model.showFilters.value)
                tap(100f, 115f)
                tap(108f, 220f)
                assertEquals("ELECTRONICS", model.draftFilters["category"])
                tap(100f, 184f)
                tap(100f, 340f)
                assertEquals("Ломо", model.draftFilters["campus"])
                assertTrue(model.filters.isEmpty())
                tap(260f, 345f)
                assertEquals("Ломо", model.filters["campus"])
                assertEquals("ELECTRONICS", model.filters["category"])
                assertFalse(model.showFilters.value)
                tap(100f, 35f)
                tap(100f, 151f)
                assertEquals("LOST", model.filters["type"])
                tap(260f, 35f)
                model.draftFilters["category"] = "KEYS"
                model.back()
                settle()
                assertFalse(model.showFilters.value)
                assertEquals("ELECTRONICS", model.filters["category"])
                tap(260f, 35f)
                tap(100f, 345f)
                assertTrue(model.filters.isEmpty())
                assertFalse(model.showFilters.value)
            } finally {
                scene.close()
                model.close()
            }
        }
}
