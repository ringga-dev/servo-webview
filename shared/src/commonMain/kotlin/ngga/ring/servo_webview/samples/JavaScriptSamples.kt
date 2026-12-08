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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ngga.ring.servo_webview.webview.ConsoleLevel
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.WebViewSettings
import ngga.ring.servo_webview.webview.rememberWebViewNavigator
import ngga.ring.servo_webview.webview.rememberWebViewStateWithHtml

private val jsInteropHtml = buildStyledSampleHtml(
    title = "JS Interop Sample",
    badge = "evaluateJavaScript · injectScript",
    accentHex = "#3730A3",
    bodyHtml = """
        <h1 id="title">JavaScript Interop</h1>
        <p>Counter JS saat ini: <span class="pill" id="count">0</span></p>
        <div class="btn-row">
          <button class="primary" onclick="bump()">Tambah (JS murni di halaman)</button>
        </div>
    """.trimIndent(),
    scriptHtml = """
        <script>
          var n = 0;
          function bump() {
            n = n + 1;
            document.getElementById('count').textContent = n;
          }
        </script>
    """.trimIndent(),
)

/**
 * Contoh 7 — Evaluasi JavaScript, tiga cara:
 * 1. `evaluateJavaScript(script) { result -> ... }` — callback.
 * 2. `injectScript(script) { result -> ... }` — alias untuk one-shot script.
 * 3. `evaluateJavaScriptAsync(script)` — suspend, cocok di coroutine.
 *
 * Format hasil `String?` bersifat platform-specific (bukan JSON terpadu),
 * dan bisa `null` bila script gagal / platform tidak mendukung.
 */
@Composable
fun JavaScriptSample() {
    val colors = SampleTheme.colors
    val state = rememberWebViewStateWithHtml(html = jsInteropHtml)
    val navigator = rememberWebViewNavigator()
    val scope = rememberCoroutineScope()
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
                    label = "evaluateJavaScript",
                    style = SampleButtonStyle.Primary,
                    accentOverride = colors.indigo,
                    leadingGlyph = SampleIconGlyph.Code,
                    onClick = {
                        navigator.evaluateJavaScript("document.title") { result ->
                            logs.add(0, "evaluateJavaScript(document.title) -> $result")
                        }
                    },
                )
                SampleActionButton(
                    label = "injectScript (bump x2)",
                    onClick = {
                        navigator.injectScript("bump(); bump(); document.getElementById('count').textContent") { result ->
                            logs.add(0, "injectScript(bump x2) -> count=$result")
                        }
                    },
                )
                SampleActionButton(
                    label = "Async (1+2)",
                    onClick = {
                        scope.launch {
                            val result = runCatching {
                                navigator.evaluateJavaScriptAsync("1 + 2")
                            }
                            logs.add(0, "evaluateJavaScriptAsync(1 + 2) -> ${result.getOrNull()}")
                        }
                    },
                )
                SampleActionButton(
                    label = "Async: title",
                    onClick = {
                        scope.launch {
                            val title = runCatching {
                                navigator.evaluateJavaScriptAsync("document.title")
                            }
                            logs.add(0, "evaluateJavaScriptAsync(document.title) -> ${title.getOrNull()}")
                        }
                    },
                )
                SampleActionButton(
                    label = "As Int",
                    style = SampleButtonStyle.Outline,
                    onClick = {
                        scope.launch {
                            val value = navigator.evaluateJavaScriptAsInt("1 + 2")
                            logs.add(0, "evaluateJavaScriptAsInt(1 + 2) -> $value")
                        }
                    },
                )
                SampleActionButton(
                    label = "As Boolean",
                    style = SampleButtonStyle.Outline,
                    onClick = {
                        scope.launch {
                            val value = navigator.evaluateJavaScriptAsBoolean("1 < 2")
                            logs.add(0, "evaluateJavaScriptAsBoolean(1 < 2) -> $value")
                        }
                    },
                )
            }

            LogPanel(
                title = "Hasil evaluasi JS",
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
        )
    }
}

