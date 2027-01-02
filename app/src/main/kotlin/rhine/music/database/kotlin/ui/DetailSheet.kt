package rhine.music.database.kotlin.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import android.util.Log
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.data.PlaylistSource
import rhine.music.database.kotlin.protocol.MusicComment
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** 竖屏详情页上部内嵌面板状态（保留底部进度条、V4.2 控制键与 5 键工具栏不动）。 */
enum class DetailSubPanel { COVER, QUEUE, COMMENTS }

/**
 * 莱茵生命竖屏歌曲详情页：与 Qt 安卓端逐像素对齐。
 *
 * 坐标系：Qt 使用 393 宽设计稿，unit = 屏幕宽度dp / 393，设计稿坐标与字号全部乘 unit。
 * 面板元素一律使用 Box + Modifier.offset 绝对定位（相对屏幕左上角）。
 *
 * @param onSongPanelTop 面板顶边占屏幕高度的比例（top / H），数值变化时回调，供 3D 合成定位亚克力带。
 */
@Composable
fun DetailSheet(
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
    positionMs: Long,
    durationMs: Long,
    idleDurationText: String,
    playbackMode: PlaybackMode,
    queueCount: Int,
    isLiked: Boolean,
    /** 库操作门控（「＋ 加入歌单」等 NetEase 写接口）。 */
    canLike: Boolean,
    /** 红心门控：所有平台都可点（不支持服务端写入的平台落本地收藏，未登录时给出失败提示）。 */
    canLikeTrack: Boolean = true,
    supportsComments: Boolean,
    hasArtist: Boolean,
    /** 手动缓存：能否缓存（本地曲目已在本机，不给缓存入口）。 */
    canCache: Boolean = false,
    isCached: Boolean = false,
    cacheBusy: Boolean = false,
    detailBody: String,
    cdRotationSpeed: Float = 1f,
    volume: Float = 1f,
    volumeLocked: Boolean = false,
    onVolumeChange: (Float) -> Unit = {},
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onCycleMode: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    onToggleLike: () -> Unit,
    /** 喜欢失败事件：收到后心形图标闪红震动一下（不弹字）。 */
    likeFailEvents: SharedFlow<Unit>,
    onAddToPlaylist: () -> Unit,
    onEnqueue: () -> Unit,
    onPlayNext: () -> Unit,
    onOpenArtist: () -> Unit,
    onOpenComments: () -> Unit,
    onToggleCache: () -> Unit = {},
    /** 当前队列来自可编辑的账号歌单时，给出「从歌单删除」。 */
    canRemoveFromPlaylist: Boolean = false,
    onRemoveFromPlaylist: () -> Unit = {},
    /** 歌单收藏键：平台支持歌单写操作时显示，与喜欢键同尺寸。 */
    canPlaylistAction: Boolean = false,
    /** 歌单写失败事件：与红心同一套闪红 + 抖动，不弹字。 */
    playlistFailEvents: SharedFlow<Unit>? = null,
    /** true = 当前歌曲已在当前歌单里，键显示为「移除」；否则为「收藏到歌单」。 */
    inCurrentPlaylist: Boolean = false,
    /** 横屏宽屏「同专辑曲目」标签页用：当前栏曲目与点击回调。 */
    wideTracks: List<MusicTrack> = emptyList(),
    footerSession: String = "RHINE LAB",
    onWideTrackClick: ((Int) -> Unit)? = null,
    subPanel: DetailSubPanel = DetailSubPanel.COVER,
    onSubPanelChange: (DetailSubPanel) -> Unit = {},
    queueTracks: List<MusicTrack> = emptyList(),
    queueSource: PlaylistSource? = null,
    queueFavorite: DiscoverFavoriteState? = null,
    onJumpToQueueIndex: (Int) -> Unit = {},
    onMoveQueueTrack: (Int, Int) -> Unit = { _, _ -> },
    onRemoveQueueTrack: (Int) -> Unit = {},
    comments: List<MusicComment> = emptyList(),
    commentsLoading: Boolean = false,
    commentsHotSort: Boolean = true,
    commentsHasMore: Boolean = false,
    commentReplies: Map<String, List<MusicComment>> = emptyMap(),
    onToggleCommentSort: () -> Unit = {},
    onLoadMoreComments: () -> Unit = {},
    onLoadCommentReplies: ((String) -> Unit)? = null,
    onSongPanelTop: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showActions by remember { mutableStateOf(false) }

    // 横屏（iPad 风格宽屏布局）：整页换成右侧档案卡 + 左侧 3D 区控件。
    val wideStage = LocalWideStage.current
    if (wideStage != null) {
        WideDetailSheet(
            stage = wideStage,
            colors = colors,
            fonts = fonts,
            track = track,
            selectedIdx = selectedIdx,
            totalCount = totalCount,
            albumName = albumName,
            qualityTag = qualityTag,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            isLoading = isLoading,
            durationMs = durationMs,
            playbackMode = playbackMode,
            queueCount = queueCount,
            isLiked = isLiked,
            canLikeTrack = canLikeTrack,
            supportsComments = supportsComments,
            hasArtist = hasArtist,
            canCache = canCache,
            isCached = isCached,
            cacheBusy = cacheBusy,
            detailBody = detailBody,
            volume = volume,
            volumeLocked = volumeLocked,
            onVolumeChange = onVolumeChange,
            canPlaylistAction = canPlaylistAction,
            inCurrentPlaylist = inCurrentPlaylist,
            canRemoveFromPlaylist = canRemoveFromPlaylist,
            wideTracks = wideTracks,
            footerSession = footerSession,
            onClose = onClose,
            onTogglePlay = onTogglePlay,
            onPrev = onPrev,
            onNext = onNext,
            onCycleMode = onCycleMode,
            onOpenQueue = onOpenQueue,
            onOpenLyrics = onOpenLyrics,
            onToggleLike = onToggleLike,
            onAddToPlaylist = onAddToPlaylist,
            onRemoveFromPlaylist = onRemoveFromPlaylist,
            onEnqueue = onEnqueue,
            onPlayNext = onPlayNext,
            onOpenArtist = onOpenArtist,
            onOpenComments = onOpenComments,
            onToggleCache = onToggleCache,
            onWideTrackClick = onWideTrackClick,
            onSongPanelTop = onSongPanelTop,
        )
        return
    }

    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        val unit = maxWidth.value / 393f * LocalUiScale.current
        val screenH = if (unit > 0f) maxHeight.value / unit else 0f
        // DrawScope 内部是像素坐标，unit 是 dp：Canvas 里必须用 unitPx，否则图形会被缩成 1/密度。
        val unitPx = unit * density.density

        val titleText = track?.title ?: "等待音轨"
        val titleStyle = TextStyle(
            fontFamily = fonts.demibold,
            fontSize = (30f * unit).sp,
            lineHeight = (36f * unit).sp,
        )
        // 收藏键占掉标题右侧 41 个单位，测量与渲染必须用同一个宽度，否则换行判断会错。
        val titleWidth = if (canPlaylistAction) 269f else 310f
        val titleWidthPx = with(density) { (titleWidth * unit).dp.toPx() }
        val titleLineCount = measurer.measure(
            text = titleText,
            style = titleStyle,
            constraints = Constraints(maxWidth = titleWidthPx.toInt()),
        ).lineCount
        // 歌名按 310 宽、30 号 demibold 换行超过一行时，面板整体上移 36，body 保持不变。
        val extra = if (titleLineCount > 1) 36f else 0f
        val top = max(260f, screenH - 16f - 384f - extra)
        val body = top + extra

        LaunchedEffect(top, screenH) {
            if (screenH > 0f) onSongPanelTop(top / screenH)
        }

        val resolvedAlbum = albumName.ifBlank { track?.album.orEmpty() }
            .ifBlank { track?.platform?.displayName ?: "ARCHIVE" }
        val resolvedArtist = track?.artist?.takeIf { it.isNotBlank() } ?: "RHINE TERMINAL"

        var dragFraction by remember(track?.cacheKey, isCurrent) { mutableStateOf<Float?>(null) }
        val safeDuration = max(1L, durationMs)
        val safePosition = positionMs.coerceIn(0L, safeDuration)
        val fraction = if (durationMs > 0L) {
            (safePosition.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val displayFraction = dragFraction ?: fraction
        val displayPositionMs = if (dragFraction != null) {
            (durationMs * dragFraction!!).toLong().coerceIn(0L, safeDuration)
        } else {
            safePosition
        }
        val canSeek = isCurrent && durationMs > 0L

        val statusText = when {
            !isCurrent -> "尚未播放"
            isLoading -> "正在载入"
            isPlaying -> "正在播放"
            else -> "已暂停"
        }
        val leftClock = if (isCurrent) formatClockMs(displayPositionMs) else "00:00"
        val rightClock = if (isCurrent) {
            formatClockMs(durationMs)
        } else {
            idleDurationText
        }

        // 环点角度存在 DetailOrbitState 里：进出详情页、重组、改速度都不会回到 0。
        // 与 Qt 一致（ResponsiveHudPages.cpp:295-312）：只有换曲目才归位到静止角，
        // 暂停 / 载入中停在当前位置不补转。
        val orbitTrack = track?.let { it.id + "|" + it.title + "|" + it.artist }.orEmpty()
        val orbitSpeed = rememberUpdatedState(cdRotationSpeed)
        val orbitAngleState = remember { mutableFloatStateOf(DetailOrbitState.angle) }
        LaunchedEffect(orbitTrack, isPlaying, isLoading) {
            if (DetailOrbitState.track != orbitTrack) {
                DetailOrbitState.track = orbitTrack
                DetailOrbitState.angle = DETAIL_ORBIT_REST_ANGLE
                orbitAngleState.value = DETAIL_ORBIT_REST_ANGLE
            }
            if (!isPlaying || isLoading) return@LaunchedEffect
            var lastNs = 0L
            while (true) {
                withFrameNanos { nowNs ->
                    if (lastNs != 0L) {
                        val dt = ((nowNs - lastNs) / 1_000_000_000.0).coerceIn(0.0, 0.1)
                        val step = dt * (2.0 * PI / 8.0) * orbitSpeed.value.coerceIn(0.1f, 4f)
                        DetailOrbitState.angle = (DetailOrbitState.angle + step.toFloat()) % (2f * PI.toFloat())
                        orbitAngleState.value = DetailOrbitState.angle
                    }
                    lastNs = nowNs
                }
            }
        }

        // 面板背景：顶边对齐 top，保留竖向渐变；透明主题为通透圆角液态玻璃面板。
        val swipeUpThresholdPx = with(density) { (48f * unit).dp.toPx() }.coerceAtLeast(80f)
        val swipeUpEnabled = isCurrent && !showActions && subPanel == DetailSubPanel.COVER
        val openLyricsBySwipe: () -> Unit = {
            onSubPanelChange(DetailSubPanel.COVER)
            onOpenLyrics()
        }
        val panelShape = RoundedCornerShape(topStart = (28f * unit).dp, topEnd = (28f * unit).dp)
        val glass = colors.isGlass
        val hasLiveGlass = glass && LocalGlassPanelHost.current != null
        Box(
            modifier = Modifier
                .offset(0.dp, (top * unit).dp)
                .fillMaxWidth()
                .height(((screenH - top) * unit).dp)
                .detailSwipeUpToLyrics(swipeUpEnabled, swipeUpThresholdPx, openLyricsBySwipe)
                .liquidGlassBackdrop("glass_detail_sheet", (28f * unit).dp, enabled = hasLiveGlass, extendBottom = true)
                .background(
                    if (hasLiveGlass) {
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.08f to colors.paper.copy(alpha = 0.14f),
                            0.30f to colors.paper.copy(alpha = 0.28f),
                            1.00f to colors.paper.copy(alpha = 0.44f),
                        )
                    } else if (glass) {
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.08f to colors.paper.copy(alpha = 0.44f),
                            0.28f to colors.paper.copy(alpha = 0.68f),
                            1.00f to colors.paper.copy(alpha = 0.84f),
                        )
                    } else {
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.12f to colors.paper.copy(alpha = 0.68f),
                            0.32f to colors.paper.copy(alpha = 0.88f),
                            1.00f to colors.paper.copy(alpha = 0.96f),
                        )
                    },
                    panelShape,
                )
                .then(
                    if (glass) {
                        Modifier.border(
                            (1f * unit).dp,
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.28f),
                                0.08f to GlassAccentColor.copy(alpha = 0.16f),
                                0.22f to Color.Transparent,
                                1f to Color.Transparent,
                            ),
                            panelShape,
                        )
                    } else {
                        Modifier
                    },
                ),
        )

        // 顶部安全区三段式导航（对齐上游 iOS：左收起箭头 / 中档案标 / 右序号）。
        val topNavY = 54f
        Canvas(
            modifier = Modifier
                .offset((18f * unit).dp, ((topNavY + 12f) * unit).dp)
                .size((26f * unit).dp, (14f * unit).dp),
        ) {
            val sw = 1.9f * unitPx
            drawLine(colors.ink, Offset(size.width * 0.12f, size.height * 0.20f), Offset(size.width * 0.50f, size.height * 0.82f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(colors.ink, Offset(size.width * 0.88f, size.height * 0.20f), Offset(size.width * 0.50f, size.height * 0.82f), strokeWidth = sw, cap = StrokeCap.Round)
        }
        Box(
            modifier = Modifier
                .offset((10f * unit).dp, (topNavY * unit).dp)
                .size((44f * unit).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ),
        )
        DetailText(
            text = when (subPanel) {
                DetailSubPanel.COVER -> "TRACK RECORD / 唱片档案"
                DetailSubPanel.QUEUE -> "PLAYBACK QUEUE / 播放队列"
                DetailSubPanel.COMMENTS -> "COMMENTS / 评论"
            },
            unit = unit,
            left = 72f,
            top = topNavY + 13f,
            width = 249f,
            size = 10f,
            color = colors.ink.copy(alpha = 0.86f),
            fontFamily = fonts.demibold,
            align = TextAlign.Center,
        )
        DetailText(
            text = if (selectedIdx in 0 until totalCount) "%02d / %d".format(selectedIdx + 1, totalCount) else "—",
            unit = unit,
            left = 296f,
            top = topNavY + 13f,
            width = 80f,
            size = 10f,
            color = colors.ink.copy(alpha = 0.82f),
            fontFamily = fonts.regular,
            align = TextAlign.End,
        )

        // 3–5b. 歌名、歌手专辑、喜欢与歌单按钮：内嵌队列/评论展开时隐藏，避免透影干扰
        if (subPanel == DetailSubPanel.COVER) {
            DetailText(
                text = titleText,
                unit = unit,
                left = 15f,
                top = top + 27f,
                width = titleWidth,
                size = 30f,
                lineHeight = 36f,
                color = colors.ink,
                fontFamily = fonts.demibold,
                maxLines = 2,
            )

            // 4. 歌手与专辑（对齐上游 iOS 两行排版与字号）
            DetailText(
                text = resolvedArtist,
                unit = unit,
                left = 15f,
                top = body + 69f,
                width = 310f,
                size = 12f,
                color = colors.ink,
                fontFamily = fonts.regular,
            )
            DetailText(
                text = resolvedAlbum,
                unit = unit,
                left = 15f,
                top = body + 85f,
                width = 310f,
                size = 9f,
                color = colors.muted,
                fontFamily = fonts.regular,
            )

            // 5. 喜欢按钮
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
            val heartBase = if (isLiked) colors.amber else colors.ink
            DetailHeartIcon(
                color = lerp(heartBase, RhineLikeFailRed, likeFlash.value),
                filled = isLiked,
                size = (20f * unit).dp,
                strokeWidth = (1.6f * unit).dp,
                modifier = Modifier.offset(((345f + likeShake.value) * unit).dp, ((top + 32f) * unit).dp),
            )
            Box(
                modifier = Modifier
                    .offset((333f * unit).dp, ((top + 15f) * unit).dp)
                    .size((48f * unit).dp, (52f * unit).dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (canLikeTrack) onToggleLike() },
                    ),
            )

            // 5b. 歌单收藏 / 移除键：与喜欢键同行对齐（对齐上游裸图标风格，不叠圆胶囊底）。
            if (canPlaylistAction) {
                // 失败反馈与红心一致：图标闪红 + 横向抖动，不弹文字。
                val plShake = remember { Animatable(0f) }
                val plFlash = remember { Animatable(0f) }
                LaunchedEffect(playlistFailEvents) {
                    playlistFailEvents?.collect {
                        plShake.snapTo(0f)
                        plFlash.snapTo(1f)
                        coroutineScope {
                            launch {
                                plShake.animateTo(
                                    0f,
                                    keyframes {
                                        durationMillis = 360
                                        0f at 0; -5f at 45; 5f at 90; -4f at 135
                                        4f at 180; -2f at 225; 2f at 270; 0f at 360
                                    },
                                )
                            }
                            launch {
                                plFlash.animateTo(
                                    0f,
                                    keyframes {
                                        durationMillis = 620
                                        1f at 0; 0.1f at 100; 1f at 200; 0.1f at 300; 1f at 400; 0f at 620
                                    },
                                )
                            }
                        }
                    }
                }
                val playlistIconTint = lerp(
                    if (inCurrentPlaylist) colors.amber else colors.ink,
                    RhineLikeFailRed,
                    plFlash.value,
                )
                val playlistIconOffset = (307f + plShake.value) * unit
                if (inCurrentPlaylist) {
                    SearchPlaylistRemoveIcon(
                        color = playlistIconTint,
                        size = (16f * unit).dp,
                        strokeWidth = (1.5f * unit).dp,
                        modifier = Modifier.offset(playlistIconOffset.dp, ((top + 34f) * unit).dp),
                    )
                } else {
                    SearchPlaylistAddIcon(
                        color = playlistIconTint,
                        size = (16f * unit).dp,
                        strokeWidth = (1.5f * unit).dp,
                        modifier = Modifier.offset(playlistIconOffset.dp, ((top + 34f) * unit).dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .offset((297f * unit).dp, ((top + 15f) * unit).dp)
                        .size((36f * unit).dp, (52f * unit).dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (inCurrentPlaylist) onRemoveFromPlaylist() else onAddToPlaylist()
                            },
                        ),
                )
            }
        }

        // 6. 播放状态行（对齐上游 iOS：琥珀圆点 + 状态 + 音质[ · 本地] + 柔和 STEREO，无斜杠）
        Box(
            modifier = Modifier
                .offset((15f * unit).dp, ((body + 101f) * unit).dp)
                .size((4f * unit).dp)
                .background(colors.amber, CircleShape),
        )
        DetailText(
            text = statusText,
            unit = unit,
            left = 24f,
            top = body + 97f,
            width = 180f,
            size = 8f,
            color = colors.muted,
            fontFamily = fonts.regular,
        )
        val qualityBase = if (qualityTag.isNotBlank()) rhineQualityTitle(qualityTag) else ""
        val qualityDisplay = if (qualityBase.isNotBlank() && isCurrent && track?.platform != MusicPlatform.LOCAL && isCached) {
            "$qualityBase · 本地"
        } else {
            qualityBase
        }
        if (qualityDisplay.isNotBlank()) {
            DetailText(
                text = qualityDisplay,
                unit = unit,
                left = 220f,
                top = body + 97f,
                width = 100f,
                size = 8f,
                color = colors.amber,
                fontFamily = fonts.regular,
                align = TextAlign.End,
            )
        }
        DetailText(
            text = "STEREO",
            unit = unit,
            left = 276f,
            top = body + 97f,
            width = 100f,
            size = 8f,
            color = colors.muted,
            fontFamily = fonts.regular,
            align = TextAlign.End,
        )

        // 7. 时间行（对齐上游 iOS：13pt demibold / 右侧总时长 / PLAYBACK POSITION 8pt demibold）
        val progressTop = body + 114f
        val trackY = progressTop + 28f
        DetailText(
            text = leftClock,
            unit = unit,
            left = 15f,
            top = progressTop,
            width = 100f,
            size = 13f,
            color = colors.ink,
            fontFamily = fonts.demibold,
        )
        DetailText(
            text = "PLAYBACK POSITION",
            unit = unit,
            left = 0f,
            top = progressTop + 4f,
            width = 393f,
            size = 8f,
            color = colors.ink.copy(alpha = 0.72f),
            fontFamily = fonts.demibold,
            align = TextAlign.Center,
        )
        DetailText(
            text = rightClock,
            unit = unit,
            left = 276f,
            top = progressTop,
            width = 100f,
            size = 13f,
            color = colors.ink,
            fontFamily = fonts.demibold,
            align = TextAlign.End,
        )

        // 8. 进度条（对齐上游 iOS：轨道 ink@0.38、刻度 ink@0.55、刻度时间 ink@0.78）
        Canvas(
            modifier = Modifier
                .offset((15f * unit).dp, ((trackY - 4f) * unit).dp)
                .size((361f * unit).dp, (24f * unit).dp),
        ) {
            val w = size.width
            val baseY = 4f * unitPx
            val baseH = 2f * unitPx
            drawRect(
                color = colors.ink.copy(alpha = 0.38f),
                topLeft = Offset(0f, baseY),
                size = Size(w, baseH),
            )
            drawRect(
                color = colors.amber,
                topLeft = Offset(0f, baseY),
                size = Size(w * displayFraction, baseH),
            )
            drawRect(
                color = colors.ink,
                topLeft = Offset(w * displayFraction - 1.5f * unitPx, 0f),
                size = Size(3f * unitPx, 10f * unitPx),
            )
            for (tick in 0..20) {
                val major = tick % 5 == 0
                drawRect(
                    color = colors.ink.copy(alpha = 0.55f),
                    topLeft = Offset(tick * 18.05f * unitPx, 11f * unitPx),
                    size = Size(0.6f * unitPx, (if (major) 8f else 4f) * unitPx),
                )
            }
        }
        // 对齐上游 iOS：25% / 50% / 75% 处显示真实时间刻度。
        if (isCurrent && durationMs > 0L) {
            for (tick in listOf(5, 10, 15)) {
                val tickMs = (durationMs * (tick / 20.0)).toLong()
                DetailText(
                    text = formatClockMs(tickMs),
                    unit = unit,
                    left = (15f + tick * 18.05f - 24f).coerceIn(15f, 328f),
                    top = trackY + 18f,
                    width = 48f,
                    size = 7f,
                    color = colors.ink.copy(alpha = 0.78f),
                    fontFamily = fonts.demibold,
                    align = TextAlign.Center,
                )
            }
        }
        val canSeekState = rememberUpdatedState(canSeek)
        val durationState = rememberUpdatedState(durationMs)
        val seekCallback = rememberUpdatedState(onSeekTo)
        Box(
            modifier = Modifier
                .offset((15f * unit).dp, ((trackY - 18f) * unit).dp)
                .size((361f * unit).dp, (44f * unit).dp)
                .pointerInput(track?.cacheKey, isCurrent) {
                    detectTapGestures { offset ->
                        if (canSeekState.value && size.width > 0) {
                            dragFraction = null
                            val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            seekCallback.value((durationState.value * ratio).toLong())
                        }
                    }
                }
                .pointerInput(track?.cacheKey, isCurrent) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (canSeekState.value && size.width > 0) {
                                dragFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            if (canSeekState.value && size.width > 0) {
                                dragFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            }
                        },
                        onDragEnd = {
                            val target = dragFraction
                            dragFraction = null
                            if (canSeekState.value && target != null) {
                                seekCallback.value((durationState.value * target).toLong())
                            }
                        },
                        onDragCancel = {
                            dragFraction = null
                        },
                    )
                },
        )

        // 9. 传输区（恢复未与 iOS 对齐前的 V4.2 终端样式：两侧 TRANSPORT / 状态字 + 细双环 + 深色实心主圆）
        val centerY = body + 249f
        DetailText(
            text = "TRANSPORT",
            unit = unit,
            left = 15f,
            top = centerY - 10f,
            width = 100f,
            size = 7f,
            color = colors.muted,
            fontFamily = fonts.regular,
        )
        DetailText(
            text = "播放控制",
            unit = unit,
            left = 15f,
            top = centerY + 5f,
            width = 100f,
            size = 8f,
            color = colors.muted,
            fontFamily = fonts.regular,
        )
        DetailText(
            text = if (isPlaying) "PLAYING" else "PAUSED",
            unit = unit,
            left = 276f,
            top = centerY - 10f,
            width = 100f,
            size = 7f,
            color = colors.muted,
            fontFamily = fonts.regular,
            align = TextAlign.End,
        )
        DetailText(
            text = "音频输出正常",
            unit = unit,
            left = 276f,
            top = centerY + 5f,
            width = 100f,
            size = 8f,
            color = colors.muted,
            fontFamily = fonts.regular,
            align = TextAlign.End,
        )

        Canvas(
            modifier = Modifier
                .offset((156.5f * unit).dp, ((centerY - 40f) * unit).dp)
                .size((80f * unit).dp),
        ) {
            val c = Offset(size.width / 2f, size.height / 2f)
            if (glass) {
                // 透明主题保持通透描边双环，避免实心 paper 圆产生背后黑斑
                drawCircle(color = colors.line.copy(alpha = 0.72f), radius = 39.7f * unitPx, center = c, style = Stroke(width = 0.7f * unitPx))
                drawCircle(color = colors.line.copy(alpha = 0.56f), radius = 34.7f * unitPx, center = c, style = Stroke(width = 0.7f * unitPx))
            } else {
                // 恢复 V4.2 细环画法：line 色实心圆叠内缩 0.6 的 paper 圆，留下 0.6 宽的细环。
                drawCircle(color = colors.line, radius = 40f * unitPx, center = c, style = Fill)
                drawCircle(color = colors.paper, radius = 39.4f * unitPx, center = c, style = Fill)
                drawCircle(color = colors.line, radius = 35f * unitPx, center = c, style = Fill)
                drawCircle(color = colors.paper, radius = 34.4f * unitPx, center = c, style = Fill)
            }
            drawCircle(color = colors.ink, radius = 29f * unitPx, center = c, style = Fill)
            val rad = orbitAngleState.value
            drawCircle(
                color = colors.amber,
                radius = 2.5f * unitPx,
                center = Offset(
                    x = c.x + cos(rad) * 35f * unitPx,
                    y = c.y + sin(rad) * 35f * unitPx,
                ),
            )
        }
        if (isLoading) {
            DetailMoreIcon(
                color = colors.paper,
                size = (22f * unit).dp,
                modifier = Modifier.offset((185.5f * unit).dp, ((centerY - 11f) * unit).dp),
            )
        } else if (isPlaying) {
            RhinePauseIcon(
                color = colors.paper,
                size = (22f * unit).dp,
                barWidth = (3f * unit).dp,
                modifier = Modifier.offset((185.5f * unit).dp, ((centerY - 11f) * unit).dp),
            )
        } else {
            RhineTriangleIcon(
                color = colors.paper,
                filled = true,
                size = (22f * unit).dp,
                modifier = Modifier.offset((185.5f * unit).dp, ((centerY - 11f) * unit).dp),
            )
        }

        RhineSkipIcon(
            color = colors.ink,
            isNext = false,
            size = (17f * unit).dp,
            modifier = Modifier.offset((126f * unit).dp, ((centerY - 8f) * unit).dp),
        )
        Box(
            modifier = Modifier
                .offset((112f * unit).dp, ((centerY - 22f) * unit).dp)
                .size((44f * unit).dp)
                .detailSwipeUpToLyrics(swipeUpEnabled, swipeUpThresholdPx, openLyricsBySwipe)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onPrev,
                ),
        )
        RhineSkipIcon(
            color = colors.ink,
            isNext = true,
            size = (17f * unit).dp,
            modifier = Modifier.offset((250f * unit).dp, ((centerY - 8f) * unit).dp),
        )
        Box(
            modifier = Modifier
                .offset((236f * unit).dp, ((centerY - 22f) * unit).dp)
                .size((44f * unit).dp)
                .detailSwipeUpToLyrics(swipeUpEnabled, swipeUpThresholdPx, openLyricsBySwipe)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onNext,
                ),
        )
        Box(
            modifier = Modifier
                .offset((160f * unit).dp, ((centerY - 34f) * unit).dp)
                .size((73f * unit).dp, (68f * unit).dp)
                .detailSwipeUpToLyrics(swipeUpEnabled, swipeUpThresholdPx, openLyricsBySwipe)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTogglePlay,
                ),
        )

        // 10. 播放音量调节（细轨道，支持点按与拖动；USB DAC 直通时锁定 100%）
        val volY = body + 300f
        val volClamped = if (volumeLocked) 1f else volume.coerceIn(0f, 1f)
        DetailText(
            text = "VOL",
            unit = unit,
            left = 20f,
            top = volY + 7f,
            width = 32f,
            size = 8.5f,
            color = colors.muted,
            fontFamily = fonts.demibold,
        )
        Canvas(
            modifier = Modifier
                .offset((54f * unit).dp, ((volY + 2f) * unit).dp)
                .size((268f * unit).dp, (24f * unit).dp),
        ) {
            val w = size.width
            val cy = size.height / 2f
            val trackH = 2f * unitPx
            drawRect(
                color = colors.line,
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(w, trackH),
            )
            drawRect(
                color = if (volumeLocked) colors.muted else colors.amber,
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(w * volClamped, trackH),
            )
            drawCircle(
                color = if (volumeLocked) colors.muted else colors.ink,
                radius = 4.2f * unitPx,
                center = Offset(w * volClamped, cy),
            )
        }
        Box(
            modifier = Modifier
                .offset((54f * unit).dp, ((volY + 2f) * unit).dp)
                .size((268f * unit).dp, (24f * unit).dp)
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
        DetailText(
            text = if (volumeLocked) "100%*" else "${(volClamped * 100f).roundToInt()}%",
            unit = unit,
            left = 326f,
            top = volY + 7f,
            width = 48f,
            size = 9f,
            color = if (volumeLocked) colors.amber else colors.ink.copy(alpha = 0.85f),
            fontFamily = fonts.demibold,
            align = TextAlign.End,
        )

        // 10b. 分隔线（恢复 V4.2 线宽与配色）
        Box(
            modifier = Modifier
                .offset((15f * unit).dp, ((body + 331f) * unit).dp)
                .size((361f * unit).dp, (0.6f * unit).dp)
                .background(colors.line),
        )

        // 11. 底部工具行（恢复 V4.2 柔和图标 + 小字样式，保留 歌词 / 评论 / 顺序 / 队列 / 更多 全部入口）
        val utilRowW = 361f
        val utilColW = utilRowW / 5f
        val modeShort = when (playbackMode) {
            PlaybackMode.SHUFFLE -> "随机"
            PlaybackMode.LOOP_ALL -> "循环"
            PlaybackMode.LOOP_ONE -> "单曲"
            PlaybackMode.ORDER -> "顺序"
        }
        val utilSpecs = listOf(
            Triple("歌词", isCurrent, "lyrics") to {
                if (isCurrent) {
                    onSubPanelChange(DetailSubPanel.COVER)
                    onOpenLyrics()
                }
            },
            Triple("评论", supportsComments, "comment") to {
                if (supportsComments) {
                    if (subPanel == DetailSubPanel.COMMENTS) {
                        onSubPanelChange(DetailSubPanel.COVER)
                    } else {
                        onSubPanelChange(DetailSubPanel.COMMENTS)
                    }
                }
            },
            Triple(modeShort, true, "mode") to onCycleMode,
            Triple(if (queueCount > 0) "队列 $queueCount" else "队列", true, "queue") to {
                if (subPanel == DetailSubPanel.QUEUE) {
                    onSubPanelChange(DetailSubPanel.COVER)
                } else {
                    onSubPanelChange(DetailSubPanel.QUEUE)
                }
            },
            Triple("更多", true, "more") to { showActions = true },
        )
        utilSpecs.forEachIndexed { idx, (meta, action) ->
            val (label, enabled, iconKind) = meta
            val activeInline = (iconKind == "comment" && subPanel == DetailSubPanel.COMMENTS) ||
                (iconKind == "queue" && subPanel == DetailSubPanel.QUEUE)
            val tint = when {
                !enabled -> colors.muted.copy(alpha = 0.45f)
                activeInline -> colors.amber
                iconKind == "mode" && playbackMode != PlaybackMode.ORDER -> colors.amber
                else -> colors.muted
            }
            Row(
                modifier = Modifier
                    .offset(((15f + idx * utilColW) * unit).dp, ((body + 339f) * unit).dp)
                    .size((utilColW * unit).dp, (44f * unit).dp)
                    .detailSwipeUpToLyrics(swipeUpEnabled, swipeUpThresholdPx, openLyricsBySwipe)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = enabled,
                        onClick = action,
                    ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val iconSize = (14f * unit).dp
                when (iconKind) {
                    "lyrics" -> DetailLyricsIcon(color = tint, size = iconSize)
                    "comment" -> SearchCommentIcon(color = tint, size = iconSize, strokeWidth = (1.3f * unit).dp)
                    "mode" -> DetailModeIcon(
                        mode = playbackMode,
                        color = tint,
                        size = iconSize,
                        unit = unit,
                        badgeFont = fonts.bold,
                    )
                    "queue" -> DetailQueueNoteIcon(color = tint, size = iconSize)
                    else -> DetailMoreIcon(color = tint, size = iconSize)
                }
                Spacer(Modifier.width((4f * unit).dp))
                Text(
                    text = label,
                    color = tint,
                    fontFamily = fonts.regular,
                    fontSize = (10f * unit).sp,
                    maxLines = 1,
                )
            }
        }

        // 11b. 内嵌队列 / 评论面板（严格停在播放状态行上沿之前，保留底部 V4.2 播放键与 5 键栏）
        val inlineTop = topNavY + 46f
        val inlineBottom = (body + 88f).coerceAtLeast(inlineTop + 140f)
        AnimatedVisibility(
            visible = subPanel != DetailSubPanel.COVER,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .offset((14f * unit).dp, (inlineTop * unit).dp)
                .size((365f * unit).dp, ((inlineBottom - inlineTop) * unit).dp),
        ) {
            val inlineShape = RoundedCornerShape((18f * unit).dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (glass) {
                            Modifier.liquidGlass(inlineShape, base = colors.paper, opacity = 0.88f, borderAlpha = 0.34f)
                        } else {
                            Modifier
                                .background(colors.paper, inlineShape)
                                .border((0.8f * unit).dp, colors.line, inlineShape)
                        },
                    )
                    .padding(top = (8f * unit).dp, bottom = (6f * unit).dp),
            ) {
                if (subPanel == DetailSubPanel.QUEUE) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = (12f * unit).dp, vertical = (4f * unit).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = queueSource?.title?.ifBlank { "播放队列" } ?: "播放队列",
                            color = colors.ink,
                            fontFamily = fonts.demibold,
                            fontSize = (13f * unit).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width((6f * unit).dp))
                        Text(
                            text = "${queueTracks.size} 首",
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = (10f * unit).sp,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "收起",
                            color = colors.amber,
                            fontFamily = fonts.regular,
                            fontSize = (10.5f * unit).sp,
                            modifier = Modifier
                                .clickable { onSubPanelChange(DetailSubPanel.COVER) }
                                .padding(horizontal = (6f * unit).dp, vertical = (2f * unit).dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.6.dp)
                            .background(colors.line),
                    )
                    QueueListBody(
                        colors = colors,
                        fonts = fonts,
                        tracks = queueTracks,
                        selectedIdx = selectedIdx,
                        onJumpToTrack = onJumpToQueueIndex,
                        onMoveTrack = onMoveQueueTrack,
                        onRemoveTrack = onRemoveQueueTrack,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = (6f * unit).dp),
                    )
                } else if (subPanel == DetailSubPanel.COMMENTS) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = (12f * unit).dp, vertical = (4f * unit).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (comments.isNotEmpty()) "${comments.size} 条评论" else "评论",
                            color = colors.ink,
                            fontFamily = fonts.demibold,
                            fontSize = (13f * unit).sp,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "最热",
                            color = if (commentsHotSort) colors.amber else colors.muted,
                            fontFamily = if (commentsHotSort) fonts.bold else fonts.regular,
                            fontSize = (10.5f * unit).sp,
                            modifier = Modifier
                                .clickable { if (!commentsHotSort) onToggleCommentSort() }
                                .padding(horizontal = (6f * unit).dp, vertical = (2f * unit).dp),
                        )
                        Text(
                            text = "最新",
                            color = if (!commentsHotSort) colors.amber else colors.muted,
                            fontFamily = if (!commentsHotSort) fonts.bold else fonts.regular,
                            fontSize = (10.5f * unit).sp,
                            modifier = Modifier
                                .clickable { if (commentsHotSort) onToggleCommentSort() }
                                .padding(horizontal = (6f * unit).dp, vertical = (2f * unit).dp),
                        )
                        Spacer(Modifier.width((4f * unit).dp))
                        Text(
                            text = "收起",
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = (10.5f * unit).sp,
                            modifier = Modifier
                                .clickable { onSubPanelChange(DetailSubPanel.COVER) }
                                .padding(horizontal = (4f * unit).dp, vertical = (2f * unit).dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.6.dp)
                            .background(colors.line),
                    )
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        item {
                            CommentsListBody(
                                colors = colors,
                                fonts = fonts,
                                comments = comments,
                                isLoading = commentsLoading,
                                hotSort = commentsHotSort,
                                hasMore = commentsHasMore,
                                replies = commentReplies,
                                showInlineHeader = false,
                                onToggleSort = onToggleCommentSort,
                                onLoadMore = onLoadMoreComments,
                                onLoadReplies = onLoadCommentReplies,
                            )
                        }
                    }
                }
            }
        }

        // 12. 歌曲操作面板
        if (showActions) {
            val sheetTop = max(118f, screenH - 16f - 416f)
            val sheetShape = RoundedCornerShape(topStart = (26f * unit).dp, topEnd = (26f * unit).dp)
            Box(
                modifier = Modifier
                    .offset(0.dp, (sheetTop * unit).dp)
                    .fillMaxWidth()
                    .height(((screenH - sheetTop) * unit).dp)
                    .then(
                        if (glass) {
                            Modifier.liquidGlass(sheetShape, base = colors.surface, opacity = 0.84f, borderAlpha = 0.36f)
                        } else {
                            Modifier.background(colors.surface)
                        },
                    ),
            )
            if (!glass) {
                Box(
                    modifier = Modifier
                        .offset((20f * unit).dp, (sheetTop * unit).dp)
                        .size((353f * unit).dp, (1f * unit).dp)
                        .background(colors.line),
                )
            }
            DetailText(
                text = "歌曲操作",
                unit = unit,
                left = 20f,
                top = sheetTop + 18f,
                width = 200f,
                size = 18f,
                color = colors.ink,
                fontFamily = fonts.demibold,
            )

            // Qt：music:* / tab:* 动作后收起面板（ResponsiveHudLayout.cpp:521-523），
            // 只有 player:*（「模式：xxx」）保持展开；「＋ 加入歌单」与「喜欢」同属 canMutate("/like") 门控。
            val actionItems: List<Pair<String, () -> Unit>> = buildList {
                if (canLike) add("＋ 加入歌单" to { showActions = false; onAddToPlaylist() })
                if (canCache) {
                    when {
                        cacheBusy -> add("缓存中…" to { showActions = false })
                        isCached -> add("✕ 删除缓存" to { showActions = false; onToggleCache() })
                        else -> add("⬇ 缓存到本地" to { showActions = false; onToggleCache() })
                    }
                }
                add("＋ 加入队列" to { showActions = false; onEnqueue() })
                add("▷ 下一首播放" to { showActions = false; onPlayNext() })
                if (canRemoveFromPlaylist) add("✕ 从歌单删除" to { showActions = false; onRemoveFromPlaylist() })
                if (hasArtist) add("↗ 歌手作品" to { showActions = false; onOpenArtist() })
                if (supportsComments) add("查看评论" to { showActions = false; onOpenComments() })
                add(("模式：" + playbackMode.label) to onCycleMode)
            }
            actionItems.forEachIndexed { index, (label, action) ->
                val bx = 20f + (index % 2) * 181f
                val by = sheetTop + 56f + (index / 2) * 52f
                Box(
                    modifier = Modifier
                        .offset((bx * unit).dp, (by * unit).dp)
                        .size((172f * unit).dp, (44f * unit).dp)
                        .glassCard(colors, cornerRadius = (12f * unit).dp, opacity = 0.56f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = action,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = label,
                        color = colors.ink,
                        fontFamily = fonts.regular,
                        fontSize = (13f * unit).sp,
                        modifier = Modifier.padding(start = (12f * unit).dp),
                    )
                }
            }

            val afterY = sheetTop + 56f + ((actionItems.size + 1) / 2) * 52f + 12f
            DetailText(
                text = "$resolvedAlbum / " + formatClockMs(durationMs),
                unit = unit,
                left = 20f,
                top = afterY,
                width = 353f,
                size = 12f,
                color = colors.muted,
                fontFamily = fonts.regular,
            )
            DetailText(
                text = detailBody,
                unit = unit,
                left = 20f,
                top = afterY + 25f,
                width = 353f,
                size = 12f,
                lineHeight = 18f,
                color = colors.muted,
                fontFamily = fonts.regular,
                maxLines = 4,
            )

            // 面板以上整块可点 → 收起
            Box(
                modifier = Modifier
                    .offset(0.dp, 0.dp)
                    .fillMaxWidth()
                    .height((sheetTop * unit).dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showActions = false },
                    ),
            )
        }
    }
}

