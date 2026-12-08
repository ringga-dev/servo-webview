@file:OptIn(ExperimentalWasmJsInterop::class)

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
import kotlin.JsFun
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.ElementCreationOptions
import org.w3c.dom.HTMLIFrameElement
import org.w3c.dom.MessageEvent
import org.w3c.dom.events.Event

/**
 * Kotlin/Wasm JS iframe backend.
 *
 * This is a DOM overlay, not a Compose `rendering` backend. CSS zoom is used when
 * `supportZoom` is enabled. Cross-origin documents restrict reading/writing their
 * location/history, DOM, title, console, and evaluation; page JavaScript is controlled
 * by `javaScriptEnabled` only for iframes/documents created here, but browsers cannot
 * provide native document-start injection or navigation hooks for arbitrary documents.
 */

private const val JS_BRIDGE_BODY =
    "(function(){if(!window.servoWebView){window.servoWebView={postMessage:function(m){window.parent.postMessage({__servoWebViewMsg:true,payload:typeof m==='string'?m:JSON.stringify(m)},'*');}};}})();"

private const val JS_BRIDGE_SCRIPT = "<script>$JS_BRIDGE_BODY</script>"

private const val CONSOLE_MESSAGE_TYPE = "servoConsole"

/**
 * Console forwarding shim.
 *
 * Coverage is limited to `srcdoc` documents created by `loadHtml`, at document start,
 * and *same-origin* `loadUrl` / `loadFile` documents where best-effort injection after
 * `load` succeeds. It is not injectable into cross-origin iframe documents. Same-origin
 * `loadUrl` / `loadFile` injection happens after `load`, so output emitted before
 * injection (document-start scripts, early scripts, resource errors, etc.) cannot be
 * captured. For `loadHtml`, output before this shim inside the page is not captured.
 * Original console methods are saved per level and called with the original arguments;
 * nothing restores them because the iframe is removed on disposal.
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
                    try { parts.push(safeToString(args[i])); } catch (e2) { parts.push('[unserializable]'); }
                }
            }
            return parts.join(' ');
        }

        levels.forEach(function(lvl) {
            var orig = console[lvl];
            console[lvl] = function() {
                try {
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
    // Best effort only. Browsers throw SecurityError for cross-origin Window access
    // or eval; injection failure is swallowed. Injection after `load` cannot
    // retroactively capture document-start output.
    runCatching { evalToStringOrNull(win, CONSOLE_SHIM_SCRIPT) }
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

// Kotlin/Wasm has no `asDynamic`; small typed `@JsFun` shims isolate JS interop.

@JsFun(
    """(win, script) => {
        try {
            var r = win.eval(script);
            if (r === null || r === undefined) return null;
            var t = typeof r;
            if (t === 'string') return r;
            if (t === 'number' || t === 'boolean') return String(r);
            try {
                var s = JSON.stringify(r);
                return typeof s === 'string' ? s : String(r);
            } catch (e2) {
                return String(r);
            }
        } catch (e) {
            return null;
        }
    }""",
)
private external fun evalToStringOrNull(win: JsAny, script: String): String?

@JsFun("(data) => data != null && data.__servoWebViewMsg === true")
private external fun isServoWebViewMessage(data: JsAny?): Boolean

@JsFun("(data) => data == null ? null : (typeof data.payload === 'string' ? data.payload : null)")
private external fun servoWebViewPayload(data: JsAny?): String?

@JsFun("(data) => data != null && data.type === 'servoConsole'")
private external fun isConsoleMessage(data: JsAny?): Boolean

@JsFun("(data) => data == null ? null : (typeof data.level === 'string' ? data.level : null)")
private external fun consoleLevel(data: JsAny?): String?

@JsFun("(data) => data == null ? null : (typeof data.message === 'string' ? data.message : null)")
private external fun consoleMessageText(data: JsAny?): String?

// kotlinx-browser 0.5.0's `ElementCreationOptions(param_is)` constructor emits
// JS reading `is`, which is a reserved word. An empty `{}` is valid here because
// iframe creation needs no customized built-in `is` option.
@JsFun("() => ({})")
private external fun emptyElementCreationOptions(): ElementCreationOptions

/**
 * `onShouldOverrideUrl` checks cover programmatic navigation issued through this
 * controller: `loadUrl`, `loadFile`, and matching initial content. `loadUrl` passes
 * the URL unchanged; `loadFile` passes [normalizeFilePathToUri] output. `loadHtml`
 * renders `srcdoc`, not a navigation URL, and is not checked. Returning `true`
 * cancels before controller state or iframe navigation is changed.
 *
 * In-page navigation cannot currently be intercepted: link clicks, form submissions,
 * redirects, script-driven navigation, reload, `goBack`, `goForward`, and navigation
 * inside same-origin or cross-origin documents require native iframe navigation
 * policy. No in-page DOM interception is installed, and checking at `load` would run
 * only after navigation.
 */
