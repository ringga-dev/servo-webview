package id.diggo.servo_webview

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Servowebview",
    ) {
        App()
    }
}
