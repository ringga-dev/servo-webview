package ngga.ring.servo_webview.webview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import kotlin.concurrent.Volatile
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Platform-specific controller interface attached while [ServoWebView] is active in composition.
 */
interface WebViewPlatformController {
    fun loadUrl(url: String, additionalHttpHeaders: Map<String, String> = emptyMap())
    fun loadHtml(
        html: String,
        baseUrl: String? = null,
        mimeType: String = "text/html",
        encoding: String = "UTF-8",
    )
    fun loadFile(filePath: String)
    fun reload()
    fun stopLoading()
    fun goBack()
    fun goForward()
    fun setZoom(zoom: Float)
    fun scrollBy(x: Int, y: Int)
    fun scrollTo(x: Int, y: Int)
    fun addUserScript(script: WebViewUserScript)
    fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)? = null)
}

/**
 * Imperative navigation, scrolling, zoom, and script execution controller for [ServoWebView].
 *
 * Commands issued before the first controller attaches are queued and replayed
 * once on attach. After a controller has been attached and detached again,
 * commands are no longer queued (replaying a stale `loadUrl` on the next view
 * would corrupt its content); instead they are discarded, and pending
 * `evaluateJavaScript` callbacks complete with `null` so suspending callers
 * never hang after disposal.
 */
@Stable
class WebViewNavigator {
    @Volatile
    private var controller: WebViewPlatformController? = null
    private val lock = createWebViewLock()

    private class PendingAction(
        val action: (WebViewPlatformController) -> Unit,
        val onDiscard: (() -> Unit)?,
    )

    private val pendingActions = mutableListOf<PendingAction>()

    /** Guarded by [lock]. Distinguishes "never attached" (queue) from "disposed" (discard). */
    private var everAttached = false

    fun attachController(platformController: WebViewPlatformController) {
        val queued = lock.withLock {
            controller = platformController
            everAttached = true
            if (pendingActions.isEmpty()) {
                emptyList()
            } else {
                pendingActions.toList().also { pendingActions.clear() }
            }
        }
        queued.forEach { pending -> pending.action(platformController) }
    }

    fun detachController(platformController: WebViewPlatformController) {
        val discarded = lock.withLock {
            if (controller === platformController) {
                controller = null
                pendingActions.toList().also { pendingActions.clear() }
            } else {
                emptyList()
            }
        }
        discarded.forEach { pending -> pending.onDiscard?.invoke() }
    }

    /** Loads a remote, data, or custom-scheme [url]. */
    fun loadUrl(url: String, additionalHttpHeaders: Map<String, String> = emptyMap()) {
        dispatch { it.loadUrl(url, additionalHttpHeaders) }
    }

    /** Loads inline [html] markup with an optional [baseUrl]. */
    fun loadHtml(
        html: String,
        baseUrl: String? = null,
        mimeType: String = "text/html",
        encoding: String = "UTF-8",
    ) {
        dispatch { it.loadHtml(html, baseUrl, mimeType, encoding) }
    }

    /** Loads a local file from [filePath] or a `file://` URI. */
    fun loadFile(filePath: String) {
        dispatch { it.loadFile(filePath) }
    }

    /** Reloads the current document. */
    fun reload() {
        dispatch { it.reload() }
    }

    /** Stops the active page load, if supported by the underlying engine. */
    fun stopLoading() {
        dispatch { it.stopLoading() }
    }

    /** Navigates backward in session history if available. */
    fun goBack() {
        dispatch { it.goBack() }
    }

    /** Navigates forward in session history if available. */
    fun goForward() {
        dispatch { it.goForward() }
    }

    /**
     * Sets the page zoom factor (clamped to `0.25f..5.0f`).
     *
     * On web (JS/Wasm) backends this emulates Chrome page/pinch zoom: the
     * iframe layout box is shrunk by `1/zoom` and scaled back up with a CSS
     * transform, so the inner layout viewport changes and the page reflows —
     * unlike the CSS `zoom` property, which only magnifies the rendering.
     */
    
    fun setZoom(zoom: Float) {
        val clamped = zoom.clampZoom()
        dispatch { it.setZoom(clamped) }
    }

    /** Scrolls the page content by (`x`, `y`) CSS pixels relative to the current offset. */
    fun scrollBy(x: Int, y: Int) {
        dispatch { it.scrollBy(x, y) }
    }

