package ngga.ring.servo_webview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ngga.ring.servo_webview.webview.ScriptInjectionTime
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.WebViewSettings
import ngga.ring.servo_webview.webview.WebViewUserScript
import ngga.ring.servo_webview.webview.clampZoom
import ngga.ring.servo_webview.webview.rememberWebViewNavigator
import ngga.ring.servo_webview.webview.rememberWebViewStateWithHtml
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Immutable
private data class WebLabColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val borderStrong: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val teal: Color,
    val tealSoft: Color,
    val indigo: Color,
    val indigoSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val terminalBg: Color,
    val terminalText: Color,
    val terminalMuted: Color,
    val error: Color,
    val errorSoft: Color,
)

private val LightWebColors = WebLabColors(
    isDark = false,
    canvas = Color(0xFFF6F4EE),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFECE9DF),
    border = Color(0xFFE0DDD3),
    borderStrong = Color(0xFFC8C3B6),
    accent = Color(0xFFD94E28),
    onAccent = Color.White,
    accentSoft = Color(0xFFFBE9E3),
    teal = Color(0xFF0F766E),
    tealSoft = Color(0xFFD5F5F0),
    indigo = Color(0xFF3730A3),
    indigoSoft = Color(0xFFE4E8FF),
    textPrimary = Color(0xFF141517),
    textSecondary = Color(0xFF565A63),
    textMuted = Color(0xFF868B94),
    terminalBg = Color(0xFF13171D),
    terminalText = Color(0xFFE2E8F0),
    terminalMuted = Color(0xFF7D8590),
    error = Color(0xFFDC2626),
    errorSoft = Color(0xFFFEE2E2),
)

private val DarkWebColors = WebLabColors(
    isDark = true,
    canvas = Color(0xFF0B0E12),
    surface = Color(0xFF131820),
    surfaceSubtle = Color(0xFF1B222C),
    border = Color(0xFF252E3C),
    borderStrong = Color(0xFF374457),
    accent = Color(0xFFFF6B42),
    onAccent = Color(0xFF180804),
    accentSoft = Color(0xFF3B1B12),
    teal = Color(0xFF2DD4BF),
    tealSoft = Color(0xFF113533),
    indigo = Color(0xFF818CF8),
    indigoSoft = Color(0xFF1D2246),
    textPrimary = Color(0xFFF1F4F8),
    textSecondary = Color(0xFFA0A8B4),
    textMuted = Color(0xFF6B7380),
    terminalBg = Color(0xFF080B0F),
    terminalText = Color(0xFFE2E8F0),
    terminalMuted = Color(0xFF64748B),
    error = Color(0xFFF87171),
    errorSoft = Color(0xFF3B1518),
)

private enum class WebGlyph { Back, Forward, Refresh, Stop, Globe, Sun, Moon, Terminal, Trash, ZoomIn, ZoomOut }

/**
 * Halaman demo khusus target web (JS/Wasm), terpisah dari katalog sample
 * shared. Menunjukkan fitur library yang benar-benar bekerja di iframe
 * browser: muat URL/HTML lokal, navigasi, zoom/scroll, evaluasi JS
 * (callback + typed helpers), message bridge, console forwarding, user
 * scripts, state observasi, interceptions programatik, dan file chooser
 * bawaan browser — lengkap dengan panel lognya.
 */
