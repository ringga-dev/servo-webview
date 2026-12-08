package ngga.ring.servo_webview.webview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.Volatile
import javax.swing.SwingUtilities
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.ImageInfo

private interface ServoInputSink {
    fun onViewportResize(widthPx: Int, heightPx: Int, density: Float)
    fun onPointerMove(xPx: Float, yPx: Float, viewSize: IntSize)
    fun onPointerButton(button: PointerButton?, pressed: Boolean, xPx: Float, yPx: Float, viewSize: IntSize)
    fun onScrollWheel(deltaX: Float, deltaY: Float, xPx: Float, yPx: Float, viewSize: IntSize)
    fun onKeyEvent(keyEvent: KeyEvent, pressed: Boolean)
}

internal class JvmServoController(
    private val state: WebViewState,
) : WebViewPlatformController {
    @Volatile
    var nativeHandle: Long = 0L

    private val jsRequestIds = AtomicLong(1L)
    private val jsCallbacks = ConcurrentHashMap<Long, (String?) -> Unit>()

    /** Serializes native calls against destroy so a freed handle is never used. */
    private val nativeLock = Any()
    private val closed = AtomicBoolean(false)
    private val addedUserScripts = state.settings.userScripts.toMutableSet()

    /** Re-arms this controller after a new engine handle is created on navigator change. */
    fun reopen() {
        synchronized(nativeLock) { closed.set(false) }
    }

    /**
     * Closes the controller exactly once: drains pending JavaScript callbacks
     * with `null` (so `evaluateJavaScriptAsync` never suspends forever) and
     * destroys the native engine while holding [nativeLock].
     */
    fun shutdown() {
        if (!closed.compareAndSet(false, true)) return
        val drained = jsCallbacks.values.toList()
        jsCallbacks.clear()
        val handle = synchronized(nativeLock) {
            val current = nativeHandle
            nativeHandle = 0L
            current
        }
        if (handle != 0L) {
            runCatching { ServoNativeBridge.nativeDestroyEngine(handle) }
        }
        drained.forEach { callback ->
            SwingUtilities.invokeLater { runCatching { callback(null) } }
        }
    }

    private inline fun withNativeHandle(block: (Long) -> Unit) {
        synchronized(nativeLock) {
            if (closed.get()) return
            val handle = nativeHandle
            if (handle != 0L) block(handle)
        }
    }

    override fun loadUrl(url: String, additionalHttpHeaders: Map<String, String>) {
        if (url.isBlank()) {
            state.loadingState = WebViewLoadingState.Error
            state.lastError = WebViewError(-1, "Invalid URL: blank URL", url)
            return
        }
        state.content = WebViewContent.Url(url, additionalHttpHeaders)
        state.lastError = null
        withNativeHandle { handle -> ServoNativeBridge.nativeLoadUrl(handle, url) }
    }

    override fun loadHtml(
        html: String,
        baseUrl: String?,
        mimeType: String,
        encoding: String,
    ) {
        state.content = WebViewContent.Html(html, baseUrl, mimeType, encoding)
        state.lastError = null
        withNativeHandle { handle -> ServoNativeBridge.nativeLoadHtml(handle, html, baseUrl, mimeType) }
    }

    override fun loadFile(filePath: String) {
        if (filePath.isBlank()) {
            state.loadingState = WebViewLoadingState.Error
            state.lastError = WebViewError(-1, "Invalid file path: blank path", filePath)
            return
        }
        state.content = WebViewContent.File(filePath)
        state.currentUrl = normalizeFilePathToUri(filePath)
        state.lastError = null
        withNativeHandle { handle -> ServoNativeBridge.nativeLoadFile(handle, filePath) }
    }

    override fun reload() {
        // Re-issue by content type: native reload does not reliably replay
        // synthetic (data-URL) documents.
        when (val content = state.content) {
            is WebViewContent.Url -> loadUrl(content.url, content.additionalHttpHeaders)
            is WebViewContent.Html -> loadHtml(
                html = content.html,
                baseUrl = content.baseUrl,
                mimeType = content.mimeType,
                encoding = content.encoding,
            )

            is WebViewContent.File -> loadFile(content.path)
        }
    }

    override fun stopLoading() {
        // Servo 0.8 WebView does not expose a dedicated stop_load API; no-op.
    }

    override fun goBack() {
        withNativeHandle { handle -> ServoNativeBridge.nativeGoBack(handle) }
    }

    override fun goForward() {
        withNativeHandle { handle -> ServoNativeBridge.nativeGoForward(handle) }
    }

    override fun setZoom(zoom: Float) {
        if (!state.settings.supportZoom) return
        val clamped = zoom.clampZoom()
        state.zoom = clamped
        withNativeHandle { handle -> ServoNativeBridge.nativeSetZoom(handle, clamped) }
    }

    override fun scrollBy(x: Int, y: Int) {
        evaluateJavaScript("window.scrollBy($x,$y);")
    }

    override fun scrollTo(x: Int, y: Int) {
        evaluateJavaScript("window.scrollTo($x,$y);")
    }

    override fun addUserScript(script: WebViewUserScript) {
        if (!addedUserScripts.add(script)) return
        var registered = false
        withNativeHandle { handle ->
            if (state.settings.javaScriptEnabled) {
                registered = true
                ServoNativeBridge.nativeAddUserScript(handle, script.source)
                if (state.loadingState == WebViewLoadingState.Finished) {
                    evaluateJavaScript(script.source)
                }
            }
        }
        if (!registered) {
            // No engine (yet): forget so a later retry is not deduped away.
            addedUserScripts.remove(script)
        }
    }

    override fun evaluateJavaScript(script: String, onResult: ((String?) -> Unit)?) {
        if (closed.get() || !state.settings.javaScriptEnabled) {
            onResult?.invoke(null)
            return
        }
        val requestId = jsRequestIds.getAndIncrement()
        if (onResult != null) {
            jsCallbacks[requestId] = onResult
        }
        var dispatched = false
        withNativeHandle { handle ->
            dispatched = true
            ServoNativeBridge.nativeEvaluateJavaScript(handle, script, requestId)
        }
        if (!dispatched && onResult != null && jsCallbacks.remove(requestId) != null) {
            // Never reached the engine and shutdown did not drain us first.
            onResult.invoke(null)
        }
    }

    fun deliverJavaScriptResult(requestId: Long, result: String?, error: String?) {
        val cb = jsCallbacks.remove(requestId) ?: return
        SwingUtilities.invokeLater {
            if (error != null) {
                state.loadingState = WebViewLoadingState.Error
                state.lastError = WebViewError(-2, error, state.currentUrl)
                runCatching { cb(null) }
            } else {
                runCatching { cb(canonicalizeJsonEncodedJsResult(result)) }
            }
        }
    }
}

