package rhine.music.database.kotlin.ui

import android.content.res.Configuration
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveLane3Mode
import rhine.music.database.kotlin.protocol.ArchiveSearchSlotMode
import rhine.music.database.kotlin.protocol.MusicPlatform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 喜欢失败时心形图标闪烁用的红色。 */
val RhineLikeFailRed = Color(0xFFE5484D)

/**
 * 始终保留物理状态栏高度（即使沉浸式退出动画或系统栏短暂隐藏期间也不归零），
 * 避免 Android 12–15 从歌词/详情沉浸态返回时顶栏与状态栏重叠。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Modifier.rhineStatusBarsPadding(): Modifier =
    this.windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)

/** 界面整体缩放倍率：dp 尺寸走 LocalDensity，393 设计稿的 unit 再乘这个值。 */
val LocalUiScale = staticCompositionLocalOf { 1f }

/** 当前是否横屏（按屏幕方向判断，不受界面缩放影响）。 */
@Composable
fun isLandscapeUi(): Boolean =
    LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

/**
 * 横屏宽屏舞台：参考原项目桌面 / iPad 布局，设计稿高 1080 单位，
 * 宽度随屏幕宽高比变化（16:9 → 1920，4:3 → 1440）；unit = 屏幕高度 dp / 1080。
 */
class WideStage(val unit: Float, val width: Float)

val LocalWideStage = compositionLocalOf<WideStage?> { null }

@Immutable
data class RhineColors(
    val isDark: Boolean,
    val paper: Color,
    val surface: Color,
    val raised: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val amber: Color,
    /** 透明（玻璃）主题：使用深蓝底 + 冰空蓝强调色的玻璃配色。 */
    val isGlass: Boolean = false,
) {
    companion object {
        /** 透明主题配色（对齐上游 ResponsiveHudCanvas::glass 调色板）。 */
        fun glass(): RhineColors = RhineColors(
            isDark = true,
            paper = Color(0xFF0E1420),
            surface = Color(0xFF182132),
            raised = Color(0xFF212D42),
            ink = Color(0xFFECF1F8),
            muted = Color(0xFF9AA8BE),
            line = Color(0xFF32425E),
            amber = Color(0xFF6EB4FF),
            isGlass = true,
        )

        fun of(isDark: Boolean): RhineColors = if (isDark) {
            RhineColors(
                isDark = true,
                paper = Color(0xFF11181B),
                surface = Color(0xFF182023),
                raised = Color(0xFF212B2F),
                ink = Color(0xFFEAE5E1),
                muted = Color(0xFF8C9295),
                line = Color(0x2EEAE5E1),
                amber = Color(0xFFD4A55C),
            )
        } else {
            RhineColors(
                isDark = false,
                paper = Color(0xFFEAE5E1),
                surface = Color(0xFFE0DAD3),
                raised = Color(0xFFD6CEC6),
                ink = Color(0xFF141B1E),
                muted = Color(0xFF646C6F),
                line = Color(0x28141B1E),
                amber = Color(0xFFC88B36),
            )
        }
    }
}

@Immutable
data class RhineFonts(
    val regular: FontFamily,
    val demibold: FontFamily,
    val bold: FontFamily,
)

/**
 * 资料库选项。声明顺序是页签显示顺序；[archiveLane] 是它在 3D 场景里的栏号，
 * 与 Qt 安卓端一致（搜索 0 / 喜欢 1 / 每日 2 / 雷达 3 / 专辑 4）。
 */
enum class ArchiveSlotKey(val archiveLane: Int) {
    LIKED(1),
    LANE2(2),
    LANE3(3),
    ALBUMS(4),
    SEARCH(0),
}

@Immutable
data class ArchiveTabSlot(
    val key: ArchiveSlotKey,
    val title: String,
    val dataSource: String,
)

/**
 * 资料库页签（按平台能力与术语适配）。
 * [revealCurrentPlaylist] 为真时，即使搜索栏被设为「隐藏此栏」也补出「当前歌单」栏：
 * 载入歌单必须有一栏能显示它，但不改用户的选择（只在内存生效）。
 */
