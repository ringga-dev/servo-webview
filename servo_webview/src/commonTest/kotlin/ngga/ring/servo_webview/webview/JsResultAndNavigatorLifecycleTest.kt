package ngga.ring.servo_webview.webview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsResultAndNavigatorLifecycleTest {

    @Test
    fun originAllowlistMatchesSupportedRuleForms() {
        assertTrue(isOriginAllowedByRules("https://anything.example", setOf("*")))
        assertTrue(isOriginAllowedByRules("https://example.com:8443", setOf("https://example.com:8443")))
        assertTrue(isOriginAllowedByRules("HTTPS://EXAMPLE.COM/", setOf("https://example.com")))
        assertTrue(isOriginAllowedByRules("https://app.example.com", setOf("*.example.com")))
        assertTrue(isOriginAllowedByRules("https://example.com", setOf("*.example.com")))
        assertTrue(isOriginAllowedByRules("https://app.example.com", setOf("https://*.example.com")))

        assertEquals(false, isOriginAllowedByRules("http://example.com", setOf("https://example.com")))
        assertEquals(false, isOriginAllowedByRules("https://evil-example.com", setOf("*.example.com")))
        assertEquals(false, isOriginAllowedByRules("https://example.com.evil.com", setOf("*.example.com")))
        assertEquals(false, isOriginAllowedByRules("http://app.example.com", setOf("https://*.example.com")))
        assertEquals(false, isOriginAllowedByRules(null, setOf("https://example.com")))
        assertEquals(false, isOriginAllowedByRules("https://example.com", emptySet()))
    }

    @Test
    fun clampZoomNormalizesNonFiniteValues() {
        assertEquals(1.0f, Float.NaN.clampZoom())
        assertEquals(WEBVIEW_MAX_ZOOM, Float.POSITIVE_INFINITY.clampZoom())
        assertEquals(WEBVIEW_MIN_ZOOM, Float.NEGATIVE_INFINITY.clampZoom())
        assertEquals(2.5f, 2.5f.clampZoom())
    }

    @Test
    fun canonicalizeJsonEncodedJsResultDecodesAndroidStyleResults() {
        assertNull(canonicalizeJsonEncodedJsResult(null))
        assertNull(canonicalizeJsonEncodedJsResult("null"))
        assertNull(canonicalizeJsonEncodedJsResult("undefined"))
        assertNull(canonicalizeJsonEncodedJsResult("  "))
        assertEquals("injected-ok", canonicalizeJsonEncodedJsResult("\"injected-ok\""))
        assertEquals("a\nb\t\"q\"", canonicalizeJsonEncodedJsResult("\"a\\nb\\t\\\"q\\\"\""))
        assertEquals("A\uD83D\uDE00", canonicalizeJsonEncodedJsResult("\"\\u0041\\uD83D\\uDE00\""))
        assertEquals("42", canonicalizeJsonEncodedJsResult("42"))
        assertEquals("true", canonicalizeJsonEncodedJsResult("true"))
        assertEquals("{\"a\":1}", canonicalizeJsonEncodedJsResult("{\"a\":1}"))
        assertEquals("[1,2]", canonicalizeJsonEncodedJsResult(" [1,2] "))
    }

    @Test
    fun commandsAfterDetachAreDiscardedNotReplayed() {
        val navigator = WebViewNavigator()
        val first = RecordingController()
        navigator.attachController(first)
        navigator.detachController(first)

        var callbackInvoked = false
        var callbackValue: String? = "unset"
        navigator.evaluateJavaScript("1 + 1") { result ->
            callbackInvoked = true
            callbackValue = result
        }
        assertTrue(callbackInvoked)
        assertNull(callbackValue)

        navigator.loadUrl("https://stale.example")
        val second = RecordingController()
        navigator.attachController(second)
        assertEquals(emptyList(), second.loadedUrls)
    }

    @Test
    fun commandsBeforeFirstAttachStillReplayOnAttach() {
        val navigator = WebViewNavigator()
        navigator.loadUrl("https://first.example")

        val controller = RecordingController()
        navigator.attachController(controller)

        assertEquals(listOf("https://first.example"), controller.loadedUrls)
    }

    private class RecordingController : WebViewPlatformController {
        val loadedUrls = mutableListOf<String>()

        override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
            loadedUrls.add(url)
        }

        override fun loadHtml(html: String, baseUrl: String?, mimeType: String, encoding: String) = Unit

        override fun loadFile(filePath: String) = Unit

        override fun reload() = Unit

        override fun stopLoading() = Unit

        override fun goBack() = Unit

        override fun goForward() = Unit

        override fun setZoom(zoom: Float) = Unit

        override fun scrollBy(x: Int, y: Int) = Unit

        override fun scrollTo(x: Int, y: Int) = Unit

        override fun addUserScript(script: WebViewUserScript) = Unit

        override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
            onResult?.invoke("42")
        }
    }
}
