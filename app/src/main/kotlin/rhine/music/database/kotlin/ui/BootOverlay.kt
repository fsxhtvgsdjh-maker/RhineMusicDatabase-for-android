package rhine.music.database.kotlin.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** 舞台高度固定 1080（Engine::resize → scene.resize(width / (height / 1080), 1080)）。 */
private const val STAGE_HEIGHT = 1080f

/** 舞台宽度小于该值时走竖屏布局（NativeHudBoot::boot 的 portrait 判据）。 */
private const val PORTRAIT_LIMIT = 1000f

/** 横扫屏时 HUD 舞台在 1920 宽里居中。 */
private const val LANDSCAPE_STAGE_WIDTH = 1920f

/**
 * Qt 手机版的 4 秒圆圈扫描开屏（NativeHudBoot::boot + scan）。
 *
 * 2D 圆圈层整屏盖住 3D 场景，[BootTimeline.backgroundOpacity] 归零后由调用方移除。
 * 时间轴由场景控制器持有（[bootElapsed]），保证 2D 层与 3D 暖场渐入严格同步。
 */
@Composable
fun BootOverlay(
    bootElapsed: () -> Double,
    bootActive: () -> Boolean,
    colors: RhineColors,
    fonts: RhineFonts,
    onSkip: () -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val lettering = remember(context) { BootLettering.load(context) }
    val permissionGlyphs = remember(lettering) { lettering["permission"].orEmpty() }
    val permissionLetters = remember(permissionGlyphs) { permissionGlyphs.map(::bootGlyphPath) }
    var elapsed by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            val now = bootElapsed()
            elapsed = now.toFloat()
            // 只有控制器确实已退出开屏才收尾：重播可能正好把时间轴拉回 0。
            if (now >= BootTimeline.DURATION && !bootActive()) break
        }
        onFinished()
    }

    val sample = BootTimeline.sample(elapsed.toDouble())
    val permissionRun = remember(permissionGlyphs, permissionLetters, sample.scanTracking) {
        bootArtRunPath(permissionGlyphs, permissionLetters, BootTimeline.SCAN_FONT, sample.scanTracking)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // 1 舞台单位对应多少 dp；竖屏时舞台宽度由屏幕宽高比推出。
        val stageScale = maxHeight.value / STAGE_HEIGHT
        val stageWidth = maxWidth.value / stageScale
        val portrait = stageWidth < PORTRAIT_LIMIT
        val offset = if (portrait) 0f else (stageWidth - LANDSCAPE_STAGE_WIDTH) / 2f

        Canvas(modifier = Modifier.fillMaxSize()) {
            val unit = stageScale * density.density
            // DrawTransform.scale 的 pivot 默认是画布中心，这里必须钉在左上角：
            // 舞台坐标以 (0,0) 为原点铺满全屏，绕中心缩放会把整层甩到屏幕左上角之外。
            withTransform({ scale(unit, unit, Offset.Zero) }) {
                drawBootStage(
                    sample = sample,
                    stageWidth = stageWidth,
                    portrait = portrait,
                    offset = offset,
                    dark = colors.isDark,
                    fonts = fonts,
                    measurer = measurer,
                    // TextUnit 的 sp → px 是 value * fontScale * density；画布内部 1 舞台单位
                    // 等于 unit px，所以两者都要除掉，1 舞台单位才恰好等于 1 字号单位。
                    spPerStage = density.density * density.fontScale,
                    permission = permissionGlyphs,
                    permissionRun = permissionRun,
                )
            }
        }

        // 「ENTER SYSTEM ↗」热区：与 NativeHudBoot::button 的 hit 矩形一致。
        val buttonX = if (portrait) stageWidth - 204f else stageWidth - 261f
        val buttonY = if (portrait) 942f else 994f
        val buttonWidth = if (portrait) 172f else 202f
        val buttonHeight = if (portrait) 44f else 40f
        Box(
            modifier = Modifier
                .offset((buttonX * stageScale).dp, (buttonY * stageScale).dp)
                .size((buttonWidth * stageScale).dp, (buttonHeight * stageScale).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSkip,
                ),
        )
    }
}

