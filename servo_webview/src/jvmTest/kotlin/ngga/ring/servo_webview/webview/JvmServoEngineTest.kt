package ngga.ring.servo_webview.webview

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.ImageInfo

class JvmServoEngineTest {
    @Test
    fun jvmTargetUsesServoEngine() {
        assertEquals(WebEngineType.SERVO, currentWebEngineType())
        assertEquals("Servo Browser Engine", currentWebEngineName())
    }

    @Test
    fun platformLibrarySpecMatchesHostOs() {
        val (dir, file) = ServoNativeLoader.platformLibrarySpec()
        assertTrue(dir.contains("-"))
        assertTrue(file.contains("servo_webview_jni"))
    }

    @Test
    fun jvmControllerDecodesJsonEncodedJsResults() {
        val state = WebViewState(WebViewContent.Url("https://example.com"))
        val controller = JvmServoController(state)
        assertEquals("hello", canonicalizeJsonEncodedJsResult("\"hello\""))
        assertEquals(null, canonicalizeJsonEncodedJsResult("null"))
        controller.deliverJavaScriptResult(999L, "\"ignored\"", null)
        assertEquals(null, state.lastError)
    }

    @Test
    fun jniServoSupportsHtmlFileScriptsBridgeConsoleZoomAndInput() {
        val loadResult = ServoNativeLoader.loadResult
        assertTrue(loadResult.isSuccess, "Expected JNI library to load, got: ${loadResult.exceptionOrNull()}")

        val dataUrlLoaded = AtomicBoolean(false)
        val fileUrlLoaded = AtomicBoolean(false)
        val blockedAttempted = AtomicBoolean(false)
        val blockedLatch = CountDownLatch(1)
        val loadDoneLatch = CountDownLatch(1)
        val fileLoadLatch = CountDownLatch(1)
        val frameLatch = CountDownLatch(1)
        val bridgeLatch = CountDownLatch(1)
        val consoleLatch = CountDownLatch(1)
        val userScriptLatch = CountDownLatch(1)
        val jsResultLatch = CountDownLatch(1)
        val scrollJsLatch = CountDownLatch(1)
        val fileTitleLatch = CountDownLatch(1)
        val runtimeScriptLatch = CountDownLatch(1)

        val userScriptRef = AtomicReference<String?>()
        val jsResultRef = AtomicReference<String?>()
        val scrollYRef = AtomicReference<String?>()
        val bridgeMessageRef = AtomicReference<String?>()
        val consoleRef = AtomicReference<Pair<Int, String>?>()
        val fileTitleRef = AtomicReference<String?>()
        val runtimeScriptRef = AtomicReference<String?>()
        val frameSizeRef = AtomicReference<Pair<Int, Int>?>()
        var frameArray = ByteArray(0)

        val tempHtmlFile = Files.createTempFile("servo_webview_test_", ".html").toFile().apply {
            deleteOnExit()
            writeText("<html><head><title>Local File Loaded</title></head><body><h1>Local HTML</h1></body></html>")
        }

        val html = """
            <html><head><title>JNI Servo</title></head>
            <body style="margin:0;background:#224466">
                <button id="btn" style="position:absolute;left:10px;top:10px;width:200px;height:80px"
                    onclick="window.__clicks=(window.__clicks||0)+1">Click</button>
                <a id="blocked" href="https://blocked.example/" style="position:absolute;left:240px;top:10px;width:120px;height:80px">Blocked</a>
                <div style="height:3000px">Scrollable</div>
                <script>
                    window.servoWebView.postMessage("hello-from-servo");
                    console.warn("console-warn-test");
                </script>
            </body></html>
        """.trimIndent()

        var handle = 0L
        val callback = object : ServoEngineCallback {
            override fun acquireFrameArray(byteSize: Int): ByteArray {
                if (frameArray.size < byteSize) {
                    frameArray = ByteArray(byteSize)
                }
                return frameArray
            }

            override fun onFrameReady(width: Int, height: Int) {
                val needed = width * height * 4
                if (width > 0 && height > 0 && frameArray.size >= needed) {
                    val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
                    val img = SkiaImage.makeRaster(info, frameArray, width * 4)
                    if (img.width > 0 && img.height > 0 && loadDoneLatch.count == 0L) {
                        frameSizeRef.set(img.width to img.height)
                        frameLatch.countDown()
                    }
                }
            }

            override fun onUrlChanged(url: String) {
                println("JNI onUrlChanged: $url")
                if (url.startsWith("data:text/html")) {
                    dataUrlLoaded.set(true)
                } else if (url.startsWith("file:")) {
                    fileUrlLoaded.set(true)
                }
            }

            override fun onTitleChanged(title: String?) {
                println("JNI onTitleChanged: $title")
            }

            override fun onLoadStatusChanged(status: Int, canGoBack: Boolean, canGoForward: Boolean) {
                println("JNI onLoadStatusChanged: status=$status back=$canGoBack fwd=$canGoForward")
                if (status == 1 && dataUrlLoaded.get() && loadDoneLatch.count > 0) {
                    loadDoneLatch.countDown()
                }
                if (status == 1 && fileUrlLoaded.get() && fileLoadLatch.count > 0) {
                    fileLoadLatch.countDown()
                }
            }

            override fun onJavaScriptResult(requestId: Long, result: String?, error: String?) {
                println("JNI onJavaScriptResult: req=$requestId res=$result err=$error")
                when (requestId) {
                    1L -> {
                        userScriptRef.set(result)
                        userScriptLatch.countDown()
                    }
                    2L -> {
                        jsResultRef.set(result)
                        jsResultLatch.countDown()
                    }
                    3L -> {
                        scrollYRef.set(result)
                        scrollJsLatch.countDown()
                    }
                    4L -> {
                        fileTitleRef.set(result)
                        fileTitleLatch.countDown()
                    }
                    5L -> {
                        runtimeScriptRef.set(result)
                        runtimeScriptLatch.countDown()
                    }
                }
            }

            override fun onMessage(message: String) {
                println("JNI onMessage: $message")
                bridgeMessageRef.set(message)
                bridgeLatch.countDown()
            }

            override fun onConsoleMessage(level: Int, message: String) {
                println("JNI onConsoleMessage: level=$level msg=$message")
                if (message.contains("console-warn-test")) {
                    consoleRef.set(level to message)
                    consoleLatch.countDown()
                }
            }

            override fun onShouldOverrideUrl(url: String): Boolean {
                println("JNI onShouldOverrideUrl: $url")
                if (url.startsWith("https://blocked.example")) {
                    blockedAttempted.set(true)
                    blockedLatch.countDown()
                    return true
                }
                return false
            }

            override fun onError(message: String) {
                println("JNI onError: $message")
            }
        }

        handle = ServoNativeBridge.nativeCreateEngine(
            width = 800,
            height = 600,
            scaleFactor = 1.0f,
            initialUrl = null,
            userAgent = null,
            initialZoom = 1.0f,
            enableMessageBridge = true,
            interceptNavigation = true,
            initialScripts = arrayOf("window.__userScriptValue = 'injected-ok';"),
            callback = callback,
        )
        assertTrue(handle != 0L, "nativeCreateEngine should return non-zero handle")
        try {
            ServoNativeBridge.nativeLoadHtml(handle, html, "https://app.local/base/", "text/html")
            assertTrue(loadDoneLatch.await(15, TimeUnit.SECONDS), "HTML load should complete")
            assertTrue(frameLatch.await(15, TimeUnit.SECONDS), "JNI Servo should emit a rendered frame")
            assertEquals(800 to 600, frameSizeRef.get())

            // Verify UserContentManager injected initial script & message bridge + console logging
            ServoNativeBridge.nativeEvaluateJavaScript(handle, "window.__userScriptValue", 1L)
            assertTrue(userScriptLatch.await(10, TimeUnit.SECONDS))
            // Native JNI returns JSON-encoded strings ("\"injected-ok\""); JvmServoController decodes
            // via canonicalizeJsonEncodedJsResult so callers receive unquoted contents.
            assertEquals("injected-ok", canonicalizeJsonEncodedJsResult(userScriptRef.get()))
            assertTrue(bridgeLatch.await(5, TimeUnit.SECONDS), "JS postMessage should reach onMessage")
            assertEquals("hello-from-servo", bridgeMessageRef.get())
            assertTrue(consoleLatch.await(5, TimeUnit.SECONDS), "console.warn should reach onConsoleMessage")
            assertEquals(3, consoleRef.get()?.first)

            // Verify Zoom + Click button
            ServoNativeBridge.nativeSetZoom(handle, 1.25f)
            ServoNativeBridge.nativeSendMouseMove(handle, 50f, 40f)
            ServoNativeBridge.nativeSendMouseButton(handle, 0, true, 50f, 40f)
            ServoNativeBridge.nativeSendMouseButton(handle, 0, false, 50f, 40f)
            Thread.sleep(200)
            ServoNativeBridge.nativeEvaluateJavaScript(handle, "window.__clicks || 0", 2L)
            assertTrue(jsResultLatch.await(10, TimeUnit.SECONDS), "Click JS eval should complete")
            assertEquals("1", jsResultRef.get(), "JNI click should increment window.__clicks")

            // Wheel scroll (negative Y in Servo WheelMode::DeltaPixel scrolls down).
            // Poll actual scroll state rather than assuming one fixed sleep is enough on every OS.
            ServoNativeBridge.nativeSendWheel(handle, 0f, -200f, 300f, 300f)
            var sy = 0.0
            for (attempt in 0 until 30) {
                Thread.sleep(50)
                ServoNativeBridge.nativeEvaluateJavaScript(handle, "window.scrollY", 3L)
                if (attempt == 0) {
                    assertTrue(scrollJsLatch.await(10, TimeUnit.SECONDS), "Scroll JS eval should complete")
                }
                sy = scrollYRef.get()?.toDoubleOrNull() ?: 0.0
                if (sy > 0.0) break
            }
            println("JNI Servo scrollY after wheel(-200f) = $sy")
            assertTrue(sy > 0.0, "Expected window.scrollY > 0 after wheel(-200f), got $sy")

            // Test navigation interception blocks page-initiated navigation to https://blocked.example/
            ServoNativeBridge.nativeEvaluateJavaScript(
                handle,
                "window.location.href = 'https://blocked.example/';",
                99L,
            )
            assertTrue(blockedLatch.await(10, TimeUnit.SECONDS), "onShouldOverrideUrl should intercept blocked URL")
            assertTrue(blockedAttempted.get())

            // Test dynamic nativeAddUserScript + loading local HTML file
            ServoNativeBridge.nativeAddUserScript(handle, "window.__runtimeAdded = 'dynamic-ok';")
            ServoNativeBridge.nativeLoadFile(handle, tempHtmlFile.absolutePath)
            assertTrue(fileLoadLatch.await(15, TimeUnit.SECONDS), "Local file load should complete")
            ServoNativeBridge.nativeEvaluateJavaScript(handle, "document.title", 4L)
            assertTrue(fileTitleLatch.await(10, TimeUnit.SECONDS), "File title JS eval should complete")
            assertEquals("Local File Loaded", canonicalizeJsonEncodedJsResult(fileTitleRef.get()))
            ServoNativeBridge.nativeEvaluateJavaScript(handle, "window.__runtimeAdded", 5L)
            assertTrue(runtimeScriptLatch.await(10, TimeUnit.SECONDS), "Dynamic user script eval should complete")
            assertEquals("dynamic-ok", canonicalizeJsonEncodedJsResult(runtimeScriptRef.get()))
        } finally {
            ServoNativeBridge.nativeDestroyEngine(handle)
        }
    }

