package rhine.music.database.kotlin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.data.ScrollMemoryStore
import rhine.music.database.kotlin.protocol.MusicAlbum
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary

/**
 * 竖屏「我的 / MINE」一级页面（对齐上游 fc43851）：
 *  - 聚合「我的歌单」（我创建的 + 我收藏的）与「收藏专辑」；
 *  - 支持一键跳转 3D 资料库打开、隐藏/恢复在资料库目录中展示、以及打开统一详情页与新建歌单页；
 *  - 通过 `ScrollMemoryStore` 按平台+账号+标签记住并恢复滚动位置。
 */
@Composable
fun MineScreen(
    colors: RhineColors,
    fonts: RhineFonts,
    platform: MusicPlatform,
    isLoggedIn: Boolean,
    likedCount: Int,
    cachedCount: Int,
    playlists: List<MusicPlaylistSummary>,
    albums: List<MusicAlbum>,
    hiddenKeys: Set<String>,
    canCreatePlaylist: Boolean,
    scrollMemoryKeyPrefix: String,
    onOpenLogin: () -> Unit,
    onOpenLikedInArchive: () -> Unit,
    onOpenCachedSongs: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylistDetail: (MusicPlaylistSummary) -> Unit,
    onOpenAlbumDetail: (MusicAlbum) -> Unit,
    onOpenPlaylistInArchive: (MusicPlaylistSummary) -> Unit,
    onOpenAlbumInArchive: (MusicAlbum) -> Unit,
    onToggleHidden: (String) -> Unit,
    wideModal: WideModalInfo? = null,
    modifier: Modifier = Modifier,
) {
    var selectedSubTab by remember(platform) { mutableIntStateOf(0) } // 0 = 我的歌单, 1 = 收藏专辑
    val memKey = "$scrollMemoryKeyPrefix:tab$selectedSubTab"
    val listState = key(memKey) {
        val restored = remember { ScrollMemoryStore.restore(memKey) }
        val state = rememberLazyListState(
            initialFirstVisibleItemIndex = restored.first,
            initialFirstVisibleItemScrollOffset = restored.second,
        )
        DisposableEffect(Unit) {
            onDispose {
                ScrollMemoryStore.save(
                    memKey,
                    state.firstVisibleItemIndex,
                    state.firstVisibleItemScrollOffset,
                )
            }
        }
        state
    }

    val createdPlaylists = remember(playlists) { playlists.filter { !it.subscribed } }
    val subscribedPlaylists = remember(playlists) { playlists.filter { it.subscribed } }

    WideModalBox(wideModal, colors, fonts) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .then(if (wideModal != null && colors.isGlass) Modifier else Modifier.glassBackdrop(colors)),
        ) {
            if (wideModal == null) {
                MineHeader(
                    colors = colors,
                    fonts = fonts,
                    badgeIndex = "01",
                    pageTitle = "我的",
                    badgeSubtitle = "MY LIBRARY / ${platform.displayName}",
                )
            }

            // 快捷入口行
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MineShortcutCard(
                    colors = colors,
                    fonts = fonts,
                    label = "喜欢的歌曲",
                    countText = if (likedCount > 0) "$likedCount 首" else "前往",
                    onClick = onOpenLikedInArchive,
                    modifier = Modifier.weight(1f),
                )
                MineShortcutCard(
                    colors = colors,
                    fonts = fonts,
                    label = "已缓存歌曲",
                    countText = "$cachedCount 首",
                    onClick = onOpenCachedSongs,
                    modifier = Modifier.weight(1f),
                )
                if (canCreatePlaylist) {
                    MineShortcutCard(
                        colors = colors,
                        fonts = fonts,
                        label = "新建歌单",
                        countText = "+ 创建",
                        accent = true,
                        onClick = onCreatePlaylist,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // 双标签：我的歌单 / 收藏专辑（按平台能力与术语适配）
            val albumTabLabel = if (platform == MusicPlatform.SIREN) "全部专辑 (${albums.size})" else "收藏专辑 (${albums.size})"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                listOf("我的歌单 (${playlists.size})", albumTabLabel).forEachIndexed { idx, label ->
                    val active = selectedSubTab == idx
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { selectedSubTab = idx },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = label,
                            color = if (active) colors.ink else colors.muted,
                            fontFamily = if (active) fonts.bold else fonts.regular,
                            fontSize = 12.5.sp,
                            maxLines = 1,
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

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                if (platform.supportsLogin && !isLoggedIn) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp)
                                .glassCard(colors, cornerRadius = 14.dp, opacity = 0.56f)
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "尚未登录 ${platform.displayName}",
                                color = colors.ink,
                                fontFamily = fonts.bold,
                                fontSize = 15.sp,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "登录后即可同步我的歌单、收藏专辑并与 3D 资料库联动。",
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 11.sp,
                            )
                            Spacer(Modifier.height(12.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.amber, RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenLogin)
                                    .padding(horizontal = 18.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = "立即登录 ↗",
                                    color = colors.paper,
                                    fontFamily = fonts.bold,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }

                if (selectedSubTab == 0) {
                    if (createdPlaylists.isNotEmpty()) {
                        item { MineSectionLabel(colors, fonts, "我创建的", "CREATED") }
                        itemsIndexed(createdPlaylists, key = { idx, pl -> "mc:$idx:${pl.id}" }) { _, pl ->
                            val hiddenKey = "${pl.platform.id}:pl:${pl.id}"
                            val isHidden = hiddenKeys.contains(hiddenKey)
                            MineCollectionRow(
                                colors = colors,
                                fonts = fonts,
                                coverUrl = pl.coverUrl,
                                title = pl.title.ifBlank { "未命名歌单" },
                                subtitle = if (isHidden) "已从资料库隐藏 · ${pl.trackCount} 首" else "${pl.creator.ifBlank { pl.platform.displayName }} · ${pl.trackCount} 首",
                                isHidden = isHidden,
                                onOpenDetail = { onOpenPlaylistDetail(pl) },
                                onOpenInArchive = { onOpenPlaylistInArchive(pl) },
                                onToggleHidden = { onToggleHidden(hiddenKey) },
                            )
                        }
                    }
                    if (subscribedPlaylists.isNotEmpty()) {
                        item { MineSectionLabel(colors, fonts, "我收藏的", "SAVED") }
                        itemsIndexed(subscribedPlaylists, key = { idx, pl -> "ms:$idx:${pl.id}" }) { _, pl ->
                            val hiddenKey = "${pl.platform.id}:pl:${pl.id}"
                            val isHidden = hiddenKeys.contains(hiddenKey)
                            MineCollectionRow(
                                colors = colors,
                                fonts = fonts,
                                coverUrl = pl.coverUrl,
                                title = pl.title.ifBlank { "未命名歌单" },
                                subtitle = if (isHidden) "已从资料库隐藏 · ${pl.trackCount} 首" else "${pl.creator.ifBlank { pl.platform.displayName }} · ${pl.trackCount} 首",
                                isHidden = isHidden,
                                onOpenDetail = { onOpenPlaylistDetail(pl) },
                                onOpenInArchive = { onOpenPlaylistInArchive(pl) },
                                onToggleHidden = { onToggleHidden(hiddenKey) },
                            )
                        }
                    }
                    if (playlists.isEmpty() && (isLoggedIn || !platform.supportsLogin)) {
                        item {
                            Text(
                                text = "暂无歌单",
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 20.dp),
                            )
                        }
                    }
                } else {
                    if (!platform.supportsCollectedAlbums && platform != MusicPlatform.SIREN) {
                        item {
                            Text(
                                text = "${platform.displayName} 暂不支持收藏专辑",
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 20.dp),
                            )
                        }
                    } else if (albums.isEmpty()) {
                        item {
                            Text(
                                text = if (platform == MusicPlatform.SIREN) "暂无专辑" else "暂无收藏专辑",
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 20.dp),
                            )
                        }
                    } else {
                        itemsIndexed(albums, key = { idx, al -> "ma:$idx:${al.id}" }) { _, al ->
                            val hiddenKey = "${al.platform.id}:album:${al.id}"
                            val isHidden = hiddenKeys.contains(hiddenKey)
                            MineCollectionRow(
                                colors = colors,
                                fonts = fonts,
                                coverUrl = al.coverUrl,
                                title = al.title.ifBlank { "未知专辑" },
                                subtitle = if (isHidden) "已从资料库隐藏 · ${al.artist}" else "${al.artist}${if (al.trackCount > 0) " · ${al.trackCount} 首" else ""}",
                                isHidden = isHidden,
                                onOpenDetail = { onOpenAlbumDetail(al) },
                                onOpenInArchive = { onOpenAlbumInArchive(al) },
                                onToggleHidden = { onToggleHidden(hiddenKey) },
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp + LocalGlassBottomInset.current)) }
            }
        }
    }
}

