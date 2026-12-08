package ngga.ring.servo_webview.samples

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class SampleButtonStyle {
    Primary,
    Tonal,
    Outline,
}

/**
 * Tombol aksi ringkas bergaya developer-tool dengan area sentuh ergonomis.
 */
@Composable
fun SampleActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: SampleButtonStyle = SampleButtonStyle.Tonal,
    leadingGlyph: SampleIconGlyph? = null,
    accentOverride: Color? = null,
) {
    val colors = SampleTheme.colors
    val primaryColor = accentOverride ?: colors.accent
    val bgColor = when (style) {
        SampleButtonStyle.Primary -> if (enabled) primaryColor else colors.surfaceSubtle
        SampleButtonStyle.Tonal -> if (enabled) colors.surfaceSubtle else colors.surfaceSubtle.copy(alpha = 0.55f)
        SampleButtonStyle.Outline -> Color.Transparent
    }
    val contentColor = when (style) {
        SampleButtonStyle.Primary -> if (enabled) colors.onAccent else colors.textMuted
        SampleButtonStyle.Tonal -> if (enabled) colors.textPrimary else colors.textMuted
        SampleButtonStyle.Outline -> if (enabled) colors.textPrimary else colors.textMuted
    }
    val borderStroke = when (style) {
        SampleButtonStyle.Primary -> null
        SampleButtonStyle.Tonal -> BorderStroke(1.dp, colors.border)
        SampleButtonStyle.Outline -> BorderStroke(1.dp, if (enabled) colors.borderStrong else colors.border)
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = borderStroke,
        modifier = modifier.defaultMinSize(minHeight = 38.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingGlyph != null) {
                SampleIcon(
                    glyph = leadingGlyph,
                    size = 15.dp,
                    tint = contentColor,
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Tombol ikon kompak (40x40dp) untuk toolbar browser dan panel kontrol.
 */
@Composable
fun SampleIconButton(
    glyph: SampleIconGlyph,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    containerColor: Color = Color.Transparent,
    borderColor: Color? = null,
) {
    val colors = SampleTheme.colors
    val effectiveTint = tint ?: if (enabled) colors.textPrimary else colors.textMuted.copy(alpha = 0.45f)

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = borderColor?.let { BorderStroke(1.dp, it) },
        modifier = modifier.size(38.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            SampleIcon(
                glyph = glyph,
                size = 17.dp,
                tint = effectiveTint,
            )
        }
    }
}

/**
 * Address bar bergaya browser modern dengan kontrol navigasi terpadu
 * dan progress bar tipis terintegrasi di tepi bawah.
 */
@Composable
fun BrowserChromeBar(
    url: String,
    onUrlChange: (String) -> Unit,
    onSubmitUrl: () -> Unit,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    isLoading: Boolean,
    progress: Float,
    modifier: Modifier = Modifier,
    onStop: (() -> Unit)? = null,
    placeholder: String = "Masukkan URL atau domain...",
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val colors = SampleTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .border(width = 1.dp, color = colors.border, shape = RoundedCornerShape(0.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SampleIconButton(
                glyph = SampleIconGlyph.Back,
                onClick = onBack,
                enabled = canGoBack,
            )
            SampleIconButton(
                glyph = SampleIconGlyph.Forward,
                onClick = onForward,
                enabled = canGoForward,
            )
            if (isLoading && onStop != null) {
                SampleIconButton(
                    glyph = SampleIconGlyph.Stop,
                    onClick = onStop,
                    tint = colors.accent,
                )
            } else {
                SampleIconButton(
                    glyph = SampleIconGlyph.Refresh,
                    onClick = onReload,
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceSubtle)
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SampleIcon(
                    glyph = SampleIconGlyph.Globe,
                    size = 14.dp,
                    tint = if (url.startsWith("https://")) colors.teal else colors.textMuted,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (url.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = url,
                        onValueChange = onUrlChange,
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
                        keyboardActions = KeyboardActions(onGo = { onSubmitUrl() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            SampleActionButton(
                label = "Go",
                onClick = onSubmitUrl,
                style = SampleButtonStyle.Primary,
            )

            if (trailingContent != null) {
                trailingContent()
            }
        }

        if (isLoading) {
            val clamped = progress.coerceIn(0.05f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(colors.surfaceSubtle),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clamped)
                        .height(2.5.dp)
                        .background(colors.accent),
                )
            }
        }
    }
}

/**
 * Input teks ringkas bergaya lab untuk path file, host blocker, userAgent, dll.
 */
@Composable
fun SampleInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    monospace: Boolean = true,
    singleLine: Boolean = true,
    onSubmit: (() -> Unit)? = null,
) {
    val colors = SampleTheme.colors
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = colors.textSecondary,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceSubtle)
                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = TextStyle(
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                ),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(
                    imeAction = if (onSubmit != null) ImeAction.Done else ImeAction.Default,
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Kartu container standar dengan garis tepi tipis dan padding teratur.
 */
@Composable
fun SamplePanelCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = SampleTheme.colors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            content()
        }
    }
}

/**
 * Pill status dengan indikator titik warna untuk telemetry engine / state.
 */
@Composable
fun SampleStatusPill(
    text: String,
    dotColor: Color,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = containerColor,
        shape = CircleShape,
        modifier = modifier,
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
                    .background(dotColor),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Chip nama API berhuruf monospace.
 */
@Composable
fun SampleApiChip(
    name: String,
    modifier: Modifier = Modifier,
) {
    val colors = SampleTheme.colors
    Surface(
        color = colors.surfaceSubtle,
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = colors.textSecondary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/**
 * Banner notifikasi atau error dengan tombol aksi opsional.
 */
@Composable
fun SampleBanner(
    message: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    actionLabel: String = "Tutup",
    onAction: (() -> Unit)? = null,
) {
    val colors = SampleTheme.colors
    val bg = if (isError) colors.errorSoft else colors.tealSoft
    val border = if (isError) colors.error.copy(alpha = 0.35f) else colors.teal.copy(alpha = 0.35f)
    val fg = if (isError) colors.error else colors.teal

    Surface(
        color = bg,
        border = BorderStroke(1.dp, border),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(fg),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (onAction != null) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/**
 * Panel log bergaya terminal gelap dengan pewarnaan otomatis berdasarkan level/prefix.
 */
@Composable
fun SampleTerminalLogPanel(
    title: String,
    lines: List<String>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    maxHeightDp: Int = 112,
    emptyText: String = "Menunggu event... berinteraksilah dengan halaman atau tombol kontrol.",
) {
    val colors = SampleTheme.colors
    Surface(
        color = colors.terminalBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.borderStrong.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SampleIcon(
                    glyph = SampleIconGlyph.Terminal,
                    size = 15.dp,
                    tint = colors.teal,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.terminalText,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    color = Color.White.copy(alpha = 0.08f),
                    shape = CircleShape,
                ) {
                    Text(
                        text = "${lines.size}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = colors.terminalMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (lines.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onClear)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SampleIcon(
                            glyph = SampleIconGlyph.Trash,
                            size = 13.dp,
                            tint = colors.terminalMuted,
                        )
                        Text(
                            text = "Bersihkan",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.terminalMuted,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(maxHeightDp.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (lines.isEmpty()) {
                    Text(
                        text = "> $emptyText",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = colors.terminalMuted,
                    )
                } else {
                    lines.forEach { line ->
                        val lineColor = when {
                            line.contains("ERROR", ignoreCase = true) ||
                                line.contains("DIBATALKAN") -> Color(0xFFF87171)
                            line.contains("WARN", ignoreCase = true) -> Color(0xFFFBBF24)
                            line.contains("onMessage", ignoreCase = true) -> Color(0xFF2DD4BF)
                            line.contains("onCreated", ignoreCase = true) -> Color(0xFF4ADE80)
                            line.contains("->") -> Color(0xFF93C5FD)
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
}

/**
 * Helper HTML5 bergaya modern agar halaman demo bawaan di dalam WebView
 * terlihat rapi, responsif, dan serasi dengan desain aplikasi host.
 */
fun buildStyledSampleHtml(
    title: String,
    badge: String,
    bodyHtml: String,
    scriptHtml: String = "",
    accentHex: String = "#D94E28",
): String = """
    <!DOCTYPE html>
    <html lang="id">
      <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>$title</title>
        <style>
          :root {
            color-scheme: light dark;
            --bg: #f6f4ee;
            --card: #ffffff;
            --text: #141517;
            --muted: #565a63;
            --border: #e0ddd3;
            --subtle: #ece9df;
            --accent: $accentHex;
          }
          @media (prefers-color-scheme: dark) {
            :root {
              --bg: #0b0e12;
              --card: #131820;
              --text: #f1f4f8;
              --muted: #a0a8b4;
              --border: #252e3c;
              --subtle: #1b222c;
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
            box-shadow: 0 4px 20px rgba(0, 0, 0, 0.04);
          }
          .badge {
            display: inline-block;
            font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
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
          h1 {
            margin: 0 0 8px 0;
            font-size: 20px;
            font-weight: 700;
            letter-spacing: -0.01em;
          }
          p {
            margin: 0 0 14px 0;
            font-size: 14px;
            color: var(--muted);
          }
          .btn-row {
            display: flex;
            flex-wrap: wrap;
            gap: 8px;
            margin: 12px 0;
          }
          button {
            appearance: none;
            border: 1px solid var(--border);
            background: var(--subtle);
            color: var(--text);
            font-size: 13px;
            font-weight: 600;
            padding: 9px 14px;
            border-radius: 10px;
            cursor: pointer;
            transition: transform 0.08s ease, border-color 0.15s ease;
          }
          button.primary {
            background: var(--accent);
            border-color: var(--accent);
            color: #ffffff;
          }
          button:active { transform: scale(0.97); }
          .pill {
            display: inline-block;
            font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
            font-size: 13px;
            font-weight: 700;
            padding: 2px 10px;
            border-radius: 8px;
            background: var(--subtle);
            border: 1px solid var(--border);
            color: var(--text);
          }
          a {
            color: var(--accent);
            font-weight: 600;
            text-decoration: none;
          }
          a:hover { text-decoration: underline; }
          input[type="file"] {
            display: block;
            width: 100%;
            padding: 12px;
            border: 1.5px dashed var(--border);
            border-radius: 12px;
            background: var(--subtle);
            color: var(--text);
            font-size: 13px;
            margin: 10px 0;
          }
          code {
            font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
            font-size: 12px;
            background: var(--subtle);
            padding: 2px 6px;
            border-radius: 6px;
          }
        </style>
      </head>
      <body>
        <div class="card">
          <div class="badge">$badge</div>
          $bodyHtml
        </div>
        $scriptHtml
      </body>
    </html>
""".trimIndent()
