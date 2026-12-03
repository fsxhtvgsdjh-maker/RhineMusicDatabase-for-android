package rhine.music.database.kotlin.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary
import rhine.music.database.kotlin.protocol.MusicTrack

@Composable
fun BottomPlayerAndNav(
    colors: RhineColors,
    fonts: RhineFonts,
    currentTitle: String,
    currentSubtitle: String,
    currentCover: Bitmap?,
    isPlaying: Boolean,
    activeNavTab: MainNavTab,
    onOpenDetail: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit,
    onSelectNavTab: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.paper)
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.7.dp)
                .background(colors.line),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenDetail,
                )
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(colors.surface)
                    .border(0.8.dp, colors.line),
                contentAlignment = Alignment.Center,
            ) {
                if (currentCover != null && !currentCover.isRecycled) {
                    Image(
                        bitmap = currentCover.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = currentTitle,
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (currentSubtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = currentSubtitle,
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
                    .size(40.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTogglePlay,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isPlaying) {
                    RhinePauseIcon(color = colors.ink, size = 16.dp)
                } else {
                    RhineTriangleIcon(color = colors.ink, filled = false, size = 16.dp)
                }
            }

            Spacer(Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onNext,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RhineSkipIcon(color = colors.ink, isNext = true, size = 18.dp)
            }

            Spacer(Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenQueue,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RhineQueueIcon(color = colors.ink, size = 18.dp)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.7.dp)
                .background(colors.line),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainNavTab.entries.forEachIndexed { idx, tab ->
                val selected = tab == activeNavTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectNavTab(tab) },
                        ),
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .background(colors.amber)
                                .align(Alignment.TopCenter),
                        )
                    }
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = tab.zh,
                            color = if (selected) colors.ink else colors.muted,
                            fontFamily = if (selected) fonts.bold else fonts.regular,
                            fontSize = 13.5.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.en,
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 8.sp,
                            letterSpacing = 0.5.sp,
                        )
                    }
                }
                if (idx < MainNavTab.entries.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(0.7.dp)
                            .height(22.dp)
                            .background(colors.line),
                    )
                }
            }
        }
    }
}

@Composable
private fun TerminalPageHeader(
    colors: RhineColors,
    fonts: RhineFonts,
    pageTitle: String,
    badgeIndex: String,
    badgeSubtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.paper)
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(10.dp))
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
                    fontSize = 20.sp,
                    letterSpacing = 0.8.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "AUDIO TERMINAL",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.5.sp,
                )
            }
            Text(
                text = "RL–004",
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 9.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = pageTitle,
            color = colors.ink,
            fontFamily = fonts.bold,
            fontSize = 23.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .background(colors.amber)
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            ) {
                Text(
                    text = badgeIndex,
                    color = colors.paper,
                    fontFamily = fonts.bold,
                    fontSize = 10.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = badgeSubtitle,
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.sp,
                letterSpacing = 0.5.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(colors.ink.copy(alpha = 0.8f)),
        )
    }
}

@Composable
private fun TerminalSectionHeader(
    colors: RhineColors,
    fonts: RhineFonts,
    num: String,
    zhTitle: String,
    enTitle: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .background(colors.ink)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = num,
                    color = colors.paper,
                    fontFamily = fonts.bold,
                    fontSize = 10.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = zhTitle,
                color = colors.ink,
                fontFamily = fonts.bold,
                fontSize = 15.sp,
            )
        }
        Text(
            text = enTitle,
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = 9.5.sp,
            letterSpacing = 0.5.sp,
        )
    }
}