private val messageBridgeHtml = buildStyledSampleHtml(
    title = "Message Bridge Sample",
    badge = "window.servoWebView.postMessage",
    accentHex = "#0F766E",
    bodyHtml = """
        <h1>Message Bridge</h1>
        <p id="status">Klik tombol: JS memanggil <code>window.servoWebView.postMessage(...)</code> menuju host Kotlin.</p>
        <div class="btn-row">
          <button class="primary" onclick="send('Halo dari halaman!')">Kirim teks</button>
          <button onclick="sendJson()">Kirim JSON manual</button>
        </div>
    """.trimIndent(),
    scriptHtml = """
        <script>
          var count = 0;
          function send(text) {
            if (window.servoWebView && window.servoWebView.postMessage) {
              window.servoWebView.postMessage(text);
            } else {
              document.getElementById('status').textContent = 'Bridge tidak tersedia di platform ini.';
            }
          }
          function sendJson() {
            count = count + 1;
            send('{"type":"click","count":' + count + '}');
          }
        </script>
    """.trimIndent(),
)

/**
 * Contoh 8 — Message bridge dua arah.
 *
 * Halaman mengirim pesan lewat `window.servoWebView.postMessage(...)`;
 * Kotlin menerimanya di `onMessage`. Toggle di bawah mengubah
 * `WebViewSettings.enableMessageBridge` — perubahan settings membuat
 * ulang state, jadi halaman termuat ulang dengan bridge mati/nyala.
 */
@Composable
fun MessageBridgeSample() {
    val colors = SampleTheme.colors
    var bridgeEnabled by remember { mutableStateOf(true) }
    val settings = remember(bridgeEnabled) {
        WebViewSettings(enableMessageBridge = bridgeEnabled)
    }
    val state = rememberWebViewStateWithHtml(html = messageBridgeHtml, settings = settings)
    val logs = remember { mutableStateListOf<String>() }
    var receivedCount by remember { mutableStateOf(0) }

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
            SamplePanelCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "enableMessageBridge",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "Diterima: $receivedCount pesan",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                    SampleStatusPill(
                        text = if (bridgeEnabled) "AKTIF" else "MATI",
                        dotColor = if (bridgeEnabled) colors.success else colors.textMuted,
                        containerColor = if (bridgeEnabled) colors.tealSoft else colors.surfaceSubtle,
                        contentColor = if (bridgeEnabled) colors.teal else colors.textMuted,
                    )
                    Switch(
                        checked = bridgeEnabled,
                        onCheckedChange = { bridgeEnabled = it },
                    )
                }
            }

            LogPanel(
                title = "onMessage (JS -> Kotlin)",
                lines = logs,
                onClear = { logs.clear() },
                emptyText = "Belum ada pesan. Klik tombol di halaman WebView.",
            )
        }

        HorizontalDivider(color = colors.border)

        ServoWebView(
            state = state,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            onMessage = { message ->
                receivedCount += 1
                logs.add(0, "onMessage: $message")
            },
        )
    }
}

private val consoleHtml = buildStyledSampleHtml(
    title = "Console Sample",
    badge = "onConsoleMessage",
    accentHex = "#B45309",
    bodyHtml = """
        <h1>Console Forwarding</h1>
        <p>Setiap tombol menulis ke <code>console.*</code> dengan level berbeda dan diteruskan ke panel terminal host.</p>
        <div class="btn-row">
          <button onclick="console.debug('ini console.debug')">debug</button>
          <button class="primary" onclick="console.log('ini console.log')">log</button>
          <button onclick="console.info('ini console.info')">info</button>
          <button onclick="console.warn('ini console.warn')">warn</button>
          <button onclick="console.error('ini console.error')">error</button>
        </div>
    """.trimIndent(),
)

/**
 * Contoh 9 — Console forwarding.
 *
 * Semua `console.*` dari halaman (dan dari user script / injectScript)
 * diteruskan ke Kotlin lewat `onConsoleMessage` sebagai
 * `WebViewConsoleMessage(level, message)`.
 */
@Composable
fun ConsoleSample() {
    val colors = SampleTheme.colors
    val state = rememberWebViewStateWithHtml(html = consoleHtml)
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
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Level:",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
                ConsoleLevel.entries.forEach { lvl ->
                    SampleApiChip(lvl.name)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleActionButton(
                    label = "injectScript: console.warn",
                    style = SampleButtonStyle.Primary,
                    accentOverride = colors.amber,
                    onClick = {
                        navigator.injectScript("console.warn('dari Kotlin via injectScript')")
                    },
                )
                SampleActionButton(
                    label = "injectScript: console.error",
                    style = SampleButtonStyle.Outline,
                    onClick = {
                        navigator.injectScript("console.error('error yang disuntikkan Kotlin')")
                    },
                )
            }

            LogPanel(
                title = "onConsoleMessage",
                lines = logs,
                onClear = { logs.clear() },
                emptyText = "Belum ada console message. Klik tombol di halaman WebView.",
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
