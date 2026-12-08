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
 *
 * Platform support is not uniform; options a backend cannot honour are
 * documented here instead of being silently accepted everywhere:
 *
 * - `domStorageEnabled`, `allowUniversalAccessFromFileUrls`: no verified
 *   switch exists on iOS WKWebView or the JS/Wasm `<iframe>` backends. On JVM
 *   they are not enforced by the Servo engine either. Android enforces all.
 * - `javaScriptEnabled=false`: prevents host-side evaluation and user-script
 *   injection on every backend, and is browser-enforced via the iframe
 *   `sandbox` attribute on JS/Wasm. Inside the JVM Servo engine the page's
 *   own scripts may still run; treat this flag as a host-evaluation gate
 *   there, not as a sandbox.
 * - `additionalHttpHeaders` (on state/`loadUrl`): applied on Android and iOS;
 *   ignored on JVM and JS/Wasm because neither backend can attach headers to
 *   an iframe/`loadUrl` navigation (never rely on it for authentication there).
 * - `userAgent`: not applicable to sandboxed iframes on JS/Wasm.
 * - `mediaPlaybackRequiresUserGesture`: Android and iOS only.
 * - Popup windows (`target=_blank`/`window.open`), file choosers, and
 *   JavaScript dialogs are not presented by the library beyond platform
 *   defaults. On Android, file choosers open the system picker (and popup
 *   requests are rejected with a console WARN); on iOS, popup requests are
 *   rejected and JavaScript dialogs are dismissed, both reported via
 *   `onConsoleMessage` (WARN) when a console callback is registered. JS/Wasm
 *   iframes use native browser behaviour for file inputs.
 *
 * Security note on [enableMessageBridge]: when enabled, any page/frame that
 * can reach `window.servoWebView.postMessage(...)` can deliver messages to
 * the host `onMessage` callback. Only enable it for content you trust, or
 * validate payloads (and, where possible, caller origin) in the callback.
 * [bridgeAllowedOrigins] narrows accepted callers where the backend exposes
 * an origin (Android WebMessageListener, iOS main-frame request, JS/Wasm
 * `MessageEvent.origin`); it cannot be enforced on JVM or on the legacy
 * Android bridge fallback.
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
    /**
     * Origin rules for messages arriving through the message bridge.
     *
     * Supported rule forms: `"*"` (any origin, the default, preserving the
     * historical behaviour), an exact origin (`"https://example.com"`), a
     * host wildcard (`"*.example.com"`, any scheme), and a scheme-scoped host
     * wildcard (`"https://"` followed by `"*.example.com"`: subdomains of the
     * host over the given scheme). Origins are compared case-insensitively.
     *
     * Enforcement exists where the platform exposes a caller origin:
     * Android `WebMessageListener` (the legacy fallback cannot enforce),
     * iOS main-frame requests, and JS/Wasm `MessageEvent.origin` (opaque
     * `"null"` origins of library-generated `srcdoc` documents always pass).
     * The JVM backend receives no origin and therefore cannot enforce rules.
     */
    val bridgeAllowedOrigins: Set<String> = setOf("*"),
)

/**
 * A download intercepted by the host WebView, delivered to
 * `ServoWebView(onDownloadStart = ...)`.
 *
 * Fires on Android (download listener) and iOS (attachment response) when the
 * page requests a download. JVM and JS/Wasm backends cannot intercept
 * downloads, so the callback simply never fires there.
 */
data class WebViewDownloadStart(
    val url: String,
    val userAgent: String? = null,
    val contentDisposition: String? = null,
    val mimeType: String? = null,
    val contentLength: Long = -1L,
    val fileName: String? = null,
)

/**
 * Returns true when [origin] (e.g. `"https://app.example.com:8443"`) matches
 * at least one rule in [rules]; see [WebViewSettings.bridgeAllowedOrigins]
 * for the supported rule forms. A blank origin matches only `"*"`.
 */
internal fun isOriginAllowedByRules(origin: String?, rules: Set<String>): Boolean {
    if (rules.isEmpty()) return false
    if (rules.contains("*")) return true
    val normalizedOrigin = origin?.trim()?.lowercase()?.removeSuffix("/")?.takeIf { it.isNotEmpty() }
        ?: return false
    val originScheme = normalizedOrigin.substringBefore("://", missingDelimiterValue = "")
    val originHost = normalizedOrigin.substringAfter("://", missingDelimiterValue = normalizedOrigin)
        .substringBefore("/")
        .substringBefore(":")
    return rules.any { rawRule ->
        val rule = rawRule.trim().lowercase().removeSuffix("/")
        when {
            rule == "*" -> true
            rule == normalizedOrigin -> true
            rule.startsWith("*.") -> {
                val suffix = rule.removePrefix("*.")
                originHost == suffix || originHost.endsWith(".$suffix")
            }

            rule.contains("://*.") -> {
                val ruleScheme = rule.substringBefore("://")
                val suffix = rule.substringAfter("://*.")
                originScheme == ruleScheme &&
                    (originHost == suffix || originHost.endsWith(".$suffix"))
            }

            else -> false
        }
    }
}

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

