package rhine.music.database.kotlin.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import rhine.music.database.kotlin.data.ScrollMemoryStore
import rhine.music.database.kotlin.protocol.MusicAlbum
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary
import rhine.music.database.kotlin.protocol.MusicTrack

/** 发现页标签页（对齐 Qt `discoverTabs` 的 id / label）。 */
data class DiscoverTab(val id: String, val label: String)

/** 标签下方的工具 chip（对齐 Qt `DiscoverMusicCard::Model::tools`）。 */
data class DiscoverTool(val id: String, val label: String)

/** 分类选择器条目（对齐 Qt `Model::categories`）。 */
data class DiscoverCategory(val id: String, val name: String, val selected: Boolean = false)

/** 条目类型：无副标题时的占位文案，并决定是否给出「▶ 全部」。 */
enum class DiscoverEntryKind(val fallback: String) {
    PLAYLIST("PLAYLIST / 歌单"),
    ALBUM("ALBUM / 专辑"),
    SONG("TRACK / 歌曲"),
}

/** 发现页条目（对齐 Qt `DiscoverMusicCard::Entry`）。 */
data class DiscoverEntry(
    val index: Int,
    val key: String,
    val title: String,
    val artist: String,
    val kind: DiscoverEntryKind,
    val coverUrl: String = "",
    val playlist: MusicPlaylistSummary? = null,
    val album: MusicAlbum? = null,
    val track: MusicTrack? = null,
)

/** 歌单收藏：已收藏 id 集合、失败事件（按条目 key）与切换回调。 */
data class DiscoverFavoriteState(
    val favoritedIds: Set<String>,
    val failEvents: SharedFlow<String>,
    val onToggle: (DiscoverEntry) -> Unit,
    /** false = 当前平台没有歌单收藏写接口，不渲染心形（波点）。 */
    val enabled: Boolean = true,
) {
    fun isFavorited(entry: DiscoverEntry): Boolean = entry.playlist?.id in favoritedIds
}

internal fun List<MusicPlaylistSummary>.toDiscoverEntries(): List<DiscoverEntry> =
    mapIndexed { index, playlist ->
        DiscoverEntry(
            index = index,
            key = "playlist:${playlist.platform.id}:${playlist.id}",
            title = playlist.title,
            artist = playlist.creator,
            kind = DiscoverEntryKind.PLAYLIST,
            coverUrl = playlist.coverUrl,
            playlist = playlist,
        )
    }

internal fun List<MusicAlbum>.toDiscoverAlbumEntries(): List<DiscoverEntry> =
    mapIndexed { index, album ->
        DiscoverEntry(
            index = index,
            key = "album:${album.platform.id}:${album.id}",
            title = album.title,
            artist = album.artist,
            kind = DiscoverEntryKind.ALBUM,
            coverUrl = album.coverUrl,
            album = album,
        )
    }

internal fun List<MusicTrack>.toDiscoverTrackEntries(): List<DiscoverEntry> =
    mapIndexed { index, track ->
        DiscoverEntry(
            index = index,
            key = "song:${track.cacheKey}",
            title = track.title,
            artist = track.artist,
            kind = DiscoverEntryKind.SONG,
            coverUrl = track.coverUrl,
            track = track,
        )
    }

/** 393pt 设计坐标到当前屏宽的换算（与 Qt `ResponsiveHudCanvas::unit` 一致）。 */
@Immutable
class DiscoverMetrics(val unit: Float) {
    fun dp(value: Float): Dp = (value * unit).dp
    fun sp(value: Float): TextUnit = (value * unit).sp
}

@Composable
private fun Modifier.noRippleClickable(onClick: () -> Unit): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
}

/**
 * 发现页：按 Qt 安卓端窄屏版（`ResponsiveHudLayout::discover`，393pt 设计坐标）排版。
 * 顶部是固定页眉（terminal 页样式，不随内容滚动），下方内容区依次是标签行、
 * 工具 chip（或分类选择器）、精选卡 + 双列封面网格 / 列表行。
 */
