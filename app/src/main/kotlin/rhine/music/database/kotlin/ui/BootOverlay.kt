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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.protocol.BootAnimationStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** 舞台高度固定 1080（Engine::resize → scene.resize(width / (height / 1080), 1080)）。 */
private const val STAGE_HEIGHT = 1080f

/** 舞台宽度小于该值时走竖屏布局（NativeHudBoot::boot 的 portrait 判据）。 */
private const val PORTRAIT_LIMIT = 1000f

/** 横扫屏时 HUD 舞台在 1920 宽里居中。 */
private const val LANDSCAPE_STAGE_WIDTH = 1920f

/** 莱茵无穷符号 SVG 轮廓（对齐上游 NativeHudBoot.cpp）。 */
private const val LOGO_CONTOUR_SVG =
    "M295 73C295 41 273 15 240 15C221 15 207 23 192 38C186 43 181 47 176 52C127 96 103 128 70 128C38 128 15 " +
        "101 15 70C15 39 37 15 70 15C103 15 127 48 156 75C182 99 208 128 240 128C273 128 295 105 295 73Z"

private data class ContourPiece(
    val from: Offset,
    val ctrlA: Offset,
    val ctrlB: Offset,
    val to: Offset,
    val begin: Double,
    val end: Double,
)

private val FULL_LOGO_CONTOUR_PIECES: List<ContourPiece> by lazy {
    val points = arrayOf(
        doubleArrayOf(295.0, 41.0, 273.0, 15.0, 240.0, 15.0),
        doubleArrayOf(221.0, 15.0, 207.0, 23.0, 192.0, 38.0),
        doubleArrayOf(186.0, 43.0, 181.0, 47.0, 176.0, 52.0),
        doubleArrayOf(127.0, 96.0, 103.0, 128.0, 70.0, 128.0),
        doubleArrayOf(38.0, 128.0, 15.0, 101.0, 15.0, 70.0),
        doubleArrayOf(15.0, 39.0, 37.0, 15.0, 70.0, 15.0),
        doubleArrayOf(103.0, 15.0, 127.0, 48.0, 156.0, 75.0),
        doubleArrayOf(182.0, 99.0, 208.0, 128.0, 240.0, 128.0),
        doubleArrayOf(273.0, 128.0, 295.0, 105.0, 295.0, 73.0),
    )
    val pieces = ArrayList<ContourPiece>(points.size)
    var accumulated = 0.0
    var cursor = Offset(295f, 73f)
    for (p in points) {
        val ca = Offset(p[0].toFloat(), p[1].toFloat())
        val cb = Offset(p[2].toFloat(), p[3].toFloat())
        val to = Offset(p[4].toFloat(), p[5].toFloat())
        val begin = accumulated
        var prev = cursor
        for (s in 1..256) {
            val t = s / 256.0
            val inv = 1.0 - t
            val x = inv * inv * inv * cursor.x + 3 * inv * inv * t * ca.x + 3 * inv * t * t * cb.x + t * t * t * to.x
            val y = inv * inv * inv * cursor.y + 3 * inv * inv * t * ca.y + 3 * inv * t * t * cb.y + t * t * t * to.y
            accumulated += hypot(x - prev.x, y - prev.y)
            prev = Offset(x.toFloat(), y.toFloat())
        }
        pieces += ContourPiece(cursor, ca, cb, to, begin, accumulated)
        cursor = to
    }
    pieces
}

private val FULL_LOGO_CONTOUR_LENGTH: Double by lazy {
    FULL_LOGO_CONTOUR_PIECES.lastOrNull()?.end ?: 0.0
}

private val FULL_LOGO_PATH: Path by lazy {
    Path().apply {
        moveTo(295f, 73f)
        for (p in FULL_LOGO_CONTOUR_PIECES) {
            cubicTo(p.ctrlA.x, p.ctrlA.y, p.ctrlB.x, p.ctrlB.y, p.to.x, p.to.y)
        }
        close()
    }
}

private fun lerpOffset(a: Offset, b: Offset, t: Float): Offset =
    Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

