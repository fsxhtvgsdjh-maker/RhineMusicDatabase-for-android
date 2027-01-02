package rhine.music.database.kotlin.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.delay
import rhine.music.database.kotlin.audio.RhineMediaService
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.scene3d.OverviewUiState
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * 横屏宽屏 HUD：参考原项目桌面 / iPad（iOS 横屏）布局的舞台坐标 1080 设计稿。
 * 左侧留 3D 场景与品牌/选曲控件，右侧是内容列；底部通栏播放条；发现 / 检索 / 设置以居中弹层呈现。
 */

/** 舞台内文本：坐标 / 字号均为 1080 设计单位，u = 屏幕高度 dp / 1080。 */
@Composable
fun WideText(
    text: String,
    x: Float,
    y: Float,
    size: Float,
    color: Color,
    fonts: RhineFonts,
    u: Float,
    family: FontFamily? = null,
    width: Float = 0f,
    maxLines: Int = 1,
    lineHeight: Float = 0f,
    tracking: Float = 0f,
    align: TextAlign = TextAlign.Start,
    onLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val density = LocalDensity.current
    var modifier = Modifier.offset((x * u).dp, (y * u).dp)
    if (width > 0f) modifier = modifier.width((width * u).dp)
    Text(
        text = text,
        color = color,
        fontFamily = family ?: fonts.regular,
        fontSize = with(density) { (size * u).dp.toSp() },
        lineHeight = if (lineHeight > 0f) with(density) { (lineHeight * u).dp.toSp() } else TextUnit.Unspecified,
        letterSpacing = if (tracking != 0f) with(density) { (tracking * u).dp.toSp() } else TextUnit.Unspecified,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = align,
        softWrap = maxLines > 1,
        onTextLayout = { onLayout?.invoke(it) },
        modifier = modifier,
    )
}

@Composable
fun WideRule(x: Float, y: Float, width: Float, color: Color, opacity: Float, u: Float) {
    Box(
        modifier = Modifier
            .offset((x * u).dp, (y * u).dp)
            .size((width * u).dp, (1f * u).dp)
            .background(color.copy(alpha = opacity)),
    )
}

