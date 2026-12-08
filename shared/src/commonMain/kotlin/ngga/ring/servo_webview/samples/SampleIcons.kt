package ngga.ring.servo_webview.samples

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class SampleIconGlyph {
    Back,
    Forward,
    ChevronRight,
    ChevronDown,
    Refresh,
    Stop,
    Search,
    Sun,
    Moon,
    Info,
    Terminal,
    Trash,
    Globe,
    Play,
    ZoomIn,
    ZoomOut,
    Shield,
    Code,
    Sliders,
    Layers,
}

@Composable
fun SampleIcon(
    glyph: SampleIconGlyph,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = LocalContentColor.current,
    strokeWidth: Dp = 1.75.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokePx = strokeWidth.toPx()
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (glyph) {
            SampleIconGlyph.Back -> {
                val path = Path().apply {
                    moveTo(w * 0.62f, h * 0.22f)
                    lineTo(w * 0.32f, h * 0.50f)
                    lineTo(w * 0.62f, h * 0.78f)
                }
                drawPath(path, color = tint, style = stroke)
            }

            SampleIconGlyph.Forward -> {
                val path = Path().apply {
                    moveTo(w * 0.38f, h * 0.22f)
                    lineTo(w * 0.68f, h * 0.50f)
                    lineTo(w * 0.38f, h * 0.78f)
                }
                drawPath(path, color = tint, style = stroke)
            }

            SampleIconGlyph.ChevronRight -> {
                val path = Path().apply {
                    moveTo(w * 0.38f, h * 0.26f)
                    lineTo(w * 0.64f, h * 0.50f)
                    lineTo(w * 0.38f, h * 0.74f)
                }
                drawPath(path, color = tint, style = stroke)
            }

            SampleIconGlyph.ChevronDown -> {
                val path = Path().apply {
                    moveTo(w * 0.26f, h * 0.38f)
                    lineTo(w * 0.50f, h * 0.64f)
                    lineTo(w * 0.74f, h * 0.38f)
                }
                drawPath(path, color = tint, style = stroke)
            }

            SampleIconGlyph.Refresh -> {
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

            SampleIconGlyph.Stop -> {
                val pad = w * 0.27f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(pad, pad),
                    size = Size(w - pad * 2f, h - pad * 2f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = stroke,
                )
            }

            SampleIconGlyph.Search -> {
                val center = Offset(w * 0.44f, h * 0.44f)
                val radius = w * 0.25f
                drawCircle(color = tint, radius = radius, center = center, style = stroke)
                drawLine(
                    color = tint,
                    start = Offset(w * 0.62f, h * 0.62f),
                    end = Offset(w * 0.82f, h * 0.82f),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
            }

            SampleIconGlyph.Sun -> {
                val c = Offset(w * 0.5f, h * 0.5f)
                drawCircle(color = tint, radius = w * 0.19f, center = c, style = stroke)
                for (i in 0 until 8) {
                    val angle = (i * 45.0) * (PI / 180.0)
                    val sx = c.x + (w * 0.30f) * cos(angle).toFloat()
                    val sy = c.y + (h * 0.30f) * sin(angle).toFloat()
                    val ex = c.x + (w * 0.40f) * cos(angle).toFloat()
                    val ey = c.y + (h * 0.40f) * sin(angle).toFloat()
                    drawLine(tint, Offset(sx, sy), Offset(ex, ey), strokePx, StrokeCap.Round)
                }
            }

            SampleIconGlyph.Moon -> {
                val path = Path().apply {
                    moveTo(w * 0.64f, h * 0.20f)
                    cubicTo(w * 0.36f, h * 0.20f, w * 0.20f, h * 0.42f, w * 0.24f, h * 0.64f)
                    cubicTo(w * 0.29f, h * 0.82f, w * 0.52f, h * 0.86f, w * 0.76f, h * 0.72f)
                    cubicTo(w * 0.54f, h * 0.74f, w * 0.42f, h * 0.54f, w * 0.46f, h * 0.36f)
                    cubicTo(w * 0.48f, h * 0.28f, w * 0.55f, h * 0.22f, w * 0.64f, h * 0.20f)
                    close()
                }
                drawPath(path, color = tint, style = stroke)
            }

            SampleIconGlyph.Info -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.36f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke,
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.5f, h * 0.47f),
                    end = Offset(w * 0.5f, h * 0.68f),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = tint,
                    radius = strokePx * 0.65f,
                    center = Offset(w * 0.5f, h * 0.33f),
                )
            }

            SampleIconGlyph.Terminal -> {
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
                drawLine(
                    color = tint,
                    start = Offset(w * 0.52f, h * 0.60f),
                    end = Offset(w * 0.68f, h * 0.60f),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
            }

            SampleIconGlyph.Trash -> {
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

            SampleIconGlyph.Globe -> {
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

            SampleIconGlyph.Play -> {
                val path = Path().apply {
                    moveTo(w * 0.32f, h * 0.22f)
                    lineTo(w * 0.76f, h * 0.50f)
                    lineTo(w * 0.32f, h * 0.78f)
                    close()
                }
                drawPath(path, color = tint, style = stroke)
            }

            SampleIconGlyph.ZoomIn -> {
                val c = Offset(w * 0.43f, h * 0.43f)
                drawCircle(tint, w * 0.24f, c, style = stroke)
                drawLine(tint, Offset(w * 0.61f, h * 0.61f), Offset(w * 0.82f, h * 0.82f), strokePx, StrokeCap.Round)
                drawLine(tint, Offset(c.x - w * 0.11f, c.y), Offset(c.x + w * 0.11f, c.y), strokePx, StrokeCap.Round)
                drawLine(tint, Offset(c.x, c.y - w * 0.11f), Offset(c.x, c.y + w * 0.11f), strokePx, StrokeCap.Round)
            }

            SampleIconGlyph.ZoomOut -> {
                val c = Offset(w * 0.43f, h * 0.43f)
                drawCircle(tint, w * 0.24f, c, style = stroke)
                drawLine(tint, Offset(w * 0.61f, h * 0.61f), Offset(w * 0.82f, h * 0.82f), strokePx, StrokeCap.Round)
                drawLine(tint, Offset(c.x - w * 0.11f, c.y), Offset(c.x + w * 0.11f, c.y), strokePx, StrokeCap.Round)
            }

            SampleIconGlyph.Shield -> {
                val path = Path().apply {
                    moveTo(w * 0.50f, h * 0.16f)
                    lineTo(w * 0.78f, h * 0.28f)
                    lineTo(w * 0.76f, h * 0.54f)
                    cubicTo(w * 0.73f, h * 0.72f, w * 0.60f, h * 0.80f, w * 0.50f, h * 0.84f)
                    cubicTo(w * 0.40f, h * 0.80f, w * 0.27f, h * 0.72f, w * 0.24f, h * 0.54f)
                    lineTo(w * 0.22f, h * 0.28f)
                    close()
                }
                drawPath(path, color = tint, style = stroke)
            }

            SampleIconGlyph.Code -> {
                val left = Path().apply {
                    moveTo(w * 0.36f, h * 0.30f)
                    lineTo(w * 0.18f, h * 0.50f)
                    lineTo(w * 0.36f, h * 0.70f)
                }
                val right = Path().apply {
                    moveTo(w * 0.64f, h * 0.30f)
                    lineTo(w * 0.82f, h * 0.50f)
                    lineTo(w * 0.64f, h * 0.70f)
                }
                drawPath(left, color = tint, style = stroke)
                drawPath(right, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.56f, h * 0.26f), Offset(w * 0.44f, h * 0.74f), strokePx, StrokeCap.Round)
            }

            SampleIconGlyph.Sliders -> {
                drawLine(tint, Offset(w * 0.18f, h * 0.32f), Offset(w * 0.82f, h * 0.32f), strokePx, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.18f, h * 0.68f), Offset(w * 0.82f, h * 0.68f), strokePx, StrokeCap.Round)
                drawCircle(tint, w * 0.08f, Offset(w * 0.36f, h * 0.32f), style = stroke)
                drawCircle(tint, w * 0.08f, Offset(w * 0.64f, h * 0.68f), style = stroke)
            }

            SampleIconGlyph.Layers -> {
                val top = Path().apply {
                    moveTo(w * 0.50f, h * 0.18f)
                    lineTo(w * 0.82f, h * 0.36f)
                    lineTo(w * 0.50f, h * 0.54f)
                    lineTo(w * 0.18f, h * 0.36f)
                    close()
                }
                val mid = Path().apply {
                    moveTo(w * 0.18f, h * 0.52f)
                    lineTo(w * 0.50f, h * 0.70f)
                    lineTo(w * 0.82f, h * 0.52f)
                }
                val bot = Path().apply {
                    moveTo(w * 0.18f, h * 0.67f)
                    lineTo(w * 0.50f, h * 0.85f)
                    lineTo(w * 0.82f, h * 0.67f)
                }
                drawPath(top, color = tint, style = stroke)
                drawPath(mid, color = tint, style = stroke)
                drawPath(bot, color = tint, style = stroke)
            }
        }
    }
}
