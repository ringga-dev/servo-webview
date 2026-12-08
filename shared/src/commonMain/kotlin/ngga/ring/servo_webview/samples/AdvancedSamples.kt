package ngga.ring.servo_webview.samples

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ngga.ring.servo_webview.webview.ScriptInjectionTime
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.WEBVIEW_MAX_ZOOM
import ngga.ring.servo_webview.webview.WEBVIEW_MIN_ZOOM
import ngga.ring.servo_webview.webview.WebViewSettings
import ngga.ring.servo_webview.webview.WebViewUserScript
import ngga.ring.servo_webview.webview.clampZoom
import ngga.ring.servo_webview.webview.rememberWebViewNavigator
import ngga.ring.servo_webview.webview.rememberWebViewState

private const val USER_SCRIPT_AT_START =
    "window.__servoSampleStart = true; console.log('[user-script@start] AT_DOCUMENT_START berjalan');"

private const val USER_SCRIPT_AT_END =
    "var d = document.createElement('div');" +
        "d.textContent = 'UserScript AT_DOCUMENT_END — flag AT_DOCUMENT_START = ' + window.__servoSampleStart;" +
        "d.style.cssText = 'background:#D94E28;color:#fff;padding:10px 14px;border-radius:8px;margin:10px;font-family:sans-serif;font-size:13px;font-weight:600';" +
        "(document.body || document.documentElement).appendChild(d);" +
        "console.log('[user-script@end] banner ditambahkan');"

private const val USER_SCRIPT_DYNAMIC =
    "var d2 = document.createElement('div');" +
        "d2.textContent = 'Script dinamis dari navigator.addUserScript';" +
        "d2.style.cssText = 'background:#0F766E;color:#fff;padding:10px 14px;border-radius:8px;margin:10px;font-family:sans-serif;font-size:13px;font-weight:600';" +
        "(document.body || document.documentElement).appendChild(d2);" +
        "console.log('[user-script@dynamic] banner hijau ditambahkan');"

/**
 * Contoh 10 — User script persisten.
 *
 * Dua script bawaan dari `WebViewSettings.userScripts`:
 * - AT_DOCUMENT_START: memasang `window.__servoSampleStart`.
 * - AT_DOCUMENT_END: membaca flag itu dan menambahkan banner.
 *
 * Tombol di bawah memakai `navigator.addUserScript(...)` (kedua overload)
 * yang berlaku untuk dokumen saat ini DAN muatan berikutnya, lalu memuat
 * ulang halaman agar efeknya terlihat lagi.
 */
@Composable
fun UserScriptSample() {
    val colors = SampleTheme.colors
    val settings = remember {
        WebViewSettings(
            userScripts = listOf(
                WebViewUserScript(
                    source = USER_SCRIPT_AT_START,
                    injectionTime = ScriptInjectionTime.AT_DOCUMENT_START,
                ),
                WebViewUserScript(
                    source = USER_SCRIPT_AT_END,
                    injectionTime = ScriptInjectionTime.AT_DOCUMENT_END,
                ),
            ),
        )
    }
    val state = rememberWebViewState(url = "https://example.com", settings = settings)
    val navigator = rememberWebViewNavigator()
    val logs = remember { mutableStateListOf<String>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleActionButton(
                    label = "addUserScript(script)",
                    style = SampleButtonStyle.Primary,
                    leadingGlyph = SampleIconGlyph.Code,
                    onClick = { navigator.addUserScript(WebViewUserScript(USER_SCRIPT_DYNAMIC)) },
                )
                SampleActionButton(
                    label = "addUserScript(source, START)",
                    onClick = {
                        navigator.addUserScript(
                            source = "console.log('[user-script@dynamic-start] segera jalan pada muatan berikutnya');",
                            injectionTime = ScriptInjectionTime.AT_DOCUMENT_START,
                        )
                        logs.add(0, "addUserScript(source, AT_DOCUMENT_START) terdaftar")
                    },
                )
                SampleActionButton(
                    label = "Reload halaman",
                    leadingGlyph = SampleIconGlyph.Refresh,
                    style = SampleButtonStyle.Outline,
                    onClick = { navigator.reload() },
                )
            }

            LogPanel(
                title = "Console dari user script",
                lines = logs,
                onClear = { logs.clear() },
                emptyText = "console.log dari user script akan muncul di sini.",
            )
        }

        HorizontalDivider(color = colors.border)

        ServoWebView(
            state = state,
            navigator = navigator,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            onConsoleMessage = { console ->
                logs.add(0, "[${console.level.name}] ${console.message}")
            },
        )
    }
}

