package ngga.ring.servo_webview.samples

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.rememberWebViewNavigator
import ngga.ring.servo_webview.webview.rememberWebViewState

/**
 * Contoh 1 — Basic browser.
 *
 * Fondasi semua contoh lain: buat state dengan [rememberWebViewState], buat
 * navigator dengan [rememberWebViewNavigator], lalu tampilkan
 * [ServoWebView]. Perhatikan overlay Compose (chip nama engine) yang melayang
 * di atas WebView — elemen kunci ServoWebView.
 */
@Composable
fun BasicBrowserSample() {
    val colors = SampleTheme.colors
    val state = rememberWebViewState("https://servo.org")
    val navigator = rememberWebViewNavigator()
    var addressInput by remember { mutableStateOf("https://servo.org") }

    LaunchedEffect(state.currentUrl) {
        state.currentUrl?.let { addressInput = it }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        BrowserChromeBar(
            url = addressInput,
            onUrlChange = { addressInput = it },
            onSubmitUrl = { navigator.loadUrl(normalizeSampleUrl(addressInput)) },
            canGoBack = state.canGoBack,
            canGoForward = state.canGoForward,
            onBack = { navigator.goBack() },
            onForward = { navigator.goForward() },
            onReload = { navigator.reload() },
            onStop = { navigator.stopLoading() },
            isLoading = state.isLoading,
            progress = state.progress,
            placeholder = state.pageTitle ?: "Masukkan URL...",
        )

        // Quick bookmarks bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Cepat:",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
            listOf("https://servo.org", "https://example.com", "https://kotlinlang.org").forEach { preset ->
                val host = preset.removePrefix("https://")
                val active = state.currentUrl?.contains(host) == true
                Surface(
                    onClick = {
                        addressInput = preset
                        navigator.loadUrl(preset)
                    },
                    shape = CircleShape,
                    color = if (active) colors.accentSoft else colors.surfaceSubtle,
                    border = BorderStroke(1.dp, if (active) colors.accent.copy(alpha = 0.4f) else colors.border),
                ) {
                    Text(
                        text = host,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (active) colors.accent else colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        HorizontalDivider(color = colors.border)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            ServoWebView(
                state = state,
                navigator = navigator,
                modifier = Modifier.fillMaxSize(),
            )

            // Floating Compose overlay di atas WebView
            Surface(
                color = colors.terminalBg.copy(alpha = 0.90f),
                shape = CircleShape,
                border = BorderStroke(1.dp, colors.borderStrong.copy(alpha = 0.6f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (state.isLoading) colors.amber else colors.teal),
                    )
                    Text(
                        text = if (state.isLoading) {
                            "${state.engineName} · ${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%"
                        } else {
                            state.engineName
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.terminalText,
                    )
                }
            }
        }
    }
}

/**
 * Contoh 4 — Observasi [ngga.ring.servo_webview.webview.WebViewState].
 *
 * Panel atas menampilkan SETIAP properti state secara live (coba tekan
 * Reload / Stop / navigasi, lalu perhatikan loadingState, progress,
 * canGoBack/canGoForward, dan zoom berubah). Error terakhir bisa dibersihkan
 * dengan `state.clearError()`.
 */
@Composable
fun StateObservationSample() {
    val colors = SampleTheme.colors
    val state = rememberWebViewState("https://servo.org")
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
            // Live telemetry pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleStatusPill(
                    text = state.loadingState.name,
                    dotColor = if (state.isLoading) colors.amber else colors.success,
                    containerColor = if (state.isLoading) colors.amberSoft else colors.tealSoft,
                    contentColor = if (state.isLoading) colors.amber else colors.teal,
                )
                SampleStatusPill(
                    text = "progress ${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                    dotColor = colors.accent,
                    containerColor = colors.accentSoft,
                    contentColor = colors.accent,
                )
                SampleStatusPill(
                    text = "zoom ${state.zoom}x",
                    dotColor = colors.indigo,
                    containerColor = colors.indigoSoft,
                    contentColor = colors.indigo,
                )
            }

            SamplePanelCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    InfoRow("content", state.content.toString())
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("currentUrl", state.currentUrl ?: "-")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("pageTitle", state.pageTitle ?: "-")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("loadingState", state.loadingState.name)
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("isLoading", state.isLoading.toString())
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("progress", "${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("zoom", state.zoom.toString())
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("canGoBack / Forward", "${state.canGoBack} / ${state.canGoForward}")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow(
                        "lastError",
                        state.lastError?.let { "${it.code}: ${it.description} (${it.url ?: "-"})" } ?: "-",
                    )
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow("engine", "${state.engineName} (${state.engineType.name})")
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                    InfoRow(
                        "settings",
                        "js=${state.settings.javaScriptEnabled}, " +
                            "domStorage=${state.settings.domStorageEnabled}, " +
                            "zoom=${state.settings.supportZoom}/${state.settings.initialZoom}, " +
                            "userScripts=${state.settings.userScripts.size}",
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleActionButton(
                    label = "Reload",
                    leadingGlyph = SampleIconGlyph.Refresh,
                    style = SampleButtonStyle.Primary,
                    onClick = { navigator.reload() },
                )
                SampleActionButton(
                    label = "Stop Loading",
                    leadingGlyph = SampleIconGlyph.Stop,
                    onClick = { navigator.stopLoading() },
                )
                SampleActionButton(
                    label = "clearError()",
                    enabled = state.lastError != null,
                    onClick = { state.clearError() },
                )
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
        } else {
            HorizontalDivider(color = colors.border)
        }

        ServoWebView(
            state = state,
            navigator = navigator,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
    }
}