@Composable
private fun SettingChoiceRow(
    colors: RhineColors,
    fonts: RhineFonts,
    title: String,
    valueLabel: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 13.sp,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 10.sp,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Row(
                modifier = Modifier
                    .width(174.dp)
                    .background(colors.surface)
                    .let { base ->
                        if (onClick != null) base.clickable(onClick = onClick) else base
                    }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = valueLabel,
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onClick != null) {
                    Text(
                        text = "⌄",
                        color = colors.muted,
                        fontSize = 13.sp,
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
private fun SettingStepperRow(
    colors: RhineColors,
    fonts: RhineFonts,
    title: String,
    valueLabel: String,
    subtitle: String? = null,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 13.sp,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 10.sp,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Row(
                modifier = Modifier.width(174.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = valueLabel,
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    modifier = Modifier.width(72.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(44.dp, 38.dp)
                            .background(colors.surface)
                            .border(0.6.dp, colors.line)
                            .clickable(onClick = onDecrement),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "−",
                            color = colors.ink,
                            fontFamily = fonts.regular,
                            fontSize = 16.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp, 38.dp)
                            .background(colors.surface)
                            .border(0.6.dp, colors.line)
                            .clickable(onClick = onIncrement),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "+",
                            color = colors.ink,
                            fontFamily = fonts.regular,
                            fontSize = 16.sp,
                        )
                    }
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
private fun SettingActionRow(
    colors: RhineColors,
    fonts: RhineFonts,
    title: String,
    actionLabel: String,
    subtitle: String? = null,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 13.sp,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 10.sp,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Row(
                modifier = Modifier
                    .width(174.dp)
                    .background(if (highlight) colors.amber.copy(alpha = 0.14f) else colors.surface)
                    .border(0.6.dp, if (highlight) colors.amber else colors.line)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = actionLabel,
                    color = if (highlight) colors.amber else colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "→",
                    color = if (highlight) colors.amber else colors.muted,
                    fontSize = 12.sp,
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
private fun SettingLinkRow(
    colors: RhineColors,
    fonts: RhineFonts,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(colors.surface)
            .border(0.6.dp, colors.line)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "↗",
            color = colors.muted,
            fontSize = 12.sp,
        )
    }
}

data class SettingsCallbacks(
    val onOpenPlatformPicker: () -> Unit,
    val onOpenLogin: () -> Unit,
    val onLogout: () -> Unit,
    val onCycleQuality: () -> Unit,
    val onToggleAudioOutputPolicy: () -> Unit,
    val onToggleAlternateSource: () -> Unit,
    val onToggleSinglePlayMode: () -> Unit,
    val onToggleDetailAutoplay: () -> Unit,
    val onToggleKeepListOnSwitch: () -> Unit,
    val onToggleShowLiked: () -> Unit,
    val onCycleLane2: () -> Unit,
    val onCycleLane3: () -> Unit,
    val onToggleShowAlbums: () -> Unit,
    val onToggleShowSearch: () -> Unit,
    val onCycleThemeMode: () -> Unit,
    val onStepArchiveMask: (Int) -> Unit,
    val onToggleStartupAnimation: () -> Unit,
    val onReplayInit: () -> Unit,
    val onToggleVsync: () -> Unit,
    val onStepRenderScale: (Int) -> Unit,
    val onCycleAaMode: () -> Unit,
    val onStepAaScale: (Int) -> Unit,
    val onCycleCdDetailScope: () -> Unit,
    val onToggleMotionMode: () -> Unit,
    val onToggleDiscRotation: () -> Unit,
    val onClearCache: () -> Unit,
    val onClearHistory: () -> Unit,
    val onTogglePerformanceHud: () -> Unit,
    val onRestoreDefaults: () -> Unit,
    val onToggleCheckUpdate: () -> Unit,
)

@Composable
fun DiscoverScreen(
    colors: RhineColors,
    fonts: RhineFonts,
    platform: MusicPlatform,
    playlists: List<MusicPlaylistSummary>,
    catalogTracks: List<MusicTrack>,
    onSelectPlaylist: (MusicPlaylistSummary) -> Unit,
    onPlayTrack: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        TerminalPageHeader(
            colors = colors,
            fonts = fonts,
            pageTitle = "发现",
            badgeIndex = "01",
            badgeSubtitle = "DISCOVER / ${platform.displayName}",
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            if (platform.supportsLogin && playlists.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(14.dp))
                    val hero = playlists.first()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surface)
                            .clickable { onSelectPlaylist(hero) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(100.dp)
                                .background(colors.amber),
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = "FEATURED / 推荐档案",
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 8.5.sp,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = hero.title,
                                color = colors.ink,
                                fontFamily = fonts.bold,
                                fontSize = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = hero.creator.ifBlank { platform.displayName },
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 10.5.sp,
                            )
                        }
                        Text(
                            text = "▶ 载入",
                            color = colors.amber,
                            fontFamily = fonts.bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(end = 16.dp),
                        )
                    }

                    TerminalSectionHeader(
                        colors = colors,
                        fonts = fonts,
                        num = "01",
                        zhTitle = "榜单与歌单档案",
                        enTitle = "CHARTS / ${playlists.size}",
                    )
                }

                itemsIndexed(playlists) { index, pl ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPlaylist(pl) },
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
                                    text = pl.title,
                                    color = colors.ink,
                                    fontFamily = fonts.bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = pl.creator,
                                    color = colors.muted,
                                    fontFamily = fonts.regular,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
            } else {
                item {
                    TerminalSectionHeader(
                        colors = colors,
                        fonts = fonts,
                        num = "01",
                        zhTitle = "${platform.displayName} 全部档案",
                        enTitle = "CATALOG / ${catalogTracks.size}",
                    )
                }
                itemsIndexed(catalogTracks.take(120)) { index, track ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayTrack(index) },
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
                                Text(
                                    text = track.artist,
                                    color = colors.muted,
                                    fontFamily = fonts.regular,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
            }
        }
    }
}

