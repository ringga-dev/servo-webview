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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.WEBVIEW_MAX_ZOOM
import ngga.ring.servo_webview.webview.WEBVIEW_MIN_ZOOM
import ngga.ring.servo_webview.webview.clampZoom
import ngga.ring.servo_webview.webview.rememberWebViewNavigator
import ngga.ring.servo_webview.webview.rememberWebViewState

/**
 * Contoh 5 — Kontrol navigasi imperatif satu per satu.
 *
 * Setiap tombol memanggil tepat satu method [ngga.ring.servo_webview.webview.WebViewNavigator]:
 * `loadUrl` (dengan header tambahan), `reload`, `stopLoading`, `goBack`,
 * `goForward`. Status histori (`canGoBack`/`canGoForward`) ditampilkan di sampingnya.
 */
@Composable
fun NavigationControlsSample() {
    val colors = SampleTheme.colors
    val state = rememberWebViewState("https://servo.org")
    val navigator = rememberWebViewNavigator()
    var addressInput by remember { mutableStateOf("https://servo.org") }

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
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleActionButton(
                    label = "loadUrl + headers",
                    style = SampleButtonStyle.Primary,
                    onClick = {
                        navigator.loadUrl(
                            url = normalizeSampleUrl(addressInput),
                            additionalHttpHeaders = mapOf(
                                "X-Custom-Header" to "ServoWebView",
                                "Accept-Language" to "id-ID",
                            ),
                        )
                    },
                )
                SampleActionButton(
                    label = "reload()",
                    leadingGlyph = SampleIconGlyph.Refresh,
                    onClick = { navigator.reload() },
                )
                SampleActionButton(
                    label = "stopLoading()",
                    leadingGlyph = SampleIconGlyph.Stop,
                    onClick = { navigator.stopLoading() },
                )
                SampleActionButton(
                    label = "goBack(${state.canGoBack})",
                    enabled = state.canGoBack,
                    leadingGlyph = SampleIconGlyph.Back,
                    onClick = { navigator.goBack() },
                )
                SampleActionButton(
                    label = "goForward(${state.canGoForward})",
                    enabled = state.canGoForward,
                    leadingGlyph = SampleIconGlyph.Forward,
                    onClick = { navigator.goForward() },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleStatusPill(
                    text = state.loadingState.name,
                    dotColor = if (state.isLoading) colors.amber else colors.teal,
                    containerColor = if (state.isLoading) colors.amberSoft else colors.tealSoft,
                    contentColor = if (state.isLoading) colors.amber else colors.teal,
                )
                Text(
                    text = "${state.pageTitle ?: "-"} · ${state.currentUrl ?: "-"}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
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

/**
 * Contoh 6 — Zoom & scroll.
 *
 * `setZoom` selalu di-clamp ke rentang [WEBVIEW_MIN_ZOOM]..[WEBVIEW_MAX_ZOOM]
 * (0.25f..5.0f) — helper `clampZoom()` tersedia bila Anda ingin nilai yang
 * sudah aman sebelum dikirim. `scrollBy`/`scrollTo` memakai pixel CSS.
 */
@Composable
fun ZoomAndScrollSample() {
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
            SamplePanelCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "Zoom Viewport",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "Rentang ${WEBVIEW_MIN_ZOOM}x – ${WEBVIEW_MAX_ZOOM}x",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = colors.textMuted,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SampleIconButton(
                            glyph = SampleIconGlyph.ZoomOut,
                            onClick = { navigator.setZoom((state.zoom - 0.25f).clampZoom()) },
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.border,
                        )
                        SampleActionButton(
                            label = "${(state.zoom * 100).toInt()}%",
                            onClick = { navigator.setZoom(1.0f) },
                            style = SampleButtonStyle.Tonal,
                        )
                        SampleIconButton(
                            glyph = SampleIconGlyph.ZoomIn,
                            onClick = { navigator.setZoom((state.zoom + 0.25f).clampZoom()) },
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.border,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleActionButton(
                    label = "setZoom(10f) → clamp",
                    style = SampleButtonStyle.Primary,
                    onClick = { navigator.setZoom(10f) },
                )
                SampleActionButton(
                    label = "scrollBy(0, +300)",
                    onClick = { navigator.scrollBy(0, 300) },
                )
                SampleActionButton(
                    label = "scrollBy(0, -300)",
                    onClick = { navigator.scrollBy(0, -300) },
                )
                SampleActionButton(
                    label = "scrollTo(0, 0)",
                    style = SampleButtonStyle.Outline,
                    onClick = { navigator.scrollTo(0, 0) },
                )
                SampleActionButton(
                    label = "scrollTo(0, 1000)",
                    style = SampleButtonStyle.Outline,
                    onClick = { navigator.scrollTo(0, 1000) },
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
