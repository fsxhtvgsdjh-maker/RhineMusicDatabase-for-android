package rhine.music.database.kotlin.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 透明主题的玻璃基色（与上游调色板 paper 一致）。 */
val GlassBaseColor = Color(0xFF0E1420)
/** 冰空蓝强调色（上游 glass amber）。 */
val GlassAccentColor = Color(0xFF6EB4FF)
/** 透明主题下玻璃描边 / 图标高光用的冷白。 */
val GlassHighlightColor = Color(0xFFECF1F8)

/**
 * 液态玻璃表面：半透明深蓝渐变 + 顶部斜向高光 + 冷白 / 冰蓝描边。
 * 近似 iOS 26 UIGlassEffect 与上游 Frosted 面板的观感（Android 无系统级液态玻璃 API）。
 */
fun Modifier.liquidGlass(
    shape: Shape,
    base: Color = GlassBaseColor,
    opacity: Float = 0.74f,
    borderAlpha: Float = 0.34f,
    borderWidth: Dp = 1.dp,
): Modifier = this
    .clip(shape)
    .background(
        Brush.verticalGradient(
            0f to base.copy(alpha = (opacity * 0.76f).coerceIn(0f, 1f)),
            0.46f to base.copy(alpha = (opacity * 0.88f).coerceIn(0f, 1f)),
            1f to base.copy(alpha = opacity.coerceIn(0f, 1f)),
        ),
        shape,
    )
    .background(
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.15f),
            0.32f to Color.White.copy(alpha = 0.035f),
            0.62f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.025f),
        ),
        shape,
    )
    .border(
        borderWidth,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = borderAlpha),
            0.45f to GlassAccentColor.copy(alpha = borderAlpha * 0.32f),
            1f to Color.White.copy(alpha = borderAlpha * 0.38f),
        ),
        shape,
    )

/** 底部导航胶囊图标（对应上游 SF Symbols：music.note.square.stack / safari / magnifyingglass / slider.horizontal.3）。 */
@Composable
fun GlassTabIcon(tab: MainNavTab, color: Color, iconSize: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(iconSize)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = w * 0.085f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        when (tab) {
            MainNavTab.ARCHIVE -> {
                // 叠放的唱片封套 + 音符
                drawRoundRect(
                    color = color.copy(alpha = color.alpha * 0.55f),
                    topLeft = Offset(w * 0.16f, h * 0.10f),
                    size = Size(w * 0.62f, h * 0.62f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                val front = Path().apply {
                    addRoundRect(
                        RoundRect(
                            Rect(w * 0.10f, h * 0.28f, w * 0.82f, h * 0.90f),
                            CornerRadius(w * 0.13f, w * 0.13f),
                        ),
                    )
                }
                drawPath(front, color = color, style = stroke)
                // 音符：符头 + 符杆
                drawCircle(color = color, radius = w * 0.075f, center = Offset(w * 0.40f, h * 0.70f))
                drawLine(
                    color = color,
                    start = Offset(w * 0.465f, h * 0.70f),
                    end = Offset(w * 0.465f, h * 0.46f),
                    strokeWidth = w * 0.085f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.465f, h * 0.46f),
                    end = Offset(w * 0.62f, h * 0.52f),
                    strokeWidth = w * 0.085f,
                    cap = StrokeCap.Round,
                )
            }
            MainNavTab.DISCOVER -> {
                // 指南针：外圈 + 指针菱形
                drawCircle(
                    color = color,
                    radius = w * 0.39f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke,
                )
                val needle = Path().apply {
                    moveTo(w * 0.68f, h * 0.32f)
                    lineTo(w * 0.57f, h * 0.57f)
                    lineTo(w * 0.32f, h * 0.68f)
                    lineTo(w * 0.43f, h * 0.43f)
                    close()
                }
                drawPath(needle, color = color)
            }
            MainNavTab.SEARCH -> {
                // 放大镜
                drawCircle(
                    color = color,
                    radius = w * 0.27f,
                    center = Offset(w * 0.43f, h * 0.43f),
                    style = stroke,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.63f, h * 0.63f),
                    end = Offset(w * 0.85f, h * 0.85f),
                    strokeWidth = w * 0.095f,
                    cap = StrokeCap.Round,
                )
            }
            MainNavTab.SETTINGS -> {
                // 三行滑杆
                val ys = floatArrayOf(0.26f, 0.50f, 0.74f)
                val knobs = floatArrayOf(0.64f, 0.36f, 0.58f)
                for (i in ys.indices) {
                    drawLine(
                        color = color,
                        start = Offset(w * 0.16f, h * ys[i]),
                        end = Offset(w * 0.84f, h * ys[i]),
                        strokeWidth = w * 0.08f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = color,
                        radius = w * 0.105f,
                        center = Offset(w * knobs[i], h * ys[i]),
                    )
                }
            }
        }
    }
}
