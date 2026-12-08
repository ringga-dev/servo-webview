@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package ngga.ring.servo_webview.webview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.readValue
import kotlinx.cinterop.toKString
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSArray
import platform.Foundation.NSDictionary
import platform.Foundation.NSError
import platform.Foundation.NSNull
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSNumber
import platform.Foundation.NSThread
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.setValue
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.UIKit.UIColor
import platform.WebKit.WKAudiovisualMediaTypeAll
import platform.WebKit.WKAudiovisualMediaTypeNone
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKFrameInfo
import platform.WebKit.WKNavigationResponsePolicy
import platform.WebKit.WKUIDelegateProtocol
import platform.WebKit.WKWindowFeatures
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.javaScriptEnabled
import platform.darwin.NSObject
import kotlin.concurrent.Volatile

private const val IOS_MESSAGE_HANDLER_NAME = "servoWebView"
private const val IOS_CONSOLE_HANDLER_NAME = "servoConsole"

private const val IOS_BRIDGE_SCRIPT =
    "(function(){if(!window.servoWebView){window.servoWebView={postMessage:function(m){window.webkit.messageHandlers.$IOS_MESSAGE_HANDLER_NAME.postMessage(typeof m==='string'?m:JSON.stringify(m));}};}})();"

private const val IOS_CONSOLE_SHIM_SCRIPT = """
(function() {
    if (window.__servoConsoleHooked) return;
    window.__servoConsoleHooked = true;
    var levels = ['debug', 'log', 'info', 'warn', 'error'];
    function safeToString(a) {
        try { return String(a); } catch (e1) {}
        try { return Object.prototype.toString.call(a); } catch (e2) {}
        return '[unserializable]';
    }
    function stringifyArg(a) {
        if (typeof a === 'string') return a;
        if (typeof a === 'undefined') return 'undefined';
        if (a === null) return 'null';
        if (typeof a === 'number' || typeof a === 'boolean') return String(a);
        if (typeof a === 'bigint' || typeof a === 'symbol' || typeof a === 'function') return safeToString(a);
        try { var s = JSON.stringify(a); if (typeof s === 'string') return s; } catch (e) {}
        return safeToString(a);
    }
    function renderArgs(args) {
        var parts = [];
        for (var i = 0; i < args.length; i++) {
            try { parts.push(stringifyArg(args[i])); }
            catch (e) { try { parts.push(safeToString(args[i])); } catch (e2) { parts.push('[unserializable]'); } }
        }
        return parts.join(' ');
    }
    levels.forEach(function(lvl) {
        var orig = console[lvl];
        console[lvl] = function() {
            try {
                window.webkit.messageHandlers.$IOS_CONSOLE_HANDLER_NAME.postMessage(lvl + '|' + renderArgs(arguments));
            } catch (e) {}
            if (orig) return orig.apply(console, arguments);
        };
    });
})();
"""

/** WKWebView + Compose rendering interactions must be performed on iOS main thread. */
private fun dispatchToIosMain(block: () -> Unit) {
    if (NSThread.isMainThread()) {
        block()
    } else {
        dispatch_async(dispatch_get_main_queue()) { block() }
    }
}

private fun Long.toUiColor(): UIColor {
    val a = ((this ushr 24) and 0xFF) / 255.0
    val r = ((this ushr 16) and 0xFF) / 255.0
    val g = ((this ushr 8) and 0xFF) / 255.0
    val b = (this and 0xFF) / 255.0
    return UIColor.colorWithRed(red = r, green = g, blue = b, alpha = a)
}

/** Builds a base64 `data:` URL declaring the given MIME type and charset. */
private fun buildHtmlDataUrl(html: String, mimeType: String, encoding: String): String {
    val charset = encoding.ifBlank { "UTF-8" }
    val mime = mimeType.ifBlank { "text/html" }
    return "data:$mime;charset=$charset;base64,${html.encodeToByteArray().encodeBase64()}"
}

