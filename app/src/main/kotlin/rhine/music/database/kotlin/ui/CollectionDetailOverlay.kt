package rhine.music.database.kotlin.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rhine.music.database.kotlin.protocol.LocalMediaScanner
import rhine.music.database.kotlin.protocol.MusicAlbum
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary
import rhine.music.database.kotlin.protocol.MusicTrack

/** 统一歌单与专辑详情目标模型（对齐上游 c5eebcf）。 */
sealed class CollectionDetailTarget {
    abstract val id: String
    abstract val title: String
    abstract val subtitle: String
    abstract val coverUrl: String
    abstract val platform: MusicPlatform
    abstract val archiveKind: String

    data class Playlist(
        val summary: MusicPlaylistSummary,
        val isWritable: Boolean,
    ) : CollectionDetailTarget() {
        override val id: String get() = summary.id
        override val title: String get() = summary.title.ifBlank { "未命名歌单" }
        override val subtitle: String
            get() = summary.creator.ifBlank { summary.platform.displayName }
        override val coverUrl: String get() = summary.coverUrl
        override val platform: MusicPlatform get() = summary.platform
        override val archiveKind: String get() = "pl"
    }

    data class Album(
        val album: MusicAlbum,
    ) : CollectionDetailTarget() {
        override val id: String get() = album.id
        override val title: String get() = album.title.ifBlank { "未知专辑" }
        override val subtitle: String
            get() = album.artist.ifBlank { album.platform.displayName }
        override val coverUrl: String get() = album.coverUrl
        override val platform: MusicPlatform get() = album.platform
        override val archiveKind: String get() = "album"
    }
}

private val collectionCoverHttp by lazy { okhttp3.OkHttpClient() }
private val collectionCoverCache = LruCache<String, Bitmap>(48)

@Composable
fun CollectionCoverThumb(
    url: String,
    colors: RhineColors,
    modifier: Modifier = Modifier,
) {
    var bmp by remember(url) { mutableStateOf(if (url.isBlank()) null else collectionCoverCache.get(url)) }
    LaunchedEffect(url) {
        if (url.isBlank() || bmp != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = collectionCoverHttp.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { res ->
                    res.body?.bytes()
                } ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val sample = LocalMediaScanner.calculateInSampleSize(bounds.outWidth, bounds.outHeight, 256)
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )
            }.getOrNull()
        }
        if (loaded != null) {
            collectionCoverCache.put(url, loaded)
            bmp = loaded
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.raised)
            .border(0.7.dp, colors.line, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val image = bmp
        if (image != null && !image.isRecycled) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(text = "♪", color = colors.muted, fontSize = 18.sp)
        }
    }
}

/**
 * 统一歌单与专辑详情浮层（对齐上游 a49b484 / c5eebcf / 281f40c / f087467）：
 *  - 支持完整手动顺序「播放全部」、整单缓存、打开 3D 资料库、歌单重命名与收藏切换；
 *  - 正常模式下支持右侧手柄拖动排序 + 边缘自动滚动（持久化按平台+账号+集合隔离）；
 *  - 多选模式下按真实行号独立勾选（支持重复曲目），底部批量操作条支持：
 *    下一首 / 加队列 / 加歌单 / 移出（失败时停止并保留未完成选区）/ 缓存。
 */