    @Test
    fun prebuiltServoHandlesRenderClickScrollAndResize() {
        val exe = ServoPrebuiltLocator.findExecutable() ?: return
        val html = """
            <html><head><title>Interactive Test</title></head>
            <body style="margin:0">
                <button id="btn" style="position:absolute;left:10px;top:10px;width:220px;height:90px"
                    onclick="window.__clicks=(window.__clicks||0)+1">Tap</button>
                <div style="height:3000px">Scrollable</div>
            </body></html>
        """.trimIndent()
        val state = WebViewState(WebViewContent.Html(html))
        val frameRef = AtomicReference<androidx.compose.ui.graphics.ImageBitmap?>()
        val frameLatch = CountDownLatch(1)
        val readyLatch = CountDownLatch(1)

        val controller = ServoPrebuiltController(
            executable = exe,
            state = state,
            onFrame = { bmp ->
                frameRef.set(bmp)
                frameLatch.countDown()
            },
        )
        try {
            controller.start(640, 480, 1.0f) {
                readyLatch.countDown()
            }
            assertTrue(readyLatch.await(15, TimeUnit.SECONDS), "Servo WebDriver should become ready")
            assertTrue(frameLatch.await(15, TimeUnit.SECONDS), "Servo should render at least one frame")
            val bitmap = frameRef.get()
            assertNotNull(bitmap)
            assertTrue(bitmap.width > 0 && bitmap.height > 0)

            // Simulate resize before click & scroll
            controller.resize(800, 600, 1.0f)

            // Simulate click on the button at (60, 45)
            controller.sendMouseButton(button = 0, pressed = true, xPx = 60f, yPx = 45f, viewWidthPx = 800, viewHeightPx = 600)
            controller.sendMouseButton(button = 0, pressed = false, xPx = 60f, yPx = 45f, viewWidthPx = 800, viewHeightPx = 600)

            val clickResultLatch = CountDownLatch(1)
            val clickCountRef = AtomicReference<String?>()
            controller.evaluateJavaScript("return window.__clicks || 0;") { res ->
                clickCountRef.set(res)
                clickResultLatch.countDown()
            }
            assertTrue(clickResultLatch.await(10, TimeUnit.SECONDS), "Click JS check should complete")
            assertEquals("1", clickCountRef.get(), "Button click should increment window.__clicks")

            // Simulate wheel scroll
            controller.sendWheel(deltaXPx = 0f, deltaYPx = 240f, xPx = 300f, yPx = 300f, viewWidthPx = 800, viewHeightPx = 600)

            val scrollLatch = CountDownLatch(1)
            val scrollYRef = AtomicReference<String?>()
            controller.evaluateJavaScript("return window.scrollY;") { res ->
                scrollYRef.set(res)
                scrollLatch.countDown()
            }
            assertTrue(scrollLatch.await(10, TimeUnit.SECONDS), "Scroll JS check should complete")
            val scrollY = scrollYRef.get()?.toDoubleOrNull() ?: 0.0
            assertTrue(scrollY > 0.0, "Expected window.scrollY > 0 after wheel scroll, got $scrollY")
        } finally {
            controller.shutdown()
        }
    }
}
