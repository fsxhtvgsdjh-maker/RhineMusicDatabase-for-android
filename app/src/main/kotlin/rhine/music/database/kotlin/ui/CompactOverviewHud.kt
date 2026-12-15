package rhine.music.database.kotlin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.scene3d.OverviewUiState

/**
 * 竖屏「选择专辑」俯瞰页（对齐上游紧凑端 ResponsiveHudPages 的 overview 列表页）。
 * 背景保留 3D 俯瞰场景，上方是标题与返回按钮，下方是 4 槽位滚动列表（选中槽固定第二行）。
 */
@Composable
fun CompactOverviewHud(
    colors: RhineColors,
    fonts: RhineFonts,
    controller: OpticalSceneController,
    onCancel: () -> Unit,
    onConfirm: (String, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var ui by remember { mutableStateOf<OverviewUiState?>(null) }
    LaunchedEffect(controller) {
        while (true) {
            ui = controller.overviewUiState()
            withFrameNanos { }
        }
    }
    val state = ui ?: return
    fun confirmSelection() {
        val result = controller.confirmOverview()
        if (result != null) onConfirm(result.columnKey, result.trackIndex) else onCancel()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .background(
                    Brush.verticalGradient(
                        0f to colors.paper.copy(alpha = 0.92f),
                        0.72f to colors.paper.copy(alpha = 0.56f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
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
                            fontSize = 20.sp,
                            letterSpacing = 0.8.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "MUSIC ARCHIVE / 音乐资料库",
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 9.sp,
                            letterSpacing = 0.5.sp,
                        )
                    }
                    Text(
                        text = "AUDIO TERMINAL / RL–004",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 9.sp,
                        letterSpacing = 0.4.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.7.dp)
                        .background(colors.line),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "选择专辑",
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 23.sp,
                        letterSpacing = 0.5.sp,
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(width = 46.dp, height = 30.dp)
                            .background(colors.ink)
                            .clickable(onClick = onCancel),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "返回",
                            color = colors.paper,
                            fontFamily = fonts.demibold,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
                if (state.selectedKey == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "没有符合条件的收藏",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // 4 槽位列表（对齐上游 ResponsiveHudPages：48 行高、选中槽固定第二行、歌单行带「▶ 全部」）。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.22f to colors.paper.copy(alpha = 0.55f),
                            0.68f to colors.paper.copy(alpha = 0.88f),
                            1.00f to colors.paper.copy(alpha = 0.96f),
                        ),
                    )
                    .padding(top = 4.dp, bottom = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(0.7.dp)
                        .background(colors.ink.copy(alpha = 0.80f)),
                )
                Spacer(Modifier.height(3.dp))

                val selectedIndex = state.columns.indexOfFirst { it.selected }
                val density = LocalDensity.current
                val rowHeight = 48.dp
                val stepPx = with(density) { rowHeight.toPx() }
                var dragAccum by remember { mutableFloatStateOf(0f) }
                val scrollState = rememberScrollableState { delta ->
                    dragAccum += delta
                    val steps = (dragAccum / stepPx).toInt()
                    if (steps != 0) {
                        controller.stepOverview(-steps)
                        dragAccum -= steps * stepPx
                    }
                    delta
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(rowHeight * 4)
                        .scrollable(scrollState, Orientation.Vertical),
                ) {
                    val list = state.columns
                    if (list.isEmpty()) {
                        Text(
                            text = "暂无专辑或歌单",
                            color = colors.muted,
                            fontFamily = fonts.demibold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 16.dp, horizontal = 3.dp),
                        )
                    } else if (selectedIndex >= 0) {
                        Box(
                            modifier = Modifier
                                .offset(y = rowHeight)
                                .fillMaxWidth()
                                .height(rowHeight)
                                .background(colors.amber.copy(alpha = 0.14f)),
                        )
                        Box(
                            modifier = Modifier
                                .offset(y = rowHeight)
                                .width(2.dp)
                                .height(rowHeight)
                                .background(colors.amber),
                        )
                        for (slot in 0..3) {
                            val row = selectedIndex - 1 + slot
                            val item = list.getOrNull(row) ?: continue
                            val active = item.selected
                            Row(
                                modifier = Modifier
                                    .offset(y = rowHeight * slot)
                                    .fillMaxWidth()
                                    .height(rowHeight)
                                    .clickable {
                                        if (!active) controller.selectOverviewColumn(item.key)
                                        confirmSelection()
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Spacer(Modifier.width(if (active) 11.dp else 13.dp))
                                Text(
                                    text = "%02d".format(row + 1),
                                    color = colors.muted.copy(alpha = if (active) 1f else 0.8f),
                                    fontFamily = fonts.regular,
                                    fontSize = 8.sp,
                                    modifier = Modifier.width(24.dp),
                                    maxLines = 1,
                                )
                                Text(
                                    text = item.title,
                                    color = if (active) colors.ink else colors.ink.copy(alpha = 0.55f),
                                    fontFamily = if (active) fonts.demibold else fonts.regular,
                                    fontSize = if (active) 18.sp else 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!item.isAlbum) {
                                    // 上游歌单行尾的快捷播放入口（专辑行走整行确认）。
                                    Text(
                                        text = "▶ 全部",
                                        color = if (active) colors.ink else colors.muted,
                                        fontFamily = fonts.regular,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .clickable {
                                                if (!active) controller.selectOverviewColumn(item.key)
                                                confirmSelection()
                                            }
                                            .padding(start = 8.dp),
                                    )
                                } else {
                                    Spacer(Modifier.width(6.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