@Composable
fun CollectionDetailOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    target: CollectionDetailTarget,
    tracks: List<MusicTrack>,
    isLoading: Boolean,
    hasCustomOrder: Boolean,
    canAddToPlaylist: Boolean,
    isFavorited: Boolean,
    supportsFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onRenamePlaylist: (() -> Unit)? = null,
    onOpenInArchive: () -> Unit,
    onPlayAll: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onCacheAll: () -> Unit,
    onReorderTrack: (Int, Int) -> Unit,
    onResetOrder: () -> Unit,
    onBatchPlayNext: (List<MusicTrack>) -> Unit,
    onBatchEnqueue: (List<MusicTrack>) -> Unit,
    onBatchAddToPlaylist: (List<MusicTrack>) -> Unit,
    /** 返回未能完成移出的行号集合；为空表示全部成功，非空时保留这些行号以便重试。 */
    onBatchRemoveFromPlaylist: (suspend (List<Int>, List<MusicTrack>) -> Set<Int>)? = null,
    onBatchCache: (List<MusicTrack>) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var multiSelect by remember(target.id, target.archiveKind) { mutableStateOf(false) }
    var selectedIndices by remember(target.id, target.archiveKind) { mutableStateOf<Set<Int>>(emptySet()) }
    var batchBusy by remember { mutableStateOf(false) }
    var statusNote by remember(target.id) { mutableStateOf("") }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val rowHeightEstimatePx = with(density) { 60.dp.toPx() }
    val autoScrollEdgePx = with(density) { 64.dp.toPx() }

    var draggingIdx by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    BackHandler(enabled = !batchBusy) {
        if (multiSelect) {
            multiSelect = false
            selectedIndices = emptySet()
        } else {
            onClose()
        }
    }

    LaunchedEffect(draggingIdx, dragOffsetY) {
        if (draggingIdx < 0 || viewportHeightPx <= 0 || multiSelect) return@LaunchedEffect
        val cur = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == draggingIdx } ?: return@LaunchedEffect
        val center = cur.offset + cur.size / 2f + dragOffsetY
        val delta = when {
            center < autoScrollEdgePx -> -12f
            center > viewportHeightPx - autoScrollEdgePx -> 12f
            else -> 0f
        }
        if (delta != 0f) listState.scrollBy(delta)
    }

    val selectedTracks = remember(selectedIndices, tracks) {
        selectedIndices.sorted().mapNotNull { tracks.getOrNull(it) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (colors.isGlass) Modifier.glassBackdrop(colors) else Modifier.background(colors.paper))
            .rhineStatusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // 顶部档案头
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (!multiSelect) {
                CollectionCoverThumb(
                    url = target.coverUrl,
                    colors = colors,
                    modifier = Modifier.size(64.dp),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (multiSelect) {
                        "BATCH SELECT / 多选操作"
                    } else if (target is CollectionDetailTarget.Playlist) {
                        "PLAYLIST / 歌单"
                    } else {
                        "ALBUM / 专辑"
                    },
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.6.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (multiSelect) "已选 ${selectedIndices.size} 首" else target.title,
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val meta = buildList {
                    add(target.subtitle)
                    add("${tracks.size} 首")
                    if (hasCustomOrder) add("本机排序")
                }.joinToString(" · ")
                Text(
                    text = meta,
                    color = if (hasCustomOrder) colors.amber else colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        enabled = !batchBusy,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (multiSelect) {
                                multiSelect = false
                                selectedIndices = emptySet()
                            } else {
                                onClose()
                            }
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RhineCloseIcon(color = colors.ink, size = 18.dp)
            }
        }

        // 动作栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (multiSelect) {
                val allSelected = tracks.isNotEmpty() && selectedIndices.size == tracks.size
                DetailChip(colors, fonts, if (allSelected) "取消全选" else "全选", active = allSelected) {
                    selectedIndices = if (allSelected) emptySet() else tracks.indices.toSet()
                }
                Spacer(Modifier.weight(1f))
                DetailChip(colors, fonts, "完成", active = true) {
                    multiSelect = false
                    selectedIndices = emptySet()
                }
            } else {
                DetailChip(colors, fonts, "▶ 播放全部", active = true) {
                    if (tracks.isNotEmpty()) onPlayAll()
                }
                DetailChip(colors, fonts, "多选") {
                    if (tracks.isNotEmpty()) {
                        multiSelect = true
                        selectedIndices = emptySet()
                        draggingIdx = -1
                    }
                }
                DetailChip(colors, fonts, "资料库 ↗") { onOpenInArchive() }
                if (supportsFavorite) {
                    DetailChip(colors, fonts, if (isFavorited) "已收藏" else "收藏", active = isFavorited, onClick = onToggleFavorite)
                }
            }
        }

        if (!multiSelect && (hasCustomOrder || onRenamePlaylist != null || tracks.isNotEmpty())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tracks.isNotEmpty()) {
                    Text(
                        text = "⬇ 缓存本单",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 10.5.sp,
                        modifier = Modifier.clickable(onClick = onCacheAll).padding(vertical = 2.dp),
                    )
                }
                if (onRenamePlaylist != null) {
                    Text(
                        text = "编辑名称",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 10.5.sp,
                        modifier = Modifier.clickable(onClick = onRenamePlaylist).padding(vertical = 2.dp),
                    )
                }
                if (hasCustomOrder) {
                    Text(
                        text = "恢复默认顺序",
                        color = colors.amber,
                        fontFamily = fonts.regular,
                        fontSize = 10.5.sp,
                        modifier = Modifier.clickable(onClick = onResetOrder).padding(vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (tracks.size > 1) {
                    Text(
                        text = "右侧 ≡ 拖动排序",
                        color = colors.muted.copy(alpha = 0.7f),
                        fontFamily = fonts.regular,
                        fontSize = 9.5.sp,
                    )
                }
            }
        }

        if (statusNote.isNotBlank()) {
            Text(
                text = statusNote,
                color = colors.amber,
                fontFamily = fonts.regular,
                fontSize = 10.5.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.7.dp)
                .background(colors.line),
        )

        // 曲目列表
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .onSizeChanged { viewportHeightPx = it.height },
        ) {
            if (isLoading) {
                item {
                    Text(
                        text = "正在载入曲目…",
                        color = colors.amber,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            } else if (tracks.isEmpty()) {
                item {
                    Text(
                        text = "暂无曲目",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
            }

            itemsIndexed(tracks, key = { index, track -> "col:$index:${track.cacheKey}" }) { index, track ->
                val isSelected = selectedIndices.contains(index)
                val isDragging = !multiSelect && index == draggingIdx

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 2f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetY else 0f
                            shadowElevation = if (isDragging) 8f else 0f
                        }
                        .background(
                            when {
                                isDragging -> colors.raised
                                isSelected -> colors.amber.copy(alpha = 0.14f)
                                else -> colors.paper.copy(alpha = 0f)
                            },
                        )
                        .clickable {
                            if (multiSelect) {
                                selectedIndices = if (isSelected) {
                                    selectedIndices - index
                                } else {
                                    selectedIndices + index
                                }
                            } else {
                                onPlayTrack(index)
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (multiSelect) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .background(
                                        if (isSelected) colors.amber else colors.surface,
                                        RoundedCornerShape(5.dp),
                                    )
                                    .border(
                                        1.dp,
                                        if (isSelected) colors.amber else colors.line,
                                        RoundedCornerShape(5.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isSelected) {
                                    Text(
                                        text = "✓",
                                        color = colors.paper,
                                        fontFamily = fonts.bold,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                        } else {
                            Text(
                                text = "%02d".format(index + 1),
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 11.sp,
                                modifier = Modifier.width(28.dp),
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title.ifBlank { "未命名音轨" },
                                color = colors.ink,
                                fontFamily = if (isSelected) fonts.demibold else fonts.regular,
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

                        if (!multiSelect && tracks.size > 1) {
                            Text(
                                text = "≡",
                                color = if (isDragging) colors.amber else colors.muted.copy(alpha = 0.7f),
                                fontFamily = fonts.bold,
                                fontSize = 16.sp,
                                modifier = Modifier
                                    .pointerInput(tracks.size, index, multiSelect) {
                                        if (multiSelect) return@pointerInput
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
                                                    val dest = (draggingIdx + steps).coerceIn(0, tracks.lastIndex)
                                                    if (dest != draggingIdx) {
                                                        onReorderTrack(draggingIdx, dest)
                                                        val moved = (dest - draggingIdx) * rowHeightEstimatePx
                                                        draggingIdx = dest
                                                        dragOffsetY -= moved
                                                    }
                                                }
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

        // 多选底部批量工具栏
        if (multiSelect) {
            val enabled = selectedTracks.isNotEmpty() && !batchBusy
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .border(0.7.dp, colors.line)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BatchBarButton(colors, fonts, "下一首", enabled) {
                    onBatchPlayNext(selectedTracks)
                    statusNote = "已将 ${selectedTracks.size} 首插入下一首"
                    multiSelect = false
                    selectedIndices = emptySet()
                }
                BatchBarButton(colors, fonts, "加队列", enabled) {
                    onBatchEnqueue(selectedTracks)
                    statusNote = "已将 ${selectedTracks.size} 首加入队列"
                    multiSelect = false
                    selectedIndices = emptySet()
                }
                if (canAddToPlaylist) {
                    BatchBarButton(colors, fonts, "加歌单", enabled) {
                        onBatchAddToPlaylist(selectedTracks)
                    }
                }
                if (onBatchRemoveFromPlaylist != null) {
                    BatchBarButton(colors, fonts, "移出", enabled, highlight = true) {
                        batchBusy = true
                        statusNote = "正在批量移出…"
                        scope.launch {
                            val unfinished = onBatchRemoveFromPlaylist(selectedIndices.sorted(), selectedTracks)
                            batchBusy = false
                            if (unfinished.isEmpty()) {
                                statusNote = "已移出选中曲目"
                                multiSelect = false
                                selectedIndices = emptySet()
                            } else {
                                // 写入被拒绝或部分失败时停止批量操作并保留未完成选区（对齐上游 f087467）。
                                selectedIndices = unfinished
                                statusNote = "部分写入被拒绝，已保留 ${unfinished.size} 首未完成选区"
                            }
                        }
                    }
                }
                BatchBarButton(colors, fonts, "缓存", enabled) {
                    onBatchCache(selectedTracks)
                    statusNote = "已加入 ${selectedTracks.size} 首缓存任务"
                    multiSelect = false
                    selectedIndices = emptySet()
                }
            }
        }
    }
}

@Composable
private fun DetailChip(
    colors: RhineColors,
    fonts: RhineFonts,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (active) colors.amber else colors.surface,
                RoundedCornerShape(8.dp),
            )
            .border(
                0.7.dp,
                if (active) colors.amber else colors.line,
                RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = if (active) colors.paper else colors.ink,
            fontFamily = if (active) fonts.demibold else fonts.regular,
            fontSize = 11.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BatchBarButton(
    colors: RhineColors,
    fonts: RhineFonts,
    label: String,
    enabled: Boolean,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .weight(1f)
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    !enabled -> colors.raised.copy(alpha = 0.5f)
                    highlight -> colors.amber
                    else -> colors.raised
                },
                RoundedCornerShape(8.dp),
            )
            .border(
                0.6.dp,
                if (highlight && enabled) colors.amber else colors.line,
                RoundedCornerShape(8.dp),
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> colors.muted.copy(alpha = 0.5f)
                highlight -> colors.paper
                else -> colors.ink
            },
            fontFamily = fonts.demibold,
            fontSize = 11.sp,
            maxLines = 1,
        )
    }
}