@Composable
fun WebSampleApp() {
    val systemDark = isSystemInDarkTheme()
    var isDarkTheme by remember(systemDark) { mutableStateOf(systemDark) }
    val colors = if (isDarkTheme) DarkWebColors else LightWebColors

    val colorScheme = if (isDarkTheme) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            secondary = colors.teal,
            background = colors.canvas,
            surface = colors.surface,
            surfaceVariant = colors.surfaceSubtle,
            onSurface = colors.textPrimary,
            onSurfaceVariant = colors.textSecondary,
            outlineVariant = colors.border,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            secondary = colors.teal,
            background = colors.canvas,
            surface = colors.surface,
            surfaceVariant = colors.surfaceSubtle,
            onSurface = colors.textPrimary,
            onSurfaceVariant = colors.textSecondary,
            outlineVariant = colors.border,
        )
    }

    MaterialTheme(colorScheme = colorScheme) {
        val settings = remember {
            WebViewSettings(
                javaScriptEnabled = true,
                enableMessageBridge = true,
                bridgeAllowedOrigins = setOf("*"),
                userAgent = "ServoWebViewWebSample/1.0",
                userScripts = listOf(
                    WebViewUserScript(
                        source = "console.log('[sample-web] user script document-start aktif');",
                        injectionTime = ScriptInjectionTime.AT_DOCUMENT_START,
                    ),
                    WebViewUserScript(
                        source = "var b=document.createElement('div');" +
                            "b.textContent='Banner dari user script AT_DOCUMENT_END';" +
                            "b.style.cssText='background:#D94E28;color:#fff;padding:10px 14px;border-radius:10px;margin:14px auto;max-width:680px;font-family:sans-serif;font-size:13px;font-weight:600';" +
                            "(document.body||document.documentElement).appendChild(b);",
                        injectionTime = ScriptInjectionTime.AT_DOCUMENT_END,
                    ),
                ),
            )
        }
        val state = rememberWebViewStateWithHtml(
            html = demoHtml,
            baseUrl = "https://example.local/",
            settings = settings,
        )
        val navigator = rememberWebViewNavigator()
        val scope = rememberCoroutineScope()
        val logs = remember { mutableStateListOf<String>() }
        var addressInput by remember { mutableStateOf("https://example.local/") }

        fun log(message: String) {
            logs.add(0, message)
            while (logs.size > 80) {
                logs.removeAt(logs.lastIndex)
            }
        }

        LaunchedEffect(state.currentUrl) {
            state.currentUrl?.let { addressInput = it }
        }

        val webViewContent: @Composable () -> Unit = {
            ServoWebView(
                state = state,
                navigator = navigator,
                modifier = Modifier.fillMaxSize(),
                onMessage = { message -> log("onMessage: $message") },
                onConsoleMessage = { console ->
                    log("[${console.level.name}] ${console.message}")
                },
                onShouldOverrideUrl = { url ->
                    val blocked = url.contains("blocked.example")
                    log(
                        "onShouldOverrideUrl($url) -> " +
                            if (blocked) "DIBATALKAN" else "diizinkan",
                    )
                    blocked
                },
                onCreated = {
                    log("onCreated: engine=${state.engineName} siap")
                },
                onDispose = {
                    log("onDispose: WebView dirilis")
                },
                onDownloadStart = { download ->
                    log("onDownloadStart (web): ${download.url}")
                },
            )
        }

        val panelContent: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.canvas)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WebPanelCard(colors = colors, title = "Status Halaman") {
                    WebInfoRow(colors, "currentUrl", state.currentUrl ?: "-")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    WebInfoRow(colors, "pageTitle", state.pageTitle ?: "-")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    WebInfoRow(colors, "loadingState", state.loadingState.name)
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    WebInfoRow(colors, "progress", "${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    WebInfoRow(colors, "zoom", "${state.zoom}x")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    WebInfoRow(colors, "canGoBack/Forward", "${state.canGoBack} / ${state.canGoForward}")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    WebInfoRow(colors, "engine", "${state.engineName} (${state.engineType.name})")
                }

                WebPanelCard(colors = colors, title = "JavaScript & Bridge") {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        WebActionButton(colors, "Eval title", primary = true) {
                            navigator.evaluateJavaScript("document.title") { result ->
                                log("evaluateJavaScript(title) -> $result")
                            }
                        }
                        WebActionButton(colors, "Inject bump") {
                            navigator.injectScript("bump(); bump();") { result ->
                                log("injectScript(bump x2) -> $result")
                            }
                        }
                        WebActionButton(colors, "As Int") {
                            scope.launch {
                                val value = navigator.evaluateJavaScriptAsInt("1 + 2")
                                log("evaluateJavaScriptAsInt(1+2) -> $value")
                            }
                        }
                        WebActionButton(colors, "As Boolean") {
                            scope.launch {
                                val value = navigator.evaluateJavaScriptAsBoolean("1 < 2")
                                log("evaluateJavaScriptAsBoolean(1<2) -> $value")
                            }
                        }
                    }
                    Text(
                        text = "Di halaman remote lintas-origin, eval diblokir browser (null). Tombol di halaman demo lokal bekerja lewat bridge & console forwarding.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                WebPanelCard(colors = colors, title = "Viewport & Scroll") {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        WebIconButton(
                            glyph = WebGlyph.ZoomOut,
                            colors = colors,
                            enabled = state.settings.supportZoom,
                            onClick = { navigator.setZoom((state.zoom - 0.25f).clampZoom()) },
                        )
                        WebActionButton(colors, "${(state.zoom * 100).toInt()}%") {
                            navigator.setZoom(1.0f)
                        }
                        WebIconButton(
                            glyph = WebGlyph.ZoomIn,
                            colors = colors,
                            enabled = state.settings.supportZoom,
                            onClick = { navigator.setZoom((state.zoom + 0.25f).clampZoom()) },
                        )
                        WebActionButton(colors, "Scroll ↓") { navigator.scrollBy(0, 300) }
                        WebActionButton(colors, "Ke atas") { navigator.scrollTo(0, 0) }
                    }
                    Text(
                        text = "Klik persentase untuk reset 100%. Zoom meniru pinch-zoom Chrome sehingga layout me-reflow.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                // Terminal log card
                Surface(
                    color = colors.terminalBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.borderStrong.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            WebIcon(WebGlyph.Terminal, size = 15.dp, tint = colors.teal)
                            Text(
                                text = "Event Log",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.terminalText,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                color = Color.White.copy(alpha = 0.08f),
                                shape = CircleShape,
                            ) {
                                Text(
                                    text = "${logs.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = colors.terminalMuted,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                            if (logs.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { logs.clear() }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    WebIcon(WebGlyph.Trash, size = 13.dp, tint = colors.terminalMuted)
                                    Text(
                                        text = "Bersihkan",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.terminalMuted,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        if (logs.isEmpty()) {
                            Text(
                                text = "> Belum ada event. Klik tombol di halaman demo, atau buka URL dari address bar.",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = colors.terminalMuted,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                logs.forEach { line ->
                                    val lineColor = when {
                                        line.contains("ERROR", ignoreCase = true) ||
                                            line.contains("DIBATALKAN") -> Color(0xFFF87171)
                                        line.contains("WARN", ignoreCase = true) -> Color(0xFFFBBF24)
                                        line.contains("onMessage", ignoreCase = true) -> Color(0xFF2DD4BF)
                                        line.contains("onCreated", ignoreCase = true) -> Color(0xFF4ADE80)
                                        else -> colors.terminalText
                                    }
                                    Text(
                                        text = "› $line",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        fontFamily = FontFamily.Monospace,
                                        color = lineColor,
                                    )
                                }
                            }
                        }
                    }
                }

                WebPanelCard(colors = colors, title = "Catatan Platform Web") {
                    Text(
                        text = "• Unduhan tidak bisa dicegat dari iframe (onDownloadStart tidak terpanggil).\n" +
                            "• Header kustom tidak bisa ditempelkan ke navigasi iframe.\n" +
                            "• Klik tautan di dalam halaman tidak bisa dicegat; yang dicegat hanya loadUrl programatik.\n" +
                            "• File chooser memakai pemilih bawaan browser di dalam iframe.\n" +
                            "• User script document-start berjalan penuh di dokumen srcdoc (demo lokal).",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas),
        ) {
            // Observatory Header
            Surface(
                color = colors.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.accent),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "SERVO WEBVIEW",
                                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.8.sp),
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                            )
                            Surface(
                                color = colors.accentSoft,
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = "WEB LAB",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.accent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = "Target Browser (JS/Wasm) · engine: ${state.engineName} (${state.engineType.name})",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Surface(
                        color = colors.tealSoft,
                        shape = CircleShape,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(colors.teal),
                            )
                            Text(
                                text = "iframe",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.teal,
                            )
                        }
                    }

                    WebIconButton(
                        glyph = if (isDarkTheme) WebGlyph.Sun else WebGlyph.Moon,
                        colors = colors,
                        onClick = { isDarkTheme = !isDarkTheme },
                    )
                }
            }

            HorizontalDivider(color = colors.border)

            // Browser Chrome Address Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WebIconButton(
                        glyph = WebGlyph.Back,
                        colors = colors,
                        enabled = state.canGoBack,
                        onClick = { navigator.goBack() },
                    )
                    WebIconButton(
                        glyph = WebGlyph.Forward,
                        colors = colors,
                        enabled = state.canGoForward,
                        onClick = { navigator.goForward() },
                    )
                    if (state.isLoading) {
                        WebIconButton(
                            glyph = WebGlyph.Stop,
                            colors = colors,
                            tintOverride = colors.accent,
                            onClick = { navigator.stopLoading() },
                        )
                    } else {
                        WebIconButton(
                            glyph = WebGlyph.Refresh,
                            colors = colors,
                            onClick = { navigator.reload() },
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceSubtle)
                            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WebIcon(
                            glyph = WebGlyph.Globe,
                            size = 14.dp,
                            tint = if (addressInput.startsWith("https://")) colors.teal else colors.textMuted,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (addressInput.isEmpty()) {
                                Text(
                                    text = "Alamat (coba ketik blocked.example)...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = addressInput,
                                onValueChange = { addressInput = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = colors.textPrimary,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                ),
                                cursorBrush = SolidColor(colors.accent),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go,
                                ),
                                keyboardActions = KeyboardActions(
                                    onGo = { navigator.loadUrl(normalizeWebSampleUrl(addressInput)) },
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    WebActionButton(colors, "Buka", primary = true) {
                        navigator.loadUrl(normalizeWebSampleUrl(addressInput))
                    }
                    WebActionButton(colors, "Demo lokal") {
                        navigator.loadHtml(demoHtml, baseUrl = "https://example.local/")
                    }
                }

                if (state.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .background(colors.surfaceSubtle),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(state.progress.coerceIn(0.05f, 1f))
                                .height(2.5.dp)
                                .background(colors.accent),
                        )
                    }
                }
            }

            state.lastError?.let { error ->
                Surface(
                    color = colors.errorSoft,
                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Error (${error.code}): ${error.description}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "Tutup",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.error,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { state.clearError() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = colors.border)

            // Area konten responsif: panel di samping (lebar) atau di bawah (sempit)
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val isNarrow = maxWidth < 760.dp
                if (isNarrow) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1.15f).fillMaxWidth()) {
                            webViewContent()
                        }
                        HorizontalDivider(color = colors.border)
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            panelContent()
                        }
                    }
                } else {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            webViewContent()
                        }
                        VerticalDivider(color = colors.border)
                        Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                            panelContent()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebPanelCard(
    colors: WebLabColors,
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            content()
        }
    }
}