private fun DrawScope.drawBootStage(
    sample: BootTimeline.Sample,
    stageWidth: Float,
    portrait: Boolean,
    offset: Float,
    dark: Boolean,
    fonts: RhineFonts,
    measurer: TextMeasurer,
    spPerStage: Float,
    permission: List<BootGlyph>,
    permissionRun: Path,
) {
    val ink = bootInk(dark)
    val paper = if (dark) Color(17, 24, 27) else Color(1, 1, 1)
    val amber = Color(237, 130, 27)
    val background = sample.backgroundOpacity.toFloat()

    if (background > 0f) {
        val centerX = offset + if (portrait) stageWidth / 2f else 979.2f
        val centerY = if (portrait) 520f else 518.4f
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to if (dark) Color(32, 42, 47) else Color(231, 231, 225),
                    0.76f to if (dark) Color(23, 33, 37) else Color(227, 225, 220),
                    1f to if (dark) Color(17, 24, 27) else Color(228, 223, 219),
                ),
                center = Offset(centerX, centerY),
                radius = 1100f,
            ),
            topLeft = Offset(-4096f, -4096f),
            size = Size(8192f, 8192f),
            alpha = background,
        )
    }

    drawBootScan(
        sample = sample,
        centerX = offset + if (portrait) stageWidth / 2f else 960f,
        centerY = if (portrait) 515f else 540f,
        sceneScale = if (portrait) min(0.92f, stageWidth / 650f) else 1f,
        // 扫描中心到屏幕边缘的安全半径：纸色弧超出这个范围就会横穿屏幕角落。
        safeRadius = if (portrait) stageWidth / 2f else 540f,
        ink = ink,
        paper = paper,
        amber = amber,
        permission = permission,
        permissionRun = permissionRun,
    )

    // 品牌三行：竖屏时锚点 (59, 115.425) 落到 (32 + x*0.45, 72) 并缩到 0.76。
    sample.brand.forEachIndexed { index, line ->
        val lineAlpha = line.opacity.toFloat()
        if (lineAlpha <= 0f) return@forEachIndexed
        withTransform({
            if (portrait) {
                translate(32f + (line.x * 0.45).toFloat(), 72f)
                scale(0.76f, 0.76f, Offset.Zero)
                translate(-59f, -115.425f)
            } else {
                translate(line.x.toFloat(), 0f)
            }
        }) {
            when (index) {
                0 -> bootText(measurer, "RHINE LAB", 59f, 115.425f, 50.75f, fonts.bold, 1f, ink, lineAlpha, spPerStage)
                1 -> bootText(measurer, "MUSIC DATABASE", 59f, 169f, 22f, fonts.demibold, 1.7f, ink, lineAlpha, spPerStage)
                else -> {
                    drawRect(ink, Offset(59f, 212f), Size(300f, 1f), alpha = lineAlpha * 0.65f)
                    bootText(
                        measurer,
                        "INDEX / COLLECTION / TRACK",
                        59f,
                        228f,
                        11f,
                        fonts.regular,
                        1.2f,
                        ink,
                        lineAlpha,
                        spPerStage,
                    )
                }
            }
        }
    }

    if (background <= 0f) return

    if (sample.poweredLetters > 0) {
        val revealed = sample.poweredLetters.toFloat() / BootTimeline.POWERED_LETTERS
        if (portrait) {
            clipRect(30f, 952f, 30f + 224f * revealed, 952f + 30f) {
                bootText(measurer, "POWERED BY", 32f, 956f, 13.5f, fonts.regular, 0f, ink, background, spPerStage)
                bootText(measurer, "RHINE LAB", 132f, 956f, 13.5f, fonts.bold, 0f, ink, background, spPerStage)
                drawRect(ink, Offset(226f, 962f), Size(18f, 4.5f), alpha = background)
            }
        } else {
            clipRect(stageWidth - 354f, 945f, stageWidth - 354f + 295f * revealed, 945f + 35f) {
                bootText(measurer, "POWERED BY", stageWidth - 354f, 947f, 19f, fonts.regular, 0f, ink, background, spPerStage)
                bootText(measurer, "RHINE LAB", stageWidth - 218f, 947f, 19f, fonts.bold, 0f, ink, background, spPerStage)
                drawRect(ink, Offset(stageWidth - 84f, 955f), Size(25f, 6f), alpha = background)
            }
        }
    }

    // button() 的文字基线：y + (height - size) / 2 - 4。
    if (portrait) {
        bootText(
            measurer,
            "ENTER SYSTEM ↗",
            stageWidth - 204f,
            942f + (44f - 13.5f) / 2f - 4f,
            13.5f,
            fonts.regular,
            0f,
            ink,
            background,
            spPerStage,
        )
    } else {
        bootText(
            measurer,
            "ENTER SYSTEM ↗",
            stageWidth - 261f,
            994f + (40f - 14f) / 2f - 4f,
            14f,
            fonts.regular,
            0f,
            ink,
            background,
            spPerStage,
        )
    }
}

