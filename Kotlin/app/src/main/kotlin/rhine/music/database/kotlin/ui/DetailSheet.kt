package rhine.music.database.kotlin.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.protocol.LyricDocument
import rhine.music.database.kotlin.protocol.LyricLine
import rhine.music.database.kotlin.protocol.MusicTrack
import kotlin.math.max

/**
 * 莱茵生命竖屏歌曲详情页：
 * 时间轴逐句高亮歌词（支持翻译行与逐字高亮）、点击跳转进度、歌词时间校准、音量、
 * 喜欢 / 添加到歌单 / 评论入口与播放控制双环。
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
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    playbackMode: PlaybackMode,
    lyrics: LyricDocument,
    showTranslation: Boolean,
    showWordHighlight: Boolean,
    lyricOffsetMs: Long,
    volume: Float,
    isLiked: Boolean,
    isCached: Boolean,
    supportsLibraryActions: Boolean,
    supportsComments: Boolean,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onCycleMode: () -> Unit,
    onOpenQueue: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    onOpenComments: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onStepVolume: (Float) -> Unit,
    cdRotationSpeed: Float = 1f,
    modifier: Modifier = Modifier,
) {
    var showLyrics by remember { mutableStateOf(false) }
    var showTrackInfo by remember { mutableStateOf(false) }

    val lyricLines = lyrics.lines
    val activeLyricIdx = remember(lyricLines, positionMs) {
        if (lyricLines.isEmpty()) -1
        else lyricLines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    }
    val lyricListState = rememberLazyListState()
    LaunchedEffect(showLyrics, activeLyricIdx) {
        if (showLyrics && activeLyricIdx >= 0 && activeLyricIdx < lyricLines.size) {
            lyricListState.animateScrollToItem((activeLyricIdx - 1).coerceAtLeast(0))
        }
    }

    val safeDuration = max(1L, durationMs)
    val safePosition = positionMs.coerceIn(0L, safeDuration)
    val progress = if (durationMs > 0L) (safePosition.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f) else 0f

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RhineCloseIcon(color = colors.ink, size = 18.dp)
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        0.12f to colors.paper.copy(alpha = 0.68f),
                        0.32f to colors.paper.copy(alpha = 0.88f),
                        1.00f to colors.paper.copy(alpha = 0.96f),
                    ),
                )
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(colors.amber),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "TRACK RECORD / 唱片档案",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 9.sp,
                        letterSpacing = 0.6.sp,
                    )
                }
                Text(
                    text = "%02d / %02d".format(selectedIdx + 1, max(1, totalCount)),
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                )
            }

            Spacer(Modifier.height(8.dp))

            if (showLyrics) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .background(colors.surface.copy(alpha = 0.78f))
                        .border(0.7.dp, colors.line)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    if (lyricLines.isEmpty()) {
                        Text(
                            text = "暂无时间轴歌词 · ${track?.title ?: "等待音轨"}",
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 12.sp,
                        )
                    } else {
                        LazyColumn(state = lyricListState, modifier = Modifier.fillMaxSize()) {
                            itemsIndexed(lyricLines) { idx, line ->
                                val isCurrent = idx == activeLyricIdx
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            if (line.timeMs > 0L) onSeekTo(line.timeMs)
                                        }
                                        .padding(vertical = 3.dp),
                                ) {
                                    Text(
                                        text = buildLyricText(
                                            line = line,
                                            isCurrent = isCurrent,
                                            positionMs = positionMs,
                                            wordHighlight = showWordHighlight,
                                            colors = colors,
                                        ),
                                        color = if (isCurrent) colors.amber else colors.ink.copy(alpha = 0.56f),
                                        fontFamily = if (isCurrent) fonts.bold else fonts.regular,
                                        fontSize = if (isCurrent) 13.5.sp else 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (showTranslation && line.translation.isNotBlank()) {
                                        Text(
                                            text = line.translation,
                                            color = if (isCurrent) colors.ink.copy(alpha = 0.82f) else colors.muted,
                                            fontFamily = fonts.regular,
                                            fontSize = 10.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = track?.title ?: "等待音轨",
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 23.sp,
                    lineHeight = 27.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val resolvedAlbum = albumName.ifBlank { track?.album.orEmpty() }.ifBlank {
                    track?.platform?.displayName ?: "ARCHIVE"
                }
                Text(
                    text = "${track?.artist ?: "RHINE TERMINAL"}  /  $resolvedAlbum",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagBadge(track?.platform?.displayName ?: "AUDIO", colors, fonts)
                    TagBadge(qualityTag.ifBlank { "MEDIA3 + FADE" }, colors, fonts)
                    if (isCached) {
                        TagBadge("本地缓存", colors, fonts)
                    }
                }
            }

            if (showTrackInfo) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "ID: ${track?.id ?: "-"} · MediaSession + PCM 余弦淡入淡出已启用",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                DetailStepperRow(
                    colors = colors,
                    fonts = fonts,
                    label = "音量",
                    valueLabel = "${(volume.coerceIn(0f, 1f) * 100).toInt()}%",
                    onDecrement = { onStepVolume(-0.1f) },
                    onIncrement = { onStepVolume(0.1f) },
                )
                DetailStepperRow(
                    colors = colors,
                    fonts = fonts,
                    label = "歌词校准",
                    valueLabel = if (lyricOffsetMs == 0L) "0 ms" else "%+d ms".format(lyricOffsetMs),
                    onDecrement = { onAdjustOffset(-50L) },
                    onIncrement = { onAdjustOffset(50L) },
                    onReset = if (lyricOffsetMs != 0L) onResetOffset else null,
                )
            }

            Spacer(Modifier.height(12.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .pointerInput(durationMs) {
                            detectTapGestures { offset ->
                                if (durationMs > 0L && size.width > 0) {
                                    val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    onSeekTo((durationMs * fraction).toLong())
                                }
                            }
                        }
                        .pointerInput(durationMs) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                if (durationMs > 0L && size.width > 0) {
                                    val fraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    onSeekTo((durationMs * fraction).toLong())
                                }
                            }
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val lineY = size.height * 0.34f
                        val w = size.width
                        drawLine(
                            color = colors.line,
                            start = Offset(0f, lineY),
                            end = Offset(w, lineY),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                        drawLine(
                            color = colors.ink,
                            start = Offset(0f, lineY),
                            end = Offset(w * progress, lineY),
                            strokeWidth = 2.dp.toPx(),
                        )
                        drawCircle(
                            color = colors.amber,
                            radius = 3.5.dp.toPx(),
                            center = Offset(w * progress, lineY),
                        )
                        val tickCount = 20
                        for (i in 0..tickCount) {
                            val tx = w * (i.toFloat() / tickCount.toFloat())
                            val major = i % 5 == 0
                            val tickTop = lineY + 4.dp.toPx()
                            val tickBottom = tickTop + if (major) 7.dp.toPx() else 4.dp.toPx()
                            val passed = (i.toFloat() / tickCount.toFloat()) <= progress
                            drawLine(
                                color = if (passed) colors.ink.copy(alpha = 0.72f) else colors.line,
                                start = Offset(tx, tickTop),
                                end = Offset(tx, tickBottom),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatMs(safePosition),
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 9.5.sp,
                    )
                    Text(
                        text = if (durationMs > 0L) "-${formatMs(safeDuration - safePosition)}" else "--:--",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 9.5.sp,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TRANSPORT / 播放控制",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.6.sp,
                )
                Text(
                    text = if (isPlaying) "PLAYING" else "PAUSED",
                    color = if (isPlaying) colors.amber else colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.6.sp,
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onPrev,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    RhineSkipIcon(color = colors.ink, isNext = false, size = 20.dp)
                }

                DetailTransportRings(
                    isPlaying = isPlaying,
                    colors = colors,
                    onClick = onTogglePlay,
                    speedScale = cdRotationSpeed,
                )

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onNext,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    RhineSkipIcon(color = colors.ink, isNext = true, size = 20.dp)
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.7.dp)
                    .background(colors.line),
            )
            Spacer(Modifier.height(8.dp))

            if (supportsLibraryActions || supportsComments) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (supportsLibraryActions) {
                        DetailBottomAction(
                            label = if (isLiked) "已喜欢" else "喜欢",
                            active = isLiked,
                            colors = colors,
                            fonts = fonts,
                            onClick = onToggleLike,
                        )
                        DetailBottomAction(
                            label = "添加到歌单",
                            active = false,
                            colors = colors,
                            fonts = fonts,
                            onClick = onOpenAddToPlaylist,
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    if (supportsComments) {
                        DetailBottomAction(
                            label = "评论",
                            active = false,
                            colors = colors,
                            fonts = fonts,
                            onClick = onOpenComments,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.6.dp)
                        .background(colors.line),
                )
                Spacer(Modifier.height(4.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DetailBottomAction(
                    label = if (showLyrics) "封面" else "歌词",
                    active = showLyrics,
                    colors = colors,
                    fonts = fonts,
                    onClick = { showLyrics = !showLyrics },
                )
                DetailBottomAction(
                    label = playbackMode.label,
                    active = false,
                    colors = colors,
                    fonts = fonts,
                    onClick = onCycleMode,
                )
                DetailBottomAction(
                    label = "队列",
                    active = false,
                    colors = colors,
                    fonts = fonts,
                    onClick = onOpenQueue,
                )
                DetailBottomAction(
                    label = "更多",
                    active = showTrackInfo,
                    colors = colors,
                    fonts = fonts,
                    onClick = { showTrackInfo = !showTrackInfo },
                )
            }
        }
    }
}

/** 当前句逐字高亮：已唱完的字用琥珀色，正在唱的用墨色，未到的字降低透明度。 */
private fun buildLyricText(
    line: LyricLine,
    isCurrent: Boolean,
    positionMs: Long,
    wordHighlight: Boolean,
    colors: RhineColors,
): AnnotatedString {
    if (!wordHighlight || !isCurrent || line.words.isEmpty()) return AnnotatedString(line.text)
    return buildAnnotatedString {
        line.words.forEach { word ->
            val color = when {
                positionMs >= word.endMs -> colors.amber
                positionMs >= word.startMs -> colors.ink
                else -> colors.amber.copy(alpha = 0.5f)
            }
            withStyle(SpanStyle(color = color)) { append(word.text) }
        }
    }
}

