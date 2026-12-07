package ngga.ring.servo_webview.webview

actual fun currentWebEngineType(): WebEngineType = WebEngineType.WEB_IFRAME

actual fun currentWebEngineName(): String = "Browser iframe (WasmJS)"

internal actual fun createWebViewLock(): WebViewLock = object : WebViewLock {
    override fun <T> withLock(block: () -> T): T = block()
}
