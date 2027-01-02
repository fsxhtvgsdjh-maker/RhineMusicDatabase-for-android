package rhine.music.database.kotlin.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import rhine.music.database.kotlin.protocol.LyricDocument
import rhine.music.database.kotlin.protocol.LyricLine
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.protocol.WordSpan
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/* ===================================================================================
 *  Qt 安卓端（compact 设计稿 393 宽）全屏歌词页的 Compose 移植。
 *  所有数值取自 Qt/src/ResponsiveHudLayout.cpp 与 Qt/src/ResponsiveLyrics.cpp，
 *  设计稿坐标乘 unit（= 屏幕宽度 dp / 393）后即为 Compose 的 dp。
 * =================================================================================== */

/** 设计稿宽度（Qt 393 单位）。 */
private const val LYRICS_DESIGN_WIDTH = 393f

/** 歌词视口顶边。 */
private const val LYRICS_VIEW_TOP = 158f

/** 歌词文本左边距与可用宽度。 */
private const val LYRICS_TEXT_LEFT = 20f
private const val LYRICS_TEXT_WIDTH = 353f

/** 原文字号与行距。 */
private const val LYRICS_LINE_SIZE = 22f
private const val LYRICS_LINE_HEIGHT = 30f

/** 翻译字号与行距。 */
private const val LYRICS_TRANS_SIZE = 11f
private const val LYRICS_TRANS_HEIGHT = 17f

/** 行与行之间的额外间距。 */
private const val LYRICS_ROW_GAP = 22f

/** 跟随滚动时当前行距离视口顶边的距离。 */
private const val LYRICS_FOCUS_OFFSET = 100f

/** 上下边缘渐隐的过渡长度。 */
private const val LYRICS_EDGE_FADE = 36f

/** 底部手势安全区（Qt ResponsiveHudLayout::BottomGestureInset）。 */
private const val LYRICS_BOTTOM_INSET = 16f

/** 底部播放区高度（安卓端没有音量行）。 */
private const val LYRICS_PLAYER_BLOCK = 208f

/** 操作面板高度与最小顶边。 */
private const val LYRICS_SHEET_BLOCK = 416f
private const val LYRICS_SHEET_TOP_MIN = 118f

/** 下拉关闭阈值（dp）。 */
private const val LYRICS_PULL_CLOSE = 90f

/** 跟随滚动动画时长（毫秒）。 */
private const val LYRICS_FOLLOW_MS = 420

/**
 * Qt UiMotion::ReelCurve 的无冲量曲线：
 * value = target + (from - target) * (1 + 10t) * e^(-10t)，与桌面歌词面板同一条曲线。
 */
private val LyricsReelEasing = Easing { t -> 1f - (1f + 10f * t) * exp(-10f * t) }

/** 单行歌词的排版结果：原文与翻译都已按设计宽度换行，字符下标用于逐字高亮。 */
private data class LyricsRowLayout(
    val top: Float,
    val textRanges: List<IntRange>,
    val translationRanges: List<IntRange>,
) {
    val textRows: Int get() = max(1, textRanges.size)
    val height: Float get() = textRows * LYRICS_LINE_HEIGHT + translationRanges.size * LYRICS_TRANS_HEIGHT
    val stride: Float get() = height + LYRICS_ROW_GAP
}

/** 逐字时间轴在原文中的字符区间。 */
private class LyricsWordRange(val range: IntRange, val word: WordSpan)

/**
 * Qt 安卓端全屏歌词页。
 *
 * 坐标系与 Qt 一致：设计稿宽 393，unit = 屏幕宽度 dp / 393，
 * H = 屏幕高度 dp / unit，底部播放区顶边 contentBottom = H - 16 - 208。
 * 页面铺满整屏并绘制不透明 paper 背景，不处理状态栏/导航栏内边距（宿主在歌词页隐藏系统栏）。
 */