@Composable
fun SearchScreen(
    colors: RhineColors,
    fonts: RhineFonts,
    platform: MusicPlatform,
    fallbackTracks: List<MusicTrack>,
    onlineSearchResults: List<MusicTrack>,
    isSearching: Boolean,
    onRunOnlineSearch: (String) -> Unit,
    onPlayTrack: (MusicTrack) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    val onlineSearch = platform.supportsLogin

    LaunchedEffect(query, platform) {
        if (onlineSearch && query.trim().isNotEmpty()) {
            delay(380L)
            onRunOnlineSearch(query.trim())
        }
    }

    val displayed = remember(query, platform, fallbackTracks, onlineSearchResults) {
        if (onlineSearch) {
            if (query.isBlank()) fallbackTracks.take(30) else onlineSearchResults
        } else {
            val q = query.trim().lowercase()
            if (q.isEmpty()) {
                fallbackTracks.take(40)
            } else {
                fallbackTracks.filter {
                    it.title.lowercase().contains(q) ||
                        it.artist.lowercase().contains(q) ||
                        it.album.lowercase().contains(q)
                }.take(80)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        TerminalPageHeader(
            colors = colors,
            fonts = fonts,
            pageTitle = "搜索",
            badgeIndex = "02",
            badgeSubtitle = "SEARCH / ${platform.displayName}",
        )

        val searchFocusRequester = remember { FocusRequester() }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .border(0.8.dp, colors.line)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { searchFocusRequester.requestFocus() },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = if (onlineSearch) {
                            "输入歌名或歌手联网检索 ${platform.displayName}..."
                        } else {
                            "输入关键词筛选（当前 ${fallbackTracks.size} 首）..."
                        },
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.5.sp,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = colors.ink,
                        fontFamily = fonts.regular,
                        fontSize = 13.sp,
                    ),
                    cursorBrush = SolidColor(colors.amber),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocusRequester),
                )
            }
            if (isSearching) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "正在检索 ${platform.displayName} 在线曲库...",
                    color = colors.amber,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            itemsIndexed(displayed) { index, track ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlayTrack(track) },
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
                            Text(
                                text = "${track.artist} · ${track.album.ifBlank { platform.displayName }}",
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "播放 ▶",
                            color = colors.amber,
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.6.dp)
                            .background(colors.line),
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    colors: RhineColors,
    fonts: RhineFonts,
    settings: RhineAppSettings,
    accountDisplayLabel: String,
    isPlatformLoggedIn: Boolean,
    fps: Int,
    renderWidth: Int,
    renderHeight: Int,
    heroCdCount: Int,
    cacheSummaryText: String,
    eapiOk: Boolean,
    loadedTrackCount: Int,
    versionLabel: String,
    statusBanner: String,
    callbacks: SettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        TerminalPageHeader(
            colors = colors,
            fonts = fonts,
            pageTitle = "设置",
            badgeIndex = "03",
            badgeSubtitle = "SETTINGS / 终端配置",
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(14.dp))

            // 01 ACCESS / 音乐平台
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface),
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(96.dp)
                        .background(colors.amber),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "ACCESS / 音乐平台",
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 8.5.sp,
                        )
                        Text(
                            text = "切换平台 ↗",
                            color = colors.ink,
                            fontFamily = fonts.regular,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .clickable(onClick = callbacks.onOpenPlatformPicker)
                                .padding(vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = settings.platform.displayName,
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 18.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val statusText = when (settings.platform) {
                            MusicPlatform.SIREN -> "塞壬直连 · 已缓存 $loadedTrackCount 首"
                            MusicPlatform.LOCAL -> "MediaStore 本机扫描 · $loadedTrackCount 首"
                            else -> if (isPlatformLoggedIn) {
                                "已登录: $accountDisplayLabel"
                            } else {
                                "尚未登录 · 游客榜单可用 ($loadedTrackCount)"
                            }
                        }
                        Text(
                            text = statusText,
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (settings.platform.supportsLogin) {
                            Text(
                                text = if (isPlatformLoggedIn) "退出登录 ↗" else "登录账号 ↗",
                                color = if (isPlatformLoggedIn) colors.muted else colors.amber,
                                fontFamily = fonts.regular,
                                fontSize = 10.sp,
                                modifier = Modifier
                                    .clickable(onClick = if (isPlatformLoggedIn) callbacks.onLogout else callbacks.onOpenLogin)
                                    .padding(start = 8.dp, top = 2.dp, bottom = 2.dp),
                            )
                        }
                    }
                }
            }

            if (statusBanner.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.amber.copy(alpha = 0.12f))
                        .border(0.6.dp, colors.amber)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = statusBanner,
                        color = colors.amber,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                    )
                }
            }

            // 02 音频 / AUDIO
            TerminalSectionHeader(colors, fonts, "02", "音频", "AUDIO")
            if (settings.platform != MusicPlatform.LOCAL) {
                SettingChoiceRow(
                    colors = colors,
                    fonts = fonts,
                    title = "音质",
                    valueLabel = settings.soundQuality.label,
                    onClick = callbacks.onCycleQuality,
                )
            }
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "输出格式",
                subtitle = "跟随系统通常兼容性最好；保留源格式仅在设备直出支持时生效",
                valueLabel = settings.audioOutputPolicy.label,
                onClick = callbacks.onToggleAudioOutputPolicy,
            )
            if (settings.platform != MusicPlatform.LOCAL && settings.platform != MusicPlatform.SIREN) {
                SettingChoiceRow(
                    colors = colors,
                    fonts = fonts,
                    title = "替代音源",
                    subtitle = "主源无版权或不可播时自动跨源解析可播音轨",
                    valueLabel = if (settings.alternateSource) "开启（跨源回退）" else "关闭（使用平台默认）",
                    onClick = callbacks.onToggleAlternateSource,
                )
            }
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "媒体服务内核",
                valueLabel = "MediaSession + FadePCM",
            )

            // 03 播放 / PLAYBACK
            TerminalSectionHeader(colors, fonts, "03", "播放", "PLAYBACK")
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "点击播放单曲",
                valueLabel = settings.singlePlayMode.label,
                onClick = callbacks.onToggleSinglePlayMode,
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "进入详情自动播放",
                valueLabel = if (settings.detailAutoplay) "开启" else "关闭",
                onClick = callbacks.onToggleDetailAutoplay,
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "切歌不打开详情",
                subtitle = "上一首/下一首保持当前列表；资料库单击即直接播放",
                valueLabel = if (settings.keepListOnSwitch) "开启" else "关闭",
                onClick = callbacks.onToggleKeepListOnSwitch,
            )

            // 04 资料库显示 / ARCHIVE DISPLAY
            TerminalSectionHeader(colors, fonts, "04", "资料库显示", "ARCHIVE DISPLAY")
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "喜欢的歌曲（第 1 栏）",
                subtitle = "本地音乐平台下显示全部扫描曲目",
                valueLabel = if (settings.showLikedTab) "显示" else "隐藏此栏",
                onClick = callbacks.onToggleShowLiked,
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "每日推荐 / 我的歌单（第 2 栏）",
                valueLabel = settings.lane2Mode.label,
                onClick = callbacks.onCycleLane2,
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "雷达歌单 / 收藏歌单（第 3 栏）",
                valueLabel = settings.lane3Mode.label,
                onClick = callbacks.onCycleLane3,
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "收藏专辑 / 全部专辑（第 4 栏）",
                valueLabel = if (settings.showAlbumsTab) "显示" else "隐藏此栏",
                onClick = callbacks.onToggleShowAlbums,
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "搜索结果（搜索栏）",
                valueLabel = if (settings.showSearchTab) "显示" else "隐藏此栏",
                onClick = callbacks.onToggleShowSearch,
            )

            // 05 终端偏好 / TERMINAL PREFERENCES
            TerminalSectionHeader(colors, fonts, "05", "终端偏好", "TERMINAL PREFERENCES")
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "界面配色",
                valueLabel = settings.themeMode.label,
                onClick = callbacks.onCycleThemeMode,
            )
            SettingStepperRow(
                colors = colors,
                fonts = fonts,
                title = "右侧画面遮罩",
                subtitle = "调节资料库底部渐变及背景亚克力遮罩浓度",
                valueLabel = if (settings.archiveMaskPercent == 0) "0 · 关闭" else "${settings.archiveMaskPercent}%",
                onDecrement = { callbacks.onStepArchiveMask(-10) },
                onIncrement = { callbacks.onStepArchiveMask(10) },
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "初始化动画",
                valueLabel = if (settings.startupAnimation) "开启" else "关闭",
                onClick = callbacks.onToggleStartupAnimation,
            )
            SettingActionRow(
                colors = colors,
                fonts = fonts,
                title = "手动显示初始化页面",
                actionLabel = "Reinitialize",
                onClick = callbacks.onReplayInit,
            )

            // 06 渲染设置 / RENDERING SETTINGS
            TerminalSectionHeader(colors, fonts, "06", "渲染设置", "RENDERING SETTINGS")
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "图形后端",
                subtitle = if (eapiOk) {
                    "EAPI/MD5/VKey 纯 Kotlin 就绪 · 缓冲 ${renderWidth}×$renderHeight · 精模 CD $heroCdCount"
                } else {
                    "加解密链路异常"
                },
                valueLabel = "OpenGL ES 3.0 · $fps FPS",
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "垂直同步",
                valueLabel = if (settings.vsyncEnabled) "开启" else "关闭",
                onClick = callbacks.onToggleVsync,
            )
            SettingStepperRow(
                colors = colors,
                fonts = fonts,
                title = "渲染分辨率",
                subtitle = "即时调整离屏 HDR FBO 渲染比例",
                valueLabel = if (settings.renderScalePercent == 100) "100% · 原生" else "${settings.renderScalePercent}%",
                onDecrement = { callbacks.onStepRenderScale(-1) },
                onIncrement = { callbacks.onStepRenderScale(1) },
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "抗锯齿与超分辨率",
                valueLabel = settings.aaMode.label,
                onClick = callbacks.onCycleAaMode,
            )
            if (settings.aaMode.id == "ssaa") {
                SettingStepperRow(
                    colors = colors,
                    fonts = fonts,
                    title = "抗锯齿倍率",
                    valueLabel = "${settings.aaScalePercent}%",
                    onDecrement = { callbacks.onStepAaScale(-25) },
                    onIncrement = { callbacks.onStepAaScale(25) },
                )
            }
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "CD 细节视野",
                subtitle = "切换保留左侧 4 张/右侧 8 张精模，或仅显示当前选中 CD",
                valueLabel = settings.cdDetailScope.label,
                onClick = callbacks.onCycleCdDetailScope,
            )
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "动态效果",
                valueLabel = settings.motionMode.label,
                onClick = callbacks.onToggleMotionMode,
            )

            // 07 实验性功能 / EXPERIMENTAL FEATURES
            TerminalSectionHeader(colors, fonts, "07", "实验性功能", "EXPERIMENTAL FEATURES")
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "唱片旋转",
                subtitle = "播放时持续旋转内盘封面；关闭可降低渲染占用与发热",
                valueLabel = if (settings.discRotation) "开启 / 点击关闭" else "关闭 / 点击开启",
                onClick = callbacks.onToggleDiscRotation,
            )

            // 08 存储与缓存 / STORAGE
            TerminalSectionHeader(colors, fonts, "08", "存储与缓存", "STORAGE")
            SettingActionRow(
                colors = colors,
                fonts = fonts,
                title = "清除封面与临时缓存",
                subtitle = cacheSummaryText,
                actionLabel = "清除缓存",
                onClick = callbacks.onClearCache,
            )
            SettingActionRow(
                colors = colors,
                fonts = fonts,
                title = "搜索与播放历史",
                subtitle = "清空在线检索记录与播放队列状态",
                actionLabel = "清除历史",
                onClick = callbacks.onClearHistory,
            )

            // 09 性能与诊断 / PERFORMANCE
            TerminalSectionHeader(colors, fonts, "09", "性能与诊断", "PERFORMANCE")
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "实时性能诊断面板",
                subtitle = "开启后在右上角悬浮显示 FPS、分辨率与精模 CD 统计",
                valueLabel = if (settings.showPerformanceHud) "显示" else "隐藏",
                onClick = callbacks.onTogglePerformanceHud,
            )

            // 10 配置管理 / CONFIG
            TerminalSectionHeader(colors, fonts, "10", "配置管理", "CONFIG")
            SettingActionRow(
                colors = colors,
                fonts = fonts,
                title = "恢复默认设置",
                subtitle = "仅重置终端与渲染偏好，平台与账号登录状态保持不变",
                actionLabel = "恢复默认",
                highlight = false,
                onClick = callbacks.onRestoreDefaults,
            )

            // 11 软件更新 / SOFTWARE UPDATE
            TerminalSectionHeader(colors, fonts, "11", "软件更新", "SOFTWARE UPDATE")
            SettingChoiceRow(
                colors = colors,
                fonts = fonts,
                title = "启动自动检查更新",
                subtitle = "当前版本 / $versionLabel (Pure Kotlin · GLES 3.0)",
                valueLabel = if (settings.checkUpdateOnStartup) "开启" else "关闭",
                onClick = callbacks.onToggleCheckUpdate,
            )
            SettingActionRow(
                colors = colors,
                fonts = fonts,
                title = "发布页面与更新日志",
                actionLabel = "前往 GitHub ↗",
                onClick = { openExternalUrl("https://github.com/MikeQu223/Rhine-Music-Database/releases") },
            )

            // 12 项目与开源参考 / PROJECT
            TerminalSectionHeader(colors, fonts, "12", "项目与开源参考", "PROJECT")
            SettingLinkRow(colors, fonts, "本项目 / Rhine Music Database") {
                openExternalUrl("https://github.com/MikeQu223/Rhine-Music-Database")
            }
            SettingLinkRow(colors, fonts, "界面原项目 / RhineLabUI") {
                openExternalUrl("https://github.com/RhineLabUI")
            }
            SettingLinkRow(colors, fonts, "歌词参考 / LyricsX") {
                openExternalUrl("https://github.com/ddddxxx/LyricsX")
            }
            SettingLinkRow(colors, fonts, "格式移植 / LyricsKit") {
                openExternalUrl("https://github.com/ddddxxx/LyricsKit")
            }
            SettingLinkRow(colors, fonts, "同步与匹配参考 / Lyrimuse") {
                openExternalUrl("https://github.com/lyrimuse")
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun PerformanceHudCard(
    colors: RhineColors,
    fonts: RhineFonts,
    fps: Int,
    renderWidth: Int,
    renderHeight: Int,
    heroCount: Int,
    rackCount: Int,
    aaLabel: String,
    scopeLabel: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 56.dp, end = 12.dp)
            .width(196.dp)
            .background(colors.paper.copy(alpha = 0.88f))
            .border(0.8.dp, colors.amber.copy(alpha = 0.7f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = "$fps FPS · GLES 3.0",
            color = colors.amber,
            fontFamily = fonts.bold,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = "FBO ${renderWidth}×$renderHeight · $aaLabel",
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = 9.5.sp,
        )
        Text(
            text = "Hero CD $heroCount / Rack $rackCount",
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = 9.5.sp,
        )
        Text(
            text = scopeLabel,
            color = colors.amber.copy(alpha = 0.9f),
            fontFamily = fonts.regular,
            fontSize = 9.5.sp,
        )
    }
}

