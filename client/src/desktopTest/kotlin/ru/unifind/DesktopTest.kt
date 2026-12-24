package ru.unifind

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopTest {
    @Test
    fun savedLoginIsProtectedAndCanBeForgotten() {
        if (!System.getProperty("os.name").startsWith("Windows")) return
        val directory = Files.createTempDirectory("unifind-test")
        val file = directory.resolve("login.dat")
        val store = WindowsLoginStore(file)
        runBlocking {
            try {
                assertNull(store.load())
                val password = UUID.randomUUID().toString()
                val saved = SavedLogin("test@example.org", password, "test-session")
                store.save(saved)
                val bytes = Files.readAllBytes(file).decodeToString()
                assertFalse(bytes.contains(password))
                assertFalse(bytes.contains(saved.email))
                assertFalse(bytes.contains("test-session"))
                val restored = assertNotNull(WindowsLoginStore(file).load())
                assertEquals(password, restored.password)
                assertEquals(saved.email, restored.email)
                assertEquals(saved.token, restored.token)
                store.save(SavedLogin(saved.email, password, "new-session"))
                assertEquals("new-session", store.load()?.token)
                store.clear()
                assertNull(store.load())
            } finally {
                Files.deleteIfExists(file)
                Files.deleteIfExists(directory)
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun checkGrid(
        height: Int,
        count: Int,
        scrollable: Boolean,
    ) = runBlocking(Dispatchers.Main) {
        val model = ClientModel()
        model.posts.value =
            List(count) {
                Post("item-$it", "author", "FOUND", "KEYS", "Ключи", "Связка ключей", "Корпус", "Аудитория", "2026-01-01", "ACTIVE", "2026-01-01T10:00:00Z")
            }
        val state = LazyGridState()
        val scene =
            ImageComposeScene(1395, height, Density(1.25f)) {
                MaterialTheme { Feed(model, state) }
            }
        try {
            scene.render(System.nanoTime()).close()
            assertEquals(scrollable, state.canScrollForward)
            state.dispatchRawDelta(5000f)
            scene.render(System.nanoTime()).close()
            assertFalse(state.canScrollForward)
            assertEquals(
                count,
                state.layoutInfo.visibleItemsInfo
                    .last()
                    .index,
            )
            val last = state.layoutInfo.visibleItemsInfo.last()
            assertTrue(last.offset.y + last.size.height <= state.layoutInfo.viewportEndOffset)
            repeat(3) {
                assertTrue(state.dispatchRawDelta(120f) == 0f)
                scene.render(System.nanoTime()).close()
                assertEquals(
                    last.offset,
                    state.layoutInfo.visibleItemsInfo
                        .last()
                        .offset,
                )
            }
            assertEquals(scrollable, state.canScrollBackward)
        } finally {
            scene.close()
            model.close()
        }
    }

    @Test fun eightCardsFitWithoutExtraScrolling() = checkGrid(889, 8, false)

    @Test fun smallerWindowStillScrollsToTheLastCard() = checkGrid(570, 8, true)

    @Test fun moreRowsStillScrollToTheLastCard() = checkGrid(889, 17, true)
}
