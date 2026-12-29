package rhine.music.database.kotlin.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import rhine.music.database.kotlin.protocol.LocalMediaScanner
import androidx.compose.foundation.Image
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import rhine.music.database.kotlin.protocol.MusicComment
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val CommentTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/**
 * 莱茵生命竖屏评论浮层：微标签 + 排序切换 + 评论列表 + 加载更多。
 */
@Composable
fun CommentsOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    trackTitle: String,
    comments: List<MusicComment>,
    isLoading: Boolean,
    hotSort: Boolean,
    hasMore: Boolean,
    onToggleSort: () -> Unit,
    onLoadMore: () -> Unit,
    onClose: () -> Unit,
    /** 楼层回复：评论 id → 回复列表；只有支持回复的平台才传 onLoadReplies。 */
    replies: Map<String, List<MusicComment>> = emptyMap(),
    onLoadReplies: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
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
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "COMMENTS / 评论",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.6.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = when {
                        comments.isNotEmpty() -> "共 ${comments.size} 条评论"
                        isLoading -> "正在载入…"
                        else -> "暂无评论"
                    },
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 20.sp,
                )
                if (trackTitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = trackTitle,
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "SORT / 排序",
                color = colors.muted,
                fontFamily = fonts.regular,
                fontSize = 9.sp,
                letterSpacing = 0.5.sp,
            )
            Spacer(Modifier.width(8.dp))
            CommentSortOption(colors = colors, fonts = fonts, label = "最热", active = hotSort) {
                if (!hotSort) onToggleSort()
            }
            CommentSortOption(colors = colors, fonts = fonts, label = "最新", active = !hotSort) {
                if (hotSort) onToggleSort()
            }
            Spacer(Modifier.weight(1f))
            if (isLoading) {
                Text(
                    text = "正在载入…",
                    color = colors.amber,
                    fontFamily = fonts.regular,
                    fontSize = 10.sp,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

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
            if (comments.isEmpty() && !isLoading) {
                item {
                    Text(
                        text = "暂无评论",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
            }
            itemsIndexed(comments) { _, comment ->
                CommentRow(
                    colors = colors,
                    fonts = fonts,
                    comment = comment,
                    replies = replies[comment.id].orEmpty(),
                    onLoadReplies = onLoadReplies?.let { load -> { load(comment.id) } },
                )
            }
            if (hasMore) {
                item {
                    CommentLoadMoreRow(colors = colors, fonts = fonts, isLoading = isLoading, onLoadMore = onLoadMore)
                }
            }
        }
    }
}

@Composable
private fun CommentSortOption(
    colors: RhineColors,
    fonts: RhineFonts,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        color = if (active) colors.amber else colors.muted,
        fontFamily = if (active) fonts.bold else fonts.regular,
        fontSize = 12.sp,
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** 评论头像：共享一个 HTTP 客户端与内存缓存，避免每条评论各建一套。 */
private val avatarHttp by lazy { okhttp3.OkHttpClient() }
private val avatarCache = LruCache<String, Bitmap>(64)

@Composable
private fun CommentAvatar(url: String, colors: RhineColors) {
    var bitmap by remember(url) { mutableStateOf(if (url.isBlank()) null else avatarCache.get(url)) }
    LaunchedEffect(url) {
        if (url.isBlank() || bitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = avatarHttp.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { res ->
                    res.body?.bytes()
                } ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val sample = LocalMediaScanner.calculateInSampleSize(bounds.outWidth, bounds.outHeight, 128)
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )
            }.getOrNull()
        }
        if (loaded != null) {
            avatarCache.put(url, loaded)
            bitmap = loaded
        }
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(colors.raised)
            .border(0.7.dp, colors.line),
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun CommentRow(
    colors: RhineColors,
    fonts: RhineFonts,
    replies: List<MusicComment> = emptyList(),
    onLoadReplies: (() -> Unit)? = null,
    comment: MusicComment,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            CommentAvatar(url = comment.avatarUrl, colors = colors)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = comment.userName.ifBlank { "匿名听众" },
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatCommentTime(comment.timeMs),
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 9.5.sp,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = comment.content,
                    color = colors.ink.copy(alpha = 0.86f),
                    fontFamily = fonts.regular,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "赞 ${comment.likeCount}",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 10.sp,
                    )
                    if (comment.replyCount > 0) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (replies.isEmpty()) "${comment.replyCount} 条回复" else "收起回复",
                            color = if (onLoadReplies != null) colors.amber else colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 10.sp,
                            modifier = if (onLoadReplies != null) {
                                Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onLoadReplies,
                                    )
                                    .padding(vertical = 2.dp)
                            } else {
                                Modifier
                            },
                        )
                    }
                    if (comment.hot) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .border(0.7.dp, colors.amber)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = "热",
                                color = colors.amber,
                                fontFamily = fonts.bold,
                                fontSize = 8.5.sp,
                            )
                        }
                    }
                }
            }
        }
        if (replies.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 44.dp),
            ) {
                replies.forEach { reply ->
                    Text(
                        text = reply.userName,
                        color = colors.ink.copy(alpha = 0.8f),
                        fontFamily = fonts.demibold,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                    )
                    Text(
                        text = reply.content,
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(colors.line),
        )
    }
}

@Composable
private fun CommentLoadMoreRow(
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

private fun formatCommentTime(timeMs: Long): String {
    if (timeMs <= 0L) return "未知时间"
    val zone = ZoneId.systemDefault()
    val moment = Instant.ofEpochMilli(timeMs).atZone(zone)
    val now = ZonedDateTime.now(zone)
    val stamp = CommentTimeFormatter.format(moment)
    return when {
        moment.toLocalDate() == now.toLocalDate() -> "今天 " + stamp.substringAfter(' ')
        moment.year == now.year -> stamp.substring(5)
        else -> stamp
    }
}