@Composable
fun LyricsPage(
    colors: RhineColors,
    fonts: RhineFonts,
    track: MusicTrack?,
    cover: Bitmap?,
    lyrics: LyricDocument,
    showTranslation: Boolean,
    showWordHighlight: Boolean,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    isLoading: Boolean,
    isLiked: Boolean,
    canLike: Boolean,
    qualityTag: String,
    playbackMode: PlaybackMode,
    lyricMessage: String?,
    lyricSourceLabel: String?,
    lyricOffsetMs: Long = 0L,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleLike: () -> Unit,
    /** 喜欢失败事件：收到后心形图标闪红震动一下（不弹字）。 */
    likeFailEvents: SharedFlow<Unit>,
    onCycleMode: () -> Unit,
    onOpenQueue: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onRefetchLyrics: () -> Unit,
    onCycleLyricSource: () -> Unit,
    /** 横屏且没有主界面页眉时可自绘品牌与页脚（从详情进入歌词时用）。 */
    wideDrawChrome: Boolean = false,
    modifier: Modifier = Modifier,
    /** 歌词文档的身份键：只有换歌 / 换文档时才变，歌词偏移微调不该重置滚动。 */
    documentKey: Any? = null,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val wideStage = LocalWideStage.current
    if (wideStage != null) {
        WideLyricsPage(
            stage = wideStage,
            colors = colors,
            fonts = fonts,
            track = track,
            cover = cover,
            lyrics = lyrics,
            showTranslation = showTranslation,
            showWordHighlight = showWordHighlight,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = isPlaying,
            isLoading = isLoading,
            isLiked = isLiked,
            canLike = canLike,
            qualityTag = qualityTag,
            playbackMode = playbackMode,
            lyricMessage = lyricMessage,
            lyricSourceLabel = lyricSourceLabel,
            lyricOffsetMs = lyricOffsetMs,
            onClose = onClose,
            onTogglePlay = onTogglePlay,
            onPrev = onPrev,
            onNext = onNext,
            onSeekTo = onSeekTo,
            onToggleLike = onToggleLike,
            likeFailEvents = likeFailEvents,
            onCycleMode = onCycleMode,
            onOpenQueue = onOpenQueue,
            onAdjustOffset = onAdjustOffset,
            onResetOffset = onResetOffset,
            onRefetchLyrics = onRefetchLyrics,
            onCycleLyricSource = onCycleLyricSource,
            documentKey = documentKey,
            drawChrome = wideDrawChrome,
        )
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val unit = (if (maxWidth.value > 0f) maxWidth.value / LYRICS_DESIGN_WIDTH else 1f) * LocalUiScale.current
        val pageHeight = if (unit > 0f) maxHeight.value / unit else 0f
        val contentBottom = pageHeight - LYRICS_BOTTOM_INSET - LYRICS_PLAYER_BLOCK

        var sheetOpen by remember { mutableStateOf(false) }
        var follow by remember { mutableStateOf(true) }
        var manualScroll by remember { mutableFloatStateOf(0f) }
        val followScroll = remember { Animatable(0f) }
        var pull by remember { mutableFloatStateOf(0f) }
        var pullRelease by remember { mutableStateOf(0) }

        val titleStyle = LyricsTextStyle(fonts.bold, LYRICS_LINE_SIZE, unit, density, LYRICS_LINE_HEIGHT)
        val translationStyle = LyricsTextStyle(fonts.regular, LYRICS_TRANS_SIZE, unit, density, LYRICS_TRANS_HEIGHT)
        val textWidthPx = with(density) { (LYRICS_TEXT_WIDTH * unit).dp.toPx() }.toInt()

        val rows = remember(lyrics, textWidthPx, titleStyle, translationStyle, showTranslation) {
            LyricsBuildRows(measurer, lyrics, textWidthPx, titleStyle, translationStyle, showTranslation, density)
        }
        val contentHeight = rows.fold(0f) { acc, row -> acc + row.stride }
        val maximum = max(0f, contentHeight - (contentBottom - LYRICS_VIEW_TOP) + 60f)
        val renderPositionMs = rememberSmoothLyricsPositionMs(positionMs, durationMs, isPlaying, isLoading)
        val activeIndex = remember(lyrics, renderPositionMs) {
            val index = lyrics.lines.indexOfLast { it.timeMs <= renderPositionMs }
            if (index < 0) 0 else index
        }

        // 文档或音轨变化：回到顶部并重新跟随当前行。
        // 只认「文档身份」：歌词偏移微调会换一个新文档对象，但不该把滚动重置回顶部。
        LaunchedEffect(documentKey, track?.cacheKey) {
            follow = true
            manualScroll = 0f
            followScroll.snapTo(0f)
        }
        // 当前行变化：沿用 Qt 的滚字曲线滚动到该行。
        LaunchedEffect(activeIndex, follow, rows, maximum) {
            if (!follow || rows.isEmpty()) {
                return@LaunchedEffect
            }
            val target = rows[activeIndex.coerceIn(0, rows.lastIndex)].top
            followScroll.animateTo(
                targetValue = target.coerceIn(0f, maximum),
                animationSpec = tween(LYRICS_FOLLOW_MS, easing = LyricsReelEasing),
            )
        }
        // 下拉未达阈值：弹回原位。
        LaunchedEffect(pullRelease) {
            if (pullRelease > 0) {
                animate(initialValue = pull, targetValue = 0f, animationSpec = tween(220)) { value, _ ->
                    pull = value
                }
            }
        }

        val scroll = if (follow) followScroll.value else manualScroll

        fun applyHeaderDrag(deltaPx: Float) {
            if (density.density <= 0f) {
                return
            }
            pull = (pull + deltaPx / density.density).coerceAtLeast(0f)
        }

        fun applyBodyDrag(deltaPx: Float) {
            if (unit <= 0f || density.density <= 0f) {
                return
            }
            val deltaDp = deltaPx / density.density
            val deltaUnits = deltaDp / unit
            val current = if (follow) followScroll.value else manualScroll
            if (deltaPx > 0f) {
                if (current > 0f) {
                    follow = false
                    manualScroll = (current - deltaUnits).coerceIn(0f, maximum)
                } else {
                    pull = (pull + deltaDp).coerceAtLeast(0f)
                }
            } else {
                if (pull > 0f) {
                    pull = (pull + deltaDp).coerceAtLeast(0f)
                } else {
                    follow = false
                    manualScroll = (current - deltaUnits).coerceIn(0f, maximum)
                }
            }
        }

        fun releasePull() {
            // Qt 的 90 是设计单位，pull 累加的是 dp，所以阈值要乘 unit。
            if (pull >= LYRICS_PULL_CLOSE * unit) {
                pull = 0f
                onClose()
            } else if (pull > 0f) {
                pullRelease += 1
            }
        }

        val hasLiveGlass = colors.isGlass && LocalGlassPanelHost.current != null
        val rootModifier = if (colors.isGlass) {
            // 透明主题：更轻的深蓝渐变让 3D 场景与折射 CD 透出，底部播放坞叠实时液态玻璃。
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to colors.paper.copy(alpha = if (hasLiveGlass) 0.42f else 0.62f),
                        0.42f to colors.paper.copy(alpha = if (hasLiveGlass) 0.58f else 0.78f),
                        1f to colors.paper.copy(alpha = if (hasLiveGlass) 0.74f else 0.90f),
                    ),
                )
        } else {
            Modifier.fillMaxSize().background(colors.paper)
        }
        Box(modifier = rootModifier) {
            // 页面内容：下拉关闭时整体下移。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(y = pull.dp),
            ) {
                LyricsHeader(
                    colors = colors,
                    fonts = fonts,
                    unit = unit,
                    density = density,
                    measurer = measurer,
                    track = track,
                    cover = cover,
                    isLiked = isLiked,
                    canLike = canLike,
                    likeFailEvents = likeFailEvents,
                    onClose = onClose,
                    onToggleLike = onToggleLike,
                    onToggleSheet = { sheetOpen = !sheetOpen },
                    onDrag = { delta -> applyHeaderDrag(delta) },
                    onRelease = { releasePull() },
                )

                LyricsBody(
                    colors = colors,
                    fonts = fonts,
                    unit = unit,
                    density = density,
                    measurer = measurer,
                    contentBottom = contentBottom,
                    document = lyrics,
                    rows = rows,
                    activeIndex = activeIndex,
                    scroll = scroll,
                    maximum = maximum,
                    showWordHighlight = showWordHighlight,
                    positionMs = renderPositionMs,
                    lyricMessage = lyricMessage,
                    sheetOpen = sheetOpen,
                    onSeekTo = onSeekTo,
                    onRefetchLyrics = onRefetchLyrics,
                    onDrag = { delta -> applyBodyDrag(delta) },
                    onRelease = { releasePull() },
                )

                if (colors.isGlass) {
                    // 悬浮液态玻璃播放坞（参考上游 iOS 沉浸页单枚玻璃胶囊）
                    Box(
                        modifier = Modifier
                            .offset((14f * unit).dp, ((contentBottom + 14f) * unit).dp)
                            .size((365f * unit).dp, (192f * unit).dp)
                            .liquidGlassBackdrop("glass_lyrics_dock", (30f * unit).dp, enabled = hasLiveGlass)
                            .liquidGlass(
                                RoundedCornerShape((30f * unit).dp),
                                base = colors.paper,
                                opacity = 0.66f,
                                borderWidth = (1f * unit).dp,
                                liveBackdrop = hasLiveGlass,
                            ),
                    )
                }

                LyricsPlayer(
                    colors = colors,
                    fonts = fonts,
                    unit = unit,
                    density = density,
                    measurer = measurer,
                    contentBottom = contentBottom,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    qualityTag = qualityTag,
                    playbackMode = playbackMode,
                    onSeekTo = onSeekTo,
                    onTogglePlay = onTogglePlay,
                    onPrev = onPrev,
                    onNext = onNext,
                    onCycleMode = onCycleMode,
                    onOpenQueue = onOpenQueue,
                )
            }

            if (sheetOpen) {
                // 面板打开时，118 以下的区域只用于收起面板（Qt：最后登记的命中区优先）。
                Box(
                    modifier = Modifier
                        .offset(y = (LYRICS_SHEET_TOP_MIN * unit).dp)
                        .fillMaxWidth()
                        .height(((pageHeight - LYRICS_SHEET_TOP_MIN) * unit).dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { sheetOpen = false },
                        ),
                )
                LyricsOptionsSheet(
                    colors = colors,
                    fonts = fonts,
                    unit = unit,
                    density = density,
                    pageHeight = pageHeight,
                    hasTimedLyrics = lyrics.lines.isNotEmpty(),
                    lyricOffsetMs = lyricOffsetMs,
                    lyricSourceLabel = lyricSourceLabel,
                    playbackMode = playbackMode,
                    onAdjustOffset = onAdjustOffset,
                    onResetOffset = onResetOffset,
                    onRefetchLyrics = onRefetchLyrics,
                    onCycleLyricSource = onCycleLyricSource,
                    onCycleMode = onCycleMode,
                )
            }
        }
    }
}

/**
 * 横屏宽屏歌词页（原项目 wide lyricsPanel）：透明底露出左侧 3D 场景，
 * 右侧 260..956 面板里放标题 / 关闭 / 大字歌词 / 底部歌词操作；底部通栏播放条由根层绘制。
 */
