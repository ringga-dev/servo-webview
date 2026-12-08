package ngga.ring.servo_webview.webview

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Cross-platform WebView composable rendered directly inside the Compose layout hierarchy
 * (so Compose UI overlays can be layered on top of it).
 *
 * - Android: OS `android.webkit.WebView`
 * - iOS: OS `WebKit.WKWebView`
 * - JVM: Servo browser engine (in-process JNI with single-copy `Canvas` rendering or prebuilt fallback)
 * - Web (JS/Wasm): HTML `<iframe>` DOM overlay / fallback; injection + navigation features are limited by
 *   browser same-origin, sandbox, document-start, and native navigation-policy restrictions.
 *
 * @param state Observable state holder for the WebView.
 * @param modifier Modifier applied to the WebView container.
 * @param navigator Imperative controller for URL, HTML, file, script, zoom, and scroll actions.
 * @param onMessage Callback invoked when page JavaScript calls `window.servoWebView.postMessage(...)`.
 * @param onConsoleMessage Callback invoked for page console output.
 * @param onShouldOverrideUrl Optional navigation interceptor; return `true` to cancel WebView navigation.
 * @param onCreated Invoked after the underlying engine instance has been initialized.
 * @param onDispose Invoked when the WebView is released from composition.
 * @param onDownloadStart Invoked when the page requests a download (Android
 * and iOS only; the host application owns handling the download, e.g. via
 * the platform download manager). Never invoked on JVM/JS/Wasm backends.
 */
@Composable
expect fun ServoWebView(
    state: WebViewState,
    modifier: Modifier = Modifier,
    navigator: WebViewNavigator = rememberWebViewNavigator(),
    onMessage: ((String) -> Unit)? = null,
    onConsoleMessage: ((WebViewConsoleMessage) -> Unit)? = null,
    onShouldOverrideUrl: ((String) -> Boolean)? = null,
    onCreated: (() -> Unit)? = null,
    onDispose: (() -> Unit)? = null,
    onDownloadStart: ((WebViewDownloadStart) -> Unit)? = null,
)