@Composable
fun PlatformPickerOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    currentPlatform: MusicPlatform,
    onSelectPlatform: (MusicPlatform) -> Unit,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper.copy(alpha = 0.92f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .background(colors.surface)
                .border(0.8.dp, colors.line)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "PROVIDER / 切换音乐源（共 ${MusicPlatform.entries.size} 个）",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 9.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "选择音乐平台",
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 18.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    RhineCloseIcon(color = colors.ink, size = 16.dp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                MusicPlatform.entries.forEach { p ->
                    val selected = p == currentPlatform
                    val desc = when (p) {
                        MusicPlatform.NETEASE -> "WEAPI / EAPI 纯 Kotlin 加密直连 · 扫码或 Cookie 登录"
                        MusicPlatform.QQ -> "musicu.fcg + VKey + Ptlogin 扫码 · 全类搜索与巅峰榜单"
                        MusicPlatform.KUGOU -> "gateway.kugou.com Android 签名 · 榜单与试听直连"
                        MusicPlatform.BODIAN -> "bd-api.kuwo.cn 直连 · 榜单、搜索、试听与扫码登录"
                        MusicPlatform.SIREN -> "Monster Siren 官网曲库直连（免费全量音轨）"
                        MusicPlatform.LOCAL -> "Android MediaStore 扫描本机音乐与内嵌封面"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(if (selected) colors.amber.copy(alpha = 0.16f) else colors.raised)
                            .border(0.7.dp, if (selected) colors.amber else colors.line)
                            .clickable { onSelectPlatform(p) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = p.displayName,
                                color = colors.ink,
                                fontFamily = fonts.bold,
                                fontSize = 14.5.sp,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = desc,
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 10.sp,
                            )
                        }
                        if (selected) {
                            Text(
                                text = "CURRENT",
                                color = colors.amber,
                                fontFamily = fonts.bold,
                                fontSize = 9.5.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlatformLoginOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    platform: MusicPlatform,
    qrBitmap: Bitmap?,
    statusText: String,
    onRefreshQr: () -> Unit,
    onImportCookie: (String) -> Unit,
    onClose: () -> Unit,
) {
    var cookieInput by remember { mutableStateOf("") }
    val placeholderHint = when (platform) {
        MusicPlatform.QQ -> "uin=123456; qm_keyst=..."
        MusicPlatform.KUGOU -> "userid=123456; token=..."
        MusicPlatform.BODIAN -> "bodian_uid=...; bodian_token=..."
        else -> "MUSIC_U=...;"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper.copy(alpha = 0.94f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .background(colors.surface)
                .border(0.8.dp, colors.line)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "${platform.id.uppercase()} AUTH / 账号鉴权",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 9.sp,
                    )
                    Text(
                        text = "${platform.displayName}扫码登录",
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 18.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    RhineCloseIcon(color = colors.ink, size = 16.dp)
                }
            }

            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .size(188.dp)
                    .background(colors.raised)
                    .border(1.dp, colors.line)
                    .clickable(onClick = onRefreshQr),
                contentAlignment = Alignment.Center,
            ) {
                if (qrBitmap != null && !qrBitmap.isRecycled) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "${platform.displayName}登录二维码",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                    )
                } else {
                    Text(
                        text = "点击生成二维码",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = statusText,
                color = colors.amber,
                fontFamily = fonts.regular,
                fontSize = 11.5.sp,
            )

            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.7.dp)
                    .background(colors.line),
            )
            Spacer(Modifier.height(12.dp))

            Text(
                text = "或直接粘贴 ${platform.displayName} 凭据导入会话：",
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.sp,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(colors.paper)
                        .border(0.7.dp, colors.line)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    if (cookieInput.isEmpty()) {
                        Text(
                            text = placeholderHint,
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                        )
                    }
                    BasicTextField(
                        value = cookieInput,
                        onValueChange = { cookieInput = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = colors.ink,
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                        ),
                        cursorBrush = SolidColor(colors.amber),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(colors.amber)
                        .clickable {
                            if (cookieInput.isNotBlank()) onImportCookie(cookieInput)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "导入",
                        color = colors.paper,
                        fontFamily = fonts.bold,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun QueueOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    tracks: List<MusicTrack>,
    selectedIdx: Int,
    playbackMode: PlaybackMode,
    onCycleMode: () -> Unit,
    onJumpToTrack: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.paper.copy(alpha = 0.96f))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "PLAYBACK QUEUE / 播放队列",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "共 ${tracks.size} 首音轨",
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 20.sp,
                )
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                RhineCloseIcon(color = colors.ink, size = 18.dp)
            }
        }

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .border(0.7.dp, colors.line)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ON AIR / 当前歌曲",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 8.5.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tracks.getOrNull(selectedIdx)?.title ?: "等待音轨",
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .background(colors.raised)
                        .clickable(onClick = onCycleMode)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = playbackMode.label,
                        color = colors.amber,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            itemsIndexed(tracks) { index, track ->
                val current = index == selectedIdx
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (current) colors.amber.copy(alpha = 0.12f) else colors.paper)
                        .clickable { onJumpToTrack(index) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (current) "●" else "%02d".format(index + 1),
                            color = if (current) colors.amber else colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                            modifier = Modifier.width(30.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = colors.ink,
                                fontFamily = if (current) fonts.bold else fonts.regular,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = track.artist,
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
        }
    }
}
