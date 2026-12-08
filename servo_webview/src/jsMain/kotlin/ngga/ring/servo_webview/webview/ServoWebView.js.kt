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

private const val JS_BRIDGE_BODY =
    "(function(){if(!window.servoWebView){window.servoWebView={postMessage:function(m){window.parent.postMessage({__servoWebViewMsg:true,payload:typeof m==='string'?m:JSON.stringify(m)},'*');}};}})();"

private const val JS_BRIDGE_SCRIPT = "<script>$JS_BRIDGE_BODY</script>"

/**
 * Canonical JS result conversion used by `evaluateJavaScript`:
 * string → contents, number/boolean → plain text, object/array → JSON text,
 * null/undefined → Kotlin `null`. Never `String(object)`, which would
 * produce the useless `"[object Object]"`.
 */
private fun canonicalJsEvalResult(value: dynamic): String? =
    js("""(function(v){if(v===null||v===undefined)return null;var t=typeof v;if(t==='string')return v;if(t==='number'||t==='boolean')return String(v);try{var s=JSON.stringify(v);return typeof s==='string'?s:String(v);}catch(e){return String(v);}})(value)""")?.toString()

private const val CONSOLE_MESSAGE_TYPE = "servoConsole"

/**
 * Console forwarding shim for documents where we can run script at document start.
 *
 * Coverage is limited to `srcdoc` documents created by `loadHtml` and *same-origin*
 * `loadUrl` documents where best-effort injection succeeds. It is not injectable into
 * cross-origin iframe documents, and same-origin `loadUrl` injection happens after
 * `load`, so console output emitted before injection (document-start scripts, early
 * scripts, resource errors, etc.) cannot be captured. Original console methods are
 * saved per level and called with the original arguments; nothing restores them because
 * the iframe is removed on disposal.
 */
private val CONSOLE_SHIM_SCRIPT =
    """
    (function() {
        if (window.__servoConsoleHooked) return;
        window.__servoConsoleHooked = true;

        var levels = ['debug', 'log', 'info', 'warn', 'error'];

        function safeToString(a) {
            try {
                var s = String(a);
                if (s) return s;
            } catch (e1) {}
            try {
                var tag = Object.prototype.toString.call(a);
                if (tag) return tag;
            } catch (e2) {}
            return '[unserializable]';
        }

        function stringifyArg(a) {
            if (typeof a === 'string') return a;
            if (typeof a === 'undefined') return 'undefined';
            if (a === null) return 'null';
            if (typeof a === 'number' || typeof a === 'boolean') return String(a);
            if (typeof a === 'bigint') return safeToString(a);
            if (typeof a === 'symbol' || typeof a === 'function') return safeToString(a);
            try {
                var s = JSON.stringify(a);
                if (typeof s === 'string') return s;
            } catch (e) {}
            return safeToString(a);
        }

        function renderArgs(args) {
            var parts = [];
            for (var i = 0; i < args.length; i++) {
                try {
                    parts.push(stringifyArg(args[i]));
                } catch (e) {
                    // Convert only this argument; a bad argument must not suppress others.
                    try { parts.push(safeToString(args[i])); } catch (e2) { parts.push('[unserializable]'); }
                }
            }
            return parts.join(' ');
        }

        levels.forEach(function(lvl) {
            var orig = console[lvl];
            console[lvl] = function() {
                try {
                    // `targetOrigin` is '*' (as in JS_BRIDGE); app-side checks event.source,
                    // and event.origin additionally when the parent origin is known.
                    window.parent.postMessage({
                        type: '$CONSOLE_MESSAGE_TYPE',
                        level: lvl,
                        message: renderArgs(arguments)
                    }, '*');
                } catch (e) {}
                if (orig) return orig.apply(console, arguments);
            };
        });
    })();
    """.trimIndent()

private val CONSOLE_SHIM_SCRIPT_TAG = "<script>$CONSOLE_SHIM_SCRIPT</script>"

