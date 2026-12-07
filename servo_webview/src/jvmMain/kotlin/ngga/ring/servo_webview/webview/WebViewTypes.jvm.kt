package ngga.ring.servo_webview.webview

actual fun currentWebEngineType(): WebEngineType = WebEngineType.SERVO

actual fun currentWebEngineName(): String = "Servo Browser Engine"

internal actual fun createWebViewLock(): WebViewLock = object : WebViewLock {
    private val monitor = Any()
    override fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}
