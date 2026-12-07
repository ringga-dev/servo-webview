package ngga.ring.servo_webview.webview

/**
 * Identifies the underlying browser / WebView engine used by [ServoWebView] on the current target.
 */
enum class WebEngineType {
    /** Built-in Android OS `android.webkit.WebView`. */
    ANDROID_WEBVIEW,

    /** Built-in Apple iOS `WebKit.WKWebView`. */
    IOS_WKWEBVIEW,

    /** Embedded Servo browser engine on JVM desktop targets. */
    SERVO,

    /** Fallback HTML `<iframe>` integration on Kotlin/JS and Kotlin/Wasm targets. */
    WEB_IFRAME,
}

/**
 * Initial or active content loaded by [ServoWebView].
 */
sealed interface WebViewContent {
    /** Loads a remote or data URL. */
    data class Url(
        val url: String,
        val additionalHttpHeaders: Map<String, String> = emptyMap(),
    ) : WebViewContent

    /** Renders inline HTML markup with an optional [baseUrl]. */
    data class Html(
        val html: String,
        val baseUrl: String? = null,
        val mimeType: String = "text/html",
        val encoding: String = "UTF-8",
    ) : WebViewContent

    /** Loads a local file path or `file://` URI. */
    data class File(
        val path: String,
    ) : WebViewContent
}

/**
 * Controls when a [WebViewUserScript] is injected into loaded documents.
 */
enum class ScriptInjectionTime {
    AT_DOCUMENT_START,
    AT_DOCUMENT_END,
}

/**
 * JavaScript snippet automatically injected into pages loaded by [ServoWebView].
 */
data class WebViewUserScript(
    val source: String,
    val injectionTime: ScriptInjectionTime = ScriptInjectionTime.AT_DOCUMENT_END,
)

/**
 * Console log severity forwarded from the WebView engine.
 */
enum class ConsoleLevel {
    DEBUG,
    LOG,
    INFO,
    WARN,
    ERROR,
}

/**
 * Console message emitted by page JavaScript.
 */
data class WebViewConsoleMessage(
    val level: ConsoleLevel,
    val message: String,
)

/**
 * Configuration options applied when creating or updating a [ServoWebView].
 */
data class WebViewSettings(
    val javaScriptEnabled: Boolean = true,
    val domStorageEnabled: Boolean = true,
    val allowFileAccess: Boolean = true,
    val allowUniversalAccessFromFileUrls: Boolean = false,
    val userAgent: String? = null,
    val supportZoom: Boolean = true,
    val initialZoom: Float = 1.0f,
    val mediaPlaybackRequiresUserGesture: Boolean = true,
    val backgroundColorArgb: Long = 0xFFFFFFFF,
    val enableMessageBridge: Boolean = true,
    val userScripts: List<WebViewUserScript> = emptyList(),
)

/**
 * Lifecycle state of the current page load.
 */
enum class WebViewLoadingState {
    Idle,
    Loading,
    Finished,
    Error,
}

/**
 * Represents a page navigation or rendering error reported by the active engine.
 */
data class WebViewError(
    val code: Int,
    val description: String,
    val url: String? = null,
)

const val WEBVIEW_MIN_ZOOM: Float = 0.25f
const val WEBVIEW_MAX_ZOOM: Float = 5.0f

/** Clamps a zoom factor to the supported `0.25f..5.0f` range. */
fun Float.clampZoom(): Float = coerceIn(WEBVIEW_MIN_ZOOM, WEBVIEW_MAX_ZOOM)

/**
 * Normalizes a local filesystem path (Windows, POSIX, or `file://` URI) into a standard `file://` URI.
 */
fun normalizeFilePathToUri(path: String): String {
    val trimmed = path.trim()
    if (trimmed.startsWith("file://", ignoreCase = true)) {
        return trimmed
    }
    val forwardSlashes = trimmed.replace('\\', '/')
    val isWindowsDrive = forwardSlashes.length >= 2 &&
        forwardSlashes[0].isLetter() &&
        forwardSlashes[1] == ':'
    return when {
        isWindowsDrive -> "file:///$forwardSlashes"
        forwardSlashes.startsWith("/") -> "file://$forwardSlashes"
        else -> "file:///$forwardSlashes"
    }
}

/**
 * Injects a `<base href="...">` element into HTML documents when [baseUrl] is specified and no
 * explicit `<base` tag already exists, allowing relative assets/links to resolve under `data:` URLs.
 */
fun injectBaseUrlIntoHtml(
    html: String,
    baseUrl: String?,
    mimeType: String = "text/html",
): String {
    val cleanBase = baseUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return html
    if (!mimeType.contains("html", ignoreCase = true)) return html
    if (html.contains("<base", ignoreCase = true)) return html
    val escapedBase = cleanBase
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
    val baseTag = "<base href=\"$escapedBase\">"
    val headCloseIdx = html.indexOf("<head>", ignoreCase = true)
    return if (headCloseIdx >= 0) {
        val insertAt = headCloseIdx + "<head>".length
        buildString(html.length + baseTag.length) {
            append(html, 0, insertAt)
            append(baseTag)
            append(html, insertAt, html.length)
        }
    } else {
        "$baseTag$html"
    }
}

/** Platform synchronization primitive for navigator command queuing. */
internal interface WebViewLock {
    fun <T> withLock(block: () -> T): T
}

internal expect fun createWebViewLock(): WebViewLock

/** Returns the [WebEngineType] active on the current platform. */
expect fun currentWebEngineType(): WebEngineType

/** Returns a human-readable engine name for display and diagnostics. */
expect fun currentWebEngineName(): String