@Composable
private fun MineHeader(
    colors: RhineColors,
    fonts: RhineFonts,
    badgeIndex: String,
    pageTitle: String,
    badgeSubtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (colors.isGlass) Modifier else Modifier.background(colors.paper.copy(alpha = 0.88f)))
            .rhineStatusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 8.dp),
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
                    fontSize = 26.sp,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = "AUDIO TERMINAL",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                    letterSpacing = 0.9.sp,
                )
            }
            Text(
                text = "RL-004",
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = pageTitle,
            color = colors.ink,
            fontFamily = fonts.bold,
            fontSize = 28.sp,
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .background(colors.amber, RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = badgeIndex,
                    color = colors.paper,
                    fontFamily = fonts.bold,
                    fontSize = 10.5.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = badgeSubtitle,
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.5.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    }
}

@Composable
private fun MineShortcutCard(
    colors: RhineColors,
    fonts: RhineFonts,
    label: String,
    countText: String,
    accent: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .glassCard(colors, cornerRadius = 12.dp, opacity = 0.56f, selected = accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = countText,
            color = if (accent) colors.amber else colors.muted,
            fontFamily = fonts.regular,
            fontSize = 10.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun MineSectionLabel(
    colors: RhineColors,
    fonts: RhineFonts,
    zh: String,
    en: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = zh,
            color = colors.ink,
            fontFamily = fonts.demibold,
            fontSize = 12.sp,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = en,
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = 8.5.sp,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
private fun MineCollectionRow(
    colors: RhineColors,
    fonts: RhineFonts,
    coverUrl: String,
    title: String,
    subtitle: String,
    isHidden: Boolean,
    onOpenDetail: () -> Unit,
    onOpenInArchive: () -> Unit,
    onToggleHidden: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CollectionCoverThumb(
                url = coverUrl,
                colors = colors,
                modifier = Modifier.size(46.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (isHidden) colors.muted else colors.ink,
                    fontFamily = fonts.demibold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = if (isHidden) colors.amber.copy(alpha = 0.85f) else colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (isHidden) "恢复" else "资料库",
                color = colors.amber,
                fontFamily = fonts.regular,
                fontSize = 10.5.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .border(0.7.dp, colors.amber.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .clickable {
                        if (isHidden) onToggleHidden() else onOpenInArchive()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            if (!isHidden) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "隐藏",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clickable(onClick = onToggleHidden)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(colors.line.copy(alpha = 0.7f)),
        )
    }
}