fun buildArchiveTabs(settings: RhineAppSettings, revealCurrentPlaylist: Boolean = false): List<ArchiveTabSlot> {
    val platform = settings.platform
    val list = mutableListOf<ArchiveTabSlot>()
    if (settings.showLikedTab) {
        list += ArchiveTabSlot(ArchiveSlotKey.LIKED, "喜欢的歌曲", "liked")
    }
    when (platform) {
        MusicPlatform.SIREN -> if (settings.lane2Mode != ArchiveLane2Mode.OFF) {
            list += ArchiveTabSlot(ArchiveSlotKey.LANE2, "全部曲目", "daily")
        }
        MusicPlatform.LOCAL -> if (settings.lane2Mode != ArchiveLane2Mode.OFF) {
            list += ArchiveTabSlot(ArchiveSlotKey.LANE2, "本地音乐", "daily")
        }
        else -> when (settings.lane2Mode) {
            // 歌单语境下第 2 栏按「我的歌单」呈现（上游第 2 栏本就是每日推荐 / 我的歌单二选一）。
            ArchiveLane2Mode.DAILY -> list += if (settings.playlistContext) {
                ArchiveTabSlot(ArchiveSlotKey.LANE2, "我的歌单", "my_playlists")
            } else {
                ArchiveTabSlot(ArchiveSlotKey.LANE2, platform.dailyLabel, "daily")
            }
            ArchiveLane2Mode.PLAYLISTS -> list += ArchiveTabSlot(ArchiveSlotKey.LANE2, "我的歌单", "my_playlists")
            ArchiveLane2Mode.OFF -> Unit
        }
    }
    if (platform != MusicPlatform.SIREN && platform != MusicPlatform.LOCAL) {
        val lane3RadarTitle = when (platform) {
            MusicPlatform.QQ -> "飙升榜"
            MusicPlatform.KUGOU -> "酷狗飙升"
            MusicPlatform.BODIAN -> "猜你想听"
            else -> "雷达歌单"
        }
        when (settings.lane3Mode) {
            ArchiveLane3Mode.RADAR -> list += ArchiveTabSlot(ArchiveSlotKey.LANE3, lane3RadarTitle, "radar")
            ArchiveLane3Mode.PLAYLISTS -> list += ArchiveTabSlot(ArchiveSlotKey.LANE3, "收藏歌单", "sub_playlists")
            ArchiveLane3Mode.OFF -> Unit
        }
    }
    if (settings.showAlbumsTab) {
        when {
            platform == MusicPlatform.SIREN -> list += ArchiveTabSlot(ArchiveSlotKey.ALBUMS, "全部专辑", "albums")
            platform.supportsCollectedAlbums -> list += ArchiveTabSlot(ArchiveSlotKey.ALBUMS, "收藏专辑", "albums")
        }
    }
    when (settings.searchSlotMode) {
        ArchiveSearchSlotMode.SEARCH -> list += ArchiveTabSlot(
            ArchiveSlotKey.SEARCH,
            if (platform == MusicPlatform.LOCAL) "本地检索" else "搜索结果",
            "search",
        )
        ArchiveSearchSlotMode.CURRENT_PLAYLIST -> list += ArchiveTabSlot(ArchiveSlotKey.SEARCH, "当前歌单", "current_playlist")
        ArchiveSearchSlotMode.OFF -> if (revealCurrentPlaylist) {
            list += ArchiveTabSlot(ArchiveSlotKey.SEARCH, "当前歌单", "current_playlist")
        }
    }
    return list.ifEmpty {
        val fallbackTitle = when (platform) {
            MusicPlatform.SIREN -> "全部曲目"
            MusicPlatform.LOCAL -> "本地音乐"
            else -> platform.dailyLabel
        }
        listOf(ArchiveTabSlot(ArchiveSlotKey.LANE2, fallbackTitle, "daily"))
    }
}

enum class MainNavTab(val zh: String, val en: String) {
    ARCHIVE("资料库", "ARCHIVE"),
    MINE("我的", "MINE"),
    DISCOVER("发现", "DISCOVER"),
    SEARCH("搜索", "SEARCH"),
    SETTINGS("设置", "SETTINGS"),
}

enum class PlaybackMode(val id: String, val label: String) {
    ORDER("off", "顺序播放"),
    LOOP_ALL("all", "列表循环"),
    LOOP_ONE("one", "单曲循环"),
    SHUFFLE("shuffle", "随机播放"),
    ;

    fun next(): PlaybackMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromId(id: String?): PlaybackMode = entries.firstOrNull { it.id == id } ?: ORDER
    }
}

@Composable
fun RhineTriangleIcon(
    color: Color,
    filled: Boolean = false,
    size: Dp = 16.dp,
    strokeWidth: Dp = 1.4.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.24f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.50f)
            lineTo(w * 0.24f, h * 0.86f)
            close()
        }
        if (filled) {
            drawPath(path, color = color, style = Fill)
        } else {
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
fun RhinePauseIcon(
    color: Color,
    size: Dp = 16.dp,
    barWidth: Dp = 2.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val bw = barWidth.toPx()
        drawLine(color, Offset(w * 0.34f, h * 0.20f), Offset(w * 0.34f, h * 0.80f), strokeWidth = bw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.66f, h * 0.20f), Offset(w * 0.66f, h * 0.80f), strokeWidth = bw, cap = StrokeCap.Round)
    }
}

