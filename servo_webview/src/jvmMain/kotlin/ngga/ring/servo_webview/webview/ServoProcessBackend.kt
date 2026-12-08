package ngga.ring.servo_webview.webview

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import java.net.ServerSocket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.Base64
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import javax.swing.SwingUtilities
import kotlin.concurrent.withLock
import kotlin.math.abs
import kotlin.math.roundToInt
import org.jetbrains.skia.Image as SkiaImage

internal object ServoPrebuiltLocator {
    fun findExecutable(): File? {
        val explicit = System.getProperty("servo.bin.path")?.trim()?.takeIf { it.isNotEmpty() }
            ?: System.getenv("SERVO_BIN_PATH")?.trim()?.takeIf { it.isNotEmpty() }
        if (explicit != null) {
            val file = File(explicit)
            if (file.isFile) return file
        }

        val (platformDir, relativeExePaths) = platformExecutableSpec()
        // Deliberately no working-directory search: executing a binary found
        // relative to the process CWD would let any writable startup directory
        // plant code. Use -Dservo.bin.path/SERVO_BIN_PATH or the per-user cache.
        val roots = buildList {
            System.getProperty("user.home")?.trim()?.takeIf { it.isNotEmpty() }?.let { home ->
                add(File(home, ".servo_webview/prebuilt/$platformDir"))
            }
        }
        for (root in roots) {
            for (rel in relativeExePaths) {
                val candidate = File(root, rel)
                if (candidate.isFile) {
                    return candidate
                }
            }
        }
        return null
    }

    internal fun platformExecutableSpec(): Pair<String, List<String>> {
        val os = System.getProperty("os.name").lowercase(Locale.ROOT)
        val archRaw = System.getProperty("os.arch").lowercase(Locale.ROOT)
        val arch = if (archRaw.contains("aarch64") || archRaw.contains("arm64")) "aarch64" else "x86_64"
        return when {
            os.contains("win") -> "windows-$arch" to listOf("servo/servoshell.exe", "servoshell.exe")
            os.contains("mac") || os.contains("darwin") -> "macos-$arch" to listOf(
                "Servo.app/Contents/MacOS/servoshell",
                "servo/Servo.app/Contents/MacOS/servoshell",
                "servo/servoshell",
                "servoshell",
            )
            else -> "linux-$arch" to listOf("servo/servo", "servo/servoshell", "servo", "servoshell")
        }
    }
}

