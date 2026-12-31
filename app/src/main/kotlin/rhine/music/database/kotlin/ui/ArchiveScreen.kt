package rhine.music.database.kotlin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.protocol.MusicTrack
import kotlin.math.abs

/**
 * 莱茵生命竖屏资料库主界面 Overlay（支持全平台统一轨道模型与动态资料库配置槽）。
 */
@Composable
fun ArchiveScreen(
    colors: RhineColors,
    fonts: RhineFonts,
    visibleTabs: List<ArchiveTabSlot>,
    activeTab: ArchiveTabSlot,
    onSelectTab: (ArchiveTabSlot) -> Unit,
    tracks: List<MusicTrack>,
    selectedIdx: Int,
    listState: LazyListState,
    onPlayAll: () -> Unit,
    /** 把当前栏整单手动缓存到本地。 */
    onCacheAll: () -> Unit = {},
    onSelectTrack: (Int) -> Unit,
    onOpenDetail: () -> Unit,
    onScrollStep: (Int) -> Unit,
    trackLoop: Boolean = true,
    archiveMaskPercent: Int = 50,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    // 一格 ≈ 列表里一行的高度：手指走多少列表就跟着走多少（1:1），松手后按惯性继续滑。
    val stepPx = with(density) { 46.dp.toPx() }
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val trackScrollState = rememberScrollableState { delta ->
        if (!trackLoop && tracks.isNotEmpty() &&
            ((selectedIdx <= 0 && delta > 0f) || (selectedIdx >= tracks.lastIndex && delta < 0f))
        ) {
            dragAccum = 0f
            return@rememberScrollableState 0f
        }
        dragAccum += delta
        val steps = (dragAccum / stepPx).toInt()
        if (steps != 0) {
            // scrollable 的 delta 与手指同向（手指上滑为负），取反后与旧手势一致：
            // 手指上滑 → 选中项下移，列表内容跟着手指走。
            onScrollStep(-steps)
            // 余量留在累加器里：慢拖与惯性滑行都不会因为取整而丢步。
            dragAccum -= steps * stepPx
        }
        delta
    }

    LaunchedEffect(selectedIdx, tracks.firstOrNull()?.cacheKey, tracks.size) {
        if (selectedIdx in tracks.indices) {
            // 对齐上游 iOS：选中项固定在第 2 槽，上下都能看到相邻曲目。
            listState.animateScrollToItem((selectedIdx - 1).coerceAtLeast(0))
        } else if (tracks.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    val glass = colors.isGlass
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (glass) {
                    Modifier.background(
                        Brush.verticalGradient(
                            0.00f to colors.paper.copy(alpha = 0.56f),
                            0.20f to colors.paper.copy(alpha = 0.22f),
                            0.32f to Color.Transparent,
                        ),
                    )
                } else {
                    Modifier
                },
            )
            .rhineStatusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column {
                    Text(
                        text = "RHINE LAB",
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 18.sp,
                        letterSpacing = 0.8.sp,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = "MUSIC ARCHIVE / 音乐资料库",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 8.sp,
                        letterSpacing = 0.5.sp,
                    )
                }
                Text(
                    text = "AUDIO TERMINAL / RL–004",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 8.sp,
                    letterSpacing = 0.4.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.7.dp)
                    .background(colors.line.copy(alpha = if (glass) 0.55f else 1f)),
            )
        }

        if (visibleTabs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (glass) 12.dp else if (visibleTabs.size >= 5) 14.dp else 20.dp,
                        vertical = if (glass) 2.dp else 0.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(if (glass || visibleTabs.size >= 5) 4.dp else 8.dp),
            ) {
                visibleTabs.forEach { tab ->
                    val active = tab.key == activeTab.key
                    val tabWeight = tab.title.sumOf { ch ->
                        when {
                            ch.code > 127 -> 10
                            ch == ' ' -> 4
                            else -> 6
                        }
                    }.coerceAtLeast(30).toFloat()
                    if (glass) {
                        Box(
                            modifier = Modifier
                                .weight(tabWeight)
                                .glassPill(colors, selected = active)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onSelectTab(tab) },
                                )
                                .padding(horizontal = 3.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tab.title,
                                color = if (active) colors.ink else colors.muted,
                                fontFamily = if (active) fonts.bold else fonts.regular,
                                fontSize = if (visibleTabs.size >= 5) 9.5.sp else 10.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(tabWeight)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onSelectTab(tab) },
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = tab.title,
                                color = if (active) colors.ink else colors.muted,
                                fontFamily = if (active) fonts.bold else fonts.regular,
                                fontSize = if (visibleTabs.size >= 5) 10.5.sp else 11.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (active) 2.5.dp else 0.7.dp)
                                    .background(if (active) colors.amber else colors.line),
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = activeTab.title,
                color = colors.ink,
                fontFamily = fonts.bold,
                fontSize = if (glass) {
                    if (activeTab.title.length >= 5) 18.5.sp else 20.sp
                } else {
                    if (activeTab.title.length >= 5) 19.5.sp else 23.sp
                },
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .then(
                            if (glass) Modifier.glassPill(colors).padding(horizontal = 9.dp, vertical = 5.dp)
                            else Modifier.padding(vertical = 4.dp, horizontal = 4.dp),
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onCacheAll,
                        ),
                ) {
                    Text(
                        text = "⬇ 缓存本单",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .then(
                            if (glass) Modifier.glassPill(colors, selected = true).padding(horizontal = 9.dp, vertical = 5.dp)
                            else Modifier.padding(vertical = 4.dp, horizontal = 4.dp),
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onPlayAll,
                        ),
                ) {
                    RhineTriangleIcon(color = colors.ink, filled = false, size = 11.dp, strokeWidth = 1.3.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "播放全部",
                        color = colors.ink,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        val maskScale = (archiveMaskPercent.coerceIn(0, 100) / 50f).coerceIn(0.15f, 1.8f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (glass) {
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.18f to colors.paper.copy(alpha = (0.44f * maskScale).coerceIn(0.08f, 0.80f)),
                            0.60f to colors.paper.copy(alpha = (0.68f * maskScale).coerceIn(0.18f, 0.88f)),
                            1.00f to colors.paper.copy(alpha = (0.82f * maskScale).coerceIn(0.28f, 0.94f)),
                        )
                    } else {
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.22f to colors.paper.copy(alpha = (0.48f * maskScale).coerceIn(0.05f, 0.92f)),
                            0.68f to colors.paper.copy(alpha = (0.84f * maskScale).coerceIn(0.15f, 0.98f)),
                            1.00f to colors.paper.copy(alpha = (0.94f * maskScale).coerceIn(0.25f, 1.00f)),
                        )
                    },
                )
                .padding(top = 12.dp, bottom = 6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = "上下滑动浏览 / TRACK INDEX",
                    color = if (glass) colors.ink.copy(alpha = 0.78f) else colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                    letterSpacing = 0.5.sp,
                )
                Text(
                    text = if (tracks.isEmpty()) {
                        "00 / 00"
                    } else {
                        "%02d / %02d".format(
                            (selectedIdx + 1).coerceAtMost(tracks.size),
                            tracks.size,
                        )
                    },
                    color = if (glass) colors.ink.copy(alpha = 0.78f) else colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                    letterSpacing = 0.5.sp,
                )
            }

            Spacer(Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(0.9.dp)
                    .background(colors.ink.copy(alpha = 0.80f)),
            )

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                state = listState,
                userScrollEnabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .scrollable(
                        state = trackScrollState,
                        orientation = Orientation.Vertical,
                    ),
            ) {
                if (tracks.isEmpty()) {
                    item {
                        Text(
                            text = if (activeTab.dataSource == "current_playlist") {
                                "当前歌单为空 · 播放任意列表后在此显示"
                            } else {
                                "暂无曲目 · 请检查网络连接或登录状态"
                            },
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 26.dp),
                        )
                    }
                }
                itemsIndexed(tracks, key = { index, item -> "${index}_${item.cacheKey}" }) { index, item ->
                    val active = index == selectedIdx
                    val dist = abs(index - selectedIdx)
                    val titleAlpha = when {
                        active -> 1f
                        dist == 1 -> 0.70f
                        dist == 2 -> 0.44f
                        else -> 0.28f
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .height(IntrinsicSize.Min)
                            .then(
                                if (active && glass) {
                                    Modifier.liquidGlass(
                                        shape = RoundedCornerShape(12.dp),
                                        base = colors.amber,
                                        opacity = 0.20f,
                                        borderAlpha = 0.45f,
                                        borderWidth = 0.9.dp,
                                        accentBorder = true,
                                    )
                                } else if (active) {
                                    Modifier.background(colors.amber.copy(alpha = 0.14f))
                                } else {
                                    Modifier
                                },
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (active) {
                                    onOpenDetail()
                                } else {
                                    onSelectTrack(index)
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (active) {
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .fillMaxHeight()
                                    .background(colors.amber),
                            )
                            Spacer(Modifier.width(12.dp))
                        } else {
                            Spacer(Modifier.width(14.5.dp))
                        }

                        Text(
                            text = "%02d".format(index + 1),
                            color = colors.muted.copy(alpha = titleAlpha),
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                            modifier = Modifier.width(26.dp),
                        )

                        Text(
                            text = item.title,
                            color = colors.ink.copy(alpha = titleAlpha),
                            fontFamily = if (active) fonts.bold else fonts.regular,
                            fontSize = if (active) 18.sp else 14.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = if (active) 15.dp else 13.dp),
                        )

                        if (active) {
                            Spacer(Modifier.width(8.dp))
                            RhineArrowRightIcon(
                                color = colors.ink.copy(alpha = 0.85f),
                                size = 16.dp,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
