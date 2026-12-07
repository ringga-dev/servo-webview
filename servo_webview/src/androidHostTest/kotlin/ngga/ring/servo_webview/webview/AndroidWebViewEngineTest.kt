package ngga.ring.servo_webview.webview

import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidWebViewEngineTest {
    @Test
    fun androidTargetUsesOsWebView() {
        assertEquals(WebEngineType.ANDROID_WEBVIEW, currentWebEngineType())
        assertEquals("Android WebView", currentWebEngineName())
    }
}