internal class ServoPrebuiltController(
    private val executable: File,
    private val state: WebViewState,
    private val onFrame: (ImageBitmap) -> Unit,
    private val onMessage: ((String) -> Unit)? = null,
    private val onConsoleMessage: ((WebViewConsoleMessage) -> Unit)? = null,
    private val onShouldOverrideUrl: ((String) -> Boolean)? = null,
) : WebViewPlatformController {
    private val runtimeScripts = CopyOnWriteArrayList(state.settings.userScripts)
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .build()

    private sealed interface WorkerTask {
        class Action(val block: (String) -> Unit) : WorkerTask
        class Scroll(var dx: Float, var dy: Float, var x: Int, var y: Int) : WorkerTask
    }

    private val queueLock = ReentrantLock()
    private val queueSignal = queueLock.newCondition()
    private val pendingCommands = ArrayDeque<WorkerTask>()
    private var pendingMouseMoveCssPos: Pair<Int, Int>? = null
    private var lastSentMouseMoveCssPos: Pair<Int, Int>? = null
    private var lastMouseMoveSentAtMs: Long = 0L
    private var needsFrameCapture: Boolean = true
    private var needsMetadataSync: Boolean = true
    private var activeBurstUntilMs: Long = 0L

    private val decodeLock = ReentrantLock()
    private val decodeSignal = decodeLock.newCondition()
    private val latestBase64Frame = AtomicReference<String?>(null)

    private val closed = AtomicBoolean(false)
    private val desiredCssWidth = AtomicInteger(800)
    private val desiredCssHeight = AtomicInteger(600)
    private val activeCssWidth = AtomicInteger(800)
    private val activeCssHeight = AtomicInteger(600)

    @Volatile
    private var workerThread: Thread? = null

    @Volatile
    private var decodeThread: Thread? = null

    @Volatile
    private var process: Process? = null

    @Volatile
    private var shutdownHook: Thread? = null

    @Volatile
    private var baseUrl: String = ""

    @Volatile
    private var sessionId: String? = null

    @Volatile
    private var lastPngBytes: ByteArray? = null

    @Volatile
    private var lastKnownUrl: String? = null

    @Volatile
    private var lastKnownTitle: String? = null

    private val history = mutableListOf<String>()
    private var historyIndex: Int = -1

    fun start(initialWidthPx: Int, initialHeightPx: Int, scaleFactor: Float, onReady: () -> Unit) {
        val safeScale = scaleFactor.coerceAtLeast(0.5f)
        val initW = (initialWidthPx / safeScale).roundToInt().coerceAtLeast(100)
        val initH = (initialHeightPx / safeScale).roundToInt().coerceAtLeast(100)
        desiredCssWidth.set(initW)
        desiredCssHeight.set(initH)
        activeCssWidth.set(initW)
        activeCssHeight.set(initH)

        // Offload Base64 + PNG Skia decoding from the WebDriver thread and drop stale frames.
        val decoder = Thread({
            runDecodeLoop()
        }, "servo-frame-decoder").apply {
            isDaemon = true
        }
        decodeThread = decoder
        decoder.start()

        val thread = Thread({
            // Use 1.0 render DPR for headless screenshot transport to keep frame encode/decode fast.
            runWorkerLoop(initW, initH, 1.0f, onReady)
        }, "servo-prebuilt-webdriver").apply {
            isDaemon = true
        }
        workerThread = thread
        thread.start()
    }

    private fun runWorkerLoop(
        launchCssW: Int,
        launchCssH: Int,
        safeScale: Float,
        onReady: () -> Unit,
    ) {
        try {
            if (!executable.canExecute()) {
                executable.setExecutable(true)
            }
            val port = ServerSocket(0).use { it.localPort }
            baseUrl = "http://127.0.0.1:$port"

            val args = listOf(
                executable.absolutePath,
                "--headless",
                "--webdriver=$port",
                "--window-size=${launchCssW}x${launchCssH}",
                "--device-pixel-ratio=$safeScale",
                "about:blank",
            )

            val proc = ProcessBuilder(args)
                .directory(executable.parentFile)
                .redirectErrorStream(true)
                .start()
            process = proc

            Thread({
                runCatching {
                    proc.inputStream.bufferedReader().use { reader ->
                        while (reader.readLine() != null) {
                            // Drain process output
                        }
                    }
                }
            }, "servo-stdout-drain").apply {
                isDaemon = true
                start()
            }

            val hook = Thread { proc.destroyForcibly() }
            shutdownHook = hook
            runCatching { Runtime.getRuntime().addShutdownHook(hook) }

            waitForWebDriverReady(proc)
            if (closed.get()) return

            val sid = createSession()
            sessionId = sid

            val targetW = desiredCssWidth.get()
            val targetH = desiredCssHeight.get()
            if (targetW != launchCssW || targetH != launchCssH) {
                applyResize(sid, targetW, targetH)
            }

            SwingUtilities.invokeLater { onReady() }

            when (val initial = state.content) {
                is WebViewContent.Url -> performLoadUrl(sid, initial.url, recordHistory = true)
                is WebViewContent.Html -> performLoadUrl(
                    sid,
                    encodeHtmlDataUrl(initial.html, initial.baseUrl, initial.mimeType, initial.encoding),
                    recordHistory = true,
                )
                is WebViewContent.File -> performLoadUrl(
                    sid,
                    normalizeFilePathToUri(initial.path),
                    recordHistory = true,
                )
            }

            captureFrame(sid)
            var lastIdleCaptureMs = System.currentTimeMillis()
            var lastMetaSyncMs = lastIdleCaptureMs
            var unchangedStreak = 0

            while (!closed.get()) {
                if (!proc.isAlive) {
                    closed.set(true)
                    SwingUtilities.invokeLater {
                        state.loadingState = WebViewLoadingState.Error
                        state.lastError = WebViewError(
                            proc.exitValue(),
                            "Servo process exited unexpectedly",
                            state.currentUrl,
                        )
                    }
                    break
                }

                var task: WorkerTask? = null
                var movePos: Pair<Int, Int>? = null
                var shouldCapture = false
                var shouldSyncMeta = false

                queueLock.withLock {
                    val now = System.currentTimeMillis()
                    val inBurst = now < activeBurstUntilMs
                    val idleIntervalMs = when {
                        inBurst -> 50L
                        unchangedStreak < 3 -> 350L
                        else -> 900L
                    }
                    if (pendingCommands.isEmpty() &&
                        pendingMouseMoveCssPos == null &&
                        !needsFrameCapture
                    ) {
                        val elapsed = now - lastIdleCaptureMs
                        val waitMs = (idleIntervalMs - elapsed).coerceAtLeast(1L)
                        queueSignal.await(waitMs, TimeUnit.MILLISECONDS)
                    }

                    if (closed.get()) return@withLock

                    if (pendingCommands.isNotEmpty()) {
                        task = pendingCommands.removeFirst()
                    } else if (pendingMouseMoveCssPos != null) {
                        val checkNow = System.currentTimeMillis()
                        if (checkNow - lastMouseMoveSentAtMs >= 120L) {
                            movePos = pendingMouseMoveCssPos
                            pendingMouseMoveCssPos = null
                            lastMouseMoveSentAtMs = checkNow
                        }
                    }

                    if (task == null) {
                        val capNow = System.currentTimeMillis()
                        val capInterval = if (capNow < activeBurstUntilMs) 50L else idleIntervalMs
                        if (needsFrameCapture || capNow - lastIdleCaptureMs >= capInterval) {
                            shouldCapture = true
                            shouldSyncMeta = needsMetadataSync || (capNow - lastMetaSyncMs >= 1500L)
                            needsFrameCapture = false
                            needsMetadataSync = false
                            lastIdleCaptureMs = capNow
                            if (shouldSyncMeta) {
                                lastMetaSyncMs = capNow
                            }
                        }
                    }
                }

                if (closed.get()) break

                when (val currentTask = task) {
                    is WorkerTask.Action -> {
                        runCatching { currentTask.block(sid) }
                        continue
                    }
                    is WorkerTask.Scroll -> {
                        val dx = normalizeScrollDelta(currentTask.dx)
                        val dy = normalizeScrollDelta(currentTask.dy)
                        if (dx != 0 || dy != 0) {
                            val body = """{"actions":[{"type":"wheel","id":"wheel","actions":[{"type":"scroll","x":${currentTask.x},"y":${currentTask.y},"deltaX":$dx,"deltaY":$dy}]}]}"""
                            runCatching { postJson("$baseUrl/session/$sid/actions", body) }
                            queueLock.withLock {
                                needsFrameCapture = true
                                activeBurstUntilMs = System.currentTimeMillis() + 500L
                            }
                        }
                        continue
                    }
                    null -> Unit
                }

                movePos?.let { (mx, my) ->
                    val prev = lastSentMouseMoveCssPos
                    if (prev == null || abs(prev.first - mx) >= 4 || abs(prev.second - my) >= 4) {
                        lastSentMouseMoveCssPos = mx to my
                        val body = """{"actions":[{"type":"pointer","id":"mouse","parameters":{"pointerType":"mouse"},"actions":[{"type":"pointerMove","duration":0,"x":$mx,"y":$my}]}]}"""
                        runCatching { postJson("$baseUrl/session/$sid/actions", body) }
                    }
                }

                if (shouldCapture) {
                    val changed = runCatching { captureFrame(sid) }.getOrDefault(false)
                    unchangedStreak = if (changed) 0 else (unchangedStreak + 1).coerceAtMost(10)
                    if (shouldSyncMeta) {
                        runCatching { syncMetadata(sid) }
                    }
                }
            }
        } catch (t: Throwable) {
            if (!closed.get()) {
                SwingUtilities.invokeLater {
                    state.loadingState = WebViewLoadingState.Error
                    state.lastError = WebViewError(
                        code = -1,
                        description = t.message ?: "Failed to start Servo process",
                        url = state.currentUrl,
                    )
                }
            }
        }
    }

    fun resize(widthPx: Int, heightPx: Int, scaleFactor: Float) {
        val safeScale = scaleFactor.coerceAtLeast(0.5f)
        val newW = (widthPx / safeScale).roundToInt().coerceAtLeast(100)
        val newH = (heightPx / safeScale).roundToInt().coerceAtLeast(100)
        val prevW = desiredCssWidth.getAndSet(newW)
        val prevH = desiredCssHeight.getAndSet(newH)
        if (newW == prevW && newH == prevH) return
        enqueueCommand { sid ->
            applyResize(sid, desiredCssWidth.get(), desiredCssHeight.get())
        }
    }

    private fun applyResize(sid: String, cssW: Int, cssH: Int) {
        if (cssW == activeCssWidth.get() && cssH == activeCssHeight.get()) return
        runCatching {
            postJson("$baseUrl/session/$sid/window/rect", """{"width":$cssW,"height":$cssH}""")
            activeCssWidth.set(cssW)
            activeCssHeight.set(cssH)
            queueLock.withLock {
                needsFrameCapture = true
                activeBurstUntilMs = System.currentTimeMillis() + 400L
            }
        }
    }

    private fun toCssPoint(xPx: Float, yPx: Float, viewWidthPx: Int, viewHeightPx: Int): Pair<Int, Int> {
        val cssW = activeCssWidth.get().coerceAtLeast(1)
        val cssH = activeCssHeight.get().coerceAtLeast(1)
        val vw = viewWidthPx.coerceAtLeast(1)
        val vh = viewHeightPx.coerceAtLeast(1)
        val x = ((xPx / vw) * cssW).roundToInt().coerceIn(0, cssW - 1)
        val y = ((yPx / vh) * cssH).roundToInt().coerceIn(0, cssH - 1)
        return x to y
    }

    fun sendMouseMove(xPx: Float, yPx: Float, viewWidthPx: Int, viewHeightPx: Int) {
        val cssPos = toCssPoint(xPx, yPx, viewWidthPx, viewHeightPx)
        queueLock.withLock {
            pendingMouseMoveCssPos = cssPos
            queueSignal.signalAll()
        }
    }

    fun sendMouseButton(
        button: Int,
        pressed: Boolean,
        xPx: Float,
        yPx: Float,
        viewWidthPx: Int,
        viewHeightPx: Int,
    ) {
        val (cx, cy) = toCssPoint(xPx, yPx, viewWidthPx, viewHeightPx)
        val actionType = if (pressed) "pointerDown" else "pointerUp"
        enqueueCommand(clearMove = true) { sid ->
            val body = """{"actions":[{"type":"pointer","id":"mouse","parameters":{"pointerType":"mouse"},"actions":[{"type":"pointerMove","duration":0,"x":$cx,"y":$cy},{"type":"$actionType","button":$button}]}]}"""
            postJson("$baseUrl/session/$sid/actions", body)
            if (!pressed) {
                queueLock.withLock {
                    needsFrameCapture = true
                    needsMetadataSync = true
                    activeBurstUntilMs = System.currentTimeMillis() + 600L
                }
            }
        }
    }

    fun sendWheel(
        deltaXPx: Float,
        deltaYPx: Float,
        xPx: Float,
        yPx: Float,
        viewWidthPx: Int,
        viewHeightPx: Int,
    ) {
        if (closed.get()) return
        val (cx, cy) = toCssPoint(xPx, yPx, viewWidthPx, viewHeightPx)
        queueLock.withLock {
            val tail = pendingCommands.lastOrNull()
            if (tail is WorkerTask.Scroll) {
                tail.dx += deltaXPx
                tail.dy += deltaYPx
                tail.x = cx
                tail.y = cy
            } else {
                pendingCommands.addLast(WorkerTask.Scroll(deltaXPx, deltaYPx, cx, cy))
            }
            queueSignal.signalAll()
        }
    }

    fun sendKey(keyString: String, pressed: Boolean) {
        if (keyString.isEmpty()) return
        val actionType = if (pressed) "keyDown" else "keyUp"
        val escaped = escapeJson(keyString)
        enqueueCommand { sid ->
            val body = """{"actions":[{"type":"key","id":"keyboard","actions":[{"type":"$actionType","value":"$escaped"}]}]}"""
            postJson("$baseUrl/session/$sid/actions", body)
            if (!pressed) {
                queueLock.withLock {
                needsFrameCapture = true
                activeBurstUntilMs = System.currentTimeMillis() + 400L
            }
            }
        }
    }

    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        state.content = WebViewContent.Url(url, additionalHttpHeaders)
        state.lastError = null
        enqueueCommand(clearMove = true) { sid ->
            performLoadUrl(sid, url, recordHistory = true)
            queueLock.withLock {
                needsFrameCapture = true
                needsMetadataSync = true
            }
        }
    }

    override fun loadHtml(
        html: String,
        baseUrl: String?,
        mimeType: String,
        encoding: String,
    ) {
        state.content = WebViewContent.Html(html, baseUrl, mimeType, encoding)
        state.lastError = null
        val dataUrl = encodeHtmlDataUrl(html, baseUrl, mimeType, encoding)
        enqueueCommand(clearMove = true) { sid ->
            performLoadUrl(sid, dataUrl, recordHistory = true)
            queueLock.withLock {
                needsFrameCapture = true
                needsMetadataSync = true
            }
        }
    }

    override fun loadFile(filePath: String) {
        val uri = normalizeFilePathToUri(filePath)
        state.content = WebViewContent.File(filePath)
        state.lastError = null
        enqueueCommand(clearMove = true) { sid ->
            performLoadUrl(sid, uri, recordHistory = true)
            queueLock.withLock {
                needsFrameCapture = true
                needsMetadataSync = true
            }
        }
    }

    override fun reload() {
        state.lastError = null
        enqueueCommand(clearMove = true) { sid ->
            SwingUtilities.invokeLater {
                state.loadingState = WebViewLoadingState.Loading
                state.progress = 0.3f
            }
            val refreshError = runCatching { postJson("$baseUrl/session/$sid/refresh", "{}") }.exceptionOrNull()
            if (refreshError == null) {
                installRuntimeHooksAndScripts(sid)
                SwingUtilities.invokeLater {
                    if (state.lastError == null || state.loadingState != WebViewLoadingState.Error) {
                        state.loadingState = WebViewLoadingState.Finished
                    }
                    state.progress = 1f
                }
            } else {
                SwingUtilities.invokeLater {
                    state.loadingState = WebViewLoadingState.Error
                    state.lastError = WebViewError(
                        code = -1,
                        description = refreshError.message ?: "Reload failed",
                        url = state.currentUrl,
                    )
                    state.progress = 1f
                }
            }
            queueLock.withLock {
                needsFrameCapture = true
                needsMetadataSync = true
            }
        }
    }

    override fun stopLoading() {
        // Not exposed by WebDriver
    }

    override fun goBack() {
        enqueueCommand(clearMove = true) { sid ->
            if (historyIndex > 0) {
                historyIndex--
            }
            runCatching { postJson("$baseUrl/session/$sid/back", "{}") }
            updateHistoryFlags()
            queueLock.withLock {
                needsFrameCapture = true
                needsMetadataSync = true
            }
        }
    }

    override fun goForward() {
        enqueueCommand(clearMove = true) { sid ->
            if (historyIndex in 0 until history.lastIndex) {
                historyIndex++
            }
            runCatching { postJson("$baseUrl/session/$sid/forward", "{}") }
            updateHistoryFlags()
            queueLock.withLock {
                needsFrameCapture = true
                needsMetadataSync = true
            }
        }
    }

    override fun setZoom(zoom: Float) {
        if (!state.settings.supportZoom) return
        val clamped = zoom.clampZoom()
        state.zoom = clamped
        evaluateJavaScript("if(document.documentElement){document.documentElement.style.zoom='$clamped';}")
    }

    override fun scrollBy(x: Int, y: Int) {
        evaluateJavaScript("window.scrollBy($x,$y);")
    }

    override fun scrollTo(x: Int, y: Int) {
        evaluateJavaScript("window.scrollTo($x,$y);")
    }

    override fun addUserScript(script: WebViewUserScript) {
        if (runtimeScripts.contains(script)) return
        runtimeScripts.add(script)
        if (state.loadingState == WebViewLoadingState.Finished && state.settings.javaScriptEnabled) {
            evaluateJavaScript(script.source)
        }
    }

    override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
        if (!state.settings.javaScriptEnabled) {
            SwingUtilities.invokeLater { onResult?.invoke(null) }
            return
        }
        enqueueCommand { sid ->
            val result = runCatching { executeEvaluation(sid, script) }.getOrNull()
            SwingUtilities.invokeLater { onResult?.invoke(result) }
            queueLock.withLock {
                needsFrameCapture = true
                activeBurstUntilMs = System.currentTimeMillis() + 400L
            }
        }
    }

    /** Evaluate expressions + statements; raw function-body `return` remains supported. */
    private fun executeEvaluation(sid: String, script: String): String? {
        val trimmed = script.trim()
        if (trimmed.isEmpty()) return null
        val startsWithReturn = RETURN_AT_START_REGEX.containsMatchIn(trimmed) ||
            RETURN_AFTER_STATEMENT_REGEX.containsMatchIn(trimmed)
        val scriptToRun = if (startsWithReturn) {
            script
        } else {
            // `eval` receives the complete expression or statement sequence. The outer
            // WebDriver function returns the inner result. We always pass source as data;
            // no string concatenation of untrusted source into a JS string literal.
            val sourceLiteral = "\"" + escapeJson(script) + "\""
            "return eval($sourceLiteral);"
        }
        if (startsWithReturn) return executeSyncRawOrThrow(sid, scriptToRun)
        return try {
            executeSyncRawOrThrow(sid, scriptToRun)
        } catch (t: Throwable) {
            // Servo reports parse/compilation failure for syntax invalid in `eval(...)`.
            // Retry only on compilation failure; never re-run runtime side effects/errors.
            if (!isJavaScriptCompilationFailure(t)) throw t
            executeSyncRawOrThrow(sid, script)
        }
    }

    private fun executeSyncRaw(sid: String, script: String): String? = runCatching {
        executeSyncRawOrThrow(sid, script)
    }.getOrNull()

    private fun executeSyncRawOrThrow(sid: String, script: String): String? {
        val resp = postJson(
            "$baseUrl/session/$sid/execute/sync",
            """{"script":"${escapeJson(script)}","args":[]}""",
        )
        return extractJsonValue(resp)
    }

    private fun installRuntimeHooksAndScripts(sid: String) {
        if (!state.settings.javaScriptEnabled) return
        if (state.settings.enableMessageBridge || onConsoleMessage != null) {
            val shim = """
                (function() {
                    if (!window.__servoMsgQueue) window.__servoMsgQueue = [];
                    if (!window.__servoConsoleQueue) window.__servoConsoleQueue = [];
                    if (${state.settings.enableMessageBridge} && !window.servoWebView) {
                        window.servoWebView = {
                            postMessage: function(m) {
                                window.__servoMsgQueue.push(typeof m === 'string' ? m : JSON.stringify(m));
                            }
                        };
                    }
                    if (!window.__servoConsoleHooked && ${onConsoleMessage != null}) {
                        window.__servoConsoleHooked = true;
                        function safeToString(a) {
                            try { return String(a); } catch (e1) {}
                            try { return Object.prototype.toString.call(a); } catch (e2) {}
                            return '[unserializable]';
                        }
                        function stringifyArg(a) {
                            if (typeof a === 'string') return a;
                            if (typeof a === 'undefined') return 'undefined';
                            if (a === null) return 'null';
                            if (typeof a === 'number' || typeof a === 'boolean') return String(a);
                            if (typeof a === 'bigint' || typeof a === 'symbol' || typeof a === 'function') return safeToString(a);
                            try { var s = JSON.stringify(a); if (typeof s === 'string') return s; } catch (e) {}
                            return safeToString(a);
                        }
                        function renderArgs(args) {
                            var parts = [];
                            for (var i = 0; i < args.length; i++) {
                                try { parts.push(stringifyArg(args[i])); }
                                catch (e) { try { parts.push(safeToString(args[i])); } catch (e2) { parts.push('[unserializable]'); } }
                            }
                            return parts.join(' ');
                        }
                        ['debug','log','info','warn','error'].forEach(function(lvl) {
                            var orig = console[lvl];
                            console[lvl] = function() {
                                try { window.__servoConsoleQueue.push(lvl + '|' + renderArgs(arguments)); } catch (e) {}
                                if (orig) return orig.apply(console, arguments);
                            };
                        });
                    }
                })();
            """.trimIndent()
            executeSyncRaw(sid, shim)
        }
        runtimeScripts.forEach { script ->
            executeSyncRaw(sid, script.source)
        }
        if (state.zoom != 1.0f && state.settings.supportZoom) {
            executeSyncRaw(sid, "if(document.documentElement){document.documentElement.style.zoom='${state.zoom}';}")
        }
    }

    private fun drainQueuedBridgeAndConsole(sid: String) {
        if (!state.settings.javaScriptEnabled) return
        if (onMessage == null && onConsoleMessage == null) return
        val raw = executeSyncRaw(
            sid,
            """
            (function() {
                var msgs = (window.__servoMsgQueue || []).splice(0);
                var logs = (window.__servoConsoleQueue || []).splice(0);
                if (msgs.length === 0 && logs.length === 0) return "";
                return msgs.map(function(m) { return "M:" + encodeURIComponent(m); })
                    .concat(logs.map(function(l) { return "C:" + encodeURIComponent(l); }))
                    .join("\n");
            })();
            """.trimIndent(),
        )
        if (raw.isNullOrEmpty()) return
        raw.split('\n').forEach { entry ->
            when {
                entry.startsWith("M:") -> {
                    if (state.settings.enableMessageBridge) {
                        val payload = decodeTransport(entry.removePrefix("M:"))
                        SwingUtilities.invokeLater { onMessage?.invoke(payload) }
                    }
                }
                entry.startsWith("C:") -> {
                    val body = decodeTransport(entry.removePrefix("C:"))
                    val sep = body.indexOf('|')
                    val lvlName = if (sep > 0) body.substring(0, sep) else "log"
                    val msg = if (sep > 0) body.substring(sep + 1) else body
                    val level = when (lvlName.lowercase()) {
                        "debug" -> ConsoleLevel.DEBUG
                        "info" -> ConsoleLevel.INFO
                        "warn" -> ConsoleLevel.WARN
                        "error" -> ConsoleLevel.ERROR
                        else -> ConsoleLevel.LOG
                    }
                    SwingUtilities.invokeLater {
                        onConsoleMessage?.invoke(WebViewConsoleMessage(level, msg))
                    }
                }
            }
        }
    }

    fun shutdown() {
        if (!closed.compareAndSet(false, true)) return
        queueLock.withLock {
            pendingCommands.clear()
            pendingMouseMoveCssPos = null
            queueSignal.signalAll()
        }
        decodeLock.withLock {
            latestBase64Frame.set(null)
            decodeSignal.signalAll()
        }
        workerThread?.interrupt()
        decodeThread?.interrupt()
        val sid = sessionId
        sessionId = null
        if (sid != null && baseUrl.isNotEmpty()) {
            // Session cleanup hits the network; never block the disposing
            // (often EDT) thread on it.
            val sessionUrl = "$baseUrl/session/$sid"
            Thread({ runCatching { delete(sessionUrl) } }, "servo-session-delete").apply {
                isDaemon = true
                start()
            }
        }
        val proc = process
        process = null
        proc?.destroyForcibly()
        shutdownHook?.let { hook ->
            runCatching { Runtime.getRuntime().removeShutdownHook(hook) }
        }
        shutdownHook = null
    }

    private fun enqueueCommand(clearMove: Boolean = false, block: (String) -> Unit) {
        if (closed.get()) return
        queueLock.withLock {
            if (clearMove) {
                pendingMouseMoveCssPos = null
            }
            pendingCommands.addLast(WorkerTask.Action(block))
            queueSignal.signalAll()
        }
    }

    private fun performLoadUrl(sid: String, url: String, recordHistory: Boolean) {
        if (!url.startsWith("data:") && onShouldOverrideUrl?.invoke(url) == true) {
            return
        }
        SwingUtilities.invokeLater {
            state.loadingState = WebViewLoadingState.Loading
            state.progress = 0.25f
            state.lastError = null
            if (!url.startsWith("data:")) {
                state.currentUrl = url
            }
        }
        try {
            // Drain bridge/console queues from the outgoing document first;
            // hooks installed after navigation can only see the new document.
            runCatching { drainQueuedBridgeAndConsole(sid) }
            postJson("$baseUrl/session/$sid/url", """{"url":"${escapeJson(url)}"}""")
            if (recordHistory) {
                if (historyIndex < history.lastIndex) {
                    history.subList(historyIndex + 1, history.size).clear()
                }
                if (history.lastOrNull() != url) {
                    history.add(url)
                    historyIndex = history.lastIndex
                    // Bound retention: data-URL entries embed full HTML documents.
                    while (history.size > 50) {
                        history.removeAt(0)
                        historyIndex--
                    }
                }
                updateHistoryFlags()
            }
            installRuntimeHooksAndScripts(sid)
            syncMetadata(sid)
            SwingUtilities.invokeLater {
                state.loadingState = WebViewLoadingState.Finished
                state.progress = 1f
            }
        } catch (t: Throwable) {
            SwingUtilities.invokeLater {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(-1, t.message ?: "Failed to load URL", url)
            }
        }
    }

    private fun runDecodeLoop() {
        while (!closed.get()) {
            var base64: String? = latestBase64Frame.getAndSet(null)
            if (base64 == null) {
                decodeLock.withLock {
                    while (!closed.get() && latestBase64Frame.get() == null) {
                        decodeSignal.await()
                    }
                    base64 = latestBase64Frame.getAndSet(null)
                }
            }
            val payload = base64 ?: continue
            if (closed.get()) break
            runCatching {
                val pngBytes = Base64.getDecoder().decode(payload)
                val prev = lastPngBytes
                if (prev != null && prev.contentEquals(pngBytes)) {
                    return@runCatching
                }
                lastPngBytes = pngBytes
                val bitmap = SkiaImage.makeFromEncoded(pngBytes).toComposeImageBitmap()
                SwingUtilities.invokeLater {
                    if (!closed.get()) {
                        onFrame(bitmap)
                    }
                }
            }
        }
    }

    private var lastSubmittedBase64: String? = null

    private fun captureFrame(sid: String): Boolean {
        val resp = get("$baseUrl/session/$sid/screenshot")
        val base64 = extractJsonStringField(resp, "value") ?: return false
        if (base64 == lastSubmittedBase64) {
            return false
        }
        lastSubmittedBase64 = base64
        latestBase64Frame.set(base64)
        decodeLock.withLock {
            decodeSignal.signal()
        }
        return true
    }

    private fun syncMetadata(sid: String) {
        val urlResp = runCatching { get("$baseUrl/session/$sid/url") }.getOrNull()
        val titleResp = runCatching { get("$baseUrl/session/$sid/title") }.getOrNull()
        val newUrl = urlResp?.let { extractJsonStringField(it, "value") }
        val newTitle = titleResp?.let { extractJsonStringField(it, "value") }
        if (newUrl != null && newUrl != lastKnownUrl) {
            lastKnownUrl = newUrl
            if (!newUrl.startsWith("data:")) {
                // A back/forward traversal revisits an adjacent entry: move the
                // index instead of treating it as a fresh navigation (which
                // would truncate the forward stack and break Forward).
                val backIndex = historyIndex - 1
                val forwardIndex = historyIndex + 1
                when {
                    backIndex >= 0 && history[backIndex] == newUrl -> {
                        historyIndex = backIndex
                        updateHistoryFlags()
                    }

                    forwardIndex <= history.lastIndex && history[forwardIndex] == newUrl -> {
                        historyIndex = forwardIndex
                        updateHistoryFlags()
                    }

                    history.lastOrNull() != newUrl && newUrl != "about:blank" -> {
                        if (historyIndex < history.lastIndex) {
                            history.subList(historyIndex + 1, history.size).clear()
                        }
                        history.add(newUrl)
                        historyIndex = history.lastIndex
                        while (history.size > 50) {
                            history.removeAt(0)
                            historyIndex--
                        }
                        updateHistoryFlags()
                    }
                }
                SwingUtilities.invokeLater { state.currentUrl = newUrl }
            }
        }
        if (newTitle != lastKnownTitle) {
            lastKnownTitle = newTitle
            SwingUtilities.invokeLater { state.pageTitle = newTitle?.ifBlank { null } }
        }
        drainQueuedBridgeAndConsole(sid)
    }

    private fun updateHistoryFlags() {
        val back = historyIndex > 0
        val forward = historyIndex in 0 until history.lastIndex
        SwingUtilities.invokeLater {
            state.canGoBack = back
            state.canGoForward = forward
        }
    }

    private fun waitForWebDriverReady(proc: Process) {
        repeat(40) {
            if (closed.get() || !proc.isAlive) {
                error("Servo process terminated before WebDriver became ready")
            }
            val ready = runCatching {
                val resp = get("$baseUrl/status")
                resp.contains("\"ready\":true")
            }.getOrDefault(false)
            if (ready) return
            Thread.sleep(200)
        }
        error("Timed out waiting for Servo WebDriver server on $baseUrl")
    }

    private fun createSession(): String {
        val resp = postJson("$baseUrl/session", """{"capabilities":{}}""")
        return extractJsonStringField(resp, "sessionId")
            ?: error("WebDriver did not return sessionId: $resp")
    }

    private fun get(url: String): String {
        val req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(10))
            .GET()
            .build()
        val resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
        if (resp.statusCode() !in 200..299) {
            error("HTTP ${resp.statusCode()} from GET $url: ${resp.body()}")
        }
        return resp.body()
    }

    private fun postJson(url: String, json: String): String {
        val req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
            .build()
        val resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
        if (resp.statusCode() !in 200..299) {
            error("HTTP ${resp.statusCode()} from POST $url: ${resp.body()}")
        }
        return resp.body()
    }

    private fun delete(url: String) {
        val req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(3))
            .DELETE()
            .build()
        http.send(req, HttpResponse.BodyHandlers.discarding())
    }
}