private val HTML_DOCTYPE_AT_START_REGEX =
    Regex("""^(\s*<!DOCTYPE\b[^>]*>)""", RegexOption.IGNORE_CASE)

private fun attemptSameOriginConsoleInjection(iframe: HTMLIFrameElement?) {
    val win = iframe?.contentWindow ?: return
    // Best effort only. Browsers throw SecurityError when `eval` is called on a
    // cross-origin Window; that (and any other injection failure) is swallowed.
    // Same-origin injection after `load` cannot retroactively capture document-start
    // output. A conditional `load` hook alone does not provide document-start coverage;
    // arbitrary pages require native document-start script injection / navigation hooks.
    runCatching { win.asDynamic().eval(CONSOLE_SHIM_SCRIPT) }
}

private val SCRIPT_CLOSING_TAG_REGEX = Regex("""</script""", RegexOption.IGNORE_CASE)

private fun userScriptTag(source: String): String =
    "<script>${SCRIPT_CLOSING_TAG_REGEX.replace(source, "<\\/script")}</script>"

private fun injectScriptAtDocumentStart(html: String, scriptTag: String): String {
    val leadingDoctype = HTML_DOCTYPE_AT_START_REGEX.find(html)
    if (leadingDoctype == null) {
        return scriptTag + html
    }
    val insertAt = leadingDoctype.range.last + 1
    return buildString(html.length + scriptTag.length) {
        append(html, 0, insertAt)
        append(scriptTag)
        append(html, insertAt, html.length)
    }
}

/**
 * `onShouldOverrideUrl` is provided reactively as [shouldOverrideProvider].
 *
 * Checks here cover programmatic navigation issued through this controller: `loadUrl` and
 * `loadFile` (including initial content routed to them). `loadUrl` passes the URL unchanged;
 * `loadFile` passes [normalizeFilePathToUri] output. `loadHtml` renders `srcdoc`, not a
 * navigation URL, and is not checked. Returning `true` cancels before any controller state
 * or iframe navigation is changed.
 *
 * In-page navigation cannot currently be safely intercepted: link clicks, form submissions,
 * redirects, script-driven navigation, reload, `goBack`, `goForward`, and navigations inside
 * same-origin or cross-origin documents require native iframe navigation policy. No in-page
 * DOM interception is installed, and checking at `load` would run only after navigation.
 */
