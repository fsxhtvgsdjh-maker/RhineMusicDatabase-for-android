package rhine.music.database.kotlin.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import rhine.music.database.kotlin.data.PlaylistFavorite

/** 顶部悬浮反馈弹窗的类型。 */
enum class RhineToastKind(
    val headline: String,
    val tag: String,
    val isAccent: Boolean,
) {
    LIKED("已添加到喜欢", "LIKED", true),
    UNLIKED("已取消喜欢", "REMOVED", false),
    PLAYLIST_ADDED("已加入歌单", "ARCHIVE+", true),
    PLAYLIST_REMOVED("已从歌单移除", "ARCHIVE−", false),
}

/** 一次喜欢 / 取消喜欢 / 加入歌单 / 移除曲目提示的内容。 */
data class LikeToastEvent(
    val liked: Boolean,
    val title: String,
    val subtitle: String,
    val kind: RhineToastKind = if (liked) RhineToastKind.LIKED else RhineToastKind.UNLIKED,
)

/** 全局反馈弹窗事件总线：单曲红心、歌单收藏、加入/移出歌单共用同一套视觉卡片。 */
object LikeToastEvents {
    private val _events = MutableSharedFlow<LikeToastEvent>(extraBufferCapacity = 6)
    val events: SharedFlow<LikeToastEvent> = _events

    private val _visible = MutableStateFlow(false)
    /** 顶部反馈弹窗显示中时为真，宿主据此避让普通顶部状态横幅，避免两层叠加。 */
    val visible: StateFlow<Boolean> = _visible

    internal fun setVisible(value: Boolean) {
        _visible.value = value
    }

    fun emit(liked: Boolean, title: String, subtitle: String) {
        _events.tryEmit(
            LikeToastEvent(
                liked = liked,
                title = title,
                subtitle = subtitle,
                kind = if (liked) RhineToastKind.LIKED else RhineToastKind.UNLIKED,
            ),
        )
    }

    fun emitPlaylistAdded(trackTitle: String, playlistTitle: String) {
        _events.tryEmit(
            LikeToastEvent(
                liked = true,
                title = trackTitle,
                subtitle = if (playlistTitle.isNotBlank()) "加入 → $playlistTitle" else "已归档至歌单",
                kind = RhineToastKind.PLAYLIST_ADDED,
            ),
        )
    }

    fun emitPlaylistRemoved(trackTitle: String, playlistTitle: String) {
        _events.tryEmit(
            LikeToastEvent(
                liked = false,
                title = trackTitle,
                subtitle = if (playlistTitle.isNotBlank()) "移出 ← $playlistTitle" else "已从歌单移除",
                kind = RhineToastKind.PLAYLIST_REMOVED,
            ),
        )
    }
}

private data class LikeToast(
    val seq: Int,
    val kind: RhineToastKind,
    val title: String,
    val subtitle: String,
)

/**
 * 喜欢成功 / 取消喜欢 / 加入歌单 / 移出歌单提示弹窗：
 * 莱茵暗/浅色使用悬浮圆角终端卡 + 左侧强调灯条，透明主题使用液态玻璃胶囊卡片；
 * 含图标徽章弹跳、外扩脉冲环与圆角倒计时进度条。
 */