/**
 * Reuses a single backing byte array across frames to eliminate extra per-frame
 * allocations and double copies between Rust JNI and Skia raster images.
 */
private class RasterFrameHolder {
    private var frameBytes: ByteArray = ByteArray(0)

    fun acquire(byteSize: Int): ByteArray {
        if (frameBytes.size < byteSize) {
            frameBytes = ByteArray(byteSize)
        }
        return frameBytes
    }

    fun toImageBitmap(width: Int, height: Int): ImageBitmap? {
        val needed = width * height * 4
        if (width <= 0 || height <= 0 || frameBytes.size < needed) return null
        val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
        return SkiaImage.makeRaster(info, frameBytes, width * 4).toComposeImageBitmap()
    }
}

private fun mapNativeConsoleLevel(level: Int): ConsoleLevel = when (level) {
    1 -> ConsoleLevel.DEBUG
    2 -> ConsoleLevel.INFO
    3 -> ConsoleLevel.WARN
    4 -> ConsoleLevel.ERROR
    else -> ConsoleLevel.LOG
}

private fun WebViewContent.toInitialUrlOrNull(): String? = when (this) {
    is WebViewContent.Url -> url
    is WebViewContent.Html -> encodeHtmlDataUrl(html, baseUrl, mimeType, encoding)
    is WebViewContent.File -> normalizeFilePathToUri(path)
}

private fun mapComposeKeyToWebDriverString(keyEvent: KeyEvent): String? = when (keyEvent.key) {
    Key.Backspace -> "\uE003"
    Key.Tab -> "\uE004"
    Key.Enter, Key.NumPadEnter -> "\uE007"
    Key.Escape -> "\uE00C"
    Key.DirectionLeft -> "\uE012"
    Key.DirectionUp -> "\uE013"
    Key.DirectionRight -> "\uE014"
    Key.DirectionDown -> "\uE015"
    Key.Delete -> "\uE017"
    else -> {
        val cp = keyEvent.utf16CodePoint
        if (cp > 0 && !Character.isISOControl(cp)) {
            String(Character.toChars(cp))
        } else {
            null
        }
    }
}