private val interceptionHtml = buildStyledSampleHtml(
    title = "Interception Sample",
    badge = "onShouldOverrideUrl",
    accentHex = "#0F766E",
    bodyHtml = """
        <h1>URL Interception</h1>
        <p>Klik tautan di bawah: URL yang mengandung host terblokir akan dibatalkan Kotlin melalui <code>onShouldOverrideUrl</code>.</p>
        <p><a href="https://example.com/">https://example.com/ (diizinkan) →</a></p>
        <p><a href="https://blocked.example/">https://blocked.example/ (diblokir) →</a></p>
    """.trimIndent(),
)

/**
 * Contoh 11 — Interception URL & penanganan error.
 *
 * `onShouldOverrideUrl` mengembalikan true untuk MEMBATALKAN navigasi.
 * Error engine (bila platform melaporkannya) tampil dari `state.lastError`
 * dan bisa dibersihkan dengan `state.clearError()`.
 */
@Composable
fun InterceptionAndErrorSample() {
    val colors = SampleTheme.colors
    var blockedHost by remember { mutableStateOf("blocked.example") }
    val state = rememberWebViewState(url = "https://example.com")
    val navigator = rememberWebViewNavigator()
    val logs = remember { mutableStateListOf<String>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleInputField(
                    value = blockedHost,
                    onValueChange = { blockedHost = it },
                    label = "Host yang diblokir (substring URL)",
                    placeholder = "blocked.example",
                    modifier = Modifier.weight(1f),
                )
                SampleStatusPill(
                    text = state.loadingState.name,
                    dotColor = if (state.lastError != null) colors.error else colors.teal,
                    containerColor = if (state.lastError != null) colors.errorSoft else colors.tealSoft,
                    contentColor = if (state.lastError != null) colors.error else colors.teal,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleActionButton(
                    label = "Muat Halaman Tautan",
                    style = SampleButtonStyle.Primary,
                    leadingGlyph = SampleIconGlyph.Shield,
                    onClick = { navigator.loadHtml(interceptionHtml) },
                )
                SampleActionButton(
                    label = "Muat URL Invalid",
                    onClick = { navigator.loadUrl("https://this-site-does-not-exist.invalid/") },
                )
                SampleActionButton(
                    label = "Muat example.com",
                    style = SampleButtonStyle.Outline,
                    onClick = { navigator.loadUrl("https://example.com") },
                )
            }

            LogPanel(
                title = "Keputusan onShouldOverrideUrl",
                lines = logs,
                onClear = { logs.clear() },
                emptyText = "Klik tautan 'blocked.example' di WebView untuk melihat interception.",
            )

            state.lastError?.let { error ->
                SampleBanner(
                    message = "Error (${error.code}): ${error.description} — ${error.url ?: "-"}",
                    isError = true,
                    actionLabel = "Dismiss",
                    onAction = { state.clearError() },
                )
            }
        }

        HorizontalDivider(color = colors.border)

        ServoWebView(
            state = state,
            navigator = navigator,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            onShouldOverrideUrl = { targetUrl ->
                val blocked = blockedHost.isNotBlank() && targetUrl.contains(blockedHost)
                logs.add(
                    0,
                    "onShouldOverrideUrl($targetUrl) -> ${if (blocked) "DIBATALKAN" else "diizinkan"}",
                )
                blocked
            },
        )
    }
}

private data class BackgroundChoice(val label: String, val argb: Long)

private val backgroundChoices = listOf(
    BackgroundChoice("Putih", 0xFFFFFFFF),
    BackgroundChoice("Krem", 0xFFFFF3E0),
    BackgroundChoice("Hijau", 0xFFE8F5E9),
    BackgroundChoice("Gelap", 0xFF121212),
)

/**
 * Contoh 12 — Showcase semua field `WebViewSettings`.
 *
 * Settings adalah bagian dari pembuatan [ngga.ring.servo_webview.webview.WebViewState]:
 * mengubah toggle apa pun di sini membuat state baru (halaman termuat ulang)
 * dengan settings hasil `remember(...)`. Coba matikan JavaScript lalu
 * muat halaman HTML berisi tombol JS, atau naikkan initialZoom.
 */