private fun decodeTransport(value: String): String = runCatching {
    URLDecoder.decode(value, StandardCharsets.UTF_8)
}.getOrDefault(value)

private val RETURN_AT_START_REGEX = Regex("""^return\b""")
private val RETURN_AFTER_STATEMENT_REGEX = Regex("""(?:;|\n)\s*return\b""")

private fun isJavaScriptCompilationFailure(error: Throwable): Boolean {
    val message = error.message.orEmpty()
    return message.contains("CompilationFailure", ignoreCase = true) ||
        message.contains("Unexpected token", ignoreCase = true)
}

private fun normalizeScrollDelta(raw: Float): Int {
    if (abs(raw) < 0.001f) return 0
    val rounded = raw.roundToInt()
    if (rounded != 0) return rounded
    return if (raw > 0f) 1 else -1
}

internal fun encodeHtmlDataUrl(
    html: String,
    baseUrl: String? = null,
    mimeType: String = "text/html",
    encoding: String = "UTF-8",
): String {
    val safeMime = mimeType.trim().ifEmpty { "text/html" }
    val safeEncoding = encoding.trim().ifEmpty { "UTF-8" }
    val preparedHtml = injectBaseUrlIntoHtml(html, baseUrl, safeMime)
    val encoded = URLEncoder.encode(preparedHtml, StandardCharsets.UTF_8).replace("+", "%20")
    return "data:$safeMime;charset=$safeEncoding,$encoded"
}

