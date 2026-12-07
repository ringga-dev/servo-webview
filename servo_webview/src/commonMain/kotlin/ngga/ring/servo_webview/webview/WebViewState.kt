package ngga.ring.servo_webview.webview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * Observable Compose state holder for [ServoWebView].
 */
@Stable
class WebViewState(
    initialContent: WebViewContent,
    val settings: WebViewSettings = WebViewSettings(),
) {
    /** Currently requested content source. */
    var content: WebViewContent by mutableStateOf(initialContent)
        internal set

    /** Active URL of the current document, if available. */
    var currentUrl: String? by mutableStateOf(
        when (initialContent) {
            is WebViewContent.Url -> initialContent.url
            is WebViewContent.Html -> initialContent.baseUrl
            is WebViewContent.File -> normalizeFilePathToUri(initialContent.path)
        },
    )
        internal set

    /** Document `<title>` of the active page. */
    var pageTitle: String? by mutableStateOf(null)
        internal set

    /** Current navigation lifecycle state. */
    var loadingState: WebViewLoadingState by mutableStateOf(WebViewLoadingState.Idle)
        internal set

    /** Normalized load progress in `0f..1f`. */
    var progress: Float by mutableFloatStateOf(0f)
        internal set

    /** Active page zoom factor (`1.0f` = 100%). */
    var zoom: Float by mutableFloatStateOf(
        if (settings.supportZoom) settings.initialZoom.clampZoom() else 1.0f,
    )
        internal set

    /** Whether backward history navigation is available. */
    var canGoBack: Boolean by mutableStateOf(false)
        internal set

    /** Whether forward history navigation is available. */
    var canGoForward: Boolean by mutableStateOf(false)
        internal set

    /** Last error reported by the active engine, or `null` if none. */
    var lastError: WebViewError? by mutableStateOf(null)
        internal set

    /** Convenience flag equal to `loadingState == WebViewLoadingState.Loading`. */
    val isLoading: Boolean
        get() = loadingState == WebViewLoadingState.Loading

    /** Platform engine backing this [WebViewState]. */
    val engineType: WebEngineType = currentWebEngineType()

    /** Human-readable name of the active engine. */
    val engineName: String = currentWebEngineName()

    /** Clears the last recorded error and returns an errored view to [WebViewLoadingState.Idle]. */
    fun clearError() {
        lastError = null
        if (loadingState == WebViewLoadingState.Error) {
            loadingState = WebViewLoadingState.Idle
        }
    }
}

/**
 * Creates and remembers a [WebViewState] initialized to load [url].
 */
@Composable
fun rememberWebViewState(
    url: String,
    additionalHttpHeaders: Map<String, String> = emptyMap(),
    settings: WebViewSettings = WebViewSettings(),
): WebViewState = remember(url, additionalHttpHeaders, settings) {
    WebViewState(
        initialContent = WebViewContent.Url(
            url = url,
            additionalHttpHeaders = additionalHttpHeaders,
        ),
        settings = settings,
    )
}

/**
 * Creates and remembers a [WebViewState] initialized to render inline [html].
 */
@Composable
fun rememberWebViewStateWithHtml(
    html: String,
    baseUrl: String? = null,
    mimeType: String = "text/html",
    encoding: String = "UTF-8",
    settings: WebViewSettings = WebViewSettings(),
): WebViewState = remember(html, baseUrl, mimeType, encoding, settings) {
    WebViewState(
        initialContent = WebViewContent.Html(
            html = html,
            baseUrl = baseUrl,
            mimeType = mimeType,
            encoding = encoding,
        ),
        settings = settings,
    )
}

/**
 * Creates and remembers a [WebViewState] initialized to load a local file [filePath] or `file://` URI.
 */
@Composable
fun rememberWebViewStateWithFile(
    filePath: String,
    settings: WebViewSettings = WebViewSettings(),
): WebViewState = remember(filePath, settings) {
    WebViewState(
        initialContent = WebViewContent.File(path = filePath),
        settings = settings,
    )
}
