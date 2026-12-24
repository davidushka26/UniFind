package ru.unifind

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.sun.jna.Platform
import com.sun.jna.WString
import com.sun.jna.platform.win32.Shell32
import java.awt.Dimension
import javax.imageio.ImageIO

fun main() {
    if (Platform.isWindows()) {
        Shell32.INSTANCE.SetCurrentProcessExplicitAppUserModelID(WString("ru.unifind.desktop"))
    }
    application {
        val model = remember { ClientModel(WindowsLoginStore.forCurrentUser()) }
        val appIcon =
            remember {
                val resource = requireNotNull(ClientModel::class.java.getResource("/unifind.png"))
                BitmapPainter(ImageIO.read(resource).toComposeImageBitmap())
            }
        DisposableEffect(model) { onDispose { model.close() } }
        Window(
            onCloseRequest = ::exitApplication,
            title = "UniFind",
            icon = appIcon,
            state = rememberWindowState(width = 1180.dp, height = 800.dp),
        ) {
            window.minimumSize = Dimension(360, 540)
            App(model)
        }
    }
}
