package ngga.ring.servo_webview

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport {
        // Sampel khusus web (bukan katalog shared): lihat WebSampleApp.
        WebSampleApp()
    }
}