@Composable
private fun WebInfoRow(colors: WebLabColors, label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier.weight(0.45f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = colors.textPrimary,
            modifier = Modifier.weight(0.55f),
        )
    }
}

@Composable
private fun WebActionButton(
    colors: WebLabColors,
    label: String,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (primary) colors.accent else colors.surfaceSubtle,
        border = if (primary) null else BorderStroke(1.dp, colors.border),
        modifier = Modifier.defaultMinSize(minHeight = 36.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (primary) colors.onAccent else colors.textPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun WebIconButton(
    glyph: WebGlyph,
    colors: WebLabColors,
    enabled: Boolean = true,
    tintOverride: Color? = null,
    onClick: () -> Unit,
) {
    val tint = tintOverride ?: if (enabled) colors.textPrimary else colors.textMuted.copy(alpha = 0.4f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier.size(38.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            WebIcon(glyph = glyph, size = 16.dp, tint = tint)
        }
    }
}

@Composable
private fun WebIcon(
    glyph: WebGlyph,
    size: Dp,
    tint: Color,
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokePx = 1.75.dp.toPx()
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            WebGlyph.Back -> {
                val p = Path().apply {
                    moveTo(w * 0.62f, h * 0.22f)
                    lineTo(w * 0.32f, h * 0.50f)
                    lineTo(w * 0.62f, h * 0.78f)
                }
                drawPath(p, color = tint, style = stroke)
            }
            WebGlyph.Forward -> {
                val p = Path().apply {
                    moveTo(w * 0.38f, h * 0.22f)
                    lineTo(w * 0.68f, h * 0.50f)
                    lineTo(w * 0.38f, h * 0.78f)
                }
                drawPath(p, color = tint, style = stroke)
            }
            WebGlyph.Refresh -> {
                drawArc(
                    color = tint,
                    startAngle = -55f,
                    sweepAngle = 285f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, h * 0.18f),
                    size = Size(w * 0.64f, h * 0.64f),
                    style = stroke,
                )
                val arrow = Path().apply {
                    moveTo(w * 0.64f, h * 0.16f)
                    lineTo(w * 0.80f, h * 0.24f)
                    lineTo(w * 0.68f, h * 0.38f)
                }
                drawPath(arrow, color = tint, style = stroke)
            }
            WebGlyph.Stop -> {
                val pad = w * 0.27f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(pad, pad),
                    size = Size(w - pad * 2f, h - pad * 2f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = stroke,
                )
            }
            WebGlyph.Globe -> {
                val c = Offset(w * 0.5f, h * 0.5f)
                val r = w * 0.34f
                drawCircle(tint, r, c, style = stroke)
                drawLine(tint, Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokePx * 0.85f)
                drawOval(
                    color = tint,
                    topLeft = Offset(c.x - r * 0.48f, c.y - r),
                    size = Size(r * 0.96f, r * 2f),
                    style = Stroke(width = strokePx * 0.85f),
                )
            }
            WebGlyph.Sun -> {
                val c = Offset(w * 0.5f, h * 0.5f)
                drawCircle(color = tint, radius = w * 0.19f, center = c, style = stroke)
                for (i in 0 until 8) {
                    val angle = (i * 45.0) * (PI / 180.0)
                    drawLine(
                        tint,
                        Offset(c.x + (w * 0.30f) * cos(angle).toFloat(), c.y + (h * 0.30f) * sin(angle).toFloat()),
                        Offset(c.x + (w * 0.40f) * cos(angle).toFloat(), c.y + (h * 0.40f) * sin(angle).toFloat()),
                        strokePx,
                        StrokeCap.Round,
                    )
                }
            }
            WebGlyph.Moon -> {
                val p = Path().apply {
                    moveTo(w * 0.64f, h * 0.20f)
                    cubicTo(w * 0.36f, h * 0.20f, w * 0.20f, h * 0.42f, w * 0.24f, h * 0.64f)
                    cubicTo(w * 0.29f, h * 0.82f, w * 0.52f, h * 0.86f, w * 0.76f, h * 0.72f)
                    cubicTo(w * 0.54f, h * 0.74f, w * 0.42f, h * 0.54f, w * 0.46f, h * 0.36f)
                    cubicTo(w * 0.48f, h * 0.28f, w * 0.55f, h * 0.22f, w * 0.64f, h * 0.20f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
            }
            WebGlyph.Terminal -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.20f),
                    size = Size(w * 0.72f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                val prompt = Path().apply {
                    moveTo(w * 0.30f, h * 0.40f)
                    lineTo(w * 0.44f, h * 0.50f)
                    lineTo(w * 0.30f, h * 0.60f)
                }
                drawPath(prompt, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.52f, h * 0.60f), Offset(w * 0.68f, h * 0.60f), strokePx, StrokeCap.Round)
            }
            WebGlyph.Trash -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.28f), Offset(w * 0.78f, h * 0.28f), strokePx, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.20f), Offset(w * 0.62f, h * 0.20f), strokePx, StrokeCap.Round)
                val body = Path().apply {
                    moveTo(w * 0.28f, h * 0.28f)
                    lineTo(w * 0.32f, h * 0.78f)
                    lineTo(w * 0.68f, h * 0.78f)
                    lineTo(w * 0.72f, h * 0.28f)
                }
                drawPath(body, color = tint, style = stroke)
            }
            WebGlyph.ZoomIn -> {
                val c = Offset(w * 0.43f, h * 0.43f)
                drawCircle(tint, w * 0.24f, c, style = stroke)
                drawLine(tint, Offset(w * 0.61f, h * 0.61f), Offset(w * 0.82f, h * 0.82f), strokePx, StrokeCap.Round)
                drawLine(tint, Offset(c.x - w * 0.11f, c.y), Offset(c.x + w * 0.11f, c.y), strokePx, StrokeCap.Round)
                drawLine(tint, Offset(c.x, c.y - w * 0.11f), Offset(c.x, c.y + w * 0.11f), strokePx, StrokeCap.Round)
            }
            WebGlyph.ZoomOut -> {
                val c = Offset(w * 0.43f, h * 0.43f)
                drawCircle(tint, w * 0.24f, c, style = stroke)
                drawLine(tint, Offset(w * 0.61f, h * 0.61f), Offset(w * 0.82f, h * 0.82f), strokePx, StrokeCap.Round)
                drawLine(tint, Offset(c.x - w * 0.11f, c.y), Offset(c.x + w * 0.11f, c.y), strokePx, StrokeCap.Round)
            }
        }
    }
}