/** Standard RFC 4648 base64 encoding (with padding), implemented in pure Kotlin. */
private fun ByteArray.encodeBase64(): String {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val out = StringBuilder((size + 2) / 3 * 4)
    var i = 0
    while (i < size) {
        val b0 = this[i].toInt() and 0xFF
        val b1 = if (i + 1 < size) this[i + 1].toInt() and 0xFF else 0
        val b2 = if (i + 2 < size) this[i + 2].toInt() and 0xFF else 0
        out.append(alphabet[b0 ushr 2])
        out.append(alphabet[((b0 and 0x3) shl 4) or (b1 ushr 4)])
        out.append(if (i + 1 < size) alphabet[((b1 and 0xF) shl 2) or (b2 ushr 6)] else '=')
        out.append(if (i + 2 < size) alphabet[b2 and 0x3F] else '=')
        i += 3
    }
    return out.toString()
}

/** True for the URL scheme WKWebView uses for local files. */
private fun NSURL.isFileUrl(): Boolean = scheme?.equals("file", ignoreCase = true) == true

/**
 * Invokes the host navigation interceptor defensively: a throwing callback
 * must never crash the navigation delegate, so failures block the navigation.
 */
private fun invokeShouldOverrideUrlBlocked(
    provider: () -> ((String) -> Boolean)?,
    url: String,
): Boolean = runCatching { provider()?.invoke(url) == true }.getOrDefault(true)

/**
 * Canonical JS result form (see `WebViewNavigator.evaluateJavaScript`):
 * strings return their contents, numbers/booleans plain text, collections
 * JSON text, and null/undefined `null`. `WKWebView.evaluateJavaScript`
 * delivers bridged ObjC values, whose `toString()` is a debug description —
 * never use it directly for collections.
 */
private fun Any?.canonicalIosJsResult(): String? = when (this) {
    null, is NSNull -> null
    is String -> this
    is NSNumber -> if (objCType()?.toKString() == "c") boolValue.toString() else stringValue ?: toString()
    is NSDictionary -> iosValueToJson(this)
    is NSArray -> iosValueToJson(this)
    else -> toString()
}

private fun iosValueToJson(value: Any?): String = when (value) {
    null, is NSNull -> "null"
    is String -> value.toJsonEscaped()
    is NSNumber ->
        if (value.objCType()?.toKString() == "c") value.boolValue.toString() else value.stringValue ?: value.toString()

    // In Kotlin/Native, NSDictionary/NSArray bridge to Map/List.
    is NSDictionary -> {
        @Suppress("UNCHECKED_CAST")
        val map = value as Map<Any?, Any?>
        buildString {
            append('{')
            map.entries.forEachIndexed { index, entry ->
                if (index > 0) append(',')
                append(entry.key.toString().toJsonEscaped())
                append(':')
                append(iosValueToJson(entry.value))
            }
            append('}')
        }
    }

    is NSArray -> {
        @Suppress("UNCHECKED_CAST")
        val list = value as List<Any?>
        buildString {
            append('[')
            list.forEachIndexed { index, item ->
                if (index > 0) append(',')
                append(iosValueToJson(item))
            }
            append(']')
        }
    }

    else -> value.toString().toJsonEscaped()
}

private fun String.toJsonEscaped(): String = buildString {
    append('"')
    for (ch in this@toJsonEscaped) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (ch.code < 0x20) {
                append("\\u")
                append(ch.code.toString(16).padStart(4, '0'))
            } else {
                append(ch)
            }
        }
    }
    append('"')
}

