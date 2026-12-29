package rhine.music.database.kotlin.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
        val grid = selectedTab == "playlists" && entries.isNotEmpty() && !categoryPicker
        // 工具 chip 的选中态按工具 id 推导：分类选择器打开时「分类」chip 保持按下。
        val selectedToolIds = tools.filter { it.id == "categories" && categoryPicker }.map { it.id }.toSet()

        Column(modifier = Modifier.fillMaxSize()) {
            // 页眉固定，不随内容滚动（上游 terminal 页的固定页眉）。横屏弹层里由弹层页眉取代。
            if (wideModal == null) DiscoverTerminalHeader(title, colors, fonts, m)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = m.dp(20f)),
            ) {
                // 标签行随内容一起滚动（上游不吸顶）。
                item {
                    DiscoverTabs(tabs, selectedTab, colors, fonts, m, onSelectTab)
                    Spacer(Modifier.height(m.dp(12f)))
                }

                when {
                    categoryPicker -> item {
                        if (tools.isNotEmpty()) {
                            DiscoverToolChips(tools, selectedToolIds, colors, fonts, m, onSelectTool)
                            Spacer(Modifier.height(m.dp(12f)))
                        }
                        DiscoverCategoryPicker(categories, colors, fonts, m, onSelectCategory)
                    }

                    grid -> {
                        item {
                            DiscoverHeroCard(entries.first(), colors, fonts, coverCache, loadCover, m, onOpenEntry, onPlayEntry, favorite)
                            Spacer(Modifier.height(m.dp(16f)))
                            DiscoverSectionHeader("01", tabs.firstOrNull { it.id == selectedTab }?.label ?: "音乐档案", "SELECTED / ${entries.size}", colors, fonts, m)
                            Spacer(Modifier.height(m.dp(7f)))
                        }
                        items(entries.drop(1).chunked(2)) { pair ->
                            DiscoverTileRow(pair, colors, fonts, coverCache, loadCover, m, onOpenEntry, onPlayEntry, favorite)
                        }
                    }

                    else -> {
                        if (tools.isNotEmpty()) {
                            item {
                                DiscoverToolChips(tools, selectedToolIds, colors, fonts, m, onSelectTool)
                                Spacer(Modifier.height(m.dp(12f)))
                            }
                        }
                        items(entries) { entry ->
                            DiscoverRow(entry, colors, fonts, m, onOpenEntry, onPlayEntry, favorite)
                        }
                    }
                }

                item {
                    // 状态行常驻：歌单曲目取不到时在这里说明原因，而不是点了没反应。
                    if (status.isNotBlank() && !categoryPicker) {
                        Spacer(Modifier.height(m.dp(15f)))
                        Text(
                            text = status,
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = m.sp(14f),
                        )
                    }
                    if (more) {
                        Spacer(Modifier.height(m.dp(12f)))
                        DiscoverButton(if (loading) "载入中…" else "加载更多 ↓", colors, fonts, m, onLoadMore)
                    }
                    Spacer(Modifier.height(m.dp(20f)))
                }
            }
        }
    }
    }
}

/**
 * 固定页眉（对齐上游 terminal 页分支）：
 * 左上品牌两行、右上编号、大标题、琥珀编号块与通栏细线。
 */
@Composable
private fun DiscoverTerminalHeader(
    title: String,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (colors.isGlass) Modifier else Modifier.background(colors.paper))
            .statusBarsPadding()
            .padding(horizontal = m.dp(20f)),
    ) {
        Spacer(Modifier.height(m.dp(14f)))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.padding(start = m.dp(3f))) {
                Text(
                    text = "RHINE LAB",
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = m.sp(17f),
                    maxLines = 1,
                )
                Spacer(Modifier.height(m.dp(3f)))
                Text(
                    text = "AUDIO TERMINAL",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = m.sp(7f),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "RL–004",
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = m.sp(7f),
                maxLines = 1,
                modifier = Modifier.padding(top = m.dp(6f), end = m.dp(3f)),
            )
        }
        Spacer(Modifier.height(m.dp(13f)))
        Text(
            text = title,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = m.sp(23f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(m.dp(290f)),
        )
        Spacer(Modifier.height(m.dp(11f)))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(m.dp(25f))
                    .height(m.dp(14f))
                    .background(colors.amber),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "01",
                    color = colors.ink,
                    fontFamily = fonts.demibold,
                    fontSize = m.sp(8f),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(m.dp(8f)))
            Text(
                text = "DISCOVER / 音乐观察",
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = m.sp(7f),
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(m.dp(6f)))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(colors.ink),
        )
        Spacer(Modifier.height(m.dp(10f)))
    }
}

