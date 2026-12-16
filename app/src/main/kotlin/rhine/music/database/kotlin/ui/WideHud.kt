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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.scene3d.OverviewUiState
import kotlin.math.abs
import kotlin.math.min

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
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            color = color,
            fontFamily = family ?: fonts.demibold,
            fontSize = with(density) { (size * u).dp.toSp() },
            maxLines = 1,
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
    Box(
        modifier = Modifier
            .offset((x * u).dp, (y * u).dp)
            .size((w * u).dp, (h * u).dp)
            .background(if (primary) colors.ink else colors.surface)
            .then(if (primary) Modifier else Modifier.border((0.8f * u).dp, colors.line))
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
    val x = W - 789f
    val fadeStart = x - 300f
    val nav = W * 0.2625f
    val col = W * 0.5234375f
    val total = tracks.size
    val hasSelection = total > 0 && tracks.getOrNull(selectedIdx) != null
    val maskAlpha = if (colors.isGlass) 0.72f else 0.88f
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
        WideFlatButton("↑", nav, 903f, 46f, 46f, 28f, colors, fonts, u) { onStepTrack(-1) }
        for (index in 0..7) {
            val tx = nav + 85f + index * 26f
            val activeTick = hasSelection &&
                ((selectedIdx.toFloat() / (total - 1).coerceAtLeast(1).toFloat()) * 7f).let { Math.round(it) } == index
            Box(
                modifier = Modifier
                    .offset((tx * u).dp, ((if (activeTick) 909f else 920f) * u).dp)
                    .size((2f * u).dp, ((if (activeTick) 33f else 12f) * u).dp)
                    .background(colors.ink.copy(alpha = if (activeTick) 1f else 0.45f)),
            )
        }
        WideFlatButton("↓", nav + 320f, 903f, 46f, 46f, 28f, colors, fonts, u) { onStepTrack(1) }
        // 底部来源（栏）切换
        WideFlatButton("←", col, 903f, 46f, 46f, 28f, colors, fonts, u) { stepTab(-1) }
        WideText(
            text = "COLLECTION %02d / %02d".format(activeTabIndex + 1, tabTitles.size.coerceAtLeast(1)),
            x = col + 70f,
            y = 904f,
            size = 10f,
            color = colors.muted,
            fonts = fonts,
            u = u,
            width = W - col - 360f,
        )
        WideText(activeTabTitle, col + 70f, 925f, 15f, colors.ink, fonts, u, width = W - col - 470f)
        WideFlatButton("→", col + 310f, 903f, 46f, 46f, 28f, colors, fonts, u) { stepTab(1) }
        WideActionButton(
            label = "切换专辑",
            x = W - 59f - 132f,
            y = 903f,
            w = 132f,
            h = 46f,
            colors = colors,
            fonts = fonts,
            u = u,
            size = 15f,
            centered = true,
            onClick = onOpenOverview,
        )
        WideText("← → 切换来源 / ↑ ↓ 选曲 / 点击查看详情 · 长按 3D 场景切换专辑", nav, 850f, 12f, colors.muted, fonts, u, width = 720f)
        }
        // 底栏页脚
        Box(
            modifier = Modifier
                .offset((59f * u).dp, (971f * u).dp)
                .size((5f * u).dp)
                .background(colors.amber),
        )
        WideText(footerSession, 75f, 967f, 10f, colors.muted, fonts, u, width = 400f, tracking = 0.9f)
        WideText(
            text = "POWERED BY RHINE LAB",
            x = W - 320f,
            y = 967f,
            size = 10f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            family = fonts.demibold,
            width = 261f,
            align = TextAlign.End,
        )
        // 右上导航
        WideFlatButton("发现音乐 ↗", x, 118f, 184f, 54f, 20f, colors, fonts, u) { onOpenNavTab(MainNavTab.DISCOVER) }
        WideFlatButton("音乐检索 /", x + 210f, 118f, 184f, 54f, 20f, colors, fonts, u) { onOpenNavTab(MainNavTab.SEARCH) }
        WideFlatButton("设置", x + 420f, 118f, 120f, 54f, 20f, colors, fonts, u) { onOpenNavTab(MainNavTab.SETTINGS) }
        // 右栏内容：当前曲目标题 / 信息 / 详情入口（歌词页只保留品牌 / 导航 / 页脚）
        if (!chromeOnly) {
        WideText("MUSIC DATABASE / $activeTabTitle", x, 471f, 12f, colors.muted, fonts, u, width = W - x - 59f, tracking = 0.6f)
        if (hasSelection) {
            WideFlatButton(
                label = selectedTitle.ifBlank { "—" },
                x = x,
                y = 509f,
                w = W - x - 59f,
                h = 44f,
                size = 28f,
                colors = colors,
                fonts = fonts,
                u = u,
                family = fonts.bold,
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
@Composable
private fun WideOverviewChoice(
    label: String,
    x: Float,
    y: Float,
    checked: Boolean,
    colors: RhineColors,
    fonts: RhineFonts,
    u: Float,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val border = if (colors.isGlass) Color.White.copy(alpha = 0.28f) else colors.ink.copy(alpha = 0.8f)
    Box(
        modifier = Modifier
            .offset((x * u).dp, (y * u).dp)
            .size((108f * u).dp, (44f * u).dp)
            .border((1.4f * u).dp, border)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = with(density) { (17f * u).dp.toSp() },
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
                drawPath(triangle, color = colors.ink)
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

/** 横屏「选择专辑」俯瞰 HUD（原项目 archiveOverviewHeader + 3D 歌单文字/编号标尺）。 */
@Composable
fun WideOverviewHud(
    colors: RhineColors,
    fonts: RhineFonts,
    stage: WideStage,
    controller: OpticalSceneController,
    onCancel: () -> Unit,
    onConfirm: (String, Int) -> Unit,
    /** 竖屏：字号与标签块收窄，只显示选中排上下各 2 排，其余版式与横屏一致。 */
    portrait: Boolean = false,
) {
    val u = stage.unit
    val W = stage.width
    var ui by remember { mutableStateOf<OverviewUiState?>(null) }
    LaunchedEffect(controller) {
        while (true) {
            ui = controller.overviewUiState()
            withFrameNanos { }
        }
    }
    val state = ui ?: return
    val right = W - 59f
    val top = 115.425f
    val titleSize = if (portrait) 32f else 44f
    val subtitleSize = if (portrait) 11f else 14f
    val backSize = if (portrait) 16f else 20f
    val confirmSize = if (portrait) 16f else 20f
    val labelWidth = if (portrait) min(430f, W - 24f) else 660f
    val bigSize = if (portrait) 26f else 44f
    val bigWidth = if (portrait) 74f else 116f
    val metaSize = if (portrait) 11f else 14f
    val labelTitleSize = if (portrait) 19f else 28f
    val countSize = if (portrait) 11f else 14f
    val labelHeight = if (portrait) 78f else 110f
    val blockX = bigWidth + (if (portrait) 8f else 12f)
    fun confirmSelection() {
        val result = controller.confirmOverview()
        if (result != null) onConfirm(result.columnKey, result.trackIndex) else onCancel()
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // 顶部 / 底部轻遮罩，保证标题与角色文字在 3D 架位之上清晰可读。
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
        // 3D 歌单文字（对齐上游 ArchiveHudLabel）：AL / PL 编号 + 标题 + 分割线 + 曲目数，选中排整体转琥珀色。
        val selectedLane = state.entries.firstOrNull { it.selected }?.lane ?: 0
        for (entry in state.entries) {
            if (portrait && abs(entry.lane - selectedLane) > 2) continue
            val rawX = (entry.ndcX * 0.5f + 0.5f) * W
            val sx = if (portrait) rawX.coerceIn(10f, W - labelWidth - 10f) else rawX
            val sy = (0.5f - entry.ndcY * 0.5f) * 1080f
            if (sx < -540f || sx > W + 60f || sy < -80f || sy > 1020f) continue
            val alpha = (entry.fade * if (entry.selected) 1f else 0.76f).coerceIn(0f, 1f)
            if (alpha <= 0.02f) continue
            val accent = colors.amber.copy(alpha = alpha)
            val main = if (entry.selected) accent else colors.ink.copy(alpha = alpha)
            val subInk = colors.ink.copy(alpha = alpha * 0.56f)
            Box(
                modifier = Modifier
                    .offset((sx * u).dp, (sy * u).dp)
                    .size((labelWidth * u).dp, (labelHeight * u).dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (entry.selected) confirmSelection() else controller.selectOverviewColumn(entry.key)
                        },
                    ),
            ) {
                // 三维索引标尺的编号（选中为琥珀色），右侧是 ArchiveHudLabel 的 AL/PL 行。
                WideText("%03d".format(entry.number), 0f, if (portrait) 4f else 8f, bigSize, main, fonts, u, family = fonts.demibold, width = bigWidth)
                Box(
                    modifier = Modifier
                        .offset((blockX * u).dp, (5f * u).dp)
                        .size((3f * u).dp, ((if (portrait) 12f else 16f) * u).dp)
                        .background(main),
                )
                WideText(
                    "${if (entry.isAlbum) "AL" else "PL"} / %03d".format(entry.number),
                    blockX + 10f,
                    if (portrait) 0f else 2f,
                    metaSize,
                    main,
                    fonts,
                    u,
                    family = fonts.demibold,
                    tracking = 0.8f,
                    width = 220f,
                )
                WideText(
                    entry.title,
                    blockX,
                    if (portrait) 16f else 24f,
                    labelTitleSize,
                    main,
                    fonts,
                    u,
                    family = fonts.bold,
                    width = labelWidth - blockX - 8f,
                )
                Box(
                    modifier = Modifier
                        .offset((blockX * u).dp, ((if (portrait) 50f else 70f) * u).dp)
                        .size(((if (portrait) 44f else 64f) * u).dp, (1f * u).dp)
                        .background(main),
                )
                WideText(
                    "${entry.trackCount} 首",
                    blockX,
                    if (portrait) 55f else 78f,
                    countSize,
                    subInk,
                    fonts,
                    u,
                    width = 240f,
                )
            }
        }
        // 左上标题与返回
        WideText("选择专辑", 59f, top - (if (portrait) 6f else 10f), titleSize, colors.ink, fonts, u, family = fonts.bold)
        WideText("RHINE LAB / MUSIC DATABASE", 59f, 173f, subtitleSize, colors.ink, fonts, u, family = fonts.demibold, tracking = 1f)
        WideFlatButton("← 返回", 59f, 211f, 200f, 54f, backSize, colors, fonts, u, onClick = onCancel)
        // 右上筛选角标：歌单 / 专辑（至少保留一个）
        WideOverviewChoice(
            label = "歌单",
            x = right - 228f,
            y = top,
            checked = state.playlists,
            colors = colors,
            fonts = fonts,
            u = u,
            onClick = {
                if (!(state.playlists && !state.albums)) {
                    controller.setOverviewFilter(!state.playlists, state.albums)
                }
            },
        )
        WideOverviewChoice(
            label = "专辑",
            x = right - 108f,
            y = top,
            checked = state.albums,
            colors = colors,
            fonts = fonts,
            u = u,
            onClick = {
                if (!(state.albums && !state.playlists)) {
                    controller.setOverviewFilter(state.playlists, !state.albums)
                }
            },
        )
        if (state.selectedKey != null) {
            // 上游 archiveOverviewHeader：确认是 148×54 描边控制件（control outlined），文字 20 demibold。
            Box(
                modifier = Modifier
                    .offset(((right - (if (portrait) 128f else 148f)) * u).dp, (873f * u).dp)
                    .size(((if (portrait) 128f else 148f) * u).dp, ((if (portrait) 48f else 54f) * u).dp)
                    .border((1f * u).dp, colors.ink.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { confirmSelection() },
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = "确认 →",
                    color = colors.ink,
                    fontFamily = fonts.demibold,
                    fontSize = with(LocalDensity.current) { (confirmSize * u).dp.toSp() },
                    maxLines = 1,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        } else {
            WideText("没有符合条件的收藏", 59f, 330f, 20f, colors.ink, fonts, u)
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
    canPlaylistAction: Boolean,
    inCurrentPlaylist: Boolean,
    canRemoveFromPlaylist: Boolean,
    wideTracks: List<MusicTrack>,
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
        val panelModifier = Modifier
            .offset(((x - 24f) * u).dp, (260f * u).dp)
            .size(((W - (x - 24f) - 35f) * u).dp, (696f * u).dp)
            .then(
                if (colors.isGlass) {
                    Modifier.liquidGlass(
                        RoundedCornerShape((22f * u).dp),
                        base = colors.paper,
                        opacity = 0.76f,
                        borderWidth = (1.2f * u).dp,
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
        // 卡片抬头：顶线、01 序号、档案标签、ID
        Box(
            modifier = Modifier
                .offset(((x - 24f) * u).dp, (260f * u).dp)
                .size(((usable + 48f) * u).dp, (3f * u).dp)
                .background(colors.ink),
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
        WideActionButton(
            label = "▶ 播放歌曲",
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
        // 标签页内容区（770..892）
        when (tab) {
            "overview" -> WideText(
                text = detailBody.ifBlank { "暂无歌曲百科" },
                x = x,
                y = 786f,
                size = 16f,
                color = colors.ink,
                fonts = fonts,
                u = u,
                width = usable,
                maxLines = 4,
                lineHeight = 31f,
            )
            "album" -> {
                WideText("专辑：${resolvedAlbum.ifBlank { "—" }}", x, 786f, 16f, colors.ink, fonts, u, width = usable)
                WideText("歌手：${resolvedArtist.ifBlank { "—" }}", x, 817f, 16f, colors.ink, fonts, u, width = usable)
                WideText("时长：${wideClock(durationMs)}", x, 848f, 16f, colors.ink, fonts, u, width = usable)
            }
            "history" -> {
                if (wideTracks.isEmpty()) {
                    WideText("暂无曲目信息", x, 786f, 16f, colors.muted, fonts, u, width = usable)
                } else {
                    for ((index, item) in wideTracks.take(4).withIndex()) {
                        val rowY = 778f + index * 30f
                        Box(
                            modifier = Modifier
                                .offset((x * u).dp, ((rowY - 4f) * u).dp)
                                .size((usable * u).dp, (30f * u).dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onWideTrackClick?.invoke(index) },
                                ),
                        )
                        WideText("%02d".format(index + 1), x, rowY, 11f, colors.muted, fonts, u, width = 28f)
                        WideText(
                            text = item.title + " / " + item.artist,
                            x = x + 35f,
                            y = rowY - 2f,
                            size = 15f,
                            color = colors.ink,
                            fonts = fonts,
                            u = u,
                            width = usable - 130f,
                        )
                        WideText(
                            text = wideClock(item.durationMs),
                            x = x + usable - 70f,
                            y = rowY,
                            size = 12f,
                            color = colors.muted,
                            fonts = fonts,
                            u = u,
                            width = 70f,
                            align = TextAlign.End,
                        )
                        WideRule(x, rowY + 24f, usable, colors.ink, 0.12f, u)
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
        // 左侧（3D 区上方）：品牌、返回、曲目 ID、档案提示
        WideText("RHINE LAB", 59f, 115.425f, 44f, colors.ink, fonts, u, family = fonts.bold, width = 720f)
        WideText("RHINE LAB / MUSIC DATABASE", 59f, 173f, 14f, colors.ink, fonts, u, family = fonts.demibold, tracking = 1f)
        Box(
            modifier = Modifier
                .offset((59f * u).dp, (971f * u).dp)
                .size((5f * u).dp)
                .background(colors.amber),
        )
        WideText("GUEST SESSION", 75f, 967f, 10f, colors.muted, fonts, u, width = 400f, tracking = 0.9f)
        WideText(
            text = "POWERED BY RHINE LAB",
            x = W - 320f,
            y = 967f,
            size = 10f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            family = fonts.demibold,
            width = 261f,
            align = TextAlign.End,
        )
        WideFlatButton("← 返回资料库", 59f, 211f, 360f, 54f, 20f, colors, fonts, u, onClick = onClose)
        WideText(track?.id ?: "—", 60f, 845f, 37f, colors.ink, fonts, u, width = 330f)
        WideText("MUSIC DATABASE", 60f, 893f, 10f, colors.muted, fonts, u, tracking = 0.6f)
        WideText("DRAG TO INSPECT", 60f, 917f, 10f, colors.muted, fonts, u, tracking = 0.6f)
        WideFlatButton("歌词 →", 60f, 938f, 200f, 42f, 15f, colors, fonts, u) { onOpenLyrics() }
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
    val modalW = minOf(1260f, W - 100f)
    val x = (W - modalW) / 2f
    val y = 122f
    val h = 836f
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
                    Modifier.background(colors.surface).border((0.8f * u).dp, colors.line)
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
        Box(modifier = cardModifier) {
            WideText(modal.caption, 53f, 37f, 11f, colors.muted, fonts, u, tracking = 0.6f)
            WideActionButton(
                label = "← 返回",
                x = modalW - 220f,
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
            WideText(modal.title, 53f, 91f, 38f, colors.ink, fonts, u, family = fonts.demibold)
            WideText(modal.subtitle, 53f, 147f, 15f, colors.muted, fonts, u)
        }
        Box(
            modifier = Modifier
                .offset((x * u).dp, ((y + 190f) * u).dp)
                .size((modalW * u).dp, ((h - 190f) * u).dp),
        ) {
            content()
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
        val barModifier = if (glass) {
            Modifier
                .offset((12f * u).dp, (982f * u).dp)
                .size(((W - 24f) * u).dp, (94f * u).dp)
                .liquidGlass(
                    RoundedCornerShape((28f * u).dp),
                    base = colors.paper,
                    opacity = 0.78f,
                    borderWidth = (1.2f * u).dp,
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
        WideText("NOW PLAYING / 当前音轨", infoX, 997f, 11f, colors.muted, fonts, u, width = infoWidth)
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
        // 歌词「词」
        Box(
            modifier = Modifier
                .offset(((W - 494f) * u).dp, ((centerY - 24f) * u).dp)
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
                .offset(((W - 404f) * u).dp, ((centerY - 24f) * u).dp)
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
        // 底行输出区：系统音量 + 队列
        Box(
            modifier = Modifier
                .offset(((W - 323f) * u).dp, (1007f * u).dp)
                .size((1f * u).dp, (50f * u).dp)
                .background(colors.line),
        )
        WideText("OUTPUT / 输出", W - 300f, 1013f, 11f, colors.muted, fonts, u)
        WideText("系统音量", W - 300f, 1037f, 14f, colors.ink, fonts, u)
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
                .offset((timelineLeft * u).dp, ((timelineTop - 6f) * u).dp)
                .size((timelineWidth * u).dp, (18f * u).dp)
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
