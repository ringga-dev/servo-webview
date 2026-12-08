package ngga.ring.servo_webview.samples

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.WebEngineType
import ngga.ring.servo_webview.webview.WebViewContent
import ngga.ring.servo_webview.webview.clampZoom
import ngga.ring.servo_webview.webview.currentWebEngineName
import ngga.ring.servo_webview.webview.currentWebEngineType
import ngga.ring.servo_webview.webview.injectBaseUrlIntoHtml
import ngga.ring.servo_webview.webview.normalizeFilePathToUri
import ngga.ring.servo_webview.webview.rememberWebViewState

/**
 * Contoh 13 — Lifecycle callback `onCreated` / `onDispose`.
 *
 * - `onCreated`: dipanggil sekali setelah controller engine terinisialisasi.
 * - `onDispose`: dipanggil saat ServoWebView keluar dari komposisi.
 *
 * Bukti `onDispose` terlihat di halaman Home: tekan tombol kembali di atas,
 * lalu banner akan melaporkan bahwa onDispose telah dipanggil.
 */
@Composable
fun LifecycleSample(onDisposeEvent: (String) -> Unit) {
    val colors = SampleTheme.colors
    val state = rememberWebViewState("https://servo.org")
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
            SampleBanner(
                message = "Tekan tombol kembali di toolbar atas untuk memicu onDispose dan melihat notifikasinya di Home.",
                isError = false,
            )

            LogPanel(
                title = "Event lifecycle halaman ini",
                lines = logs,
                onClear = { logs.clear() },
                emptyText = "Menunggu onCreated dari engine...",
            )
        }

        HorizontalDivider(color = colors.border)

        ServoWebView(
            state = state,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            onCreated = {
                logs.add(0, "onCreated: engine=${state.engineName} (${state.engineType.name}) siap")
            },
            onDispose = {
                onDisposeEvent(
                    "onDispose dipanggil: WebView (${state.engineName}) telah dirilis dari komposisi.",
                )
            },
        )
    }
}

/**
 * Contoh 14 — Info engine & utility murni library (tanpa WebView).
 *
 * - `currentWebEngineType()` / `currentWebEngineName()` dan enum `WebEngineType`.
 * - Hierarki sealed `WebViewContent` (Url / Html / File) dengan `when` exhaustive.
 * - `clampZoom()` interaktif.
 * - `normalizeFilePathToUri(path)` interaktif.
 * - `injectBaseUrlIntoHtml(html, baseUrl)` interaktif.
 */
@Composable
fun EngineAndUtilitiesSample() {
    val colors = SampleTheme.colors
    val currentType = remember { currentWebEngineType() }
    val currentName = remember { currentWebEngineName() }

    var zoomInput by remember { mutableStateOf("2.5") }
    var clampedResult by remember { mutableStateOf<String?>(null) }

    var filePathInput by remember { mutableStateOf("C:\\temp\\My File.html") }

    var htmlInput by remember {
        mutableStateOf("<html><head><title>Contoh</title></head><body>Isi</body></html>")
    }
    var baseUrlInput by remember { mutableStateOf("https://example.com/assets/") }
    var injectedResult by remember { mutableStateOf<String?>(null) }

    val contentSamples = listOf(
        WebViewContent.Url(url = "https://servo.org", additionalHttpHeaders = mapOf("X-Debug" to "1")),
        WebViewContent.Html(html = "<html>...</html>", baseUrl = "https://example.local/"),
        WebViewContent.File(path = "/tmp/index.html"),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SamplePanelCard(
            title = "Engine Aktif",
            subtitle = "Deteksi runtime otomatis berdasarkan target platform.",
        ) {
            InfoRow("currentWebEngineType()", currentType.name)
            HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
            InfoRow("currentWebEngineName()", currentName)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WebEngineType.entries.forEach { engine ->
                    if (engine == currentType) {
                        SampleStatusPill(
                            text = engine.name,
                            dotColor = colors.teal,
                            containerColor = colors.tealSoft,
                            contentColor = colors.teal,
                        )
                    } else {
                        SampleApiChip(engine.name)
                    }
                }
            }
        }

        SamplePanelCard(
            title = "Hierarki WebViewContent",
            subtitle = "Sealed interface untuk Url, Html, dan File.",
        ) {
            contentSamples.forEachIndexed { idx, content ->
                val kind = when (content) {
                    is WebViewContent.Url -> "Url(url=${content.url}, headers=${content.additionalHttpHeaders})"
                    is WebViewContent.Html -> "Html(baseUrl=${content.baseUrl}, mime=${content.mimeType}, enc=${content.encoding})"
                    is WebViewContent.File -> "File(path=${content.path})"
                }
                Text(
                    text = kind,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                if (idx != contentSamples.lastIndex) {
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                }
            }
        }

        SamplePanelCard(title = "clampZoom()") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleInputField(
                    value = zoomInput,
                    onValueChange = { zoomInput = it },
                    label = "Input zoom (mis. 10 atau 0.01)",
                    modifier = Modifier.weight(1f),
                    onSubmit = { clampedResult = zoomInput.toFloatOrNull()?.clampZoom()?.toString() },
                )
                SampleActionButton(
                    label = "clampZoom()",
                    style = SampleButtonStyle.Primary,
                    onClick = { clampedResult = zoomInput.toFloatOrNull()?.clampZoom()?.toString() },
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = clampedResult?.let { "Hasil: $it" } ?: "Hasil clamp akan muncul di sini.",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = colors.teal,
            )
        }

        SamplePanelCard(title = "normalizeFilePathToUri(path)") {
            SampleInputField(
                value = filePathInput,
                onValueChange = { filePathInput = it },
                label = "Path Windows / POSIX / file:// URI",
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = normalizeFilePathToUri(filePathInput),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = colors.teal,
            )
        }

        SamplePanelCard(title = "injectBaseUrlIntoHtml(html, baseUrl)") {
            SampleInputField(
                value = htmlInput,
                onValueChange = { htmlInput = it },
                label = "HTML",
                singleLine = false,
            )
            Spacer(modifier = Modifier.height(8.dp))
            SampleInputField(
                value = baseUrlInput,
                onValueChange = { baseUrlInput = it },
                label = "baseUrl",
            )
            Spacer(modifier = Modifier.height(10.dp))
            SampleActionButton(
                label = "Suntikkan <base href>",
                style = SampleButtonStyle.Primary,
                leadingGlyph = SampleIconGlyph.Code,
                onClick = { injectedResult = injectBaseUrlIntoHtml(htmlInput, baseUrlInput) },
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = injectedResult ?: "Hasil penyuntikan <base> akan muncul di sini.",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = colors.textSecondary,
            )
        }

        SampleBanner(
            message = "Halaman ini berjalan 100% di commonMain tanpa WebView — semua utility di atas adalah fungsi murni.",
            isError = false,
        )
    }
}
