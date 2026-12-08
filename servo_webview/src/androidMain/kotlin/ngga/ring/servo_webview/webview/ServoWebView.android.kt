package ngga.ring.servo_webview.webview

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.Volatile

private const val ANDROID_BRIDGE_OBJECT = "__servoWebViewNative"

private val androidMainHandler = Handler(Looper.getMainLooper())

/** Android WebView requires all calls + rendering interactions on the UI thread. */
private fun dispatchToAndroidMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) {
        block()
    } else {
        androidMainHandler.post { block() }
    }
}
private const val BRIDGE_SHIM_SCRIPT =
    "(function(){if(!window.servoWebView){window.servoWebView={postMessage:function(m){$ANDROID_BRIDGE_OBJECT.postMessage(typeof m==='string'?m:JSON.stringify(m));}};}})();"

/** Origin matching rule that matches any origin (see WebViewCompat.addDocumentStartJavaScript rules); `"*"` is the wildcard. */
private val DOCUMENT_START_ALLOWED_ORIGINS = setOf("*")

private fun isDocumentStartScriptSupported(): Boolean =
    WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

private fun WebView.registerDocumentStartScript(source: String): ScriptHandler =
    WebViewCompat.addDocumentStartJavaScript(this, source, DOCUMENT_START_ALLOWED_ORIGINS)

private fun isWebMessageListenerSupported(): Boolean =
    WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

/**
 * Installs the host bridge via the modern origin-aware
 * [WebViewCompat.addWebMessageListener] API when available. Unlike the legacy
 * `addJavascriptInterface` fallback, the listener receives the caller frame
 * identity, so messages from subframes can be rejected (main frame only),
 * matching the iOS bridge policy. Returns false when unsupported or when
 * registration fails, in which case the caller installs the legacy bridge.
 */
private fun WebView.installMessageBridgeViaWebMessageListener(
    mainHandler: Handler,
    allowedOrigins: Set<String>,
    onMessageProvider: () -> ((String) -> Unit)?,
): Boolean {
    if (!isWebMessageListenerSupported()) return false
    return runCatching {
        WebViewCompat.addWebMessageListener(
            this,
            ANDROID_BRIDGE_OBJECT,
            allowedOrigins.ifEmpty { setOf("*") },
            object : WebViewCompat.WebMessageListener {
                override fun onPostMessage(
                    view: WebView,
                    message: WebMessageCompat,
                    sourceOrigin: Uri,
                    isMainFrame: Boolean,
                    replyProxy: JavaScriptReplyProxy,
                ) {
                    if (!isMainFrame) return
                    val payload = message.data ?: return
                    mainHandler.post { onMessageProvider()?.invoke(payload) }
                }
            },
        )
        true
    }.getOrDefault(false)
}

/** Best-effort `filename=`/`filename*=` extraction from a Content-Disposition header. */
private fun parseContentDispositionFileName(contentDisposition: String?): String? {
    val raw = contentDisposition?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val starIndex = raw.indexOf("filename*=", ignoreCase = true)
    if (starIndex >= 0) {
        val value = raw.substring(starIndex + "filename*=".length)
            .substringBefore(";")
            .trim()
            .trim('"')
        val encoded = value.substringAfter("''", missingDelimiterValue = value)
        return runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }
            .getOrDefault(encoded)
            .takeIf { it.isNotBlank() }
    }
    val plainIndex = raw.indexOf("filename=", ignoreCase = true)
    if (plainIndex >= 0) {
        val value = raw.substring(plainIndex + "filename=".length)
            .substringBefore(";")
            .trim()
            .trim('"')
        return value.takeIf { it.isNotBlank() }
    }
    return null
}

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

/**
 * Invokes the host navigation interceptor defensively: a throwing callback
 * must never crash the WebView client thread, so failures block the
 * navigation (fail closed) instead of propagating.
 */
private fun invokeShouldOverrideUrlBlocked(
    provider: () -> ((String) -> Boolean)?,
    url: String,
): Boolean = runCatching { provider()?.invoke(url) == true }.getOrDefault(true)

