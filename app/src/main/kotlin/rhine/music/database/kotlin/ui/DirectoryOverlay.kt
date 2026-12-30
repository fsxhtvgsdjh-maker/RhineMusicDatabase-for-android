package rhine.music.database.kotlin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.protocol.MusicAlbum
import rhine.music.database.kotlin.protocol.MusicArtist
import rhine.music.database.kotlin.protocol.MusicTrack

/**
 * 莱茵生命竖屏歌手浮层：歌手档案 + 热门歌曲 + 专辑列表。
 */
@Composable
fun ArtistOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    artist: MusicArtist,
    songs: List<MusicTrack>,
    albums: List<MusicAlbum>,
    isLoading: Boolean,
    hasMoreSongs: Boolean,
    hasMoreAlbums: Boolean,
    onPlayAll: () -> Unit,
    /** 把当前浮层的歌曲整单手动缓存到本地。 */
    onCacheAll: () -> Unit = {},
    onPlayTrack: (Int) -> Unit,
    onOpenAlbum: (MusicAlbum) -> Unit,
    onLoadMoreSongs: () -> Unit,
    onLoadMoreAlbums: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stats = buildList {
        if (artist.songCount > 0) add("${artist.songCount} 首歌曲")
        if (artist.albumCount > 0) add("${artist.albumCount} 张专辑")
    }.joinToString(" · ")

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (colors.isGlass) Modifier.glassBackdrop(colors) else Modifier.background(colors.paper.copy(alpha = 0.96f)))
            .rhineStatusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ARTIST / 歌手",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.6.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = artist.name.ifBlank { "未知歌手" },
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 22.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (stats.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = stats,
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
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

        OverlayPlayAllAction(colors = colors, fonts = fonts, onPlayAll = onPlayAll, onCacheAll = onCacheAll)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.7.dp)
                .background(colors.line),
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            if (isLoading) {
                item {
                    Text(
                        text = "正在载入…",
                        color = colors.amber,
                        fontFamily = fonts.regular,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
            }

            item {
                DirectorySectionHeader(colors = colors, fonts = fonts, zhTitle = "热门歌曲", enTitle = "SONGS")
            }

            if (songs.isEmpty()) {
                item {
                    Text(
                        text = "暂无歌曲",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )
                }
            } else {
                itemsIndexed(songs) { index, track ->
                    DirectoryTrackRow(
                        colors = colors,
                        fonts = fonts,
                        index = index,
                        track = track,
                        onClick = { onPlayTrack(index) },
                    )
                }
            }

            if (hasMoreSongs) {
                item {
                    DirectoryLoadMoreRow(colors = colors, fonts = fonts, isLoading = isLoading, onLoadMore = onLoadMoreSongs)
                }
            }

            item {
                DirectorySectionHeader(colors = colors, fonts = fonts, zhTitle = "专辑", enTitle = "ALBUMS")
            }

            if (albums.isEmpty()) {
                item {
                    Text(
                        text = "暂无专辑",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )
                }
            } else {
                itemsIndexed(albums) { _, album ->
                    DirectoryAlbumRow(
                        colors = colors,
                        fonts = fonts,
                        album = album,
                        onClick = { onOpenAlbum(album) },
                    )
                }
            }

            if (hasMoreAlbums) {
                item {
                    DirectoryLoadMoreRow(colors = colors, fonts = fonts, isLoading = isLoading, onLoadMore = onLoadMoreAlbums)
                }
            }
        }
    }
}

/**
 * 莱茵生命竖屏专辑浮层：专辑档案 + 曲目列表。
 */
@Composable
fun AlbumOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    album: MusicAlbum,
    tracks: List<MusicTrack>,
    isLoading: Boolean,
    onPlayAll: () -> Unit,
    /** 把当前浮层的歌曲整单手动缓存到本地。 */
    onCacheAll: () -> Unit = {},
    onPlayTrack: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (colors.isGlass) Modifier.glassBackdrop(colors) else Modifier.background(colors.paper.copy(alpha = 0.96f)))
            .rhineStatusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ALBUM / 专辑",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.6.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = album.title.ifBlank { "未知专辑" },
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 22.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (album.artist.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = album.artist,
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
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

        OverlayPlayAllAction(colors = colors, fonts = fonts, onPlayAll = onPlayAll, onCacheAll = onCacheAll)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.7.dp)
                .background(colors.line),
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            if (isLoading) {
                item {
                    Text(
                        text = "正在载入…",
                        color = colors.amber,
                        fontFamily = fonts.regular,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
            }

            if (tracks.isEmpty()) {
                item {
                    Text(
                        text = "暂无曲目",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            } else {
                itemsIndexed(tracks) { index, track ->
                    DirectoryTrackRow(
                        colors = colors,
                        fonts = fonts,
                        index = index,
                        track = track,
                        onClick = { onPlayTrack(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayPlayAllAction(
    colors: RhineColors,
    fonts: RhineFonts,
    onPlayAll: () -> Unit,
    onCacheAll: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onPlayAll,
            ),
        ) {
            RhineTriangleIcon(color = colors.ink, filled = false, size = 13.dp, strokeWidth = 1.3.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = "播放全部",
                color = colors.ink,
                fontFamily = fonts.regular,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.width(18.dp))
        Text(
            text = "⬇ 缓存全部",
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = 12.sp,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCacheAll,
            ),
        )
    }
}

@Composable
private fun DirectorySectionHeader(
    colors: RhineColors,
    fonts: RhineFonts,
    zhTitle: String,
    enTitle: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = zhTitle,
            color = colors.ink,
            fontFamily = fonts.bold,
            fontSize = 15.sp,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "/ ${enTitle}",
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = 9.5.sp,
            letterSpacing = 0.5.sp,
        )
    }
}

@Composable
private fun DirectoryTrackRow(
    colors: RhineColors,
    fonts: RhineFonts,
    index: Int,
    track: MusicTrack,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "%02d".format(index + 1),
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 11.sp,
                modifier = Modifier.width(34.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOf(track.artist.ifBlank { track.platform.displayName }, track.album)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
private fun DirectoryAlbumRow(
    colors: RhineColors,
    fonts: RhineFonts,
    album: MusicAlbum,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.title.ifBlank { "未知专辑" },
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOf(album.artist, "${album.trackCount} 首")
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            RhineArrowRightIcon(color = colors.muted, size = 14.dp)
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
private fun DirectoryLoadMoreRow(
    colors: RhineColors,
    fonts: RhineFonts,
    isLoading: Boolean,
    onLoadMore: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { if (!isLoading) onLoadMore() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (isLoading) "正在载入…" else "加载更多",
            color = if (isLoading) colors.muted else colors.amber,
            fontFamily = if (isLoading) fonts.regular else fonts.bold,
            fontSize = 12.sp,
        )
    }
}
