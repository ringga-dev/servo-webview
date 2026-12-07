package ngga.ring.servo_webview.webview

import platform.Foundation.NSRecursiveLock

actual fun currentWebEngineType(): WebEngineType = WebEngineType.IOS_WKWEBVIEW

actual fun currentWebEngineName(): String = "Apple WKWebView"

internal actual fun createWebViewLock(): WebViewLock = object : WebViewLock {
    private val nativeLock = NSRecursiveLock()
    override fun <T> withLock(block: () -> T): T {
        nativeLock.lock()
        return try {
            block()
        } finally {
            nativeLock.unlock()
        }
    }
}