@Composable
private fun WideLyricsPage(
    stage: WideStage,
    colors: RhineColors,
    fonts: RhineFonts,
    track: MusicTrack?,
    cover: Bitmap?,
    lyrics: LyricDocument,
    showTranslation: Boolean,
    showWordHighlight: Boolean,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    isLoading: Boolean,
    isLiked: Boolean,
    canLike: Boolean,
    qualityTag: String,
    playbackMode: PlaybackMode,
    lyricMessage: String?,
    lyricSourceLabel: String?,
    lyricOffsetMs: Long = 0L,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleLike: () -> Unit,
    likeFailEvents: SharedFlow<Unit>,
    onCycleMode: () -> Unit,
    onOpenQueue: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onRefetchLyrics: () -> Unit,
    onCycleLyricSource: () -> Unit,
    documentKey: Any?,
    drawChrome: Boolean,
) {
    val u = stage.unit
    val W = stage.width
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val x = W * 0.56f
    val usable = W - x - 59f
    // 正文沿用 393 设计稿的歌词排版，按原项目 wide 字号 34（22 → 34）换算出本列 unit。
    val lyricUnit = (34f / 22f) * u
    val viewTop = (360f * u) / lyricUnit
    val viewBottom = (889f * u) / lyricUnit
    val textWidthUnits = ((usable - 24f) * u) / lyricUnit
    val titleStyle = LyricsTextStyle(fonts.bold, LYRICS_LINE_SIZE, lyricUnit, density, LYRICS_LINE_HEIGHT)
    val translationStyle = LyricsTextStyle(fonts.regular, LYRICS_TRANS_SIZE, lyricUnit, density, LYRICS_TRANS_HEIGHT)
    val textWidthPx = with(density) { (textWidthUnits * lyricUnit).dp.toPx() }.toInt()
    val rows = remember(lyrics, textWidthPx, titleStyle, translationStyle, showTranslation) {
        LyricsBuildRows(measurer, lyrics, textWidthPx, titleStyle, translationStyle, showTranslation, density)
    }
    val contentHeight = rows.fold(0f) { acc, row -> acc + row.stride }
    val maximum = max(0f, contentHeight - (viewBottom - viewTop) + 60f)
    val renderPositionMs = rememberSmoothLyricsPositionMs(positionMs, durationMs, isPlaying, isLoading)
    val activeIndex = remember(lyrics, renderPositionMs) {
        val index = lyrics.lines.indexOfLast { it.timeMs <= renderPositionMs }
        if (index < 0) 0 else index
    }
    var sheetOpen by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(true) }
    var manualScroll by remember { mutableFloatStateOf(0f) }
    val followScroll = remember { Animatable(0f) }
    LaunchedEffect(documentKey, track?.cacheKey) {
        follow = true
        manualScroll = 0f
        followScroll.snapTo(0f)
    }
    LaunchedEffect(activeIndex, follow, rows, maximum) {
        if (!follow || rows.isEmpty()) return@LaunchedEffect
        val target = rows[activeIndex.coerceIn(0, rows.lastIndex)].top
        followScroll.animateTo(
            targetValue = target.coerceIn(0f, maximum),
            animationSpec = tween(LYRICS_FOLLOW_MS, easing = LyricsReelEasing),
        )
    }
    val scroll = if (follow) followScroll.value else manualScroll
    fun dragBody(deltaPx: Float) {
        if (lyricUnit <= 0f || density.density <= 0f) return
        val deltaUnits = (deltaPx / density.density) / lyricUnit
        val current = if (follow) followScroll.value else manualScroll
        follow = false
        manualScroll = (current - deltaUnits).coerceIn(0f, maximum)
    }
    val sheetActions = buildList {
        add("歌词提前 0.2s" to { onAdjustOffset(-200L) })
        add("歌词延后 0.2s" to { onAdjustOffset(200L) })
        add("重置歌词偏移" to { onResetOffset() })
        add("重新查找歌词" to { onRefetchLyrics() })
        if (lyricSourceLabel != null) {
            add("歌词来源" to { onCycleLyricSource() })
        }
        add("模式：" + playbackMode.label to { onCycleMode() })
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // 右侧歌词面板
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
        WideText(
            text = track?.title.orEmpty().ifBlank { "未在播放" },
            x = x,
            y = 278f,
            size = 20f,
            color = colors.ink,
            fonts = fonts,
            u = u,
            family = fonts.demibold,
            width = usable - 85f,
        )
        WideText(
            text = track?.artist.orEmpty(),
            x = x,
            y = 310f,
            size = 13f,
            color = colors.muted,
            fonts = fonts,
            u = u,
            width = usable - 85f,
        )
        WideActionButton(
            label = "关闭",
            x = x + usable - 60f,
            y = 278f,
            w = 60f,
            h = 40f,
            colors = colors,
            fonts = fonts,
            u = u,
            size = 13f,
            centered = true,
            onClick = onClose,
        )
        if (lyrics.lines.isNotEmpty()) {
            WideActionButton(
                label = "歌词偏移 ⌃",
                x = x,
                y = 914f,
                w = 144f,
                h = 32f,
                colors = colors,
                fonts = fonts,
                u = u,
                size = 13f,
                centered = true,
                onClick = { sheetOpen = !sheetOpen },
            )
        }
        WideActionButton(
            label = "回到当前句",
            x = x + usable - 125f,
            y = 914f,
            w = 125f,
            h = 32f,
            colors = colors,
            fonts = fonts,
            u = u,
            size = 13f,
            centered = true,
            onClick = {
                follow = true
                manualScroll = 0f
            },
        )
        if (lyrics.lines.isEmpty() && lyricMessage != null) {
            WideActionButton(
                label = "重新查找歌词 ↗",
                x = x,
                y = 909f,
                w = 170f,
                h = 36f,
                colors = colors,
                fonts = fonts,
                u = u,
                size = 14f,
                centered = true,
                onClick = onRefetchLyrics,
            )
        }
        // 歌词滚动区（占满右列高度，LyricsBody 用自身坐标系定位到 360..889）
        Box(
            modifier = Modifier
                .offset((x * u).dp, 0.dp)
                .size((usable * u).dp, (1080f * u).dp),
        ) {
            LyricsBody(
                colors = colors,
                fonts = fonts,
                unit = lyricUnit,
                density = density,
                measurer = measurer,
                contentBottom = viewBottom,
                viewTop = viewTop,
                textLeft = 0f,
                textWidth = textWidthUnits,
                document = lyrics,
                rows = rows,
                activeIndex = activeIndex,
                scroll = scroll,
                maximum = maximum,
                showWordHighlight = showWordHighlight,
                positionMs = renderPositionMs,
                lyricMessage = lyricMessage,
                sheetOpen = sheetOpen,
                onSeekTo = onSeekTo,
                onRefetchLyrics = onRefetchLyrics,
                onDrag = { delta -> dragBody(delta) },
                onRelease = {},
            )
            if (sheetOpen) {
                val sheetUnit = (usable * u) / LYRICS_DESIGN_WIDTH
                val sheetPageHeight = (1080f * u) / sheetUnit
                val sheetTop = max(LYRICS_SHEET_TOP_MIN, sheetPageHeight - LYRICS_BOTTOM_INSET - LYRICS_SHEET_BLOCK)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((sheetTop * sheetUnit).dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { sheetOpen = false },
                        ),
                )
                LyricsOptionsSheet(
                    colors = colors,
                    fonts = fonts,
                    unit = sheetUnit,
                    density = density,
                    pageHeight = sheetPageHeight,
                    hasTimedLyrics = lyrics.lines.isNotEmpty(),
                    lyricOffsetMs = lyricOffsetMs,
                    lyricSourceLabel = lyricSourceLabel,
                    playbackMode = playbackMode,
                    onAdjustOffset = onAdjustOffset,
                    onResetOffset = onResetOffset,
                    onRefetchLyrics = onRefetchLyrics,
                    onCycleLyricSource = onCycleLyricSource,
                    onCycleMode = onCycleMode,
                )
            }
        }
        if (drawChrome) {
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
        }
        // 左侧（3D 区）：返回与档案提示
        WideFlatButton("← 返回资料库", 59f, 211f, 360f, 54f, 20f, colors, fonts, u, onClick = onClose)
        WideText(track?.id ?: "—", 60f, 845f, 37f, colors.ink, fonts, u, width = 330f)
        WideText("MUSIC DATABASE", 60f, 893f, 10f, colors.muted, fonts, u, tracking = 0.6f)
        WideText("LYRICS / 歌词", 60f, 917f, 10f, colors.muted, fonts, u, tracking = 0.6f)
    }
}