/** 标签页：4 列等宽，选中项下方是琥珀色指示条（位置带 0.24s 缓动）。 */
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
    val rows = (tabs.size + 3) / 4
    val indicatorX by animateDpAsState(m.dp((selectedIndex % 4) * 90f), tween(240), label = "discover-tab-x")
    val indicatorY by animateDpAsState(m.dp((selectedIndex / 4) * 44f + 39f), tween(240), label = "discover-tab-y")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(m.dp(rows * 44f)),
    ) {
        Column {
            for (row in 0 until rows) {
                Row {
                    for (column in 0 until 4) {
                        val tab = tabs.getOrNull(row * 4 + column)
                        Box(
                            modifier = Modifier
                                .width(m.dp(83f))
                                .height(m.dp(44f))
                                .then(
                                    if (tab != null) Modifier.noRippleClickable { onSelect(tab.id) } else Modifier,
                                ),
                        ) {
                            if (tab != null) {
                                Text(
                                    text = tab.label,
                                    color = if (tab.id == selectedTab) colors.ink else colors.muted,
                                    fontFamily = if (tab.id == selectedTab) fonts.demibold else fonts.regular,
                                    fontSize = m.sp(11f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .padding(start = m.dp(7f), top = m.dp(12f))
                                        .width(m.dp(69f)),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .width(m.dp(76f))
                                    .height(0.6.dp)
                                    .background(colors.line),
                            )
                        }
                        if (column < 3) Spacer(Modifier.width(m.dp(7f)))
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .offset(x = indicatorX, y = indicatorY)
                .width(m.dp(76f))
                .height(m.dp(2f))
                .background(colors.amber),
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
                    Modifier
                        .then(if (selected) Modifier.background(colors.raised) else Modifier)
                        .border(0.7.dp, if (selected) colors.muted else colors.line)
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
 * 精选卡（上游 FEATURED）：353×116，左侧 2pt 琥珀竖条；
 * 文字在左、封面 80×80 靠右（x = 卡左 + 259），「▶ 全部」是纯墨字（无底色）。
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
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(m.dp(116f))
            .glassCard(colors, cornerRadius = m.dp(16f), opacity = 0.56f)
            .noRippleClickable { onOpen(entry) },
    ) {
        Box(
            modifier = Modifier
                .width(m.dp(2f))
                .fillMaxHeight()
                .background(colors.amber),
        )
        Text(
            text = "FEATURED / 今日档案",
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = m.sp(8f),
            maxLines = 1,
            modifier = Modifier
                .offset(x = m.dp(13f), y = m.dp(12f))
                .width(m.dp(225f)),
        )
        Text(
            text = entry.title,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = m.sp(18f),
            lineHeight = m.sp(22.5f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset(x = m.dp(13f), y = m.dp(34f))
                .width(m.dp(162f)),
        )
        Text(
            text = entry.artist.ifBlank { entry.kind.fallback },
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = m.sp(10f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset(x = m.dp(13f), y = m.dp(92f))
                .width(m.dp(225f)),
        )
        Box(modifier = Modifier.offset(x = m.dp(259f), y = m.dp(16f))) {
            DiscoverCover(entry.coverUrl, m.dp(80f), colors, coverCache, loadCover)
            if (entry.kind == DiscoverEntryKind.PLAYLIST && favorite.enabled) {
                DiscoverFavoriteButton(
                    favorited = favorite.isFavorited(entry),
                    failEvents = favorite.failEvents,
                    entryKey = entry.key,
                    colors = colors,
                    m = m,
                    onToggle = { favorite.onToggle(entry) },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(m.dp(24f)),
                )
            }
        }
        if (entry.kind == DiscoverEntryKind.PLAYLIST) {
            DiscoverPlayLink(
                colors = colors,
                fonts = fonts,
                m = m,
                fontSize = 10f,
                textX = 185f,
                textY = 45f,
                hitX = 179f,
                hitY = 30f,
                hitWidth = 70f,
                hitHeight = 44f,
                onPlay = { onPlay(entry) },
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
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(m.dp(18f)),
    ) {
        Box(
            modifier = Modifier
                .width(m.dp(23f))
                .height(m.dp(18f))
                .background(colors.ink),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                color = colors.paper,
                fontFamily = fonts.regular,
                fontSize = m.sp(8f),
                maxLines = 1,
            )
        }
        Text(
            text = title,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = m.sp(13f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(x = m.dp(31f), y = m.dp(2f)),
        )
        Text(
            text = caption,
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = m.sp(7f),
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(y = m.dp(5f)),
        )
    }
}

/** 双列封面网格的一行（列步距 184 = 169 + 15，行步距 196 = 186 + 10）。 */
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
        Row {
            pair.forEachIndexed { column, entry ->
                if (column > 0) Spacer(Modifier.width(m.dp(15f)))
                DiscoverTile(entry, colors, fonts, coverCache, loadCover, m, onOpen, onPlay, favorite)
            }
        }
        Spacer(Modifier.height(m.dp(10f)))
    }
}

/**
 * 网格条目（上游窄屏）：卡宽 169、封面只有 144×144 且左对齐，
 * 序号落在封面右侧的空白条里，标题与艺术家在封面下方。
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
) {
    Box(
        modifier = Modifier
            .width(m.dp(169f))
            .height(m.dp(186f))
            .noRippleClickable { onOpen(entry) },
    ) {
        Box(modifier = Modifier.size(m.dp(144f))) {
            DiscoverCover(entry.coverUrl, m.dp(144f), colors, coverCache, loadCover)
            if (entry.kind == DiscoverEntryKind.PLAYLIST && favorite.enabled) {
                DiscoverFavoriteButton(
                    favorited = favorite.isFavorited(entry),
                    failEvents = favorite.failEvents,
                    entryKey = entry.key,
                    colors = colors,
                    m = m,
                    onToggle = { favorite.onToggle(entry) },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(m.dp(24f)),
                )
            }
        }
        // 序号：封面右侧空白条（x + 150），不是压在封面上的角标。
        Text(
            text = "%02d".format(entry.index + 1),
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = m.sp(8f),
            maxLines = 1,
            modifier = Modifier
                .offset(x = m.dp(150f), y = m.dp(8f))
                .width(m.dp(19f)),
        )
        Text(
            text = entry.title,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = m.sp(12f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset(y = m.dp(153f))
                .width(m.dp(104f)),
        )
        Text(
            text = entry.artist.ifBlank { entry.kind.fallback },
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = m.sp(9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset(y = m.dp(173f))
                .width(m.dp(169f)),
        )
        if (entry.kind == DiscoverEntryKind.PLAYLIST) {
            DiscoverPlayLink(
                colors = colors,
                fonts = fonts,
                m = m,
                fontSize = 9f,
                textX = 114f,
                textY = 154f,
                hitX = 110f,
                hitY = 144f,
                hitWidth = 59f,
                hitHeight = 42f,
                onPlay = { onPlay(entry) },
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

/** 列表行：序号 + 标题 + 副标题，歌单带「▶ 全部」与收藏心形。 */
@Composable
private fun DiscoverRow(
    entry: DiscoverEntry,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
    onOpen: (DiscoverEntry) -> Unit,
    onPlay: (DiscoverEntry) -> Unit,
    favorite: DiscoverFavoriteState,
) {
    val playable = entry.kind == DiscoverEntryKind.PLAYLIST
    // 标题/副标题 34..232；心形命中区 252..296（图标 266.5..281.5）；
    // 「▶ 全部」沿用上游：文字 x=309、命中区 302..373。三者互不重叠。
    val titleWidth = if (playable) 198f else 271f
    val subtitleWidth = if (playable) 198f else 279f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(m.dp(68f))
            .noRippleClickable { onOpen(entry) },
    ) {
        Text(
            text = "%02d".format(entry.index + 1),
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = m.sp(11f),
            maxLines = 1,
            modifier = Modifier
                .offset(x = m.dp(5f), y = m.dp(24f))
                .width(m.dp(26f)),
        )
        Text(
            text = entry.title,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = m.sp(14f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset(x = m.dp(34f), y = m.dp(12f))
                .width(m.dp(titleWidth)),
        )
        Text(
            text = entry.artist.ifBlank { entry.kind.fallback },
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = m.sp(11f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset(x = m.dp(34f), y = m.dp(36f))
                .width(m.dp(subtitleWidth)),
        )
        if (playable) {
            DiscoverFavoriteButton(
                favorited = favorite.isFavorited(entry),
                failEvents = favorite.failEvents,
                entryKey = entry.key,
                colors = colors,
                m = m,
                onToggle = { favorite.onToggle(entry) },
                modifier = Modifier
                    .offset(x = m.dp(252f), y = m.dp(12f))
                    .size(m.dp(44f)),
            )
            DiscoverPlayLink(
                colors = colors,
                fonts = fonts,
                m = m,
                fontSize = 10f,
                textX = 309f,
                textY = 24f,
                hitX = 302f,
                hitY = 12f,
                hitWidth = 71f,
                hitHeight = 44f,
                onPlay = { onPlay(entry) },
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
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
            .height(m.dp(44f))
            .glassCard(colors, cornerRadius = m.dp(12f), opacity = 0.54f)
            .noRippleClickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = m.sp(13f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(x = m.dp(12f), y = m.dp(14f)),
        )
    }
}

/** 封面：先填 raised 再画图，最后描边（与 Qt `cover()` 一致）。 */
@Composable
private fun DiscoverCover(
    url: String,
    size: Dp,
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
            .size(size)
            .then(
                if (colors.isGlass) {
                    Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                        .background(colors.raised)
                        .border(0.7.dp, Color.White.copy(alpha = 0.18f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                } else {
                    Modifier
                        .background(colors.raised)
                        .border(0.7.dp, colors.line)
                },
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
