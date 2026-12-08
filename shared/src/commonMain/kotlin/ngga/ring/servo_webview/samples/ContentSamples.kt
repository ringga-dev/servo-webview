package ngga.ring.servo_webview.samples

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.normalizeFilePathToUri
import ngga.ring.servo_webview.webview.rememberWebViewNavigator
import ngga.ring.servo_webview.webview.rememberWebViewStateWithFile
import ngga.ring.servo_webview.webview.rememberWebViewStateWithHtml

private val sampleHtmlA = buildStyledSampleHtml(
    title = "HTML A",
    badge = "rememberWebViewStateWithHtml",
    bodyHtml = """
        <h1>Hello from ServoWebView (HTML A)</h1>
        <p>HTML ini dimuat dari state awal <code>rememberWebViewStateWithHtml</code> dengan <code>baseUrl</code>, <code>mimeType</code>, dan <code>encoding</code>.</p>
        <div class="btn-row">
          <button class="primary" onclick="window.servoWebView && window.servoWebView.postMessage('Halo dari HTML A!')">
            Kirim pesan ke Kotlin
          </button>
        </div>
    """.trimIndent(),
)

private val sampleHtmlB = buildStyledSampleHtml(
    title = "HTML B",
    badge = "navigator.loadHtml",
    accentHex = "#0F766E",
    bodyHtml = """
        <h1>Sekarang HTML B</h1>
        <p>Halaman ini dimuat dinamis lewat <code>navigator.loadHtml(...)</code> pada state yang sama tanpa membuat instance baru.</p>
        <p><a href="https://servo.org">Buka servo.org →</a></p>
    """.trimIndent(),
)

/**
 * Contoh 2 — Memuat inline HTML.
 *
 * State awal dibuat dengan `rememberWebViewStateWithHtml(html, baseUrl,
 * mimeType, encoding)`. Tombol di bawah menunjukkan cara kedua:
 * `navigator.loadHtml(...)` pada state yang sama.
 */
@Composable
fun LoadHtmlSample() {
    val colors = SampleTheme.colors
    val state = rememberWebViewStateWithHtml(
        html = sampleHtmlA,
        baseUrl = "https://example.local/",
        mimeType = "text/html",
        encoding = "UTF-8",
    )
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SampleApiChip("baseUrl=https://example.local/")
                SampleApiChip("text/html")
                SampleApiChip("UTF-8")
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleActionButton(
                    label = "loadHtml(HTML A)",
                    style = SampleButtonStyle.Primary,
                    leadingGlyph = SampleIconGlyph.Code,
                    onClick = { navigator.loadHtml(sampleHtmlA, baseUrl = "https://example.local/") },
                )
                SampleActionButton(
                    label = "loadHtml(HTML B)",
                    accentOverride = colors.teal,
                    style = SampleButtonStyle.Tonal,
                    onClick = { navigator.loadHtml(sampleHtmlB, baseUrl = "https://example.local/") },
                )
                SampleActionButton(
                    label = "Reload",
                    leadingGlyph = SampleIconGlyph.Refresh,
                    onClick = { navigator.reload() },
                )
            }

            LogPanel(
                title = "Pesan dari JS (onMessage)",
                lines = logs,
                onClear = { logs.clear() },
            )
        }

        HorizontalDivider(color = colors.border)

        ServoWebView(
            state = state,
            navigator = navigator,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            onMessage = { message ->
                logs.add(0, "onMessage: $message")
            },
        )
    }
}

/**
 * Contoh 3 — Memuat file lokal.
 *
 * Ketik path file HTML di perangkat/desktop Anda, lalu:
 * - "Muat via state" mengganti parameter `rememberWebViewStateWithFile`
 *   (state dibuat ulang), dan
 * - "loadFile()" memakai navigator.loadFile pada state yang sama.
 *
 * Preview di bawah input menunjukkan hasil `normalizeFilePathToUri` secara live.
 * File yang tidak ditemukan akan muncul sebagai error di state (platform-dependent).
 */
@Composable
fun LoadFileSample() {
    val colors = SampleTheme.colors
    var pathInput by remember { mutableStateOf("index.html") }
    var submittedPath by remember { mutableStateOf("index.html") }

    val state = rememberWebViewStateWithFile(filePath = submittedPath)
    val navigator = rememberWebViewNavigator()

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
            SampleInputField(
                value = pathInput,
                onValueChange = { pathInput = it },
                label = "Path file lokal / file:// URI",
                placeholder = "index.html atau /tmp/index.html",
                onSubmit = { navigator.loadFile(pathInput) },
            )

            SamplePanelCard {
                InfoRow("normalizeFilePathToUri", normalizeFilePathToUri(pathInput))
                HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                InfoRow("state.currentUrl", state.currentUrl ?: "-")
            }

            state.lastError?.let { error ->
                SampleBanner(
                    message = "Error ${error.code}: ${error.description}",
                    isError = true,
                    actionLabel = "Tutup",
                    onAction = { state.clearError() },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleActionButton(
                    label = "Muat via State",
                    style = SampleButtonStyle.Primary,
                    leadingGlyph = SampleIconGlyph.Play,
                    onClick = { submittedPath = pathInput },
                )
                SampleActionButton(
                    label = "navigator.loadFile()",
                    onClick = { navigator.loadFile(pathInput) },
                )
                SampleActionButton(
                    label = "Windows",
                    style = SampleButtonStyle.Outline,
                    onClick = { pathInput = "C:\\temp\\index.html" },
                )
                SampleActionButton(
                    label = "POSIX",
                    style = SampleButtonStyle.Outline,
                    onClick = { pathInput = "/tmp/index.html" },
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