private class IosWebViewController(
    private val webView: WKWebView,
    private val state: WebViewState,
    private val shouldOverrideProvider: () -> ((String) -> Boolean)?,
) : WebViewPlatformController {

    @Volatile
    private var closed = false

    private val pendingJsCallbacks = mutableListOf<(String?) -> Unit>()
    private val addedUserScripts = state.settings.userScripts.toMutableSet()

    /** Marks the underlying WKWebView released; pending JS callbacks complete with `null`. */
    fun close() {
        if (closed) return
        closed = true
        val drained = pendingJsCallbacks.toList()
        pendingJsCallbacks.clear()
        drained.forEach { callback -> runCatching { callback(null) } }
    }

    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        dispatchToIosMain {
            if (closed) return@dispatchToIosMain
            val nsUrl = NSURL.URLWithString(url) ?: run {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(-1, "Invalid URL: $url", url)
                return@dispatchToIosMain
            }
            if (!state.settings.allowFileAccess && nsUrl.isFileUrl()) {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(
                    -1,
                    "File access is disabled by WebViewSettings.allowFileAccess",
                    url,
                )
                return@dispatchToIosMain
            }
            if (invokeShouldOverrideUrlBlocked(shouldOverrideProvider, url)) {
                return@dispatchToIosMain
            }
            state.content = WebViewContent.Url(url, additionalHttpHeaders)
            state.lastError = null
            val request = NSMutableURLRequest.requestWithURL(nsUrl).apply {
                additionalHttpHeaders.forEach { (key, value) ->
                    setValue(value, forHTTPHeaderField = key)
                }
            }
            webView.loadRequest(request)
        }
    }

    override fun loadHtml(
        html: String,
        baseUrl: String?,
        mimeType: String,
        encoding: String,
    ) {
        dispatchToIosMain {
            if (closed) return@dispatchToIosMain
            state.content = WebViewContent.Html(html, baseUrl, mimeType, encoding)
            state.lastError = null
            val nsBaseUrl = baseUrl?.let { NSURL.URLWithString(it) }
            val isHtmlUtf8 = mimeType.contains("html", ignoreCase = true) &&
                encoding.equals("UTF-8", ignoreCase = true)
            if (isHtmlUtf8) {
                webView.loadHTMLString(html, baseURL = nsBaseUrl)
            } else {
                // loadHTMLString always renders UTF-8 HTML; other encodings and
                // MIME types go through a base64 data URL so the declared
                // charset/MIME actually applies. Relative-asset resolution
                // against baseUrl is not available on this path.
                val dataUrl = buildHtmlDataUrl(html, mimeType, encoding)
                val nsDataUrl = NSURL.URLWithString(dataUrl)
                if (nsDataUrl != null) {
                    webView.loadRequest(NSMutableURLRequest.requestWithURL(nsDataUrl))
                } else {
                    webView.loadHTMLString(html, baseURL = nsBaseUrl)
                }
            }
        }
    }

    override fun loadFile(filePath: String) {
        dispatchToIosMain {
            if (closed) return@dispatchToIosMain
            if (!state.settings.allowFileAccess) {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(
                    -1,
                    "File access is disabled by WebViewSettings.allowFileAccess",
                    filePath,
                )
                return@dispatchToIosMain
            }
            val rawPath = if (filePath.startsWith("file://")) {
                NSURL.URLWithString(filePath)?.path ?: filePath.removePrefix("file://")
            } else {
                filePath
            }
            val fileUrl = NSURL.fileURLWithPath(rawPath)
            if (invokeShouldOverrideUrlBlocked(shouldOverrideProvider, fileUrl.absoluteString ?: filePath)) {
                return@dispatchToIosMain
            }
            state.content = WebViewContent.File(filePath)
            state.currentUrl = fileUrl.absoluteString
            state.lastError = null
            // Grant read access to the file itself only, never its parent
            // directory (siblings of the file must not become page-readable).
            webView.loadFileURL(fileUrl, allowingReadAccessToURL = fileUrl)
        }
    }

    override fun reload() {
        // Re-issue by content type: WKWebView.reload() does not reliably replay
        // loadHTMLString / header-bearing requests.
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
        dispatchToIosMain {
            if (!closed) webView.stopLoading()
        }
    }

    override fun goBack() {
        dispatchToIosMain {
            if (!closed && webView.canGoBack) {
                webView.goBack()
            }
        }
    }

    override fun goForward() {
        dispatchToIosMain {
            if (!closed && webView.canGoForward) {
                webView.goForward()
            }
        }
    }

    override fun setZoom(zoom: Float) {
        dispatchToIosMain {
            if (closed) return@dispatchToIosMain
            if (!state.settings.supportZoom) return@dispatchToIosMain
            val clamped = zoom.clampZoom()
            state.zoom = clamped
            // Native document scaling only. Do not also apply CSS `zoom`, or content would scale twice.
            webView.pageZoom = clamped.toDouble()
        }
    }

    override fun scrollBy(x: Int, y: Int) {
        dispatchToIosMain {
            if (closed) return@dispatchToIosMain
            if (!state.settings.javaScriptEnabled) return@dispatchToIosMain
            webView.evaluateJavaScript("window.scrollBy($x,$y);", completionHandler = null)
        }
    }

    override fun scrollTo(x: Int, y: Int) {
        dispatchToIosMain {
            if (closed) return@dispatchToIosMain
            if (!state.settings.javaScriptEnabled) return@dispatchToIosMain
            webView.evaluateJavaScript("window.scrollTo($x,$y);", completionHandler = null)
        }
    }

    override fun addUserScript(script: WebViewUserScript) {
        dispatchToIosMain {
            if (closed) return@dispatchToIosMain
            if (!addedUserScripts.add(script)) return@dispatchToIosMain
            webView.configuration.userContentController.addUserScript(script.toWkUserScript())
            if (state.loadingState == WebViewLoadingState.Finished && state.settings.javaScriptEnabled) {
                webView.evaluateJavaScript(script.source, completionHandler = null)
            }
        }
    }

    override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
        dispatchToIosMain {
            if (closed || !state.settings.javaScriptEnabled) {
                onResult?.invoke(null)
                return@dispatchToIosMain
            }
            val callback: (String?) -> Unit = { result -> onResult?.invoke(result) }
            pendingJsCallbacks.add(callback)
            webView.evaluateJavaScript(script) { result, error ->
                pendingJsCallbacks.remove(callback)
                if (error != null) {
                    state.loadingState = WebViewLoadingState.Error
                    state.lastError = WebViewError(
                        code = -2,
                        description = error.localizedDescription,
                        url = state.currentUrl,
                    )
                    callback(null)
                } else {
                    callback(result.canonicalIosJsResult())
                }
            }
        }
    }
}