private fun DrawScope.drawBootScan(
    sample: BootTimeline.Sample,
    centerX: Float,
    centerY: Float,
    sceneScale: Float,
    safeRadius: Float,
    ink: Color,
    paper: Color,
    amber: Color,
    permission: List<BootGlyph>,
    permissionRun: Path,
) {
    val music = sample.scan
    val orbit = sample.orbit
    val ringScale = sample.ringScale.toFloat()
    val ringAlpha = sample.ringOpacity.toFloat()
    // 纸色弧（Qt 里是白色）只用来在墨环上挖缺口：暗色主题下它是近黑色，
    // 一旦跑到墨环外面就会在屏幕上留下一道突兀的黑弧（顶端左角那道黑线 / 出线）。
    // 半径超出安全范围时先淡出，收进画面后再画，终段的构图不受影响。
    val paperFade = ((safeRadius / sceneScale - music.whiteRadius) / 80.0).coerceIn(0.0, 1.0).toFloat()

    withTransform({
        translate(centerX, centerY)
        scale(sceneScale, sceneScale, Offset.Zero)
        translate(-960f, -540f)
    }) {
        withTransform({
            translate(960f, 540f)
            scale(ringScale, ringScale, Offset.Zero)
            translate(-960f, -540f)
        }) {
            bootArc(music.radius, music.outerStart, music.outerSweep, 960.0, 540.0, 2.4, ink, ringAlpha)
            bootArc(music.whiteRadius, music.whiteStart, music.whiteSweep, 960.0, 540.0, 4.0, paper, ringAlpha * paperFade)
            bootArc(music.innerRadius, music.innerStart, music.innerSweep, 960.0, 540.0, 2.0, ink, ringAlpha)
            bootArc(
                music.innerRadius,
                music.innerStart + PI,
                music.innerSweep,
                960.0,
                540.0,
                2.0,
                ink,
                ringAlpha,
            )
            if (orbit.sideVisible) {
                for (side in orbit.sides) {
                    bootArc(side.radius, side.start, side.sweep, side.x, side.y, 2.0, ink, ringAlpha)
                }
            }
            for (point in orbit.satellites) {
                bootDot(point.x, point.y, point.radius, ink, ringAlpha)
            }
            if (sample.ornament) bootDot(959.5, 539.5, sample.coreRadius, ink, ringAlpha)
            for (index in 0 until 2) {
                val angle = music.orbit + index * PI
                bootDot(
                    960.0 + cos(angle) * music.orbitRadius,
                    540.0 + sin(angle) * music.orbitRadius,
                    music.dotRadius,
                    amber,
                    ringAlpha,
                )
            }
            val black = music.outerStart + music.outerSweep
            bootDot(
                960.0 + cos(black) * music.radius,
                540.0 + sin(black) * music.radius,
                music.blackCap,
                ink,
                ringAlpha,
            )
            val white = music.whiteStart
            bootDot(
                960.0 + cos(white) * music.whiteRadius,
                540.0 + sin(white) * music.whiteRadius,
                music.whiteCap,
                paper,
                ringAlpha * paperFade,
            )
        }

        val permissionAlpha = sample.permissionOpacity.toFloat()
        if (permissionAlpha > 0f && permission.isNotEmpty()) {
            val font = sample.scanFont
            val tracking = sample.scanTracking
            val width = bootArtWidth(permission, font, tracking)
            val scale = (font / 1000.0).toFloat()
            withTransform({
                translate((960.0 - width / 2.0).toFloat(), (540.0 - font / 2.0).toFloat())
                scale(scale, scale, Offset.Zero)
            }) {
                drawPath(permissionRun, color = ink, alpha = permissionAlpha)
            }
        }
    }
}