private class AndroidWebViewController(
    private val webView: WebView,
    private val state: WebViewState,
    private val runtimeScripts: CopyOnWriteArrayList<WebViewUserScript>,
    private val nativeDocumentStartScriptsSupported: Boolean,
    private val shouldOverrideProvider: () -> ((String) -> Boolean)?,
    private val documentStartHandles: CopyOnWriteArrayList<ScriptHandler>,
) : WebViewPlatformController {

    @Volatile
    private var closed = false

    private val pendingJsCallbacks = CopyOnWriteArrayList<(String?) -> Unit>()

    /** Marks the underlying WebView destroyed; pending JS callbacks complete with `null`. */
    fun close() {
        closed = true
        val drained = pendingJsCallbacks.toList()
        pendingJsCallbacks.clear()
        drained.forEach { callback -> runCatching { callback(null) } }
    }

    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        dispatchToAndroidMain {
            if (closed) return@dispatchToAndroidMain
            if (url.isBlank()) {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(-1, "Invalid URL: blank URL", url)
                return@dispatchToAndroidMain
            }
            if (url.startsWith("file://", ignoreCase = true) && !state.settings.allowFileAccess) {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(
                    -1,
                    "File access is disabled by WebViewSettings.allowFileAccess",
                    url,
                )
                return@dispatchToAndroidMain
            }
            if (invokeShouldOverrideUrlBlocked(shouldOverrideProvider, url)) {
                return@dispatchToAndroidMain
            }
            state.content = WebViewContent.Url(url, additionalHttpHeaders)
            state.lastError = null
            if (additionalHttpHeaders.isEmpty()) {
                webView.loadUrl(url)
            } else {
                webView.loadUrl(url, additionalHttpHeaders)
            }
        }
    }

    override fun loadHtml(
        html: String,
        baseUrl: String?,
        mimeType: String,
        encoding: String,
    ) {
        dispatchToAndroidMain {
            if (closed) return@dispatchToAndroidMain
            state.content = WebViewContent.Html(html, baseUrl, mimeType, encoding)
            state.lastError = null
            webView.loadDataWithBaseURL(baseUrl, html, mimeType, encoding, null)
        }
    }

    override fun loadFile(filePath: String) {
        dispatchToAndroidMain {
            if (closed) return@dispatchToAndroidMain
            if (filePath.isBlank()) {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(-1, "Invalid file path: blank path", filePath)
                return@dispatchToAndroidMain
            }
            if (!state.settings.allowFileAccess) {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(
                    -1,
                    "File access is disabled by WebViewSettings.allowFileAccess",
                    filePath,
                )
                return@dispatchToAndroidMain
            }
            val uri = normalizeFilePathToUri(filePath)
            if (invokeShouldOverrideUrlBlocked(shouldOverrideProvider, uri)) {
                return@dispatchToAndroidMain
            }
            state.content = WebViewContent.File(filePath)
            state.currentUrl = uri
            state.lastError = null
            webView.loadUrl(uri)
        }
    }

    override fun reload() {
        // Re-issue the load by content type: a native reload does not reliably
        // replay synthetic loads (loadDataWithBaseURL, header-bearing loadUrl).
        when (val content = state.content) {
            is WebViewContent.Url -> loadUrl(content.url, content.additionalHttpHeaders)
            is WebViewContent.Html -> loadHtml(
                html = content.html,
                baseUrl = content.baseUrl,
                mimeType = content.mimeType,
                encoding = content.encoding,
            )

            is WebViewContent.File -> loadFile(content.path)
        }
    }

    override fun stopLoading() {
        dispatchToAndroidMain {
            if (!closed) webView.stopLoading()
        }
    }

    override fun goBack() {
        dispatchToAndroidMain {
            if (!closed && webView.canGoBack()) {
                webView.goBack()
            }
        }
    }

    override fun goForward() {
        dispatchToAndroidMain {
            if (!closed && webView.canGoForward()) {
                webView.goForward()
            }
        }
    }

    override fun setZoom(zoom: Float) {
        dispatchToAndroidMain {
            if (closed) return@dispatchToAndroidMain
            if (!state.settings.supportZoom) return@dispatchToAndroidMain
            val clamped = zoom.clampZoom()
            state.zoom = clamped
            if (state.settings.javaScriptEnabled) {
                webView.evaluateJavascript("if(document.documentElement){document.documentElement.style.zoom='$clamped';}", null)
            } else {
                webView.setInitialScale((clamped * 100f).toInt().coerceAtLeast(1))
            }
        }
    }

    override fun scrollBy(x: Int, y: Int) {
        dispatchToAndroidMain {
            if (closed) return@dispatchToAndroidMain
            if (state.settings.javaScriptEnabled) {
                webView.evaluateJavascript("window.scrollBy($x,$y);", null)
            } else {
                // Keep native scrolling available when page JavaScript is disabled.
                webView.scrollBy(x, y)
            }
        }
    }

    override fun scrollTo(x: Int, y: Int) {
        dispatchToAndroidMain {
            if (closed) return@dispatchToAndroidMain
            if (state.settings.javaScriptEnabled) {
                webView.evaluateJavascript("window.scrollTo($x,$y);", null)
            } else {
                webView.scrollTo(x, y)
            }
        }
    }

    override fun addUserScript(script: WebViewUserScript) {
        dispatchToAndroidMain {
            if (closed) return@dispatchToAndroidMain
            if (runtimeScripts.contains(script)) return@dispatchToAndroidMain
            runtimeScripts.add(script)
            if (nativeDocumentStartScriptsSupported && script.injectionTime == ScriptInjectionTime.AT_DOCUMENT_START) {
                // Native document-start registration only covers documents that begin loading after this call;
                // it does not retroactively inject into the current document.
                documentStartHandles.add(webView.registerDocumentStartScript(script.source))
            }
            if (state.loadingState == WebViewLoadingState.Finished && state.settings.javaScriptEnabled) {
                webView.evaluateJavascript(script.source, null)
            }
        }
    }

    override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
        dispatchToAndroidMain {
            if (closed || !state.settings.javaScriptEnabled) {
                onResult?.invoke(null)
                return@dispatchToAndroidMain
            }
            // evaluateJavascript returns JSON-encoded text; decode it into the
            // canonical cross-platform result form (see WebViewNavigator).
            val callback: (String?) -> Unit = { rawJson ->
                onResult?.invoke(canonicalizeJsonEncodedJsResult(rawJson))
            }
            if (onResult != null) {
                pendingJsCallbacks.add(callback)
            }
            webView.evaluateJavascript(script) { value ->
                pendingJsCallbacks.remove(callback)
                callback(value)
            }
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
    nativeDocumentStartScriptsSupported: Boolean,
) {
    if (!settings.javaScriptEnabled) return
    if (timing == ScriptInjectionTime.AT_DOCUMENT_START && nativeDocumentStartScriptsSupported) {
        // Document-start scripts are already registered natively; avoid duplicate injection.
        return
    }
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
    onDownloadStart: ((WebViewDownloadStart) -> Unit)?,
) {
    val controllerHolder = remember(state, navigator) { arrayOfNulls<AndroidWebViewController>(1) }
    val disposeSignaled = remember(state, navigator) { AtomicBoolean(false) }
    val documentStartHandles = remember(state, navigator) {
        CopyOnWriteArrayList<ScriptHandler>()
    }

    // Incremented when the renderer process dies; part of the key below so the
    // native WebView is recreated (recovering from a blank/renderer-less page)
    // instead of leaving the last error as a permanent dead end.
    var rendererGeneration by remember(state, navigator) { mutableIntStateOf(0) }
    val runtimeScripts = remember(state) { CopyOnWriteArrayList(state.settings.userScripts) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val currentOnMessage = rememberUpdatedState(onMessage)
    val currentOnConsole = rememberUpdatedState(onConsoleMessage)
    val currentShouldOverride = rememberUpdatedState(onShouldOverrideUrl)
    val currentOnDownloadStart = rememberUpdatedState(onDownloadStart)

    // File chooser plumbing: the platform picker is launched through the
    // host Activity's result registry (no-op when the context is not an
    // Activity, in which case chooser requests are cancelled with a warning).
    val pendingFileChooserCallback = remember(state, navigator) {
        arrayOfNulls<ValueCallback<Array<Uri>>>(1)
    }
    val pendingFileChooserAllowMultiple = remember(state, navigator) { booleanArrayOf(false) }
    val fileChooserLauncherHolder = remember(state, navigator) {
        arrayOfNulls<ActivityResultLauncher<Array<String>>>(1)
    }
    val fileChooserActivity = LocalContext.current as? ComponentActivity
    DisposableEffect(fileChooserActivity) {
        val launcher = fileChooserActivity?.activityResultRegistry?.register(
            "ServoWebViewFileChooser-" + System.identityHashCode(pendingFileChooserCallback),
            ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            val callback = pendingFileChooserCallback[0]
            pendingFileChooserCallback[0] = null
            val result = when {
                uris.isEmpty() -> null
                pendingFileChooserAllowMultiple[0] -> uris.toTypedArray()
                else -> arrayOf(uris.first())
            }
            callback?.onReceiveValue(result)
        }
        fileChooserLauncherHolder[0] = launcher
        onDispose {
            launcher?.unregister()
            if (fileChooserLauncherHolder[0] === launcher) {
                fileChooserLauncherHolder[0] = null
            }
            pendingFileChooserCallback[0]?.onReceiveValue(null)
            pendingFileChooserCallback[0] = null
        }
    }

    DisposableEffect(navigator, state) {
        onDispose {
            controllerHolder[0]?.let { controller ->
                navigator.detachController(controller)
            }
            controllerHolder[0] = null
        }
    }

    key(state, navigator, rendererGeneration) {
        AndroidView(
            modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                val nativeDocumentStartScriptsSupported = isDocumentStartScriptSupported()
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
                    // Prefer the origin-aware WebMessageListener (main-frame
                    // messages only); fall back to the legacy JavascriptInterface
                    // bridge on older WebViews that lack the feature.
                    val installedModern = installMessageBridgeViaWebMessageListener(
                        mainHandler = mainHandler,
                        allowedOrigins = state.settings.bridgeAllowedOrigins,
                    ) {
                        currentOnMessage.value
                    }
                    if (!installedModern) {
                        addJavascriptInterface(
                            AndroidMessageBridge(mainHandler) { currentOnMessage.value },
                            ANDROID_BRIDGE_OBJECT,
                        )
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val url = request?.url?.toString() ?: return false
                        return invokeShouldOverrideUrlBlocked({ currentShouldOverride.value }, url)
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
                            it.injectScriptsFor(
                                state.settings,
                                runtimeScripts,
                                ScriptInjectionTime.AT_DOCUMENT_START,
                                nativeDocumentStartScriptsSupported,
                            )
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
                            it.injectScriptsFor(
                                state.settings,
                                runtimeScripts,
                                ScriptInjectionTime.AT_DOCUMENT_END,
                                nativeDocumentStartScriptsSupported,
                            )
                            if (state.settings.supportZoom && state.zoom != 1.0f) {
                                if (state.settings.javaScriptEnabled) {
                                    it.evaluateJavascript(
                                        "if(document.documentElement){document.documentElement.style.zoom='${state.zoom}';}",
                                        null,
                                    )
                                } else {
                                    it.setInitialScale((state.zoom * 100f).toInt().coerceAtLeast(1))
                                }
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

                    override fun onReceivedSslError(
                        view: WebView?,
                        handler: SslErrorHandler?,
                        error: SslError?,
                    ) {
                        // Never proceed(): certificate errors are fatal for the load.
                        handler?.cancel()
                        state.loadingState = WebViewLoadingState.Error
                        state.lastError = WebViewError(
                            code = -2,
                            description = "SSL certificate validation failed",
                            url = error?.url ?: view?.url,
                        )
                    }

                    override fun onReceivedHttpError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        errorResponse: android.webkit.WebResourceResponse?,
                    ) {
                        if (request?.isForMainFrame == true) {
                            val statusCode = errorResponse?.statusCode ?: -1
                            state.loadingState = WebViewLoadingState.Error
                            state.lastError = WebViewError(
                                code = statusCode,
                                description = "HTTP $statusCode for main-frame navigation",
                                url = request.url?.toString(),
                            )
                        }
                    }

                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: RenderProcessGoneDetail?,
                    ): Boolean {
                        state.loadingState = WebViewLoadingState.Error
                        state.lastError = WebViewError(
                            code = -3,
                            description = "WebView renderer process terminated",
                            url = view?.url,
                        )
                        // Recreate the native view so the user recovers instead of
                        // staring at a permanently blank page. The new instance
                        // reloads state.content (in-page navigations are not
                        // tracked by WebView, matching other backends).
                        rendererGeneration++
                        // Returning true prevents the platform from killing the host
                        // process after a renderer crash (e.g. OOM in page content).
                        return true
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

                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: Message?,
                    ): Boolean {
                        // Popup windows are unsupported: reject explicitly and
                        // report through the console callback instead of failing
                        // silently (OAuth/new-tab flows appear dead otherwise).
                        currentOnConsole.value?.invoke(
                            WebViewConsoleMessage(
                                level = ConsoleLevel.WARN,
                                message = "New-window request blocked: ServoWebView does not support popup windows",
                            ),
                        )
                        return false
                    }

                    override fun onShowFileChooser(
                        webView: WebView?,
                        filePathCallback: ValueCallback<Array<Uri>>?,
                        fileChooserParams: FileChooserParams?,
                    ): Boolean {
                        val callback = filePathCallback ?: return true
                        val launcher = fileChooserLauncherHolder[0]
                        if (launcher == null) {
                            callback.onReceiveValue(null)
                            currentOnConsole.value?.invoke(
                                WebViewConsoleMessage(
                                    level = ConsoleLevel.WARN,
                                    message = "File chooser unavailable: no host Activity result registry",
                                ),
                            )
                            return true
                        }
                        pendingFileChooserCallback[0]?.onReceiveValue(null)
                        pendingFileChooserCallback[0] = callback
                        pendingFileChooserAllowMultiple[0] =
                            fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                        val mimeTypes = fileChooserParams?.acceptTypes
                            ?.filter { it.isNotBlank() }
                            ?.toTypedArray()
                            ?.takeIf { it.isNotEmpty() }
                            ?: arrayOf("*/*")
                        runCatching { launcher.launch(mimeTypes) }.onFailure {
                            pendingFileChooserCallback[0] = null
                            callback.onReceiveValue(null)
                            currentOnConsole.value?.invoke(
                                WebViewConsoleMessage(
                                    level = ConsoleLevel.WARN,
                                    message = "File chooser failed to launch: ${it.message}",
                                ),
                            )
                        }
                        return true
                    }
                }

                setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
                    currentOnDownloadStart.value?.invoke(
                        WebViewDownloadStart(
                            url = url,
                            userAgent = userAgent,
                            contentDisposition = contentDisposition,
                            mimeType = mimeType,
                            contentLength = contentLength,
                            fileName = parseContentDispositionFileName(contentDisposition),
                        ),
                    )
                }

                if (nativeDocumentStartScriptsSupported) {
                    // Native document-start scripts must be registered before any page load begins;
                    // scripts only run in documents that begin loading after registration.
                    if (state.settings.enableMessageBridge) {
                        documentStartHandles.add(registerDocumentStartScript(BRIDGE_SHIM_SCRIPT))
                    }
                    runtimeScripts
                        .filter { it.injectionTime == ScriptInjectionTime.AT_DOCUMENT_START }
                        .forEach { userScript ->
                            documentStartHandles.add(registerDocumentStartScript(userScript.source))
                        }
                }

                val controller = AndroidWebViewController(
                    webView = this,
                    state = state,
                    runtimeScripts = runtimeScripts,
                    nativeDocumentStartScriptsSupported = nativeDocumentStartScriptsSupported,
                    shouldOverrideProvider = { currentShouldOverride.value },
                    documentStartHandles = documentStartHandles,
                )
                controllerHolder[0] = controller
                navigator.attachController(controller)

                if (!state.settings.javaScriptEnabled && state.settings.supportZoom) {
                    // setInitialScale is only honoured before the first load; calling
                    // it later (as setZoom does with JS disabled) is ignored by WebView.
                    setInitialScale(
                        (state.settings.initialZoom.clampZoom() * 100f).toInt().coerceAtLeast(1),
                    )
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
            }
        },
        update = { webView ->
            webView.settings.javaScriptEnabled = state.settings.javaScriptEnabled
            webView.settings.domStorageEnabled = state.settings.domStorageEnabled
            webView.settings.allowFileAccess = state.settings.allowFileAccess
            @Suppress("DEPRECATION")
            webView.settings.allowFileAccessFromFileURLs = state.settings.allowUniversalAccessFromFileUrls
            @Suppress("DEPRECATION")
            webView.settings.allowUniversalAccessFromFileURLs = state.settings.allowUniversalAccessFromFileUrls
            webView.settings.mediaPlaybackRequiresUserGesture = state.settings.mediaPlaybackRequiresUserGesture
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
            controllerHolder[0]?.close()
            controllerHolder[0]?.let { navigator.detachController(it) }
            controllerHolder[0] = null
            if (isWebMessageListenerSupported()) {
                runCatching {
                    WebViewCompat.removeWebMessageListener(webView, ANDROID_BRIDGE_OBJECT)
                }
            }
            webView.removeJavascriptInterface(ANDROID_BRIDGE_OBJECT)
            documentStartHandles.forEach { handle ->
                runCatching { handle.remove() }
            }
            documentStartHandles.clear()
            webView.loadUrl("about:blank")
            webView.stopLoading()
            webView.destroy()
            if (disposeSignaled.compareAndSet(false, true)) {
                onDispose?.invoke()
            }
        },
        )
    }
}
