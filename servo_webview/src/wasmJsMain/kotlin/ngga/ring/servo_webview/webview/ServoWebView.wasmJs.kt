package ngga.ring.servo_webview.webview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

private class WasmWebViewController(
    private val state: WebViewState,
    private val runtimeScripts: MutableList<WebViewUserScript>,
) : WebViewPlatformController {
    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        state.content = WebViewContent.Url(url, additionalHttpHeaders)
        state.currentUrl = url
        state.loadingState = WebViewLoadingState.Finished
        state.progress = 1f
        state.lastError = null
    }

    override fun loadHtml(
        html: String,
        baseUrl: String?,
        mimeType: String,
        encoding: String,
    ) {
        state.content = WebViewContent.Html(html, baseUrl, mimeType, encoding)
        state.currentUrl = baseUrl
        state.loadingState = WebViewLoadingState.Finished
        state.progress = 1f
        state.lastError = null
    }

    override fun loadFile(filePath: String) {
        state.content = WebViewContent.File(filePath)
        state.currentUrl = normalizeFilePathToUri(filePath)
        state.loadingState = WebViewLoadingState.Finished
        state.progress = 1f
        state.lastError = null
    }

    override fun reload() {}
    override fun stopLoading() {}
    override fun goBack() {}
    override fun goForward() {}
    override fun setZoom(zoom: Float) {
        if (!state.settings.supportZoom) return
        state.zoom = zoom.clampZoom()
    }

    override fun scrollBy(x: Int, y: Int) {}
    override fun scrollTo(x: Int, y: Int) {}
    override fun addUserScript(script: WebViewUserScript) {
        runtimeScripts.add(script)
    }

    override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
        onResult?.invoke(null)
    }
}

@Composable
actual fun ServoWebView(
    state: WebViewState,
    modifier: Modifier,
    navigator: WebViewNavigator,
    onMessage: ((String) -> Unit)?,
    onConsoleMessage: ((WebViewConsoleMessage) -> Unit)?,
    onShouldOverrideUrl: ((String) -> Boolean)?,
    onCreated: (() -> Unit)?,
    onDispose: (() -> Unit)?,
) {
    val runtimeScripts = remember(state) { state.settings.userScripts.toMutableList() }
    val controller = remember(state) { WasmWebViewController(state, runtimeScripts) }

    DisposableEffect(navigator, controller) {
        navigator.attachController(controller)
        when (val initial = state.content) {
            is WebViewContent.Url -> controller.loadUrl(initial.url, initial.additionalHttpHeaders)
            is WebViewContent.Html -> controller.loadHtml(
                html = initial.html,
                baseUrl = initial.baseUrl,
                mimeType = initial.mimeType,
                encoding = initial.encoding,
            )
            is WebViewContent.File -> controller.loadFile(initial.path)
        }
        onCreated?.invoke()
        onDispose {
            navigator.detachController(controller)
            onDispose?.invoke()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(state.settings.backgroundColorArgb)),
        contentAlignment = Alignment.Center,
    ) {
        Text("Web target active: ${state.currentUrl ?: "HTML content"}")
    }
}
