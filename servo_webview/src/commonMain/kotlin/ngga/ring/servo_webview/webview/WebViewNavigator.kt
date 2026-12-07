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
 */
@Stable
class WebViewNavigator {
    @Volatile
    private var controller: WebViewPlatformController? = null
    private val lock = createWebViewLock()
    private val pendingActions = mutableListOf<(WebViewPlatformController) -> Unit>()

    fun attachController(platformController: WebViewPlatformController) {
        val queued = lock.withLock {
            controller = platformController
            if (pendingActions.isEmpty()) {
                emptyList()
            } else {
                pendingActions.toList().also { pendingActions.clear() }
            }
        }
        queued.forEach { action -> action(platformController) }
    }

    fun detachController(platformController: WebViewPlatformController) {
        lock.withLock {
            if (controller === platformController) {
                controller = null
            }
        }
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

    /** Sets the page zoom factor (clamped to `0.25f..5.0f`). */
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

    /** Evaluates JavaScript asynchronously and optionally delivers the stringified result. */
    fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)? = null) {
        dispatch { it.evaluateJavaScript(script, onResult) }
    }

    /** Alias for [evaluateJavaScript] when injecting one-shot imperative scripts. */
    fun injectScript(script: String, onResult: ((String?) -> Unit)? = null) {
        evaluateJavaScript(script, onResult)
    }

    /** Suspends until [script] finishes executing in the active document and returns its result. */
    suspend fun evaluateJavaScriptAsync(script: String): String? =
        suspendCancellableCoroutine { continuation ->
            val action: (WebViewPlatformController) -> Unit = { activeController ->
                activeController.evaluateJavaScript(script) { result ->
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }
            }
            dispatch(action)
            continuation.invokeOnCancellation {
                // Remove an action that was queued before a controller was attached.
                // Script already dispatched to an engine cannot necessarily be cancelled.
                lock.withLock { pendingActions.remove(action) }
            }
        }

    private fun dispatch(action: (WebViewPlatformController) -> Unit) {
        val active = lock.withLock {
            val current = controller
            if (current == null) {
                pendingActions.add(action)
            }
            current
        }
        active?.let(action)
    }
}

/**
 * Creates and remembers a [WebViewNavigator] instance.
 */
@Composable
fun rememberWebViewNavigator(): WebViewNavigator = remember { WebViewNavigator() }
