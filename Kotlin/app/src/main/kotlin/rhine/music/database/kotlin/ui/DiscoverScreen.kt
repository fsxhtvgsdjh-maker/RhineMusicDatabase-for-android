package rhine.music.database.kotlin.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
 * 页眉随内容滚走、标签页吸顶；歌单标签用精选卡 + 双列封面网格，其余标签用工具 chip + 68pt 列表行。
 */
@OptIn(ExperimentalFoundationApi::class)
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
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        val m = DiscoverMetrics(maxWidth.value / 393f * LocalUiScale.current)
        val grid = selectedTab == "playlists" && entries.isNotEmpty() && !categoryPicker

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = m.dp(20f)),
        ) {
            item {
                Spacer(Modifier.height(m.dp(24f)))
                Text(
                    text = "RHINE LAB / AUDIO ARCHIVE",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = m.sp(8f),
                    maxLines = 1,
                )
                Spacer(Modifier.height(m.dp(6f)))
                Text(
                    text = title,
                    color = colors.ink,
                    fontFamily = fonts.demibold,
                    fontSize = m.sp(25f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(m.dp(12f)))
            }

            stickyHeader {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.paper),
                ) {
                    DiscoverTabs(tabs, selectedTab, colors, fonts, m, onSelectTab)
                    Spacer(Modifier.height(m.dp(12f)))
                }
            }

            when {
                categoryPicker -> item {
                    DiscoverCategoryPicker(categories, colors, fonts, m, onSelectCategory)
                }

                grid -> {
                    item {
                        DiscoverHeroCard(entries.first(), colors, fonts, coverCache, loadCover, m, onOpenEntry, onPlayEntry, favorite)
                        Spacer(Modifier.height(m.dp(16f)))
                        DiscoverSectionHeader("01", "音乐档案", "SELECTED / ${entries.size}", colors, fonts, m)
                        Spacer(Modifier.height(m.dp(7f)))
                    }
                    items(entries.drop(1).chunked(2)) { pair ->
                        DiscoverTileRow(pair, colors, fonts, coverCache, loadCover, m, onOpenEntry, onPlayEntry, favorite)
                    }
                }

                else -> {
                    if (tools.isNotEmpty()) {
                        item {
                            DiscoverToolChips(tools, colors, fonts, m, onSelectTool)
                            Spacer(Modifier.height(m.dp(12f)))
                        }
                    }
                    items(entries) { entry ->
                        DiscoverRow(entry, colors, fonts, m, onOpenEntry, onPlayEntry, favorite)
                    }
                }
            }

            item {
                if (entries.isEmpty() && !categoryPicker) {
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
                                    modifier = Modifier.padding(start = m.dp(7f), top = m.dp(12f)),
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

/** 工具 chip：2 列。 */
@Composable
private fun DiscoverToolChips(
    tools: List<DiscoverTool>,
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
                            selected = false,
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
    }
}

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
            .then(if (selected) Modifier.background(colors.raised) else Modifier)
            .border(0.7.dp, if (selected) colors.muted else colors.line)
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

/** 精选卡：左琥珀竖条 + 标题段落 + 右侧封面（封面右下角带「▶ 全部」角标）。 */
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
            .background(colors.surface)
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
            modifier = Modifier.offset(x = m.dp(13f), y = m.dp(12f)),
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
                .width(m.dp(236f)),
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
                .width(m.dp(236f)),
        )
        Box(modifier = Modifier.offset(x = m.dp(259f), y = m.dp(18f))) {
            DiscoverCover(entry.coverUrl, m.dp(80f), colors, coverCache, loadCover)
            if (entry.kind == DiscoverEntryKind.PLAYLIST) {
                DiscoverPlayBadge(
                    colors = colors,
                    fonts = fonts,
                    m = m,
                    onPlay = { onPlay(entry) },
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
                DiscoverFavoriteButton(
                    favorited = favorite.isFavorited(entry),
                    failEvents = favorite.failEvents,
                    entryKey = entry.key,
                    colors = colors,
                    m = m,
                    onToggle = { favorite.onToggle(entry) },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = m.dp(-58f), y = m.dp(-2f))
                        .size(m.dp(24f)),
                )
            }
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

/** 双列封面网格的一行。 */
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

/** 网格条目：占满卡宽的 169pt 封面（左上序号角标、右下「▶ 全部」角标）+ 标题 + 副标题。 */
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
            .height(m.dp(208f))
            .noRippleClickable { onOpen(entry) },
    ) {
        Box(modifier = Modifier.size(m.dp(169f))) {
            DiscoverCover(entry.coverUrl, m.dp(169f), colors, coverCache, loadCover)
            DiscoverIndexBadge(
                number = "%02d".format(entry.index + 1),
                colors = colors,
                fonts = fonts,
                m = m,
                modifier = Modifier.align(Alignment.TopStart),
            )
            if (entry.kind == DiscoverEntryKind.PLAYLIST) {
                DiscoverPlayBadge(
                    colors = colors,
                    fonts = fonts,
                    m = m,
                    onPlay = { onPlay(entry) },
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
                DiscoverFavoriteButton(
                    favorited = favorite.isFavorited(entry),
                    failEvents = favorite.failEvents,
                    entryKey = entry.key,
                    colors = colors,
                    m = m,
                    onToggle = { favorite.onToggle(entry) },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = m.dp(-58f), y = m.dp(-2f))
                        .size(m.dp(24f)),
                )
            }
        }
        Text(
            text = entry.title,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = m.sp(12f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset(y = m.dp(177f))
                .width(m.dp(169f)),
        )
        Text(
            text = entry.artist.ifBlank { entry.kind.fallback },
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = m.sp(9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset(y = m.dp(194f))
                .width(m.dp(169f)),
        )
    }
}

/** 封面左上角序号角标：与分组标题的墨色编号块同一套样式。 */
@Composable
private fun DiscoverIndexBadge(
    number: String,
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(m.dp(23f))
            .height(m.dp(16f))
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

/** 封面右下角「▶ 全部」角标：墨底纸字，点击直接播放整张歌单。 */
@Composable
private fun DiscoverPlayBadge(
    colors: RhineColors,
    fonts: RhineFonts,
    m: DiscoverMetrics,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(m.dp(20f))
            .background(colors.ink)
            .noRippleClickable(onClick = onPlay),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "▶ 全部",
            color = colors.paper,
            fontFamily = fonts.regular,
            fontSize = m.sp(9f),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = m.dp(7f)),
        )
    }
}

/** 列表行：序号 + 标题 + 副标题，歌单带「▶ 全部」。 */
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
    // 心形按钮从 x=236 起（44dp 命中区），标题/副标题必须止位于它之前，
    // 否则长歌单名会压到红心上。可播放行统一截到 232（34 起点 + 198 宽），留 4dp 间隙。
    val titleWidth = if (playable) 198f else 333f - 62f
    val subtitleWidth = if (playable) 198f else 333f - 54f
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
                    .offset(x = m.dp(236f), y = m.dp(12f))
                    .size(m.dp(44f)),
            )
            Box(
                modifier = Modifier
                    .offset(x = m.dp(282f), y = m.dp(12f))
                    .width(m.dp(71f))
                    .height(m.dp(44f))
                    .noRippleClickable { onPlay(entry) },
            ) {
                Text(
                    text = "▶ 全部",
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = m.sp(10f),
                    maxLines = 1,
                    modifier = Modifier.offset(x = m.dp(7f), y = m.dp(12f)),
                )
            }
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
            .background(colors.surface)
            .border(0.7.dp, colors.line)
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
            .background(colors.raised)
            .border(0.7.dp, colors.line),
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
