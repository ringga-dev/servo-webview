package ngga.ring.servo_webview.webview

actual fun currentWebEngineType(): WebEngineType = WebEngineType.ANDROID_WEBVIEW

actual fun currentWebEngineName(): String = "Android WebView"

internal actual fun createWebViewLock(): WebViewLock = object : WebViewLock {
    private val monitor = Any()
    override fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}