@Composable
actual fun ServoWebView(
    state: WebViewState,
    modifier: Modifier,
    navigator: WebViewNavigator,
    onMessage: ((String) -> Unit)?,
    onConsoleMessage: ((WebViewConsoleMessage) -> Unit)?,
    onShouldOverrideUrl: ((String) -> Boolean)?,
    onCreated: (() -> Unit)?,
    onDispose: (() -> Unit)?,
    onDownloadStart: ((WebViewDownloadStart) -> Unit)?,
) {
    // NOTE: `onDownloadStart` is accepted for API parity but never invoked on
    // JVM backends: neither the Servo JNI engine nor the prebuilt WebDriver
    // backend exposes a download interception hook.
    // Loading the native library may involve a network download (auto-download
    // fallback); never block composition/the EDT on it. Show a starting banner
    // until the load settles on a background dispatcher.
    var jniLoadResult by remember { mutableStateOf<Result<Unit>?>(null) }
    LaunchedEffect(Unit) {
        if (jniLoadResult == null) {
            jniLoadResult = withContext(Dispatchers.Default) { ServoNativeLoader.loadResult }
        }
    }
    val loadResult = jniLoadResult
    val prebuiltExecutable = remember(loadResult) {
        if (loadResult?.isFailure == true) ServoPrebuiltLocator.findExecutable() else null
    }

    when {
        loadResult == null -> StartingServoBanner(
            state = state,
            modifier = modifier,
        )

        loadResult.isSuccess -> JniServoWebView(
            state = state,
            modifier = modifier,
            navigator = navigator,
            onMessage = onMessage,
            onConsoleMessage = onConsoleMessage,
            onShouldOverrideUrl = onShouldOverrideUrl,
            onCreated = onCreated,
            onDispose = onDispose,
        )

        prebuiltExecutable != null -> PrebuiltServoWebView(
            executable = prebuiltExecutable,
            state = state,
            modifier = modifier,
            navigator = navigator,
            onMessage = onMessage,
            onConsoleMessage = onConsoleMessage,
            onShouldOverrideUrl = onShouldOverrideUrl,
            onCreated = onCreated,
            onDispose = onDispose,
        )

        else -> MissingServoBanner(
            jniError = loadResult.exceptionOrNull()?.message,
            state = state,
            modifier = modifier,
            navigator = navigator,
            onDispose = onDispose,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ServoSurfaceContainer(
    modifier: Modifier,
    backgroundColorArgb: Long,
    frameBitmap: ImageBitmap?,
    viewportSize: IntSize,
    onViewportSizeChange: (IntSize) -> Unit,
    inputSink: ServoInputSink,
    overlayContent: @Composable BoxScope.() -> Unit = {},
) {
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(backgroundColorArgb))
            .focusRequester(focusRequester)
            .focusable()
            .onSizeChanged { newSize ->
                if (newSize.width > 0 && newSize.height > 0 && newSize != viewportSize) {
                    onViewportSizeChange(newSize)
                    inputSink.onViewportResize(newSize.width, newSize.height, density.density)
                }
            }
            .onPointerEvent(PointerEventType.Move) { event ->
                val pos = event.changes.firstOrNull()?.position ?: return@onPointerEvent
                inputSink.onPointerMove(pos.x, pos.y, viewportSize)
            }
            .onPointerEvent(PointerEventType.Press) { event ->
                focusRequester.requestFocus()
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                change.consume()
                inputSink.onPointerButton(event.button, true, change.position.x, change.position.y, viewportSize)
            }
            .onPointerEvent(PointerEventType.Release) { event ->
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                change.consume()
                inputSink.onPointerButton(event.button, false, change.position.x, change.position.y, viewportSize)
            }
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                change.consume()
                val delta = change.scrollDelta
                inputSink.onScrollWheel(delta.x, delta.y, change.position.x, change.position.y, viewportSize)
            }
            .onPreviewKeyEvent { keyEvent ->
                val pressed = when (keyEvent.type) {
                    KeyEventType.KeyDown -> true
                    KeyEventType.KeyUp -> false
                    else -> return@onPreviewKeyEvent false
                }
                inputSink.onKeyEvent(keyEvent, pressed)
                false
            },
    ) {
        // Draw directly inside Canvas so frame updates only execute Compose's Draw phase.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val bmp = frameBitmap ?: return@Canvas
            drawImage(
                image = bmp,
                dstSize = IntSize(
                    size.width.roundToInt().coerceAtLeast(1),
                    size.height.roundToInt().coerceAtLeast(1),
                ),
                filterQuality = FilterQuality.Low,
            )
        }
        overlayContent()
    }
}

