package rhine.music.database.kotlin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.data.RhineAppSettings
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
    trackListHeightDp: Int = RhineAppSettings.DEFAULT_ARCHIVE_TRACK_LIST_HEIGHT_DP,
    isAdjustingHeight: Boolean = false,
    onPreviewHeightChange: (Int) -> Unit = {},
    onConfirmHeight: (Int) -> Unit = {},
    onCancelHeight: () -> Unit = {},
    onResetHeight: () -> Unit = {},
    onQueueTopRatio: (Float) -> Unit = {},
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

    val glass = colors.isGlass
    val hasLiveGlass = glass && LocalGlassPanelHost.current != null
    val bottomInset = LocalGlassBottomInset.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val bottomInsetDp = bottomInset.value
        val rootHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val effectiveViewportDp = (maxHeight.value - bottomInsetDp).coerceAtLeast(320f)
        val maxTrackHeightDp = (effectiveViewportDp - if (isAdjustingHeight) 285f else 245f)
            .coerceAtLeast(RhineAppSettings.MIN_ARCHIVE_TRACK_LIST_HEIGHT_DP.toFloat())
        val effectiveTrackHeightDp = RhineAppSettings.clampArchiveTrackListHeightDp(
            rawDp = trackListHeightDp.toFloat(),
            maxAvailableDp = maxTrackHeightDp,
        )

        LaunchedEffect(selectedIdx, tracks.firstOrNull()?.cacheKey, tracks.size, effectiveTrackHeightDp) {
            if (selectedIdx in tracks.indices) {
                // 对齐上游 iOS：正常高度时选中项固定在第 2 槽；高度偏矮时直接贴顶保证可见。
                val targetIdx = if (effectiveTrackHeightDp < 130) selectedIdx else (selectedIdx - 1).coerceAtLeast(0)
                listState.animateScrollToItem(targetIdx)
            } else if (tracks.isNotEmpty()) {
                listState.scrollToItem(0)
            }
        }

        val latestHeightDp = rememberUpdatedState(effectiveTrackHeightDp)
        val latestMaxHeightDp = rememberUpdatedState(maxTrackHeightDp)
        val latestOnPreview = rememberUpdatedState(onPreviewHeightChange)
        var dragStartHeightDp by remember { mutableFloatStateOf(effectiveTrackHeightDp.toFloat()) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (glass) {
                        Modifier.background(
                            Brush.verticalGradient(
                                0.00f to colors.paper.copy(alpha = if (hasLiveGlass) 0.42f else 0.56f),
                                0.18f to colors.paper.copy(alpha = if (hasLiveGlass) 0.14f else 0.22f),
                                0.28f to Color.Transparent,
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
            val segmentedShape = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (glass) 16.dp else if (visibleTabs.size >= 5) 14.dp else 20.dp,
                        vertical = if (glass) 2.dp else 0.dp,
                    )
                    .then(
                        if (glass) {
                            Modifier
                                .liquidGlassBackdrop("glass_archive_tabs", 24.dp, enabled = hasLiveGlass)
                                .liquidGlass(
                                    shape = segmentedShape,
                                    base = colors.paper,
                                    opacity = 0.50f,
                                    borderAlpha = 0.30f,
                                    liveBackdrop = hasLiveGlass,
                                )
                                .padding(3.dp)
                        } else {
                            Modifier
                        },
                    ),
                horizontalArrangement = Arrangement.spacedBy(if (glass) 2.dp else if (visibleTabs.size >= 5) 4.dp else 8.dp),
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
                                .clip(segmentedShape)
                                .then(
                                    if (active) {
                                        Modifier
                                            .background(colors.amber.copy(alpha = if (hasLiveGlass) 0.26f else 0.22f), segmentedShape)
                                            .border(0.75.dp, colors.amber.copy(alpha = 0.58f), segmentedShape)
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onSelectTab(tab) },
                                )
                                .padding(horizontal = 4.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tab.title,
                                color = if (active) colors.ink else colors.ink.copy(alpha = 0.66f),
                                fontFamily = if (active) fonts.bold else fonts.regular,
                                fontSize = if (visibleTabs.size >= 5) 9.8.sp else 10.8.sp,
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
                            if (glass) {
                                Modifier
                                    .liquidGlassBackdrop("glass_archive_cache", 20.dp, enabled = hasLiveGlass)
                                    .liquidGlass(
                                        shape = RoundedCornerShape(50),
                                        base = colors.surface,
                                        opacity = 0.50f,
                                        borderAlpha = 0.28f,
                                        liveBackdrop = hasLiveGlass,
                                    )
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            } else {
                                Modifier.padding(vertical = 4.dp, horizontal = 4.dp)
                            },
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
                            if (glass) {
                                Modifier
                                    .liquidGlassBackdrop("glass_archive_play", 20.dp, accent = 0.7f, enabled = hasLiveGlass)
                                    .liquidGlass(
                                        shape = RoundedCornerShape(50),
                                        base = colors.amber,
                                        opacity = 0.24f,
                                        borderAlpha = 0.58f,
                                        accentBorder = true,
                                        liveBackdrop = hasLiveGlass,
                                    )
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            } else {
                                Modifier.padding(vertical = 4.dp, horizontal = 4.dp)
                            },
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

        if (isAdjustingHeight) {
            ArchiveHeightAdjustBanner(
                colors = colors,
                fonts = fonts,
                glass = glass,
                hasLiveGlass = hasLiveGlass,
                heightDp = effectiveTrackHeightDp,
                onReset = onResetHeight,
                onCancel = onCancelHeight,
                onConfirm = { onConfirmHeight(effectiveTrackHeightDp) },
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        val maskScale = (archiveMaskPercent.coerceIn(0, 100) / 50f).coerceIn(0.15f, 1.8f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    onQueueTopRatio((coords.positionInRoot().y / rootHeightPx).coerceIn(0.25f, 0.92f))
                }
                .background(
                    if (glass) {
                        val m = maskScale.coerceIn(0.45f, 1.25f)
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.16f to colors.paper.copy(alpha = (0.46f * m).coerceIn(0.20f, 0.72f)),
                            0.50f to colors.paper.copy(alpha = (0.70f * m).coerceIn(0.36f, 0.88f)),
                            1.00f to colors.paper.copy(alpha = (0.86f * m).coerceIn(0.52f, 0.96f)),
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
                .padding(top = if (isAdjustingHeight) 0.dp else 12.dp, bottom = 6.dp + bottomInset),
        ) {
            if (isAdjustingHeight) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "拖动调节资料库播放队列高度" }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    dragStartHeightDp = latestHeightDp.value.toFloat()
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    // 手指上拖（dragAmount < 0）增加队列高度，下拖减小高度（1:1 跟随）
                                    dragStartHeightDp = (dragStartHeightDp - dragAmount / density.density)
                                        .coerceIn(
                                            RhineAppSettings.MIN_ARCHIVE_TRACK_LIST_HEIGHT_DP.toFloat(),
                                            latestMaxHeightDp.value,
                                        )
                                    latestOnPreview.value(
                                        RhineAppSettings.clampArchiveTrackListHeightDp(
                                            dragStartHeightDp,
                                            latestMaxHeightDp.value,
                                        ),
                                    )
                                },
                            )
                        }
                        .padding(top = 6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to colors.amber.copy(alpha = 0f),
                                        0.5f to colors.amber.copy(alpha = 0.24f),
                                        1.0f to colors.amber.copy(alpha = 0f),
                                    ),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .height(2.dp)
                                .background(colors.amber),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 7.dp, bottom = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(52.dp)
                                .height(4.5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(colors.amber),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "⇅ 上下拖动边界调节队列高度",
                            color = colors.amber,
                            fontFamily = fonts.demibold,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.3.sp,
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(colors.amber.copy(alpha = if (glass) 0.24f else 0.16f))
                                .border(0.8.dp, colors.amber.copy(alpha = 0.65f), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "$effectiveTrackHeightDp dp",
                                color = colors.amber,
                                fontFamily = fonts.bold,
                                fontSize = 10.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .height(0.9.dp)
                            .background(colors.amber.copy(alpha = 0.75f)),
                    )
                    Spacer(Modifier.height(10.dp))
                }
            } else {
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
                                (selectedIdx + 1).coerceIn(1, tracks.size),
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
            }

            LazyColumn(
                state = listState,
                userScrollEnabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(effectiveTrackHeightDp.dp)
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
                                    Modifier
                                        .liquidGlassBackdrop("glass_archive_selected", 12.dp, accent = 0.55f, enabled = hasLiveGlass)
                                        .liquidGlass(
                                            shape = RoundedCornerShape(12.dp),
                                            base = colors.amber,
                                            opacity = 0.20f,
                                            borderAlpha = 0.45f,
                                            borderWidth = 0.9.dp,
                                            accentBorder = true,
                                            liveBackdrop = hasLiveGlass,
                                        )
                                } else if (active) {
                                    Modifier.background(colors.amber.copy(alpha = 0.14f))
                                } else {
                                    Modifier
                                },
                            )
                            .clickable(
                                enabled = !isAdjustingHeight,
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
                        if (active && glass) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 10.dp)
                                    .width(3.dp)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(colors.amber),
                            )
                            Spacer(Modifier.width(10.dp))
                        } else if (active) {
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
}