/* ===================================================================================
 *  顶部：收起箭头、拖拽把手、封面、标题、喜欢、更多
 * =================================================================================== */

@Composable
private fun LyricsHeader(
    colors: RhineColors,
    fonts: RhineFonts,
    unit: Float,
    density: Density,
    measurer: TextMeasurer,
    track: MusicTrack?,
    cover: Bitmap?,
    isLiked: Boolean,
    canLike: Boolean,
    likeFailEvents: SharedFlow<Unit>,
    onClose: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleSheet: () -> Unit,
    onDrag: (Float) -> Unit,
    onRelease: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height((LYRICS_VIEW_TOP * unit).dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { onRelease() },
                    onDragCancel = { onRelease() },
                    onVerticalDrag = { _, dragAmount -> onDrag(dragAmount) },
                )
            },
    ) {
        LyricsChevronDownIcon(
            color = colors.muted,
            iconSize = (18f * unit).dp,
            modifier = Modifier.offset((20f * unit).dp, (56f * unit).dp),
        )
        LyricsHit(unit, 12f, 48f, 44f, 44f, onClose)

        Box(
            modifier = Modifier
                .offset((176f * unit).dp, (62f * unit).dp)
                .size((41f * unit).dp, (4f * unit).dp)
                .background(colors.line),
        )
        LyricsHit(unit, 120f, 44f, 153f, 36f, onClose)

        val coverModifier = Modifier
            .offset((20f * unit).dp, (86f * unit).dp)
            .size((56f * unit).dp)
        if (cover != null) {
            Image(
                bitmap = cover.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = coverModifier,
            )
        } else {
            Box(
                modifier = coverModifier
                    .background(colors.raised)
                    .border((1f * unit).dp, colors.line),
            )
        }

        Text(
            text = track?.title.orEmpty(),
            style = LyricsTextStyle(fonts.demibold, 17f, unit, density, 17f),
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset((88f * unit).dp, (90f * unit).dp)
                .width((208f * unit).dp),
        )
        Text(
            text = track?.artist.orEmpty(),
            style = LyricsTextStyle(fonts.regular, 11f, unit, density, 11f),
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset((88f * unit).dp, (114f * unit).dp)
                .width((208f * unit).dp),
        )

        // 失败反馈：图标闪红 + 横向抖动一下，不弹文字。
        val likeShake = remember { Animatable(0f) }
        val likeFlash = remember { Animatable(0f) }
        LaunchedEffect(likeFailEvents) {
            likeFailEvents.collect {
            likeShake.snapTo(0f)
            likeFlash.snapTo(1f)
            // 必须用 coroutineScope 等子协程跑完：直接 launch 的话 block 一返回，
            // 父协程完成会把两个动画协程立刻取消，图标就完全没反应。
            coroutineScope {
            launch {
                likeShake.animateTo(
                    0f,
                    keyframes {
                        durationMillis = 360
                        0f at 0
                        -5f at 45
                        5f at 90
                        -4f at 135
                        4f at 180
                        -2f at 225
                        2f at 270
                        0f at 360
                    },
                )
            }
            launch {
                likeFlash.animateTo(
                    0f,
                    keyframes {
                        durationMillis = 620
                        1f at 0
                        0.1f at 100
                        1f at 200
                        0.1f at 300
                        1f at 400
                        0f at 620
                    },
                )
            }
            }
            }
        }
        LyricsHeartIcon(
            color = lerp(if (isLiked) colors.ink else colors.muted, RhineLikeFailRed, likeFlash.value),
            filled = isLiked,
            iconSize = (20f * unit).dp,
            modifier = Modifier.offset(((310f + likeShake.value) * unit).dp, (98f * unit).dp),
        )
        if (canLike) {
            LyricsHit(unit, 298f, 86f, 44f, 44f, onToggleLike)
        }

        LyricsMoreIcon(
            color = colors.ink,
            iconSize = (20f * unit).dp,
            modifier = Modifier.offset((352f * unit).dp, (98f * unit).dp),
        )
        LyricsHit(unit, 340f, 86f, 44f, 44f, onToggleSheet)
    }
}

/* ===================================================================================
 *  歌词区：换行排版、跟随滚动、逐字高亮、点击定位
 * =================================================================================== */