@Composable
private fun JniServoWebView(
    state: WebViewState,
    modifier: Modifier,
    navigator: WebViewNavigator,
    onMessage: ((String) -> Unit)?,
    onConsoleMessage: ((WebViewConsoleMessage) -> Unit)?,
    onShouldOverrideUrl: ((String) -> Boolean)?,
    onCreated: (() -> Unit)?,
    onDispose: (() -> Unit)?,
) {
    val controller = remember(state) { JvmServoController(state) }
    val frameBitmapState = remember { mutableStateOf<ImageBitmap?>(null) }
    val frameHolder = remember { RasterFrameHolder() }
    var viewportSize by remember { mutableStateOf(IntSize(800, 600)) }
    val density = LocalDensity.current
    val currentOnMessage = rememberUpdatedState(onMessage)
    val currentOnConsole = rememberUpdatedState(onConsoleMessage)
    val currentShouldOverride = rememberUpdatedState(onShouldOverrideUrl)

    DisposableEffect(navigator, state) {
        val initialUrl = state.content.toInitialUrlOrNull()
        val initialScripts = if (state.settings.javaScriptEnabled) {
            state.settings.userScripts
                .map { it.source }
                .takeIf { it.isNotEmpty() }
                ?.toTypedArray()
        } else {
            null
        }

        val callback = object : ServoEngineCallback {
            override fun acquireFrameArray(byteSize: Int): ByteArray = frameHolder.acquire(byteSize)

            override fun onFrameReady(width: Int, height: Int) {
                val bitmap = frameHolder.toImageBitmap(width, height) ?: return
                SwingUtilities.invokeLater {
                    frameBitmapState.value = bitmap
                }
            }

            override fun onUrlChanged(url: String) {
                SwingUtilities.invokeLater {
                    state.currentUrl = when {
                        !url.startsWith("data:", ignoreCase = true) -> url
                        // Servo reports inline HTML as a complete data: document. Keep the
                        // caller-visible base URL instead of exposing (or leaking) full HTML.
                        state.content is WebViewContent.Html ->
                            (state.content as? WebViewContent.Html)?.baseUrl
                        else -> null
                    }
                }
            }

            override fun onTitleChanged(title: String?) {
                SwingUtilities.invokeLater { state.pageTitle = title }
            }

            override fun onLoadStatusChanged(status: Int, canGoBack: Boolean, canGoForward: Boolean) {
                SwingUtilities.invokeLater {
                    state.canGoBack = canGoBack
                    state.canGoForward = canGoForward
                    when (status) {
                        0 -> {
                            state.loadingState = WebViewLoadingState.Loading
                            state.progress = 0.25f
                            state.lastError = null
                        }
                        else -> {
                            // Complete + Stopped are not error resets. Preserve an error already
                            // reported for this navigation instead of overwriting it with Finished.
                            if (state.lastError == null) {
                                state.loadingState = WebViewLoadingState.Finished
                            }
                            state.progress = 1f
                        }
                    }
                }
            }

            override fun onJavaScriptResult(requestId: Long, result: String?, error: String?) {
                controller.deliverJavaScriptResult(requestId, result, error)
            }

            override fun onMessage(message: String) {
                val handler = currentOnMessage.value ?: return
                SwingUtilities.invokeLater { handler(message) }
            }

            override fun onConsoleMessage(level: Int, message: String) {
                val handler = currentOnConsole.value ?: return
                val mapped = WebViewConsoleMessage(
                    level = mapNativeConsoleLevel(level),
                    message = message,
                )
                SwingUtilities.invokeLater { handler(mapped) }
            }

            override fun onShouldOverrideUrl(url: String): Boolean =
                // Runs on a native Servo thread: a throwing host callback must
                // never cross JNI; fail closed (block the navigation) instead.
                runCatching { currentShouldOverride.value?.invoke(url) == true }.getOrDefault(true)

            override fun onError(message: String) {
                SwingUtilities.invokeLater {
                    state.loadingState = WebViewLoadingState.Error
                    state.lastError = WebViewError(-1, message, state.currentUrl)
                }
            }
        }

        val handle = ServoNativeBridge.nativeCreateEngine(
            width = viewportSize.width.coerceAtLeast(1),
            height = viewportSize.height.coerceAtLeast(1),
            scaleFactor = density.density,
            initialUrl = initialUrl,
            userAgent = state.settings.userAgent,
            initialZoom = if (state.settings.supportZoom) state.settings.initialZoom.clampZoom() else 1.0f,
            enableMessageBridge = state.settings.javaScriptEnabled && state.settings.enableMessageBridge,
            // Always intercept natively and let the callback decide: toggling
            // the host callback null↔non-null must not recreate the engine.
            interceptNavigation = true,
            initialScripts = initialScripts,
            callback = callback,
        )
        controller.nativeHandle = handle
        controller.reopen()
        navigator.attachController(controller)

        if (handle != 0L) {
            onCreated?.invoke()
        } else {
            state.loadingState = WebViewLoadingState.Error
            state.lastError = WebViewError(-1, "Failed to create Servo engine instance", state.currentUrl)
        }

        onDispose {
            navigator.detachController(controller)
            controller.shutdown()
            onDispose?.invoke()
        }
    }

    val inputSink = remember(controller) {
        object : ServoInputSink {
            override fun onViewportResize(widthPx: Int, heightPx: Int, density: Float) {
                val handle = controller.nativeHandle
                if (handle != 0L) {
                    ServoNativeBridge.nativeResize(handle, widthPx, heightPx, density)
                }
            }

            override fun onPointerMove(xPx: Float, yPx: Float, viewSize: IntSize) {
                val handle = controller.nativeHandle
                if (handle != 0L) {
                    ServoNativeBridge.nativeSendMouseMove(handle, xPx, yPx)
                }
            }

            override fun onPointerButton(
                button: PointerButton?,
                pressed: Boolean,
                xPx: Float,
                yPx: Float,
                viewSize: IntSize,
            ) {
                val handle = controller.nativeHandle
                if (handle == 0L) return
                val btn = when (button) {
                    PointerButton.Secondary -> 1
                    PointerButton.Tertiary -> 2
                    else -> 0
                }
                ServoNativeBridge.nativeSendMouseButton(handle, btn, pressed, xPx, yPx)
            }

            override fun onScrollWheel(
                deltaX: Float,
                deltaY: Float,
                xPx: Float,
                yPx: Float,
                viewSize: IntSize,
            ) {
                val handle = controller.nativeHandle
                if (handle != 0L) {
                    ServoNativeBridge.nativeSendWheel(handle, -deltaX * 80f, -deltaY * 80f, xPx, yPx)
                }
            }

            override fun onKeyEvent(keyEvent: KeyEvent, pressed: Boolean) {
                val handle = controller.nativeHandle
                if (handle != 0L) {
                    ServoNativeBridge.nativeSendKey(
                        handle = handle,
                        keyCode = keyEvent.key.nativeKeyCode,
                        unicodeChar = keyEvent.utf16CodePoint,
                        pressed = pressed,
                    )
                }
            }
        }
    }

    ServoSurfaceContainer(
        modifier = modifier,
        backgroundColorArgb = state.settings.backgroundColorArgb,
        frameBitmap = frameBitmapState.value,
        viewportSize = viewportSize,
        onViewportSizeChange = { viewportSize = it },
        inputSink = inputSink,
    )
}