/** 静止时琥珀点所在的角度（弧度）。 */
private const val DETAIL_ORBIT_REST_ANGLE = -1.07484f

/**
 * 详情页环点的角度状态：跨重组、跨进出详情页保留，只有换曲目才归位。
 * Qt 用 ResponsiveHudLayout 的成员 m_ringDotAngle 保存同一份状态。
 */
private object DetailOrbitState {
    var angle: Float = DETAIL_ORBIT_REST_ANGLE
    var track: String = ""
}

/** 详情页文本：设计稿坐标 / 字号全部乘 unit 后使用 dp / sp。 */
@Composable
private fun DetailText(
    text: String,
    unit: Float,
    left: Float,
    top: Float,
    width: Float,
    size: Float,
    color: Color,
    fontFamily: FontFamily,
    lineHeight: Float = size,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    Text(
        text = text,
        color = color,
        fontFamily = fontFamily,
        fontSize = (size * unit).sp,
        lineHeight = (lineHeight * unit).sp,
        textAlign = align,
        maxLines = maxLines,
        overflow = overflow,
        modifier = Modifier
            .offset((left * unit).dp, (top * unit).dp)
            .width((width * unit).dp),
    )
}

/** 播放模式图标：顺序=右箭头 / 列表循环=双向箭头 / 单曲循环=双向箭头+角标 / 随机=交叉箭头。 */
@Composable
private fun DetailModeIcon(
    mode: PlaybackMode,
    color: Color,
    size: Dp,
    unit: Float,
    badgeFont: FontFamily,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.size(size)) {
        when (mode) {
            PlaybackMode.ORDER -> RhineArrowRightIcon(
                color = color,
                size = size,
                strokeWidth = size * (1.6f / 24f),
            )
            PlaybackMode.LOOP_ALL -> RhineRepeatIcon(color = color, size = size)
            PlaybackMode.LOOP_ONE -> {
                RhineRepeatIcon(color = color, size = size)
                Text(
                    text = "1",
                    color = color,
                    fontFamily = badgeFont,
                    fontSize = (6f * unit).sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            PlaybackMode.SHUFFLE -> RhineShuffleIcon(color = color, size = size)
        }
    }
}

/** 心形图标：已喜欢时实心。 */
@Composable
private fun DetailHeartIcon(
    color: Color,
    filled: Boolean,
    size: Dp,
    strokeWidth: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        // 与歌词页 LyricsHeartIcon 同一套 24 单位折线路径。
        val k = this.size.width / 24f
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
            drawPath(
                path = path,
                color = color,
                style = Stroke(
                    width = strokeWidth.toPx(),
                    cap = StrokeCap.Butt,
                    join = StrokeJoin.Miter,
                ),
            )
        }
    }
}

