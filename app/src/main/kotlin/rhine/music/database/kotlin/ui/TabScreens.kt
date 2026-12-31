package rhine.music.database.kotlin.ui

import androidx.activity.compose.BackHandler
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import rhine.music.database.kotlin.data.ScrollMemoryStore
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import rhine.music.database.kotlin.data.AppUpdateDownloader
import rhine.music.database.kotlin.data.AppUpdatePhase
import rhine.music.database.kotlin.data.AppUpdateUiState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import rhine.music.database.kotlin.audio.AutoEqParser
import rhine.music.database.kotlin.audio.DspConfig
import rhine.music.database.kotlin.audio.DspCrossfeedMode
import rhine.music.database.kotlin.audio.DspEqPreset
import rhine.music.database.kotlin.audio.DspSpaceMode
import rhine.music.database.kotlin.audio.DspTuningMode
import rhine.music.database.kotlin.audio.PlaybackFailurePolicy
import rhine.music.database.kotlin.audio.RhineMediaService
import rhine.music.database.kotlin.audio.UsbDacOutput
import rhine.music.database.kotlin.data.PlaylistSource
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.protocol.AaMode
import rhine.music.database.kotlin.protocol.AnimationSpeed
import rhine.music.database.kotlin.protocol.ArchiveTheme
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveLane3Mode
import rhine.music.database.kotlin.protocol.ArchiveSearchSlotMode
import rhine.music.database.kotlin.protocol.AudioEngineMode
import rhine.music.database.kotlin.protocol.AudioOutputPolicy
import rhine.music.database.kotlin.protocol.BootAnimationStyle
import rhine.music.database.kotlin.protocol.CdDetailScope
import kotlin.math.roundToInt
import rhine.music.database.kotlin.protocol.MotionMode
import rhine.music.database.kotlin.protocol.SinglePlayMode
import rhine.music.database.kotlin.protocol.SoundQuality
import rhine.music.database.kotlin.protocol.ThemeMode
import rhine.music.database.kotlin.protocol.MusicAlbum
import rhine.music.database.kotlin.protocol.MusicArtist
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.PlaylistTrackOrder
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.protocol.SearchResult
import rhine.music.database.kotlin.protocol.SearchType

@Composable
fun BottomPlayerAndNav(
    colors: RhineColors,
    fonts: RhineFonts,
    currentTitle: String,
    currentSubtitle: String,
    currentCover: Bitmap?,
    isPlaying: Boolean,
    activeNavTab: MainNavTab,
    positionMs: Long = 0L,
    durationMs: Long = 0L,
    onOpenDetail: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit,
    onSelectNavTab: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    if (colors.isGlass) {
        GlassBottomPlayerAndNav(
            colors = colors,
            fonts = fonts,
            currentTitle = currentTitle,
            currentSubtitle = currentSubtitle,
            currentCover = currentCover,
            isPlaying = isPlaying,
            activeNavTab = activeNavTab,
            progress = progress,
            onOpenDetail = onOpenDetail,
            onTogglePlay = onTogglePlay,
            onNext = onNext,
            onOpenQueue = onOpenQueue,
            onSelectNavTab = onSelectNavTab,
            modifier = modifier,
        )
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.paper)
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(colors.line),
        ) {
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(colors.amber),
                )
            }
        }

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
                                .padding(horizontal = 8.dp)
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
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.en,
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 7.2.sp,
                            letterSpacing = 0.3.sp,
                            maxLines = 1,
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


/**
 * 透明主题的竖屏底部控制层：参考上游 iOS 液态玻璃布局，
 * 迷你播放器与底部导航各是一枚悬浮的圆角玻璃胶囊，3D 场景从胶囊下方透出。
 */
