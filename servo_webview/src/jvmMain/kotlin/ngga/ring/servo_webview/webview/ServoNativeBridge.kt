package ngga.ring.servo_webview.webview

import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.util.Locale

internal interface ServoEngineCallback {
    fun acquireFrameArray(byteSize: Int): ByteArray
    fun onFrameReady(width: Int, height: Int)
    fun onUrlChanged(url: String)
    fun onTitleChanged(title: String?)
    fun onLoadStatusChanged(status: Int, canGoBack: Boolean, canGoForward: Boolean)
    fun onJavaScriptResult(requestId: Long, result: String?, error: String?)
    fun onMessage(message: String)
    fun onConsoleMessage(level: Int, message: String)
    fun onShouldOverrideUrl(url: String): Boolean
    fun onError(message: String)
}

internal object ServoNativeLoader {
    private const val LIB_NAME = "servo_webview_jni"

    val loadResult: Result<Unit> by lazy { loadLibrary() }

    private fun loadLibrary(): Result<Unit> {
        val explicitPath = System.getProperty("servo.native.path")?.trim()?.takeIf { it.isNotEmpty() }
            ?: System.getenv("SERVO_NATIVE_PATH")?.trim()?.takeIf { it.isNotEmpty() }
        if (explicitPath != null) {
            return runCatching { System.load(File(explicitPath).absolutePath) }
        }

        val (osDir, fileName) = platformLibrarySpec()

        // Deliberately no working-directory search: loading a native library
        // found relative to the process CWD would let any writable directory
        // the app happens to start in plant code. Supported locations are the
        // explicit servo.native.path/SERVO_NATIVE_PATH override above, the
        // packaged jar resource, and the per-user cache directory below.

        val resourcePath = "/native/$osDir/$fileName"
        val resourceUrl = ServoNativeLoader::class.java.getResource(resourcePath)
        if (resourceUrl != null) {
            return runCatching {
                val expectedSize = runCatching { resourceUrl.openConnection().contentLengthLong }.getOrDefault(-1L)
                val cacheRoot = resolveNativeCacheDir(osDir)
                val cachedLib = File(cacheRoot, fileName)
                if (!cachedLib.isFile || (expectedSize > 0L && cachedLib.length() != expectedSize)) {
                    cacheRoot.mkdirs()
                    val tempLib = Files.createTempFile(cacheRoot.toPath(), "extract_", "_$fileName")
                    resourceUrl.openStream().use { input ->
                        Files.copy(input, tempLib, StandardCopyOption.REPLACE_EXISTING)
                    }
                    Files.move(tempLib, cachedLib.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                System.load(cachedLib.absolutePath)
            }
        }

        val cacheRoot = resolveNativeCacheDir(osDir)
        val cachedLib = File(cacheRoot, fileName)
        if (cachedLib.isFile) {
            val loaded = runCatching { System.load(cachedLib.absolutePath) }
            if (loaded.isSuccess) return loaded
        }

        val sysLoaded = runCatching { System.loadLibrary(LIB_NAME) }
        if (sysLoaded.isSuccess) return sysLoaded

        val autoDownload = System.getProperty("servo.auto.download")?.lowercase(Locale.ROOT) != "false"
        if (autoDownload && ServoPrebuiltLocator.findExecutable() == null) {
            val downloaded = runCatching {
                downloadReleaseNative(osDir, fileName, cachedLib)
                System.load(cachedLib.absolutePath)
            }
            if (downloaded.isSuccess) return downloaded
        }

        return sysLoaded
    }

    private fun downloadReleaseNative(osDir: String, fileName: String, destination: File) {
        val releaseRepo = System.getProperty("servo.release.repo")?.trim()?.takeIf { it.isNotEmpty() }
            ?: "ringga-dev/servo-webview"
        val url = "https://github.com/$releaseRepo/releases/latest/download/$osDir-$fileName"
        destination.parentFile?.mkdirs()
        val client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build()
        val request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofMinutes(3))
            .GET()
            .build()
        val tempFile = Files.createTempFile(destination.parentFile.toPath(), "download_", "_$fileName")
        try {
            val response = client.send(request, HttpResponse.BodyHandlers.ofFile(tempFile))
            if (response.statusCode() !in 200..299) {
                error("Failed to download Servo native runtime ($url): HTTP ${response.statusCode()}")
            }
            verifyNativeLibraryMagic(tempFile, osDir)
            Files.move(tempFile, destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(tempFile)
        }
    }

    /**
     * Sanity-checks a downloaded library before it is cached and loaded:
     * the file must start with the platform's native binary magic
     * (`MZ` for PE/Windows, `ELF` for Linux, Mach-O for macOS). This guards
     * against truncated downloads and HTML error pages served with HTTP 200,
     * which would otherwise be executed via [System.load]. It is an integrity
     * sanity check, not a substitute for release signing/checksums.
     */
    private fun verifyNativeLibraryMagic(file: java.nio.file.Path, osDir: String) {
        val header = ByteArray(4)
        val read = Files.newInputStream(file).use { input -> input.read(header) }
        require(read == 4 && Files.size(file) > 0L) {
            "Downloaded Servo native library is empty or truncated for $osDir"
        }
        fun unsigned(index: Int): Int = header[index].toInt() and 0xFF
        val valid = when {
            osDir.startsWith("windows") -> unsigned(0) == 0x4D && unsigned(1) == 0x5A
            osDir.startsWith("linux") ->
                unsigned(0) == 0x7F && header[1] == 'E'.code.toByte() &&
                    header[2] == 'L'.code.toByte() && header[3] == 'F'.code.toByte()

            osDir.startsWith("macos") -> {
                val machOMagics = listOf(
                    intArrayOf(0xFE, 0xED, 0xFA, 0xCE),
                    intArrayOf(0xFE, 0xED, 0xFA, 0xCF),
                    intArrayOf(0xCE, 0xFA, 0xED, 0xFE),
                    intArrayOf(0xCF, 0xFA, 0xED, 0xFE),
                    intArrayOf(0xCA, 0xFE, 0xBA, 0xBE),
                )
                machOMagics.any { magic -> magic.indices.all { unsigned(it) == magic[it] } }
            }

            else -> true
        }
        require(valid) {
            "Downloaded Servo native library failed integrity check (unexpected file header for $osDir)"
        }
    }

    private fun resolveNativeCacheDir(osDir: String): File {
        val userHome = System.getProperty("user.home")?.trim()?.takeIf { it.isNotEmpty() }
        if (userHome != null) {
            val homeCache = File(userHome, ".servo_webview/native/$osDir")
            if (homeCache.exists() || homeCache.mkdirs()) {
                return homeCache
            }
        }
        return File(System.getProperty("java.io.tmpdir"), "servo_webview/native/$osDir")
    }

    internal fun platformLibrarySpec(): Pair<String, String> {
        val os = System.getProperty("os.name").lowercase(Locale.ROOT)
        val archRaw = System.getProperty("os.arch").lowercase(Locale.ROOT)
        val arch = when {
            archRaw.contains("aarch64") || archRaw.contains("arm64") -> "aarch64"
            else -> "x86_64"
        }
        return when {
            os.contains("win") -> "windows-$arch" to "$LIB_NAME.dll"
            os.contains("mac") || os.contains("darwin") -> "macos-$arch" to "lib$LIB_NAME.dylib"
            else -> "linux-$arch" to "lib$LIB_NAME.so"
        }
    }
}

internal object ServoNativeBridge {
    @JvmStatic
    external fun nativeCreateEngine(
        width: Int,
        height: Int,
        scaleFactor: Float,
        initialUrl: String?,
        userAgent: String?,
        initialZoom: Float,
        enableMessageBridge: Boolean,
        interceptNavigation: Boolean,
        initialScripts: Array<String>?,
        callback: ServoEngineCallback,
    ): Long

    @JvmStatic
    external fun nativeDestroyEngine(handle: Long)

    @JvmStatic
    external fun nativeLoadUrl(handle: Long, url: String)

    @JvmStatic
    external fun nativeLoadHtml(
        handle: Long,
        html: String,
        baseUrl: String?,
        mimeType: String,
    )

    @JvmStatic
    external fun nativeLoadFile(handle: Long, filePath: String)

    @JvmStatic
    external fun nativeReload(handle: Long)

    @JvmStatic
    external fun nativeGoBack(handle: Long)

    @JvmStatic
    external fun nativeGoForward(handle: Long)

    @JvmStatic
    external fun nativeResize(handle: Long, width: Int, height: Int, scaleFactor: Float)

    @JvmStatic
    external fun nativeSetZoom(handle: Long, zoom: Float)

    @JvmStatic
    external fun nativeAddUserScript(handle: Long, script: String)

    @JvmStatic
    external fun nativeEvaluateJavaScript(handle: Long, script: String, requestId: Long)

    @JvmStatic
    external fun nativeSendMouseMove(handle: Long, x: Float, y: Float)

    @JvmStatic
    external fun nativeSendMouseButton(
        handle: Long,
        button: Int,
        pressed: Boolean,
        x: Float,
        y: Float,
    )

    @JvmStatic
    external fun nativeSendWheel(
        handle: Long,
        deltaX: Float,
        deltaY: Float,
        x: Float,
        y: Float,
    )

    @JvmStatic
    external fun nativeSendKey(
        handle: Long,
        keyCode: Int,
        unicodeChar: Int,
        pressed: Boolean,
    )
}