/** 更多：三个圆点。 */
@Composable
private fun DetailMoreIcon(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.037f
        listOf(0.19f, 0.42f, 0.65f).forEach { fx ->
            drawCircle(color = color, radius = r, center = Offset(w * fx, h * 0.45f))
        }
    }
}

/** 歌词：三行文本线。 */
@Composable
private fun DetailLyricsIcon(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = h * 0.073f
        drawLine(color, Offset(w * 0.10f, h * 0.13f), Offset(w * 0.87f, h * 0.13f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.10f, h * 0.38f), Offset(w * 0.63f, h * 0.38f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.10f, h * 0.65f), Offset(w * 0.75f, h * 0.65f), sw, StrokeCap.Round)
    }
}

/** 队列：三条谱线 + 音符。 */
@Composable
private fun DetailQueueNoteIcon(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = h * 0.075f
        drawLine(color, Offset(w * 0.05f, h * 0.16f), Offset(w * 0.73f, h * 0.16f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.05f, h * 0.36f), Offset(w * 0.53f, h * 0.36f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.05f, h * 0.61f), Offset(w * 0.40f, h * 0.61f), sw, StrokeCap.Round)
        val cx = w * 0.667f
        val cy = h * 0.70f
        val r = w * 0.145f
        drawCircle(
            color = color,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = sw),
        )
        drawLine(color, Offset(cx + r, cy - r * 0.2f), Offset(cx + r, h * 0.13f), sw, StrokeCap.Round)
    }
}


/** 详情页垂直上滑进入歌词页（不消费 DOWN，保留点击与横向拖动交互）。 */
@Composable
private fun Modifier.detailSwipeUpToLyrics(
    enabled: Boolean,
    thresholdPx: Float,
    onSwipeUp: () -> Unit,
): Modifier {
    val currentOnSwipeUp by rememberUpdatedState(onSwipeUp)
    return if (!enabled) {
        this
    } else {
        this.pointerInput(enabled, thresholdPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startPos = down.position
                var triggered = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    if (!triggered) {
                        val dx = change.position.x - startPos.x
                        val dy = change.position.y - startPos.y
                        if (dy <= -thresholdPx && abs(dy) > abs(dx) * 1.4f) {
                            triggered = true
                            change.consume()
                            currentOnSwipeUp()
                        }
                    } else {
                        change.consume()
                    }
                }
            }
        }
    }
}

/** mm:ss */
private fun formatClockMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%02d:%02d".format(totalSec / 60, totalSec % 60)
}

/** −mm:ss（使用 U+2212 减号） */
private fun formatRemainingMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "\u2212%02d:%02d".format(totalSec / 60, totalSec % 60)
}
