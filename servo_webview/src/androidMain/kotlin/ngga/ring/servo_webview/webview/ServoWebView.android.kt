package ngga.ring.servo_webview.webview

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.util.concurrent.CopyOnWriteArrayList

private const val ANDROID_BRIDGE_OBJECT = "__servoWebViewNative"
private const val BRIDGE_SHIM_SCRIPT =
    "(function(){if(!window.servoWebView){window.servoWebView={postMessage:function(m){$ANDROID_BRIDGE_OBJECT.postMessage(typeof m==='string'?m:JSON.stringify(m));}};}})();"

private class AndroidMessageBridge(
    private val mainHandler: Handler,
    private val onMessageProvider: () -> ((String) -> Unit)?,
) {
    @JavascriptInterface
    fun postMessage(message: String) {
        mainHandler.post {
            onMessageProvider()?.invoke(message)
        }
    }
}

private class AndroidWebViewController(
    private val webView: WebView,
    private val state: WebViewState,
    private val runtimeScripts: CopyOnWriteArrayList<WebViewUserScript>,
) : WebViewPlatformController {
    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        state.content = WebViewContent.Url(url, additionalHttpHeaders)
        state.lastError = null
        if (additionalHttpHeaders.isEmpty()) {
            webView.loadUrl(url)
        } else {
            webView.loadUrl(url, additionalHttpHeaders)
        }
    }

    override fun loadHtml(
        html: String,
        baseUrl: String?,
        mimeType: String,
        encoding: String,
    ) {
        state.content = WebViewContent.Html(html, baseUrl, mimeType, encoding)
        state.lastError = null
        webView.loadDataWithBaseURL(baseUrl, html, mimeType, encoding, null)
    }

    override fun loadFile(filePath: String) {
        val uri = normalizeFilePathToUri(filePath)
        state.content = WebViewContent.File(filePath)
        state.currentUrl = uri
        state.lastError = null
        webView.loadUrl(uri)
    }

    override fun reload() {
        state.lastError = null
        webView.reload()
    }

    override fun stopLoading() {
        webView.stopLoading()
    }

    override fun goBack() {
        if (webView.canGoBack()) {
            webView.goBack()
        }
    }

    override fun goForward() {
        if (webView.canGoForward()) {
            webView.goForward()
        }
    }

    override fun setZoom(zoom: Float) {
        if (!state.settings.supportZoom) return
        val clamped = zoom.clampZoom()
        state.zoom = clamped
        webView.setInitialScale((clamped * 100f).toInt().coerceAtLeast(1))
        if (state.settings.javaScriptEnabled) {
            webView.evaluateJavascript("if(document.documentElement){document.documentElement.style.zoom='$clamped';}", null)
        }
    }

    override fun scrollBy(x: Int, y: Int) {
        webView.scrollBy(x, y)
    }

    override fun scrollTo(x: Int, y: Int) {
        webView.scrollTo(x, y)
    }

    override fun addUserScript(script: WebViewUserScript) {
        runtimeScripts.add(script)
        if (state.loadingState == WebViewLoadingState.Finished && state.settings.javaScriptEnabled) {
            webView.evaluateJavascript(script.source, null)
        }
    }

    override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
        if (!state.settings.javaScriptEnabled) {
            onResult?.invoke(null)
            return
        }
        webView.evaluateJavascript(script) { value ->
            onResult?.invoke(value)
        }
    }
}

private fun ConsoleMessage.MessageLevel?.toConsoleLevel(): ConsoleLevel = when (this) {
    ConsoleMessage.MessageLevel.WARNING -> ConsoleLevel.WARN
    ConsoleMessage.MessageLevel.ERROR -> ConsoleLevel.ERROR
    ConsoleMessage.MessageLevel.DEBUG,
    ConsoleMessage.MessageLevel.TIP -> ConsoleLevel.DEBUG
    else -> ConsoleLevel.LOG
}