@Composable
private fun PrebuiltServoWebView(
    executable: File,
    state: WebViewState,
    modifier: Modifier,
    navigator: WebViewNavigator,
    onMessage: ((String) -> Unit)?,
    onConsoleMessage: ((WebViewConsoleMessage) -> Unit)?,
    onShouldOverrideUrl: ((String) -> Boolean)?,
    onCreated: (() -> Unit)?,
    onDispose: (() -> Unit)?,
) {
    val frameBitmapState = remember { mutableStateOf<ImageBitmap?>(null) }
    var viewportSize by remember { mutableStateOf(IntSize(800, 600)) }
    val density = LocalDensity.current
    val currentOnMessage = rememberUpdatedState(onMessage)
    val currentOnConsole = rememberUpdatedState(onConsoleMessage)
    val currentShouldOverride = rememberUpdatedState(onShouldOverrideUrl)

    val controllerHolder = remember(executable, state) {
        arrayOfNulls<ServoPrebuiltController>(1)
    }

    DisposableEffect(navigator, executable, state) {
        // Single-use controller per effect run: shutdown() latches a prebuilt
        // controller closed, so reusing a remembered instance after a
        // navigator change would leave the view blank forever.
        val controller = ServoPrebuiltController(
            executable = executable,
            state = state,
            onFrame = { frameBitmapState.value = it },
            onMessage = { msg -> currentOnMessage.value?.invoke(msg) },
            onConsoleMessage = { console -> currentOnConsole.value?.invoke(console) },
            onShouldOverrideUrl = { url ->
                runCatching { currentShouldOverride.value?.invoke(url) == true }.getOrDefault(true)
            },
        )
        controllerHolder[0] = controller
        navigator.attachController(controller)
        controller.start(
            initialWidthPx = viewportSize.width.coerceAtLeast(100),
            initialHeightPx = viewportSize.height.coerceAtLeast(100),
            scaleFactor = density.density,
            onReady = { onCreated?.invoke() },
        )
        onDispose {
            navigator.detachController(controller)
            controller.shutdown()
            if (controllerHolder[0] === controller) {
                controllerHolder[0] = null
            }
            onDispose?.invoke()
        }
    }

    val inputSink = remember(controllerHolder) {
        object : ServoInputSink {
            override fun onViewportResize(widthPx: Int, heightPx: Int, density: Float) {
                controllerHolder[0]?.resize(widthPx, heightPx, density)
            }

            override fun onPointerMove(xPx: Float, yPx: Float, viewSize: IntSize) {
                controllerHolder[0]?.sendMouseMove(xPx, yPx, viewSize.width, viewSize.height)
            }

            override fun onPointerButton(
                button: PointerButton?,
                pressed: Boolean,
                xPx: Float,
                yPx: Float,
                viewSize: IntSize,
            ) {
                val btn = when (button) {
                    PointerButton.Secondary -> 2
                    PointerButton.Tertiary -> 1
                    else -> 0
                }
                controllerHolder[0]?.sendMouseButton(btn, pressed, xPx, yPx, viewSize.width, viewSize.height)
            }

            override fun onScrollWheel(
                deltaX: Float,
                deltaY: Float,
                xPx: Float,
                yPx: Float,
                viewSize: IntSize,
            ) {
                controllerHolder[0]?.sendWheel(deltaX * 120f, deltaY * 120f, xPx, yPx, viewSize.width, viewSize.height)
            }

            override fun onKeyEvent(keyEvent: KeyEvent, pressed: Boolean) {
                val keyStr = mapComposeKeyToWebDriverString(keyEvent) ?: return
                controllerHolder[0]?.sendKey(keyStr, pressed)
            }
        }
    }

    ServoSurfaceContainer(
        modifier = modifier,
        backgroundColorArgb = state.settings.backgroundColorArgb,
        frameBitmap = frameBitmapState.value,
        viewportSize = viewportSize,
        onViewportSizeChange = { viewportSize = it },
        inputSink = inputSink,
    ) {
        if (frameBitmapState.value == null) {
            Text(
                text = if (state.lastError != null) {
                    "Servo error: ${state.lastError?.description}"
                } else {
                    "Starting Servo Browser Engine..."
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@Composable
private fun StartingServoBanner(
    state: WebViewState,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(state.settings.backgroundColorArgb)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Starting Servo Browser Engine...",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun MissingServoBanner(
    jniError: String?,
    state: WebViewState,
    modifier: Modifier,
    navigator: WebViewNavigator,
    onDispose: (() -> Unit)?,
) {
    val controller = remember(state) { JvmServoController(state) }
    val (platformDir, libName) = remember { ServoNativeLoader.platformLibrarySpec() }
    val (exeDir, exeCandidates) = remember { ServoPrebuiltLocator.platformExecutableSpec() }

    DisposableEffect(state, jniError) {
        state.loadingState = WebViewLoadingState.Error
        state.lastError = WebViewError(
            code = -1,
            description = "Neither Servo JNI ($libName) nor prebuilt Servo (${exeCandidates.firstOrNull()}) found.",
            url = state.currentUrl,
        )
        navigator.attachController(controller)
        onDispose {
            navigator.detachController(controller)
            controller.shutdown()
            onDispose?.invoke()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(state.settings.backgroundColorArgb))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Servo Browser Engine runtime not found",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Place prebuilt Servo in ~/.servo_webview/prebuilt/$exeDir/, or pass -Dservo.bin.path=... (optional native build: ./gradlew :servo_webview:buildServoNative)",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "Prebuilt directory expected at: ~/.servo_webview/prebuilt/$exeDir/",
                style = MaterialTheme.typography.bodySmall,
            )
            if (!jniError.isNullOrBlank()) {
                Text(
                    text = "JNI details: $jniError",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