@Composable
private fun ArchiveHeightAdjustBanner(
    colors: RhineColors,
    fonts: RhineFonts,
    glass: Boolean,
    hasLiveGlass: Boolean,
    heightDp: Int,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val barShape = RoundedCornerShape(16.dp)
    val pillShape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .then(
                if (glass) {
                    Modifier
                        .liquidGlassBackdrop("glass_archive_resize_bar", 16.dp, accent = 0.5f, enabled = hasLiveGlass)
                        .liquidGlass(
                            shape = barShape,
                            base = colors.paper,
                            opacity = 0.58f,
                            borderAlpha = 0.55f,
                            accentBorder = true,
                            liveBackdrop = hasLiveGlass,
                        )
                } else {
                    Modifier
                        .clip(barShape)
                        .background(colors.surface.copy(alpha = 0.96f), barShape)
                        .border(0.9.dp, colors.amber.copy(alpha = 0.55f), barShape)
                },
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "队列高度调节",
                color = colors.ink,
                fontFamily = fonts.demibold,
                fontSize = 11.5.sp,
                maxLines = 1,
            )
            Text(
                text = "$heightDp dp",
                color = colors.amber,
                fontFamily = fonts.bold,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(pillShape)
                    .background(colors.ink.copy(alpha = if (glass) 0.10f else 0.06f), pillShape)
                    .border(0.7.dp, colors.line, pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onReset,
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "重置",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Box(
                modifier = Modifier
                    .clip(pillShape)
                    .background(colors.ink.copy(alpha = if (glass) 0.12f else 0.07f), pillShape)
                    .border(0.7.dp, colors.line, pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onCancel,
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "取消",
                    color = colors.ink.copy(alpha = 0.85f),
                    fontFamily = fonts.regular,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Box(
                modifier = Modifier
                    .clip(pillShape)
                    .background(colors.amber.copy(alpha = if (glass) 0.30f else 0.22f), pillShape)
                    .border(0.9.dp, colors.amber.copy(alpha = 0.75f), pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onConfirm,
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "确定",
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