/** de Casteljau 截取莱茵无穷符号连续开路径，对齐上游 `NativeHudBoot.cpp::contourSegment`。 */
private fun contourSegmentPath(startFraction: Double, lengthFraction: Double): Path {
    if (lengthFraction >= 0.999999) return FULL_LOGO_PATH
    val total = FULL_LOGO_CONTOUR_LENGTH
    if (total <= 0.0 || lengthFraction <= 0.0) return Path()
    val eps = 1e-9 * total
    var begin = (startFraction * total) % total
    if (begin < 0.0) begin += total
    val end = begin + lengthFraction.coerceIn(0.0, 1.0) * total
    val path = Path()
    var started = false
    for (lap in 0..1) {
        val shift = lap * total
        for (piece in FULL_LOGO_CONTOUR_PIECES) {
            val low = maxOf(begin, shift + piece.begin)
            val high = minOf(end, shift + piece.end)
            val span = piece.end - piece.begin
            if (high <= low + eps || span <= 0.0) continue
            val from = ((low - shift - piece.begin) / span).coerceIn(0.0, 1.0).toFloat()
            val to = ((high - shift - piece.begin) / span).coerceIn(0.0, 1.0).toFloat()
            if (to <= from) continue
            val a1 = lerpOffset(piece.from, piece.ctrlA, from)
            val a2 = lerpOffset(piece.ctrlA, piece.ctrlB, from)
            val a3 = lerpOffset(piece.ctrlB, piece.to, from)
            val b1 = lerpOffset(a1, a2, from)
            val b2 = lerpOffset(a2, a3, from)
            val head = lerpOffset(b1, b2, from)
            val local = if (from >= 1f) 1f else (to - from) / (1f - from)
            val d1 = lerpOffset(head, b2, local)
            val d2 = lerpOffset(b2, a3, local)
            val d3 = lerpOffset(a3, piece.to, local)
            val e1 = lerpOffset(d1, d2, local)
            val e2 = lerpOffset(d2, d3, local)
            val tail = lerpOffset(e1, e2, local)
            if (!started) {
                path.moveTo(head.x, head.y)
                started = true
            }
            path.cubicTo(d1.x, d1.y, e1.x, e1.y, tail.x, tail.y)
        }
    }
    return path
}

private val FULL_LOGO_MARK_PATH: Path by lazy {
    Path().apply {
        moveTo(156f, 75f)
        cubicTo(127f, 48f, 103f, 15f, 70f, 15f)
        cubicTo(37f, 15f, 15f, 39f, 15f, 70f)
        cubicTo(15f, 101f, 38f, 128f, 70f, 128f)
        cubicTo(103f, 128f, 127f, 96f, 176f, 52f)
        moveTo(155f, 75f)
        cubicTo(182f, 99f, 208f, 128f, 240f, 128f)
        cubicTo(273f, 128f, 295f, 105f, 295f, 73f)
        cubicTo(295f, 41f, 273f, 15f, 240f, 15f)
        cubicTo(221f, 15f, 207f, 23f, 192f, 38f)
    }
}

private val FULL_LOGO_MARKS_PLUS_MINUS: Path by lazy {
    Path().apply {
        moveTo(44f, 70f); lineTo(94f, 70f)
        moveTo(69f, 45f); lineTo(69f, 95f)
        moveTo(219f, 70f); lineTo(263f, 70f)
    }
}

private val PLUS_PATH: Path by lazy {
    Path().apply {
        moveTo(44f, 70f); lineTo(94f, 70f)
        moveTo(69f, 45f); lineTo(69f, 95f)
    }
}

/**
 * 开屏浮层：支持上游 `v2.3.25` **完整开屏动画（约 22 秒，默认）** 与 **简短圆圈扫描开屏（约 3 秒）**。
 * 时间轴由场景控制器持有（[bootElapsed]），保证 2D 层与 3D 暖场渐入严格同步。
 */