private fun WebView.injectScriptsFor(
    settings: WebViewSettings,
    scripts: List<WebViewUserScript>,
    timing: ScriptInjectionTime,
) {
    if (!settings.javaScriptEnabled) return
    if (settings.enableMessageBridge && timing == ScriptInjectionTime.AT_DOCUMENT_START) {
        evaluateJavascript(BRIDGE_SHIM_SCRIPT, null)
    }
    scripts
        .filter { it.injectionTime == timing }
        .forEach { userScript ->
            evaluateJavascript(userScript.source, null)
        }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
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
    val controllerHolder = remember { arrayOfNulls<AndroidWebViewController>(1) }
    val runtimeScripts = remember(state) { CopyOnWriteArrayList(state.settings.userScripts) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val currentOnMessage = rememberUpdatedState(onMessage)
    val currentOnConsole = rememberUpdatedState(onConsoleMessage)
    val currentShouldOverride = rememberUpdatedState(onShouldOverrideUrl)

    DisposableEffect(navigator, state) {
        onDispose {
            controllerHolder[0]?.let { controller ->
                navigator.detachController(controller)
            }
            controllerHolder[0] = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(state.settings.backgroundColorArgb.toInt())

                settings.apply {
                    javaScriptEnabled = state.settings.javaScriptEnabled
                    domStorageEnabled = state.settings.domStorageEnabled
                    allowFileAccess = state.settings.allowFileAccess
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = state.settings.allowUniversalAccessFromFileUrls
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = state.settings.allowUniversalAccessFromFileUrls
                    state.settings.userAgent?.let { userAgentString = it }
                    setSupportZoom(state.settings.supportZoom)
                    builtInZoomControls = state.settings.supportZoom
                    displayZoomControls = false
                    mediaPlaybackRequiresUserGesture = state.settings.mediaPlaybackRequiresUserGesture
                }

                if (state.settings.enableMessageBridge) {
                    addJavascriptInterface(
                        AndroidMessageBridge(mainHandler) { currentOnMessage.value },
                        ANDROID_BRIDGE_OBJECT,
                    )
                }

                if (state.settings.initialZoom != 1.0f && state.settings.supportZoom) {
                    setInitialScale((state.settings.initialZoom.clampZoom() * 100f).toInt().coerceAtLeast(1))
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val url = request?.url?.toString() ?: return false
                        return currentShouldOverride.value?.invoke(url) == true
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        state.loadingState = WebViewLoadingState.Loading
                        state.progress = 0.05f
                        state.lastError = null
                        if (url != null) {
                            state.currentUrl = url
                        }
                        view?.let {
                            state.canGoBack = it.canGoBack()
                            state.canGoForward = it.canGoForward()
                            it.injectScriptsFor(state.settings, runtimeScripts, ScriptInjectionTime.AT_DOCUMENT_START)
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        val keepError = state.lastError != null && state.lastError?.url == url
                        if (!keepError) {
                            state.loadingState = WebViewLoadingState.Finished
                        }
                        state.progress = 1f
                        if (url != null) {
                            state.currentUrl = url
                        }
                        view?.let {
                            state.pageTitle = it.title
                            state.canGoBack = it.canGoBack()
                            state.canGoForward = it.canGoForward()
                            it.injectScriptsFor(state.settings, runtimeScripts, ScriptInjectionTime.AT_DOCUMENT_END)
                            if (state.zoom != 1.0f && state.settings.javaScriptEnabled) {
                                it.evaluateJavascript(
                                    "if(document.documentElement){document.documentElement.style.zoom='${state.zoom}';}",
                                    null,
                                )
                            }
                        }
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        if (request?.isForMainFrame == true) {
                            state.loadingState = WebViewLoadingState.Error
                            state.lastError = WebViewError(
                                code = error?.errorCode ?: -1,
                                description = error?.description?.toString() ?: "Unknown WebView error",
                                url = request.url?.toString(),
                            )
                        }
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        state.progress = (newProgress / 100f).coerceIn(0f, 1f)
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        if (!title.isNullOrBlank()) {
                            state.pageTitle = title
                        }
                    }

                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                        val callback = currentOnConsole.value ?: return false
                        if (consoleMessage != null) {
                            callback(
                                WebViewConsoleMessage(
                                    level = consoleMessage.messageLevel().toConsoleLevel(),
                                    message = consoleMessage.message().orEmpty(),
                                ),
                            )
                        }
                        return true
                    }
                }

                val controller = AndroidWebViewController(this, state, runtimeScripts)
                controllerHolder[0] = controller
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
            }
        },
        update = { webView ->
            webView.settings.javaScriptEnabled = state.settings.javaScriptEnabled
            webView.settings.domStorageEnabled = state.settings.domStorageEnabled
            webView.settings.allowFileAccess = state.settings.allowFileAccess
            webView.settings.setSupportZoom(state.settings.supportZoom)
            webView.settings.builtInZoomControls = state.settings.supportZoom
            webView.setBackgroundColor(state.settings.backgroundColorArgb.toInt())
            state.settings.userAgent?.let {
                if (webView.settings.userAgentString != it) {
                    webView.settings.userAgentString = it
                }
            }
        },
        onRelease = { webView ->
            controllerHolder[0]?.let { navigator.detachController(it) }
            controllerHolder[0] = null
            webView.removeJavascriptInterface(ANDROID_BRIDGE_OBJECT)
            webView.stopLoading()
            webView.destroy()
            onDispose?.invoke()
        },
    )
}