private fun WebViewUserScript.toWkUserScript(): WKUserScript {
    val wkTime = when (injectionTime) {
        ScriptInjectionTime.AT_DOCUMENT_START -> WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart
        ScriptInjectionTime.AT_DOCUMENT_END -> WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentEnd
    }
    return WKUserScript(source = source, injectionTime = wkTime, forMainFrameOnly = false)
}

/**
 * Minimal UI delegate: popup windows are rejected explicitly (and reported via
 * the console callback) instead of silently doing nothing, and JavaScript
 * dialogs are dismissed immediately so page scripts never hang awaiting a
 * completion handler that would otherwise never be called. Presenting real
 * dialogs/popups/file choosers requires host view-controller integration and
 * is intentionally out of scope for the library.
 */
private class IosUiDelegate(
    private val onConsoleProvider: () -> ((WebViewConsoleMessage) -> Unit)?,
) : NSObject(), WKUIDelegateProtocol {

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        createWebViewWithConfiguration: WKWebViewConfiguration,
        forNavigationAction: WKNavigationAction,
        windowFeatures: WKWindowFeatures,
    ): WKWebView? {
        onConsoleProvider()?.invoke(
            WebViewConsoleMessage(
                level = ConsoleLevel.WARN,
                message = "New-window request blocked: ServoWebView does not support popup windows",
            ),
        )
        return null
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        runJavaScriptAlertPanelWithMessage: String,
        initiatedByFrame: WKFrameInfo,
        completionHandler: () -> Unit,
    ) {
        onConsoleProvider()?.invoke(
            WebViewConsoleMessage(
                level = ConsoleLevel.WARN,
                message = "JavaScript alert dismissed: $runJavaScriptAlertPanelWithMessage",
            ),
        )
        completionHandler()
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        runJavaScriptConfirmPanelWithMessage: String,
        initiatedByFrame: WKFrameInfo,
        completionHandler: (Boolean) -> Unit,
    ) {
        onConsoleProvider()?.invoke(
            WebViewConsoleMessage(
                level = ConsoleLevel.WARN,
                message = "JavaScript confirm dismissed: $runJavaScriptConfirmPanelWithMessage",
            ),
        )
        completionHandler(false)
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        runJavaScriptTextInputPanelWithPrompt: String,
        defaultText: String?,
        initiatedByFrame: WKFrameInfo,
        completionHandler: (String?) -> Unit,
    ) {
        onConsoleProvider()?.invoke(
            WebViewConsoleMessage(
                level = ConsoleLevel.WARN,
                message = "JavaScript prompt dismissed: $runJavaScriptTextInputPanelWithPrompt",
            ),
        )
        completionHandler(null)
    }
}