private class WasmWebViewController(
    private val state: WebViewState,
    private val iframe: HTMLIFrameElement?,
    private val runtimeScripts: MutableList<WebViewUserScript>,
    private val shouldOverrideProvider: () -> ((String) -> Boolean)?,
    private val consoleProvider: () -> ((WebViewConsoleMessage) -> Unit)?,
) : WebViewPlatformController {
    // Locally tracked controller navigations. Browsers expose no canGoBack /
    // canGoForward query for iframes; this cannot see in-page navigation, redirects,
    // reloads, native `about:blank`, or cross-origin session history. `goBack` /
    // `goForward` still ask native history, but flags are best-effort only.
    private val trackedHistory = mutableListOf<String>()
    private var historyIndex: Int = -1
    private var documentStartInjectedOnCurrentDocument: Boolean = false

    fun documentStartUserScriptsInjected(): Boolean = documentStartInjectedOnCurrentDocument

    fun markDocumentLoaded() {
        documentStartInjectedOnCurrentDocument = false
    }

    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        if (url.isBlank()) {
            state.loadingState = WebViewLoadingState.Error
            state.lastError = WebViewError(-1, "Invalid URL: blank URL", url)
            return
        }
        // Programmatic navigation check. `additionalHttpHeaders` remains unapplied
        // on iframes; browsers cannot attach headers to ordinary iframe navigation.
        if (runCatching { shouldOverrideProvider()?.invoke(url) == true }.getOrDefault(true)) return
        documentStartInjectedOnCurrentDocument = false
        state.content = WebViewContent.Url(url, additionalHttpHeaders)
        state.currentUrl = url
        beginNavigation()
        iframe?.removeAttribute("srcdoc")
        iframe?.src = url
        recordNewNavigation(url)
    }

    override fun loadHtml(
        html: String,
        baseUrl: String?,
        mimeType: String,
        encoding: String,
    ) {
        state.content = WebViewContent.Html(html, baseUrl, mimeType, encoding)
        state.currentUrl = baseUrl
        beginNavigation()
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
        // `loadHtml` renders `srcdoc`, so document-start injection can be inserted
        // into the generated document. `mimeType` selects `<base>` injection checks,
        // not an arbitrary document MIME type; iframe `srcdoc` renders HTML.
        // `encoding` is accepted for API compatibility but not applied; `srcdoc`
        // contains Kotlin `String` content and no encoded byte stream. `baseUrl`
        // is implemented for HTML documents as `<base href="...">` when no explicit
        // `<base>` exists. `mimeType`, `encoding`, `additionalHttpHeaders`, and
        // arbitrary document-start injection for non-srcdoc pages are not claimed.
        val docWithScripts = if (documentStartScripts.isEmpty()) {
            withBase
        } else {
            injectScriptAtDocumentStart(withBase, documentStartScripts)
        }
        iframe?.srcdoc = docWithScripts
        documentStartInjectedOnCurrentDocument =
            runtimeScripts.any { it.injectionTime == ScriptInjectionTime.AT_DOCUMENT_START }
        recordNewNavigation("about:srcdoc")
    }

    override fun loadFile(filePath: String) {
        if (filePath.isBlank()) {
            state.loadingState = WebViewLoadingState.Error
            state.lastError = WebViewError(-1, "Invalid file path: blank path", filePath)
            return
        }
        val uri = normalizeFilePathToUri(filePath)
        if (runCatching { shouldOverrideProvider()?.invoke(uri) == true }.getOrDefault(true)) return
        documentStartInjectedOnCurrentDocument = false
        state.content = WebViewContent.File(filePath)
        state.currentUrl = uri
        beginNavigation()
        iframe?.removeAttribute("srcdoc")
        iframe?.src = uri
        recordNewNavigation(uri)
        // `file://` navigation is attempted. Actual local file access depends on
        // browser sandboxing, origin, and `file://` policy; no filesystem read is
        // performed by Kotlin.
    }

    override fun reload() {
        val frame = iframe ?: return
        val win = frame.contentWindow ?: return
        state.lastError = null
        state.loadingState = WebViewLoadingState.Loading
        state.progress = 0.25f
        runCatching { win.location.reload() }
            .onFailure {
                if (frame.hasAttribute("srcdoc")) {
                    // Best effort fallback for srcdoc documents.
                    val current = frame.srcdoc
                    frame.srcdoc = current
                } else {
                    val current = frame.src
                    if (current.isNotBlank()) {
                        frame.src = current
                    }
                }
            }
    }

    override fun stopLoading() {
        val win = iframe?.contentWindow ?: return
        runCatching { win.stop() }
    }

    override fun goBack() {
        val trackedBack = historyIndex > 0
        if (trackedBack) {
            historyIndex -= 1
            updateHistoryFlags()
            beginNavigation()
        }
        runCatching { iframe?.contentWindow?.history?.back() }
        // If no locally tracked back entry exists, native history may still move;
        // cross-origin / in-page accuracy cannot be verified. No `load` event is
        // synthesized.
    }

    override fun goForward() {
        val trackedForward = historyIndex in 0 until trackedHistory.lastIndex
        if (trackedForward) {
            historyIndex += 1
            updateHistoryFlags()
            beginNavigation()
        }
        runCatching { iframe?.contentWindow?.history?.forward() }
        // If no locally tracked forward entry exists, native history may still move;
        // cross-origin / in-page accuracy cannot be verified. No `load` event is
        // synthesized.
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
        frame.style.removeProperty("transform")
        frame.style.removeProperty("transform-origin")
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
        frame.style.setProperty("transform-origin", "0 0", "")
        frame.style.setProperty("transform", "scale($zoom)", "")
    }

    override fun setZoom(zoom: Float) {
        if (!state.settings.supportZoom) return
        val clamped = zoom.clampZoom()
        state.zoom = clamped
        applyCurrentZoom()
    }

    override fun scrollBy(x: Int, y: Int) {
        val win = iframe?.contentWindow ?: return
        runCatching { win.scrollBy(x.toDouble(), y.toDouble()) }
        // Best effort; browser cross-origin policy may reject scrolling another
        // document's window. Scrolling inside a same-origin page scrolls that page,
        // not the outer Compose canvas.
    }

    override fun scrollTo(x: Int, y: Int) {
        val win = iframe?.contentWindow ?: return
        runCatching { win.scrollTo(x.toDouble(), y.toDouble()) }
        // Best effort; browser cross-origin policy may reject scrolling another
        // document's window.
    }

    override fun addUserScript(script: WebViewUserScript) {
        if (runtimeScripts.contains(script)) return
        runtimeScripts.add(script)
        if (state.loadingState == WebViewLoadingState.Finished) {
            evaluateJavaScript(script.source, null)
        }
        // All user scripts are evaluated after `load`, not at document start. There
        // is no native per-document-start hook here; `injectionTime` cannot be
        // honored for arbitrary iframe documents. Scripts cannot enter cross-origin
        // documents. Evaluation is skipped when `javaScriptEnabled` is false.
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
        // Best-effort synchronous evaluation in the iframe's global scope. Null is
        // returned for JS null/undefined, thrown errors, serialization failures, and
        // cross-origin denial; result conversion uses JS `String(...)`. Promises are
        // not awaited. Cross-origin documents cannot be evaluated. Sandboxing blocks
        // evaluation when `javaScriptEnabled` is false.
        onResult?.invoke(evalToStringOrNull(win, script))
    }

    private fun beginNavigation() {
        state.loadingState = WebViewLoadingState.Loading
        state.progress = 0.25f
        state.lastError = null
        state.pageTitle = null
    }

    private fun recordNewNavigation(locationKey: String) {
        if (historyIndex < trackedHistory.lastIndex) {
            trackedHistory.subList(historyIndex + 1, trackedHistory.size).clear()
        }
        trackedHistory.add(locationKey)
        historyIndex = trackedHistory.lastIndex
        updateHistoryFlags()
    }

    private fun updateHistoryFlags() {
        state.canGoBack = historyIndex > 0
        state.canGoForward = historyIndex in 0 until trackedHistory.lastIndex
    }

    fun clear() {
        trackedHistory.clear()
        historyIndex = -1
        updateHistoryFlags()
        state.pageTitle = null
        state.lastError = null
        if (state.loadingState == WebViewLoadingState.Error) {
            state.loadingState = WebViewLoadingState.Idle
        }
        state.progress = if (state.loadingState == WebViewLoadingState.Finished) state.progress else 0f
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
        (document.createElement("iframe", emptyElementCreationOptions()) as? HTMLIFrameElement)?.apply {
            style.position = "fixed"
            style.border = "0"
            style.zIndex = "1"
            style.backgroundColor = "transparent"
            // `allowTransparency` is obsolete in current browsers; transparent
            // iframe CSS is applied. Page-authored document backgrounds are not
            // rewritten. No `sandbox` tokens are added except `sandbox=""` below
            // when `javaScriptEnabled` is false.
        }
    }

    val controller = remember(state, iframe) {
        WasmWebViewController(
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
                // Only accept messages emitted by this component's iframe, never
                // by other windows. `event.origin` is additionally checked against
                // `bridgeAllowedOrigins` (opaque `"null"` origins belong to
                // library-generated srcdoc documents). The bridge shim uses
                // targetOrigin `*`. Cross-origin pages inside this iframe can emit
                // matching messages when their origin is allowed; the `source`
                // check alone does not verify which document sent them.
                val originAllowed = msgEvent == null ||
                    msgEvent.origin == "null" ||
                    isOriginAllowedByRules(msgEvent.origin, state.settings.bridgeAllowedOrigins)
                if (msgEvent != null && sourceWindow != null && msgEvent.source === sourceWindow && originAllowed) {
                    if (isServoWebViewMessage(msgEvent.data)) {
                        val payload = servoWebViewPayload(msgEvent.data)
                        // Bridge output is a string (non-strings were JSON.stringify'd
                        // in-page). Ignore forged non-string payloads; do not coerce.
                        if (payload != null) {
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
            // `window.location.origin` is known; source alone is required when it is
            // not. `srcdoc`, sandboxed documents, and opaque-origin documents use
            // origin `"null"`. Cross-origin documents cannot have the shim injected
            // at document start; any console messages they can emit are only those
            // they send themselves in the shim shape, subject to these checks.
            if (msgEvent != null && sourceWindow != null && msgEvent.source === sourceWindow) {
                if (isConsoleMessage(msgEvent.data)) {
                    val rawLevel = consoleLevel(msgEvent.data)
                    val rawMessage = consoleMessageText(msgEvent.data)
                    if (rawLevel != null && rawMessage != null) {
                        val level = when (rawLevel.lowercase()) {
                            "debug" -> ConsoleLevel.DEBUG
                            "log" -> ConsoleLevel.LOG
                            "info" -> ConsoleLevel.INFO
                            "warn" -> ConsoleLevel.WARN
                            "error" -> ConsoleLevel.ERROR
                            else -> null
                        }
                        val parentOrigin = runCatching { window.location.origin }.getOrNull()
                        val eventOrigin = msgEvent.origin
                        val originAccepted = if (parentOrigin.isNullOrBlank() || parentOrigin == "null") {
                            true
                        } else if (eventOrigin.isBlank()) {
                            true
                        } else {
                            eventOrigin == "null" || eventOrigin == parentOrigin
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
            val frame = iframe
            val sourceWindow = frame?.contentWindow
            // `pageTitle` and `currentUrl` are best-effort. Reading `document` or
            // `location` on cross-origin iframes throws; title reads require a
            // readable same-origin document. `pageTitle` is null for blank,
            // unreadable, or cross-origin documents. `currentUrl` remains at the
            // last known value when no readable `location.href` is available.
            state.pageTitle = runCatching {
                sourceWindow?.document?.title?.takeIf { it.isNotBlank() }
            }.getOrNull()
            if (state.content !is WebViewContent.Html) {
                runCatching {
                    sourceWindow?.location?.href?.takeIf { it.isNotBlank() }?.let { loadedUrl ->
                        state.currentUrl = loadedUrl
                    }
                }
            }
            if (state.settings.javaScriptEnabled && sourceWindow != null) {
                if (state.settings.enableMessageBridge) {
                    // Best-effort bridge shim for same-origin documents loaded via
                    // loadUrl/loadFile (srcdoc documents already carry it).
                    runCatching { evalToStringOrNull(sourceWindow, JS_BRIDGE_BODY) }
                }
                val hadDocumentStartScripts = controller.documentStartUserScriptsInjected()
                runtimeScripts
                    .filter { script ->
                        !hadDocumentStartScripts ||
                            script.injectionTime != ScriptInjectionTime.AT_DOCUMENT_START
                    }
                    .forEach { script ->
                        runCatching { evalToStringOrNull(sourceWindow, script.source) }
                        // Errors in individual scripts are isolated; failure cannot be
                        // reported through `onResult`. Native document-start injection
                        // and per-script ordering against page scripts are unavailable
                        // outside srcdoc documents.
                    }
            }
            controller.markDocumentLoaded()
            if (currentOnConsole.value != null) {
                attemptSameOriginConsoleInjection(frame)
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
            // `error` on iframe means frame loading failed, not necessarily that
            // every in-document resource failed. HTTP error statuses and
            // cross-origin failure details may not be observable. `clearError`
            // resets `lastError` and returns `Error` to `Idle`.
        }

        if (iframe != null) {
            if (!state.settings.javaScriptEnabled) {
                // Browser-enforced sandbox; app-level eval checks alone cannot
                // disable page JavaScript. `sandbox=""` also imposes other iframe
                // restrictions (same-origin, forms, popups, etc.) in browsers.
                iframe.setAttribute("sandbox", "")
            } else {
                iframe.removeAttribute("sandbox")
            }
            document.body?.appendChild(iframe)
            iframe.addEventListener("load", loadListener)
            iframe.addEventListener("error", errorListener)
        }
        window.addEventListener("message", messageListener)
        window.addEventListener("message", consoleMessageListener)
        navigator.attachController(controller)

        if (state.settings.supportZoom) {
            controller.setZoom(state.settings.initialZoom)
        } else {
            controller.resetZoomTransform()
            // `supportZoom=false` leaves page scaling untouched and removes any
            // zoom transform left on a reused iframe; no app-level zoom is applied.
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
                iframe.remove()
                // Remove generated iframe + listeners; restore no shared JS or
                // document content. Event listeners inside a removed iframe document
                // become unreachable; nothing shared was patched.
            }
            controller.clear()
            onDispose?.invoke()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(state.settings.backgroundColorArgb))
            .onGloballyPositioned { coords ->
                val frame = iframe
                if (frame != null) {
                    val dpr = window.devicePixelRatio.takeIf { it > 0.0 } ?: 1.0
                    val pos = coords.positionInWindow()
                    val size = coords.size
                    frame.style.left = "${pos.x / dpr}px"
                    frame.style.top = "${pos.y / dpr}px"
                    controller.onContainerSizeChanged(size.width / dpr, size.height / dpr)
                }
            },
    )
}