@Composable
private fun LyricsBody(
    colors: RhineColors,
    fonts: RhineFonts,
    unit: Float,
    density: Density,
    measurer: TextMeasurer,
    contentBottom: Float,
    viewTop: Float = LYRICS_VIEW_TOP,
    textLeft: Float = LYRICS_TEXT_LEFT,
    textWidth: Float = LYRICS_TEXT_WIDTH,
    document: LyricDocument,
    rows: List<LyricsRowLayout>,
    activeIndex: Int,
    scroll: Float,
    maximum: Float,
    showWordHighlight: Boolean,
    positionMs: Long,
    lyricMessage: String?,
    sheetOpen: Boolean,
    onSeekTo: (Long) -> Unit,
    onRefetchLyrics: () -> Unit,
    onDrag: (Float) -> Unit,
    onRelease: () -> Unit,
) {
    val viewBottom = contentBottom
    val titleStyle = LyricsTextStyle(fonts.bold, LYRICS_LINE_SIZE, unit, density, LYRICS_LINE_HEIGHT)
    val translationStyle = LyricsTextStyle(fonts.regular, LYRICS_TRANS_SIZE, unit, density, LYRICS_TRANS_HEIGHT)
    val messageStyle = LyricsTextStyle(fonts.regular, 15f, unit, density, 15f)
    val textWidthPx = with(density) { (textWidth * unit).dp.toPx() }.toInt()

    Box(
        modifier = Modifier
            .offset(y = (viewTop * unit).dp)
            .fillMaxWidth()
            .height(((viewBottom - viewTop) * unit).dp)
            .clipToBounds()
            .pointerInput(document, sheetOpen, maximum) {
                detectVerticalDragGestures(
                    onDragEnd = { onRelease() },
                    onDragCancel = { onRelease() },
                    onVerticalDrag = { _, dragAmount -> onDrag(dragAmount) },
                )
            },
    ) {
        if (document.lines.isEmpty()) {
            val message = lyricMessage ?: "播放歌曲后显示歌词"
            val ranges = LyricsWrapRanges(
                measurer = measurer,
                text = message,
                style = messageStyle,
                constraints = Constraints(maxWidth = textWidthPx),
                density = density,
            )
            var y = viewTop - scroll + 24f
            for (range in ranges) {
                if (y + 24f >= viewTop && y <= viewBottom) {
                    Text(
                        text = message.substring(range.first, range.last + 1),
                        style = messageStyle,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.offset(
                            (textLeft * unit).dp,
                            ((y - viewTop) * unit).dp,
                        ),
                    )
                }
                y += 26f
            }
            if (lyricMessage != null) {
                LyricsButton(
                    colors = colors,
                    fonts = fonts,
                    unit = unit,
                    density = density,
                    label = "重新查找歌词",
                    left = textLeft,
                    top = viewBottom - 52f - viewTop,
                    width = textWidth,
                    height = 42f,
                    onClick = onRefetchLyrics,
                )
            }
            return@Box
        }

        for ((index, row) in rows.withIndex()) {
            val y = viewTop + row.top - scroll + LYRICS_FOCUS_OFFSET
            val height = row.height
            if (y + height < viewTop - 12f || y > viewBottom + 12f) {
                continue
            }
            val edge = min(
                min((y + height - viewTop) / LYRICS_EDGE_FADE, (viewBottom - y) / LYRICS_EDGE_FADE),
                1f,
            ).coerceAtLeast(0f)
            val isActive = index == activeIndex
            val rowAlpha = (if (isActive) 1f else 0.28f) * edge
            val textColor = colors.ink.copy(alpha = rowAlpha)
            val translationColor = colors.ink.copy(alpha = rowAlpha * 0.65f)

            val line: LyricLine? = document.lines.getOrNull(index)
            val original = line?.text?.ifEmpty { "•••" } ?: "•••"
            val translation = line?.translation.orEmpty()
            val effectiveWords = remember(line, isActive, showWordHighlight) {
                if (isActive && showWordHighlight && line != null && line.text.isNotBlank()) {
                    line.words.ifEmpty { synthesizeFallbackWords(line) }
                } else {
                    emptyList()
                }
            }
            val wordRanges = remember(original, effectiveWords) {
                if (effectiveWords.isEmpty()) emptyList() else LyricsWordRanges(original, effectiveWords)
            }

            for ((lineIndex, range) in row.textRanges.withIndex()) {
                val text = original.substring(range.first, range.last + 1)
                val annotated = if (wordRanges.isEmpty()) {
                    AnnotatedString(text)
                } else {
                    buildAnnotatedString {
                        append(text)
                        for (word in wordRanges) {
                            val start = max(word.range.first, range.first) - range.first
                            val end = min(word.range.last + 1, range.last + 1) - range.first
                            if (end > start) {
                                val wordLen = max(1, word.range.last - word.range.first + 1)
                                var runStart = start
                                var runProgress = charHighlightFraction(
                                    positionMs = positionMs,
                                    wordStartMs = word.word.startMs,
                                    wordEndMs = word.word.endMs,
                                    charIndexInWord = (range.first + start) - word.range.first,
                                    wordCharCount = wordLen,
                                )
                                for (idx in (start + 1) until end) {
                                    val p = charHighlightFraction(
                                        positionMs = positionMs,
                                        wordStartMs = word.word.startMs,
                                        wordEndMs = word.word.endMs,
                                        charIndexInWord = (range.first + idx) - word.range.first,
                                        wordCharCount = wordLen,
                                    )
                                    if (kotlin.math.abs(p - runProgress) > 0.01f) {
                                        addStyle(
                                            SpanStyle(color = colors.ink.copy(alpha = rowAlpha * (0.28f + 0.72f * runProgress))),
                                            runStart,
                                            idx,
                                        )
                                        runStart = idx
                                        runProgress = p
                                    }
                                }
                                addStyle(
                                    SpanStyle(color = colors.ink.copy(alpha = rowAlpha * (0.28f + 0.72f * runProgress))),
                                    runStart,
                                    end,
                                )
                            }
                        }
                    }
                }
                Text(
                    text = annotated,
                    style = titleStyle,
                    color = if (wordRanges.isNotEmpty()) colors.ink.copy(alpha = rowAlpha * 0.28f) else textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.offset(
                        (textLeft * unit).dp,
                        ((y + lineIndex * LYRICS_LINE_HEIGHT - viewTop) * unit).dp,
                    ),
                )
            }

            for ((lineIndex, range) in row.translationRanges.withIndex()) {
                Text(
                    text = translation.substring(range.first, range.last + 1),
                    style = translationStyle,
                    color = translationColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.offset(
                        (textLeft * unit).dp,
                        ((y + row.textRows * LYRICS_LINE_HEIGHT + lineIndex * LYRICS_TRANS_HEIGHT - viewTop) * unit).dp,
                    ),
                )
            }

            if (!sheetOpen && line != null) {
                val hitTop = max(viewTop, y - 7f)
                val hitBottom = min(viewBottom, y + height + 14f)
                if (hitBottom - hitTop > 8f) {
                    LyricsHit(unit, textLeft - 8f, hitTop - viewTop, textWidth + 16f, hitBottom - hitTop) {
                        onSeekTo(line.timeMs)
                    }
                }
            }
        }
    }
}

/* ===================================================================================
 *  底部播放区：进度、传输、工具行
 * =================================================================================== */

