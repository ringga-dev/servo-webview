package ngga.ring.servo_webview.webview

import kotlin.test.Test
import kotlin.test.assertEquals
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
}
