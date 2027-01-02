package rhine.music.database.kotlin.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 透明主题实时 GPU 液态玻璃宿主：由主界面在 3D 场景可见时提供，负责把 Compose 面板矩形回传给渲染器。 */
interface GlassPanelHost {
    fun update(
        id: String,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cornerRadiusUvY: Float,
        accent: Float,
        alpha: Float,
    )

    fun remove(id: String)

    fun updateDockMetaball(
        pillLeft: Float,
        pillTop: Float,
        pillRight: Float,
        pillBottom: Float,
        circleCx: Float,
        circleCy: Float,
        circleRadiusUvY: Float,
        mergeKUvY: Float,
    ) {}

    fun clearDockMetaball() {}
}

val LocalGlassPanelHost = compositionLocalOf<GlassPanelHost?> { null }

/** 透明主题 2D 页面（我的 / 发现 / 搜索 / 设置）的实时背景图层，供底部液态玻璃底栏采样折射。 */
val LocalGlass2dBackdrop = compositionLocalOf<GraphicsLayer?> { null }

/** 悬浮液态玻璃底栏高度，供各 2D 页面与资料库底部留出安全滚动留白。 */
val LocalGlassBottomInset = compositionLocalOf { 0.dp }

/**
 * 主界面容器切换：
 * - [floating] 为真（透明主题竖屏）时用 Box 叠加，让 2D 页面滚入悬浮液态玻璃底栏下方并实时录制至 [backdrop]；
 * - [floating] 为假时保留原有的 Column 垂直排版，零额外开销。
 */
@Composable
fun FloatingGlassDockLayout(
    floating: Boolean,
    record2d: Boolean,
    backdrop: GraphicsLayer,
    showBottomBar: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    if (floating) {
        Box(modifier = modifier) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        if (record2d) {
                            backdrop.record { this@drawWithContent.drawContent() }
                            drawLayer(backdrop)
                        } else {
                            drawContent()
                        }
                    },
            ) {
                content()
            }
            if (showBottomBar) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    bottomBar()
                }
            }
        }
    } else {
        Column(modifier = modifier) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                content()
            }
            if (showBottomBar) {
                bottomBar()
            }
        }
    }
}

/**
 * 上报当前组件的根窗口归一化矩形，由 OpenGL FINAL_FRAG 在其下方渲染 Kawase 模糊 + 折射 / 色散 / 边缘焦散。
 */
fun Modifier.liquidGlassBackdrop(
    id: String,
    cornerRadius: Dp,
    accent: Float = 0f,
    alpha: Float = 1f,
    enabled: Boolean = true,
    extendBottom: Boolean = false,
): Modifier = composed {
    val host = LocalGlassPanelHost.current
    val density = LocalDensity.current
    val radiusPx = with(density) { cornerRadius.toPx() }
    DisposableEffect(host, id, enabled) {
        if (!enabled) host?.remove(id)
        onDispose { host?.remove(id) }
    }
    if (host == null || !enabled || alpha <= 0.001f) {
        this
    } else {
        this.onGloballyPositioned { coords ->
            if (!coords.isAttached) return@onGloballyPositioned
            val root = coords.findRootCoordinates()
            val rw = root.size.width.toFloat()
            val rh = root.size.height.toFloat()
            if (rw <= 1f || rh <= 1f) return@onGloballyPositioned
            val b = coords.boundsInRoot()
            val clampedR = minOf(radiusPx, minOf(b.width, b.height) * 0.5f).coerceAtLeast(0f)
            host.update(
                id = id,
                left = b.left / rw,
                top = b.top / rh,
                right = b.right / rw,
                bottom = if (extendBottom) 1.08f else b.bottom / rh,
                cornerRadiusUvY = clampedR / rh,
                accent = accent,
                alpha = alpha,
            )
        }
    }
}

/** 透明主题的玻璃基色（与上游调色板 paper 一致）。 */
val GlassBaseColor = Color(0xFF0E1420)
/** 冰空蓝强调色（上游 glass amber）。 */
val GlassAccentColor = Color(0xFF6EB4FF)
/** 透明主题下玻璃描边 / 图标高光用的冷白。 */
val GlassHighlightColor = Color(0xFFECF1F8)

/**
 * 液态玻璃表面：
 * - [liveBackdrop] 为真时：底层已有真实 GPU Kawase 模糊与折射，这里只叠一层通透高光膜与细描边；
 * - [liveBackdrop] 为假时（如遮挡态 2D 页面）：使用深蓝渐变 + 斜向光泽 + 三段高光描边保持精致质感。
 */
