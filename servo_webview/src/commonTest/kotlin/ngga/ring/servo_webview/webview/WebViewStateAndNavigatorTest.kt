package ngga.ring.servo_webview.webview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebViewStateAndNavigatorTest {
    @Test
    fun initialUrlStateReflectsUrlAndIdleStatus() {
        val state = WebViewState(WebViewContent.Url("https://servo.org"))
        assertEquals("https://servo.org", state.currentUrl)
        assertEquals(WebViewLoadingState.Idle, state.loadingState)
        assertFalse(state.isLoading)
        assertFalse(state.canGoBack)
        assertFalse(state.canGoForward)
        assertEquals(1.0f, state.zoom)
        assertNull(state.lastError)
    }

    @Test
    fun normalizeFilePathAndBaseUrlHelpersWork() {
        assertEquals("file:///C:/temp/index.html", normalizeFilePathToUri("C:\\temp\\index.html"))
        assertEquals("file:///var/www/app.html", normalizeFilePathToUri("/var/www/app.html"))
        assertEquals("file:///already/uri.html", normalizeFilePathToUri("file:///already/uri.html"))
        val fileState = WebViewState(WebViewContent.File("/var/www/app.html"))
        assertEquals("file:///var/www/app.html", fileState.currentUrl)

        assertEquals(0.25f, 0.05f.clampZoom())
        assertEquals(5.0f, 12.0f.clampZoom())

        val injected = injectBaseUrlIntoHtml("<html><head><title>A</title></head><body></body></html>", "https://example.com/")
        assertEquals("<html><head><base href=\"https://example.com/\"><title>A</title></head><body></body></html>", injected)
        val untouched = injectBaseUrlIntoHtml("<head><base href=\"https://other.com/\"></head>", "https://example.com/")
        assertEquals("<head><base href=\"https://other.com/\"></head>", untouched)
    }

    @Test
    fun normalizeRawFilePathsPercentEncodesEachSegment() {
        assertEquals(
            "file:///C:/temp/My%20File.html",
            normalizeFilePathToUri("C:\\temp\\My File.html"),
        )
        assertEquals(
            "file:///tmp/a%20b/%23%3F%25%26%27/%CE%B4%F0%9F%98%80.html",
            normalizeFilePathToUri("/tmp/a b/#?%&'/δ😀.html"),
        )
        assertEquals(
            "file:///C:/temp/a%23b%3Fc%25d",
            normalizeFilePathToUri("C:\\temp\\a#b?c%d"),
        )
        assertEquals("file:///a%20b", normalizeFilePathToUri("a b"))
    }

    @Test
    fun baseInjectionFindsHeadWithAttributesAndAvoidsTagSubstrings() {
        val injected = injectBaseUrlIntoHtml(
            "<html><head lang=\"en\"><title>A</title></head><body></body></html>",
            "https://example.com/",
        )
        assertEquals(
            "<html><head lang=\"en\"><base href=\"https://example.com/\"><title>A</title></head><body></body></html>",
            injected,
        )
        val multilineHead = injectBaseUrlIntoHtml(
            "<head\n  lang=\"en\">x</head>",
            "https://example.com/",
        )
        assertEquals("<head\n  lang=\"en\"><base href=\"https://example.com/\">x</head>", multilineHead)
        val basefont = injectBaseUrlIntoHtml(
            "<head><basefont></head>",
            "https://example.com/",
        )
        assertEquals("<head><base href=\"https://example.com/\"><basefont></head>", basefont)
    }

    @Test
    fun supportZoomControlsInitialZoomAndClearErrorResetsErrorState() {
        val noZoom = WebViewState(
            WebViewContent.Url("https://example.com"),
            WebViewSettings(supportZoom = false, initialZoom = 2f),
        )
        assertEquals(1f, noZoom.zoom)
        val zoomed = WebViewState(
            WebViewContent.Url("https://example.com"),
            WebViewSettings(supportZoom = true, initialZoom = 2f),
        )
        assertEquals(2f, zoomed.zoom)

        val state = WebViewState(WebViewContent.Url("https://example.com"))
        state.lastError = WebViewError(code = -1, description = "failed")
        state.loadingState = WebViewLoadingState.Error
        state.clearError()
        assertEquals(WebViewLoadingState.Idle, state.loadingState)
        assertEquals(null, state.lastError)
    }

    @Test
    fun navigatorQueuesCommandsIncludingAddUserScript() {
        val navigator = WebViewNavigator()
        val recordedCalls = mutableListOf<String>()

        navigator.loadUrl("https://example.com")
        navigator.loadFile("/tmp/demo.html")
        navigator.setZoom(1.25f)
        navigator.scrollBy(0, 120)
        navigator.scrollTo(0, 0)
        navigator.addUserScript("window.persisted=1;", ScriptInjectionTime.AT_DOCUMENT_START)
        navigator.injectScript("window.x=1;")
        navigator.reload()
        navigator.evaluateJavaScript("document.title") { result ->
            recordedCalls.add("js:$result")
        }
        assertTrue(recordedCalls.isEmpty())

        val fakeController = object : WebViewPlatformController {
            override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
                recordedCalls.add("loadUrl:$url")
            }

            override fun loadHtml(
                html: String,
                baseUrl: String?,
                mimeType: String,
                encoding: String,
            ) {
                recordedCalls.add("loadHtml:$baseUrl")
            }

            override fun loadFile(filePath: String) {
                recordedCalls.add("loadFile:$filePath")
            }

            override fun reload() {
                recordedCalls.add("reload")
            }

            override fun stopLoading() {
                recordedCalls.add("stop")
            }

            override fun goBack() {
                recordedCalls.add("back")
            }

            override fun goForward() {
                recordedCalls.add("forward")
            }

            override fun setZoom(zoom: Float) {
                recordedCalls.add("zoom:$zoom")
            }

            override fun scrollBy(x: Int, y: Int) {
                recordedCalls.add("scrollBy:$x,$y")
            }

            override fun scrollTo(x: Int, y: Int) {
                recordedCalls.add("scrollTo:$x,$y")
            }

            override fun addUserScript(script: WebViewUserScript) {
                recordedCalls.add("userScript:${script.source}")
            }

            override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
                if (script == "window.x=1;") {
                    recordedCalls.add("inject:$script")
                    onResult?.invoke("undefined")
                } else {
                    onResult?.invoke("Example")
                }
            }
        }

        navigator.attachController(fakeController)
        assertEquals(
            listOf(
                "loadUrl:https://example.com",
                "loadFile:/tmp/demo.html",
                "zoom:1.25",
                "scrollBy:0,120",
                "scrollTo:0,0",
                "userScript:window.persisted=1;",
                "inject:window.x=1;",
                "reload",
                "js:Example",
            ),
            recordedCalls,
        )

        navigator.goBack()
        navigator.goForward()
        // `evaluateJavaScriptAsync` coverage is in JVM test; `runBlocking` is unavailable on JS/Wasm.
        assertTrue(recordedCalls.contains("back"))
        assertTrue(recordedCalls.contains("forward"))
    }
}