private fun escapeJson(value: String): String {
    val sb = StringBuilder(value.length + 8)
    for (ch in value) {
        when (ch) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (ch.code < 0x20) {
                sb.append("\\u%04x".format(ch.code))
            } else {
                sb.append(ch)
            }
        }
    }
    return sb.toString()
}

private fun extractJsonStringField(json: String, field: String): String? {
    val key = "\"$field\""
    val keyIdx = json.indexOf(key)
    if (keyIdx < 0) return null
    val colonIdx = json.indexOf(':', keyIdx + key.length)
    if (colonIdx < 0) return null
    var i = colonIdx + 1
    while (i < json.length && json[i].isWhitespace()) i++
    if (i >= json.length || json[i] != '"') return null
    i++
    val out = StringBuilder()
    while (i < json.length) {
        val c = json[i++]
        if (c == '"') return out.toString()
        if (c == '\\' && i < json.length) {
            val esc = json[i++]
            when (esc) {
                '"', '\\', '/' -> out.append(esc)
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                'u' -> if (i + 4 <= json.length) {
                    val hex = json.substring(i, i + 4)
                    out.append(hex.toInt(16).toChar())
                    i += 4
                }
                else -> out.append(esc)
            }
        } else {
            out.append(c)
        }
    }
    return null
}