private class IosScriptMessageHandler(
    private val onMessageProvider: () -> ((String) -> Unit)?,
    private val allowedOriginsProvider: () -> Set<String>,
) : NSObject(), WKScriptMessageHandlerProtocol {
    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage,
    ) {
        // Only the main frame may talk to the host; subframes/pages embedded by
        // the loaded document must not be able to forge host messages.
        if (!didReceiveScriptMessage.frameInfo.isMainFrame()) return
        val allowedOrigins = allowedOriginsProvider()
        if (!allowedOrigins.contains("*")) {
            val requestUrl = didReceiveScriptMessage.frameInfo.request.URL
            val origin = requestUrl?.let { url ->
                val scheme = url.scheme ?: return@let null
                val host = url.host ?: return@let null
                val port = url.port?.intValue?.toInt()
                if (port != null && port > 0) "$scheme://$host:$port" else "$scheme://$host"
            }
            if (!isOriginAllowedByRules(origin, allowedOrigins)) return
        }
        onMessageProvider()?.invoke(didReceiveScriptMessage.body.toString())
    }
}

private class IosConsoleMessageHandler(
    private val onConsoleProvider: () -> ((WebViewConsoleMessage) -> Unit)?,
) : NSObject(), WKScriptMessageHandlerProtocol {
    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage,
    ) {
        val callback = onConsoleProvider() ?: return
        val raw = didReceiveScriptMessage.body.toString()
        val sep = raw.indexOf('|')
        val levelName = if (sep > 0) raw.substring(0, sep) else "log"
        val message = if (sep > 0) raw.substring(sep + 1) else raw
        val level = when (levelName.lowercase()) {
            "debug" -> ConsoleLevel.DEBUG
            "info" -> ConsoleLevel.INFO
            "warn" -> ConsoleLevel.WARN
            "error" -> ConsoleLevel.ERROR
            else -> ConsoleLevel.LOG
        }
        callback(WebViewConsoleMessage(level = level, message = message))
    }
}

private class IosNavigationDelegate(
    private val state: WebViewState,
    private val shouldOverrideProvider: () -> ((String) -> Boolean)?,
    private val downloadProvider: () -> ((WebViewDownloadStart) -> Unit)?,
) : NSObject(), WKNavigationDelegateProtocol {
    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit,
    ) {
        val targetUrl = decidePolicyForNavigationAction.request.URL?.absoluteString
        val fileBlocked = targetUrl?.startsWith("file://", ignoreCase = true) == true &&
            !state.settings.allowFileAccess
        val cancelled = fileBlocked ||
            (targetUrl != null && invokeShouldOverrideUrlBlocked(shouldOverrideProvider, targetUrl))
        decisionHandler(
            if (cancelled) {
                WKNavigationActionPolicy.WKNavigationActionPolicyCancel
            } else {
                WKNavigationActionPolicy.WKNavigationActionPolicyAllow
            },
        )
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didStartProvisionalNavigation: WKNavigation?) {
        state.loadingState = WebViewLoadingState.Loading
        state.progress = 0.1f
        state.lastError = null
        state.currentUrl = webView.URL?.absoluteString ?: state.currentUrl
        state.canGoBack = webView.canGoBack
        state.canGoForward = webView.canGoForward
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
        val url = webView.URL?.absoluteString
        val keepError = state.lastError != null && state.lastError?.url == url
        if (!keepError) {
            state.loadingState = WebViewLoadingState.Finished
        }
        state.progress = 1f
        state.currentUrl = url ?: state.currentUrl
        state.pageTitle = webView.title
        state.canGoBack = webView.canGoBack
        state.canGoForward = webView.canGoForward
        if (state.settings.supportZoom) {
            // Reapply native zoom for newly loaded documents. No CSS `zoom`, viewport
            // injection, or JavaScript requirement; `supportZoom=false` skips this entirely.
            webView.pageZoom = state.zoom.clampZoom().toDouble()
        }
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFailNavigation: WKNavigation?,
        withError: NSError,
    ) {
        state.loadingState = WebViewLoadingState.Error
        state.lastError = WebViewError(
            code = withError.code.toInt(),
            description = withError.localizedDescription,
            url = webView.URL?.absoluteString,
        )
        state.canGoBack = webView.canGoBack
        state.canGoForward = webView.canGoForward
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFailProvisionalNavigation: WKNavigation?,
        withError: NSError,
    ) {
        state.loadingState = WebViewLoadingState.Error
        state.lastError = WebViewError(
            code = withError.code.toInt(),
            description = withError.localizedDescription,
            url = webView.URL?.absoluteString,
        )
        state.canGoBack = webView.canGoBack
        state.canGoForward = webView.canGoForward
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationResponse: WKNavigationResponse,
        decisionHandler: (WKNavigationResponsePolicy) -> Unit,
    ) {
        val response = decidePolicyForNavigationResponse.response
        val disposition = (response as? NSHTTPURLResponse)
            ?.allHeaderFields?.get("Content-Disposition") as? String
        val isAttachment = disposition?.startsWith("attachment", ignoreCase = true) == true
        if (isAttachment) {
            // Cancel the in-webview load and hand the download to the host app.
            downloadProvider()?.invoke(
                WebViewDownloadStart(
                    url = response.URL?.absoluteString.orEmpty(),
                    userAgent = null,
                    contentDisposition = disposition,
                    mimeType = response.MIMEType,
                    contentLength = response.expectedContentLength,
                    fileName = response.suggestedFilename,
                ),
            )
            decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel)
        } else {
            decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyAllow)
        }
    }

    @ObjCSignatureOverride
    override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
        state.loadingState = WebViewLoadingState.Error
        state.lastError = WebViewError(
            code = -3,
            description = "Web content process terminated",
            url = webView.URL?.absoluteString,
        )
    }
}

