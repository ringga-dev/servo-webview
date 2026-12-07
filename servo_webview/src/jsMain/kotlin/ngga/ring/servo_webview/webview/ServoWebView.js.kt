package ngga.ring.servo_webview.webview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLIFrameElement
import org.w3c.dom.MessageEvent
import org.w3c.dom.events.Event

private const val JS_BRIDGE_SCRIPT =
    "<script>(function(){if(!window.servoWebView){window.servoWebView={postMessage:function(m){window.parent.postMessage({__servoWebViewMsg:true,payload:typeof m==='string'?m:JSON.stringify(m)},'*');}};}})();</script>"

private class JsWebViewController(
    private val state: WebViewState,
    private val iframe: HTMLIFrameElement?,
    private val runtimeScripts: MutableList<WebViewUserScript>,
) : WebViewPlatformController {
    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        state.content = WebViewContent.Url(url, additionalHttpHeaders)
        state.currentUrl = url
        state.loadingState = WebViewLoadingState.Loading
        state.progress = 0.25f
        state.lastError = null
        iframe?.removeAttribute("srcdoc")
        iframe?.src = url
    }

    override fun loadHtml(
        html: String,
        baseUrl: String?,
        mimeType: String,
        encoding: String,
    ) {
        state.content = WebViewContent.Html(html, baseUrl, mimeType, encoding)
        state.currentUrl = baseUrl
        state.loadingState = WebViewLoadingState.Loading
        state.progress = 0.25f
        state.lastError = null
        val withBase = injectBaseUrlIntoHtml(html, baseUrl, mimeType)
        val docWithBridge = if (state.settings.enableMessageBridge && mimeType.contains("html", ignoreCase = true)) {
            "$JS_BRIDGE_SCRIPT$withBase"
        } else {
            withBase
        }
        iframe?.srcdoc = docWithBridge
    }

    override fun loadFile(filePath: String) {
        val uri = normalizeFilePathToUri(filePath)
        state.content = WebViewContent.File(filePath)
        state.currentUrl = uri
        state.loadingState = WebViewLoadingState.Loading
        state.progress = 0.25f
        state.lastError = null
        iframe?.removeAttribute("srcdoc")
        iframe?.src = uri
    }

    override fun reload() {
        runCatching {
            iframe?.contentWindow?.location?.reload()
        }.onFailure {
            val current = iframe?.src
            if (!current.isNullOrBlank()) {
                iframe?.src = current
            }
        }
    }

    override fun stopLoading() {
        runCatching { iframe?.contentWindow?.stop() }
    }

    override fun goBack() {
        runCatching { iframe?.contentWindow?.history?.back() }
    }

    override fun goForward() {
        runCatching { iframe?.contentWindow?.history?.forward() }
    }

    override fun setZoom(zoom: Float) {
        if (!state.settings.supportZoom) return
        val clamped = zoom.clampZoom()
        state.zoom = clamped
        iframe?.style?.asDynamic()?.zoom = clamped.toString()
    }

    override fun scrollBy(x: Int, y: Int) {
        runCatching { iframe?.contentWindow?.scrollBy(x.toDouble(), y.toDouble()) }
    }

    override fun scrollTo(x: Int, y: Int) {
        runCatching { iframe?.contentWindow?.scrollTo(x.toDouble(), y.toDouble()) }
    }

    override fun addUserScript(script: WebViewUserScript) {
        runtimeScripts.add(script)
        if (state.loadingState == WebViewLoadingState.Finished) {
            evaluateJavaScript(script.source, null)
        }
    }

    override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
        if (!state.settings.javaScriptEnabled) {
            onResult?.invoke(null)
            return
        }
        val win = iframe?.contentWindow
        if (win == null) {
            onResult?.invoke(null)
            return
        }
        val result = runCatching {
            val evaluated = win.asDynamic().eval(script)
            evaluated?.toString()
        }.getOrNull()
        onResult?.invoke(result)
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
    val currentOnMessage = rememberUpdatedState(onMessage)
    val runtimeScripts = remember(state) { state.settings.userScripts.toMutableList() }
    val iframe = remember {
        (document.createElement("iframe") as? HTMLIFrameElement)?.apply {
            style.position = "fixed"
            style.border = "0"
            style.zIndex = "1"
            style.backgroundColor = "transparent"
        }
    }
    val controller = remember(state, iframe) { JsWebViewController(state, iframe, runtimeScripts) }

    DisposableEffect(navigator, controller) {
        val messageListener: (Event) -> Unit = { event ->
            val msgEvent = event as? MessageEvent
            val data = msgEvent?.data?.asDynamic()
            if (data != null && data.__servoWebViewMsg == true) {
                val payload = data.payload?.toString()
                if (payload != null) {
                    currentOnMessage.value?.invoke(payload)
                }
            }
        }
        val loadListener: (Event) -> Unit = {
            state.loadingState = WebViewLoadingState.Finished
            state.progress = 1f
            runCatching {
                val cw = iframe?.contentWindow
                state.pageTitle = cw?.document?.title?.takeIf { it.isNotBlank() }
                if (state.settings.javaScriptEnabled) {
                    runtimeScripts.forEach { script ->
                        cw?.asDynamic()?.eval(script.source)
                    }
                }
            }
        }

        if (iframe != null) {
            document.body?.appendChild(iframe)
            iframe.addEventListener("load", loadListener)
        }
        window.addEventListener("message", messageListener)
        navigator.attachController(controller)

        if (state.settings.initialZoom != 1.0f && state.settings.supportZoom) {
            controller.setZoom(state.settings.initialZoom)
        }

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
            window.removeEventListener("message", messageListener)
            if (iframe != null) {
                iframe.removeEventListener("load", loadListener)
                iframe.parentNode?.removeChild(iframe)
            }
            onDispose?.invoke()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(state.settings.backgroundColorArgb))
            .onGloballyPositioned { coords ->
                if (iframe != null) {
                    val dpr = window.devicePixelRatio.takeIf { it > 0.0 } ?: 1.0
                    val pos = coords.positionInWindow()
                    val size = coords.size
                    iframe.style.left = "${pos.x / dpr}px"
                    iframe.style.top = "${pos.y / dpr}px"
                    iframe.style.width = "${size.width / dpr}px"
                    iframe.style.height = "${size.height / dpr}px"
                }
            },
    )
}