fun Modifier.liquidGlass(
    shape: Shape,
    base: Color = GlassBaseColor,
    opacity: Float = 0.74f,
    borderAlpha: Float = 0.34f,
    borderWidth: Dp = 1.dp,
    accentBorder: Boolean = false,
    liveBackdrop: Boolean = false,
): Modifier = if (liveBackdrop) {
    this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (accentBorder) 0.17f else 0.13f),
                0.38f to base.copy(alpha = if (accentBorder) 0.24f else 0.19f),
                1f to base.copy(alpha = if (accentBorder) 0.22f else 0.22f),
            ),
            shape,
        )
        .background(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = if (accentBorder) 0.14f else 0.11f),
                0.28f to Color.Transparent,
                0.76f to Color.Transparent,
                1f to GlassAccentColor.copy(alpha = if (accentBorder) 0.12f else 0.06f),
            ),
            shape,
        )
        .border(
            (borderWidth.value * 0.8f).dp,
            Brush.verticalGradient(
                0f to if (accentBorder) GlassAccentColor.copy(alpha = 0.58f) else Color.White.copy(alpha = borderAlpha * 0.85f),
                0.45f to GlassAccentColor.copy(alpha = borderAlpha * 0.32f),
                1f to Color.White.copy(alpha = borderAlpha * 0.42f),
            ),
            shape,
        )
} else {
    this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                0f to base.copy(alpha = (opacity * 0.66f).coerceIn(0f, 1f)),
                0.44f to base.copy(alpha = (opacity * 0.84f).coerceIn(0f, 1f)),
                1f to base.copy(alpha = (opacity * 0.96f).coerceIn(0f, 1f)),
            ),
            shape,
        )
        .background(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = if (accentBorder) 0.24f else 0.20f),
                0.26f to Color.White.copy(alpha = 0.05f),
                0.62f to Color.Transparent,
                1f to GlassAccentColor.copy(alpha = if (accentBorder) 0.13f else 0.06f),
            ),
            shape,
        )
        .border(
            borderWidth,
            Brush.verticalGradient(
                0f to if (accentBorder) GlassAccentColor.copy(alpha = (borderAlpha * 1.30f).coerceIn(0f, 1f)) else Color.White.copy(alpha = borderAlpha * 1.05f),
                0.46f to GlassAccentColor.copy(alpha = if (accentBorder) borderAlpha * 0.82f else borderAlpha * 0.48f),
                1f to Color.White.copy(alpha = borderAlpha * 0.46f),
            ),
            shape,
        )
}

/**
 * 全屏页面的轻量玻璃底幕：非 Glass 主题直接铺纸色；Glass 主题使用深海蓝纵向渐变 + 三径向柔和光晕，
 * 纯 2D 绘制、零 3D 开销（不破坏遮挡态 0 FPS 暂停策略）。
 */
fun Modifier.glassBackdrop(colors: RhineColors): Modifier =
    if (!colors.isGlass) {
        this.background(colors.paper)
    } else {
        this
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF0A101C),
                    0.50f to Color(0xFF0E1420),
                    1f to Color(0xFF0B1220),
                ),
            )
            .drawBehind {
                val maxDim = maxOf(size.width, size.height).coerceAtLeast(1f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            GlassAccentColor.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.16f, size.height * 0.12f),
                        radius = maxDim * 0.62f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF4282C8).copy(alpha = 0.09f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.56f, size.height * 0.46f),
                        radius = maxDim * 0.52f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF335B99).copy(alpha = 0.14f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.82f),
                        radius = maxDim * 0.58f,
                    ),
                )
            }
    }

/** 通用卡片容器：Glass 主题用圆角液态玻璃，莱茵主题使用同圆角实底细描边。 */
fun Modifier.glassCard(
    colors: RhineColors,
    cornerRadius: Dp = 16.dp,
    opacity: Float = 0.60f,
    selected: Boolean = false,
): Modifier = if (colors.isGlass) {
    this.liquidGlass(
        shape = RoundedCornerShape(cornerRadius),
        base = if (selected) colors.raised else colors.surface,
        opacity = opacity,
        borderAlpha = if (selected) 0.55f else 0.30f,
        accentBorder = selected,
    )
} else {
    val shape = RoundedCornerShape(cornerRadius)
    this
        .clip(shape)
        .background(if (selected) colors.raised else colors.surface, shape)
        .border(0.7.dp, if (selected) colors.amber else colors.line, shape)
}

/** 通用胶囊 / 按钮修饰：Glass 主题胶囊玻璃（主按钮冰空蓝实心），莱茵主题统一圆角矩形。 */
fun Modifier.glassPill(
    colors: RhineColors,
    selected: Boolean = false,
    primary: Boolean = false,
    cornerRadius: Dp = 10.dp,
): Modifier = if (colors.isGlass) {
    val shape = RoundedCornerShape(50)
    when {
        primary -> this.clip(shape).background(colors.amber)
        selected -> this.liquidGlass(
            shape = shape,
            base = colors.amber,
            opacity = 0.24f,
            borderAlpha = 0.62f,
            accentBorder = true,
        )
        else -> this.liquidGlass(
            shape = shape,
            base = colors.surface,
            opacity = 0.54f,
            borderAlpha = 0.30f,
        )
    }
} else {
    val shape = RoundedCornerShape(cornerRadius)
    when {
        primary -> this.clip(shape).background(colors.ink, shape)
        selected -> this.clip(shape).background(colors.raised, shape).border(0.9.dp, colors.amber, shape)
        else -> this.clip(shape).background(colors.surface, shape).border(0.7.dp, colors.line, shape)
    }
}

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
            MainNavTab.MINE -> {
                // 个人轮廓：头部圆 + 肩部圆弧
                drawCircle(
                    color = color,
                    radius = w * 0.17f,
                    center = Offset(w * 0.5f, h * 0.31f),
                    style = stroke,
                )
                val shoulders = Path().apply {
                    moveTo(w * 0.18f, h * 0.84f)
                    cubicTo(w * 0.20f, h * 0.58f, w * 0.34f, h * 0.54f, w * 0.50f, h * 0.54f)
                    cubicTo(w * 0.66f, h * 0.54f, w * 0.80f, h * 0.58f, w * 0.82f, h * 0.84f)
                }
                drawPath(shoulders, color = color, style = stroke)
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
