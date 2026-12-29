package rhine.music.database.kotlin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 「已缓存」列表页的一行：已缓存完成的歌，或正在下载 / 失败的任务。
 */
data class CachedSongRow(
    val trackKey: String,
    val cacheKey: String,
    val title: String,
    val artist: String,
    /** 副行：音质 · 体积 · 状态。 */
    val meta: String,
    /** null = 已缓存完成；0f..1f = 下载进度（负数表示总长度未知）。 */
    val progress: Float? = null,
    val failed: Boolean = false,
) {
    val done: Boolean get() = progress == null && !failed
}

/**
 * 「已缓存」列表页：已手动缓存的歌曲 + 正在进行的下载任务。
 * 样式沿用播放队列弹层（同一套纸面 / 细线 / 琥珀色语言）。
 */
@Composable
fun CachedSongsPage(
    colors: RhineColors,
    fonts: RhineFonts,
    rows: List<CachedSongRow>,
    totalBytes: Long,
    exportText: String,
    exporting: Boolean,
    onPlayRow: (CachedSongRow) -> Unit,
    onPlayAll: () -> Unit,
    onExportAll: () -> Unit,
    onRemoveRow: (CachedSongRow) -> Unit,
    onCancelRow: (CachedSongRow) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val doneCount = rows.count { it.done }
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (colors.isGlass) Modifier.glassBackdrop(colors) else Modifier.background(colors.paper.copy(alpha = 0.96f)))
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
                    text = "OFFLINE CACHE / 已缓存",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "共 $doneCount 首音轨 · ${formatCacheSize(totalBytes)}",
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .background(colors.surface)
                    .border(0.7.dp, colors.line)
                    .clickable(enabled = doneCount > 0, onClick = onPlayAll)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RhineTriangleIcon(color = colors.ink, filled = false, size = 13.dp, strokeWidth = 1.3.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "播放全部",
                    color = if (doneCount > 0) colors.ink else colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 12.sp,
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .background(colors.surface)
                    .border(0.7.dp, colors.line)
                    .clickable(enabled = doneCount > 0 && !exporting, onClick = onExportAll)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (exporting) "导出中…" else "导出全部",
                    color = if (doneCount > 0 && !exporting) colors.ink else colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 12.sp,
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .background(colors.surface)
                    .border(0.7.dp, colors.line)
                    .clickable(enabled = doneCount > 0, onClick = onClearAll)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "清空已缓存",
                    color = if (doneCount > 0) colors.ink else colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 12.sp,
                )
            }
        }

        if (exportText.isNotBlank()) {
            Text(
                text = exportText,
                color = if (exporting) colors.amber else colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.5.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        Spacer(Modifier.height(10.dp))

        if (rows.isEmpty()) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
                Text(
                    text = "还没有缓存的歌曲",
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "在歌曲操作面板、搜索结果或歌单页点「缓存」，缓存完成后可离线收听。",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 11.sp,
                )
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            itemsIndexed(rows) { index, row ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.paper)
                        .clickable(enabled = row.done) { onPlayRow(row) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when {
                                row.done -> "%02d".format(index + 1)
                                row.failed -> "!"
                                else -> "…"
                            },
                            color = if (row.done) colors.muted else colors.amber,
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                            modifier = Modifier.width(30.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.title,
                                color = colors.ink,
                                fontFamily = fonts.regular,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = row.artist,
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = row.meta,
                                color = if (row.failed) colors.amber else colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 9.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = when {
                                row.done -> "删除"
                                row.failed -> "移除"
                                else -> "取消"
                            },
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 10.5.sp,
                            modifier = Modifier
                                .clickable {
                                    if (row.done || row.failed) onRemoveRow(row) else onCancelRow(row)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    val progress = row.progress
                    if (progress != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(colors.line),
                        ) {
                            val fraction = progress.coerceIn(0f, 1f)
                            if (fraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(2.dp)
                                        .background(colors.amber),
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
        }
    }
}

/** 缓存体积文案。 */
private fun formatCacheSize(bytes: Long): String = when {
    bytes <= 0L -> "0 MiB"
    bytes >= 1_073_741_824L -> "%.2f GiB".format(bytes / 1_073_741_824.0)
    else -> "%.1f MiB".format(bytes / 1_048_576.0)
}