@Composable
private fun LyricsPlayer(
    colors: RhineColors,
    fonts: RhineFonts,
    unit: Float,
    density: Density,
    measurer: TextMeasurer,
    contentBottom: Float,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    isLoading: Boolean,
    qualityTag: String,
    playbackMode: PlaybackMode,
    onSeekTo: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCycleMode: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val progressY = contentBottom + 34f
    val transportY = contentBottom + 84f
    val utilityY = contentBottom + 148f
    var scrubbingFraction by remember { mutableStateOf<Float?>(null) }
    val fraction = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayFraction = scrubbingFraction ?: fraction
    val displayPosMs = if (scrubbingFraction != null && durationMs > 0L) {
        (scrubbingFraction!! * durationMs.toFloat()).toLong().coerceIn(0L, durationMs)
    } else {
        positionMs
    }

    // 进度条：底轨、已播放段、游标指示器与刻度（支持点按与横向拖动）。
    Canvas(
        modifier = Modifier
            .offset((20f * unit).dp, ((progressY - 4f) * unit).dp)
            .size((353f * unit).dp, (16f * unit).dp),
    ) {
        val k = size.width / LYRICS_TEXT_WIDTH
        val isScrubbing = scrubbingFraction != null
        val trackH = (if (isScrubbing) 3.5f else 2.5f) * k
        val trackTop = 4f * k
        val trackCenterY = trackTop + trackH / 2f
        val headX = size.width * displayFraction
        drawRect(color = colors.line, topLeft = Offset(0f, trackTop), size = Size(size.width, trackH))
        drawRect(
            color = colors.amber,
            topLeft = Offset(0f, trackTop),
            size = Size(headX, trackH),
        )
        val thumbW = (if (isScrubbing) 3.6f else 2.8f) * k
        val thumbH = (if (isScrubbing) 11f else 8.5f) * k
        drawRect(
            color = colors.ink,
            topLeft = Offset((headX - thumbW / 2f).coerceIn(0f, size.width - thumbW), trackCenterY - thumbH / 2f),
            size = Size(thumbW, thumbH),
        )
        for (tick in 0..20) {
            val tickHeight = if (tick % 5 == 0) 6f else 3f
            drawRect(
                color = colors.line,
                topLeft = Offset(tick * 17.6f * k, 9f * k),
                size = Size(0.6f * k, tickHeight * k),
            )
        }
    }
    Box(
        modifier = Modifier
            .offset((20f * unit).dp, ((progressY - 18f) * unit).dp)
            .size((353f * unit).dp, (40f * unit).dp)
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0L && size.width > 0) {
                        val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onSeekTo((durationMs * ratio).toLong())
                    }
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (durationMs > 0L && size.width > 0) {
                            scrubbingFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        }
                    },
                    onDragEnd = {
                        val f = scrubbingFraction
                        scrubbingFraction = null
                        if (f != null && durationMs > 0L) {
                            onSeekTo((durationMs * f).toLong())
                        }
                    },
                    onDragCancel = {
                        scrubbingFraction = null
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        if (durationMs > 0L && size.width > 0) {
                            scrubbingFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        }
                    },
                )
            },
    )

    Text(
        text = LyricsStamp(displayPosMs),
        style = LyricsTextStyle(fonts.regular, 10f, unit, density, 10f),
        color = colors.muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.offset((20f * unit).dp, ((progressY + 10f) * unit).dp),
    )
    LyricsRightText(
        text = if (durationMs > 0L) "-" + LyricsStamp((durationMs - displayPosMs).coerceAtLeast(0L)) else "暂无",
        right = 373f,
        top = progressY + 10f,
        size = 10f,
        color = colors.muted,
        family = fonts.regular,
        unit = unit,
        measurer = measurer,
        density = density,
    )

    val badgeText = rhineQualityBadge(qualityTag)
    if (badgeText.isNotEmpty()) {
        val badgeStyle = LyricsTextStyle(fonts.regular, 9f, unit, density, 9f)
        val badgeWidth = LyricsMeasureWidth(measurer, badgeText, badgeStyle, density, unit) + 24f
        Box(
            modifier = Modifier
                .offset(((196.5f - badgeWidth / 2f) * unit).dp, ((progressY + 6f) * unit).dp)
                .size((badgeWidth * unit).dp, (17f * unit).dp)
                .background(colors.raised),
        )
        LyricsCenteredText(
            text = badgeText,
            cx = 196.5f,
            cy = progressY + 14.5f,
            size = 9f,
            color = colors.muted,
            family = fonts.regular,
            unit = unit,
            measurer = measurer,
            density = density,
        )
    }

    // 传输行
    RhineSkipIcon(
        color = colors.ink,
        isNext = false,
        size = (26f * unit).dp,
        strokeWidth = (1.6f * unit).dp,
        modifier = Modifier.offset((99f * unit).dp, ((transportY + 2f) * unit).dp),
    )
    LyricsHit(unit, 89f, transportY - 10f, 44f, 44f, onPrev)

    val centerModifier = Modifier.offset((176.5f * unit).dp, ((transportY - 4f) * unit).dp)
    when {
        isLoading -> LyricsMoreIcon(colors.ink, (40f * unit).dp, centerModifier)
        isPlaying -> RhinePauseIcon(
            color = colors.ink,
            size = (40f * unit).dp,
            barWidth = (2.5f * unit).dp,
            modifier = centerModifier,
        )
        else -> RhineTriangleIcon(
            color = colors.ink,
            filled = false,
            size = (40f * unit).dp,
            strokeWidth = (2.5f * unit).dp,
            modifier = centerModifier,
        )
    }
    LyricsHit(unit, 164f, transportY - 16f, 64f, 64f, onTogglePlay)

    RhineSkipIcon(
        color = colors.ink,
        isNext = true,
        size = (26f * unit).dp,
        strokeWidth = (1.6f * unit).dp,
        modifier = Modifier.offset((264.5f * unit).dp, ((transportY + 2f) * unit).dp),
    )
    LyricsHit(unit, 255f, transportY - 10f, 44f, 44f, onNext)

    // 工具行：歌词入口（Qt 已处于歌词模式，保持无动作）、播放模式、播放队列。
    LyricsCenteredText(
        text = "词",
        cx = 114f,
        cy = utilityY + 10f,
        size = 18f,
        color = colors.ink,
        family = fonts.demibold,
        unit = unit,
        measurer = measurer,
        density = density,
    )
    val modeModifier = Modifier.offset((186.5f * unit).dp, (utilityY * unit).dp)
    when (playbackMode) {
        PlaybackMode.SHUFFLE -> RhineShuffleIcon(colors.ink, (20f * unit).dp, modeModifier)
        PlaybackMode.ORDER -> RhineArrowRightIcon(
            color = colors.ink,
            size = (20f * unit).dp,
            strokeWidth = (1.6f * unit).dp,
            modifier = modeModifier,
        )
        else -> RhineRepeatIcon(colors.ink, (20f * unit).dp, modeModifier)
    }
    if (playbackMode == PlaybackMode.LOOP_ONE) {
        LyricsCenteredText(
            text = "1",
            cx = 196.5f,
            cy = utilityY + 10f,
            size = 8f,
            color = colors.ink,
            family = fonts.bold,
            unit = unit,
            measurer = measurer,
            density = density,
        )
    }
    LyricsHit(unit, 174.5f, utilityY - 12f, 44f, 44f, onCycleMode)

    RhineQueueIcon(
        color = colors.ink,
        size = (20f * unit).dp,
        strokeWidth = (1.6f * unit).dp,
        modifier = Modifier.offset((271f * unit).dp, (utilityY * unit).dp),
    )
    LyricsHit(unit, 259f, utilityY - 12f, 44f, 44f, onOpenQueue)
}

/* ===================================================================================
 *  操作面板
 * =================================================================================== */

