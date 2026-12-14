package rhine.music.database.kotlin.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 搜索结果行的操作图标：与心形（DiscoverHeartIcon）同一套 24 单位折线路径、
 * 同样的 Butt / Miter 描边，保证四个图标观感一致。
 */
private const val ICON_GRID = 24f

/** 缓存：未缓存是下载箭头 + 托盘，已缓存是对勾。 */
@Composable
fun SearchCacheIcon(
    color: Color,
    cached: Boolean,
    size: Dp,
    strokeWidth: Dp = 1.4.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val k = this.size.width / ICON_GRID
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Miter)
        if (cached) {
            val check = Path().apply {
                moveTo(4f * k, 12f * k)
                lineTo(10f * k, 18f * k)
                lineTo(20f * k, 5f * k)
            }
            drawPath(check, color = color, style = stroke)
            return@Canvas
        }
        val arrow = Path().apply {
            moveTo(12f * k, 3f * k)
            lineTo(12f * k, 15f * k)
            moveTo(7f * k, 10f * k)
            lineTo(12f * k, 15f * k)
            lineTo(17f * k, 10f * k)
        }
        drawPath(arrow, color = color, style = stroke)
        val tray = Path().apply {
            moveTo(4f * k, 17f * k)
            lineTo(4f * k, 21f * k)
            lineTo(20f * k, 21f * k)
            lineTo(20f * k, 17f * k)
        }
        drawPath(tray, color = color, style = stroke)
    }
}

/** 加入歌单：列表三横 + 右下加号。 */
@Composable
fun SearchPlaylistAddIcon(
    color: Color,
    size: Dp,
    strokeWidth: Dp = 1.4.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val k = this.size.width / ICON_GRID
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Miter)
        val lines = Path().apply {
            moveTo(3f * k, 6f * k)
            lineTo(20f * k, 6f * k)
            moveTo(3f * k, 12f * k)
            lineTo(14f * k, 12f * k)
            moveTo(3f * k, 18f * k)
            lineTo(11f * k, 18f * k)
        }
        drawPath(lines, color = color, style = stroke)
        val plus = Path().apply {
            moveTo(14f * k, 18f * k)
            lineTo(22f * k, 18f * k)
            moveTo(18f * k, 14f * k)
            lineTo(18f * k, 22f * k)
        }
        drawPath(plus, color = color, style = stroke)
    }
}

/** 从歌单移除：列表三横 + 右下减号（与加入歌单图标同一套画法）。 */
@Composable
fun SearchPlaylistRemoveIcon(
    color: Color,
    size: Dp,
    strokeWidth: Dp = 1.4.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val k = this.size.width / ICON_GRID
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Miter)
        val lines = Path().apply {
            moveTo(3f * k, 6f * k)
            lineTo(20f * k, 6f * k)
            moveTo(3f * k, 12f * k)
            lineTo(14f * k, 12f * k)
            moveTo(3f * k, 18f * k)
            lineTo(11f * k, 18f * k)
        }
        drawPath(lines, color = color, style = stroke)
        val minus = Path().apply {
            moveTo(14f * k, 18f * k)
            lineTo(22f * k, 18f * k)
        }
        drawPath(minus, color = color, style = stroke)
    }
}

/** 评论：带尖角的气泡。 */
@Composable
fun SearchCommentIcon(
    color: Color,
    size: Dp,
    strokeWidth: Dp = 1.4.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val k = this.size.width / ICON_GRID
        val bubble = Path().apply {
            moveTo(3f * k, 4f * k)
            lineTo(21f * k, 4f * k)
            lineTo(21f * k, 16f * k)
            lineTo(13f * k, 16f * k)
            lineTo(8f * k, 21f * k)
            lineTo(8f * k, 16f * k)
            lineTo(3f * k, 16f * k)
            close()
        }
        drawPath(
            bubble,
            color = color,
            style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Miter),
        )
    }
}

/** 图标按钮：统一点击区与语义描述，替代原来的文字按钮。 */
@Composable
fun SearchRowIconAction(
    label: String,
    active: Boolean,
    colors: RhineColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit,
) {
    Box(
        modifier = modifier
            .size(28.dp)
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        icon(if (active) colors.amber else colors.muted)
    }
}