private fun WKUserContentController.configureScripts(
    settings: WebViewSettings,
    messageHandler: IosScriptMessageHandler,
    consoleHandler: IosConsoleMessageHandler,
) {
    if (settings.enableMessageBridge) {
        addScriptMessageHandler(messageHandler, name = IOS_MESSAGE_HANDLER_NAME)
        addUserScript(
            WKUserScript(
                source = IOS_BRIDGE_SCRIPT,
                injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
                forMainFrameOnly = false,
            ),
        )
    }
    addScriptMessageHandler(consoleHandler, name = IOS_CONSOLE_HANDLER_NAME)
    addUserScript(
        WKUserScript(
            source = IOS_CONSOLE_SHIM_SCRIPT,
            injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
            forMainFrameOnly = false,
        ),
    )
    settings.userScripts.forEach { userScript ->
        addUserScript(userScript.toWkUserScript())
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
    onDownloadStart: ((WebViewDownloadStart) -> Unit)?,
) {
    val currentOnMessage = rememberUpdatedState(onMessage)
    val currentOnConsole = rememberUpdatedState(onConsoleMessage)
    val currentShouldOverride = rememberUpdatedState(onShouldOverrideUrl)
    val currentOnDownloadStart = rememberUpdatedState(onDownloadStart)
    val navigationDelegate = remember(state) {
        IosNavigationDelegate(
            state = state,
            shouldOverrideProvider = { currentShouldOverride.value },
            downloadProvider = { currentOnDownloadStart.value },
        )
    }
    val messageHandler = remember(state) {
        IosScriptMessageHandler(
            onMessageProvider = { currentOnMessage.value },
            allowedOriginsProvider = { state.settings.bridgeAllowedOrigins },
        )
    }
    val consoleHandler = remember(state) {
        IosConsoleMessageHandler { currentOnConsole.value }
    }
    val uiDelegate = remember(state) {
        IosUiDelegate { currentOnConsole.value }
    }
    val controllerHolder = remember(state, navigator) { arrayOfNulls<IosWebViewController>(1) }

    DisposableEffect(navigator, state) {
        onDispose {
            controllerHolder[0]?.let { navigator.detachController(it) }
            controllerHolder[0] = null
        }
    }

    key(state, navigator) {
        UIKitView(
            modifier = modifier,
        factory = {
            val contentController = WKUserContentController().apply {
                configureScripts(state.settings, messageHandler, consoleHandler)
            }
            val configuration = WKWebViewConfiguration().apply {
                preferences.javaScriptEnabled = state.settings.javaScriptEnabled
                allowsInlineMediaPlayback = true
                mediaTypesRequiringUserActionForPlayback =
                    if (state.settings.mediaPlaybackRequiresUserGesture) {
                        WKAudiovisualMediaTypeAll
                    } else {
                        WKAudiovisualMediaTypeNone
                    }
                userContentController = contentController

                // domStorageEnabled: unsupported. The verified WKWebViewConfiguration.websiteDataStore
                // / WKWebsiteDataStore.defaultDataStore() / nonPersistentDataStore() choices affect
                // persistence, not whether localStorage, sessionStorage, or IndexedDB APIs are enabled.
                // No verified DOM-storage disable switch exists in the cached Kotlin/Native WebKit API.

                // allowUniversalAccessFromFileUrls: unsupported. No verified WKWebViewConfiguration
                // origin-policy switch exists; WKWebsiteDataStore does not control it. Such a setting
                // cannot be added to an already-created WKWebView after creation anyway. No-op.

                // allowFileAccess=false gates controller loadFile/loadUrl(file://) in IosWebViewController.
                // It is not a WKWebView sandbox: `allowingReadAccessToURL` on loadFileURL grants reads;
                // it cannot restrict reads, page-initiated navigation, file bases, redirects, or history.
            }
            WKWebView(frame = CGRectZero.readValue(), configuration = configuration).apply {
                val bg = state.settings.backgroundColorArgb.toUiColor()
                opaque = false
                backgroundColor = bg
                scrollView.backgroundColor = bg
                this.navigationDelegate = navigationDelegate
                this.UIDelegate = uiDelegate
                state.settings.userAgent?.let { customUserAgent = it }

                // Zoom uses WKWebView.pageZoom, never CSS `zoom`, avoiding double scaling.
                scrollView.pinchGestureRecognizer?.let { pinch ->
                    pinch.enabled = state.settings.supportZoom
                }
                // Pinch itself remains subject to document viewport permissions; no viewport
                // metadata is injected or overwritten. scrollView zoomScale / minimumZoomScale /
                // maximumZoomScale / bouncesZoom are intentionally not used for WKWebView pageZoom.
                // `state.zoom` tracks programmatic zoom; it is not synchronized with transient pinch scale.
                if (state.settings.supportZoom) {
                    pageZoom = state.zoom.clampZoom().toDouble()
                    // `state.zoom` is clamped in common; `initialZoom` can no longer bypass
                    // `supportZoom=false`, and `setZoom`/`didFinishNavigation` share clampZoom.
                }
                // With `supportZoom=false`, pageZoom is left at its newly-created default;
                // `setZoom`, `initialZoom`, `didFinishNavigation`, pinch, CSS zoom, and viewport
                // reapply are all blocked. No viewport shim is installed.

                val controller = IosWebViewController(
                    webView = this,
                    state = state,
                    shouldOverrideProvider = { currentShouldOverride.value },
                )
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
            webView.configuration.preferences.javaScriptEnabled = state.settings.javaScriptEnabled
            webView.scrollView.pinchGestureRecognizer?.let { pinch ->
                pinch.enabled = state.settings.supportZoom
            }
            if (!state.settings.supportZoom) {
                // Toggling zoom off must undo a previously applied pageZoom.
                webView.pageZoom = 1.0
            }
            val bg = state.settings.backgroundColorArgb.toUiColor()
            webView.backgroundColor = bg
            webView.scrollView.backgroundColor = bg
            state.settings.userAgent?.let {
                if (webView.customUserAgent != it) {
                    webView.customUserAgent = it
                }
            }
        },
        onRelease = { webView ->
            controllerHolder[0]?.close()
            controllerHolder[0]?.let { navigator.detachController(it) }
            controllerHolder[0] = null
            if (state.settings.enableMessageBridge) {
                webView.configuration.userContentController.removeScriptMessageHandlerForName(IOS_MESSAGE_HANDLER_NAME)
            }
            webView.configuration.userContentController.removeScriptMessageHandlerForName(IOS_CONSOLE_HANDLER_NAME)
            webView.stopLoading()
            webView.navigationDelegate = null
            webView.UIDelegate = null
            onDispose?.invoke()
        },
        )
    }
}