@Composable
private fun LyricsOptionsSheet(
    colors: RhineColors,
    fonts: RhineFonts,
    unit: Float,
    density: Density,
    pageHeight: Float,
    hasTimedLyrics: Boolean,
    lyricOffsetMs: Long,
    lyricSourceLabel: String?,
    playbackMode: PlaybackMode,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onRefetchLyrics: () -> Unit,
    onCycleLyricSource: () -> Unit,
    onCycleMode: () -> Unit,
) {
    // 对齐上游 499d13a：分开显示「歌词偏移」与「歌词来源」，按实际内容动态算高度。
    val blockHeight = 56f + (if (hasTimedLyrics) 92f else 0f) + 92f + 60f
    val sheetTop = max(LYRICS_SHEET_TOP_MIN, pageHeight - LYRICS_BOTTOM_INSET - blockHeight)
    Box(modifier = Modifier.fillMaxSize()) {
        val sheetModifier = Modifier
            .offset(y = (sheetTop * unit).dp)
            .fillMaxWidth()
            .height(((pageHeight - sheetTop) * unit).dp)
            .then(
                if (colors.isGlass) {
                    Modifier.liquidGlass(
                        RoundedCornerShape(topStart = (24f * unit).dp, topEnd = (24f * unit).dp),
                        base = colors.paper,
                        opacity = 0.86f,
                        borderWidth = (1f * unit).dp,
                    )
                } else {
                    Modifier.background(colors.surface)
                },
            )
        Box(modifier = sheetModifier)
        Box(
            modifier = Modifier
                .offset((20f * unit).dp, (sheetTop * unit).dp)
                .size((353f * unit).dp, (1f * unit).dp)
                .background(colors.line),
        )
        Text(
            text = "歌词操作",
            style = LyricsTextStyle(fonts.demibold, 18f, unit, density, 18f),
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset((20f * unit).dp, ((sheetTop + 18f) * unit).dp)
                .width((300f * unit).dp),
        )
        var y = sheetTop + 56f
        if (hasTimedLyrics) {
            val valueText = when {
                lyricOffsetMs < 0L -> "已提前 %.1f s".format(kotlin.math.abs(lyricOffsetMs) / 1000f)
                lyricOffsetMs > 0L -> "已延后 %.1f s".format(lyricOffsetMs / 1000f)
                else -> "0.0 s"
            }
            Text(
                text = "歌词偏移",
                style = LyricsTextStyle(fonts.demibold, 14f, unit, density, 14f),
                color = colors.ink,
                modifier = Modifier.offset((20f * unit).dp, (y * unit).dp),
            )
            Text(
                text = valueText,
                style = LyricsTextStyle(fonts.regular, 12.5f, unit, density, 12.5f),
                color = colors.muted,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .offset((193f * unit).dp, (y * unit).dp)
                    .width((180f * unit).dp),
            )
            LyricsButton(colors, fonts, unit, density, "提前 0.2 s", 20f, y + 28f, 124f, 44f) {
                onAdjustOffset(-200L)
            }
            LyricsButton(colors, fonts, unit, density, "延后 0.2 s", 153f, y + 28f, 124f, 44f) {
                onAdjustOffset(200L)
            }
            LyricsButton(colors, fonts, unit, density, "重置", 286f, y + 28f, 87f, 44f, onResetOffset)
            y += 92f
        }
        Text(
            text = "歌词来源",
            style = LyricsTextStyle(fonts.demibold, 14f, unit, density, 14f),
            color = colors.ink,
            modifier = Modifier.offset((20f * unit).dp, (y * unit).dp),
        )
        if (!lyricSourceLabel.isNullOrBlank()) {
            Text(
                text = lyricSourceLabel,
                style = LyricsTextStyle(fonts.regular, 11.5f, unit, density, 11.5f),
                color = colors.amber,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .offset((150f * unit).dp, (y * unit).dp)
                    .width((223f * unit).dp),
            )
        }
        if (lyricSourceLabel != null) {
            LyricsButton(colors, fonts, unit, density, "切换歌词来源", 20f, y + 28f, 172f, 44f, onCycleLyricSource)
            LyricsButton(colors, fonts, unit, density, "重新查找歌词", 201f, y + 28f, 172f, 44f, onRefetchLyrics)
        } else {
            LyricsButton(colors, fonts, unit, density, "重新查找歌词", 20f, y + 28f, 353f, 44f, onRefetchLyrics)
        }
        y += 92f
        LyricsButton(
            colors = colors,
            fonts = fonts,
            unit = unit,
            density = density,
            label = "模式：" + playbackMode.label,
            left = 20f,
            top = y,
            width = 353f,
            height = 44f,
            onClick = onCycleMode,
        )
    }
}

/* ===================================================================================
 *  基础组件与排版工具
 * =================================================================================== */

/** Qt 风格按钮：surface 底 + line 描边 + 左对齐文字。 */
@Composable
private fun LyricsButton(
    colors: RhineColors,
    fonts: RhineFonts,
    unit: Float,
    density: Density,
    label: String,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .offset((left * unit).dp, (top * unit).dp)
            .size((width * unit).dp, (height * unit).dp)
            .then(
                if (colors.isGlass) {
                    Modifier.liquidGlass(
                        RoundedCornerShape((height * unit / 2f).dp),
                        base = colors.paper,
                        opacity = 0.52f,
                        borderWidth = (0.8f * unit).dp,
                    )
                } else {
                    val shape = RoundedCornerShape((10f * unit).dp)
                    Modifier
                        .clip(shape)
                        .background(colors.surface, shape)
                        .border((0.7f * unit).dp, colors.line, shape)
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Text(
            text = label,
            style = LyricsTextStyle(fonts.regular, 13f, unit, density, 13f),
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset((12f * unit).dp, (((height - 13f) / 2f - 1f) * unit).dp)
                .width(((width - 24f) * unit).dp),
        )
    }
}

/** 命中区：与 Qt 的 hit 矩形一一对应。 */
@Composable
private fun LyricsHit(
    unit: Float,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .offset((left * unit).dp, (top * unit).dp)
            .size((width * unit).dp, (height * unit).dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    )
}

/** 文本样式：设计稿字号乘 unit，并按要求忽略系统字体缩放。 */
private fun LyricsTextStyle(
    family: FontFamily,
    size: Float,
    unit: Float,
    density: Density,
    lineHeight: Float,
): TextStyle = TextStyle(
    fontFamily = family,
    fontSize = with(density) { (size * unit).dp.toSp() },
    lineHeight = with(density) { (lineHeight * unit).dp.toSp() },
)

/** 右对齐文本：右边缘固定在 right。 */
@Composable
private fun LyricsRightText(
    text: String,
    right: Float,
    top: Float,
    size: Float,
    color: Color,
    family: FontFamily,
    unit: Float,
    measurer: TextMeasurer,
    density: Density,
) {
    val style = LyricsTextStyle(family, size, unit, density, size)
    val width = LyricsMeasureWidth(measurer, text, style, density, unit)
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .offset(((right - width) * unit).dp, (top * unit).dp)
            .width((width * unit).dp),
    )
}

/** 居中文本：中心点固定在 (cx, cy)。 */
@Composable
private fun LyricsCenteredText(
    text: String,
    cx: Float,
    cy: Float,
    size: Float,
    color: Color,
    family: FontFamily,
    unit: Float,
    measurer: TextMeasurer,
    density: Density,
) {
    val style = LyricsTextStyle(family, size, unit, density, size)
    val measured = measurer.measure(text = text, style = style, density = density)
    val width = measured.size.width / density.density / unit
    val height = measured.size.height / density.density / unit
    Text(
        text = text,
        style = style,
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .offset(((cx - width / 2f) * unit).dp, ((cy - height / 2f) * unit).dp)
            .width((width * unit).dp),
    )
}

/** 文本宽度（设计稿单位）。 */
private fun LyricsMeasureWidth(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    density: Density,
    unit: Float,
): Float {
    if (text.isEmpty()) {
        return 0f
    }
    val measured = measurer.measure(text = text, style = style, density = density)
    return measured.size.width / density.density / unit
}

/** 按设计宽度换行，返回每行在原文中的字符区间。 */
private fun LyricsWrapRanges(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    constraints: Constraints,
    density: Density,
): List<IntRange> {
    if (text.isEmpty()) {
        return listOf(0..0)
    }
    val result = measurer.measure(
        text = text,
        style = style,
        constraints = constraints,
        density = density,
    )
    return List(result.lineCount) { index ->
        // 末尾空行的 start 会等于 text.length，不夹住的话 substring(len, len + 1) 会越界。
        val start = result.getLineStart(index).coerceIn(0, text.length)
        val end = result.getLineEnd(index).coerceIn(start, text.length)
        if (end > start) start until end else start until min(start + 1, text.length)
    }
}

/** 排版缓存：文档或宽度变化时重新换行。 */
private fun LyricsBuildRows(
    measurer: TextMeasurer,
    document: LyricDocument,
    textWidthPx: Int,
    titleStyle: TextStyle,
    translationStyle: TextStyle,
    showTranslation: Boolean,
    density: Density,
): List<LyricsRowLayout> {
    if (document.lines.isEmpty()) {
        return emptyList()
    }
    val constraints = Constraints(maxWidth = textWidthPx)
    val rows = ArrayList<LyricsRowLayout>(document.lines.size)
    var top = 0f
    for (line in document.lines) {
        val original = if (line.text.isEmpty()) "•••" else line.text
        val textRanges = LyricsWrapRanges(measurer, original, titleStyle, constraints, density)
        val translationRanges = if (showTranslation && line.translation.isNotEmpty()) {
            LyricsWrapRanges(measurer, line.translation, translationStyle, constraints, density)
        } else {
            emptyList()
        }
        rows += LyricsRowLayout(top, textRanges, translationRanges)
        top += max(1, textRanges.size) * LYRICS_LINE_HEIGHT +
            translationRanges.size * LYRICS_TRANS_HEIGHT +
            LYRICS_ROW_GAP
    }
    return rows
}