    /** Scrolls the page content to the absolute (`x`, `y`) CSS pixel offset. */
    fun scrollTo(x: Int, y: Int) {
        dispatch { it.scrollTo(x, y) }
    }

    /** Registers a persistent [WebViewUserScript] for subsequent page loads and current document. */
    fun addUserScript(script: WebViewUserScript) {
        dispatch { it.addUserScript(script) }
    }

    /** Registers a persistent user script from raw JavaScript [source]. */
    fun addUserScript(
        source: String,
        injectionTime: ScriptInjectionTime = ScriptInjectionTime.AT_DOCUMENT_END,
    ) {
        addUserScript(WebViewUserScript(source = source, injectionTime = injectionTime))
    }

    /**
     * Evaluates JavaScript asynchronously and optionally delivers the result.
     *
     * Result format is canonical across platforms: JS strings return their
     * contents, numbers/booleans return plain text, objects/arrays return JSON
     * text, and JS `null`/`undefined`, evaluation errors, disabled JavaScript,
     * or a disposed/detached view all complete with `null`. Where the backend
     * reports an evaluation error, it is also recorded in
     * [WebViewState.lastError].
     */
    fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)? = null) {
        dispatch(
            action = { it.evaluateJavaScript(script, onResult) },
            onDiscard = { onResult?.invoke(null) },
        )
    }

    /** Alias for [evaluateJavaScript] when injecting one-shot imperative scripts. */
    fun injectScript(script: String, onResult: ((String?) -> Unit)? = null) {
        evaluateJavaScript(script, onResult)
    }

    /**
     * Suspends until [script] finishes executing in the active document and
     * returns its result in the canonical format described on
     * [evaluateJavaScript]. Resumes with `null` if the view is disposed before
     * the script can run, so callers never suspend forever.
     */
    suspend fun evaluateJavaScriptAsync(script: String): String? =
        suspendCancellableCoroutine { continuation ->
            val action: (WebViewPlatformController) -> Unit = { activeController ->
                activeController.evaluateJavaScript(script) { result ->
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }
            }
            dispatch(
                action = action,
                onDiscard = {
                    if (continuation.isActive) {
                        continuation.resume(null)
                    }
                },
            )
            continuation.invokeOnCancellation {
                // Remove an action that was queued before a controller was attached.
                // Script already dispatched to an engine cannot necessarily be cancelled.
                lock.withLock { pendingActions.removeAll { pending -> pending.action === action } }
            }
        }

    // `action` stays the last parameter so existing trailing-lambda call sites keep working.
    /**
     * Typed convenience wrappers over [evaluateJavaScriptAsync], parsing the
     * canonical result text. Each returns `null` when the evaluation result
     * is `null` or cannot be parsed into the requested type — JS values are
     * never coerced across unrelated types (e.g. `"42"` does not parse as a
     * boolean).
     */
    suspend fun evaluateJavaScriptAsString(script: String): String? =
        evaluateJavaScriptAsync(script)

    suspend fun evaluateJavaScriptAsInt(script: String): Int? =
        evaluateJavaScriptAsync(script)?.trim()?.toIntOrNull()

    suspend fun evaluateJavaScriptAsLong(script: String): Long? =
        evaluateJavaScriptAsync(script)?.trim()?.toLongOrNull()

    suspend fun evaluateJavaScriptAsDouble(script: String): Double? =
        evaluateJavaScriptAsync(script)?.trim()?.toDoubleOrNull()

    suspend fun evaluateJavaScriptAsBoolean(script: String): Boolean? =
        when (evaluateJavaScriptAsync(script)?.trim()?.lowercase()) {
            "true" -> true
            "false" -> false
            else -> null
        }

    private fun dispatch(
        onDiscard: (() -> Unit)? = null,
        action: (WebViewPlatformController) -> Unit,
    ) {
        var discardNow = false
        val active = lock.withLock {
            val current = controller
            when {
                current != null -> current
                !everAttached -> {
                    // No view has attached yet: replay on first attach.
                    pendingActions.add(PendingAction(action, onDiscard))
                    null
                }

                else -> {
                    // The previous view was disposed: drop instead of replaying
                    // stale commands onto the next view.
                    discardNow = true
                    null
                }
            }
        }
        if (discardNow) {
            onDiscard?.invoke()
        }
        active?.let(action)
    }
}

/**
 * Creates and remembers a [WebViewNavigator] instance.
 */
@Composable
fun rememberWebViewNavigator(): WebViewNavigator = remember { WebViewNavigator() }
