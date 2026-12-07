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
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSError
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSThread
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
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.javaScriptEnabled
import platform.darwin.NSObject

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

/** True for the URL scheme WKWebView uses for local files. */
private fun NSURL.isFileUrl(): Boolean = scheme?.equals("file", ignoreCase = true) == true

private class IosWebViewController(
    private val webView: WKWebView,
    private val state: WebViewState,
) : WebViewPlatformController {
    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        dispatchToIosMain {
            val nsUrl = NSURL.URLWithString(url) ?: run {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(-1, "Invalid URL: $url", url)
                return@dispatchToIosMain
            }
            if (!state.settings.allowFileAccess && nsUrl.isFileUrl()) {
                // App-level block for controller-originated `file://` navigation only.
                // WKWebView itself has no verified read restriction for already loaded content.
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
            state.content = WebViewContent.Html(html, baseUrl, mimeType, encoding)
            state.lastError = null
            // WKWebView.loadHTMLString renders HTML UTF-8. `mimeType`, `encoding`, and base
            // injection are not silently implemented; see remaining capability checklist.
            val nsBaseUrl = baseUrl?.let { NSURL.URLWithString(it) }
            webView.loadHTMLString(html, baseURL = nsBaseUrl)
        }
    }

    override fun loadFile(filePath: String) {
        dispatchToIosMain {
            if (!state.settings.allowFileAccess) {
                // App-level block only; WKWebView cannot restrict reads for content already loaded.
                return@dispatchToIosMain
            }
            val rawPath = if (filePath.startsWith("file://")) {
                NSURL.URLWithString(filePath)?.path ?: filePath.removePrefix("file://")
            } else {
                filePath
            }
            val fileUrl = NSURL.fileURLWithPath(rawPath)
            state.content = WebViewContent.File(filePath)
            state.currentUrl = fileUrl.absoluteString
            state.lastError = null
            val readAccessUrl = fileUrl.URLByDeletingLastPathComponent ?: fileUrl
            webView.loadFileURL(fileUrl, allowingReadAccessToURL = readAccessUrl)
        }
    }

    override fun reload() {
        dispatchToIosMain {
            state.lastError = null
            webView.reload()
        }
    }

    override fun stopLoading() {
        dispatchToIosMain { webView.stopLoading() }
    }

    override fun goBack() {
        dispatchToIosMain {
            if (webView.canGoBack) {
                webView.goBack()
            }
        }
    }

    override fun goForward() {
        dispatchToIosMain {
            if (webView.canGoForward) {
                webView.goForward()
            }
        }
    }

    override fun setZoom(zoom: Float) {
        dispatchToIosMain {
            if (!state.settings.supportZoom) return@dispatchToIosMain
            val clamped = zoom.clampZoom()
            state.zoom = clamped
            // Native document scaling only. Do not also apply CSS `zoom`, or content would scale twice.
            webView.pageZoom = clamped.toDouble()
        }
    }

    override fun scrollBy(x: Int, y: Int) {
        dispatchToIosMain {
            if (!state.settings.javaScriptEnabled) return@dispatchToIosMain
            webView.evaluateJavaScript("window.scrollBy($x,$y);", completionHandler = null)
        }
    }

    override fun scrollTo(x: Int, y: Int) {
        dispatchToIosMain {
            if (!state.settings.javaScriptEnabled) return@dispatchToIosMain
            webView.evaluateJavaScript("window.scrollTo($x,$y);", completionHandler = null)
        }
    }

    override fun addUserScript(script: WebViewUserScript) {
        dispatchToIosMain {
            webView.configuration.userContentController.addUserScript(script.toWkUserScript())
            if (state.loadingState == WebViewLoadingState.Finished && state.settings.javaScriptEnabled) {
                webView.evaluateJavaScript(script.source, completionHandler = null)
            }
        }
    }

    override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
        dispatchToIosMain {
            if (!state.settings.javaScriptEnabled) {
                onResult?.invoke(null)
                return@dispatchToIosMain
            }
            webView.evaluateJavaScript(script) { result, error ->
                if (error != null) {
                    onResult?.invoke(null)
                } else {
                    onResult?.invoke(result?.toString())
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

private class IosScriptMessageHandler(
    private val onMessageProvider: () -> ((String) -> Unit)?,
) : NSObject(), WKScriptMessageHandlerProtocol {
    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage,
    ) {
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
) : NSObject(), WKNavigationDelegateProtocol {
    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit,
    ) {
        val targetUrl = decidePolicyForNavigationAction.request.URL?.absoluteString
        val cancelled = targetUrl != null && shouldOverrideProvider()?.invoke(targetUrl) == true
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
) {
    val currentOnMessage = rememberUpdatedState(onMessage)
    val currentOnConsole = rememberUpdatedState(onConsoleMessage)
    val currentShouldOverride = rememberUpdatedState(onShouldOverrideUrl)
    val navigationDelegate = remember(state) {
        IosNavigationDelegate(state) { currentShouldOverride.value }
    }
    val messageHandler = remember(state) {
        IosScriptMessageHandler { currentOnMessage.value }
    }
    val consoleHandler = remember(state) {
        IosConsoleMessageHandler { currentOnConsole.value }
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

                val controller = IosWebViewController(this, state)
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
            controllerHolder[0]?.let { navigator.detachController(it) }
            controllerHolder[0] = null
            if (state.settings.enableMessageBridge) {
                webView.configuration.userContentController.removeScriptMessageHandlerForName(IOS_MESSAGE_HANDLER_NAME)
            }
            webView.configuration.userContentController.removeScriptMessageHandlerForName(IOS_CONSOLE_HANDLER_NAME)
            webView.stopLoading()
            webView.navigationDelegate = null
            onDispose?.invoke()
        },
        )
    }
}