private fun extractJsonValue(json: String): String? {
    extractJsonStringField(json, "value")?.let { return it }
    val keyIdx = json.indexOf("\"value\"")
    if (keyIdx < 0) return null
    var i = json.indexOf(':', keyIdx + 7)
    if (i < 0) return null
    i++
    while (i < json.length && json[i].isWhitespace()) i++
    if (i >= json.length) return null
    val raw = when (json[i]) {
        '{', '[' -> {
            // Scan to the matching close bracket, respecting nested
            // structures and strings (never blindly strip a trailing brace).
            var depth = 0
            var inString = false
            var escaped = false
            var end = -1
            var j = i
            while (j < json.length) {
                val c = json[j]
                if (inString) {
                    when {
                        escaped -> escaped = false
                        c == '\\' -> escaped = true
                        c == '"' -> inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        '{', '[' -> depth++
                        '}', ']' -> {
                            depth--
                            if (depth == 0) {
                                end = j
                                break
                            }
                        }
                    }
                }
                j++
            }
            if (end < 0) return null
            json.substring(i, end + 1)
        }

        '"' -> return null // String values are handled by extractJsonStringField above.

        else -> {
            var j = i
            while (j < json.length && json[j] !in charArrayOf(',', '}', ' ', '\n', '\r', '\t')) {
                j++
            }
            json.substring(i, j)
        }
    }
    return if (raw == "null") null else raw
}
