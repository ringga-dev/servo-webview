package ngga.ring.servo_webview.samples

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.WebViewDownloadStart
import ngga.ring.servo_webview.webview.rememberWebViewStateWithHtml

private val downloadHtml = buildStyledSampleHtml(
    title = "Download Sample",
    badge = "onDownloadStart",
    accentHex = "#B45309",
    bodyHtml = """
        <h1>Download Listener</h1>
        <p>Klik tautan berikut. Di Android, permintaan unduhan diteruskan ke host lewat <code>onDownloadStart</code> agar bisa ditangani dengan <code>DownloadManager</code>.</p>
        <p><a href="https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf">Unduh dummy.pdf →</a></p>
        <p>Di iOS, unduhan dicegat saat server menjawab dengan header <code>Content-Disposition: attachment</code>.</p>
    """.trimIndent(),
)

/**
 * Contoh 15 — Download listener.
 *
 * Saat halaman meminta unduhan, library membatalkannya di WebView dan
 * menyerahkannya ke host lewat `onDownloadStart` beserta metadata unduhan
 * (URL, user-agent, content-disposition, MIME type, ukuran, nama file).
 */
@Composable
fun DownloadSample() {
    val colors = SampleTheme.colors
    val state = rememberWebViewStateWithHtml(html = downloadHtml)
    val logs = remember { mutableStateListOf<String>() }
    var lastDownload by remember { mutableStateOf<WebViewDownloadStart?>(null) }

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
                message = "onDownloadStart terpanggil di Android & iOS. Di target Web/JVM, unduhan tidak dicegat dari iframe/engine.",
                isError = false,
            )

            LogPanel(
                title = "onDownloadStart",
                lines = logs,
                onClear = { logs.clear() },
                emptyText = "Belum ada unduhan. Klik tautan PDF di halaman WebView.",
            )

            lastDownload?.let { download ->
                SamplePanelCard {
                    InfoRow("fileName / url", download.fileName ?: download.url)
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("mimeType", download.mimeType ?: "-")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("contentLength", "${download.contentLength} byte")
                }
            }
        }

        HorizontalDivider(color = colors.border)

        ServoWebView(
            state = state,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            onDownloadStart = { download ->
                lastDownload = download
                logs.add(
                    0,
                    "onDownloadStart: ${download.fileName ?: download.url} " +
                        "(${download.mimeType ?: "?"}, ${download.contentLength} byte)",
                )
            },
        )
    }
}

private val fileChooserHtml = buildStyledSampleHtml(
    title = "File Chooser Sample",
    badge = "<input type=\"file\">",
    accentHex = "#0F766E",
    bodyHtml = """
        <h1>File Chooser</h1>
        <p>Pilih satu atau beberapa berkas untuk membuka pemilih dokumen sistem (Android) atau browser.</p>
        <input type="file" id="picker" multiple>
        <p id="out" class="pill">Belum ada file dipilih.</p>
    """.trimIndent(),
    scriptHtml = """
        <script>
          document.getElementById('picker').addEventListener('change', function(e) {
            var names = [];
            for (var i = 0; i < e.target.files.length; i++) {
              names.push(e.target.files[i].name);
            }
            document.getElementById('out').textContent =
              names.length ? ('Dipilih: ' + names.join(', ')) : 'Tidak ada file dipilih.';
          });
        </script>
    """.trimIndent(),
)

/**
 * Contoh 16 — File chooser.
 *
 * Halaman berisi `<input type="file">` biasa. Di Android, library membuka
 * pemilih dokumen sistem lewat ActivityResultRegistry host dan mengembalikan
 * URI terpilih ke halaman; nama file tampil lewat JavaScript `change` event.
 */
@Composable
fun FileChooserSample() {
    val colors = SampleTheme.colors
    val state = rememberWebViewStateWithHtml(html = fileChooserHtml)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            SampleBanner(
                message = "Android: pemilih dokumen sistem · Browser: pemilih bawaan iframe · JVM/Servo: belum didukung.",
                isError = false,
            )
        }

        HorizontalDivider(color = colors.border)

        ServoWebView(
            state = state,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
    }
}