@Composable
fun LikeToastHost(colors: RhineColors, fonts: RhineFonts, modifier: Modifier = Modifier) {
    var seq by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<LikeToast?>(null) }

    LaunchedEffect(Unit) {
        LikeToastEvents.events.collect { event ->
            seq += 1
            toast = LikeToast(seq, event.kind, event.title, event.subtitle)
        }
    }
    // 歌单收藏成功（发现页 / 搜索页 / 播放队列共用同一个动作）也走这个弹窗。
    LaunchedEffect(Unit) {
        PlaylistFavorite.successEvents.collect { event ->
            LikeToastEvents.emit(event.favorited, event.title, "歌单 · " + event.platform.displayName)
        }
    }

    // 保留上一条内容直到淡出结束，否则退场时内容会先消失只剩空框。
    var shown by remember { mutableStateOf<LikeToast?>(null) }
    val appear = remember { Animatable(0f) }
    val iconPop = remember { Animatable(1f) }
    val ring = remember { Animatable(0f) }
    val drain = remember { Animatable(1f) }

    LaunchedEffect(toast?.seq) {
        val current = toast ?: return@LaunchedEffect
        shown = current
        LikeToastEvents.setVisible(true)
        appear.snapTo(0f)
        iconPop.snapTo(0f)
        ring.snapTo(0f)
        drain.snapTo(1f)
        coroutineScope {
            launch { appear.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing)) }
            launch {
                iconPop.animateTo(
                    1f,
                    keyframes {
                        durationMillis = 520
                        0.45f at 0
                        1.26f at 210
                        0.93f at 370
                        1f at 520
                    },
                )
            }
            launch {
                if (current.kind.isAccent) {
                    ring.animateTo(1f, tween(durationMillis = 620, easing = FastOutSlowInEasing))
                }
            }
            launch { drain.animateTo(0f, tween(durationMillis = 2100, easing = LinearEasing)) }
        }
        appear.animateTo(0f, tween(durationMillis = 230, easing = LinearEasing))
        if (shown?.seq == current.seq) {
            shown = null
            LikeToastEvents.setVisible(false)
        }
    }

    val data = shown ?: return
    val progress = appear.value
    val isAccent = data.kind.isAccent
    val accent = if (isAccent) colors.amber else colors.muted
    val cardShape = RoundedCornerShape(if (colors.isGlass) 20.dp else 14.dp)
    val badgeShape = if (colors.isGlass) CircleShape else RoundedCornerShape(11.dp)

    val containerModifier = if (colors.isGlass) {
        Modifier
            .shadow(elevation = 16.dp, shape = cardShape, clip = false)
            .liquidGlass(
                shape = cardShape,
                base = colors.surface,
                opacity = 0.94f,
                borderAlpha = if (isAccent) 0.58f else 0.36f,
                accentBorder = isAccent,
            )
    } else {
        Modifier
            .shadow(elevation = 14.dp, shape = cardShape, clip = false)
            .clip(cardShape)
            .background(
                Brush.horizontalGradient(
                    0f to accent.copy(alpha = if (colors.isDark) 0.14f else 0.11f),
                    0.42f to colors.surface.copy(alpha = 0.97f),
                    1f to colors.surface.copy(alpha = 0.98f),
                ),
            )
            .border(
                width = 0.9.dp,
                color = if (isAccent) accent.copy(alpha = 0.42f) else colors.line,
                shape = cardShape,
            )
    }

    Box(
        modifier = modifier
            // 详情 / 歌词页会隐藏系统栏，使用安全绘制区顶部内边距避免被挖孔摄像头遮挡。
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .widthIn(min = 248.dp, max = 336.dp)
            .graphicsLayer {
                alpha = progress
                val scale = 0.90f + 0.10f * progress
                scaleX = scale
                scaleY = scale
                translationY = -(1f - progress) * 20.dp.toPx()
            }
            .then(containerModifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 14.dp, top = 9.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 左侧强调灯条
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.verticalGradient(
                            0f to accent.copy(alpha = 0.35f),
                            0.5f to accent.copy(alpha = if (isAccent) 0.95f else 0.72f),
                            1f to accent.copy(alpha = 0.35f),
                        ),
                    ),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 图标徽章（含外扩脉冲光环）
                    Box(
                        modifier = Modifier.size(38.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isAccent && ring.value in 0.01f..0.99f) {
                            val r = ring.value
                            Canvas(modifier = Modifier.size(38.dp)) {
                                drawCircle(
                                    color = accent.copy(alpha = (1f - r) * 0.48f),
                                    radius = size.minDimension * (0.34f + r * 0.24f),
                                    style = Stroke(width = 1.4.dp.toPx()),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(badgeShape)
                                .background(accent.copy(alpha = if (colors.isDark) 0.16f else 0.13f))
                                .border(0.8.dp, accent.copy(alpha = if (isAccent) 0.45f else 0.28f), badgeShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            val iconMod = Modifier.graphicsLayer {
                                scaleX = iconPop.value
                                scaleY = iconPop.value
                            }
                            when (data.kind) {
                                RhineToastKind.LIKED -> DiscoverHeartIcon(
                                    color = accent,
                                    filled = true,
                                    size = 17.dp,
                                    strokeWidth = 1.4.dp,
                                    modifier = iconMod,
                                )
                                RhineToastKind.UNLIKED -> DiscoverHeartIcon(
                                    color = accent,
                                    filled = false,
                                    size = 17.dp,
                                    strokeWidth = 1.5.dp,
                                    modifier = iconMod,
                                )
                                RhineToastKind.PLAYLIST_ADDED -> SearchPlaylistAddIcon(
                                    color = accent,
                                    size = 17.dp,
                                    strokeWidth = 1.5.dp,
                                    modifier = iconMod,
                                )
                                RhineToastKind.PLAYLIST_REMOVED -> SearchPlaylistRemoveIcon(
                                    color = accent,
                                    size = 17.dp,
                                    strokeWidth = 1.5.dp,
                                    modifier = iconMod,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = data.kind.headline,
                                color = colors.ink,
                                fontFamily = fonts.bold,
                                fontSize = 13.5.sp,
                                letterSpacing = 0.4.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 5.dp, vertical = 1.5.dp),
                            ) {
                                Text(
                                    text = data.kind.tag,
                                    color = accent,
                                    fontFamily = fonts.demibold,
                                    fontSize = 8.sp,
                                    letterSpacing = 0.6.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (data.title.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = data.title,
                                color = colors.ink.copy(alpha = 0.90f),
                                fontFamily = fonts.demibold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (data.subtitle.isNotBlank()) {
                            Spacer(Modifier.height(1.dp))
                            Text(
                                text = data.subtitle,
                                color = colors.muted,
                                fontFamily = fonts.regular,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(7.dp))
                // 底部圆角倒计时进度条
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(RoundedCornerShape(50))
                        .background(colors.line.copy(alpha = if (colors.isGlass) 0.30f else 0.55f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(drain.value.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(accent.copy(alpha = 0.55f), accent),
                                ),
                            ),
                    )
                }
            }
        }
    }
}


/** 居中提示事件总线：只在反复失败或操作被拒绝时给出原因，平时不弹字。 */
object CenterNoticeEvents {
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val events: SharedFlow<String> = _events

    fun emit(text: String) {
        _events.tryEmit(text)
    }
}

/** 屏幕正中的短提示：与顶部反馈弹窗统一的圆角卡片/液态玻璃视觉，不拦截点击。 */
@Composable
fun CenterNoticeHost(colors: RhineColors, fonts: RhineFonts, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf<String?>(null) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        CenterNoticeEvents.events.collect { incoming ->
            text = incoming
            progress.snapTo(0f)
            progress.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
            delay(2500)
            progress.animateTo(0f, tween(240, easing = LinearEasing))
            text = null
        }
    }
    val current = text ?: return
    val p = progress.value
    val cardShape = RoundedCornerShape(if (colors.isGlass) 18.dp else 14.dp)
    val badgeShape = if (colors.isGlass) CircleShape else RoundedCornerShape(10.dp)
    val containerModifier = if (colors.isGlass) {
        Modifier
            .shadow(elevation = 16.dp, shape = cardShape, clip = false)
            .liquidGlass(cardShape, base = colors.surface, opacity = 0.94f, borderAlpha = 0.44f, accentBorder = true)
    } else {
        Modifier
            .shadow(elevation = 16.dp, shape = cardShape, clip = false)
            .clip(cardShape)
            .background(colors.surface.copy(alpha = 0.97f))
            .border(0.9.dp, colors.amber.copy(alpha = 0.36f), cardShape)
    }
    Row(
        modifier = modifier
            .padding(horizontal = 28.dp)
            .widthIn(max = 328.dp)
            .graphicsLayer {
                alpha = p
                val scale = 0.92f + 0.08f * p
                scaleX = scale
                scaleY = scale
            }
            .then(containerModifier)
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(badgeShape)
                .background(colors.amber.copy(alpha = 0.15f))
                .border(0.8.dp, colors.amber.copy(alpha = 0.38f), badgeShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(14.dp)) {
                val cx = size.width / 2f
                drawLine(
                    color = colors.amber,
                    start = Offset(cx, size.height * 0.16f),
                    end = Offset(cx, size.height * 0.58f),
                    strokeWidth = 1.9.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = colors.amber,
                    radius = 1.3.dp.toPx(),
                    center = Offset(cx, size.height * 0.82f),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = current,
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = 12.5.sp,
            lineHeight = 19.sp,
        )
    }
}
