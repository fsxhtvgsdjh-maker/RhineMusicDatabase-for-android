package rhine.music.database.kotlin.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import rhine.music.database.kotlin.data.PlaylistFavorite

/** 一次喜欢 / 取消喜欢成功提示的内容。 */
data class LikeToastEvent(val liked: Boolean, val title: String, val subtitle: String)

/** 喜欢成功提示事件总线：单曲红心与歌单收藏共用同一个弹窗。 */
object LikeToastEvents {
    private val _events = MutableSharedFlow<LikeToastEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<LikeToastEvent> = _events

    fun emit(liked: Boolean, title: String, subtitle: String) {
        _events.tryEmit(LikeToastEvent(liked, title, subtitle))
    }
}

private data class LikeToast(val seq: Int, val liked: Boolean, val title: String, val subtitle: String)

/**
 * 喜欢成功 / 取消喜欢成功提示弹窗：自顶部落下淡入、心形弹跳，底部倒计时条走完即淡出。
 */
@Composable
fun LikeToastHost(colors: RhineColors, fonts: RhineFonts, modifier: Modifier = Modifier) {
    var seq by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<LikeToast?>(null) }

    LaunchedEffect(Unit) {
        LikeToastEvents.events.collect { event ->
            seq += 1
            toast = LikeToast(seq, event.liked, event.title, event.subtitle)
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
    val heartPop = remember { Animatable(1f) }
    val drain = remember { Animatable(1f) }

    LaunchedEffect(toast?.seq) {
        val current = toast ?: return@LaunchedEffect
        shown = current
        appear.snapTo(0f)
        heartPop.snapTo(0f)
        drain.snapTo(1f)
        coroutineScope {
            launch { appear.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing)) }
            launch {
                heartPop.animateTo(
                    1f,
                    keyframes {
                        durationMillis = 520
                        0f at 0
                        1.32f at 230
                        0.92f at 380
                        1f at 520
                    },
                )
            }
            launch { drain.animateTo(0f, tween(durationMillis = 1900, easing = LinearEasing)) }
        }
        appear.animateTo(0f, tween(durationMillis = 240, easing = LinearEasing))
        if (shown?.seq == current.seq) shown = null
    }

    val data = shown ?: return
    val progress = appear.value
    val accent = if (data.liked) colors.amber else colors.muted
    Box(
        modifier = modifier
            // 详情 / 歌词页会隐藏系统栏，statusBarsPadding 归零后提示会贴到屏幕顶端、被挖孔摄像头压住；
            // 改用安全绘制区的顶部内边距（系统栏 ∪ 摄像头挖孔），两种状态下都不会挡。
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(top = 12.dp)
            .widthIn(max = 300.dp)
            .graphicsLayer {
                alpha = progress
                val scale = 0.88f + 0.12f * progress
                scaleX = scale
                scaleY = scale
                translationY = -(1f - progress) * 18.dp.toPx()
            }
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.22f), colors.surface)))
            .border(0.9.dp, accent.copy(alpha = 0.85f))
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DiscoverHeartIcon(
                    color = accent,
                    filled = data.liked,
                    size = 18.dp,
                    strokeWidth = 1.4.dp,
                    modifier = Modifier.graphicsLayer {
                        scaleX = heartPop.value
                        scaleY = heartPop.value
                    },
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (data.liked) "喜欢成功" else "已取消喜欢",
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 13.sp,
                        letterSpacing = 0.6.sp,
                    )
                    if (data.title.isNotBlank()) {
                        Text(
                            text = data.title,
                            color = colors.ink.copy(alpha = 0.86f),
                            fontFamily = fonts.regular,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 230.dp),
                        )
                    }
                    if (data.subtitle.isNotBlank()) {
                        Text(
                            text = data.subtitle,
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 230.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(9.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.6.dp)
                    .background(colors.line),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(drain.value.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(accent),
                )
            }
        }
    }
}


/** 居中提示事件总线：只在反复失败后给出原因，平时不弹字。 */
object CenterNoticeEvents {
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val events: SharedFlow<String> = _events

    fun emit(text: String) {
        _events.tryEmit(text)
    }
}

/** 屏幕正中的短提示：淡入停留后淡出，不拦截点击。 */
@Composable
fun CenterNoticeHost(colors: RhineColors, fonts: RhineFonts, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf<String?>(null) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        CenterNoticeEvents.events.collect { incoming ->
            text = incoming
            alpha.snapTo(0f)
            alpha.animateTo(1f, tween(160))
            kotlinx.coroutines.delay(2400)
            alpha.animateTo(0f, tween(260))
            text = null
        }
    }
    val current = text ?: return
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha.value }
            .widthIn(max = 300.dp)
            .background(colors.surface.copy(alpha = 0.96f))
            .border(0.8.dp, colors.line)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = current,
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
    }
}
