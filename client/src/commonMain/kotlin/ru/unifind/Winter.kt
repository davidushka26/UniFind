package ru.unifind

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.*
import kotlin.math.*

val Ink = Color(0xFF20203F)
val Purple = Color(0xFF6145DA)
val Sub = Color(0xFF64647E)
val Ice = Color(0xFFF6F6FC)
val Edge = Color(0xFFE6E6F1)
val Red = Color(0xFFC62741)
val Mint = Color(0xFF00765F)
val Lilac = Color(0xFFEEEAFF)
val White = Color.White
val curve = RoundedCornerShape(20.dp)

private fun DrawScope.polygon(
    color: Color,
    vararg points: Int,
) {
    drawPath(
        Path().apply {
            moveTo(points[0].toFloat(), points[1].toFloat())
            for (i in 2 until points.size step 2) lineTo(points[i].toFloat(), points[i + 1].toFloat())
            close()
        },
        color,
    )
}

private fun DrawScope.campus() {
    val roof = Color(0xFF5146AB)
    val shine = Color(0xFFFFDC98)
    val snow = Color(0xFFF3F5FF)

    fun rect(
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        color: Color,
    ) = drawRect(color, Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()))
    drawCircle(Color(0x45FFFFFF), 75f, Offset(238f, 100f))
    drawCircle(Color(0xFFFFF2BF), 20f, Offset(312f, 48f))
    drawCircle(Color(0xFFAAA5F8), 18f, Offset(320f, 42f))
    repeat(24) {
        val x = it * 20
        val h = 22 + it * 31 % 54
        rect(x, 180 - h, 19, h, Color(0x45736BD0))
    }

    fun pine(
        x: Int,
        y: Int,
        s: Float,
        color: Color,
    ) = translate(x.toFloat(), y.toFloat()) {
        scale(s, s, Offset.Zero) {
            rect(-2, -20, 4, 22, roof)
            for (i in 0..2) {
                val w = 22 - i * 4
                val b = -5 - i * 16
                polygon(color, -w, b, 0, b - 38, w, b)
                polygon(snow, -w + 1, b - 2, 0, b - 39, w - 1, b - 2, 5, b - 11, 0, b - 7, -6, b - 11)
            }
        }
    }
    for (i in 0..9) pine(35 + i * 42, 178, 0.6f + i % 4 * 0.15f, Color(0xFF9288DE))
    rect(120, 113, 220, 66, Color(0xFF8377DA))
    polygon(roof, 110, 117, 127, 99, 332, 99, 350, 117)
    polygon(snow, 110, 116, 124, 96, 335, 96, 350, 116, 334, 103, 127, 103)
    rect(120, 143, 220, 4, Color(0xFFBFB7F9))
    repeat(12) {
        val x = 127 + it * 18
        rect(x, 124, 8, 13, if (it % 3 == 0) shine else roof)
        rect(x, 151, 8, 15, if (it % 3 == 2) roof else shine)
    }
    rect(207, 65, 46, 54, Color(0xFFD4C8FF))
    rect(211, 67, 38, 38, Color(0xFF9385EB))
    rect(229, 14, 2, 34, roof)
    polygon(Color(0xFFFFAE64), 231, 14, 250, 20, 231, 25)
    polygon(roof, 201, 69, 230, 30, 259, 69)
    polygon(snow, 199, 70, 230, 28, 261, 70, 244, 56, 230, 39, 217, 58)
    drawCircle(roof, 15f, Offset(230f, 86f))
    drawCircle(shine, 12f, Offset(230f, 86f))
    drawLine(roof, Offset(230f, 78f), Offset(230f, 87f), 2f)
    drawLine(roof, Offset(230f, 87f), Offset(236f, 90f), 2f)
    rect(179, 126, 102, 58, Color(0xFFA398EB))
    polygon(roof, 169, 126, 230, 98, 291, 126)
    polygon(snow, 167, 126, 230, 96, 293, 126, 285, 126, 230, 104, 175, 126)
    rect(174, 126, 112, 5, snow)
    rect(213, 152, 34, 33, roof)
    drawCircle(roof, 17f, Offset(230f, 152f))
    rect(219, 153, 22, 30, shine)
    drawCircle(shine, 11f, Offset(230f, 153f))
    rect(229, 141, 2, 42, roof)
    listOf(183, 200, 253, 270).forEach { rect(it, 131, 7, 48, snow) }
    drawOval(Color(0xFFD7DAFF), Offset(-20f, 167f), Size(500f, 55f))
    pine(101, 188, 1.35f, roof)
    pine(65, 195, .8f, Color(0xFF7970C9))
    pine(358, 190, 1.62f, roof)
    pine(393, 191, 1.06f, Color(0xFF7065C3))
    repeat(8) {
        drawCircle(shine, 2.4f, Offset(358f + ((it * 13) % 31 - 14), 128f + it * 6))
    }
    drawOval(snow, Offset(110f, 185f), Size(450f, 64f))
    drawOval(snow, Offset(-100f, 181f), Size(340f, 65f))
}