@Composable
private fun TagBadge(
    text: String,
    colors: RhineColors,
    fonts: RhineFonts,
) {
    Box(
        modifier = Modifier
            .border(0.7.dp, colors.line)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = 8.5.sp,
            letterSpacing = 0.5.sp,
        )
    }
}

@Composable
private fun DetailBottomAction(
    label: String,
    active: Boolean,
    colors: RhineColors,
    fonts: RhineFonts,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        color = if (active) colors.amber else colors.ink.copy(alpha = 0.78f),
        fontFamily = if (active) fonts.bold else fonts.regular,
        fontSize = 11.5.sp,
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun DetailStepperRow(
    colors: RhineColors,
    fonts: RhineFonts,
    label: String,
    valueLabel: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onReset: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = 10.5.sp,
            modifier = Modifier.weight(1f),
        )
        if (onReset != null) {
            Text(
                text = "重置",
                color = colors.amber,
                fontFamily = fonts.regular,
                fontSize = 10.5.sp,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onReset,
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        DetailStepButton(text = "−", colors = colors, fonts = fonts, onClick = onDecrement)
        Text(
            text = valueLabel,
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = 10.5.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(64.dp),
        )
        DetailStepButton(text = "+", colors = colors, fonts = fonts, onClick = onIncrement)
    }
}

@Composable
private fun DetailStepButton(
    text: String,
    colors: RhineColors,
    fonts: RhineFonts,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp, 30.dp)
            .background(colors.surface)
            .border(0.6.dp, colors.line)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = 14.sp,
        )
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val m = totalSec / 60
    val s = totalSec % 60
    return "%02d:%02d".format(m, s)
}
