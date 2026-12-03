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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.protocol.MusicTrack
import kotlin.math.max

data class LyricLine(
    val timeMs: Long,
    val text: String,
)

private val LRC_TAG_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")

fun parseLrcLines(raw: String): List<LyricLine> {
    if (raw.isBlank()) return emptyList()
    val result = mutableListOf<LyricLine>()
    for (line in raw.lines()) {
        val matches = LRC_TAG_REGEX.findAll(line).toList()
        val text = line.replace(LRC_TAG_REGEX, "").trim()
        if (text.isEmpty() || text.startsWith("[")) continue
        if (matches.isEmpty()) {
            result += LyricLine(timeMs = 0L, text = text)
        } else {
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                result += LyricLine(timeMs = min * 60_000L + sec * 1_000L + ms, text = text)
            }
        }
    }
    return result.sortedBy { it.timeMs }
}

/**
 * 莱茵生命竖屏歌曲详情页（支持时间轴逐句高亮歌词 + 点击跳转进度 + 播放控制双环）。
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
    lyricsRaw: String,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onCycleMode: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showLyrics by remember { mutableStateOf(false) }
    var showTrackInfo by remember { mutableStateOf(false) }

    val lyricLines = remember(lyricsRaw) { parseLrcLines(lyricsRaw) }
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
                        .height(98.dp)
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
                                Text(
                                    text = line.text,
                                    color = if (isCurrent) colors.amber else colors.ink.copy(alpha = 0.56f),
                                    fontFamily = if (isCurrent) fonts.bold else fonts.regular,
                                    fontSize = if (isCurrent) 13.5.sp else 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (line.timeMs > 0L) onSeekTo(line.timeMs)
                                        }
                                        .padding(vertical = 3.dp),
                                )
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

private fun formatMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val m = totalSec / 60
    val s = totalSec % 60
    return "%02d:%02d".format(m, s)
}