private class JsWebViewController(
    private val state: WebViewState,
    private val iframe: HTMLIFrameElement?,
    private val runtimeScripts: MutableList<WebViewUserScript>,
    private val shouldOverrideProvider: () -> ((String) -> Boolean)?,
    private val consoleProvider: () -> ((WebViewConsoleMessage) -> Unit)?,
) : WebViewPlatformController {
    private var documentStartInjectedOnCurrentDocument: Boolean = false

    fun documentStartUserScriptsInjected(): Boolean = documentStartInjectedOnCurrentDocument

    /** Resets per-document injection tracking once a document finished loading. */
    fun markDocumentLoaded() {
        documentStartInjectedOnCurrentDocument = false
    }

    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        if (url.isBlank()) {
            state.loadingState = WebViewLoadingState.Error
            state.lastError = WebViewError(-1, "Invalid URL: blank URL", url)
            return
        }
        // Programmatic navigation check. `additionalHttpHeaders` remains unapplied on iframes.
        if (runCatching { shouldOverrideProvider()?.invoke(url) == true }.getOrDefault(true)) return
        state.content = WebViewContent.Url(url, additionalHttpHeaders)
        state.currentUrl = url
        state.loadingState = WebViewLoadingState.Loading
        state.progress = 0.25f
        state.lastError = null
        iframe?.removeAttribute("srcdoc")
        iframe?.src = url
        documentStartInjectedOnCurrentDocument = false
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
        val consoleShimEnabled = consoleProvider() != null
        val bridgeEnabled = state.settings.enableMessageBridge && mimeType.contains("html", ignoreCase = true)
        val documentStartScripts = buildString {
            if (consoleShimEnabled) append(CONSOLE_SHIM_SCRIPT_TAG)
            if (bridgeEnabled) append(JS_BRIDGE_SCRIPT)
            runtimeScripts
                .filter { it.injectionTime == ScriptInjectionTime.AT_DOCUMENT_START }
                .forEach { append(userScriptTag(it.source)) }
        }
        // `loadHtml` renders `srcdoc`, so we control document-start injection.
        // Console shim injection is conditional only on `onConsoleMessage`; existing
        // base-URL injection and message-bridge conditions are otherwise preserved.
        val docWithScripts = if (documentStartScripts.isEmpty()) {
            withBase
        } else {
            injectScriptAtDocumentStart(withBase, documentStartScripts)
        }
        iframe?.srcdoc = docWithScripts
        documentStartInjectedOnCurrentDocument =
            runtimeScripts.any { it.injectionTime == ScriptInjectionTime.AT_DOCUMENT_START }
    }

    override fun loadFile(filePath: String) {
        if (filePath.isBlank()) {
            state.loadingState = WebViewLoadingState.Error
            state.lastError = WebViewError(-1, "Invalid file path: blank path", filePath)
            return
        }
        val uri = normalizeFilePathToUri(filePath)
        // `onShouldOverrideUrl` receives the normalized `file://` URI for `loadFile`.
        if (runCatching { shouldOverrideProvider()?.invoke(uri) == true }.getOrDefault(true)) return
        state.content = WebViewContent.File(filePath)
        state.currentUrl = uri
        state.loadingState = WebViewLoadingState.Loading
        state.progress = 0.25f
        state.lastError = null
        iframe?.removeAttribute("srcdoc")
        iframe?.src = uri
        documentStartInjectedOnCurrentDocument = false
    }

    override fun reload() {
        state.loadingState = WebViewLoadingState.Loading
        state.progress = 0.25f
        state.lastError = null
        runCatching {
            iframe?.contentWindow?.location?.reload()
        }.onFailure {
            val frame = iframe
            if (frame != null && frame.hasAttribute("srcdoc")) {
                // Reassigning srcdoc forces a reload of synthetic HTML content.
                frame.srcdoc = frame.srcdoc
            } else {
                val current = frame?.src
                if (!current.isNullOrBlank()) {
                    frame.src = current
                }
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

    // Container (layout) size in CSS pixels, reported by the Compose host.
    // Zooming shrinks the iframe layout box by 1/zoom and scales it back up
    // visually, so the inner page's layout viewport changes exactly like
    // Chrome page/pinch zoom (reflow, media queries) instead of merely
    // magnifying the rendered result via the CSS `zoom` property.
    private var baseWidthPx: Double = 0.0
    private var baseHeightPx: Double = 0.0

    fun onContainerSizeChanged(widthPx: Double, heightPx: Double) {
        baseWidthPx = widthPx
        baseHeightPx = heightPx
        applyCurrentZoom()
    }

    fun resetZoomTransform() {
        val frame = iframe ?: return
        frame.style.asDynamic().transform = ""
        frame.style.asDynamic().transformOrigin = ""
        if (baseWidthPx > 0.0 && baseHeightPx > 0.0) {
            frame.style.width = "${baseWidthPx}px"
            frame.style.height = "${baseHeightPx}px"
        }
    }

    private fun applyCurrentZoom() {
        val frame = iframe ?: return
        if (baseWidthPx <= 0.0 || baseHeightPx <= 0.0) return
        val zoom = state.zoom.clampZoom()
        if (zoom == 1.0f) {
            resetZoomTransform()
            return
        }
        frame.style.width = "${baseWidthPx / zoom}px"
        frame.style.height = "${baseHeightPx / zoom}px"
        frame.style.asDynamic().transformOrigin = "0 0"
        frame.style.asDynamic().transform = "scale($zoom)"
    }

    override fun setZoom(zoom: Float) {
        if (!state.settings.supportZoom) return
        val clamped = zoom.clampZoom()
        state.zoom = clamped
        applyCurrentZoom()
    }

    override fun scrollBy(x: Int, y: Int) {
        runCatching { iframe?.contentWindow?.scrollBy(x.toDouble(), y.toDouble()) }
    }

    override fun scrollTo(x: Int, y: Int) {
        runCatching { iframe?.contentWindow?.scrollTo(x.toDouble(), y.toDouble()) }
    }

    override fun addUserScript(script: WebViewUserScript) {
        if (runtimeScripts.contains(script)) return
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
            canonicalJsEvalResult(evaluated)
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
    onDownloadStart: ((WebViewDownloadStart) -> Unit)?,
) {
    // NOTE: `onDownloadStart` is accepted for API parity but never invoked on
    // web backends: browsers do not expose iframe download interception.
    val currentOnMessage = rememberUpdatedState(onMessage)
    val currentOnConsole = rememberUpdatedState(onConsoleMessage)
    val currentOnShouldOverride = rememberUpdatedState(onShouldOverrideUrl)
    val runtimeScripts = remember(state) { state.settings.userScripts.toMutableList() }
    val iframe = remember {
        (document.createElement("iframe") as? HTMLIFrameElement)?.apply {
            style.position = "fixed"
            style.border = "0"
            style.zIndex = "1"
            style.backgroundColor = "transparent"
        }
    }
    val controller = remember(state, iframe) {
        JsWebViewController(
            state = state,
            iframe = iframe,
            runtimeScripts = runtimeScripts,
            shouldOverrideProvider = { currentOnShouldOverride.value },
            consoleProvider = { currentOnConsole.value },
        )
    }

    DisposableEffect(navigator, controller) {
        val messageListener: (Event) -> Unit = { event ->
            if (state.settings.enableMessageBridge) {
                val msgEvent = event as? MessageEvent
                val sourceWindow = iframe?.contentWindow
                // Only accept messages emitted by this component's iframe, never by other windows.
                // Opaque ("null") origins belong to library-generated srcdoc documents.
                val originAllowed = msgEvent == null ||
                    msgEvent.origin == "null" ||
                    isOriginAllowedByRules(msgEvent.origin, state.settings.bridgeAllowedOrigins)
                if (msgEvent != null && sourceWindow != null && msgEvent.source === sourceWindow && originAllowed) {
                    val data = msgEvent.data?.asDynamic()
                    if (data != null && data.__servoWebViewMsg == true) {
                        val payload = data.payload
                        // Bridge output is a string (non-strings were JSON.stringify'd in-page).
                        // Ignore forged non-string payloads instead of coercing with toString().
                        if (payload is String) {
                            currentOnMessage.value?.invoke(payload)
                        }
                    }
                }
            }
        }
        val consoleMessageListener: (Event) -> Unit = { event ->
            val msgEvent = event as? MessageEvent
            val sourceWindow = iframe?.contentWindow
            // Source check is mandatory. `event.origin` is checked in addition when
            // `window.location.origin` is known; source alone is required when it is not.
            if (msgEvent != null && sourceWindow != null && msgEvent.source === sourceWindow) {
                val data = msgEvent.data?.asDynamic()
                if (data != null && data.type == CONSOLE_MESSAGE_TYPE) {
                    val rawLevel = data.level
                    val rawMessage = data.message
                    if (rawLevel is String && rawMessage is String) {
                        val level = when (rawLevel.lowercase()) {
                            "debug" -> ConsoleLevel.DEBUG
                            "log" -> ConsoleLevel.LOG
                            "info" -> ConsoleLevel.INFO
                            "warn" -> ConsoleLevel.WARN
                            "error" -> ConsoleLevel.ERROR
                            else -> null
                        }
                        val parentOrigin = runCatching { window.location.origin }.getOrNull()
                        val originAccepted = if (parentOrigin.isNullOrBlank() || parentOrigin == "null") {
                            true
                        } else if (msgEvent.origin.isNullOrBlank()) {
                            // No event-origin information; the mandatory source check still applies.
                            true
                        } else {
                            // `srcdoc`, sandboxed documents, and opaque-origin documents use "null".
                            msgEvent.origin == "null" || msgEvent.origin == parentOrigin
                        }
                        if (level != null && originAccepted) {
                            currentOnConsole.value?.invoke(
                                WebViewConsoleMessage(level = level, message = rawMessage),
                            )
                        }
                    }
                }
            }
        }
        val loadListener: (Event) -> Unit = {
            state.loadingState = WebViewLoadingState.Finished
            state.progress = 1f
            state.lastError = null
            val cw = iframe?.contentWindow
            // Each same-origin read is isolated: a cross-origin title/location
            // access must not skip the remaining setup (scripts, bridge shim).
            runCatching { cw?.document?.title?.takeIf { it.isNotBlank() } }
                .getOrNull()
                ?.let { title -> state.pageTitle = title }
            runCatching { cw?.location?.href?.takeIf { it.isNotBlank() } }
                .getOrNull()
                ?.let { href -> state.currentUrl = href }
            if (state.settings.javaScriptEnabled) {
                if (state.settings.enableMessageBridge) {
                    // Best-effort bridge shim for same-origin documents loaded via
                    // loadUrl (srcdoc documents already carry it at document start).
                    // Cross-origin documents cannot be bridged by an iframe host.
                    runCatching { cw?.asDynamic()?.eval(JS_BRIDGE_BODY) }
                }
                val hadDocumentStartScripts = controller.documentStartUserScriptsInjected()
                runtimeScripts
                    .filter { script ->
                        !hadDocumentStartScripts ||
                            script.injectionTime != ScriptInjectionTime.AT_DOCUMENT_START
                    }
                    .forEach { script ->
                        runCatching { cw?.asDynamic()?.eval(script.source) }
                    }
            }
            controller.markDocumentLoaded()
            if (currentOnConsole.value != null) {
                attemptSameOriginConsoleInjection(iframe)
            }
        }
        val errorListener: (Event) -> Unit = {
            state.loadingState = WebViewLoadingState.Error
            state.progress = 1f
            state.lastError = WebViewError(
                code = -1,
                description = "Unable to load content in iframe",
                url = state.currentUrl,
            )
        }

        if (iframe != null) {
            if (!state.settings.javaScriptEnabled) {
                // Browser-enforced sandbox; app-level eval checks alone cannot disable page JS.
                iframe.setAttribute("sandbox", "")
            } else {
                iframe.removeAttribute("sandbox")
            }
            if (!state.settings.supportZoom) {
                // A reused iframe may still carry a zoom transform from a previous state.
                controller.resetZoomTransform()
            }
            document.body?.appendChild(iframe)
            iframe.addEventListener("load", loadListener)
            iframe.addEventListener("error", errorListener)
        }
        window.addEventListener("message", messageListener)
        window.addEventListener("message", consoleMessageListener)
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
        if (iframe != null) {
            onCreated?.invoke()
        } else {
            state.loadingState = WebViewLoadingState.Error
            state.lastError = WebViewError(
                code = -1,
                description = "Failed to create iframe element",
                url = state.currentUrl,
            )
        }

        onDispose {
            navigator.detachController(controller)
            window.removeEventListener("message", messageListener)
            window.removeEventListener("message", consoleMessageListener)
            if (iframe != null) {
                iframe.removeEventListener("load", loadListener)
                iframe.removeEventListener("error", errorListener)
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
                    controller.onContainerSizeChanged(size.width / dpr, size.height / dpr)
                }
            },
    )
}