@Composable
fun BootOverlay(
    bootElapsed: () -> Double,
    bootActive: () -> Boolean,
    style: BootAnimationStyle,
    nickname: String = "",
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
    val fullTimeline = remember(context, style) {
        if (style == BootAnimationStyle.FULL) FullBootTimeline.load(context) else null
    }

    val glyphPaths = remember(lettering) {
        lettering.mapValues { (_, list) -> list.map(::bootGlyphPath) }
    }
    val permissionGlyphs = remember(lettering) { lettering["permission"].orEmpty() }
    val permissionLetters = remember(glyphPaths) { glyphPaths["permission"].orEmpty() }
    var elapsed by remember(style) { mutableFloatStateOf(0f) }

    val targetDuration = if (style == BootAnimationStyle.FULL) FullBootTimeline.DURATION else BootTimeline.DURATION
    LaunchedEffect(style) {
        while (true) {
            withFrameNanos { }
            val now = bootElapsed()
            elapsed = now.toFloat()
            if (now >= targetDuration && !bootActive()) break
        }
        onFinished()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val stageScale = maxHeight.value / STAGE_HEIGHT
        val stageWidth = maxWidth.value / stageScale
        val portrait = stageWidth < PORTRAIT_LIMIT
        val offset = if (portrait) 0f else (stageWidth - LANDSCAPE_STAGE_WIDTH) / 2f

        if (style == BootAnimationStyle.FULL && fullTimeline != null) {
            val fullSample = fullTimeline.sample(elapsed.toDouble())
            val permissionRun = remember(permissionGlyphs, permissionLetters, fullSample.scanTracking) {
                bootArtRunPath(permissionGlyphs, permissionLetters, BootTimeline.SCAN_FONT, fullSample.scanTracking)
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val unit = stageScale * density.density
                withTransform({ scale(unit, unit, Offset.Zero) }) {
                    drawFullBootStage(
                        sample = fullSample,
                        stageWidth = stageWidth,
                        portrait = portrait,
                        offset = offset,
                        dark = colors.isDark,
                        nickname = nickname,
                        fonts = fonts,
                        measurer = measurer,
                        spPerStage = density.density * density.fontScale,
                        lettering = lettering,
                        glyphPaths = glyphPaths,
                        permissionRun = permissionRun,
                    )
                }
            }
        } else {
            val sample = BootTimeline.sample(elapsed.toDouble())
            val permissionRun = remember(permissionGlyphs, permissionLetters, sample.scanTracking) {
                bootArtRunPath(permissionGlyphs, permissionLetters, BootTimeline.SCAN_FONT, sample.scanTracking)
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val unit = stageScale * density.density
                withTransform({ scale(unit, unit, Offset.Zero) }) {
                    drawBootStage(
                        sample = sample,
                        stageWidth = stageWidth,
                        portrait = portrait,
                        offset = offset,
                        dark = colors.isDark,
                        fonts = fonts,
                        measurer = measurer,
                        spPerStage = density.density * density.fontScale,
                        permission = permissionGlyphs,
                        permissionRun = permissionRun,
                    )
                }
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
                .semantics { contentDescription = "ENTER SYSTEM ↗" }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSkip,
                ),
        )
    }
}