@Composable
fun Winter(modifier: Modifier) {
    val time =
        rememberInfiniteTransition().animateFloat(
            0f,
            1f,
            infiniteRepeatable(tween(16000, easing = LinearEasing)),
        )
    BoxWithConstraints(
        modifier.clip(curve).background(
            Brush.linearGradient(
                listOf(Color(0xFFE7E3FF), Color(0xFFCFCBFF), Color(0xFF938CEB)),
            ),
        ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val scale = min(size.height / 200f, size.width / 390f)
            translate(size.width - 420 * scale, size.height - 200 * scale) {
                scale(scale, scale, Offset.Zero) { campus() }
            }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val t = time.value
            repeat(56) { i ->
                val x = (i * 37 % 101) / 101f * size.width + 9.dp.toPx() * sin(t * 6.283f + i)
                val y = ((i * 11 % 57) / 57f + t * (1 + i % 2)) % 1f * size.height
                if (i % 7 == 0) {
                    repeat(3) { n ->
                        rotate(n * 60f, Offset(x, y)) {
                            drawLine(White, Offset(x - 4.dp.toPx(), y), Offset(x + 4.dp.toPx(), y), 1.25.dp.toPx())
                        }
                    }
                } else {
                    drawCircle(White.copy(.8f), (.8f + i % 3 * .55f).dp.toPx(), Offset(x, y))
                }
            }
        }
    }
}

internal data class Art(
    val icon: ImageVector,
    val color: Color,
    val tint: Color,
)

internal fun art(key: String) =
    when (key) {
        "ELECTRONICS" -> Art(Icons.Rounded.Headphones, Color(0xFFE5DFFF), Color(0xFF6851CA))
        "CLOTHING" -> Art(Icons.Rounded.Checkroom, Color(0xFFFFDDE8), Color(0xFFBC4874))
        "BAGS" -> Art(Icons.Rounded.Backpack, Color(0xFFD8EAFF), Color(0xFF366DC3))
        "DOCUMENTS" -> Art(Icons.Rounded.Badge, Color(0xFFD0F3EA), Color(0xFF168974))
        "KEYS" -> Art(Icons.Rounded.VpnKey, Color(0xFFFFE6CD), Color(0xFFC36920))
        else -> Art(Icons.Rounded.Inventory2, Color(0xFFDBEBF4), Color(0xFF4F739E))
    }

@Composable
fun Artwork(
    post: Post,
    modifier: Modifier,
) {
    val art = art(post.category)
    Box(
        modifier.background(Brush.linearGradient(listOf(art.color.copy(.64f), art.color))),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(White.copy(.42f), size.height * .39f)
            drawCircle(White.copy(.64f), size.height * .465f, style = Stroke(1.dp.toPx()))
            listOf(-.65f to .15f, .6f to -.22f, .83f to .12f).forEach { (a, b) ->
                translate(center.x + size.height * a, center.y + size.height * b) {
                    scale(density, density, Offset.Zero) { polygon(White, 0, -8, 2, -2, 7, 0, 2, 2, 0, 8, -2, 2, -7, 0, -2, -2) }
                }
            }
        }
        Icon(art.icon, null, Modifier.fillMaxHeight(.57f).aspectRatio(1f).rotate(-10f), tint = art.tint)
    }
}