/** arc 指令：Qt 角度逆时针为正，换算成 Compose 的顺时针角度后符号相反，两次取反抵消。 */
private fun DrawScope.bootArc(
    radius: Double,
    start: Double,
    sweep: Double,
    centerX: Double,
    centerY: Double,
    width: Double,
    color: Color,
    alpha: Float,
) {
    if (radius <= 0.0 || sweep <= 0.0 || alpha <= 0f) return
    val diameter = (radius * 2.0).toFloat()
    drawArc(
        color = color,
        startAngle = (start * 180.0 / PI).toFloat(),
        sweepAngle = (sweep * 180.0 / PI).toFloat(),
        useCenter = false,
        topLeft = Offset((centerX - radius).toFloat(), (centerY - radius).toFloat()),
        size = Size(diameter, diameter),
        alpha = alpha,
        style = Stroke(width = width.toFloat(), cap = StrokeCap.Round),
    )
}

private fun DrawScope.bootDot(
    x: Double,
    y: Double,
    radius: Double,
    color: Color,
    alpha: Float,
) {
    if (radius <= 0.0 || alpha <= 0f) return
    drawCircle(
        color = color,
        radius = radius.toFloat(),
        center = Offset(x.toFloat(), y.toFloat()),
        alpha = alpha,
    )
}

/** text() 指令：基线落在 y + size * 1.044（Glyphs::text）。 */
private fun DrawScope.bootText(
    measurer: TextMeasurer,
    value: String,
    x: Float,
    y: Float,
    size: Float,
    family: FontFamily,
    tracking: Float,
    color: Color,
    alpha: Float,
    spPerStage: Float,
) {
    if (alpha <= 0f) return
    val layout = measurer.measure(
        text = value,
        style = TextStyle(
            fontFamily = family,
            fontSize = (size / spPerStage).sp,
            letterSpacing = (tracking / spPerStage).sp,
        ),
    )
    drawText(
        textLayoutResult = layout,
        color = color,
        topLeft = Offset(x, y + size * 1.044f - layout.firstBaseline),
        alpha = alpha,
    )
}

/** Glyphs::color 的 calibrated 分支：Gamma 1.8 → sRGB。 */
private fun calibrated(value: Double): Float {
    val linear = value.pow(1.8)
    val srgb = if (linear <= 0.0031308) 12.92 * linear else 1.055 * linear.pow(1.0 / 2.4) - 0.055
    return srgb.toFloat()
}

/** NativeHud::ink()。 */
private fun bootInk(dark: Boolean): Color = if (dark) {
    Color(calibrated(0.92), calibrated(0.92), calibrated(0.92), 1f)
} else {
    Color(calibrated(0.08), calibrated(0.085), calibrated(0.075), 1f)
}

/** 单个字形在 1000 单位空间的轮廓。 */
private fun bootGlyphPath(glyph: BootGlyph): Path {
    val path = Path()
    for (segment in glyph.segments) {
        val values = segment.values
        when (segment.kind) {
            SvgKind.MOVE -> path.moveTo(values[0].toFloat(), values[1].toFloat())
            SvgKind.LINE -> path.lineTo(values[0].toFloat(), values[1].toFloat())
            SvgKind.CUBIC -> path.cubicTo(
                values[0].toFloat(),
                values[1].toFloat(),
                values[2].toFloat(),
                values[3].toFloat(),
                values[4].toFloat(),
                values[5].toFloat(),
            )
            SvgKind.CLOSE -> path.close()
        }
    }
    return path
}

/** Glyphs::artRunPath：整串字形合成一条 1000 单位路径，笔位按 advance + trackingEm 递进。 */
private fun bootArtRunPath(
    glyphs: List<BootGlyph>,
    letters: List<Path>,
    size: Double,
    tracking: Double,
): Path {
    val trackingEm = if (size > 0.0) tracking * 1000.0 / size else 0.0
    val run = Path()
    var penX = 0.0
    for (index in glyphs.indices) {
        val letter = letters[index]
        if (!letter.isEmpty) run.addPath(letter, Offset(penX.toFloat(), 0f))
        penX += glyphs[index].advance * 1000.0 + trackingEm
    }
    return run
}
