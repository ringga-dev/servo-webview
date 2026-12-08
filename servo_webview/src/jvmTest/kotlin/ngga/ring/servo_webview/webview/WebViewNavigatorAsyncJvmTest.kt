package ngga.ring.servo_webview.webview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

class WebViewNavigatorAsyncJvmTest {
    @Test
    fun evaluateJavaScriptAsyncReturnsControllerResult() = runBlocking {
        val navigator = WebViewNavigator()
        navigator.attachController(object : WebViewPlatformController {
            override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) = Unit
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
                onResult?.invoke("Example")
            }
        })
        assertEquals("Example", navigator.evaluateJavaScriptAsync("document.title"))
    }

    @Test
    fun evaluateJavaScriptAsyncCompletesNullAfterDetachInsteadOfHanging() = runBlocking {
        val navigator = WebViewNavigator()
        val controller = object : WebViewPlatformController {
            override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) = Unit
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
        navigator.attachController(controller)
        navigator.detachController(controller)
        assertNull(navigator.evaluateJavaScriptAsync("1 + 1"))
    }

    @Test
    fun typedEvaluateHelpersParseCanonicalResults() = runBlocking {
        val navigator = WebViewNavigator()
        navigator.attachController(object : WebViewPlatformController {
            override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) = Unit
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
                onResult?.invoke(
                    when (script) {
                        "int" -> "42"
                        "long" -> "9007199254740993"
                        "double" -> "2.5"
                        "bool" -> "true"
                        "text" -> "hello"
                        else -> null
                    },
                )
            }
        })

        assertEquals(42, navigator.evaluateJavaScriptAsInt("int"))
        assertEquals(9007199254740993L, navigator.evaluateJavaScriptAsLong("long"))
        assertEquals(2.5, navigator.evaluateJavaScriptAsDouble("double"))
        assertEquals(true, navigator.evaluateJavaScriptAsBoolean("bool"))
        assertEquals("hello", navigator.evaluateJavaScriptAsString("text"))
        // No cross-type coercion: "42" is not a boolean, "hello" is not a number.
        assertNull(navigator.evaluateJavaScriptAsBoolean("int"))
        assertNull(navigator.evaluateJavaScriptAsInt("text"))
        assertNull(navigator.evaluateJavaScriptAsInt("missing"))
    }
}