/** 只有文字的热区（原项目 wide 布局里的 button / control：详情返回、导航、切换来源）。 */
@Composable
fun WideFlatButton(
    label: String,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    size: Float,
    colors: RhineColors,
    fonts: RhineFonts,
    u: Float,
    color: Color = colors.ink,
    family: FontFamily? = null,
    centered: Boolean = false,
    maxLines: Int = 1,
    lineHeight: Float = 0f,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .offset((x * u).dp, (y * u).dp)
            .size((w * u).dp, (h * u).dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            text = label,
            color = color,
            fontFamily = family ?: fonts.demibold,
            fontSize = with(density) { (size * u).dp.toSp() },
            lineHeight = if (lineHeight > 0f) with(density) { (lineHeight * u).dp.toSp() } else TextUnit.Unspecified,
            maxLines = maxLines,
            softWrap = maxLines > 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 带底 / 描边的按钮（弹层「返回」、详情主操作、底行操作）。 */
@Composable
fun WideActionButton(
    label: String,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    colors: RhineColors,
    fonts: RhineFonts,
    u: Float,
    primary: Boolean = false,
    size: Float = 14f,
    centered: Boolean = false,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    if (colors.isGlass) {
        // 透明主题：胶囊圆角玻璃按钮，主操作使用冰空蓝强调色。
        val shape = RoundedCornerShape((h * u / 2f).dp)
        val fg = if (primary) colors.paper else colors.ink
        Box(
            modifier = Modifier
                .offset((x * u).dp, (y * u).dp)
                .size((w * u).dp, (h * u).dp)
                .clip(shape)
                .background(if (primary) colors.amber else Color.White.copy(alpha = 0.08f))
                .then(
                    if (primary) Modifier
                    else Modifier.border((1f * u).dp, Color.White.copy(alpha = 0.22f), shape),
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
            contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
        ) {
            Text(
                text = label,
                color = fg,
                fontFamily = if (primary) fonts.demibold else fonts.regular,
                fontSize = with(density) { (size * u).dp.toSp() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (centered) Modifier else Modifier.offset(x = (14f * u).dp),
            )
        }
        return
    }
    val fg = if (primary) colors.paper else colors.ink
    val shape = RoundedCornerShape((10f * u).dp)
    Box(
        modifier = Modifier
            .offset((x * u).dp, (y * u).dp)
            .size((w * u).dp, (h * u).dp)
            .clip(shape)
            .background(if (primary) colors.ink else colors.surface, shape)
            .then(if (primary) Modifier else Modifier.border((0.8f * u).dp, colors.line, shape))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            text = label,
            color = fg,
            fontFamily = if (primary) fonts.demibold else fonts.regular,
            fontSize = with(density) { (size * u).dp.toSp() },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (centered) Modifier else Modifier.offset(x = (10f * u).dp),
        )
    }
}

private fun wideClock(ms: Long): String {
    val total = (if (ms < 0) 0L else ms) / 1000L
    return "%02d:%02d".format(total / 60L, total % 60L)
}

/** 横屏资料库（原项目 wide archive：左品牌 + 曲目序号与选曲控件，右内容列与来源切换）。 */
@Composable
fun WideArchiveHud(
    colors: RhineColors,
    fonts: RhineFonts,
    stage: WideStage,
    chromeOnly: Boolean = false,
    tabTitles: List<String>,
    activeTabIndex: Int,
    activeTabTitle: String,
    onSelectTabIndex: (Int) -> Unit,
    tracks: List<MusicTrack>,
    selectedIdx: Int,
    selectedTitle: String,
    selectedMeta: String,
    loadingLabel: String,
    footerSession: String,
    onPlayAll: () -> Unit,
    onOpenDetail: () -> Unit,
    onStepTrack: (Int) -> Unit,
    onOpenNavTab: (MainNavTab) -> Unit,
    onOpenOverview: () -> Unit = {},
) {
    val u = stage.unit
    val W = stage.width
    val x = (W - 789f).coerceAtLeast(W * 0.50f)
    val fadeStart = (x - 300f).coerceAtLeast(0f)
    val nav = (W * 0.23f).coerceIn(265f, (x - 365f).coerceAtLeast(265f))
    val overviewBtnW = 132f
    val overviewBtnX = W - 59f - overviewBtnW
    val col = x
    val colNextX = overviewBtnX - 20f - 64f
    val colTextX = col + 68f
    val colTextW = (colNextX - colTextX - 8f).coerceAtLeast(120f)
    val total = tracks.size
    val hasSelection = total > 0 && tracks.getOrNull(selectedIdx) != null
    val maskAlpha = if (colors.isGlass) 0.62f else 0.88f
    fun stepTab(dir: Int) {
        if (tabTitles.isEmpty()) return
        val next = (activeTabIndex + dir + tabTitles.size) % tabTitles.size
        onSelectTabIndex(next)
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // 右侧遮罩：右栏背后渐变压暗（原项目 archiveMask）
        Box(
            modifier = Modifier
                .offset((fadeStart * u).dp, 0.dp)
                .size((300f * u).dp, (984f * u).dp)
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        1f to colors.paper.copy(alpha = maskAlpha),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .offset((x * u).dp, 0.dp)
                .size(((W - x) * u).dp, (984f * u).dp)
                .background(colors.paper.copy(alpha = maskAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        )
        // 左上品牌：当前歌单 / 栏名 + 终端副标
        WideText(
            text = activeTabTitle.ifBlank { "RHINE LAB" },
            x = 59f,
            y = 115.425f,
            size = 44f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            family = fonts.bold,
            width = minOf(720f, W * 0.45f),
        )
        WideText("RHINE LAB / MUSIC DATABASE", 59f, 173f, 14f, colors.ink, fonts, u, family = fonts.demibold, tracking = 1f)
        if (!chromeOnly) {
        if (hasSelection) {
            WideFlatButton("播放全部 →", 59f, 211f, 310f, 54f, 20f, colors, fonts, u, onClick = onPlayAll)
        }
        // 左下：当前曲目序号 + 上下选曲与槽位刻度
        WideText("TRACK / SELECT", 60f, 865f, 11f, colors.ink, fonts, u, tracking = 0.6f)
        WideText(
            text = if (hasSelection) "%02d".format(selectedIdx + 1) else "00",
            x = 60f,
            y = 901.2f,
            size = 58f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            width = 80f,
        )
        WideText("/", 141f, 925f, 32f, colors.muted, fonts, u)
        WideText("%02d".format(total), 172f, 932f, 22f, colors.muted, fonts, u, width = 80f)
        WideFlatButton("↑", nav, 898f, 64f, 54f, 28f, colors, fonts, u, centered = true) { onStepTrack(-1) }
        for (index in 0..7) {
            val tx = nav + 76f + index * 26f
            val activeTick = hasSelection &&
                ((selectedIdx.toFloat() / (total - 1).coerceAtLeast(1).toFloat()) * 7f).let { Math.round(it) } == index
            Box(
                modifier = Modifier
                    .offset((tx * u).dp, ((if (activeTick) 909f else 920f) * u).dp)
                    .size((2f * u).dp, ((if (activeTick) 33f else 12f) * u).dp)
                    .background(colors.ink.copy(alpha = if (activeTick) 1f else 0.45f)),
            )
        }
        WideFlatButton("↓", nav + 276f, 898f, 64f, 54f, 28f, colors, fonts, u, centered = true) { onStepTrack(1) }
        // 底部来源（栏）切换（对齐右栏 x，保证从 4:3 到 21:9 均不重叠）
        WideFlatButton("←", col, 898f, 64f, 54f, 28f, colors, fonts, u, centered = true) { stepTab(-1) }
        WideText(
            text = "COLLECTION %02d / %02d".format(activeTabIndex + 1, tabTitles.size.coerceAtLeast(1)),
            x = colTextX,
            y = 904f,
            size = 10f,
            color = colors.muted,
            fonts = fonts,
            u = u,
            width = colTextW,
        )
        WideText(activeTabTitle, colTextX, 924f, 15f, colors.ink, fonts, u, width = colTextW)
        WideFlatButton("→", colNextX, 898f, 64f, 54f, 28f, colors, fonts, u, centered = true) { stepTab(1) }
        WideActionButton(
            label = "切换专辑",
            x = overviewBtnX,
            y = 900f,
            w = overviewBtnW,
            h = 52f,
            colors = colors,
            fonts = fonts,
            u = u,
            size = 15f,
            centered = true,
            onClick = onOpenOverview,
        )
        WideText(
            text = "拖动 3D 浏览 / 点按看详情 · 长按切换专辑",
            x = nav,
            y = 852f,
            size = 12f,
            color = colors.muted,
            fonts = fonts,
            u = u,
            width = (x - nav - 24f).coerceAtLeast(240f),
        )
        }
        // 底栏页脚
        Box(
            modifier = Modifier
                .offset((59f * u).dp, (966f * u).dp)
                .size((5f * u).dp)
                .background(colors.amber),
        )
        WideText(footerSession, 75f, 962f, 10f, colors.muted, fonts, u, width = 400f, tracking = 0.9f)
        WideText(
            text = "POWERED BY RHINE LAB",
            x = W - 320f,
            y = 962f,
            size = 10f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            family = fonts.demibold,
            width = 261f,
            align = TextAlign.End,
        )
        // 右上导航
        WideFlatButton("我的", x, 118f, 92f, 54f, 18f, colors, fonts, u) { onOpenNavTab(MainNavTab.MINE) }
        WideFlatButton("发现音乐 ↗", x + 106f, 118f, 166f, 54f, 18f, colors, fonts, u) { onOpenNavTab(MainNavTab.DISCOVER) }
        WideFlatButton("音乐检索 /", x + 286f, 118f, 158f, 54f, 18f, colors, fonts, u) { onOpenNavTab(MainNavTab.SEARCH) }
        WideFlatButton("设置", x + 458f, 118f, 96f, 54f, 18f, colors, fonts, u) { onOpenNavTab(MainNavTab.SETTINGS) }
        // 右栏内容：当前曲目标题 / 信息 / 详情入口（歌词页只保留品牌 / 导航 / 页脚）
        if (!chromeOnly) {
        WideText("MUSIC DATABASE / $activeTabTitle", x, 471f, 12f, colors.muted, fonts, u, width = W - x - 59f, tracking = 0.6f)
        if (hasSelection) {
            WideFlatButton(
                label = selectedTitle.ifBlank { "—" },
                x = x,
                y = 504f,
                w = W - x - 59f,
                h = 86f,
                size = 28f,
                colors = colors,
                fonts = fonts,
                u = u,
                family = fonts.bold,
                maxLines = 2,
                lineHeight = 36f,
                onClick = onOpenDetail,
            )
            WideRule(x, 601f, W - x - 59f, colors.ink, 0.65f, u)
            Box(
                modifier = Modifier
                    .offset(((x - 12f) * u).dp, (598f * u).dp)
                    .size((6f * u).dp)
                    .background(colors.amber),
            )
            WideText(selectedMeta.ifBlank { "—" }, x, 624f, 16f, colors.ink, fonts, u, width = W - x - 210f)
            WideText(
                text = "%02d / %02d".format(selectedIdx + 1, total),
                x = W - 170f,
                y = 627f,
                size = 11f,
                color = colors.muted,
                fonts = fonts,
                u = u,
                width = 110f,
                align = TextAlign.End,
            )
            WideFlatButton("查看歌曲详情 →", x, 703f, 300f, 40f, 20f, colors, fonts, u, onClick = onOpenDetail)
            WideText("点击打开 · 双击歌名也可打开", x, 771f, 14f, colors.muted, fonts, u)
        } else {
            WideText(
                text = loadingLabel.ifBlank { "暂无曲目" },
                x = x,
                y = 509f,
                size = 28f,
                color = colors.ink,
                fonts = fonts,
                u = u,
                family = fonts.bold,
                width = W - x - 59f,
            )
            WideRule(x, 601f, W - x - 59f, colors.ink, 0.65f, u)
        }
        }
    }
}

/** 「歌单 / 专辑」筛选角标（原项目 cornerChoice）：右上角勾选三角。 */
/** 上游 ArchiveHudLabel / archiveIndexColor 精确配色。 */
private fun overviewInk(colors: RhineColors): Color = when {
    colors.isGlass -> colors.ink
    colors.isDark -> Color(0xFFF2F2E8)
    else -> Color(0xFF202B29)
}

private fun overviewAccent(colors: RhineColors): Color = when {
    colors.isGlass -> colors.amber
    colors.isDark -> Color(0xFFFFCF6B)
    else -> Color(0xFF805600)
}

/** 无框漂浮文字的柔和可读性阴影（不产生方框边界）。 */
private fun overviewTextShadow(colors: RhineColors, alpha: Float, blur: Float = 8f): Shadow = Shadow(
    color = if (colors.isGlass) {
        Color(0xFF060A12).copy(alpha = (0.96f * alpha).coerceIn(0f, 1f))
    } else if (colors.isDark) {
        Color(0xFF070B12).copy(alpha = (0.88f * alpha).coerceIn(0f, 1f))
    } else {
        Color(0xFFF2F0EA).copy(alpha = (0.90f * alpha).coerceIn(0f, 1f))
    },
    offset = Offset.Zero,
    blurRadius = if (colors.isGlass) blur + 3f else blur,
)

/** 上游 `NativeHud::cornerChoice`：直角细线框 + 右上角实心直角三角勾选（莱茵与透明主题保持同一几何语汇）。 */
@Composable
private fun WideOverviewChoice(
    label: String,
    x: Float,
    y: Float,
    checked: Boolean,
    colors: RhineColors,
    fonts: RhineFonts,
    u: Float,
    w: Float = 108f,
    h: Float = 44f,
    fontSize: Float = 17f,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val ink = overviewInk(colors)
    val accent = overviewAccent(colors)
    val lineCol = if (checked) (if (colors.isGlass) accent.copy(alpha = 0.85f) else ink) else ink.copy(alpha = 0.65f)
    val bgAlpha = if (checked) (if (colors.isGlass) 0.42f else 0.56f) else (if (colors.isGlass) 0.24f else 0.30f)
    val chipShape = RoundedCornerShape((8f * u).dp)
    Box(
        modifier = Modifier
            .offset((x * u).dp, (y * u).dp)
            .size((w * u).dp, (h * u).dp)
            .clip(chipShape)
            .background(colors.paper.copy(alpha = bgAlpha), chipShape)
            .border((1.4f * u).dp, lineCol, chipShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = ink,
            fontFamily = fonts.demibold,
            fontSize = with(density) { (fontSize * u).dp.toSp() },
            maxLines = 1,
        )
        if (checked) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val corner = size.width * (30f / 108f)
                val vertical = size.height * (30f / 44f)
                val triangle = Path().apply {
                    moveTo(size.width - corner, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, vertical)
                    close()
                }
                drawPath(triangle, color = if (colors.isGlass) accent else ink)
                val check = Path().apply {
                    moveTo(size.width - corner * 0.57f, vertical * 0.27f)
                    lineTo(size.width - corner * 0.40f, vertical * 0.45f)
                    lineTo(size.width - corner * 0.18f, vertical * 0.14f)
                }
                drawPath(
                    check,
                    color = colors.paper,
                    style = Stroke(width = size.width * 0.024f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

/**
 * 竖屏俯瞰标签防碰撞排布：
 * 保持选中项尽量贴近 3D 投影 Y，其余项分别向上、向下推开保证最小间距，并在越界时压缩回安全区间。
 */
internal fun resolvePortraitOverviewLabelPositions(
    rawYCenters: List<Float>,
    selectedIndex: Int,
    minY: Float,
    maxY: Float,
    selectedHalfHeight: Float,
    otherHalfHeight: Float,
    minGap: Float,
): List<Float> {
    if (rawYCenters.isEmpty()) return emptyList()
    val n = rawYCenters.size
    val halves = FloatArray(n) { i -> if (i == selectedIndex) selectedHalfHeight else otherHalfHeight }
    val pos = FloatArray(n) { i -> rawYCenters[i] }
    if (selectedIndex in 0 until n) {
        val lo = minY + halves[selectedIndex]
        val hi = (maxY - halves[selectedIndex]).coerceAtLeast(lo)
        pos[selectedIndex] = pos[selectedIndex].coerceIn(lo, hi)
        // 选中项向上推开
        for (i in selectedIndex - 1 downTo 0) {
            val maxAllowed = pos[i + 1] - halves[i + 1] - minGap - halves[i]
            if (pos[i] > maxAllowed) pos[i] = maxAllowed
        }
        // 选中项向下推开
        for (i in selectedIndex + 1 until n) {
            val minAllowed = pos[i - 1] + halves[i - 1] + minGap + halves[i]
            if (pos[i] < minAllowed) pos[i] = minAllowed
        }
    } else {
        for (i in 1 until n) {
            val minAllowed = pos[i - 1] + halves[i - 1] + minGap + halves[i]
            if (pos[i] < minAllowed) pos[i] = minAllowed
        }
    }
    // 顶部越界修正：从上往下压回
    val topBound = minY + halves[0]
    if (pos[0] < topBound) {
        pos[0] = topBound
        for (i in 1 until n) {
            val minAllowed = pos[i - 1] + halves[i - 1] + minGap + halves[i]
            if (pos[i] < minAllowed) pos[i] = minAllowed
        }
    }
    // 底部越界修正：从下往上压回
    val bottomBound = maxY - halves[n - 1]
    if (pos[n - 1] > bottomBound) {
        pos[n - 1] = bottomBound
        for (i in n - 2 downTo 0) {
            val maxAllowed = pos[i + 1] - halves[i + 1] - minGap - halves[i]
            if (pos[i] > maxAllowed) pos[i] = maxAllowed
        }
    }
    return pos.toList()
}

/**
 * 竖屏「选择专辑」俯瞰 HUD（严格对齐上游 `upstream-v2.0.0` 全息索引标尺 + 无框漂浮建筑排版）：
 * - 顶栏：`选择专辑` → `RHINE LAB / MUSIC DATABASE` → `← 返回`，右上直角 `歌单 / 专辑` 勾选角标；
 * - 中区：贯穿左轨 + 菱形准星 + 四角定位框 + 引导条，无框漂浮歌单文字（经防碰撞解算零重叠）；
 * - 底部：开放式极简 `↑ / ↓ / 03 / 04` 与右下无框高亮 `确认 →`。
 */
@Composable
private fun PortraitOverviewHud(
    colors: RhineColors,
    fonts: RhineFonts,
    controller: OpticalSceneController,
    onCancel: () -> Unit,
    onConfirm: (String, Int) -> Unit,
) {
    var ui by remember { mutableStateOf<OverviewUiState?>(null) }
    LaunchedEffect(controller) {
        while (true) {
            val next = controller.overviewUiState()
            if (next != ui) ui = next
            if (next == null || controller.needsFrame()) {
                withFrameNanos { }
            } else {
                delay(80L)
            }
        }
    }
    val state = ui ?: return
    val activePos = state.columns.indexOfFirst { it.selected }.let { if (it >= 0) it + 1 else 0 }
    fun confirmSelection() {
        val result = controller.confirmOverview()
        if (result != null) onConfirm(result.columnKey, result.trackIndex) else onCancel()
    }
    val ink = overviewInk(colors)
    val accent = overviewAccent(colors)
    val glass = colors.isGlass

    // 贴合各列 CD 顶面的 3D 歌单文字与全息索引标尺由 GLES3 场景直接绘制（Archive_HUD / Archive_Index）；
    // 2D 层仅保留上游 NativeHud::archiveOverviewHeader 的极简页眉、筛选角标与底部操作，不遮挡 3D 视野与触控。
    Box(modifier = Modifier.fillMaxSize()) {
        // 顶部 / 底部极轻渐隐，确保页眉与底部无框文字清晰可读。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .background(
                    Brush.verticalGradient(
                        0f to colors.paper.copy(alpha = if (glass) 0.80f else 0.72f),
                        0.66f to colors.paper.copy(alpha = if (glass) 0.36f else 0.26f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(118.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.56f to colors.paper.copy(alpha = if (glass) 0.48f else 0.36f),
                        1f to colors.paper.copy(alpha = if (glass) 0.84f else 0.72f),
                    ),
                ),
        )

        // 筛选为空提示（上游极简无框风）
        if (state.selectedKey == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = 24.dp),
            ) {
                Text(
                    text = "没有符合条件的收藏",
                    style = TextStyle(
                        color = ink,
                        fontFamily = fonts.demibold,
                        fontSize = 18.sp,
                        shadow = overviewTextShadow(colors, 1f),
                    ),
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { controller.setOverviewFilter(true, true) },
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Column {
                        Text(
                            text = "重置筛选 →",
                            style = TextStyle(
                                color = accent,
                                fontFamily = fonts.demibold,
                                fontSize = 15.sp,
                                shadow = overviewTextShadow(colors, 1f),
                            ),
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(Modifier.width(72.dp).height(1.2.dp).background(accent))
                    }
                }
            }
        }

        // 顶部安全栏：严格对齐上游 NativeHud::archiveOverviewHeader（选择专辑 → RHINE LAB → ← 返回；右上直角勾选角标）。
        val hdrShadow = overviewTextShadow(colors, 1f, 6f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .rhineStatusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "选择专辑",
                    style = TextStyle(
                        color = ink,
                        fontFamily = fonts.bold,
                        fontSize = 25.sp,
                        shadow = hdrShadow,
                    ),
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PortraitOverviewFilterChip("歌单", state.playlists, colors, fonts) {
                        if (!(state.playlists && !state.albums)) {
                            controller.setOverviewFilter(!state.playlists, state.albums)
                        }
                    }
                    PortraitOverviewFilterChip("专辑", state.albums, colors, fonts) {
                        if (!(state.albums && !state.playlists)) {
                            controller.setOverviewFilter(state.playlists, !state.albums)
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "RHINE LAB / MUSIC DATABASE",
                style = TextStyle(
                    color = ink.copy(alpha = 0.84f),
                    fontFamily = fonts.demibold,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.8.sp,
                    shadow = hdrShadow,
                ),
                maxLines = 1,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onCancel,
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = "← 返回",
                    style = TextStyle(
                        color = ink,
                        fontFamily = fonts.demibold,
                        fontSize = 15.sp,
                        shadow = hdrShadow,
                    ),
                )
            }
        }

        // 底部开放式极简操作行（对齐上游 NativeHud.cpp:1838 无框建筑风，不再堆厚重底栏坞）。
        if (state.columns.isNotEmpty() || state.selectedKey != null) {
            val ftrShadow = overviewTextShadow(colors, 1f, 6f)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.columns.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(40.dp, 44.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { controller.stepOverview(-1) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("↑", style = TextStyle(color = ink, fontFamily = fonts.demibold, fontSize = 19.sp, shadow = ftrShadow))
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(14.dp)
                            .background(ink.copy(alpha = 0.28f)),
                    )
                    Box(
                        modifier = Modifier
                            .size(40.dp, 44.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { controller.stepOverview(1) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("↓", style = TextStyle(color = ink, fontFamily = fonts.demibold, fontSize = 19.sp, shadow = ftrShadow))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "%02d / %02d".format(activePos, state.columns.size),
                        style = TextStyle(
                            color = ink.copy(alpha = 0.84f),
                            fontFamily = fonts.demibold,
                            fontSize = 12.5.sp,
                            letterSpacing = 0.8.sp,
                            shadow = ftrShadow,
                        ),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (state.selectedKey != null) {
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { confirmSelection() },
                            )
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "确认 →",
                                style = TextStyle(
                                    color = accent,
                                    fontFamily = fonts.bold,
                                    fontSize = 16.5.sp,
                                    letterSpacing = 0.6.sp,
                                    shadow = ftrShadow,
                                ),
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(1.6.dp)
                                    .background(accent),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 竖屏上游 `cornerChoice` 勾选角标：直角细线框 + 右上角实心三角与勾号。 */
@Composable
private fun PortraitOverviewFilterChip(
    label: String,
    checked: Boolean,
    colors: RhineColors,
    fonts: RhineFonts,
    onClick: () -> Unit,
) {
    val ink = overviewInk(colors)
    val accent = overviewAccent(colors)
    val glass = colors.isGlass
    val lineCol = if (checked) (if (glass) accent.copy(alpha = 0.85f) else ink) else ink.copy(alpha = 0.62f)
    val bgAlpha = if (checked) (if (glass) 0.44f else 0.56f) else (if (glass) 0.24f else 0.30f)
    val chipShape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .width(66.dp)
            .height(34.dp)
            .clip(chipShape)
            .background(colors.paper.copy(alpha = bgAlpha), chipShape)
            .border(1.2.dp, lineCol, chipShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = ink,
            fontFamily = fonts.demibold,
            fontSize = 12.5.sp,
            maxLines = 1,
        )
        if (checked) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = size.height * 0.56f
                val tri = Path().apply {
                    moveTo(size.width - c, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, c)
                    close()
                }
                drawPath(tri, color = if (glass) accent else ink)
                val check = Path().apply {
                    moveTo(size.width - c * 0.56f, c * 0.28f)
                    lineTo(size.width - c * 0.38f, c * 0.46f)
                    lineTo(size.width - c * 0.14f, c * 0.14f)
                }
                drawPath(
                    check,
                    color = colors.paper,
                    style = Stroke(width = size.height * 0.055f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

/** 横屏/竖屏统一「选择专辑」俯瞰 HUD 入口。 */
@Composable
fun WideOverviewHud(
    colors: RhineColors,
    fonts: RhineFonts,
    stage: WideStage,
    controller: OpticalSceneController,
    onCancel: () -> Unit,
    onConfirm: (String, Int) -> Unit,
    /** 竖屏：委托给响应式零拥挤 [PortraitOverviewHud]。 */
    portrait: Boolean = false,
    /** 保留参数兼容旧调用签名；竖屏俯瞰已改用单一安全区底栏。 */
    @Suppress("UNUSED_PARAMETER") bottomSafeUnits: Float = 0f,
) {
    if (portrait) {
        PortraitOverviewHud(
            colors = colors,
            fonts = fonts,
            controller = controller,
            onCancel = onCancel,
            onConfirm = onConfirm,
        )
        return
    }
    val u = stage.unit
    val W = stage.width
    var ui by remember { mutableStateOf<OverviewUiState?>(null) }
    LaunchedEffect(controller) {
        while (true) {
            val next = controller.overviewUiState()
            if (next != ui) ui = next
            if (next == null || controller.needsFrame()) {
                withFrameNanos { }
            } else {
                delay(80L)
            }
        }
    }
    val state = ui ?: return
    val margin = if (portrait) 28f else 59f
    val right = W - margin
    val top = if (portrait) 108f else 115.425f
    val chipW = if (portrait) 86f else 108f
    val chipH = if (portrait) 38f else 44f
    val chipGap = if (portrait) 10f else 12f
    val chipFontSize = if (portrait) 14f else 17f
    val titleSize = 44f
    val subtitleSize = 14f
    val backSize = 20f
    val confirmSize = 20f
    val titleMaxW = (right - chipW * 2f - chipGap - margin - 12f).coerceAtLeast(120f)
    val actionH = 54f
    val actionY = 873f
    val stepW = 54f
    val confirmW = 148f
    val activePos = state.columns.indexOfFirst { it.selected }.let { if (it >= 0) it + 1 else 0 }
    fun confirmSelection() {
        val result = controller.confirmOverview()
        if (result != null) onConfirm(result.columnKey, result.trackIndex) else onCancel()
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // 顶部 / 底部轻遮罩，保证标题与控制按钮在 3D 架位之上清晰可读；
        // 歌单名与全息标尺直接由 3D 场景贴合各列 CD 绘制（Archive_HUD / Archive_Index）。
        Box(
            modifier = Modifier
                .offset(0.dp, 0.dp)
                .size((W * u).dp, (230f * u).dp)
                .background(
                    Brush.verticalGradient(
                        0f to colors.paper.copy(alpha = if (colors.isGlass) 0.62f else 0.78f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .offset(0.dp, ((actionY - 40f) * u).dp)
                .size((W * u).dp, (150f * u).dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to colors.paper.copy(alpha = if (colors.isGlass) 0.68f else 0.82f),
                    ),
                ),
        )
        val ink = overviewInk(colors)
        val accentBase = overviewAccent(colors)
        // 左上标题与返回
        WideText("选择专辑", margin, top - (if (portrait) 4f else 10f), titleSize, colors.ink, fonts, u, family = fonts.bold, width = titleMaxW)
        WideText("RHINE LAB / MUSIC DATABASE", margin, top + (if (portrait) 44f else 57.5f), subtitleSize, colors.ink, fonts, u, family = fonts.demibold, tracking = 1f, width = titleMaxW)
        WideFlatButton("← 返回", margin, top + (if (portrait) 74f else 95.5f), 180f, 52f, backSize, colors, fonts, u, onClick = onCancel)
        // 右上筛选角标：歌单 / 专辑（至少保留一个）
        WideOverviewChoice(
            label = "歌单",
            x = right - chipW * 2f - chipGap,
            y = top,
            checked = state.playlists,
            colors = colors,
            fonts = fonts,
            u = u,
            w = chipW,
            h = chipH,
            fontSize = chipFontSize,
            onClick = {
                if (!(state.playlists && !state.albums)) {
                    controller.setOverviewFilter(!state.playlists, state.albums)
                }
            },
        )
        WideOverviewChoice(
            label = "专辑",
            x = right - chipW,
            y = top,
            checked = state.albums,
            colors = colors,
            fonts = fonts,
            u = u,
            w = chipW,
            h = chipH,
            fontSize = chipFontSize,
            onClick = {
                if (!(state.albums && !state.playlists)) {
                    controller.setOverviewFilter(state.playlists, !state.albums)
                }
            },
        )
        // 底部开放式极简操作（对齐上游 NativeHud.cpp:1838 无框扁平控制）
        if (state.columns.isNotEmpty()) {
            WideFlatButton("↑", margin, actionY, stepW, actionH, 24f, colors, fonts, u, color = ink, centered = true) {
                controller.stepOverview(-1)
            }
            Box(
                modifier = Modifier
                    .offset(((margin + stepW + 3f) * u).dp, ((actionY + 18f) * u).dp)
                    .size((1f * u).dp, (18f * u).dp)
                    .background(ink.copy(alpha = 0.30f)),
            )
            WideFlatButton("↓", margin + stepW + 8f, actionY, stepW, actionH, 24f, colors, fonts, u, color = ink, centered = true) {
                controller.stepOverview(1)
            }
            WideText(
                text = "%02d / %02d".format(activePos, state.columns.size),
                x = margin + stepW * 2f + 22f,
                y = actionY + 17f,
                size = 16f,
                color = ink.copy(alpha = 0.85f),
                fonts = fonts,
                u = u,
                family = fonts.demibold,
                width = 110f,
            )
        }
        if (state.selectedKey != null) {
            WideFlatButton(
                label = "确认 →",
                x = right - confirmW,
                y = actionY,
                w = confirmW,
                h = actionH,
                size = confirmSize,
                colors = colors,
                fonts = fonts,
                u = u,
                color = accentBase,
                family = fonts.bold,
                centered = true,
                onClick = { confirmSelection() },
            )
            Box(
                modifier = Modifier
                    .offset(((right - confirmW + 18f) * u).dp, ((actionY + actionH - 6f) * u).dp)
                    .size(((confirmW - 36f) * u).dp, (2f * u).dp)
                    .background(accentBase),
            )
        } else {
            WideText("没有符合条件的收藏", margin, 320f, 22f, ink, fonts, u, family = fonts.demibold, width = W - margin * 2f)
            WideFlatButton(
                label = "重置筛选 →",
                x = margin,
                y = 368f,
                w = 156f,
                h = 46f,
                size = 18f,
                colors = colors,
                fonts = fonts,
                u = u,
                color = accentBase,
                family = fonts.demibold,
                onClick = { controller.setOverviewFilter(true, true) },
            )
        }
    }
}

/** 横屏详情页（原项目 wide detail + SongDetailCard 版面）：右侧面板 260..956，左 3D 区放返回与档案提示。 */
@Composable
fun WideDetailSheet(
    stage: WideStage,
    colors: RhineColors,
    fonts: RhineFonts,
    track: MusicTrack?,
    selectedIdx: Int,
    totalCount: Int,
    albumName: String,
    qualityTag: String,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    durationMs: Long,
    playbackMode: PlaybackMode,
    queueCount: Int,
    isLiked: Boolean,
    canLikeTrack: Boolean,
    supportsComments: Boolean,
    hasArtist: Boolean,
    canCache: Boolean,
    isCached: Boolean,
    cacheBusy: Boolean,
    detailBody: String,
    volume: Float = 1f,
    volumeLocked: Boolean = false,
    onVolumeChange: (Float) -> Unit = {},
    canPlaylistAction: Boolean,
    inCurrentPlaylist: Boolean,
    canRemoveFromPlaylist: Boolean,
    wideTracks: List<MusicTrack>,
    footerSession: String = "RHINE LAB",
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCycleMode: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: () -> Unit,
    onEnqueue: () -> Unit,
    onPlayNext: () -> Unit,
    onOpenArtist: () -> Unit,
    onOpenComments: () -> Unit,
    onToggleCache: () -> Unit,
    onWideTrackClick: ((Int) -> Unit)?,
    onSongPanelTop: (Float) -> Unit,
) {
    val u = stage.unit
    val W = stage.width
    val density = LocalDensity.current
    val x = W * 0.56f
    val usable = W - x - 59f
    val gap = 12f
    val buttonWidth = (usable - gap * 2f) / 3f
    val dark = colors.isDark
    val muted = colors.ink.copy(alpha = 0.62f)
    val resolvedAlbum = albumName.ifBlank { track?.album.orEmpty() }
    val resolvedArtist = track?.artist.orEmpty()
    val titleText = track?.title ?: "等待音轨"
    var titleLines by remember(track?.cacheKey) { mutableIntStateOf(1) }
    var tab by remember(track?.cacheKey) { mutableStateOf("overview") }
    LaunchedEffect(Unit) {
        // 横屏底部由通栏播放条接管：关掉 HDR 底部亚克力带。
        onSongPanelTop(1.2f)
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // 右侧面板（半透明纸面，挡住背后的 3D 场景并消费触摸；透明主题改为圆角液态玻璃面板）
        val hasLiveWideGlass = colors.isGlass && LocalGlassPanelHost.current != null
        val panelModifier = Modifier
            .offset(((x - 24f) * u).dp, (260f * u).dp)
            .size(((W - (x - 24f) - 35f) * u).dp, (696f * u).dp)
            .then(
                if (colors.isGlass) {
                    Modifier
                        .liquidGlassBackdrop("glass_wide_panel", (22f * u).dp, enabled = hasLiveWideGlass)
                        .liquidGlass(
                            RoundedCornerShape((22f * u).dp),
                            base = colors.paper,
                            opacity = 0.72f,
                            borderWidth = (1.2f * u).dp,
                            liveBackdrop = hasLiveWideGlass,
                        )
                } else {
                    Modifier.background(colors.paper.copy(alpha = 0.95f))
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
        Box(modifier = panelModifier)
        // 卡片抬头：顶线、01 序号、档案标签、ID（Glass 下用冰蓝细柔光顶线替代生硬黑横条）
        Box(
            modifier = Modifier
                .offset(((x - 24f) * u).dp, (260f * u).dp)
                .size(((usable + 48f) * u).dp, ((if (colors.isGlass) 1.5f else 3f) * u).dp)
                .background(if (colors.isGlass) colors.amber.copy(alpha = 0.55f) else colors.ink),
        )
        Box(
            modifier = Modifier
                .offset((x * u).dp, (280f * u).dp)
                .size((24f * u).dp, (18f * u).dp)
                .background(colors.ink),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "01",
                color = colors.paper,
                fontFamily = fonts.regular,
                fontSize = with(density) { (10f * u).dp.toSp() },
            )
        }
        WideText("TRACK RECORD / 歌曲档案", x + 36f, 282f, 11f, muted, fonts, u)
        WideText(
            text = "ID · " + (track?.id ?: "—"),
            x = x + usable * 0.65f,
            y = 282f,
            size = 10f,
            color = muted,
            fonts = fonts,
            u = u,
            width = usable * 0.35f,
            align = TextAlign.End,
        )
        WideRule(x, 314f, usable, colors.ink, 0.18f, u)
        WideText(
            text = resolvedAlbum.ifBlank { "AUDIO ARCHIVE / 音频档案" },
            x = x,
            y = 332f,
            size = 15f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            width = usable,
        )
        WideText(
            text = titleText,
            x = x,
            y = 366f,
            size = 32f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            family = fonts.bold,
            width = usable,
            maxLines = 2,
            lineHeight = 40f,
            onLayout = { result -> titleLines = result.lineCount.coerceIn(1, 2) },
        )
        val artistY = if (titleLines > 1) 450f else 416f
        WideText(
            text = if (resolvedArtist.isBlank()) "未知歌手" else resolvedArtist,
            x = x,
            y = artistY,
            size = 18f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            width = usable,
        )
        // 主操作行（播放 / 喜欢 / 加入歌单）
        val playLabel = when {
            isCurrent && isLoading -> "⋯ 正在载入"
            isCurrent && isPlaying -> "❚❚ 暂停播放"
            isCurrent -> "▶ 继续播放"
            else -> "▶ 播放歌曲"
        }
        WideActionButton(
            label = playLabel,
            x = x,
            y = 476f,
            w = buttonWidth,
            h = 44f,
            colors = colors,
            fonts = fonts,
            u = u,
            primary = true,
            onClick = onTogglePlay,
        )
        WideActionButton(
            label = if (isLiked) "♥ 已喜欢" else "♡ 喜欢",
            x = x + (buttonWidth + gap),
            y = 476f,
            w = buttonWidth,
            h = 44f,
            colors = colors,
            fonts = fonts,
            u = u,
            onClick = { if (canLikeTrack) onToggleLike() },
        )
        if (canPlaylistAction) {
            WideActionButton(
                label = if (inCurrentPlaylist) "＋ 加入其他歌单" else "＋ 加入歌单",
                x = x + (buttonWidth + gap) * 2f,
                y = 476f,
                w = buttonWidth,
                h = 44f,
                colors = colors,
                fonts = fonts,
                u = u,
                onClick = onAddToPlaylist,
            )
        }
        // 次操作行（队列 / 下一首 / 歌手）
        WideActionButton(
            label = "＋ 加入队列",
            x = x,
            y = 532f,
            w = buttonWidth,
            h = 44f,
            colors = colors,
            fonts = fonts,
            u = u,
            onClick = onEnqueue,
        )
        WideActionButton(
            label = "▷ 下一首播放",
            x = x + (buttonWidth + gap),
            y = 532f,
            w = buttonWidth,
            h = 44f,
            colors = colors,
            fonts = fonts,
            u = u,
            onClick = onPlayNext,
        )
        if (hasArtist) {
            WideActionButton(
                label = "↗ 歌手作品",
                x = x + (buttonWidth + gap) * 2f,
                y = 532f,
                w = buttonWidth,
                h = 44f,
                colors = colors,
                fonts = fonts,
                u = u,
                onClick = onOpenArtist,
            )
        }
        WideRule(x, 586f, usable, colors.ink, 0.18f, u)
        // 2×2 信息栅格
        val fieldCol = (usable - 12f) / 2f
        val qualityLabel = if (qualityTag.isBlank() || !isCurrent) "—" else rhineQualityTitle(qualityTag)
        val fields = listOf(
            "ALBUM / 所属专辑" to resolvedAlbum.ifBlank { "—" },
            "QUALITY / 音质" to qualityLabel,
            "DURATION / 时长" to wideClock(durationMs),
            "PLAYBACK / 播放方式" to "面板内播放",
        )
        for ((index, field) in fields.withIndex()) {
            val fx = x + (index % 2) * (fieldCol + 12f)
            val fy = 609f + (index / 2) * 57f
            WideText(field.first, fx, fy, 10f, muted, fonts, u, width = fieldCol - 12f)
            WideText(field.second, fx, fy + 22f, 15f, colors.ink, fonts, u, width = fieldCol - 12f)
        }
        // 信息标签页
        val tabKeys = buildList {
            add("overview" to "歌曲百科")
            add("album" to "专辑信息")
            add("history" to if (wideTracks.isNotEmpty()) "同专辑曲目 · ${wideTracks.size} 首" else "同专辑曲目")
            if (supportsComments) add("comments" to "评论")
        }
        val tabsY = 720f
        WideRule(x, tabsY + 42f, usable, colors.ink, 0.18f, u)
        val tabWidth = usable / tabKeys.size
        for ((index, entry) in tabKeys.withIndex()) {
            val tx = x + index * tabWidth
            val tw = tabWidth - 12f
            val active = tab == entry.first
            Box(
                modifier = Modifier
                    .offset((tx * u).dp, (tabsY * u).dp)
                    .size((tw * u).dp, (40f * u).dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { tab = entry.first },
                    ),
            ) {
                WideText(
                    text = entry.second,
                    x = 0f,
                    y = 10f,
                    size = 14f,
                    color = colors.ink,
                    fonts = fonts,
                    u = u,
                    family = if (active) fonts.demibold else fonts.regular,
                    width = tw,
                )
            }
            if (active) {
                Box(
                    modifier = Modifier
                        .offset((tx * u).dp, ((tabsY + 41f) * u).dp)
                        .size((48f * u).dp, (3f * u).dp)
                        .background(colors.amber),
                )
            }
        }
        // 标签页内容区（772..894，支持滚动与高亮当前曲目）
        when (tab) {
            "overview" -> Box(
                modifier = Modifier
                    .offset((x * u).dp, (774f * u).dp)
                    .size((usable * u).dp, (86f * u).dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = detailBody.ifBlank { "暂无歌曲百科" },
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = with(density) { (15.5f * u).dp.toSp() },
                    lineHeight = with(density) { (28f * u).dp.toSp() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            "album" -> {
                WideText("专辑：${resolvedAlbum.ifBlank { "—" }}", x, 786f, 16f, colors.ink, fonts, u, width = usable)
                WideText("歌手：${resolvedArtist.ifBlank { "—" }}", x, 817f, 16f, colors.ink, fonts, u, width = usable)
                WideText("时长：${wideClock(durationMs)}", x, 848f, 16f, colors.ink, fonts, u, width = usable)
            }
            "history" -> {
                if (wideTracks.isEmpty()) {
                    WideText("暂无曲目信息", x, 786f, 16f, colors.muted, fonts, u, width = usable)
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .offset((x * u).dp, (772f * u).dp)
                            .size((usable * u).dp, (88f * u).dp),
                    ) {
                        itemsIndexed(wideTracks) { index, item ->
                            val isActiveRow = index == selectedIdx
                            val rowBg = if (isActiveRow) colors.amber.copy(alpha = 0.12f) else Color.Transparent
                            val rowInk = if (isActiveRow) colors.amber else colors.ink
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .size((usable * u).dp, (30f * u).dp)
                                    .background(rowBg)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { onWideTrackClick?.invoke(index) },
                                    ),
                            ) {
                                WideText("%02d".format(index + 1), 4f, 6f, 11f, if (isActiveRow) colors.amber else colors.muted, fonts, u, width = 28f)
                                WideText(
                                    text = item.title + if (item.artist.isNotBlank()) " / " + item.artist else "",
                                    x = 36f,
                                    y = 4f,
                                    size = 14f,
                                    color = rowInk,
                                    fonts = fonts,
                                    u = u,
                                    family = if (isActiveRow) fonts.demibold else fonts.regular,
                                    width = usable - 116f,
                                )
                                WideText(
                                    text = wideClock(item.durationMs),
                                    x = usable - 74f,
                                    y = 6f,
                                    size = 11.5f,
                                    color = colors.muted,
                                    fonts = fonts,
                                    u = u,
                                    width = 70f,
                                    align = TextAlign.End,
                                )
                                WideRule(0f, 29f, usable, colors.ink, 0.12f, u)
                            }
                        }
                    }
                }
            }
            "comments" -> WideActionButton(
                label = "查看评论 →",
                x = x,
                y = 784f,
                w = 200f,
                h = 44f,
                colors = colors,
                fonts = fonts,
                u = u,
                onClick = onOpenComments,
            )
        }
        // 播放音量调节（横屏右侧档案卡内，USB DAC 直通时锁定 100%）
        val volY = 866f
        val volClamped = if (volumeLocked) 1f else volume.coerceIn(0f, 1f)
        val trackX = x + 46f
        val trackW = usable - 108f
        WideText("VOL", x, volY + 6f, 11.5f, colors.muted, fonts, u, family = fonts.demibold, width = 40f)
        Canvas(
            modifier = Modifier
                .offset((trackX * u).dp, ((volY + 1f) * u).dp)
                .size((trackW * u).dp, (24f * u).dp),
        ) {
            val w = size.width
            val cy = size.height / 2f
            val h = 2.5f * u * density.density
            drawRect(color = colors.line, topLeft = Offset(0f, cy - h / 2f), size = Size(w, h))
            drawRect(
                color = if (volumeLocked) colors.muted else colors.amber,
                topLeft = Offset(0f, cy - h / 2f),
                size = Size(w * volClamped, h),
            )
            drawCircle(
                color = if (volumeLocked) colors.muted else colors.ink,
                radius = 5.5f * u * density.density,
                center = Offset(w * volClamped, cy),
            )
        }
        Box(
            modifier = Modifier
                .offset((trackX * u).dp, ((volY + 1f) * u).dp)
                .size((trackW * u).dp, (24f * u).dp)
                .pointerInput(volumeLocked) {
                    detectTapGestures { offset ->
                        if (!volumeLocked && size.width > 0) {
                            onVolumeChange((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                .pointerInput(volumeLocked) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        if (!volumeLocked && size.width > 0) {
                            onVolumeChange((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                },
        )
        WideText(
            text = if (volumeLocked) "100%*" else "${(volClamped * 100f).roundToInt()}%",
            x = x + usable - 56f,
            y = volY + 6f,
            size = 11.5f,
            color = if (volumeLocked) colors.amber else colors.ink.copy(alpha = 0.85f),
            fonts = fonts,
            u = u,
            family = fonts.demibold,
            width = 56f,
            align = TextAlign.End,
        )
        WideRule(x, 898f, usable, colors.ink, 0.18f, u)
        // 底行操作（缓存 / 删除歌单曲目或播放模式 / 队列）
        if (canCache) {
            val cacheLabel = when {
                cacheBusy -> "缓存中…"
                isCached -> "✕ 删除缓存"
                else -> "⬇ 缓存到本地"
            }
            WideActionButton(cacheLabel, x, 910f, buttonWidth, 44f, colors, fonts, u, size = 13f, onClick = onToggleCache)
        }
        if (canRemoveFromPlaylist) {
            WideActionButton("✕ 从歌单删除", x + (buttonWidth + gap), 910f, buttonWidth, 44f, colors, fonts, u, size = 13f, onClick = onRemoveFromPlaylist)
        } else {
            WideActionButton("模式：${playbackMode.label}", x + (buttonWidth + gap), 910f, buttonWidth, 44f, colors, fonts, u, size = 13f, onClick = onCycleMode)
        }
        WideActionButton(
            label = "≡ 队列 $queueCount",
            x = x + (buttonWidth + gap) * 2f,
            y = 910f,
            w = buttonWidth,
            h = 44f,
            colors = colors,
            fonts = fonts,
            u = u,
            size = 13f,
            onClick = onOpenQueue,
        )
        // 左侧（3D 区上方）：品牌、返回、曲目 ID、快捷切歌/歌词按钮（与底栏页脚分离）
        WideText("RHINE LAB", 59f, 115.425f, 44f, colors.ink, fonts, u, family = fonts.bold, width = 720f)
        WideText("RHINE LAB / MUSIC DATABASE", 59f, 173f, 14f, colors.ink, fonts, u, family = fonts.demibold, tracking = 1f)
        Box(
            modifier = Modifier
                .offset((59f * u).dp, (962f * u).dp)
                .size((5f * u).dp)
                .background(colors.amber),
        )
        WideText(footerSession.ifBlank { "RHINE LAB" }, 75f, 958f, 10f, colors.muted, fonts, u, width = 400f, tracking = 0.9f)
        WideText(
            text = "POWERED BY RHINE LAB",
            x = W - 320f,
            y = 958f,
            size = 10f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            family = fonts.demibold,
            width = 261f,
            align = TextAlign.End,
        )
        WideFlatButton("← 返回资料库", 59f, 211f, 360f, 54f, 20f, colors, fonts, u, onClick = onClose)
        WideText(track?.id ?: "—", 60f, 770f, 36f, colors.ink, fonts, u, width = 380f)
        WideText("MUSIC DATABASE · DRAG TO INSPECT", 60f, 822f, 10f, colors.muted, fonts, u, tracking = 0.6f, width = 400f)
        WideActionButton("← 上一首", 60f, 860f, 114f, 46f, colors, fonts, u, size = 14f, centered = true, onClick = onPrev)
        WideActionButton("下一首 →", 184f, 860f, 114f, 46f, colors, fonts, u, size = 14f, centered = true, onClick = onNext)
        WideActionButton("歌词 →", 308f, 860f, 108f, 46f, colors, fonts, u, size = 14f, centered = true, onClick = onOpenLyrics)
    }
}


/** 发现 / 检索 / 设置页在横屏下作为居中弹层（原项目 modalDraw 的舞台框与页眉）。 */
class WideModalInfo(
    val stage: WideStage,
    val caption: String,
    val title: String,
    val subtitle: String,
    val onBack: () -> Unit,
)

@Composable
fun WideModalBox(
    modal: WideModalInfo?,
    colors: RhineColors,
    fonts: RhineFonts,
    content: @Composable () -> Unit,
) {
    if (modal == null) {
        content()
        return
    }
    val stage = modal.stage
    val u = stage.unit
    val W = stage.width
    val modalW = minOf(1320f, W - 80f)
    val x = (W - modalW) / 2f
    val y = 48f
    val h = 916f
    val headerH = 146f
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (colors.isGlass) 0.52f else 0.42f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = modal.onBack,
                ),
        )
        val cardModifier = Modifier
            .offset((x * u).dp, (y * u).dp)
            .size((modalW * u).dp, (h * u).dp)
            .then(
                if (colors.isGlass) {
                    Modifier.liquidGlass(
                        RoundedCornerShape((24f * u).dp),
                        base = colors.paper,
                        opacity = 0.80f,
                        borderWidth = (1.2f * u).dp,
                    )
                } else {
                    val modalShape = RoundedCornerShape((16f * u).dp)
                    Modifier
                        .clip(modalShape)
                        .background(colors.surface, modalShape)
                        .border((0.8f * u).dp, colors.line, modalShape)
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
        Box(modifier = cardModifier) {
            WideText(modal.caption, 48f, 22f, 11f, colors.muted, fonts, u, tracking = 0.6f, width = modalW - 280f)
            WideActionButton(
                label = "← 返回",
                x = modalW - 215f,
                y = 18f,
                w = 167f,
                h = 54f,
                colors = colors,
                fonts = fonts,
                u = u,
                size = 20f,
                centered = true,
                onClick = modal.onBack,
            )
            WideText(modal.title, 48f, 52f, 32f, colors.ink, fonts, u, family = fonts.demibold, width = modalW - 280f)
            WideText(modal.subtitle, 48f, 100f, 13.5f, colors.muted, fonts, u, width = modalW - 96f)
            WideRule(0f, headerH - 1f, modalW, colors.line, 1f, u)
            Box(
                modifier = Modifier
                    .offset(0.dp, (headerH * u).dp)
                    .size((modalW * u).dp, ((h - headerH) * u).dp),
            ) {
                content()
            }
        }
    }
}

/** 横屏通栏播放条：按原项目 PlayerBar::render 的行布局（高 96，贴底 y=984）。 */
@Composable
fun WidePlayerBar(
    colors: RhineColors,
    fonts: RhineFonts,
    stage: WideStage,
    title: String,
    subtitle: String,
    cover: Bitmap?,
    isPlaying: Boolean,
    isLoading: Boolean,
    positionMs: Long,
    durationMs: Long,
    isLiked: Boolean,
    playbackMode: PlaybackMode,
    statusText: String,
    onOpenDetail: () -> Unit,
    onOpenLyrics: () -> Unit,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onCycleMode: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenQueue: () -> Unit,
    onSeekTo: (Long) -> Unit,
) {
    val u = stage.unit
    val W = stage.width
    val density = LocalDensity.current
    val position = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val centerX = W / 2f
    val centerY = 1032f
    val songWidth = W * 0.23f - 62f
    val infoX = 102f
    val infoWidth = songWidth - 74f
    val glass = colors.isGlass
    val timelineLeft = if (glass) 34f else 0f
    val timelineWidth = if (glass) W - 68f else W
    val timelineTop = if (glass) 990f else 984f
    Box(modifier = Modifier.fillMaxSize()) {
        // 播放条底：透明主题为一枚悬浮圆角液态玻璃条（参考上游 GlassPlayerBar）
        val hasLiveWideGlass = glass && LocalGlassPanelHost.current != null
        val barModifier = if (glass) {
            Modifier
                .offset((12f * u).dp, (982f * u).dp)
                .size(((W - 24f) * u).dp, (94f * u).dp)
                .liquidGlassBackdrop("glass_wide_bar", (28f * u).dp, enabled = hasLiveWideGlass)
                .liquidGlass(
                    RoundedCornerShape((28f * u).dp),
                    base = colors.paper,
                    opacity = 0.72f,
                    borderWidth = (1.2f * u).dp,
                    liveBackdrop = hasLiveWideGlass,
                )
        } else {
            Modifier
                .offset(0.dp, (984f * u).dp)
                .size((W * u).dp, (96f * u).dp)
                .background(colors.paper)
        }
        Box(
            modifier = barModifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        )
        // 封面 + 歌名（点按打开详情）
        if (cover != null && !cover.isRecycled) {
            Image(
                bitmap = cover.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset((28f * u).dp, (1005f * u).dp)
                    .size((54f * u).dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenDetail,
                    ),
            )
        } else {
            Box(
                modifier = Modifier
                    .offset((28f * u).dp, (1005f * u).dp)
                    .size((54f * u).dp)
                    .background(colors.surface)
                    .border((0.8f * u).dp, colors.line)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenDetail,
                    ),
            )
        }
        Box(
            modifier = Modifier
                .offset((infoX * u).dp, (990f * u).dp)
                .size(((infoWidth + 20f) * u).dp, (84f * u).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenDetail,
                ),
        )
        WideText(
            text = "NOW PLAYING" + if (statusText.isNotBlank()) " · $statusText" else "",
            x = infoX,
            y = 997f,
            size = 11f,
            color = colors.muted,
            fonts = fonts,
            u = u,
            width = infoWidth,
        )
        WideText(
            text = if (title.isBlank()) "尚未播放" else title,
            x = infoX,
            y = 1014f,
            size = 23f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            family = fonts.demibold,
            width = infoWidth,
        )
        WideText(
            text = if (subtitle.isBlank()) "RHINE LAB / MUSIC DATABASE" else subtitle,
            x = infoX,
            y = 1047f,
            size = 13f,
            color = colors.muted,
            fonts = fonts,
            u = u,
            width = infoWidth,
        )
        // 喜欢
        Box(
            modifier = Modifier
                .offset(((W * 0.23f - 24f) * u).dp, ((centerY - 24f) * u).dp)
                .size((48f * u).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleLike,
                ),
            contentAlignment = Alignment.Center,
        ) {
            DiscoverHeartIcon(
                color = if (isLiked) colors.amber else colors.ink,
                filled = isLiked,
                size = with(density) { (22f * u).dp },
                strokeWidth = with(density) { (1.6f * u).dp },
            )
        }
        // 传输：上一首 / 播放暂停 / 下一首
        Box(
            modifier = Modifier
                .offset(((centerX - 89f) * u).dp, ((centerY - 24f) * u).dp)
                .size((44f * u).dp, (48f * u).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onPrev,
                ),
            contentAlignment = Alignment.Center,
        ) {
            RhineSkipIcon(color = colors.ink, isNext = false, size = with(density) { (20f * u).dp }, strokeWidth = with(density) { (1.5f * u).dp })
        }
        Box(
            modifier = Modifier
                .offset(((centerX - 23f) * u).dp, ((centerY - 23f) * u).dp)
                .size((46f * u).dp)
                .then(if (glass) Modifier.clip(RoundedCornerShape(50)) else Modifier)
                .background(colors.ink)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTogglePlay,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoading -> {
                    Row3Dots(colors.paper, u)
                }
                isPlaying -> RhinePauseIcon(
                    color = colors.paper,
                    size = with(density) { (18f * u).dp },
                    barWidth = with(density) { (3f * u).dp },
                )
                else -> RhineTriangleIcon(
                    color = colors.paper,
                    filled = true,
                    size = with(density) { (17f * u).dp },
                )
            }
        }
        Box(
            modifier = Modifier
                .offset(((centerX + 45f) * u).dp, ((centerY - 24f) * u).dp)
                .size((44f * u).dp, (48f * u).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onNext,
                ),
            contentAlignment = Alignment.Center,
        ) {
            RhineSkipIcon(color = colors.ink, isNext = true, size = with(density) { (20f * u).dp }, strokeWidth = with(density) { (1.5f * u).dp })
        }
        // 歌词「词」与播放模式（窄横屏自动避让中间时间标签）
        val lyricsX = (W - 494f).coerceAtLeast(centerX + 200f)
        val modeX = (W - 404f).coerceAtLeast(lyricsX + 66f)
        Box(
            modifier = Modifier
                .offset((lyricsX * u).dp, ((centerY - 24f) * u).dp)
                .size((48f * u).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenLyrics,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "词",
                color = colors.ink,
                fontFamily = fonts.regular,
                fontSize = with(density) { (19f * u).dp.toSp() },
            )
        }
        // 播放模式
        Box(
            modifier = Modifier
                .offset((modeX * u).dp, ((centerY - 24f) * u).dp)
                .size((48f * u).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCycleMode,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (playbackMode) {
                PlaybackMode.SHUFFLE -> RhineShuffleIcon(colors.ink, with(density) { (21f * u).dp })
                PlaybackMode.ORDER -> RhineArrowRightIcon(color = colors.ink, size = with(density) { (21f * u).dp }, strokeWidth = with(density) { (1.6f * u).dp })
                else -> RhineRepeatIcon(colors.ink, with(density) { (21f * u).dp })
            }
        }
        // 底行输出区：系统音量 / USB DAC 直通 + 队列
        Box(
            modifier = Modifier
                .offset(((W - 323f) * u).dp, (1007f * u).dp)
                .size((1f * u).dp, (50f * u).dp)
                .background(colors.line),
        )
        WideText("OUTPUT / 输出", W - 300f, 1013f, 11f, colors.muted, fonts, u)
        WideText(if (RhineMediaService.directOutputActive) "USB DAC 直通" else "系统音量", W - 300f, 1037f, 14f, colors.ink, fonts, u)
        Box(
            modifier = Modifier
                .offset(((W - 79f) * u).dp, (999f * u).dp)
                .size((60f * u).dp, (68f * u).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenQueue,
                ),
        )
        RhineQueueIcon(
            color = colors.ink,
            size = with(density) { (19f * u).dp },
            strokeWidth = with(density) { (1.5f * u).dp },
            modifier = Modifier.offset(((W - 66f) * u).dp, (1012f * u).dp),
        )
        WideText("队列", W - 70f, 1041f, 11f, colors.ink, fonts, u)
        // 进度线（顶部 3 单位；透明主题收进玻璃条内）与时间
        Canvas(
            modifier = Modifier
                .offset((timelineLeft * u).dp, (timelineTop * u).dp)
                .size((timelineWidth * u).dp, (14f * u).dp),
        ) {
            val lh = 3f * u
            drawRect(color = colors.line, topLeft = Offset(0f, 0f), size = Size(size.width, lh))
            drawRect(color = colors.amber, topLeft = Offset(0f, 0f), size = Size(size.width * position, lh))
            val mx = (size.width * position - 1.5f * u).coerceIn(0f, (size.width - 3f * u).coerceAtLeast(0f))
            drawRect(color = colors.ink, topLeft = Offset(mx, -4f * u), size = Size(3f * u, 11f * u))
        }
        Box(
            modifier = Modifier
                .offset((timelineLeft * u).dp, ((timelineTop - 16f) * u).dp)
                .size((timelineWidth * u).dp, (36f * u).dp)
                .pointerInput(durationMs, onSeekTo) {
                    detectTapGestures { offset ->
                        if (durationMs > 0L && size.width > 0) {
                            val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            onSeekTo((durationMs * ratio).toLong())
                        }
                    }
                }
                .pointerInput(durationMs, onSeekTo) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        if (durationMs > 0L && size.width > 0) {
                            val ratio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            onSeekTo((durationMs * ratio).toLong())
                        }
                    }
                },
        )
        WideText(wideClock(positionMs), centerX - 157f, 1026f, 11f, colors.muted, fonts, u, width = 80f, align = TextAlign.Start)
        WideText(wideClock(durationMs), centerX + 110f, 1026f, 11f, colors.muted, fonts, u, width = 80f)
    }
}

@Composable
private fun Row3Dots(color: Color, u: Float) {
    Box(modifier = Modifier.size((22f * u).dp)) {
        Box(Modifier.offset((2f * u).dp, (9f * u).dp).size((4f * u).dp).background(color))
        Box(Modifier.offset((9f * u).dp, (9f * u).dp).size((4f * u).dp).background(color))
        Box(Modifier.offset((16f * u).dp, (9f * u).dp).size((4f * u).dp).background(color))
    }
}
