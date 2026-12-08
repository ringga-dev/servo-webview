package ngga.ring.servo_webview.samples

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Palet desain "Precision Engine Lab" untuk sample app ServoWebView.
 * Mendukung mode terang (Warm Alabaster) dan mode gelap (Obsidian Carbon)
 * dengan aksen khas Servo Ember & Engine Teal.
 */
@Immutable
data class SampleColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val surfaceElevated: Color,
    val border: Color,
    val borderStrong: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val teal: Color,
    val tealSoft: Color,
    val indigo: Color,
    val indigoSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val terminalBg: Color,
    val terminalText: Color,
    val terminalMuted: Color,
    val success: Color,
    val error: Color,
    val errorSoft: Color,
)

val LightSampleColors = SampleColors(
    isDark = false,
    canvas = Color(0xFFF6F4EE),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFECE9DF),
    surfaceElevated = Color(0xFFFFFFFF),
    border = Color(0xFFE0DDD3),
    borderStrong = Color(0xFFC8C3B6),
    accent = Color(0xFFD94E28),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFFBE9E3),
    teal = Color(0xFF0F766E),
    tealSoft = Color(0xFFD5F5F0),
    indigo = Color(0xFF3730A3),
    indigoSoft = Color(0xFFE4E8FF),
    amber = Color(0xFFB45309),
    amberSoft = Color(0xFFFEF0C7),
    textPrimary = Color(0xFF141517),
    textSecondary = Color(0xFF565A63),
    textMuted = Color(0xFF868B94),
    terminalBg = Color(0xFF13171D),
    terminalText = Color(0xFFE2E8F0),
    terminalMuted = Color(0xFF7D8590),
    success = Color(0xFF15803D),
    error = Color(0xFFDC2626),
    errorSoft = Color(0xFFFEE2E2),
)

val DarkSampleColors = SampleColors(
    isDark = true,
    canvas = Color(0xFF0B0E12),
    surface = Color(0xFF131820),
    surfaceSubtle = Color(0xFF1B222C),
    surfaceElevated = Color(0xFF19202A),
    border = Color(0xFF252E3C),
    borderStrong = Color(0xFF374457),
    accent = Color(0xFFFF6B42),
    onAccent = Color(0xFF180804),
    accentSoft = Color(0xFF3B1B12),
    teal = Color(0xFF2DD4BF),
    tealSoft = Color(0xFF113533),
    indigo = Color(0xFF818CF8),
    indigoSoft = Color(0xFF1D2246),
    amber = Color(0xFFFBBF24),
    amberSoft = Color(0xFF37280B),
    textPrimary = Color(0xFFF1F4F8),
    textSecondary = Color(0xFFA0A8B4),
    textMuted = Color(0xFF6B7380),
    terminalBg = Color(0xFF080B0F),
    terminalText = Color(0xFFE2E8F0),
    terminalMuted = Color(0xFF64748B),
    success = Color(0xFF4ADE80),
    error = Color(0xFFF87171),
    errorSoft = Color(0xFF3B1518),
)

val LocalSampleColors = staticCompositionLocalOf { LightSampleColors }

object SampleTheme {
    val colors: SampleColors
        @Composable
        get() = LocalSampleColors.current
}

private val SampleShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun ServoSampleTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkSampleColors else LightSampleColors
    val m3Scheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            secondary = palette.teal,
            onSecondary = Color(0xFF04201E),
            secondaryContainer = palette.tealSoft,
            onSecondaryContainer = palette.teal,
            tertiary = palette.indigo,
            onTertiary = Color.White,
            tertiaryContainer = palette.indigoSoft,
            onTertiaryContainer = palette.indigo,
            background = palette.canvas,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderStrong,
            outlineVariant = palette.border,
            error = palette.error,
            errorContainer = palette.errorSoft,
            onErrorContainer = palette.error,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            secondary = palette.teal,
            onSecondary = Color.White,
            secondaryContainer = palette.tealSoft,
            onSecondaryContainer = palette.teal,
            tertiary = palette.indigo,
            onTertiary = Color.White,
            tertiaryContainer = palette.indigoSoft,
            onTertiaryContainer = palette.indigo,
            background = palette.canvas,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderStrong,
            outlineVariant = palette.border,
            error = palette.error,
            errorContainer = palette.errorSoft,
            onErrorContainer = palette.error,
        )
    }

    CompositionLocalProvider(LocalSampleColors provides palette) {
        MaterialTheme(
            colorScheme = m3Scheme,
            shapes = SampleShapes,
            content = content,
        )
    }
}
