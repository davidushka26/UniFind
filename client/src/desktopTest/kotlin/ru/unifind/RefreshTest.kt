package ru.unifind

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.test.Test
import kotlin.test.assertEquals

class RefreshTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun onlyFullPullRefreshesOnceOnRelease() =
        runBlocking(Dispatchers.Main) {
            for (pointer in listOf(PointerType.Touch, PointerType.Mouse)) {
                val calls = mutableListOf<Unit>()
                val scene =
                    ImageComposeScene(380, 680, Density(1f)) {
                        CompositionLocalProvider(AndroidLayout provides (pointer == PointerType.Touch)) {
                            val scroll = rememberScrollState()
                            PullArea(RefreshState.Idle, true, { !scroll.canScrollBackward }, { calls.add(Unit) }) {
                                Column(Modifier.fillMaxSize().verticalScroll(scroll)) { Spacer(Modifier.height(1200.dp)) }
                            }
                        }
                    }
                try {
                    val frames = generateSequence(System.nanoTime()) { it + 16_666_667L }.iterator()

                    fun frame() = scene.render(frames.next()).close()

                    fun drag(step: Float) {
                        fun event(
                            type: PointerEventType,
                            i: Int,
                        ) {
                            scene.sendPointerEvent(type, Offset(160f, 160f + i * step), type = pointer)
                            frame()
                        }
                        event(PointerEventType.Press, 0)
                        repeat(16) { event(PointerEventType.Move, it + 1) }
                        assertEquals(0, calls.size)
                        event(PointerEventType.Release, 16)
                        repeat(40) { frame() }
                    }
                    frame()
                    drag(3f)
                    assertEquals(0, calls.size, pointer.toString())
                    drag(14f)
                    assertEquals(1, calls.size, pointer.toString())
                } finally {
                    scene.close()
                }
            }
        }
}