@Composable
private fun GlassBottomPlayerAndNav(
    colors: RhineColors,
    fonts: RhineFonts,
    currentTitle: String,
    currentSubtitle: String,
    currentCover: Bitmap?,
    isPlaying: Boolean,
    activeNavTab: MainNavTab,
    progress: Float,
    onOpenDetail: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit,
    onSelectNavTab: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val capsule = RoundedCornerShape(50)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .liquidGlass(capsule, base = colors.paper, opacity = 0.58f, borderAlpha = 0.34f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenDetail,
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 11.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (currentCover != null && !currentCover.isRecycled) {
                        Image(
                            bitmap = currentCover.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(text = "♪", color = colors.muted, fontSize = 16.sp)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (currentSubtitle.isBlank()) {
                        Text(
                            text = currentTitle.ifBlank { "未在播放" },
                            color = colors.ink.copy(alpha = 0.88f),
                            fontFamily = fonts.demibold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = currentTitle.ifBlank { "未在播放" },
                            color = colors.ink,
                            fontFamily = fonts.demibold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = currentSubtitle,
                            color = colors.ink.copy(alpha = 0.68f),
                            fontFamily = fonts.regular,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onTogglePlay,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPlaying) {
                        RhinePauseIcon(color = GlassHighlightColor, size = 16.dp, barWidth = 2.2.dp)
                    } else {
                        RhineTriangleIcon(color = GlassHighlightColor, filled = true, size = 16.dp)
                    }
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onNext,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    RhineSkipIcon(color = GlassHighlightColor, isNext = true, size = 17.dp, strokeWidth = 1.6.dp)
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenQueue,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    RhineQueueIcon(color = GlassHighlightColor.copy(alpha = 0.85f), size = 16.dp, strokeWidth = 1.5.dp)
                }
            }
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 24.dp, vertical = 2.dp)
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(capsule)
                        .background(Color.White.copy(alpha = 0.14f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .background(colors.amber),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .liquidGlass(capsule, base = colors.paper, opacity = 0.62f, borderAlpha = 0.34f)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainNavTab.entries.forEach { tab ->
                val selected = tab == activeNavTab
                val fg = if (selected) colors.amber else GlassHighlightColor.copy(alpha = 0.84f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(capsule)
                        .then(
                            if (selected) {
                                Modifier
                                    .background(colors.amber.copy(alpha = 0.16f))
                                    .border(0.8.dp, colors.amber.copy(alpha = 0.42f), capsule)
                            } else {
                                Modifier
                            },
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectNavTab(tab) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlassTabIcon(tab = tab, color = fg, iconSize = 19.dp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.zh,
                            color = fg,
                            fontFamily = if (selected) fonts.demibold else fonts.regular,
                            fontSize = 9.8.sp,
                            maxLines = 1,
                        )
                    }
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
            .then(if (colors.isGlass) Modifier else Modifier.background(colors.paper))
            .rhineStatusBarsPadding()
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
                    .clip(RoundedCornerShape(if (colors.isGlass) 6.dp else 4.dp))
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
                .background(if (colors.isGlass) colors.line.copy(alpha = 0.55f) else colors.ink.copy(alpha = 0.8f)),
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
                    .then(
                        if (colors.isGlass) {
                            Modifier.clip(RoundedCornerShape(6.dp)).background(colors.amber.copy(alpha = 0.22f))
                        } else {
                            Modifier.clip(RoundedCornerShape(4.dp)).background(colors.ink)
                        },
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = num,
                    color = if (colors.isGlass) colors.amber else colors.paper,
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
                    .glassCard(colors, cornerRadius = 10.dp, opacity = 0.52f)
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
private fun SettingDropdownRow(
    colors: RhineColors,
    fonts: RhineFonts,
    title: String,
    valueLabel: String,
    options: List<String>,
    selectedIndex: Int,
    subtitle: String? = null,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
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
            Box {
                Row(
                    modifier = Modifier
                        .width(174.dp)
                        .glassCard(colors, cornerRadius = 10.dp, opacity = 0.52f)
                        .clickable { expanded = true }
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
                    Text(
                        text = "⌄",
                        color = colors.muted,
                        fontSize = 13.sp,
                    )
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier.background(colors.raised),
                ) {
                    options.forEachIndexed { index, label ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = label,
                                    color = if (index == selectedIndex) colors.amber else colors.ink,
                                    fontFamily = if (index == selectedIndex) fonts.bold else fonts.regular,
                                    fontSize = 12.sp,
                                )
                            },
                            onClick = {
                                expanded = false
                                if (index != selectedIndex) onSelect(index)
                            },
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
                            .glassCard(colors, cornerRadius = 10.dp, opacity = 0.52f)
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
                            .glassCard(colors, cornerRadius = 10.dp, opacity = 0.52f)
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

/** 无级滑杆行：拖动或点按轨道设置 0..1 的比例。 */
@Composable
private fun SettingSliderRow(
    colors: RhineColors,
    fonts: RhineFonts,
    title: String,
    valueLabel: String,
    fraction: Float,
    subtitle: String? = null,
    onFraction: (Float) -> Unit,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val currentOnFraction by rememberUpdatedState(onFraction)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = colors.ink, fontFamily = fonts.regular, fontSize = 13.sp)
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(text = subtitle, color = colors.muted, fontFamily = fonts.regular, fontSize = 10.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.width(174.dp)) {
                Text(
                    text = valueLabel,
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                )
                Spacer(Modifier.height(6.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                currentOnFraction((offset.x / size.width).coerceIn(0f, 1f))
                            }
                        }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                currentOnFraction((change.position.x / size.width).coerceIn(0f, 1f))
                            }
                        },
                ) {
                    val y = size.height / 2f
                    val x = size.width * clamped
                    drawLine(colors.line, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
                    drawLine(colors.amber, Offset(0f, y), Offset(x, y), strokeWidth = 2.dp.toPx())
                    drawCircle(colors.ink, radius = 5.dp.toPx(), center = Offset(x, y))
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
                    .glassCard(
                        colors,
                        cornerRadius = 10.dp,
                        opacity = if (highlight) 0.65f else 0.52f,
                        selected = highlight,
                    )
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
            .glassCard(colors, cornerRadius = 10.dp, opacity = 0.52f)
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
    val onOpenPlaylistManager: () -> Unit,
    val onSelectQuality: (SoundQuality) -> Unit,
    val onSelectAudioOutputPolicy: (AudioOutputPolicy) -> Unit,
    val onSelectAudioEngineMode: (AudioEngineMode) -> Unit = {},
    val onUpdateDspConfig: ((DspConfig) -> DspConfig) -> Unit = {},
    val onResetDspConfig: () -> Unit = {},
    val onSelectAlternateSource: (Boolean) -> Unit,
    val onSelectPlaybackFailurePolicy: (PlaybackFailurePolicy) -> Unit,
    val onSelectSinglePlayMode: (SinglePlayMode) -> Unit,
    val onSelectPlaylistTrackOrder: (PlaylistTrackOrder) -> Unit,
    val onUiScale: (Float) -> Unit,
    val onSelectAutoRotate: (Boolean) -> Unit,
    val onSelectArchiveAtlasHighRes: (Boolean) -> Unit,
    val onSelectDetailAutoplay: (Boolean) -> Unit,
    val onSelectKeepListOnSwitch: (Boolean) -> Unit,
    val onStepVolume: (Int) -> Unit,
    val onSelectLyricsTranslation: (Boolean) -> Unit,
    val onSelectLyricsWordHighlight: (Boolean) -> Unit,
    val onSelectShowLiked: (Boolean) -> Unit,
    val onSelectLane2: (ArchiveLane2Mode) -> Unit,
    val onSelectLane3: (ArchiveLane3Mode) -> Unit,
    val onSelectShowAlbums: (Boolean) -> Unit,
    val onSelectSearchSlot: (ArchiveSearchSlotMode) -> Unit,
    val onSelectArchiveTrackLoop: (Boolean) -> Unit,
    val onSelectAutoCollectionOverview: (Boolean) -> Unit,
    val onSelectThemeMode: (ThemeMode) -> Unit,
    val onSelectArchiveTheme: (ArchiveTheme) -> Unit,
    val onStepGlassBoxTransparency: (Int) -> Unit,
    val onSelectSpineTitle: (Boolean) -> Unit,
    val onStepArchiveMask: (Int) -> Unit,
    val onSelectStartupAnimation: (Boolean) -> Unit,
    val onSelectBootAnimationStyle: (BootAnimationStyle) -> Unit = {},
    val onReplayInit: () -> Unit,
    val onSelectUiSounds: (Boolean) -> Unit,
    val onSelectVsync: (Boolean) -> Unit,
    val onStepRenderScale: (Int) -> Unit,
    val onSelectDynamicResolution: (Boolean) -> Unit,
    val onSelectDynamicResolutionPercent: (Int) -> Unit,
    val onSelectAaMode: (AaMode) -> Unit,
    val onStepAaScale: (Int) -> Unit,
    val onStepFsrSharpness: (Int) -> Unit,
    val onSelectCdDetailScope: (CdDetailScope) -> Unit,
    val onSelectMotionMode: (MotionMode) -> Unit,
    val onChangeAnimationSpeed: (Float) -> Unit,
    val onChangeCdRotationSpeed: (Float) -> Unit,
    val onSelectDiscRotation: (Boolean) -> Unit,
    val onSelectAudioCacheLimit: (Int) -> Unit,
    val onClearAudioCache: () -> Unit,
    val onSelectSongCacheLimit: (Int) -> Unit,
    val onOpenCachedSongs: () -> Unit,
    val onImportLocalAudio: () -> Unit,
    val onClearSongCache: () -> Unit,
    val onClearCache: () -> Unit,
    val onClearSearchHistory: () -> Unit,
    val onClearPlayHistory: () -> Unit,
    val onSelectPerformanceHud: (Boolean) -> Unit,
    val onSelectRenderProfiling: (Boolean) -> Unit,
    val onRestoreDefaults: () -> Unit,
    val onSelectCheckUpdate: (Boolean) -> Unit,
    val onCheckUpdateNow: () -> Unit,
    val onCheckProjectUpdateNow: () -> Unit,
    val onDownloadProjectUpdate: (Boolean) -> Unit = {},
    val onCancelProjectUpdateDownload: () -> Unit = {},
    val onInstallProjectUpdate: () -> Unit = {},
)

/**
 * 竖屏搜索浏览分类卡片模型（对齐上游 78182d0 / aa2b0cc）。
 */
data class SearchBrowseCategory(
    val id: String,
    val name: String,
    val subtitle: String,
    val accentHex: Long,
    val coverUrl: String = "",
    val isPodcast: Boolean = false,
)

/** 分类配图去重：保证两张分类卡不显示相同的封面 URL，重复项置空改用配色占位。 */
fun deduplicateCategoryCovers(categories: List<SearchBrowseCategory>): List<SearchBrowseCategory> {
    val seen = HashSet<String>()
    return categories.map { cat ->
        val clean = cat.coverUrl.trim()
        if (clean.isEmpty() || seen.add(clean)) {
            cat
        } else {
            cat.copy(coverUrl = "")
        }
    }
}

@Composable
fun SearchScreen(
    colors: RhineColors,
    fonts: RhineFonts,
    platform: MusicPlatform,
    query: String,
    onQueryChange: (String) -> Unit,
    searchType: SearchType,
    onSelectType: (SearchType) -> Unit,
    result: SearchResult?,
    isSearching: Boolean,
    history: List<String>,
    onApplyHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    fallbackTracks: List<MusicTrack>,
    likedKeys: Set<String>,
    supportsLibraryActions: Boolean,
    supportsComments: Boolean,
    onRunSearch: (String, SearchType) -> Unit,
    onLoadMore: () -> Unit,
    /** 搜索联想：只有支持的平台才传；输入停顿 250ms 后拉取。 */
    suggest: (suspend (String) -> List<String>)? = null,
    onPlayTrack: (MusicTrack) -> Unit,
    onOpenAlbum: (MusicAlbum) -> Unit,
    onOpenPlaylist: (MusicPlaylistSummary) -> Unit,
    /** 歌单收藏：搜索结果里的歌单行右侧也带收藏按钮。 */
    favorite: DiscoverFavoriteState,
    onOpenArtist: (MusicArtist) -> Unit,
    onToggleLike: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onOpenComments: (MusicTrack) -> Unit,
    /** 已手动缓存的曲目身份键（platform:id）。 */
    cachedKeys: Set<String> = emptySet(),
    onCacheTrack: (MusicTrack) -> Unit = {},
    /** 搜索空态浏览：唱片榜单、双列分类索引、歌单与播客分段（#4）。 */
    browseCharts: List<DiscoverEntry> = emptyList(),
    browseCategories: List<SearchBrowseCategory> = emptyList(),
    activeBrowseCategory: SearchBrowseCategory? = null,
    browseCategoryPlaylists: List<DiscoverEntry> = emptyList(),
    browseCategoryPodcasts: List<DiscoverEntry> = emptyList(),
    browseLoading: Boolean = false,
    onSelectBrowseCategory: (SearchBrowseCategory?) -> Unit = {},
    scrollMemoryKey: String = "",
    wideModal: WideModalInfo? = null,
    modifier: Modifier = Modifier,
) {
    val multiType = platform.supportsLogin
    val searchFocusRequester = remember { FocusRequester() }
    val showResults = query.trim().isNotEmpty()
    val current = result?.takeIf { it.type == searchType }

    LaunchedEffect(query, searchType, platform) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            delay(380L)
            onRunSearch(trimmed, searchType)
        }
    }

    WideModalBox(wideModal, colors, fonts) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (wideModal != null && colors.isGlass) Modifier else Modifier.glassBackdrop(colors)),
    ) {
        if (wideModal == null) TerminalPageHeader(
            colors = colors,
            fonts = fonts,
            pageTitle = "搜索",
            badgeIndex = "03",
            badgeSubtitle = "SEARCH / ${platform.displayName}",
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassCard(colors, cornerRadius = 18.dp, opacity = 0.56f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { searchFocusRequester.requestFocus() },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = if (multiType) {
                            "输入歌名、专辑、歌单或歌手检索 ${platform.displayName}..."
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
                    onValueChange = onQueryChange,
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
            if (multiType) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchType.entries.forEach { type ->
                        val active = type == searchType
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onSelectType(type) },
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = type.label,
                                color = if (active) colors.ink else colors.muted,
                                fontFamily = if (active) fonts.bold else fonts.regular,
                                fontSize = 11.5.sp,
                                modifier = Modifier.padding(vertical = 6.dp),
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
            if (isSearching) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "正在检索 ${platform.displayName} ...",
                    color = colors.amber,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                )
            }
        }

    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(query, suggest) {
        if (suggest == null || query.isBlank()) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        suggestions = runCatching { suggest(query) }.getOrDefault(emptyList())
    }

    val listMemKey = if (scrollMemoryKey.isNotBlank()) "$scrollMemoryKey:${searchType.name}:${query.trim()}" else ""
    val restoredPos = remember(listMemKey) { ScrollMemoryStore.restore(listMemKey) }
    val searchListState = rememberLazyListState(
        initialFirstVisibleItemIndex = restoredPos.first,
        initialFirstVisibleItemScrollOffset = restoredPos.second,
    )
    DisposableEffect(listMemKey) {
        onDispose {
            if (listMemKey.isNotBlank()) {
                ScrollMemoryStore.save(
                    listMemKey,
                    searchListState.firstVisibleItemIndex,
                    searchListState.firstVisibleItemScrollOffset,
                )
            }
        }
    }

        LazyColumn(
            state = searchListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            if (suggestions.isNotEmpty()) {
                item {
                    Text(
                        text = "搜索联想 / SUGGEST",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(suggestions) { hint ->
                            Box(
                                modifier = Modifier
                                    .glassPill(colors)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { onApplyHistory(hint) },
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = hint,
                                    color = colors.ink,
                                    fontFamily = fonts.regular,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
            if (!showResults) {
                if (history.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "搜索历史 / HISTORY",
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 9.sp,
                            )
                            Text(
                                text = "清空",
                                color = colors.amber,
                                fontFamily = fonts.regular,
                                fontSize = 10.sp,
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onClearHistory,
                                    )
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(history) { keyword ->
                                Box(
                                    modifier = Modifier
                                        .glassPill(colors)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { onApplyHistory(keyword) },
                                        )
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = keyword,
                                        color = colors.ink,
                                        fontFamily = fonts.regular,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                if (activeBrowseCategory != null) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "← 返回分类索引",
                                color = colors.amber,
                                fontFamily = fonts.demibold,
                                fontSize = 11.5.sp,
                                modifier = Modifier
                                    .clickable { onSelectBrowseCategory(null) }
                                    .padding(vertical = 4.dp),
                            )
                            Text(
                                text = activeBrowseCategory.name,
                                color = colors.ink,
                                fontFamily = fonts.bold,
                                fontSize = 13.sp,
                            )
                        }
                    }
                    if (browseLoading) {
                        item {
                            Text(
                                text = "正在载入分类内容…",
                                color = colors.amber,
                                fontFamily = fonts.regular,
                                fontSize = 10.5.sp,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        }
                    }
                    if (browseCategoryPlaylists.isNotEmpty()) {
                        item {
                            TerminalSectionHeader(
                                colors = colors,
                                fonts = fonts,
                                num = "01",
                                zhTitle = "精选歌单",
                                enTitle = "PLAYLISTS / ${browseCategoryPlaylists.size}",
                            )
                        }
                        itemsIndexed(browseCategoryPlaylists, key = { idx, e -> "bcp:$idx:${e.key}" }) { index, entry ->
                            SearchResultRow(
                                colors = colors,
                                fonts = fonts,
                                index = index + 1,
                                title = entry.title,
                                subtitle = entry.artist,
                                onClick = { entry.playlist?.let(onOpenPlaylist) },
                            )
                        }
                    }
                    if (browseCategoryPodcasts.isNotEmpty()) {
                        item {
                            TerminalSectionHeader(
                                colors = colors,
                                fonts = fonts,
                                num = "02",
                                zhTitle = "播客与电台",
                                enTitle = "PODCASTS / ${browseCategoryPodcasts.size}",
                            )
                        }
                        itemsIndexed(browseCategoryPodcasts, key = { idx, e -> "bcpod:$idx:${e.key}" }) { index, entry ->
                            SearchResultRow(
                                colors = colors,
                                fonts = fonts,
                                index = index + 1,
                                title = entry.title,
                                subtitle = entry.artist,
                                onClick = { entry.playlist?.let(onOpenPlaylist) },
                            )
                        }
                    }
                    if (!browseLoading && browseCategoryPlaylists.isEmpty() && browseCategoryPodcasts.isEmpty()) {
                        item {
                            Text(
                                text = "该分类暂无内容，试试直接搜索关键词",
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 11.5.sp,
                                modifier = Modifier.padding(vertical = 16.dp),
                            )
                        }
                    }
                } else {
                    if (browseCharts.isNotEmpty()) {
                        item {
                            TerminalSectionHeader(
                                colors = colors,
                                fonts = fonts,
                                num = "01",
                                zhTitle = "唱片榜单",
                                enTitle = "CHARTS / ${browseCharts.size}",
                            )
                        }
                        item {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 8.dp),
                            ) {
                                items(browseCharts.take(12), key = { "chart:${it.key}" }) { entry ->
                                    Column(
                                        modifier = Modifier
                                            .width(106.dp)
                                            .clickable { entry.playlist?.let(onOpenPlaylist) },
                                    ) {
                                        CollectionCoverThumb(
                                            url = entry.coverUrl,
                                            colors = colors,
                                            modifier = Modifier.size(106.dp),
                                        )
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = entry.title,
                                            color = colors.ink,
                                            fontFamily = fonts.demibold,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (entry.artist.isNotBlank()) {
                                            Text(
                                                text = entry.artist,
                                                color = colors.muted,
                                                fontFamily = fonts.regular,
                                                fontSize = 9.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val dedupedCategories = deduplicateCategoryCovers(browseCategories)
                    if (dedupedCategories.isNotEmpty()) {
                        item {
                            TerminalSectionHeader(
                                colors = colors,
                                fonts = fonts,
                                num = if (browseCharts.isNotEmpty()) "02" else "01",
                                zhTitle = "分类索引",
                                enTitle = "CATEGORIES / ${dedupedCategories.size}",
                            )
                        }
                        val rows = dedupedCategories.chunked(2)
                        itemsIndexed(rows, key = { idx, _ -> "catrow:$idx" }) { _, pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEach { cat ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(64.dp)
                                            .glassCard(colors, cornerRadius = 12.dp, opacity = 0.56f)
                                            .clickable { onSelectBrowseCategory(cat) },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .fillMaxHeight()
                                                .background(Color(cat.accentHex)),
                                        )
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(horizontal = 10.dp),
                                        ) {
                                            Text(
                                                text = cat.name,
                                                color = colors.ink,
                                                fontFamily = fonts.demibold,
                                                fontSize = 12.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = if (cat.isPodcast) "播客 · ${cat.subtitle}" else cat.subtitle,
                                                color = colors.muted,
                                                fontFamily = fonts.regular,
                                                fontSize = 9.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (cat.coverUrl.isNotBlank()) {
                                            CollectionCoverThumb(
                                                url = cat.coverUrl,
                                                colors = colors,
                                                modifier = Modifier
                                                    .padding(end = 6.dp)
                                                    .size(44.dp),
                                            )
                                        }
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    item {
                        TerminalSectionHeader(
                            colors = colors,
                            fonts = fonts,
                            num = when {
                                browseCharts.isNotEmpty() && dedupedCategories.isNotEmpty() -> "03"
                                browseCharts.isNotEmpty() || dedupedCategories.isNotEmpty() -> "02"
                                else -> "01"
                            },
                            zhTitle = if (multiType) "当前曲库" else "${platform.displayName} 全部档案",
                            enTitle = "CATALOG / ${fallbackTracks.size}",
                        )
                    }
                    itemsIndexed(fallbackTracks.take(40)) { index, track ->
                        SearchResultRow(
                            colors = colors,
                            fonts = fonts,
                            index = index + 1,
                            title = track.title,
                            subtitle = "${track.artist} · ${track.album.ifBlank { platform.displayName }}",
                            onClick = { onPlayTrack(track) },
                        )
                    }
                }
            } else if (current == null || current.itemCount == 0) {
                item {
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = if (isSearching) "正在检索…" else "未找到与「$query」相关的${searchType.label}",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.sp,
                    )
                }
            } else {
                when (current.type) {
                    SearchType.SONG -> itemsIndexed(current.tracks) { index, track ->
                        SearchResultRow(
                            colors = colors,
                            fonts = fonts,
                            index = index + 1,
                            title = track.title,
                            subtitle = "${track.artist} · ${track.album.ifBlank { platform.displayName }}",
                            onClick = { onPlayTrack(track) },
                            actions = {
                                    val cached = cachedKeys.contains(track.cacheKey)
                                    val liked = likedKeys.contains(track.cacheKey)
                                    if (platform != MusicPlatform.LOCAL) {
                                        SearchRowIconAction(
                                            label = if (cached) "已缓存" else "缓存到本地",
                                            active = cached,
                                            colors = colors,
                                            onClick = { onCacheTrack(track) },
                                        ) { tint ->
                                            SearchCacheIcon(color = tint, cached = cached, size = 15.dp)
                                        }
                                    }
                                    // 心形对所有平台开放：塞壬 / 本地没有账号体系，红心只落本地清单，
                                    // 与详情页 / 歌词页的心形一致；下面的「加入歌单」仍只对有账号的平台开放。
                                    SearchRowIconAction(
                                        label = if (liked) "取消喜欢" else "喜欢",
                                        active = liked,
                                        colors = colors,
                                        onClick = { onToggleLike(track) },
                                    ) { tint ->
                                        // 与发现页 / 歌词页 / 详情页同一套心形路径。
                                        DiscoverHeartIcon(
                                            color = tint,
                                            filled = liked,
                                            size = 15.dp,
                                            strokeWidth = 1.4.dp,
                                        )
                                    }
                                    if (supportsLibraryActions) {
                                        SearchRowIconAction(
                                            label = "加入歌单",
                                            active = false,
                                            colors = colors,
                                            onClick = { onAddToPlaylist(track) },
                                        ) { tint ->
                                            SearchPlaylistAddIcon(color = tint, size = 15.dp)
                                        }
                                    }
                                    if (supportsComments) {
                                        SearchRowIconAction(
                                            label = "查看评论",
                                            active = false,
                                            colors = colors,
                                            onClick = { onOpenComments(track) },
                                        ) { tint ->
                                            SearchCommentIcon(color = tint, size = 15.dp)
                                        }
                                    }
                                },
                        )
                    }

                    SearchType.ALBUM -> itemsIndexed(current.albums) { index, album ->
                        SearchResultRow(
                            colors = colors,
                            fonts = fonts,
                            index = index + 1,
                            title = album.title,
                            subtitle = "${album.artist} · ${album.trackCount} 首",
                            onClick = { onOpenAlbum(album) },
                        )
                    }

                    SearchType.PLAYLIST -> itemsIndexed(current.playlists) { index, playlist ->
                        val entryKey = "search:${platform.id}:${playlist.id}"
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.weight(1f)) {
                                SearchResultRow(
                                    colors = colors,
                                    fonts = fonts,
                                    index = index + 1,
                                    title = playlist.title,
                                    subtitle = "${playlist.creator.ifBlank { platform.displayName }} · ${playlist.trackCount} 首",
                                    onClick = { onOpenPlaylist(playlist) },
                                )
                            }
                            DiscoverFavoriteButton(
                                favorited = playlist.id in favorite.favoritedIds,
                                failEvents = favorite.failEvents,
                                entryKey = entryKey,
                                colors = colors,
                                m = DiscoverMetrics(1f),
                                onToggle = {
                                    favorite.onToggle(
                                        DiscoverEntry(
                                            index = index,
                                            key = entryKey,
                                            title = playlist.title,
                                            artist = playlist.creator,
                                            kind = DiscoverEntryKind.PLAYLIST,
                                            coverUrl = playlist.coverUrl,
                                            playlist = playlist,
                                        ),
                                    )
                                },
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }

                    SearchType.ARTIST -> itemsIndexed(current.artists) { index, artist ->
                        SearchResultRow(
                            colors = colors,
                            fonts = fonts,
                            index = index + 1,
                            title = artist.name,
                            subtitle = "${artist.songCount} 首歌曲 · ${artist.albumCount} 张专辑",
                            onClick = { onOpenArtist(artist) },
                        )
                    }
                }
                if (current.hasMore) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onLoadMore,
                                )
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (isSearching) "正在载入…" else "加载更多 / LOAD MORE",
                                color = colors.amber,
                                fontFamily = fonts.regular,
                                fontSize = 11.5.sp,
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
private fun SearchResultRow(
    colors: RhineColors,
    fonts: RhineFonts,
    index: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    actions: (@Composable () -> Unit)? = null,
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
                text = "%02d".format(index),
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 11.sp,
                modifier = Modifier.width(34.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (actions != null) {
                Row(verticalAlignment = Alignment.CenterVertically) { actions() }
            } else {
                Text(
                    text = "▶",
                    color = colors.amber,
                    fontFamily = fonts.regular,
                    fontSize = 11.sp,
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

/** 设置一级分类入口：编号 + 名称 + 摘要 + 箭头。 */
@Composable
private fun SettingsCategoryRow(
    colors: RhineColors,
    fonts: RhineFonts,
    index: String,
    title: String,
    en: String,
    summary: String,
    onClick: () -> Unit,
) {
    if (colors.isGlass) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassCard(colors, cornerRadius = 14.dp, opacity = 0.50f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick,
                    )
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp, 22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.amber.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = index, color = colors.amber, fontFamily = fonts.bold, fontSize = 10.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, color = colors.ink, fontFamily = fonts.demibold, fontSize = 14.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summary,
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(text = en, color = colors.muted, fontFamily = fonts.regular, fontSize = 8.5.sp)
                Spacer(Modifier.width(8.dp))
                Text(text = "→", color = colors.amber.copy(alpha = 0.85f), fontFamily = fonts.regular, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                )
                .padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp, 22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = index, color = colors.ink, fontFamily = fonts.bold, fontSize = 10.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = colors.ink, fontFamily = fonts.demibold, fontSize = 14.sp)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(text = en, color = colors.muted, fontFamily = fonts.regular, fontSize = 8.5.sp)
            Spacer(Modifier.width(8.dp))
            Text(text = "→", color = colors.muted, fontFamily = fonts.regular, fontSize = 13.sp)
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
    audioCacheSummaryText: String,
    songCacheSummaryText: String = "",
    updateStatusText: String,
    projectUpdateStatusText: String = "",
    projectUpdateState: AppUpdateUiState = AppUpdateUiState(),
    searchHistoryCount: Int,
    playHistoryCount: Int,
    playlistCount: Int,
    eapiOk: Boolean,
    loadedTrackCount: Int,
    versionLabel: String,
    statusBanner: String,
    /** 设置里打开的三级浮层（缓存目录 / 管理歌单 / 切换平台 / 登录 / 重播启动动画）是否还在最上面。 */
    thirdLevelOpen: Boolean = false,
    wideModal: WideModalInfo? = null,
    callbacks: SettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var settingsSection by remember { mutableStateOf<String?>(null) }
    // 二级菜单里按系统返回先回分类列表；本页 BackHandler 比宿主的后注册，会先拿到事件。
    // 三级浮层在根层渲染、由宿主处理返回：它开着时本页必须让路，否则返回键只会
    // 悄悄关掉被浮层盖住的二级页，浮层自己退不出去。
    BackHandler(enabled = settingsSection != null && !thirdLevelOpen) { settingsSection = null }
    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    WideModalBox(wideModal, colors, fonts) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (wideModal != null && colors.isGlass) Modifier else Modifier.glassBackdrop(colors)),
    ) {
        if (wideModal == null) TerminalPageHeader(
            colors = colors,
            fonts = fonts,
            pageTitle = "设置",
            badgeIndex = "04",
            badgeSubtitle = "SETTINGS / 终端配置",
        )

        // 容器占满视口、滚动放进每一页：高度恒定，过渡期才不会整块跳动；
        // 每页各自持有滚动状态，切换时自然从头开始，不用再手动归零。
        AnimatedContent(
            targetState = settingsSection,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            transitionSpec = {
                val dir = if (targetState != null) 1 else -1
                val ms = if (settings.motionMode == MotionMode.REDUCED) 0 else 400
                (slideInHorizontally(tween(ms)) { it / 3 * dir } + fadeIn(tween(ms))) togetherWith
                    (slideOutHorizontally(tween(ms)) { -it / 3 * dir } + fadeOut(tween(ms)))
            },
            contentAlignment = Alignment.TopStart,
            label = "settingsSection",
        ) { section ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(14.dp))

                // 横幅在所有设置分区通用：存储清理、缓存上限等操作都靠它给出反馈。
                if (statusBanner.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    val bannerShape = RoundedCornerShape(if (colors.isGlass) 14.dp else 10.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(bannerShape)
                            .background(colors.amber.copy(alpha = if (colors.isGlass) 0.16f else 0.11f))
                            .border(0.8.dp, colors.amber.copy(alpha = 0.45f), bannerShape)
                            .padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(colors.amber),
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = statusBanner,
                            color = colors.amber,
                            fontFamily = fonts.demibold,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }

                if (section == null) {
                    SettingsCategoryRow(colors, fonts, "01", "音乐平台", "ACCESS",
                        settings.platform.displayName + if (isPlatformLoggedIn) " · 已登录" else " · 未登录") { settingsSection = "access" }
                    SettingsCategoryRow(colors, fonts, "02", "音频", "AUDIO",
                        settings.soundQuality.label + " · " +
                            if (settings.audioEngineMode == AudioEngineMode.RHINE_DSP) "Rhine DSP" else settings.audioOutputPolicy.label,
                    ) { settingsSection = "audio" }
                    SettingsCategoryRow(colors, fonts, "03", "播放", "PLAYBACK",
                        settings.singlePlayMode.label + " · 歌单" + settings.playlistTrackOrder.label) { settingsSection = "playback" }
                    SettingsCategoryRow(colors, fonts, "04", "资料库显示", "ARCHIVE",
                        "栏目与搜索栏内容") { settingsSection = "archive" }
                    SettingsCategoryRow(colors, fonts, "05", "终端偏好", "TERMINAL",
                        settings.themeMode.label + " · 界面 " + settings.uiScalePercent + "% · " + if (settings.autoRotate) "自动旋转" else "锁定竖屏") { settingsSection = "terminal" }
                    SettingsCategoryRow(colors, fonts, "06", "渲染设置", "RENDERING",
                        settings.renderScalePercent.toString() + "% · " + settings.aaMode.label) { settingsSection = "render" }
                    SettingsCategoryRow(colors, fonts, "07", "实验性功能", "EXPERIMENTAL",
                        "未稳定的开关") { settingsSection = "experimental" }
                    SettingsCategoryRow(colors, fonts, "08", "存储与缓存", "STORAGE",
                        cacheSummaryText) { settingsSection = "storage" }
                    SettingsCategoryRow(colors, fonts, "09", "性能与诊断", "PERFORMANCE",
                        fps.toString() + " FPS · " + renderWidth + "×" + renderHeight) { settingsSection = "performance" }
                    SettingsCategoryRow(colors, fonts, "10", "配置管理", "CONFIG",
                        "恢复默认与历史清理") { settingsSection = "config" }
                    val updateSummary = when {
                        projectUpdateState.phase == AppUpdatePhase.DOWNLOADING && projectUpdateState.totalBytes > 0L -> {
                            val pct = ((projectUpdateState.downloadedBytes * 100L) / projectUpdateState.totalBytes)
                                .coerceIn(0L, 100L)
                            "下载中 $pct%"
                        }
                        projectUpdateState.phase == AppUpdatePhase.DOWNLOADING -> "下载中…"
                        projectUpdateState.phase == AppUpdatePhase.VERIFYING -> "正在校验安装包…"
                        projectUpdateState.phase == AppUpdatePhase.READY_TO_INSTALL -> "安装包已就绪 · 点击安装"
                        projectUpdateState.hasNewerVersion && projectUpdateState.latestRelease != null ->
                            "发现新版本 ${projectUpdateState.latestRelease.tagName}"
                        else -> versionLabel
                    }
                    SettingsCategoryRow(colors, fonts, "11", "软件更新", "UPDATE",
                        updateSummary) { settingsSection = "update" }
                    SettingsCategoryRow(colors, fonts, "12", "项目与开源参考", "PROJECT",
                        "上游仓库与许可证") { settingsSection = "project" }
                }

                if (section == "access") {
                    // 01 ACCESS / 音乐平台
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassCard(colors, cornerRadius = 16.dp, opacity = 0.56f),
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
                                    MusicPlatform.LOCAL -> "MediaStore + 导入 · $loadedTrackCount 首"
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

                    if (settings.platform.supportsLogin && isPlatformLoggedIn) {
                        Spacer(Modifier.height(8.dp))
                        val writable = settings.platform == MusicPlatform.NETEASE ||
                            settings.platform == MusicPlatform.KUGOU
                        SettingActionRow(
                            colors = colors,
                            fonts = fonts,
                            title = "我的歌单",
                            subtitle = if (writable) "共 $playlistCount 个歌单 · 新建、重命名、删除" else "共 $playlistCount 个歌单 · 仅查看",
                            actionLabel = if (writable) "管理歌单" else "查看歌单",
                            onClick = callbacks.onOpenPlaylistManager,
                        )
                    }

                    if (settings.platform == MusicPlatform.LOCAL) {
                        Spacer(Modifier.height(8.dp))
                        SettingActionRow(
                            colors = colors,
                            fonts = fonts,
                            title = "导入本地音频",
                            subtitle = "从系统文件选择器选择音频文件，复制到应用私有目录并加入本地音乐",
                            actionLabel = "导入",
                            onClick = callbacks.onImportLocalAudio,
                        )
                    }

                    // 02 音频 / AUDIO
                }

                if (section == "audio") {
                    TerminalSectionHeader(colors, fonts, "02", "音频", "AUDIO")
                    if (settings.platform != MusicPlatform.LOCAL) {
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "音质",
                            valueLabel = settings.soundQuality.label,
                            options = SoundQuality.entries.map { it.label },
                            selectedIndex = settings.soundQuality.ordinal,
                            onSelect = { callbacks.onSelectQuality(SoundQuality.entries[it]) },
                        )
                    }
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "输出格式",
                        subtitle = "直通按 DAC 原生采样率建轨，并关闭淡变",
                        valueLabel = settings.audioOutputPolicy.label,
                        options = AudioOutputPolicy.entries.map { it.label },
                        selectedIndex = settings.audioOutputPolicy.ordinal,
                        onSelect = { callbacks.onSelectAudioOutputPolicy(AudioOutputPolicy.entries[it]) },
                    )
                    if (settings.audioOutputPolicy == AudioOutputPolicy.USB_DAC) {
                        val output by RhineMediaService.outputState.collectAsState()
                        SettingChoiceRow(
                            colors = colors,
                            fonts = fonts,
                            title = "USB DAC",
                            valueLabel = output.deviceLabel.ifBlank { UsbDacOutput.describe(UsbDacOutput.find(context)) },
                        )
                        SettingChoiceRow(
                            colors = colors,
                            fonts = fonts,
                            title = "当前输出",
                            valueLabel = output.trackLabel.ifBlank {
                                if (output.direct) "等待起播" else "未直通（回落系统链路）"
                            },
                        )
                        SettingChoiceRow(
                            colors = colors,
                            fonts = fonts,
                            title = "直通说明",
                            valueLabel = "非 UAC 直连，不保证 bit-perfect",
                        )
                    }
                    if (settings.platform != MusicPlatform.LOCAL && settings.platform != MusicPlatform.SIREN) {
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "替代音源",
                            subtitle = "主源无版权或不可播时自动跨源解析可播音轨",
                            valueLabel = if (settings.alternateSource) "开启（跨源回退）" else "关闭（使用平台默认）",
                            options = listOf("开启（跨源回退）", "关闭（使用平台默认）"),
                            selectedIndex = if (settings.alternateSource) 0 else 1,
                            onSelect = { callbacks.onSelectAlternateSource(it == 0) },
                        )
                    }
                    SettingChoiceRow(
                        colors = colors,
                        fonts = fonts,
                        title = "媒体服务内核",
                        valueLabel = if (settings.audioEngineMode == AudioEngineMode.RHINE_DSP) {
                            "MediaSession + RhineDSP"
                        } else {
                            "MediaSession + FadePCM"
                        },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "音频引擎",
                        subtitle = "切换至自研声学引擎可开启均衡器、BS2B 串馈、声场与动态处理（直通模式自动旁路）",
                        valueLabel = settings.audioEngineMode.label,
                        options = AudioEngineMode.entries.map { it.label },
                        selectedIndex = settings.audioEngineMode.ordinal,
                        onSelect = { callbacks.onSelectAudioEngineMode(AudioEngineMode.entries[it]) },
                    )
                    SettingStepperRow(
                        colors = colors,
                        fonts = fonts,
                        title = "淡入淡出时长",
                        subtitle = "手动暂停、恢复及起播的渐变过渡（默认 240 ms，直通模式关闭）",
                        valueLabel = "${settings.dspConfig.fadeDurationMs} ms",
                        onDecrement = {
                            callbacks.onUpdateDspConfig {
                                it.copy(fadeDurationMs = (it.fadeDurationMs - 40).coerceIn(0, 1000))
                            }
                        },
                        onIncrement = {
                            callbacks.onUpdateDspConfig {
                                it.copy(fadeDurationMs = (it.fadeDurationMs + 40).coerceIn(0, 1000))
                            }
                        },
                    )
                    if (settings.audioEngineMode == AudioEngineMode.RHINE_DSP) {
                        val dsp = settings.dspConfig
                        val dspStats by RhineMediaService.dspStats.collectAsState()
                        var showAutoEqDialog by remember { mutableStateOf(false) }
                        var autoEqInput by remember { mutableStateOf("") }
                        var autoEqError by remember { mutableStateOf("") }

                        Spacer(Modifier.height(6.dp))
                        TerminalSectionHeader(colors, fonts, "DSP", "声学调音", "ACOUSTIC TUNING")
                        SettingChoiceRow(
                            colors = colors,
                            fonts = fonts,
                            title = "引擎状态",
                            subtitle = if (dspStats.formatSummary.isNotBlank()) {
                                "${dsp.summary()} · ${dspStats.formatSummary}"
                            } else {
                                dsp.summary()
                            },
                            valueLabel = when {
                                settings.audioOutputPolicy == AudioOutputPolicy.USB_DAC &&
                                    RhineMediaService.outputState.collectAsState().value.direct -> "直通自动旁路"
                                dsp.bypass -> "已旁路"
                                dspStats.formatUnsupported -> "格式暂不支持"
                                dspStats.active && dspStats.framesProcessed > 0L -> "运行中 · ${dspStats.peakDbfsLabel}"
                                dspStats.active -> "已就绪 · 等待音频帧"
                                dsp.hasEffects() -> "等待播放（配置已就绪）"
                                else -> "待机（未启用效果）"
                            },
                        )
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "调音视图",
                            valueLabel = dsp.tuningMode.label,
                            options = DspTuningMode.entries.map { it.label },
                            selectedIndex = dsp.tuningMode.ordinal,
                            onSelect = { idx ->
                                callbacks.onUpdateDspConfig { it.copy(tuningMode = DspTuningMode.entries[idx]) }
                            },
                        )
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "效果旁路",
                            subtitle = "临时直通对比调音前后听感，不清空参数",
                            valueLabel = if (dsp.bypass) "已旁路（原声）" else "处理开启",
                            options = listOf("处理开启", "已旁路（原声）"),
                            selectedIndex = if (dsp.bypass) 1 else 0,
                            onSelect = { idx ->
                                callbacks.onUpdateDspConfig { it.copy(bypass = idx == 1) }
                            },
                        )
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "均衡器预设",
                            subtitle = if (dsp.isAutoEqActive) {
                                "AutoEq 已启用：${dsp.autoEqName.ifBlank { "自定义参数" }}（${dsp.autoEqBands.size} 段）"
                            } else {
                                "内置 10 段图形均衡或导入 AutoEq 参数"
                            },
                            valueLabel = dsp.eqPreset.label,
                            options = DspEqPreset.entries.map { it.label },
                            selectedIndex = dsp.eqPreset.ordinal,
                            onSelect = { idx ->
                                val preset = DspEqPreset.entries[idx]
                                callbacks.onUpdateDspConfig { cur ->
                                    when (preset) {
                                        DspEqPreset.CUSTOM -> cur.copy(eqPreset = preset)
                                        DspEqPreset.OFF -> cur.copy(eqPreset = preset, autoEqBands = emptyList(), autoEqName = "", autoEqPreampDb = 0f)
                                        else -> cur.copy(
                                            eqPreset = preset,
                                            bandGainsDb = preset.gainsDb.toList(),
                                            autoEqBands = emptyList(),
                                            autoEqName = "",
                                            autoEqPreampDb = 0f,
                                        )
                                    }
                                }
                            },
                        )
                        SettingStepperRow(
                            colors = colors,
                            fonts = fonts,
                            title = "前级增益",
                            subtitle = "高于 0 dB 时自动开启防削波限幅",
                            valueLabel = "${if (dsp.preampDb > 0) "+" else ""}${dsp.preampDb} dB",
                            onDecrement = { callbacks.onUpdateDspConfig { it.copy(preampDb = (it.preampDb - 1).coerceIn(-12, 12)) } },
                            onIncrement = { callbacks.onUpdateDspConfig { it.copy(preampDb = (it.preampDb + 1).coerceIn(-12, 12)) } },
                        )
                        SettingStepperRow(
                            colors = colors,
                            fonts = fonts,
                            title = "低频（80 Hz）",
                            valueLabel = "${if (dsp.lowDb > 0) "+" else ""}${dsp.lowDb} dB",
                            onDecrement = { callbacks.onUpdateDspConfig { it.copy(lowDb = (it.lowDb - 1).coerceIn(-12, 12)) } },
                            onIncrement = { callbacks.onUpdateDspConfig { it.copy(lowDb = (it.lowDb + 1).coerceIn(-12, 12)) } },
                        )
                        SettingStepperRow(
                            colors = colors,
                            fonts = fonts,
                            title = "中频（1 kHz）",
                            valueLabel = "${if (dsp.midDb > 0) "+" else ""}${dsp.midDb} dB",
                            onDecrement = { callbacks.onUpdateDspConfig { it.copy(midDb = (it.midDb - 1).coerceIn(-12, 12)) } },
                            onIncrement = { callbacks.onUpdateDspConfig { it.copy(midDb = (it.midDb + 1).coerceIn(-12, 12)) } },
                        )
                        SettingStepperRow(
                            colors = colors,
                            fonts = fonts,
                            title = "高频（12 kHz）",
                            valueLabel = "${if (dsp.highDb > 0) "+" else ""}${dsp.highDb} dB",
                            onDecrement = { callbacks.onUpdateDspConfig { it.copy(highDb = (it.highDb - 1).coerceIn(-12, 12)) } },
                            onIncrement = { callbacks.onUpdateDspConfig { it.copy(highDb = (it.highDb + 1).coerceIn(-12, 12)) } },
                        )
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "耳机串馈（BS2B）",
                            subtitle = "柔和混合左右声道，减轻耳机听音疲劳",
                            valueLabel = dsp.crossfeed.label,
                            options = DspCrossfeedMode.entries.map { it.label },
                            selectedIndex = dsp.crossfeed.ordinal,
                            onSelect = { idx ->
                                callbacks.onUpdateDspConfig { it.copy(crossfeed = DspCrossfeedMode.entries[idx]) }
                            },
                        )
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "立体声空间",
                            valueLabel = dsp.spaceMode.label,
                            options = DspSpaceMode.entries.map { it.label },
                            selectedIndex = dsp.spaceMode.ordinal,
                            onSelect = { idx ->
                                callbacks.onUpdateDspConfig { it.copy(spaceMode = DspSpaceMode.entries[idx]) }
                            },
                        )
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "动态压缩",
                            subtitle = "收窄动态范围，轻声部分更清晰",
                            valueLabel = if (dsp.compressor) "开启" else "关闭",
                            options = listOf("开启", "关闭"),
                            selectedIndex = if (dsp.compressor) 0 else 1,
                            onSelect = { idx -> callbacks.onUpdateDspConfig { it.copy(compressor = idx == 0) } },
                        )
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "防削波保护",
                            subtitle = "瞬间峰值限幅，避免增益过大产生破音",
                            valueLabel = if (dsp.antiClipping) "开启" else "关闭",
                            options = listOf("开启", "关闭"),
                            selectedIndex = if (dsp.antiClipping) 0 else 1,
                            onSelect = { idx -> callbacks.onUpdateDspConfig { it.copy(antiClipping = idx == 0) } },
                        )
                        SettingStepperRow(
                            colors = colors,
                            fonts = fonts,
                            title = "音量增强",
                            subtitle = "100% 为原声电平，最高 200%",
                            valueLabel = "${dsp.boostPercent}%",
                            onDecrement = { callbacks.onUpdateDspConfig { it.copy(boostPercent = (it.boostPercent - 10).coerceIn(100, 200)) } },
                            onIncrement = { callbacks.onUpdateDspConfig { it.copy(boostPercent = (it.boostPercent + 10).coerceIn(100, 200)) } },
                        )
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "432 Hz 调音",
                            subtitle = "按 432/440 比例微调参考音高（非直通模式生效）",
                            valueLabel = if (dsp.tuning432) "432 Hz" else "440 Hz（标准）",
                            options = listOf("440 Hz（标准）", "432 Hz"),
                            selectedIndex = if (dsp.tuning432) 1 else 0,
                            onSelect = { idx -> callbacks.onUpdateDspConfig { it.copy(tuning432 = idx == 1) } },
                        )
                        if (dsp.tuningMode == DspTuningMode.ADVANCED) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "10 段均衡器（-20 ~ +20 dB）",
                                color = colors.muted,
                                fontFamily = fonts.demibold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                            )
                            DspConfig.FREQUENCIES.forEachIndexed { idx, hz ->
                                val curGain = if (dsp.eqPreset == DspEqPreset.CUSTOM) {
                                    dsp.bandGainsDb.getOrElse(idx) { 0 }
                                } else {
                                    dsp.eqPreset.gainsDb[idx]
                                }
                                val freqLabel = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"
                                SettingSliderRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = freqLabel,
                                    subtitle = DspConfig.BAND_DESCRIPTIONS[idx],
                                    valueLabel = "${if (curGain > 0) "+" else ""}$curGain dB",
                                    fraction = ((curGain + 20) / 40f).coerceIn(0f, 1f),
                                    onFraction = { f ->
                                        val nextDb = (f * 40f - 20f).roundToInt().coerceIn(-20, 20)
                                        callbacks.onUpdateDspConfig { cur ->
                                            val list = MutableList(10) { i ->
                                                if (cur.eqPreset == DspEqPreset.CUSTOM) cur.bandGainsDb.getOrElse(i) { 0 } else cur.eqPreset.gainsDb[i]
                                            }
                                            list[idx] = nextDb
                                            cur.copy(
                                                eqPreset = DspEqPreset.CUSTOM,
                                                bandGainsDb = list,
                                                autoEqBands = emptyList(),
                                                autoEqName = "",
                                            )
                                        }
                                    },
                                )
                            }
                            if (dsp.spaceMode == DspSpaceMode.CUSTOM) {
                                SettingSliderRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "声场宽度",
                                    valueLabel = String.format("%.2f×", dsp.width),
                                    fraction = (dsp.width / 2f).coerceIn(0f, 1f),
                                    onFraction = { f -> callbacks.onUpdateDspConfig { it.copy(width = (f * 2f).coerceIn(0f, 2f)) } },
                                )
                                SettingSliderRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "左右声道平衡",
                                    valueLabel = String.format("%+.2f", dsp.balance),
                                    fraction = ((dsp.balance + 1f) / 2f).coerceIn(0f, 1f),
                                    onFraction = { f -> callbacks.onUpdateDspConfig { it.copy(balance = (f * 2f - 1f).coerceIn(-1f, 1f)) } },
                                )
                                SettingSliderRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "房间混响比例",
                                    valueLabel = "${(dsp.roomMix * 100f).roundToInt()}%",
                                    fraction = dsp.roomMix.coerceIn(0f, 1f),
                                    onFraction = { f -> callbacks.onUpdateDspConfig { it.copy(roomMix = f.coerceIn(0f, 1f)) } },
                                )
                                SettingSliderRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "空间延迟",
                                    valueLabel = "${dsp.delayMs.roundToInt()} ms",
                                    fraction = ((dsp.delayMs - 10f) / 1590f).coerceIn(0f, 1f),
                                    onFraction = { f -> callbacks.onUpdateDspConfig { it.copy(delayMs = (10f + f * 1590f).coerceIn(10f, 1600f)) } },
                                )
                                SettingSliderRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "混响反馈",
                                    valueLabel = "${(dsp.feedback * 100f).roundToInt()}%",
                                    fraction = (dsp.feedback / 0.95f).coerceIn(0f, 1f),
                                    onFraction = { f -> callbacks.onUpdateDspConfig { it.copy(feedback = (f * 0.95f).coerceIn(0f, 0.95f)) } },
                                )
                            }
                            if (dsp.compressor) {
                                SettingStepperRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "压缩阈值",
                                    valueLabel = "${dsp.thresholdDb.roundToInt()} dB",
                                    onDecrement = { callbacks.onUpdateDspConfig { it.copy(thresholdDb = (it.thresholdDb - 1f).coerceIn(-48f, 0f)) } },
                                    onIncrement = { callbacks.onUpdateDspConfig { it.copy(thresholdDb = (it.thresholdDb + 1f).coerceIn(-48f, 0f)) } },
                                )
                                SettingStepperRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "压缩比",
                                    valueLabel = String.format("%.1f:1", dsp.ratio),
                                    onDecrement = { callbacks.onUpdateDspConfig { it.copy(ratio = (it.ratio - 0.5f).coerceIn(1f, 20f)) } },
                                    onIncrement = { callbacks.onUpdateDspConfig { it.copy(ratio = (it.ratio + 0.5f).coerceIn(1f, 20f)) } },
                                )
                                SettingStepperRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "补偿增益",
                                    valueLabel = "${dsp.makeupDb.roundToInt()} dB",
                                    onDecrement = { callbacks.onUpdateDspConfig { it.copy(makeupDb = (it.makeupDb - 1f).coerceIn(0f, 24f)) } },
                                    onIncrement = { callbacks.onUpdateDspConfig { it.copy(makeupDb = (it.makeupDb + 1f).coerceIn(0f, 24f)) } },
                                )
                            }
                            SettingDropdownRow(
                                colors = colors,
                                fonts = fonts,
                                title = "峰值限幅器",
                                valueLabel = if (dsp.limiter) "开启" else "关闭",
                                options = listOf("开启", "关闭"),
                                selectedIndex = if (dsp.limiter) 0 else 1,
                                onSelect = { idx -> callbacks.onUpdateDspConfig { it.copy(limiter = idx == 0) } },
                            )
                            if (dsp.effectiveLimiter) {
                                SettingStepperRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "限幅天花板",
                                    valueLabel = String.format("%.1f dB", dsp.ceilingDb),
                                    onDecrement = { callbacks.onUpdateDspConfig { it.copy(ceilingDb = (it.ceilingDb - 0.2f).coerceIn(-12f, 0f)) } },
                                    onIncrement = { callbacks.onUpdateDspConfig { it.copy(ceilingDb = (it.ceilingDb + 0.2f).coerceIn(-12f, 0f)) } },
                                )
                                SettingStepperRow(
                                    colors = colors,
                                    fonts = fonts,
                                    title = "限幅恢复",
                                    valueLabel = "${dsp.recoveryMs.roundToInt()} ms",
                                    onDecrement = { callbacks.onUpdateDspConfig { it.copy(recoveryMs = (it.recoveryMs - 10f).coerceIn(5f, 500f)) } },
                                    onIncrement = { callbacks.onUpdateDspConfig { it.copy(recoveryMs = (it.recoveryMs + 10f).coerceIn(5f, 500f)) } },
                                )
                            }
                            SettingActionRow(
                                colors = colors,
                                fonts = fonts,
                                title = "导入 AutoEq 配置",
                                subtitle = "粘贴 ParametricEQ.txt（Preamp + Filter ON PK/LS/HS）",
                                actionLabel = "粘贴导入",
                                onClick = {
                                    autoEqError = ""
                                    showAutoEqDialog = true
                                },
                            )
                        }
                        SettingActionRow(
                            colors = colors,
                            fonts = fonts,
                            title = "重置声学调音",
                            subtitle = "恢复默认平直参数（不影响音频引擎开关）",
                            actionLabel = "Reset DSP",
                            onClick = callbacks.onResetDspConfig,
                        )
                        SettingActionRow(
                            colors = colors,
                            fonts = fonts,
                            title = "支持原作者与贡献者",
                            subtitle = "音频链路与引擎源自上游 MikeQu223 与 迢辰（Aibeto）（MIT Flick DSP）",
                            actionLabel = "GitHub ↗",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/MikeQu223/Rhine-Music-Database")),
                                    )
                                }
                            },
                        )

                        if (showAutoEqDialog) {
                            AlertDialog(
                                onDismissRequest = { showAutoEqDialog = false },
                                containerColor = colors.paper,
                                titleContentColor = colors.ink,
                                textContentColor = colors.ink,
                                title = {
                                    Text("导入 AutoEq ParametricEQ", fontFamily = fonts.bold, fontSize = 16.sp, color = colors.ink)
                                },
                                text = {
                                    Column {
                                        Text(
                                            "粘贴包含 Preamp 与 Filter 行的文本：",
                                            fontFamily = fonts.regular,
                                            fontSize = 12.sp,
                                            color = colors.muted,
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 120.dp, max = 220.dp)
                                                .border(0.8.dp, colors.line, RoundedCornerShape(8.dp))
                                                .padding(10.dp),
                                        ) {
                                            BasicTextField(
                                                value = autoEqInput,
                                                onValueChange = { autoEqInput = it; autoEqError = "" },
                                                textStyle = TextStyle(color = colors.ink, fontFamily = fonts.regular, fontSize = 11.5.sp),
                                                cursorBrush = SolidColor(colors.amber),
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                        if (autoEqError.isNotBlank()) {
                                            Spacer(Modifier.height(6.dp))
                                            Text(autoEqError, fontFamily = fonts.regular, fontSize = 11.sp, color = colors.amber)
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        val parsed = AutoEqParser.parse(autoEqInput)
                                        if (parsed == null) {
                                            autoEqError = "格式无法识别，请确认包含 Preamp 与有效的 Filter ON PK/LS/HS 行。"
                                        } else {
                                            callbacks.onUpdateDspConfig {
                                                it.copy(
                                                    eqPreset = DspEqPreset.CUSTOM,
                                                    autoEqBands = parsed.bands,
                                                    autoEqPreampDb = parsed.preampDb,
                                                    autoEqName = "AutoEq (${parsed.bands.size} 段)",
                                                )
                                            }
                                            showAutoEqDialog = false
                                        }
                                    }) {
                                        Text("应用", color = colors.amber, fontFamily = fonts.bold)
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showAutoEqDialog = false }) {
                                        Text("取消", color = colors.muted, fontFamily = fonts.regular)
                                    }
                                },
                            )
                        }
                    }

                    // 03 播放 / PLAYBACK
                }

                if (section == "playback") {
                    TerminalSectionHeader(colors, fonts, "03", "播放", "PLAYBACK")
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "加载失败处理",
                        subtitle = "加载失败先自动重试约 20 秒，仍失败时按此处理",
                        valueLabel = settings.playbackFailurePolicy.label,
                        options = PlaybackFailurePolicy.entries.map { it.label },
                        selectedIndex = PlaybackFailurePolicy.entries.indexOf(settings.playbackFailurePolicy),
                        onSelect = { callbacks.onSelectPlaybackFailurePolicy(PlaybackFailurePolicy.entries[it]) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "点击播放单曲",
                        valueLabel = settings.singlePlayMode.label,
                        options = SinglePlayMode.entries.map { it.label },
                        selectedIndex = settings.singlePlayMode.ordinal,
                        onSelect = { callbacks.onSelectSinglePlayMode(SinglePlayMode.entries[it]) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "歌单曲目顺序",
                        subtitle = "打开歌单时按接口原序或倒序排列",
                        valueLabel = settings.playlistTrackOrder.label,
                        options = PlaylistTrackOrder.entries.map { it.label },
                        selectedIndex = settings.playlistTrackOrder.ordinal,
                        onSelect = { callbacks.onSelectPlaylistTrackOrder(PlaylistTrackOrder.entries[it]) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "进入详情自动播放",
                        valueLabel = if (settings.detailAutoplay) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.detailAutoplay) 0 else 1,
                        onSelect = { callbacks.onSelectDetailAutoplay(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "切歌不打开详情",
                        subtitle = "开启后上一首/下一首与单击曲目只播放不进入详情页",
                        valueLabel = if (settings.keepListOnSwitch) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.keepListOnSwitch) 0 else 1,
                        onSelect = { callbacks.onSelectKeepListOnSwitch(it == 0) },
                    )
                    if (RhineMediaService.directOutputActive) {
                        SettingChoiceRow(
                            colors = colors,
                            fonts = fonts,
                            title = "音量",
                            valueLabel = "100%（直通锁定，用手机硬件音量）",
                        )
                    } else {
                        SettingStepperRow(
                            colors = colors,
                            fonts = fonts,
                            title = "音量",
                            valueLabel = "${(settings.volume.coerceIn(0f, 1f) * 100).toInt()}%",
                            onDecrement = { callbacks.onStepVolume(-10) },
                            onIncrement = { callbacks.onStepVolume(10) },
                        )
                    }
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "歌词翻译",
                        subtitle = "音源返回翻译歌词时在原句下方显示",
                        valueLabel = if (settings.lyricsTranslation) "显示" else "隐藏",
                        options = listOf("显示", "隐藏"),
                        selectedIndex = if (settings.lyricsTranslation) 0 else 1,
                        onSelect = { callbacks.onSelectLyricsTranslation(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "逐字高亮",
                        subtitle = "优先按逐字时间轴（YRC / KRC / QRC）逐字推进，普通 LRC 按句内节奏平滑高亮",
                        valueLabel = if (settings.lyricsWordHighlight) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.lyricsWordHighlight) 0 else 1,
                        onSelect = { callbacks.onSelectLyricsWordHighlight(it == 0) },
                    )

                    // 04 资料库显示 / ARCHIVE DISPLAY
                }

                if (section == "archive") {
                    val curPlatform = settings.platform
                    val lane2Label = when (curPlatform) {
                        MusicPlatform.SIREN -> "全部曲目"
                        MusicPlatform.LOCAL -> "本地音乐"
                        else -> curPlatform.dailyLabel
                    }
                    val lane2Options = when (curPlatform) {
                        MusicPlatform.SIREN, MusicPlatform.LOCAL -> listOf("显示 · $lane2Label", "隐藏此栏")
                        else -> listOf("显示 · ${curPlatform.dailyLabel}", "显示 · 我的歌单", "隐藏此栏")
                    }
                    val lane2SelectedIndex = when (curPlatform) {
                        MusicPlatform.SIREN, MusicPlatform.LOCAL -> if (settings.lane2Mode == ArchiveLane2Mode.OFF) 1 else 0
                        else -> settings.lane2Mode.ordinal
                    }
                    val lane2Subtitle = when (curPlatform) {
                        MusicPlatform.SIREN -> "当前平台展示全部官网曲目"
                        MusicPlatform.LOCAL -> "当前平台展示本地扫描曲目"
                        else -> "${curPlatform.dailyLabel} / 我的歌单 / 隐藏"
                    }
                    val lane3PrimaryLabel = when (curPlatform) {
                        MusicPlatform.QQ -> "飙升榜"
                        MusicPlatform.KUGOU -> "酷狗飙升"
                        MusicPlatform.BODIAN -> "猜你想听"
                        else -> "雷达歌单"
                    }
                    val lane3Supported = curPlatform != MusicPlatform.SIREN && curPlatform != MusicPlatform.LOCAL
                    val lane3Options = if (lane3Supported) {
                        listOf("显示 · $lane3PrimaryLabel", "显示 · 收藏歌单", "隐藏此栏")
                    } else {
                        listOf("自动隐藏")
                    }
                    val lane3SelectedIndex = if (lane3Supported) settings.lane3Mode.ordinal else 0
                    val lane3ValueLabel = if (lane3Supported) {
                        lane3Options.getOrElse(lane3SelectedIndex) { lane3Options.first() }
                    } else {
                        "自动隐藏"
                    }
                    val lane3Subtitle = when (curPlatform) {
                        MusicPlatform.QQ -> "飙升榜 / 收藏歌单 / 隐藏"
                        MusicPlatform.KUGOU -> "酷狗飙升 / 收藏歌单 / 隐藏"
                        MusicPlatform.BODIAN -> "猜你想听 / 收藏歌单 / 隐藏"
                        MusicPlatform.SIREN, MusicPlatform.LOCAL -> "当前平台不支持此栏（自动隐藏）"
                        else -> "雷达歌单 / 收藏歌单 / 隐藏"
                    }
                    val albumSubtitle = when {
                        curPlatform == MusicPlatform.SIREN -> "塞壬唱片全部专辑"
                        curPlatform.supportsCollectedAlbums -> "收藏专辑"
                        else -> "${curPlatform.displayName} 暂不支持收藏专辑（自动隐藏）"
                    }
                    val searchSlotOptions = if (curPlatform == MusicPlatform.LOCAL) {
                        listOf("显示 · 本地检索", "替换为 · 当前歌单", "隐藏此栏")
                    } else {
                        ArchiveSearchSlotMode.entries.map { it.label }
                    }
                    TerminalSectionHeader(colors, fonts, "04", "资料库显示", "ARCHIVE DISPLAY")
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "第 1 栏 · 喜欢的歌曲",
                        subtitle = if (curPlatform == MusicPlatform.LOCAL) "本地红心收藏歌曲" else "账号「我喜欢」或本地红心",
                        valueLabel = if (settings.showLikedTab) "显示" else "隐藏此栏",
                        options = listOf("显示", "隐藏此栏"),
                        selectedIndex = if (settings.showLikedTab) 0 else 1,
                        onSelect = { callbacks.onSelectShowLiked(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "第 2 栏 · $lane2Label",
                        subtitle = lane2Subtitle,
                        valueLabel = lane2Options.getOrElse(lane2SelectedIndex) { lane2Options.first() },
                        options = lane2Options,
                        selectedIndex = lane2SelectedIndex,
                        onSelect = { idx ->
                            val nextMode = when (curPlatform) {
                                MusicPlatform.SIREN, MusicPlatform.LOCAL -> if (idx == 0) ArchiveLane2Mode.DAILY else ArchiveLane2Mode.OFF
                                else -> ArchiveLane2Mode.entries[idx]
                            }
                            callbacks.onSelectLane2(nextMode)
                        },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "第 3 栏",
                        subtitle = lane3Subtitle,
                        valueLabel = lane3ValueLabel,
                        options = lane3Options,
                        selectedIndex = lane3SelectedIndex,
                        onSelect = { idx ->
                            if (lane3Supported) callbacks.onSelectLane3(ArchiveLane3Mode.entries[idx])
                        },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = if (curPlatform == MusicPlatform.SIREN) "第 4 栏 · 全部专辑" else "第 4 栏 · 收藏专辑",
                        subtitle = albumSubtitle,
                        valueLabel = if (settings.showAlbumsTab) "显示" else "隐藏此栏",
                        options = listOf("显示", "隐藏此栏"),
                        selectedIndex = if (settings.showAlbumsTab) 0 else 1,
                        onSelect = { callbacks.onSelectShowAlbums(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "选择专辑俯瞰",
                        subtitle = "进入收藏歌单/专辑等目录时，直接用 3D 俯瞰选择具体歌单",
                        valueLabel = if (settings.autoCollectionOverview) "自动出现" else "手动切换",
                        options = listOf("自动出现", "手动切换"),
                        selectedIndex = if (settings.autoCollectionOverview) 0 else 1,
                        onSelect = { callbacks.onSelectAutoCollectionOverview(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "搜索栏",
                        subtitle = "「当前歌单」把这一栏换成正在播放的歌单",
                        valueLabel = searchSlotOptions.getOrElse(settings.searchSlotMode.ordinal) { settings.searchSlotMode.label },
                        options = searchSlotOptions,
                        selectedIndex = settings.searchSlotMode.ordinal,
                        onSelect = { callbacks.onSelectSearchSlot(ArchiveSearchSlotMode.entries[it]) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "歌曲滑动边界",
                        subtitle = "资料库浏览歌曲到达顶部或底部时，首尾循环或停住",
                        valueLabel = if (settings.archiveTrackLoop) "首尾循环" else "滑到底停住",
                        options = listOf("首尾循环", "滑到底停住"),
                        selectedIndex = if (settings.archiveTrackLoop) 0 else 1,
                        onSelect = { callbacks.onSelectArchiveTrackLoop(it == 0) },
                    )

                    // 05 终端偏好 / TERMINAL PREFERENCES
                }

                if (section == "terminal") {
                    TerminalSectionHeader(colors, fonts, "05", "终端偏好", "TERMINAL PREFERENCES")
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "界面配色",
                        valueLabel = settings.themeMode.label,
                        options = ThemeMode.entries.map { it.label },
                        selectedIndex = settings.themeMode.ordinal,
                        onSelect = { callbacks.onSelectThemeMode(ThemeMode.entries[it]) },
                    )
                    SettingSliderRow(
                        colors = colors,
                        fonts = fonts,
                        title = "界面大小",
                        subtitle = "整体缩放界面与文字，70% ~ 150% 无级调节",
                        valueLabel = "${settings.uiScalePercent}%",
                        fraction = (settings.uiScalePercent - 70) / 80f,
                        onFraction = { callbacks.onUiScale(it) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "自动旋转",
                        subtitle = "开启时跟随手机系统自动旋转（系统关闭时保持不旋转）；关闭则锁定竖屏",
                        valueLabel = if (settings.autoRotate) "开启（跟随系统）" else "关闭（锁定竖屏）",
                        options = listOf("开启（跟随系统）", "关闭（锁定竖屏）"),
                        selectedIndex = if (settings.autoRotate) 0 else 1,
                        onSelect = { callbacks.onSelectAutoRotate(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "主题",
                        subtitle = "CD 架的模型与着色；透明主题固定使用暗色画面",
                        valueLabel = settings.archiveTheme.label,
                        options = ArchiveTheme.entries.map { it.label },
                        selectedIndex = settings.archiveTheme.ordinal,
                        onSelect = { callbacks.onSelectArchiveTheme(ArchiveTheme.entries[it]) },
                    )
                    SettingStepperRow(
                        colors = colors,
                        fonts = fonts,
                        title = "CD 盒透明度",
                        subtitle = "仅透明主题生效；数值越高盒体越通透，60% 为默认观感",
                        valueLabel = "${settings.glassBoxTransparencyPercent}%",
                        onDecrement = { callbacks.onStepGlassBoxTransparency(-10) },
                        onIncrement = { callbacks.onStepGlassBoxTransparency(10) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "CD 盒侧面显示歌曲标题",
                        subtitle = "在 CD 盒侧面（封条）上竖排显示当前歌曲标题",
                        valueLabel = if (settings.spineTitle) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.spineTitle) 0 else 1,
                        onSelect = { callbacks.onSelectSpineTitle(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "界面音效",
                        subtitle = "选中唱片、页面开合与初始化语音提示",
                        valueLabel = if (settings.uiSounds) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.uiSounds) 0 else 1,
                        onSelect = { callbacks.onSelectUiSounds(it == 0) },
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
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "初始化动画",
                        valueLabel = if (settings.startupAnimation) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.startupAnimation) 0 else 1,
                        onSelect = { callbacks.onSelectStartupAnimation(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "开屏动画版本",
                        subtitle = "完整版还原上游 22 秒五幕演出；也可切换为 3 秒简短扫描版",
                        valueLabel = settings.bootAnimationStyle.label,
                        options = BootAnimationStyle.entries.map { it.label },
                        selectedIndex = settings.bootAnimationStyle.ordinal,
                        onSelect = { callbacks.onSelectBootAnimationStyle(BootAnimationStyle.entries[it]) },
                    )
                    SettingActionRow(
                        colors = colors,
                        fonts = fonts,
                        title = "重放开屏动画",
                        actionLabel = "Reinitialize",
                        onClick = callbacks.onReplayInit,
                    )

                    // 06 渲染设置 / RENDERING SETTINGS
                }

                if (section == "render") {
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
                        title = "自动画质",
                        subtitle = "首次启动检测设备性能并自动选择最佳画面设置，目标 60 FPS",
                        valueLabel = if (settings.autoPerformanceTuned) "已检测" else "待检测",
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "垂直同步",
                        valueLabel = if (settings.vsyncEnabled) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.vsyncEnabled) 0 else 1,
                        onSelect = { callbacks.onSelectVsync(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "CD 盒正面图集",
                        subtitle = "高分辨率丝印更锐利，显存占用约 4 倍；切换后重启生效",
                        valueLabel = if (settings.archiveAtlasHighRes) "高 · 2048²" else "低 · 1024²",
                        options = listOf("低 · 1024²", "高 · 2048²"),
                        selectedIndex = if (settings.archiveAtlasHighRes) 1 else 0,
                        onSelect = { callbacks.onSelectArchiveAtlasHighRes(it == 1) },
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
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "可变分辨率",
                        subtitle = "运动中降低 3D 渲染分辨率，停稳后恢复上限；倍率越低越省电。",
                        valueLabel = if (settings.dynamicResolution) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.dynamicResolution) 0 else 1,
                        onSelect = { callbacks.onSelectDynamicResolution(it == 0) },
                    )
                    if (settings.dynamicResolution) {
                        SettingDropdownRow(
                            colors = colors,
                            fonts = fonts,
                            title = "可变分辨率倍率",
                            subtitle = "运动中按屏幕该比例绘制 3D；数值越低耗电越少",
                            valueLabel = "${settings.dynamicResolutionPercent}%",
                            options = listOf("50%", "60%", "70%", "80%"),
                            selectedIndex = listOf(50, 60, 70, 80)
                                .indexOf(settings.dynamicResolutionPercent).coerceAtLeast(0),
                            onSelect = { callbacks.onSelectDynamicResolutionPercent(listOf(50, 60, 70, 80)[it]) },
                        )
                    }
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "抗锯齿与超分辨率",
                        subtitle = when (settings.aaMode) {
                            AaMode.TAA -> "时间性抗锯齿：亚像素抖动 + 历史累积，按渲染分辨率绘制"
                            AaMode.FSR -> "FSR1：按渲染分辨率绘制，EASU 边缘自适应放大到屏幕分辨率"
                            else -> ""
                        },
                        valueLabel = settings.aaMode.label,
                        options = AaMode.entries.map { it.label },
                        selectedIndex = settings.aaMode.ordinal,
                        onSelect = { callbacks.onSelectAaMode(AaMode.entries[it]) },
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
                    if (settings.aaMode == AaMode.FSR) {
                        SettingStepperRow(
                            colors = colors,
                            fonts = fonts,
                            title = "FSR 锐化",
                            subtitle = "RCAS 对比度自适应锐化；放大倍数越高自动衰减越强",
                            valueLabel = "${settings.fsrSharpnessPercent}%",
                            onDecrement = { callbacks.onStepFsrSharpness(-10) },
                            onIncrement = { callbacks.onStepFsrSharpness(10) },
                        )
                    }
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "CD 细节视野",
                        subtitle = "切换保留左侧 4 张/右侧 10 张精模，或仅显示当前选中 CD",
                        valueLabel = settings.cdDetailScope.label,
                        options = CdDetailScope.entries.map { it.label },
                        selectedIndex = settings.cdDetailScope.ordinal,
                        onSelect = { callbacks.onSelectCdDetailScope(CdDetailScope.entries[it]) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "动态效果",
                        valueLabel = settings.motionMode.label,
                        options = MotionMode.entries.map { it.label },
                        selectedIndex = settings.motionMode.ordinal,
                        onSelect = { callbacks.onSelectMotionMode(MotionMode.entries[it]) },
                    )
                    SettingSliderRow(
                        colors = colors,
                        fonts = fonts,
                        title = "其他动画播放速度",
                        subtitle = "1.0× 为默认速度，0.25× ~ 4.0× 无级调节；作用于 3D 场景动效与界面动效（不含唱片旋转）",
                        valueLabel = AnimationSpeed.formatLabel(settings.animationSpeed),
                        fraction = AnimationSpeed.toFraction(settings.animationSpeed),
                        onFraction = { callbacks.onChangeAnimationSpeed(AnimationSpeed.fromFraction(it)) },
                    )
                    SettingSliderRow(
                        colors = colors,
                        fonts = fonts,
                        title = "CD 与暂停键圆圈旋转速度",
                        subtitle = "0.25× ~ 4.0× 无级调节；作用于 3D 唱片内盘与详情页暂停键圆圈",
                        valueLabel = AnimationSpeed.formatLabel(settings.cdRotationSpeed),
                        fraction = AnimationSpeed.toFraction(settings.cdRotationSpeed),
                        onFraction = { callbacks.onChangeCdRotationSpeed(AnimationSpeed.fromFraction(it)) },
                    )

                    // 07 实验性功能 / EXPERIMENTAL FEATURES
                }

                if (section == "experimental") {
                    TerminalSectionHeader(colors, fonts, "07", "实验性功能", "EXPERIMENTAL FEATURES")
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "唱片旋转",
                        subtitle = "播放时持续旋转内盘封面；关闭可降低渲染占用与发热",
                        valueLabel = if (settings.discRotation) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.discRotation) 0 else 1,
                        onSelect = { callbacks.onSelectDiscRotation(it == 0) },
                    )

                    // 08 存储与缓存 / STORAGE
                }

                if (section == "storage") {
                    TerminalSectionHeader(colors, fonts, "08", "存储与缓存", "STORAGE")
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "音频缓存上限",
                        subtitle = audioCacheSummaryText,
                        valueLabel = if (settings.audioCacheLimitMb <= 0) "关闭" else "${settings.audioCacheLimitMb} MiB",
                        options = listOf("关闭", "256 MiB", "512 MiB", "1024 MiB", "2048 MiB"),
                        selectedIndex = listOf(0, 256, 512, 1024, 2048).indexOf(settings.audioCacheLimitMb).let { if (it >= 0) it else 2 },
                        onSelect = { callbacks.onSelectAudioCacheLimit(listOf(0, 256, 512, 1024, 2048)[it]) },
                    )
                    SettingActionRow(
                        colors = colors,
                        fonts = fonts,
                        title = "清除音频缓存",
                        subtitle = "删除已落盘的在线音频，释放存储空间",
                        actionLabel = "清除音频",
                        onClick = callbacks.onClearAudioCache,
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "手动缓存上限",
                        subtitle = "独立于播放缓存：手动缓存的歌曲不会被播放缓存挤掉",
                        valueLabel = "${settings.songCacheLimitMb} MiB",
                        options = listOf(512, 1024, 2048, 4096).map { "$it MiB" },
                        selectedIndex = listOf(512, 1024, 2048, 4096).indexOf(settings.songCacheLimitMb).let { if (it >= 0) it else 1 },
                        onSelect = { callbacks.onSelectSongCacheLimit(listOf(512, 1024, 2048, 4096)[it]) },
                    )
                    SettingActionRow(
                        colors = colors,
                        fonts = fonts,
                        title = "已缓存歌曲",
                        subtitle = songCacheSummaryText,
                        actionLabel = "查看",
                        onClick = callbacks.onOpenCachedSongs,
                    )
                    SettingActionRow(
                        colors = colors,
                        fonts = fonts,
                        title = "清除手动缓存",
                        subtitle = "删除全部手动缓存的歌曲与下载记录",
                        actionLabel = "清除缓存",
                        onClick = callbacks.onClearSongCache,
                    )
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
                        title = "搜索历史",
                        subtitle = "已保存 $searchHistoryCount 条检索关键词",
                        actionLabel = "清除",
                        onClick = callbacks.onClearSearchHistory,
                    )
                    SettingActionRow(
                        colors = colors,
                        fonts = fonts,
                        title = "播放历史",
                        subtitle = "已保存 $playHistoryCount 条播放记录",
                        actionLabel = "清除",
                        onClick = callbacks.onClearPlayHistory,
                    )

                    // 09 性能与诊断 / PERFORMANCE
                }

                if (section == "performance") {
                    TerminalSectionHeader(colors, fonts, "09", "性能与诊断", "PERFORMANCE")
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "性能诊断面板",
                        subtitle = "开启后在右上角悬浮显示 FPS、分辨率与精模 CD 统计",
                        valueLabel = if (settings.showPerformanceHud) "显示" else "隐藏",
                        options = listOf("显示", "隐藏"),
                        selectedIndex = if (settings.showPerformanceHud) 0 else 1,
                        onSelect = { callbacks.onSelectPerformanceHud(it == 0) },
                    )
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "渲染剖析",
                        subtitle = "每段绘制后 glFinish 计时，输出 CPU/GPU 拆分到 logcat（会明显拖慢帧率，仅测量用）",
                        valueLabel = if (settings.renderProfiling) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.renderProfiling) 0 else 1,
                        onSelect = { callbacks.onSelectRenderProfiling(it == 0) },
                    )
                    val dspDiag by RhineMediaService.dspStats.collectAsState()
                    SettingChoiceRow(
                        colors = colors,
                        fonts = fonts,
                        title = "声学引擎（DSP）",
                        subtitle = if (dspDiag.enabled && dspDiag.active) {
                            "${dspDiag.sampleRateHz} Hz · ${dspDiag.channels}ch · ${dspDiag.activeBands} 段 · 削波 ${dspDiag.clippingCount} · 耗时 ${"%.0f".format(dspDiag.lastTimeUs)} µs"
                        } else if (dspDiag.formatUnsupported) {
                            "当前格式暂不支持：${dspDiag.formatSummary}"
                        } else if (settings.audioEngineMode == AudioEngineMode.RHINE_DSP) {
                            if (settings.dspConfig.hasEffects()) "配置已就绪，等待音频处理帧" else "已启用自研声学引擎，未启用效果"
                        } else {
                            "当前使用默认 Media3 音频链路"
                        },
                        valueLabel = when {
                            dspDiag.formatUnsupported -> "格式暂不支持"
                            dspDiag.enabled && dspDiag.active && dspDiag.framesProcessed > 0L -> "活跃 · ${dspDiag.peakDbfsLabel}"
                            dspDiag.enabled && dspDiag.active -> "已就绪"
                            dspDiag.enabled && dspDiag.bypass -> "已旁路"
                            settings.audioEngineMode == AudioEngineMode.RHINE_DSP && settings.dspConfig.hasEffects() -> "等待播放"
                            settings.audioEngineMode == AudioEngineMode.RHINE_DSP -> "待机"
                            else -> "默认链路"
                        },
                    )

                    // 10 配置管理 / CONFIG
                }

                if (section == "config") {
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
                }

                if (section == "update") {
                    TerminalSectionHeader(colors, fonts, "11", "软件更新", "SOFTWARE UPDATE")
                    InAppUpdateCard(
                        colors = colors,
                        fonts = fonts,
                        currentVersion = versionLabel,
                        state = projectUpdateState,
                        fallbackStatus = projectUpdateStatusText,
                        onCheck = callbacks.onCheckProjectUpdateNow,
                        onDownload = { force -> callbacks.onDownloadProjectUpdate(force) },
                        onCancel = callbacks.onCancelProjectUpdateDownload,
                        onInstall = callbacks.onInstallProjectUpdate,
                    )
                    Spacer(Modifier.height(10.dp))
                    SettingDropdownRow(
                        colors = colors,
                        fonts = fonts,
                        title = "启动自动检查更新",
                        subtitle = "当前版本 / $versionLabel (Pure Kotlin · GLES 3.0)",
                        valueLabel = if (settings.checkUpdateOnStartup) "开启" else "关闭",
                        options = listOf("开启", "关闭"),
                        selectedIndex = if (settings.checkUpdateOnStartup) 0 else 1,
                        onSelect = { callbacks.onSelectCheckUpdate(it == 0) },
                    )
                    SettingActionRow(
                        colors = colors,
                        fonts = fonts,
                        title = "立即检查原项目更新",
                        subtitle = updateStatusText,
                        actionLabel = "检查更新",
                        onClick = callbacks.onCheckUpdateNow,
                    )
                    SettingActionRow(
                        colors = colors,
                        fonts = fonts,
                        title = "立即检查本项目更新",
                        subtitle = projectUpdateStatusText,
                        actionLabel = "检查更新",
                        onClick = callbacks.onCheckProjectUpdateNow,
                    )
                    SettingActionRow(
                        colors = colors,
                        fonts = fonts,
                        title = "本项目发布页面与安装包",
                        actionLabel = "前往 GitHub ↗",
                        onClick = { openExternalUrl("https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases") },
                    )
                    SettingActionRow(
                        colors = colors,
                        fonts = fonts,
                        title = "原项目发布页面与更新日志",
                        actionLabel = "前往 GitHub ↗",
                        onClick = { openExternalUrl("https://github.com/Rhine-Music-Database/Rhine-Music-Database/releases") },
                    )

                    // 12 项目与开源参考 / PROJECT
                }

                if (section == "project") {
                    TerminalSectionHeader(colors, fonts, "12", "项目与开源参考", "PROJECT")
                    SettingLinkRow(colors, fonts, "原项目 / Rhine Music Database") {
                        openExternalUrl("https://github.com/Rhine-Music-Database/Rhine-Music-Database")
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
                }
                Spacer(Modifier.height(28.dp))
            }
        }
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
            .rhineStatusBarsPadding()
            .padding(top = 56.dp, end = 12.dp)
            .width(196.dp)
            .then(
                if (colors.isGlass) {
                    Modifier.liquidGlass(RoundedCornerShape(14.dp), base = colors.paper, opacity = 0.72f, borderAlpha = 0.45f, accentBorder = true)
                } else {
                    val hudShape = RoundedCornerShape(10.dp)
                    Modifier
                        .clip(hudShape)
                        .background(colors.paper.copy(alpha = 0.88f), hudShape)
                        .border(0.8.dp, colors.amber.copy(alpha = 0.7f), hudShape)
                },
            )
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
            .then(
                if (colors.isGlass) Modifier.background(Color.Black.copy(alpha = 0.58f))
                else Modifier.background(colors.paper.copy(alpha = 0.92f)),
            )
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
                .glassCard(colors, cornerRadius = 22.dp, opacity = 0.82f)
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
                        MusicPlatform.LOCAL -> "Android MediaStore 扫描 + 导入本地音频与内嵌封面"
                    }
                    val rowShape = RoundedCornerShape(12.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(rowShape)
                            .background(if (selected) colors.amber.copy(alpha = 0.16f) else colors.raised, rowShape)
                            .border(0.7.dp, if (selected) colors.amber else colors.line, rowShape)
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


/** 登录浮层内的结果反馈：成功 / 失败 + 文案。 */
data class LoginFeedback(val message: String, val isError: Boolean)

/** 登录浮层支持的登录方式。 */
private enum class LoginMode(val label: String) {
    QR("扫码"),
    PASSWORD("账号密码"),
    SMS("验证码"),
}

/** 登录浮层的单行输入框：空值时显示占位文案，密码用掩码显示。 */
@Composable
private fun LoginField(
    value: String,
    placeholder: String,
    colors: RhineColors,
    fonts: RhineFonts,
    onValueChange: (String) -> Unit,
    mask: Boolean = false,
) {
    val fieldShape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(fieldShape)
            .background(colors.paper, fieldShape)
            .border(0.7.dp, colors.line, fieldShape)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 11.sp,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (mask) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(
                color = colors.ink,
                fontFamily = fonts.regular,
                fontSize = 11.sp,
            ),
            cursorBrush = SolidColor(colors.amber),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 登录浮层的操作按钮：不可用时置灰且不响应点击。 */
@Composable
private fun LoginActionButton(
    label: String,
    enabled: Boolean,
    colors: RhineColors,
    fonts: RhineFonts,
    onClick: () -> Unit,
) {
    val btnShape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(btnShape)
            .background(if (enabled) colors.amber else colors.line, btnShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            color = if (enabled) colors.paper else colors.muted,
            fontFamily = fonts.bold,
            fontSize = 11.sp,
        )
    }
}

@Composable
fun PlatformLoginOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    platform: MusicPlatform,
    qrBitmap: Bitmap?,
    statusText: String,
    feedback: LoginFeedback?,
    busy: Boolean,
    supportsPassword: Boolean,
    supportsSms: Boolean,
    smsCooldownSeconds: Int,
    onRefreshQr: () -> Unit,
    onImportCookie: (String) -> Unit,
    onPasswordLogin: (String, String) -> Unit,
    onSendSms: (String) -> Unit,
    onSmsLogin: (String, String) -> Unit,
    onClose: () -> Unit,
) {
    var cookieInput by remember { mutableStateOf("") }
    var accountInput by remember { mutableStateOf("") }
    var secretInput by remember { mutableStateOf("") }
    var smsCodeInput by remember { mutableStateOf("") }
    var mode by remember(platform, supportsPassword, supportsSms) { mutableStateOf(LoginMode.QR) }
    val placeholderHint = when (platform) {
        MusicPlatform.QQ -> "uin=123456; qm_keyst=..."
        MusicPlatform.KUGOU -> "userid=123456; token=..."
        MusicPlatform.BODIAN -> "bodian_uid=...; bodian_token=..."
        else -> "MUSIC_U=...;"
    }
    val modes = remember(supportsPassword, supportsSms) {
        buildList {
            add(LoginMode.QR)
            if (supportsPassword) add(LoginMode.PASSWORD)
            if (supportsSms) add(LoginMode.SMS)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (colors.isGlass) Modifier.background(Color.Black.copy(alpha = 0.62f))
                else Modifier.background(colors.paper.copy(alpha = 0.94f)),
            )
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
                .glassCard(colors, cornerRadius = 18.dp, opacity = 0.84f)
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
                        text = "${platform.displayName}${mode.label}登录",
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

            Spacer(Modifier.height(14.dp))

            if (modes.size > 1) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    modes.forEach { item ->
                        val selected = item == mode
                        val modeShape = RoundedCornerShape(10.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(modeShape)
                                .background(if (selected) colors.raised else colors.surface, modeShape)
                                .border(0.7.dp, if (selected) colors.amber else colors.line, modeShape)
                                .clickable { mode = item }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = item.label,
                                color = if (selected) colors.ink else colors.muted,
                                fontFamily = if (selected) fonts.bold else fonts.regular,
                                fontSize = 11.sp,
                            )
                        }
                        if (item != modes.last()) Spacer(Modifier.width(6.dp))
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            when (mode) {
                LoginMode.QR -> {
                    val qrShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .size(188.dp)
                            .clip(qrShape)
                            .background(colors.raised, qrShape)
                            .border(1.dp, colors.line, qrShape)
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
                        val cookieShape = RoundedCornerShape(10.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(cookieShape)
                                .background(colors.paper, cookieShape)
                                .border(0.7.dp, colors.line, cookieShape)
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
                        LoginActionButton("导入", cookieInput.isNotBlank(), colors, fonts) {
                            onImportCookie(cookieInput)
                        }
                    }
                }

                LoginMode.PASSWORD -> {
                    LoginField(accountInput, "手机号 / 账号", colors, fonts, { accountInput = it })
                    Spacer(Modifier.height(8.dp))
                    LoginField(secretInput, "密码", colors, fonts, { secretInput = it }, mask = true)
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        LoginActionButton(
                            if (busy) "登录中…" else "登录",
                            !busy && accountInput.isNotBlank() && secretInput.isNotBlank(),
                            colors,
                            fonts,
                        ) {
                            onPasswordLogin(accountInput.trim(), secretInput)
                        }
                    }
                }

                LoginMode.SMS -> {
                    LoginField(accountInput, "手机号", colors, fonts, { accountInput = it })
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            LoginField(smsCodeInput, "短信验证码", colors, fonts, { smsCodeInput = it })
                        }
                        Spacer(Modifier.width(8.dp))
                        LoginActionButton(
                            when {
                                busy -> "发送中…"
                                smsCooldownSeconds > 0 -> "${smsCooldownSeconds}s 后重发"
                                else -> "获取验证码"
                            },
                            !busy && smsCooldownSeconds <= 0 && accountInput.isNotBlank(),
                            colors,
                            fonts,
                        ) {
                            onSendSms(accountInput.trim())
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        LoginActionButton(
                            if (busy) "登录中…" else "登录",
                            !busy && accountInput.isNotBlank() && smsCodeInput.isNotBlank(),
                            colors,
                            fonts,
                        ) {
                            onSmsLogin(accountInput.trim(), smsCodeInput.trim())
                        }
                    }
                }
            }

            if (feedback != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = feedback.message,
                    color = if (feedback.isError) RhineLikeFailRed else colors.amber,
                    fontFamily = fonts.regular,
                    fontSize = 11.5.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun QueueOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    tracks: List<MusicTrack>,
    /** 队列来源歌单（从歌单打开时非空）：顶部显示歌单名与收藏按钮。 */
    queueSource: PlaylistSource?,
    favorite: DiscoverFavoriteState,
    selectedIdx: Int,
    playbackMode: PlaybackMode,
    onCycleMode: () -> Unit,
    onJumpToTrack: (Int) -> Unit,
    onRemoveTrack: (Int) -> Unit,
    onMoveTrack: (Int, Int) -> Unit = { _, _ -> },
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            // 队列是全屏模态：莱茵用实底纸色，透明主题用深海蓝微光底幕（保持 3D 遮挡 0 FPS）。
            .glassBackdrop(colors)
            .rhineStatusBarsPadding()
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "共 ${tracks.size} 首音轨",
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 20.sp,
                    )
                    if (queueSource != null) {
                        val entryKey = "queue:${queueSource.platform.id}:${queueSource.playlistId}"
                        Spacer(Modifier.width(8.dp))
                        DiscoverFavoriteButton(
                            favorited = queueSource.playlistId in favorite.favoritedIds,
                            failEvents = favorite.failEvents,
                            entryKey = entryKey,
                            colors = colors,
                            m = DiscoverMetrics(1f),
                            onToggle = {
                                favorite.onToggle(
                                    DiscoverEntry(
                                        index = 0,
                                        key = entryKey,
                                        title = queueSource.title,
                                        artist = "",
                                        kind = DiscoverEntryKind.PLAYLIST,
                                        playlist = MusicPlaylistSummary(
                                            id = queueSource.playlistId,
                                            title = queueSource.title,
                                            creator = "",
                                            coverUrl = "",
                                            trackCount = 0,
                                            platform = queueSource.platform,
                                        ),
                                    ),
                                )
                            },
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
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
                    .glassCard(colors, cornerRadius = 12.dp, opacity = 0.56f)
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
                val modeShape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .clip(modeShape)
                        .background(colors.raised, modeShape)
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

        QueueListBody(
            colors = colors,
            fonts = fonts,
            tracks = tracks,
            selectedIdx = selectedIdx,
            onJumpToTrack = onJumpToTrack,
            onMoveTrack = onMoveTrack,
            onRemoveTrack = onRemoveTrack,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        )
    }
}

/**
 * 可复用的播放队列列表：支持真实行号高亮、右侧手柄拖动排序（含边缘自动滚动）以及左滑移除。
 */
@Composable
fun QueueListBody(
    colors: RhineColors,
    fonts: RhineFonts,
    tracks: List<MusicTrack>,
    selectedIdx: Int,
    onJumpToTrack: (Int) -> Unit,
    onMoveTrack: (Int, Int) -> Unit = { _, _ -> },
    onRemoveTrack: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedIdx - 1).coerceAtLeast(0),
    )
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val swipeRemoveThresholdPx = with(density) { 80.dp.toPx() }
    val rowHeightEstimatePx = with(density) { 58.dp.toPx() }
    val autoScrollEdgePx = with(density) { 56.dp.toPx() }

    var draggingIdx by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(draggingIdx, dragOffsetY) {
        if (draggingIdx < 0 || viewportHeightPx <= 0) return@LaunchedEffect
        val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == draggingIdx } ?: return@LaunchedEffect
        val itemCenter = itemInfo.offset + itemInfo.size / 2f + dragOffsetY
        val edgeSpeed = when {
            itemCenter < autoScrollEdgePx -> -10f
            itemCenter > viewportHeightPx - autoScrollEdgePx -> 10f
            else -> 0f
        }
        if (edgeSpeed != 0f) {
            listState.scrollBy(edgeSpeed)
        }
    }

    val currentOnJumpToTrack by rememberUpdatedState(onJumpToTrack)
    val currentOnMoveTrack by rememberUpdatedState(onMoveTrack)
    val currentOnRemoveTrack by rememberUpdatedState(onRemoveTrack)
    val currentTrackCount by rememberUpdatedState(tracks.size)
    val currentLastIndex by rememberUpdatedState(tracks.lastIndex)

    LazyColumn(
        state = listState,
        modifier = modifier.onSizeChanged { viewportHeightPx = it.height },
    ) {
        itemsIndexed(tracks, key = { index, track -> "qrow:$index:${track.cacheKey}" }) { index, track ->
            val current = index == selectedIdx
            val isDragging = index == draggingIdx
            var swipeOffsetX by remember(index, track.cacheKey) { mutableFloatStateOf(0f) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDragging) 2f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragging) dragOffsetY else 0f
                        shadowElevation = if (isDragging) 8f else 0f
                    },
            ) {
                if (!current && swipeOffsetX < -2f) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color(0xFFB33A2B).copy(alpha = ((-swipeOffsetX) / swipeRemoveThresholdPx).coerceIn(0.25f, 0.9f))),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Text(
                            text = if (swipeOffsetX <= -swipeRemoveThresholdPx) "松手移除" else "左滑移除",
                            color = Color.White,
                            fontFamily = fonts.demibold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(end = 16.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { translationX = if (current) 0f else swipeOffsetX }
                        .background(
                            when {
                                isDragging -> colors.raised
                                current -> colors.amber.copy(alpha = 0.14f)
                                else -> Color.Transparent
                            },
                        )
                        .then(
                            if (!current) {
                                Modifier.pointerInput(index, track.cacheKey, currentTrackCount) {
                                    detectHorizontalDragGestures(
                                        onDragEnd = {
                                            if (swipeOffsetX <= -swipeRemoveThresholdPx) {
                                                currentOnRemoveTrack(index)
                                            }
                                            swipeOffsetX = 0f
                                        },
                                        onDragCancel = { swipeOffsetX = 0f },
                                        onHorizontalDrag = { change, dragAmount ->
                                            val next = (swipeOffsetX + dragAmount).coerceAtMost(0f)
                                            if (next < -4f || swipeOffsetX < 0f) {
                                                change.consume()
                                                swipeOffsetX = next.coerceAtLeast(-swipeRemoveThresholdPx * 1.4f)
                                            }
                                        },
                                    )
                                }
                            } else {
                                Modifier
                            },
                        )
                        .clickable { currentOnJumpToTrack(index) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (current) "●" else "%02d".format(index + 1),
                            color = if (current) colors.amber else colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                            modifier = Modifier.width(28.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = colors.ink,
                                fontFamily = if (current) fonts.demibold else fonts.regular,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = track.artist,
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!current) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .semantics { contentDescription = "从队列移除" }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { currentOnRemoveTrack(index) },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "×",
                                    color = colors.muted,
                                    fontFamily = fonts.regular,
                                    fontSize = 18.sp,
                                )
                            }
                        }
                        // 右侧拖动排序手柄（支持实时换位与边缘自动滚动）
                        Text(
                            text = "≡",
                            color = if (isDragging) colors.amber else colors.muted.copy(alpha = 0.7f),
                            fontFamily = fonts.bold,
                            fontSize = 16.sp,
                            modifier = Modifier
                                .pointerInput(currentTrackCount, index) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            draggingIdx = index
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            draggingIdx = -1
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggingIdx = -1
                                            dragOffsetY = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            if (draggingIdx < 0) return@detectVerticalDragGestures
                                            dragOffsetY += dragAmount
                                            val steps = (dragOffsetY / rowHeightEstimatePx).toInt()
                                            if (steps != 0) {
                                                val target = (draggingIdx + steps).coerceIn(0, currentLastIndex)
                                                if (target != draggingIdx) {
                                                    currentOnMoveTrack(draggingIdx, target)
                                                    val movedDist = (target - draggingIdx) * rowHeightEstimatePx
                                                    draggingIdx = target
                                                    dragOffsetY -= movedDist
                                                }
                                            }
                                            // 接近列表边缘时自动滚屏
                                            if (viewportHeightPx > 0) {
                                                val cur = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == draggingIdx }
                                                if (cur != null) {
                                                    val center = cur.offset + cur.size / 2f + dragOffsetY
                                                    if (center < autoScrollEdgePx) {
                                                        scope.launch { listState.scrollBy(-14f) }
                                                    } else if (center > viewportHeightPx - autoScrollEdgePx) {
                                                        scope.launch { listState.scrollBy(14f) }
                                                    }
                                                }
                                            }
                                        },
                                    )
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.6.dp)
                            .background(colors.line.copy(alpha = 0.7f)),
                    )
                }
            }
        }
    }
}