@Composable
fun WebViewSettingsSample() {
    val colors = SampleTheme.colors
    var javaScriptEnabled by remember { mutableStateOf(true) }
    var domStorageEnabled by remember { mutableStateOf(true) }
    var allowFileAccess by remember { mutableStateOf(true) }
    var allowUniversalAccess by remember { mutableStateOf(false) }
    var supportZoom by remember { mutableStateOf(true) }
    var mediaGesture by remember { mutableStateOf(true) }
    var bridgeEnabled by remember { mutableStateOf(true) }
    var initialZoom by remember { mutableFloatStateOf(1.0f) }
    var backgroundIndex by remember { mutableIntStateOf(0) }
    var userAgentInput by remember { mutableStateOf("ServoWebViewSample/1.0") }
    var appliedUserAgent by remember { mutableStateOf<String?>("ServoWebViewSample/1.0") }

    val settings = remember(
        javaScriptEnabled,
        domStorageEnabled,
        allowFileAccess,
        allowUniversalAccess,
        supportZoom,
        mediaGesture,
        bridgeEnabled,
        initialZoom,
        backgroundIndex,
        appliedUserAgent,
    ) {
        WebViewSettings(
            javaScriptEnabled = javaScriptEnabled,
            domStorageEnabled = domStorageEnabled,
            allowFileAccess = allowFileAccess,
            allowUniversalAccessFromFileUrls = allowUniversalAccess,
            userAgent = appliedUserAgent,
            supportZoom = supportZoom,
            initialZoom = initialZoom,
            mediaPlaybackRequiresUserGesture = mediaGesture,
            backgroundColorArgb = backgroundChoices[backgroundIndex].argb,
            enableMessageBridge = bridgeEnabled,
            userScripts = emptyList(),
        )
    }
    val state = rememberWebViewState(url = "https://example.com", settings = settings)
    val navigator = rememberWebViewNavigator()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 310.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SamplePanelCard(title = "Capabilities & Flags") {
                SettingSwitchRow("javaScriptEnabled", javaScriptEnabled) { javaScriptEnabled = it }
                HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                SettingSwitchRow("domStorageEnabled", domStorageEnabled) { domStorageEnabled = it }
                HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                SettingSwitchRow("allowFileAccess", allowFileAccess) { allowFileAccess = it }
                HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                SettingSwitchRow("allowUniversalAccessFromFileUrls", allowUniversalAccess) { allowUniversalAccess = it }
                HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                SettingSwitchRow("supportZoom", supportZoom) { supportZoom = it }
                HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                SettingSwitchRow("mediaPlaybackRequiresUserGesture", mediaGesture) { mediaGesture = it }
                HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                SettingSwitchRow("enableMessageBridge", bridgeEnabled) { bridgeEnabled = it }
            }

            SamplePanelCard(title = "Initial Zoom & Background") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "initialZoom = ${initialZoom}x (${WEBVIEW_MIN_ZOOM}..${WEBVIEW_MAX_ZOOM})",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = colors.textSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SampleIconButton(
                            glyph = SampleIconGlyph.ZoomOut,
                            enabled = supportZoom,
                            onClick = { initialZoom = (initialZoom - 0.25f).clampZoom() },
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.border,
                        )
                        SampleActionButton(
                            label = "1.0x",
                            enabled = supportZoom,
                            onClick = { initialZoom = 1.0f },
                        )
                        SampleIconButton(
                            glyph = SampleIconGlyph.ZoomIn,
                            enabled = supportZoom,
                            onClick = { initialZoom = (initialZoom + 0.25f).clampZoom() },
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.border,
                        )
                    }
                }

                HorizontalDivider(
                    color = colors.border.copy(alpha = 0.5f),
                    modifier = Modifier.padding(vertical = 10.dp),
                )

                Text(
                    text = "backgroundColorArgb",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    backgroundChoices.forEachIndexed { index, choice ->
                        val selected = backgroundIndex == index
                        Surface(
                            onClick = { backgroundIndex = index },
                            shape = CircleShape,
                            color = if (selected) colors.accentSoft else colors.surfaceSubtle,
                            border = BorderStroke(
                                1.dp,
                                if (selected) colors.accent else colors.border,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(choice.argb))
                                        .border(1.dp, colors.borderStrong, CircleShape),
                                )
                                Text(
                                    text = choice.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) colors.accent else colors.textPrimary,
                                )
                            }
                        }
                    }
                }
            }

            SamplePanelCard(title = "User-Agent & Scripts") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SampleInputField(
                        value = userAgentInput,
                        onValueChange = { userAgentInput = it },
                        label = "userAgent",
                        onSubmit = { appliedUserAgent = userAgentInput.ifBlank { null } },
                        modifier = Modifier.weight(1f),
                    )
                    SampleActionButton(
                        label = "Terapkan",
                        style = SampleButtonStyle.Primary,
                        onClick = { appliedUserAgent = userAgentInput.ifBlank { null } },
                    )
                }
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = "userScripts aktif: ${settings.userScripts.size} (lihat modul 10. User Script)",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
            }
        }

        HorizontalDivider(color = colors.border)

        ServoWebView(
            state = state,
            navigator = navigator,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = SampleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