private fun normalizeWebSampleUrl(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return "https://example.local/"
    return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        trimmed
    } else {
        "https://$trimmed"
    }
}

private val demoHtml = """
    <!DOCTYPE html>
    <html lang="id">
      <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>ServoWebView Web Demo</title>
        <style>
          :root {
            color-scheme: light dark;
            --bg: #f6f4ee;
            --card: #ffffff;
            --text: #141517;
            --muted: #565a63;
            --border: #e0ddd3;
            --subtle: #ece9df;
            --accent: #d94e28;
          }
          @media (prefers-color-scheme: dark) {
            :root {
              --bg: #0b0e12;
              --card: #131820;
              --text: #f1f4f8;
              --muted: #a0a8b4;
              --border: #252e3c;
              --subtle: #1b222c;
              --accent: #ff6b42;
            }
          }
          * { box-sizing: border-box; }
          body {
            margin: 0;
            padding: 20px;
            font-family: ui-sans-serif, system-ui, -apple-system, "Segoe UI", Roboto, sans-serif;
            background: var(--bg);
            color: var(--text);
            line-height: 1.5;
          }
          .card {
            max-width: 680px;
            margin: 0 auto;
            background: var(--card);
            border: 1px solid var(--border);
            border-radius: 16px;
            padding: 20px;
          }
          .badge {
            display: inline-block;
            font-family: ui-monospace, monospace;
            font-size: 11px;
            font-weight: 700;
            letter-spacing: 0.06em;
            text-transform: uppercase;
            color: var(--accent);
            background: color-mix(in srgb, var(--accent) 12%, transparent);
            border: 1px solid color-mix(in srgb, var(--accent) 28%, transparent);
            border-radius: 999px;
            padding: 3px 10px;
            margin-bottom: 10px;
          }
          h1 { margin: 0 0 8px 0; font-size: 20px; }
          p { margin: 0 0 12px 0; font-size: 14px; color: var(--muted); }
          .btn-row { display: flex; flex-wrap: wrap; gap: 8px; margin: 12px 0; }
          button {
            border: 1px solid var(--border);
            background: var(--subtle);
            color: var(--text);
            font-size: 13px;
            font-weight: 600;
            padding: 9px 14px;
            border-radius: 10px;
            cursor: pointer;
          }
          button.primary { background: var(--accent); border-color: var(--accent); color: #fff; }
          .pill {
            display: inline-block;
            font-family: ui-monospace, monospace;
            font-size: 13px;
            font-weight: 700;
            padding: 2px 10px;
            border-radius: 8px;
            background: var(--subtle);
            border: 1px solid var(--border);
            color: var(--text);
          }
          input[type="file"] {
            display: block;
            width: 100%;
            padding: 12px;
            border: 1.5px dashed var(--border);
            border-radius: 12px;
            background: var(--subtle);
            color: var(--text);
            margin: 10px 0;
          }
          a { color: var(--accent); font-weight: 600; text-decoration: none; }
        </style>
      </head>
      <body>
        <div class="card">
          <div class="badge">iframe · srcdoc demo</div>
          <h1>Demo Lokal ServoWebView</h1>
          <p>Counter JS: <span class="pill" id="count">0</span></p>
          <div class="btn-row">
            <button class="primary" onclick="bump()">Tambah counter</button>
            <button onclick="sendMsg()">Kirim pesan ke Kotlin</button>
            <button onclick="console.log('halo dari console.log')">console.log</button>
            <button onclick="console.warn('ini console.warn')">console.warn</button>
            <button onclick="console.error('ini console.error')">console.error</button>
          </div>
          <p>Pilih file (pemilih bawaan browser):</p>
          <input type="file" id="picker" multiple>
          <p id="out" class="pill">Belum ada file dipilih.</p>
          <p>Dari address bar di atas, coba muat <b>blocked.example</b> — navigasi programatiknya akan dibatalkan host dan tercatat di log.</p>
          <p><a href="https://example.com/">https://example.com/ (tautan in-page) →</a></p>
        </div>
        <script>
          var n = 0;
          function bump() {
            n = n + 1;
            document.getElementById('count').textContent = n;
          }
          function sendMsg() {
            if (window.servoWebView) {
              window.servoWebView.postMessage('Halo dari halaman demo web! counter=' + n);
            }
          }
          document.getElementById('picker').addEventListener('change', function(e) {
            var names = [];
            for (var i = 0; i < e.target.files.length; i++) names.push(e.target.files[i].name);
            document.getElementById('out').textContent =
              names.length ? ('Dipilih: ' + names.join(', ')) : 'Tidak ada file dipilih.';
          });
        </script>
      </body>
    </html>
""".trimIndent()