@Composable
fun RhineSkipIcon(
    color: Color,
    isNext: Boolean,
    size: Dp = 18.dp,
    strokeWidth: Dp = 1.4.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = strokeWidth.toPx()
        val path = Path().apply {
            if (isNext) {
                moveTo(w * 0.18f, h * 0.18f)
                lineTo(w * 0.72f, h * 0.50f)
                lineTo(w * 0.18f, h * 0.82f)
                close()
            } else {
                moveTo(w * 0.82f, h * 0.18f)
                lineTo(w * 0.28f, h * 0.50f)
                lineTo(w * 0.82f, h * 0.82f)
                close()
            }
        }
        drawPath(path, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val barX = if (isNext) w * 0.82f else w * 0.18f
        drawLine(color, Offset(barX, h * 0.18f), Offset(barX, h * 0.82f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun RhineQueueIcon(
    color: Color,
    size: Dp = 18.dp,
    strokeWidth: Dp = 1.4.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = strokeWidth.toPx()
        drawLine(color, Offset(w * 0.12f, h * 0.24f), Offset(w * 0.88f, h * 0.24f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.12f, h * 0.48f), Offset(w * 0.68f, h * 0.48f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.12f, h * 0.72f), Offset(w * 0.50f, h * 0.72f), strokeWidth = sw, cap = StrokeCap.Round)
        val tri = Path().apply {
            moveTo(w * 0.64f, h * 0.58f)
            lineTo(w * 0.90f, h * 0.74f)
            lineTo(w * 0.64f, h * 0.90f)
            close()
        }
        drawPath(tri, color = color, style = Stroke(width = sw * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun RhineArrowRightIcon(
    color: Color,
    size: Dp = 18.dp,
    strokeWidth: Dp = 1.4.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = strokeWidth.toPx()
        drawLine(color, Offset(w * 0.14f, h * 0.50f), Offset(w * 0.84f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.58f, h * 0.24f), Offset(w * 0.86f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.58f, h * 0.76f), Offset(w * 0.86f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

/**
 * 列表循环 / 单曲循环：上下两条反向箭头（24 网格）。
 * 详情页与歌词页共用同一份画法，避免两处各画各的导致图标不一致。
 */
@Composable
fun RhineRepeatIcon(
    color: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val k = this.size.width / 24f
        val path = Path().apply {
            moveTo(3f * k, 7f * k)
            lineTo(19f * k, 7f * k)
            lineTo(15f * k, 3f * k)
            moveTo(19f * k, 7f * k)
            lineTo(19f * k, 11f * k)
            moveTo(21f * k, 17f * k)
            lineTo(5f * k, 17f * k)
            lineTo(9f * k, 21f * k)
            moveTo(5f * k, 17f * k)
            lineTo(5f * k, 13f * k)
        }
        drawPath(path, color = color, style = Stroke(width = 1.5f * k, cap = StrokeCap.Butt, join = StrokeJoin.Miter))
    }
}

/** 随机播放：两条交叉箭头（24 网格）。详情页与歌词页共用。 */
@Composable
fun RhineShuffleIcon(
    color: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val k = this.size.width / 24f
        val path = Path().apply {
            moveTo(3f * k, 5f * k)
            lineTo(6f * k, 5f * k)
            cubicTo(10f * k, 5f * k, 14f * k, 19f * k, 18f * k, 19f * k)
            lineTo(22f * k, 19f * k)
            lineTo(18f * k, 15f * k)
            moveTo(22f * k, 19f * k)
            lineTo(18f * k, 23f * k)
            moveTo(3f * k, 19f * k)
            lineTo(6f * k, 19f * k)
            cubicTo(10f * k, 19f * k, 14f * k, 5f * k, 18f * k, 5f * k)
            lineTo(22f * k, 5f * k)
            lineTo(18f * k, 1f * k)
            moveTo(22f * k, 5f * k)
            lineTo(18f * k, 9f * k)
        }
        drawPath(path, color = color, style = Stroke(width = 1.5f * k, cap = StrokeCap.Butt, join = StrokeJoin.Miter))
    }
}

@Composable
fun RhineCloseIcon(
    color: Color,
    size: Dp = 18.dp,
    strokeWidth: Dp = 1.6.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = strokeWidth.toPx()
        drawLine(color, Offset(w * 0.20f, h * 0.20f), Offset(w * 0.80f, h * 0.80f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.80f, h * 0.20f), Offset(w * 0.20f, h * 0.80f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun DetailTransportRings(
    isPlaying: Boolean,
    colors: RhineColors,
    onClick: () -> Unit,
    speedScale: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "detailOrbit")
    val angle by transition.animateFloat(
        initialValue = -90f,
        targetValue = 270f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (4200f / speedScale.coerceIn(0.1f, 4f)).toInt(),
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "detailOrbitAngle",
    )
    val effectiveAngle = if (isPlaying) angle else -90f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(84.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val outerR = 40.dp.toPx()
            val orbitR = 34.dp.toPx()
            val innerR = 28.dp.toPx()

            drawCircle(
                color = colors.ink.copy(alpha = 0.20f),
                radius = outerR,
                center = c,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = colors.ink.copy(alpha = 0.36f),
                radius = orbitR,
                center = c,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = colors.ink,
                radius = innerR,
                center = c,
                style = Fill,
            )

            val rad = effectiveAngle * (PI.toFloat() / 180f)
            val dotPos = Offset(
                x = c.x + cos(rad) * orbitR,
                y = c.y + sin(rad) * orbitR,
            )
            drawCircle(
                color = colors.amber,
                radius = 2.8.dp.toPx(),
                center = dotPos,
            )
        }
        if (isPlaying) {
            RhinePauseIcon(color = colors.paper, size = 18.dp, barWidth = 2.5.dp)
        } else {
            RhineTriangleIcon(color = colors.paper, filled = true, size = 18.dp)
        }
    }
}