private fun DrawScope.drawFullBootStage(
    sample: FullBootTimeline.Sample,
    stageWidth: Float,
    portrait: Boolean,
    offset: Float,
    dark: Boolean,
    nickname: String,
    fonts: RhineFonts,
    measurer: TextMeasurer,
    spPerStage: Float,
    lettering: Map<String, List<BootGlyph>>,
    glyphPaths: Map<String, List<Path>>,
    permissionRun: Path,
) {
    val ink = bootInk(dark)
    val paper = if (dark) Color(17, 24, 27) else Color(1, 1, 1)
    val amber = Color(237, 130, 27)
    val bg = sample.backgroundOpacity.toFloat()

    if (bg > 0f) {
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
            alpha = bg,
        )
    }

    // 完整开屏主舞台（1920×1080 居中，竖屏等比缩小并保留左右安全边距，完整呈现无穷符号 + 认证文案 + 欢迎面板）。
    val contentScale = if (portrait) min(0.88f, stageWidth / 1060f) else 1f
    val contentCenterX = if (portrait) stageWidth / 2f else offset + 960f
    val contentCenterY = if (portrait) 520f else 540f

    withTransform({
        translate(contentCenterX, contentCenterY)
        scale(contentScale, contentScale, Offset.Zero)
        translate(-960f, -540f)
    }) {
        // 1. ACCESS PERMISSION REQUIRED
        if (sample.accessOpacity > 0.0) {
            drawBootArt(
                key = "access",
                x = 800f,
                y = 532f,
                size = 18.0,
                count = sample.access.length,
                tracking = 0.0,
                color = ink,
                alpha = sample.accessOpacity.toFloat(),
                lettering = lettering,
                glyphPaths = glyphPaths,
            )
        }

        // 2. 莱茵无穷符号描边 + 旋转十字 / 横杠 + RHINE·LAB
        if (sample.logoOpacity > 0.0) {
            val logo = sample.logo
            val logoAlpha = sample.logoOpacity.toFloat()
            withTransform({
                translate((518.0 + logo.offsetX).toFloat(), 463f)
                val s = (296.0 / 310.0).toFloat()
                scale(s, s, Offset.Zero)
            }) {
                val seg = contourSegmentPath(logo.start, logo.length)
                if (!seg.isEmpty && logo.strokeWidth > 0.0) {
                    drawPath(seg, color = ink, alpha = logoAlpha, style = Stroke(width = logo.strokeWidth.toFloat()))
                }
                val symScale = logo.symbolScale.toFloat()
                if (symScale > 0f) {
                    withTransform({
                        translate(logo.plusX.toFloat(), 70f)
                        rotate(logo.plusAngle.toFloat(), Offset.Zero)
                        scale(symScale, symScale, Offset.Zero)
                        translate(-69f, -70f)
                    }) {
                        drawPath(PLUS_PATH, color = ink, alpha = logoAlpha, style = Stroke(width = 15f))
                    }
                    withTransform({
                        translate(logo.minusX.toFloat(), 70f)
                        scale(symScale, symScale, Offset.Zero)
                    }) {
                        val half = (logo.minusWidth / 2.0).toFloat()
                        if (half > 0f) {
                            drawLine(ink, Offset(-half, 0f), Offset(half, 0f), strokeWidth = 15f, alpha = logoAlpha)
                        }
                    }
                }
                if (sample.logoLetters.isNotEmpty()) {
                    bootText(
                        measurer,
                        sample.logoLetters,
                        20f,
                        174f - 16f * 1.044f,
                        16f,
                        fonts.bold,
                        22f,
                        ink,
                        logoAlpha,
                        spPerStage,
                    )
                }
            }
        }

        // 3. ID CONFIRMED / REQUEST RECEIVED / START PROCESSING...
        if (sample.authOpacity > 0.0) {
            val authAlpha = sample.authOpacity.toFloat()
            bootText(measurer, "▪", 907f, 528f, 14f, fonts.regular, 0f, ink, authAlpha, spPerStage)
            val auth = sample.auth
            val key = when {
                auth.startsWith("ID") -> "identity"
                auth.startsWith("REQUEST") -> "request"
                auth.startsWith(" ") -> "processingGlitch"
                else -> "processing"
            }
            val size = 21.35
            val tracking = -0.00909 * size
            val prefix = "ID CONFIRMED : "
            val count = if (key == "identity") min(auth.length, prefix.length) else auth.length
            drawBootArt(key, 931f, 527f, size, count, tracking, ink, authAlpha, lettering, glyphPaths)

            if (key == "identity" && auth.length >= prefix.length) {
                val idGlyphs = lettering["identity"].orEmpty().take(prefix.length)
                val x = (931.0 + bootArtWidth(idGlyphs, size, tracking) + tracking).toFloat()
                val cleanName = nickname.trim()
                val len = if (cleanName.isEmpty()) 5 else cleanName.codePointCount(0, cleanName.length)
                val visible = if (sample.frame < 321) 0 else min(len, 1 + floor((sample.frame - 321) * (len - 1).toDouble() / 18.0).toInt())
                if (cleanName.isNotEmpty() && visible > 0) {
                    val endIdx = cleanName.offsetByCodePoints(0, visible.coerceAtMost(len))
                    val shown = cleanName.substring(0, endIdx)
                    bootText(measurer, shown, x, 527f, size.toFloat() * 0.92f, fonts.regular, 0f, ink, authAlpha, spPerStage)
                } else {
                    for (idx in 0 until visible) {
                        drawRect(ink, Offset(x + idx * 18f, 530f), Size(14f, 14f), alpha = authAlpha)
                    }
                }
            }
        }

        // 4. 圆圈扫描段（19.48..22.76s）
        if (sample.scanVisible) {
            drawBootScanCore(
                scan = sample.scan,
                orbit = sample.orbit,
                ringScale = sample.ringScale.toFloat(),
                ringAlpha = sample.ringOpacity.toFloat(),
                permissionAlpha = sample.permissionOpacity.toFloat(),
                ornament = sample.ornament,
                coreRadius = sample.coreRadius,
                scanFont = sample.scanFont,
                scanTracking = sample.scanTracking,
                safeRadius = 540f,
                sceneScale = 1f,
                ink = ink,
                paper = paper,
                amber = amber,
                permission = lettering["permission"].orEmpty(),
                permissionRun = permissionRun,
            )
        }

        // 5. 欢迎面板（22.76..26.92s）
        if (sample.welcomeVisible && sample.welcomeOpacity > 0.0) {
            val wAlpha = sample.welcomeOpacity.toFloat()
            val wScale = sample.welcomeScale.toFloat()
            withTransform({
                translate(960f, 552.6f)
                scale(wScale, wScale, Offset.Zero)
                translate(-960f, -552.6f)
            }) {
                if (sample.welcomePanel > 0.0) {
                    drawRect(ink, Offset(725f, 344f), Size(470f, 392f), alpha = (sample.welcomePanel * wAlpha).toFloat())
                }
                val whiteCh = (if (dark) sample.welcomeInk else 1.0 - sample.welcomeInk).coerceIn(0.0, 1.0)
                val welcomeCol = Color(calibrated(whiteCh), calibrated(whiteCh), calibrated(whiteCh), 1f)
                val welcomeGlyphs = lettering["welcome"].orEmpty()
                drawBootArt(
                    "welcome",
                    (960.0 - bootArtWidth(welcomeGlyphs, 55.0, 0.0) / 2.0).toFloat(),
                    403f,
                    55.0,
                    -1,
                    0.0,
                    welcomeCol,
                    wAlpha,
                    lettering,
                    glyphPaths,
                )
                if (sample.companyVisible) {
                    val companyAlpha = (if (sample.companyMask) 0.65f else 1f) * wAlpha
                    val companyGlyphs = lettering["company"].orEmpty()
                    val companyX = (960.0 - bootArtWidth(companyGlyphs, 48.0, -0.5) / 2.0).toFloat()
                    drawBootArt("company", companyX, 475f, 48.0, -1, -0.5, ink, companyAlpha, lettering, glyphPaths)
                    val hiW = (410.0 * sample.highlight.coerceIn(0.0, 1.0)).toFloat()
                    if (hiW > 0f) {
                        clipRect(755f, 470f, 755f + hiW, 530f) {
                            drawRect(ink, Offset(755f, 470f), Size(410f, 60f), alpha = companyAlpha)
                            val hiCol = if (dark) Color(17, 24, 27) else Color(238, 237, 232)
                            drawBootArt(
                                "company",
                                companyX,
                                475f,
                                48.0,
                                -1,
                                -0.5,
                                hiCol,
                                (if (sample.companyMask) 0.06f else 1f) * companyAlpha,
                                lettering,
                                glyphPaths,
                            )
                        }
                    }
                }
                if (sample.databaseOpacity > 0.0) {
                    val dbGlyphs = lettering["database"].orEmpty()
                    drawBootArt(
                        "database",
                        (960.0 - bootArtWidth(dbGlyphs, 36.0, 0.0) / 2.0).toFloat(),
                        537f,
                        36.0,
                        -1,
                        0.0,
                        ink,
                        (sample.databaseOpacity * wAlpha).toFloat(),
                        lettering,
                        glyphPaths,
                    )
                }
                if (sample.welcomeLogo) {
                    withTransform({
                        translate(858.5f, 590f)
                        val ls = 203f / 310f
                        scale(ls, ls, Offset.Zero)
                    }) {
                        drawPath(FULL_LOGO_MARK_PATH, color = ink, alpha = wAlpha, style = Stroke(width = 26f))
                        drawPath(FULL_LOGO_MARKS_PLUS_MINUS, color = ink, alpha = wAlpha, style = Stroke(width = 15f))
                    }
                }
            }
        }
    }

    // 品牌三行
    drawBrandLines(sample.brand, portrait, ink, fonts, measurer, spPerStage)

    // 退场白闪（暗色为深底淡入）
    if (sample.white > 0.0) {
        val flashCol = if (dark) Color(0f, 0f, 0f, sample.white.toFloat().coerceIn(0f, 1f))
        else Color(1f, 1f, 1f, sample.white.toFloat().coerceIn(0f, 1f))
        drawRect(flashCol, Offset(-4096f, -4096f), Size(8192f, 8192f))
    }

    // 右下角 Powered by + Enter System
    drawBootFooter(sample.poweredLetters, bg, portrait, stageWidth, ink, fonts, measurer, spPerStage)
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

    val sceneScale = if (portrait) min(0.92f, stageWidth / 650f) else 1f
    withTransform({
        translate(offset + if (portrait) stageWidth / 2f else 960f, if (portrait) 515f else 540f)
        scale(sceneScale, sceneScale, Offset.Zero)
        translate(-960f, -540f)
    }) {
        drawBootScanCore(
            scan = sample.scan,
            orbit = sample.orbit,
            ringScale = sample.ringScale.toFloat(),
            ringAlpha = sample.ringOpacity.toFloat(),
            permissionAlpha = sample.permissionOpacity.toFloat(),
            ornament = sample.ornament,
            coreRadius = sample.coreRadius,
            scanFont = sample.scanFont,
            scanTracking = sample.scanTracking,
            safeRadius = if (portrait) stageWidth / 2f else 540f,
            sceneScale = sceneScale,
            ink = ink,
            paper = paper,
            amber = amber,
            permission = permission,
            permissionRun = permissionRun,
        )
    }

    drawBrandLines(sample.brand, portrait, ink, fonts, measurer, spPerStage)

    if (background <= 0f) return
    drawBootFooter(sample.poweredLetters, background, portrait, stageWidth, ink, fonts, measurer, spPerStage)
}

