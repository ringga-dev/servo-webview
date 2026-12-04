package id.diggo.servo_webview

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