/**
 * 设置 → 11 软件更新：应用内检查、下载进度/速率、取消/重试、校验状态与一键拉起覆盖安装卡片。
 */
@Composable
private fun InAppUpdateCard(
    colors: RhineColors,
    fonts: RhineFonts,
    currentVersion: String,
    state: AppUpdateUiState,
    fallbackStatus: String,
    onCheck: () -> Unit,
    onDownload: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
) {
    val release = state.latestRelease
    val releaseTag = release?.tagName
    val progress = if (state.totalBytes > 0L) {
        (state.downloadedBytes.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val percent = (progress * 100f).toInt().coerceIn(0, 100)
    val speedText = if (state.speedBytesPerSec > 0L) {
        " · ${AppUpdateDownloader.formatBytes(state.speedBytesPerSec)}/s"
    } else {
        ""
    }
    val notesPreview = remember(release?.body) {
        val raw = release?.body.orEmpty()
        raw.substringBefore("## 校验")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .take(4)
            .joinToString("\n")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassCard(colors, cornerRadius = 16.dp, opacity = 0.56f, selected = state.hasNewerVersion)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "IN-APP UPDATE / 应用内更新",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.5.sp,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (releaseTag != null) "$currentVersion → $releaseTag" else currentVersion,
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 16.sp,
                    )
                    if (state.hasNewerVersion) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .then(if (colors.isGlass) Modifier.clip(RoundedCornerShape(6.dp)) else Modifier)
                                .background(colors.amber)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "NEW",
                                color = colors.paper,
                                fontFamily = fonts.bold,
                                fontSize = 9.sp,
                            )
                        }
                    }
                }
            }
            if (release != null) {
                Column(horizontalAlignment = Alignment.End) {
                    if (release.publishedAt.length >= 10) {
                        Text(
                            text = release.publishedAt.take(10),
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 10.sp,
                        )
                    }
                    if (release.apkSizeBytes > 0L) {
                        Text(
                            text = AppUpdateDownloader.formatBytes(release.apkSizeBytes),
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 10.sp,
                        )
                    }
                }
            }
        }

        val displayStatus = state.statusText.ifBlank { fallbackStatus }
        if (displayStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = displayStatus,
                color = when (state.phase) {
                    AppUpdatePhase.FAILED -> RhineLikeFailRed
                    AppUpdatePhase.READY_TO_INSTALL -> colors.amber
                    else -> colors.ink.copy(alpha = 0.86f)
                },
                fontFamily = fonts.regular,
                fontSize = 11.sp,
            )
        }

        if (state.phase == AppUpdatePhase.FAILED && !state.errorMessage.isNullOrBlank() &&
            state.errorMessage != displayStatus
        ) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = state.errorMessage,
                color = RhineLikeFailRed.copy(alpha = 0.88f),
                fontFamily = fonts.regular,
                fontSize = 10.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (notesPreview.isNotBlank() && state.phase != AppUpdatePhase.DOWNLOADING) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = notesPreview,
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (state.phase == AppUpdatePhase.DOWNLOADING || state.phase == AppUpdatePhase.VERIFYING) {
            Spacer(Modifier.height(10.dp))
            val barShape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(barShape)
                    .background(colors.line.copy(alpha = 0.45f)),
            ) {
                val fillFraction = when {
                    state.phase == AppUpdatePhase.VERIFYING -> 1f
                    state.totalBytes > 0L -> progress
                    else -> 0.35f
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fillFraction)
                        .fillMaxHeight()
                        .clip(barShape)
                        .background(colors.amber),
                )
            }
            Spacer(Modifier.height(6.dp))
            val metricText = if (state.phase == AppUpdatePhase.VERIFYING) {
                "正在校验 SHA-256 与安装包签名…"
            } else {
                val downloaded = AppUpdateDownloader.formatBytes(state.downloadedBytes)
                val total = if (state.totalBytes > 0L) AppUpdateDownloader.formatBytes(state.totalBytes) else "未知大小"
                val pctLabel = if (state.totalBytes > 0L) " ($percent%)" else ""
                val nodePrefix = if (state.sourceLabel.isNotBlank()) "${state.sourceLabel} · " else ""
                "$nodePrefix$downloaded / $total$pctLabel$speedText"
            }
            Text(
                text = metricText,
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.sp,
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (state.phase) {
                AppUpdatePhase.CHECKING -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .glassPill(colors),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("正在检查…", color = colors.muted, fontFamily = fonts.demibold, fontSize = 12.sp)
                    }
                }
                AppUpdatePhase.DOWNLOADING -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .glassPill(colors)
                            .clickable(onClick = onCancel),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("取消下载", color = colors.ink, fontFamily = fonts.demibold, fontSize = 12.sp)
                    }
                }
                AppUpdatePhase.VERIFYING -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .glassPill(colors),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("正在校验…", color = colors.amber, fontFamily = fonts.demibold, fontSize = 12.sp)
                    }
                }
                AppUpdatePhase.READY_TO_INSTALL -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .glassPill(colors, primary = true)
                            .clickable(onClick = onInstall),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("立即安装", color = colors.paper, fontFamily = fonts.bold, fontSize = 12.5.sp)
                    }
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .glassPill(colors)
                            .clickable { onDownload(true) }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("重新下载", color = colors.ink, fontFamily = fonts.regular, fontSize = 12.sp)
                    }
                }
                AppUpdatePhase.IDLE, AppUpdatePhase.FAILED -> {
                    val primaryLabel = when {
                        release != null && state.hasNewerVersion -> "应用内下载并安装 ${release.tagName}"
                        release != null -> "应用内重新下载 ${release.tagName}"
                        else -> "检查并获取安装包"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .glassPill(colors, primary = release != null && state.hasNewerVersion, selected = release != null && !state.hasNewerVersion)
                            .clickable {
                                if (release != null) onDownload(state.phase == AppUpdatePhase.FAILED) else onCheck()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = primaryLabel,
                            color = if (release != null && state.hasNewerVersion) colors.paper else colors.ink,
                            fontFamily = fonts.bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