/** 60fps 帧时钟插值：在宿主轮询间隔之间平滑推进逐字高亮进度。 */
@Composable
private fun rememberSmoothLyricsPositionMs(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    isLoading: Boolean,
): Long {
    var displayMs by remember { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs, durationMs, isPlaying, isLoading) {
        displayMs = positionMs
        if (!isPlaying || isLoading) return@LaunchedEffect
        val maxCap = min(
            if (durationMs > 0L) durationMs else Long.MAX_VALUE,
            positionMs + 320L,
        )
        var startNanos = -1L
        while (true) {
            withFrameNanos { nowNanos ->
                if (startNanos < 0L) startNanos = nowNanos
                val elapsedMs = ((nowNanos - startNanos) / 1_000_000L).coerceAtLeast(0L)
                displayMs = min(maxCap, positionMs + elapsedMs)
            }
        }
    }
    return displayMs
}

/**
 * 为纯 LRC 歌词估算句内逐字推进时间轴，让无逐字数据的曲目也能平滑扫亮。
 */
internal fun synthesizeFallbackWords(line: LyricLine): List<WordSpan> {
    val text = line.text
    if (text.isBlank()) return emptyList()
    val rawSpan = if (line.endMs > line.timeMs) line.endMs - line.timeMs else 4000L
    val tokens = ArrayList<Pair<String, Double>>()
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        when {
            ch.isWhitespace() -> {
                val start = i
                while (i < text.length && text[i].isWhitespace()) i++
                tokens += text.substring(start, i) to 0.25
            }
            ch.code in 0x30..0x39 || ch.code in 0x41..0x5A || ch.code in 0x61..0x7A || ch == '\'' -> {
                val start = i
                while (i < text.length && (text[i].code in 0x30..0x39 || text[i].code in 0x41..0x5A || text[i].code in 0x61..0x7A || text[i] == '\'')) i++
                val word = text.substring(start, i)
                val weight = (0.55 + word.length * 0.22).coerceAtMost(2.4)
                tokens += word to weight
            }
            ch.isLetterOrDigit() -> {
                tokens += ch.toString() to 1.0
                i++
            }
            else -> {
                tokens += ch.toString() to 0.25
                i++
            }
        }
    }
    if (tokens.isEmpty()) return emptyList()
    val totalWeight = tokens.sumOf { it.second }.coerceAtLeast(0.25)
    val estimatedCap = (totalWeight * 360.0).toLong().coerceIn(1200L, 9000L)
    val sweepMs = minOf((rawSpan * 0.88).toLong().coerceAtLeast(600L), estimatedCap)
    var accWeight = 0.0
    var prevMs = line.timeMs
    return tokens.mapIndexed { idx, (tok, weight) ->
        accWeight += weight
        val endMs = if (idx == tokens.lastIndex) {
            line.timeMs + sweepMs
        } else {
            (line.timeMs + (sweepMs * (accWeight / totalWeight)).toLong()).coerceAtLeast(prevMs)
        }
        val span = WordSpan(startMs = prevMs, endMs = endMs, text = tok)
        prevMs = endMs
        span
    }
}

/** 计算单个字符在逐字时间窗内的平滑高亮进度（0f..1f）。 */
internal fun charHighlightFraction(
    positionMs: Long,
    wordStartMs: Long,
    wordEndMs: Long,
    charIndexInWord: Int,
    wordCharCount: Int,
): Float {
    if (wordEndMs <= wordStartMs) {
        return if (positionMs >= wordStartMs) 1f else 0f
    }
    val span = (wordEndMs - wordStartMs).toFloat()
    val count = max(1, wordCharCount).toFloat()
    val idx = charIndexInWord.coerceIn(0, max(0, wordCharCount - 1)).toFloat()
    val charStart = wordStartMs + span * (idx / count)
    val charEnd = wordStartMs + span * ((idx + 1f) / count)
    return ((positionMs.toFloat() - charStart) / max(1f, charEnd - charStart)).coerceIn(0f, 1f)
}

/** 逐字时间轴在原文中的字符区间（按出现顺序向后匹配；精确匹配失败时尝试 trim）。 */
private fun LyricsWordRanges(text: String, words: List<WordSpan>): List<LyricsWordRange> {
    if (text.isEmpty() || words.isEmpty()) {
        return emptyList()
    }
    val result = ArrayList<LyricsWordRange>()
    var cursor = 0
    for (word in words) {
        val needle = word.text
        if (needle.isEmpty()) {
            continue
        }
        var index = text.indexOf(needle, cursor)
        var matchLen = needle.length
        if (index < 0) {
            val trimmed = needle.trim()
            if (trimmed.isNotEmpty()) {
                index = text.indexOf(trimmed, cursor)
                matchLen = trimmed.length
            }
        }
        if (index < 0) {
            continue
        }
        result += LyricsWordRange(index until (index + matchLen), word)
        cursor = index + matchLen
    }
    return result
}

/** 时间戳：mm:ss（秒与分都补零）。 */
private fun LyricsStamp(milliseconds: Long): String {
    val value = milliseconds.coerceAtLeast(0L)
    return "%02d:%02d".format(value / 60000L, (value / 1000L) % 60L)
}

/* ===================================================================================
 *  图标：几何取自 Qt ResponsiveHudCanvas::icon 的 24 单位路径
 * =================================================================================== */

/** 向下箭头。 */
@Composable
private fun LyricsChevronDownIcon(color: Color, iconSize: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(iconSize)) {
        val k = size.width / 24f
        val path = Path().apply {
            moveTo(6f * k, 9f * k)
            lineTo(12f * k, 15f * k)
            lineTo(18f * k, 9f * k)
        }
        drawPath(path, color = color, style = Stroke(width = 1.5f * k, cap = StrokeCap.Butt, join = StrokeJoin.Miter))
    }
}

/** 心形：已喜欢时实心。 */
@Composable
private fun LyricsHeartIcon(color: Color, filled: Boolean, iconSize: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(iconSize)) {
        val k = size.width / 24f
        val path = Path().apply {
            moveTo(12f * k, 24f * k)
            lineTo(0f * k, 12f * k)
            lineTo(0f * k, 5f * k)
            lineTo(5f * k, 0f * k)
            lineTo(10f * k, 0f * k)
            lineTo(12f * k, 3f * k)
            lineTo(14f * k, 0f * k)
            lineTo(19f * k, 0f * k)
            lineTo(24f * k, 5f * k)
            lineTo(24f * k, 12f * k)
            close()
        }
        if (filled) {
            drawPath(path, color = color, style = Fill)
        } else {
            drawPath(path, color = color, style = Stroke(width = 1.5f * k, cap = StrokeCap.Butt, join = StrokeJoin.Miter))
        }
    }
}

/** 更多：三个点。 */
@Composable
private fun LyricsMoreIcon(color: Color, iconSize: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(iconSize)) {
        val k = size.width / 24f
        val path = Path().apply {
            moveTo(5f * k, 12f * k)
            lineTo(6f * k, 12f * k)
            moveTo(11f * k, 12f * k)
            lineTo(12f * k, 12f * k)
            moveTo(17f * k, 12f * k)
            lineTo(18f * k, 12f * k)
        }
        drawPath(path, color = color, style = Stroke(width = 1.5f * k, cap = StrokeCap.Butt, join = StrokeJoin.Miter))
    }
}

