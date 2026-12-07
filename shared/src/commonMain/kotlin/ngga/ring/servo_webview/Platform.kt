package ngga.ring.servo_webview

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