@Composable
fun DiscoverScreen(
    colors: RhineColors,
    fonts: RhineFonts,
    title: String,
    tabs: List<DiscoverTab>,
    selectedTab: String,
    entries: List<DiscoverEntry>,
    tools: List<DiscoverTool>,
    status: String,
    loading: Boolean,
    more: Boolean,
    categoryPicker: Boolean,
    categories: List<DiscoverCategory>,
    coverCache: LruCache<String, Bitmap>,
    loadCover: suspend (String) -> Bitmap?,
    onSelectTab: (String) -> Unit,
    onOpenEntry: (DiscoverEntry) -> Unit,
    onPlayEntry: (DiscoverEntry) -> Unit,
    favorite: DiscoverFavoriteState,
    onSelectTool: (DiscoverTool) -> Unit,
    onSelectCategory: (DiscoverCategory) -> Unit,
    onLoadMore: () -> Unit,
    badgeSubtitle: String = "DISCOVER / 音乐观察",
    scrollMemoryKey: String = "discover:$selectedTab",
    wideModal: WideModalInfo? = null,
    modifier: Modifier = Modifier,
) {
    WideModalBox(wideModal, colors, fonts) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .then(if (wideModal != null && colors.isGlass) Modifier else Modifier.glassBackdrop(colors)),
        ) {
            val m = DiscoverMetrics(maxWidth.value / 393f * LocalUiScale.current)
            val heroGrid = selectedTab == "playlists" && entries.isNotEmpty() && !categoryPicker
            val plainGrid = selectedTab in setOf("charts", "albums", "categories") && entries.isNotEmpty() && !categoryPicker
            val selectedToolIds = tools.filter { it.id == "categories" && categoryPicker }.map { it.id }.toSet()

            val restoredScroll = remember(scrollMemoryKey) { ScrollMemoryStore.restore(scrollMemoryKey) }
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = restoredScroll.first,
                initialFirstVisibleItemScrollOffset = restoredScroll.second,
            )
            DisposableEffect(scrollMemoryKey) {
                onDispose {
                    ScrollMemoryStore.save(
                        scrollMemoryKey,
                        listState.firstVisibleItemIndex,
                        listState.firstVisibleItemScrollOffset,
                    )
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                if (wideModal == null) DiscoverTerminalHeader(title, badgeSubtitle, colors, fonts, m)
                DiscoverTabs(tabs, selectedTab, colors, fonts, m, onSelectTab)
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 14.dp,
                        bottom = 14.dp + LocalGlassBottomInset.current,
                    ),
                ) {
                    when {
                        categoryPicker -> item {
                            if (tools.isNotEmpty()) {
                                DiscoverToolChips(tools, selectedToolIds, colors, fonts, m, onSelectTool)
                                Spacer(Modifier.height(10.dp))
                            }
                            DiscoverCategoryPicker(categories, colors, fonts, m, onSelectCategory)
                        }

                        heroGrid -> {
                            item(key = "hero:${entries.first().key}") {
                                DiscoverHeroCard(entries.first(), colors, fonts, coverCache, loadCover, m, onOpenEntry, onPlayEntry, favorite)
                                Spacer(Modifier.height(18.dp))
                                DiscoverSectionHeader(
                                    number = "01",
                                    title = tabs.firstOrNull { it.id == selectedTab }?.label ?: "音乐档案",
                                    caption = "SELECTED / ${entries.size}",
                                    colors = colors,
                                    fonts = fonts,
                                    m = m,
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                            items(entries.drop(1).chunked(2), key = { pair -> "hg:${pair.joinToString(",") { it.key }}" }) { pair ->
                                DiscoverTileRow(pair, colors, fonts, coverCache, loadCover, m, onOpenEntry, onPlayEntry, favorite)
                            }
                        }

                        plainGrid -> {
                            if (tools.isNotEmpty()) {
                                item {
                                    DiscoverToolChips(tools, selectedToolIds, colors, fonts, m, onSelectTool)
                                    Spacer(Modifier.height(10.dp))
                                }
                            }
                            item(key = "pg-header:$selectedTab") {
                                DiscoverSectionHeader(
                                    number = "01",
                                    title = tabs.firstOrNull { it.id == selectedTab }?.label ?: title,
                                    caption = "INDEX / ${entries.size}",
                                    colors = colors,
                                    fonts = fonts,
                                    m = m,
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                            items(entries.chunked(2), key = { pair -> "pg:${pair.joinToString(",") { it.key }}" }) { pair ->
                                DiscoverTileRow(pair, colors, fonts, coverCache, loadCover, m, onOpenEntry, onPlayEntry, favorite)
                            }
                        }

                        else -> {
                            if (tools.isNotEmpty()) {
                                item {
                                    DiscoverToolChips(tools, selectedToolIds, colors, fonts, m, onSelectTool)
                                    Spacer(Modifier.height(10.dp))
                                }
                            }
                            items(entries, key = { it.key }) { entry ->
                                DiscoverRow(entry, colors, fonts, coverCache, loadCover, m, onOpenEntry, onPlayEntry, favorite)
                            }
                        }
                    }

                    item(key = "footer") {
                        if (status.isNotBlank() && !categoryPicker && (!loading || entries.isEmpty())) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = status,
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 11.sp,
                            )
                        }
                        if (more) {
                            Spacer(Modifier.height(12.dp))
                            DiscoverButton(if (loading) "载入中…" else "加载更多 ↓", colors, fonts, m, onLoadMore)
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
}

/**
 * 固定页眉（对齐 `MineHeader` 与 terminal 页统一节奏）。
 */
@Composable
private fun DiscoverTerminalHeader(
    title: String,
    badgeSubtitle: String,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (colors.isGlass) Modifier else Modifier.background(colors.paper))
            .rhineStatusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column {
                Text(
                    text = "RHINE LAB",
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 17.sp,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "AUDIO TERMINAL",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 7.5.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "RL–004",
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 7.5.sp,
                maxLines = 1,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = 24.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(26.dp)
                    .height(15.dp)
                    .background(colors.amber, RoundedCornerShape(3.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "02",
                    color = if (colors.isGlass) colors.paper else colors.ink,
                    fontFamily = fonts.demibold,
                    fontSize = 8.5.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = badgeSubtitle,
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(colors.ink),
        )
    }
}

/** 单行横向可滚动标签栏，选中项带琥珀色底指示条（玻璃主题下使用胶囊选中态）并自动滚入视野。 */
@Composable
private fun DiscoverTabs(
    tabs: List<DiscoverTab>,
    selectedTab: String,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
    onSelect: (String) -> Unit,
) {
    val selectedIndex = tabs.indexOfFirst { it.id == selectedTab }.coerceAtLeast(0)
    val rowState = rememberLazyListState()
    LaunchedEffect(selectedIndex, tabs.size) {
        if (tabs.isNotEmpty()) {
            rowState.animateScrollToItem(selectedIndex)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (colors.isGlass) Modifier else Modifier.background(colors.paper)),
    ) {
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(if (colors.isGlass) 8.dp else 18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            itemsIndexed(tabs, key = { _, tab -> tab.id }) { _, tab ->
                val active = tab.id == selectedTab
                if (colors.isGlass) {
                    Box(
                        modifier = Modifier
                            .glassPill(colors, selected = active)
                            .noRippleClickable { onSelect(tab.id) }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            color = if (active) colors.ink else colors.muted,
                            fontFamily = if (active) fonts.demibold else fonts.regular,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .noRippleClickable { onSelect(tab.id) }
                            .padding(top = 4.dp),
                    ) {
                        Text(
                            text = tab.label,
                            color = if (active) colors.ink else colors.muted,
                            fontFamily = if (active) fonts.bold else fonts.regular,
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .width(if (active) 24.dp else 0.dp)
                                .height(2.5.dp)
                                .background(colors.amber, RoundedCornerShape(2.dp)),
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(0.6.dp)
                .background(colors.line),
        )
    }
}

/** 分类选择器：3 列 chip。 */
@Composable
private fun DiscoverCategoryPicker(
    categories: List<DiscoverCategory>,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
    onSelect: (DiscoverCategory) -> Unit,
) {
    val rows = (categories.size + 2) / 3
    Column {
        for (row in 0 until rows) {
            Row {
                for (column in 0 until 3) {
                    val category = categories.getOrNull(row * 3 + column)
                    if (category != null) {
                        DiscoverChip(
                            label = category.name,
                            selected = category.selected,
                            colors = colors,
                            fonts = fonts,
                            m = m,
                            modifier = Modifier
                                .width(m.dp(113f))
                                .height(m.dp(36f)),
                            onClick = { onSelect(category) },
                        )
                    } else {
                        Spacer(Modifier.width(m.dp(113f)))
                    }
                    if (column < 2) Spacer(Modifier.width(m.dp(7f)))
                }
            }
            if (row < rows - 1) Spacer(Modifier.height(m.dp(8f)))
        }
    }
}

/** 工具 chip：2 列（列步距 181 = 172 + 9，行步距 44 = 36 + 8）。 */
@Composable
private fun DiscoverToolChips(
    tools: List<DiscoverTool>,
    selectedIds: Set<String>,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
    onSelect: (DiscoverTool) -> Unit,
) {
    val rows = (tools.size + 1) / 2
    Column {
        for (row in 0 until rows) {
            Row {
                for (column in 0 until 2) {
                    val tool = tools.getOrNull(row * 2 + column)
                    if (tool != null) {
                        DiscoverChip(
                            label = tool.label,
                            selected = tool.id in selectedIds,
                            colors = colors,
                            fonts = fonts,
                            m = m,
                            modifier = Modifier
                                .width(m.dp(172f))
                                .height(m.dp(36f)),
                            onClick = { onSelect(tool) },
                        )
                    } else {
                        Spacer(Modifier.width(m.dp(172f)))
                    }
                    if (column == 0) Spacer(Modifier.width(m.dp(9f)))
                }
            }
            if (row < rows - 1) Spacer(Modifier.height(m.dp(8f)))
        }
        // 末行补 8pt，使整块高度等于 行数 × 44（上游 chip 行距 44）。
        Spacer(Modifier.height(m.dp(8f)))
    }
}

/** chip：未选 = line 边框 + muted 字；选中 = raised 底 + muted 边框 + ink 字。 */
@Composable
private fun DiscoverChip(
    label: String,
    selected: Boolean,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .then(
                if (colors.isGlass) {
                    Modifier.glassPill(colors, selected = selected)
                } else {
                    val chipShape = RoundedCornerShape(10.dp)
                    Modifier
                        .clip(chipShape)
                        .then(if (selected) Modifier.background(colors.raised, chipShape) else Modifier)
                        .border(0.7.dp, if (selected) colors.muted else colors.line, chipShape)
                },
            )
            .noRippleClickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = if (selected) colors.ink else colors.muted,
            fontFamily = fonts.regular,
            fontSize = m.sp(11f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = m.dp(9f), top = m.dp(12f)),
        )
    }
}

/**
 * 精选卡（今日精选）：左侧 3.dp 琥珀强调条 + 文本与操作按钮；右侧 96.dp 圆角封面。
 */
@Composable
private fun DiscoverHeroCard(
    entry: DiscoverEntry,
    colors: RhineColors,
    fonts: RhineFonts,
    coverCache: LruCache<String, Bitmap>,
    loadCover: suspend (String) -> Bitmap?,
    m: DiscoverMetrics,
    onOpen: (DiscoverEntry) -> Unit,
    onPlay: (DiscoverEntry) -> Unit,
    favorite: DiscoverFavoriteState,
) {
    val cardShape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .then(
                if (colors.isGlass) {
                    Modifier.glassCard(colors, cornerRadius = 14.dp, opacity = 0.56f)
                } else {
                    Modifier
                        .background(colors.surface, cardShape)
                        .border(0.7.dp, colors.line, cardShape)
                },
            )
            .noRippleClickable { onOpen(entry) }
            .height(126.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(colors.amber),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "FEATURED / 今日精选",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 8.5.sp,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = entry.title,
                    color = colors.ink,
                    fontFamily = fonts.demibold,
                    fontSize = 15.5.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = entry.artist.ifBlank { entry.kind.fallback },
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.kind == DiscoverEntryKind.PLAYLIST) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.amber)
                            .noRippleClickable { onPlay(entry) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "▶ 播放全部",
                            color = if (colors.isGlass) colors.paper else Color.White,
                            fontFamily = fonts.demibold,
                            fontSize = 10.sp,
                            maxLines = 1,
                        )
                    }
                    if (favorite.enabled) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(colors.raised.copy(alpha = 0.85f))
                                .border(0.6.dp, colors.line, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            DiscoverFavoriteButton(
                                favorited = favorite.isFavorited(entry),
                                failEvents = favorite.failEvents,
                                entryKey = entry.key,
                                colors = colors,
                                m = m,
                                onToggle = { favorite.onToggle(entry) },
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
            }
        }
        Box(modifier = Modifier.padding(end = 14.dp)) {
            DiscoverCover(
                url = entry.coverUrl,
                size = 96.dp,
                colors = colors,
                coverCache = coverCache,
                loadCover = loadCover,
                cornerRadius = 10.dp,
            )
        }
    }
}

/** 分组标题：墨色编号块 + 中文标题 + 右侧英文说明。 */
@Composable
private fun DiscoverSectionHeader(
    number: String,
    title: String,
    caption: String,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(17.dp)
                .background(colors.ink, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                color = colors.paper,
                fontFamily = fonts.regular,
                fontSize = 8.5.sp,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = 13.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = caption,
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = 8.sp,
            maxLines = 1,
        )
    }
}

/** 双列封面卡片网格的一行（等宽铺满，奇数列补空位）。 */
@Composable
private fun DiscoverTileRow(
    pair: List<DiscoverEntry>,
    colors: RhineColors,
    fonts: RhineFonts,
    coverCache: LruCache<String, Bitmap>,
    loadCover: suspend (String) -> Bitmap?,
    m: DiscoverMetrics,
    onOpen: (DiscoverEntry) -> Unit,
    onPlay: (DiscoverEntry) -> Unit,
    favorite: DiscoverFavoriteState,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DiscoverTile(
                entry = pair[0],
                colors = colors,
                fonts = fonts,
                coverCache = coverCache,
                loadCover = loadCover,
                m = m,
                onOpen = onOpen,
                onPlay = onPlay,
                favorite = favorite,
                modifier = Modifier.weight(1f),
            )
            if (pair.size > 1) {
                DiscoverTile(
                    entry = pair[1],
                    colors = colors,
                    fonts = fonts,
                    coverCache = coverCache,
                    loadCover = loadCover,
                    m = m,
                    onOpen = onOpen,
                    onPlay = onPlay,
                    favorite = favorite,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * 网格封面卡片：全宽 1:1 封面 + 左上角半透明序号角标 + 右下角高对比度收藏/播放圆钮 + 双行标题。
 */
@Composable
private fun DiscoverTile(
    entry: DiscoverEntry,
    colors: RhineColors,
    fonts: RhineFonts,
    coverCache: LruCache<String, Bitmap>,
    loadCover: suspend (String) -> Bitmap?,
    m: DiscoverMetrics,
    onOpen: (DiscoverEntry) -> Unit,
    onPlay: (DiscoverEntry) -> Unit,
    favorite: DiscoverFavoriteState,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(cardShape)
            .then(
                if (colors.isGlass) {
                    Modifier.glassCard(colors, cornerRadius = 12.dp, opacity = 0.50f)
                } else {
                    Modifier
                        .background(colors.surface, cardShape)
                        .border(0.7.dp, colors.line, cardShape)
                },
            )
            .noRippleClickable { onOpen(entry) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
        ) {
            DiscoverCoverFill(entry.coverUrl, colors, coverCache, loadCover)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.52f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "%02d".format(entry.index + 1),
                    color = Color.White,
                    fontFamily = fonts.demibold,
                    fontSize = 9.sp,
                    maxLines = 1,
                )
            }
            if (entry.kind == DiscoverEntryKind.PLAYLIST) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (favorite.enabled) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.48f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            DiscoverFavoriteButton(
                                favorited = favorite.isFavorited(entry),
                                failEvents = favorite.failEvents,
                                entryKey = entry.key,
                                colors = colors.copy(muted = Color.White.copy(alpha = 0.92f)),
                                m = m,
                                onToggle = { favorite.onToggle(entry) },
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(colors.amber)
                            .noRippleClickable { onPlay(entry) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "▶",
                            color = if (colors.isGlass) colors.paper else Color.White,
                            fontFamily = fonts.bold,
                            fontSize = 11.sp,
                            modifier = Modifier.offset(x = 1.dp),
                        )
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
        ) {
            Text(
                text = entry.title,
                color = colors.ink,
                fontFamily = fonts.demibold,
                fontSize = 12.5.sp,
                lineHeight = 16.5.sp,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.artist.ifBlank { entry.kind.fallback },
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 歌单收藏按钮：实心琥珀心 = 已收藏；失败时闪红 + 横向抖动（与单曲红心一致，不弹文字）。
 */
@Composable
fun DiscoverFavoriteButton(
    favorited: Boolean,
    failEvents: SharedFlow<String>,
    entryKey: String,
    colors: RhineColors,
    m: DiscoverMetrics,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shake = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(failEvents, entryKey) {
        failEvents.collect { key ->
            if (key != entryKey) return@collect
            shake.snapTo(0f)
            flash.snapTo(1f)
            // 必须用 coroutineScope 等子协程跑完：直接 launch 会被父协程立刻取消。
            coroutineScope {
                launch {
                    shake.animateTo(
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
                    flash.animateTo(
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
    val base = if (favorited) colors.amber else colors.muted
    Box(
        modifier = modifier.noRippleClickable(onToggle),
        contentAlignment = Alignment.Center,
    ) {
        DiscoverHeartIcon(
            color = lerp(base, RhineLikeFailRed, flash.value),
            filled = favorited,
            size = m.dp(15f),
            strokeWidth = m.dp(1.4f),
            modifier = Modifier.offset(x = m.dp(shake.value)),
        )
    }
}

/** 歌单收藏用的心形图标（实心 / 描边）。 */
@Composable
fun DiscoverHeartIcon(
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

/**
 * 「▶ 全部」：纯墨字无底色（上游窄屏），命中区独立于字形。
 * textX / textY 是文字左上角相对卡片左上的偏移，hitX / hitY 是命中区左上角偏移。
 */
@Composable
private fun DiscoverPlayLink(
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
    fontSize: Float,
    textX: Float,
    textY: Float,
    hitX: Float,
    hitY: Float,
    hitWidth: Float,
    hitHeight: Float,
    onPlay: () -> Unit,
) {
    Box(
        modifier = Modifier
            .offset(x = m.dp(hitX), y = m.dp(hitY))
            .width(m.dp(hitWidth))
            .height(m.dp(hitHeight))
            .noRippleClickable(onClick = onPlay),
    ) {
        Text(
            text = "▶ 全部",
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = m.sp(fontSize),
            maxLines = 1,
            modifier = Modifier.offset(
                x = m.dp(textX - hitX),
                y = m.dp(textY - hitY),
            ),
        )
    }
}

/** 列表行：序号 + 48.dp 圆角封面缩略图 + 标题/副标题，歌单带高对比度收藏与播放键。 */
@Composable
private fun DiscoverRow(
    entry: DiscoverEntry,
    colors: RhineColors,
    fonts: RhineFonts,
    coverCache: LruCache<String, Bitmap>,
    loadCover: suspend (String) -> Bitmap?,
    m: DiscoverMetrics,
    onOpen: (DiscoverEntry) -> Unit,
    onPlay: (DiscoverEntry) -> Unit,
    favorite: DiscoverFavoriteState,
) {
    val playable = entry.kind == DiscoverEntryKind.PLAYLIST
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .noRippleClickable { onOpen(entry) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "%02d".format(entry.index + 1),
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 11.sp,
                maxLines = 1,
                modifier = Modifier.width(24.dp),
            )
            DiscoverCover(
                url = entry.coverUrl,
                size = 48.dp,
                colors = colors,
                coverCache = coverCache,
                loadCover = loadCover,
                cornerRadius = 8.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    color = colors.ink,
                    fontFamily = fonts.demibold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = entry.artist.ifBlank { entry.kind.fallback },
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (playable) {
                Spacer(Modifier.width(6.dp))
                if (favorite.enabled) {
                    DiscoverFavoriteButton(
                        favorited = favorite.isFavorited(entry),
                        failEvents = favorite.failEvents,
                        entryKey = entry.key,
                        colors = colors,
                        m = m,
                        onToggle = { favorite.onToggle(entry) },
                        modifier = Modifier.size(34.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.raised.copy(alpha = 0.8f))
                        .noRippleClickable { onPlay(entry) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "▶",
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 11.sp,
                        modifier = Modifier.offset(x = 1.dp),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(colors.line),
        )
    }
}

@Composable
private fun DiscoverButton(
    label: String,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .glassCard(colors, cornerRadius = 12.dp, opacity = 0.54f)
            .noRippleClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 封面（固定尺寸）：圆角裁切 + raised 占位 + 轻描边。 */
@Composable
private fun DiscoverCover(
    url: String,
    size: Dp,
    colors: RhineColors,
    coverCache: LruCache<String, Bitmap>,
    loadCover: suspend (String) -> Bitmap?,
    cornerRadius: Dp = 10.dp,
) {
    val shape = RoundedCornerShape(cornerRadius)
    var bitmap by remember(url) { mutableStateOf(coverCache.get(url)) }
    LaunchedEffect(url) {
        if (url.isBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        val cached = coverCache.get(url)
        if (cached != null && !cached.isRecycled) {
            bitmap = cached
            return@LaunchedEffect
        }
        val loaded = runCatching { loadCover(url) }.getOrNull()
        if (loaded != null) {
            coverCache.put(url, loaded)
            bitmap = loaded
        }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(colors.raised)
            .border(
                0.7.dp,
                if (colors.isGlass) Color.White.copy(alpha = 0.18f) else colors.line,
                shape,
            ),
    ) {
        val current = bitmap
        if (current != null && !current.isRecycled) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 封面（填满父容器，用于卡片网格 1:1 封面）。 */
@Composable
private fun DiscoverCoverFill(
    url: String,
    colors: RhineColors,
    coverCache: LruCache<String, Bitmap>,
    loadCover: suspend (String) -> Bitmap?,
) {
    var bitmap by remember(url) { mutableStateOf(coverCache.get(url)) }
    LaunchedEffect(url) {
        if (url.isBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        val cached = coverCache.get(url)
        if (cached != null && !cached.isRecycled) {
            bitmap = cached
            return@LaunchedEffect
        }
        val loaded = runCatching { loadCover(url) }.getOrNull()
        if (loaded != null) {
            coverCache.put(url, loaded)
            bitmap = loaded
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.raised),
    ) {
        val current = bitmap
        if (current != null && !current.isRecycled) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