/**
 * Clamps a zoom factor to the supported `0.25f..5.0f` range.
 *
 * Non-finite input is normalized instead of propagated: `NaN` becomes `1.0f`
 * (a poisoned zoom would otherwise stick at every call site), while positive
 * and negative infinity clamp to the nearest bound.
 */
fun Float.clampZoom(): Float =
    if (isNaN()) 1.0f else coerceIn(WEBVIEW_MIN_ZOOM, WEBVIEW_MAX_ZOOM)

/**
 * Canonical form of a JavaScript evaluation result, identical on every
 * platform backend:
 *
 * - JS `string` → its contents (no surrounding quotes),
 * - JS `number`/`boolean` → plain text (`"42"`, `"true"`),
 * - JS `null`/`undefined`, a thrown error, or JavaScript being disabled → `null`,
 * - JS object/array → JSON text.
 *
 * Android's `WebView.evaluateJavascript` and JVM JNI's `format_js_value`
 * return JSON-encoded text (strings quoted, `null` as the literal `"null"`),
 * so those results are decoded through this function; the other backends
 * produce this form directly.
 */
internal fun canonicalizeJsonEncodedJsResult(raw: String?): String? {
    if (raw == null) return null
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") return null
    if (!trimmed.startsWith("\"")) return trimmed
    return decodeJsonStringLiteral(trimmed) ?: trimmed
}

/** Decodes a JSON string literal (including the surrounding quotes), or null if malformed. */
private fun decodeJsonStringLiteral(literal: String): String? {
    val out = StringBuilder(literal.length)
    var i = 1
    while (i < literal.length) {
        when (val c = literal[i++]) {
            '"' -> return out.toString()
            '\\' -> {
                if (i >= literal.length) return null
                when (val esc = literal[i++]) {
                    '"', '\\', '/' -> out.append(esc)
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000C')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> {
                        if (i + 4 > literal.length) return null
                        val hex = literal.substring(i, i + 4)
                        val codeUnit = hex.toIntOrNull(16) ?: return null
                        // Appending UTF-16 code units also reassembles surrogate pairs.
                        out.append(codeUnit.toChar())
                        i += 4
                    }

                    else -> return null
                }
            }

            else -> out.append(c)
        }
    }
    return null
}

/**
 * Normalizes a local filesystem path (Windows, POSIX, or `file://` URI) into a standard `file://` URI.
 *
 * Raw filesystem paths are percent-encoded per `/`-separated segment. Already-formed `file://`
 * URIs are returned unchanged; callers should pass raw paths when they need raw `%`, `#`, `?`,
 * or spaces in a filename. Relative paths are anchored under `/` here; platform backends may
 * resolve relative paths against the working directory before calling this helper.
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
    val encodedPath = forwardSlashes
        .split('/')
        .mapIndexed { index, segment ->
            // Preserve the `X:` drive prefix in `X:/...`.
            if (index == 0 && isWindowsDrive) segment else percentEncodeUriSegment(segment)
        }
        .joinToString("/")
    return when {
        isWindowsDrive -> "file:///$encodedPath"
        forwardSlashes.startsWith("/") -> "file://$encodedPath"
        else -> "file:///$encodedPath"
    }
}

private val URI_UNRESERVED_CHARACTERS =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~".toSet()
private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()

private fun percentEncodeUriSegment(segment: String): String {
    if (segment.isEmpty()) return segment
    val bytes = segment.encodeToByteArray()
    val out = StringBuilder(segment.length)
    for (byte in bytes) {
        val value = byte.toInt() and 0xFF
        val char = value.toChar()
        // Bytes >= 0x80 must never be inspected as Latin-1 letters/digits.
        if (value < 0x80 && char in URI_UNRESERVED_CHARACTERS) {
            out.append(char)
        } else {
            out.append('%')
            out.append(HEX_DIGITS[value ushr 4])
            out.append(HEX_DIGITS[value and 0x0F])
        }
    }
    return out.toString()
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
    if (HTML_BASE_REGEX.containsMatchIn(html)) return html
    val escapedBase = cleanBase
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
    val baseTag = "<base href=\"$escapedBase\">"
    val headOpenMatch = HTML_HEAD_OPEN_REGEX.find(html)
    return if (headOpenMatch != null) {
        val insertAt = headOpenMatch.range.last + 1
        buildString(html.length + baseTag.length) {
            append(html, 0, insertAt)
            append(baseTag)
            append(html, insertAt, html.length)
        }
    } else {
        "$baseTag$html"
    }
}

private val HTML_HEAD_OPEN_REGEX =
    Regex("""<head(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
private val HTML_BASE_REGEX =
    Regex("""<base\b""", RegexOption.IGNORE_CASE)

/** Platform synchronization primitive for navigator command queuing. */
internal interface WebViewLock {
    fun <T> withLock(block: () -> T): T
}

internal expect fun createWebViewLock(): WebViewLock

/** Returns the [WebEngineType] active on the current platform. */
expect fun currentWebEngineType(): WebEngineType

/** Returns a human-readable engine name for display and diagnostics. */
expect fun currentWebEngineName(): String