private fun DrawScope.drawBrandLines(
    brand: List<BootTimeline.BrandLine>,
    portrait: Boolean,
    ink: Color,
    fonts: RhineFonts,
    measurer: TextMeasurer,
    spPerStage: Float,
) {
    brand.forEachIndexed { index, line ->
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
}

private fun DrawScope.drawBootFooter(
    poweredLetters: Int,
    background: Float,
    portrait: Boolean,
    stageWidth: Float,
    ink: Color,
    fonts: RhineFonts,
    measurer: TextMeasurer,
    spPerStage: Float,
) {
    if (poweredLetters > 0) {
        val revealed = (poweredLetters.toFloat() / BootTimeline.POWERED_LETTERS).coerceIn(0f, 1f)
        if (portrait) {
            clipRect(30f, 952f, 30f + 224f * revealed, 982f) {
                bootText(measurer, "POWERED BY", 32f, 956f, 13.5f, fonts.regular, 0f, ink, background, spPerStage)
                bootText(measurer, "RHINE LAB", 132f, 956f, 13.5f, fonts.bold, 0f, ink, background, spPerStage)
                drawRect(ink, Offset(226f, 962f), Size(18f, 4.5f), alpha = background)
            }
        } else {
            clipRect(stageWidth - 354f, 945f, stageWidth - 354f + 295f * revealed, 980f) {
                bootText(measurer, "POWERED BY", stageWidth - 354f, 947f, 19f, fonts.regular, 0f, ink, background, spPerStage)
                bootText(measurer, "RHINE LAB", stageWidth - 218f, 947f, 19f, fonts.bold, 0f, ink, background, spPerStage)
                drawRect(ink, Offset(stageWidth - 84f, 955f), Size(25f, 6f), alpha = background)
            }
        }
    }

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

private fun DrawScope.drawBootArt(
    key: String,
    x: Float,
    y: Float,
    size: Double,
    count: Int,
    tracking: Double,
    color: Color,
    alpha: Float,
    lettering: Map<String, List<BootGlyph>>,
    glyphPaths: Map<String, List<Path>>,
) {
    if (alpha <= 0f || count == 0) return
    val allGlyphs = lettering[key] ?: return
    val allPaths = glyphPaths[key] ?: return
    val n = if (count < 0) allGlyphs.size else min(count, allGlyphs.size)
    if (n <= 0) return
    val trackingEm = if (size > 0.0) tracking * 1000.0 / size else 0.0
    val scale = (size / 1000.0).toFloat()
    val run = Path()
    var penX = 0.0
    for (i in 0 until n) {
        val p = allPaths[i]
        if (!p.isEmpty) run.addPath(p, Offset(penX.toFloat(), 0f))
        penX += allGlyphs[i].advance * 1000.0 + trackingEm
    }
    withTransform({
        translate(x, y)
        scale(scale, scale, Offset.Zero)
    }) {
        drawPath(run, color = color, alpha = alpha)
    }
}

private fun DrawScope.drawBootScanCore(
    scan: BootTimeline.ScanState,
    orbit: BootTimeline.OrbitState,
    ringScale: Float,
    ringAlpha: Float,
    permissionAlpha: Float,
    ornament: Boolean,
    coreRadius: Double,
    scanFont: Double,
    scanTracking: Double,
    safeRadius: Float,
    sceneScale: Float,
    ink: Color,
    paper: Color,
    amber: Color,
    permission: List<BootGlyph>,
    permissionRun: Path,
) {
    val paperFade = ((safeRadius / sceneScale - scan.whiteRadius) / 80.0).coerceIn(0.0, 1.0).toFloat()
    withTransform({
        translate(960f, 540f)
        scale(ringScale, ringScale, Offset.Zero)
        translate(-960f, -540f)
    }) {
        bootArc(scan.radius, scan.outerStart, scan.outerSweep, 960.0, 540.0, 2.4, ink, ringAlpha)
        bootArc(scan.whiteRadius, scan.whiteStart, scan.whiteSweep, 960.0, 540.0, 4.0, paper, ringAlpha * paperFade)
        bootArc(scan.innerRadius, scan.innerStart, scan.innerSweep, 960.0, 540.0, 2.0, ink, ringAlpha)
        bootArc(scan.innerRadius, scan.innerStart + PI, scan.innerSweep, 960.0, 540.0, 2.0, ink, ringAlpha)
        if (orbit.sideVisible) {
            for (side in orbit.sides) {
                bootArc(side.radius, side.start, side.sweep, side.x, side.y, 2.0, ink, ringAlpha)
            }
        }
        for (point in orbit.satellites) {
            bootDot(point.x, point.y, point.radius, ink, ringAlpha)
        }
        if (ornament) bootDot(959.5, 539.5, coreRadius, ink, ringAlpha)
        for (index in 0 until 2) {
            val angle = scan.orbit + index * PI
            bootDot(
                960.0 + cos(angle) * scan.orbitRadius,
                540.0 + sin(angle) * scan.orbitRadius,
                scan.dotRadius,
                amber,
                ringAlpha,
            )
        }
        val black = scan.outerStart + scan.outerSweep
        bootDot(
            960.0 + cos(black) * scan.radius,
            540.0 + sin(black) * scan.radius,
            scan.blackCap,
            ink,
            ringAlpha,
        )
        val white = scan.whiteStart
        bootDot(
            960.0 + cos(white) * scan.whiteRadius,
            540.0 + sin(white) * scan.whiteRadius,
            scan.whiteCap,
            paper,
            ringAlpha * paperFade,
        )
    }

    if (permissionAlpha > 0f && permission.isNotEmpty()) {
        val width = bootArtWidth(permission, scanFont, scanTracking)
        val scale = (scanFont / 1000.0).toFloat()
        withTransform({
            translate((960.0 - width / 2.0).toFloat(), (540.0 - scanFont / 2.0).toFloat())
            scale(scale, scale, Offset.Zero)
        }) {
            drawPath(permissionRun, color = ink, alpha = permissionAlpha)
        }
    }
}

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

private fun DrawScope.bootDot(x: Double, y: Double, radius: Double, color: Color, alpha: Float) {
    if (radius <= 0.0 || alpha <= 0f) return
    drawCircle(color = color, radius = radius.toFloat(), center = Offset(x.toFloat(), y.toFloat()), alpha = alpha)
}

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
    if (alpha <= 0f || value.isEmpty()) return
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

private fun calibrated(value: Double): Float {
    val linear = value.pow(1.8)
    val srgb = if (linear <= 0.0031308) 12.92 * linear else 1.055 * linear.pow(1.0 / 2.4) - 0.055
    return srgb.toFloat()
}

private fun bootInk(dark: Boolean): Color = if (dark) {
    Color(calibrated(0.92), calibrated(0.92), calibrated(0.92), 1f)
} else {
    Color(calibrated(0.08), calibrated(0.085), calibrated(0.075), 1f)
}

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
