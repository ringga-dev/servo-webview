package ngga.ring.servo_webview

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import ngga.ring.servo_webview.samples.BasicBrowserSample
import ngga.ring.servo_webview.samples.ConsoleSample
import ngga.ring.servo_webview.samples.DownloadSample
import ngga.ring.servo_webview.samples.EngineAndUtilitiesSample
import ngga.ring.servo_webview.samples.FileChooserSample
import ngga.ring.servo_webview.samples.InterceptionAndErrorSample
import ngga.ring.servo_webview.samples.JavaScriptSample
import ngga.ring.servo_webview.samples.LifecycleSample
import ngga.ring.servo_webview.samples.LoadFileSample
import ngga.ring.servo_webview.samples.LoadHtmlSample
import ngga.ring.servo_webview.samples.MessageBridgeSample
import ngga.ring.servo_webview.samples.NavigationControlsSample
import ngga.ring.servo_webview.samples.SampleDestination
import ngga.ring.servo_webview.samples.SampleHome
import ngga.ring.servo_webview.samples.SampleScaffold
import ngga.ring.servo_webview.samples.SampleTheme
import ngga.ring.servo_webview.samples.ServoSampleTheme
import ngga.ring.servo_webview.samples.StateObservationSample
import ngga.ring.servo_webview.samples.UserScriptSample
import ngga.ring.servo_webview.samples.WebViewSettingsSample
import ngga.ring.servo_webview.samples.ZoomAndScrollSample

/**
 * Entry point sample app (dipakai androidApp, desktopApp, webApp, dan iosApp).
 *
 * Menampilkan Home berisi katalog contoh, lalu satu halaman per fitur library
 * (lihat [SampleDestination]). Navigasi sengaja manual berbasis state agar
 * tidak perlu dependensi navigation library di commonMain.
 */
@Composable
@Preview
fun App() {
    val systemDark = isSystemInDarkTheme()
    var isDarkTheme by remember(systemDark) { mutableStateOf(systemDark) }

    ServoSampleTheme(darkTheme = isDarkTheme) {
        var destination by remember { mutableStateOf<SampleDestination?>(null) }
        var lifecycleNote by remember { mutableStateOf<String?>(null) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SampleTheme.colors.canvas)
                .safeDrawingPadding(),
        ) {
            AnimatedContent(
                targetState = destination,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "SampleNavigation",
            ) { current ->
                if (current == null) {
                    SampleHome(
                        onOpen = { destination = it },
                        lifecycleNote = lifecycleNote,
                        onClearLifecycleNote = { lifecycleNote = null },
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = { isDarkTheme = !isDarkTheme },
                    )
                } else {
                    SampleScaffold(
                        destination = current,
                        onBack = { destination = null },
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = { isDarkTheme = !isDarkTheme },
                    ) {
                        when (current) {
                            SampleDestination.BasicBrowser -> BasicBrowserSample()
                            SampleDestination.LoadHtml -> LoadHtmlSample()
                            SampleDestination.LoadFile -> LoadFileSample()
                            SampleDestination.StateObservation -> StateObservationSample()
                            SampleDestination.NavigationControls -> NavigationControlsSample()
                            SampleDestination.ZoomAndScroll -> ZoomAndScrollSample()
                            SampleDestination.JavaScriptEvaluation -> JavaScriptSample()
                            SampleDestination.MessageBridge -> MessageBridgeSample()
                            SampleDestination.ConsoleForwarding -> ConsoleSample()
                            SampleDestination.UserScripts -> UserScriptSample()
                            SampleDestination.UrlInterceptionAndErrors -> InterceptionAndErrorSample()
                            SampleDestination.WebViewSettingsShowcase -> WebViewSettingsSample()
                            SampleDestination.LifecycleCallbacks -> LifecycleSample(
                                onDisposeEvent = { note -> lifecycleNote = note },
                            )
                            SampleDestination.EngineAndUtilities -> EngineAndUtilitiesSample()
                            SampleDestination.DownloadListener -> DownloadSample()
                            SampleDestination.FileChooser -> FileChooserSample()
                        }
                    }
                }
            }
        }
    }
}
