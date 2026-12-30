package rhine.music.database.kotlin.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import rhine.music.database.kotlin.protocol.MusicPlatform

enum class PlaylistNameEditMode { CREATE, RENAME }

const val MAX_PLAYLIST_NAME_CODEPOINTS = 40

/**
 * 按 Unicode 码点安全截断字符串，避免横竖屏旋转或输入 emoji 时截断代理对（surrogate pair）。
 */
fun trimToCodePoints(input: String, maxCodePoints: Int = MAX_PLAYLIST_NAME_CODEPOINTS): String {
    if (maxCodePoints <= 0 || input.isEmpty()) return ""
    val count = input.codePointCount(0, input.length)
    if (count <= maxCodePoints) return input
    val endIndex = input.offsetByCodePoints(0, maxCodePoints)
    return input.substring(0, endIndex)
}

fun countCodePoints(input: String): Int =
    if (input.isEmpty()) 0 else input.codePointCount(0, input.length)

/**
 * 莱茵生命竖屏歌单名称编辑页（对齐上游 b6fd940）：
 *  - 独立全屏页支持新建 / 重命名，适配软键盘 `imePadding()` 防止遮挡按钮或引发循环重排；
 *  - 校验真实异步写入回执（`Result<Unit>`）：成功才关闭，失败保留输入并就地提示原因。
 */
@Composable
fun PlaylistNameEditorOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    mode: PlaylistNameEditMode,
    platform: MusicPlatform,
    initialName: String = "",
    onSubmit: suspend (String) -> Result<Unit>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember(mode, initialName) { mutableStateOf(trimToCodePoints(initialName)) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    val trimmed = text.trim()
    val codePoints = countCodePoints(text)
    val unchanged = mode == PlaylistNameEditMode.RENAME && trimmed == initialName.trim()
    val canSubmit = trimmed.isNotEmpty() && !unchanged && !isSubmitting

    BackHandler(enabled = !isSubmitting, onBack = onClose)

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (colors.isGlass) Modifier.glassBackdrop(colors) else Modifier.background(colors.paper))
            .rhineStatusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (mode == PlaylistNameEditMode.CREATE) "CREATE PLAYLIST / 新建歌单" else "RENAME PLAYLIST / 重命名歌单",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.6.sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (mode == PlaylistNameEditMode.CREATE) "新建歌单" else "编辑歌单名称",
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 22.sp,
                )
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        enabled = !isSubmitting,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RhineCloseIcon(color = colors.ink, size = 18.dp)
            }
        }

        Text(
            text = "目标音源：${platform.displayName}",
            color = colors.muted,
            fontFamily = fonts.regular,
            fontSize = 11.sp,
        )

        Spacer(Modifier.height(18.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .glassCard(colors, cornerRadius = 14.dp, opacity = 0.58f, selected = errorMessage.isNotBlank())
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            if (text.isEmpty()) {
                Text(
                    text = "输入歌单名称（最多 $MAX_PLAYLIST_NAME_CODEPOINTS 字）",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 14.sp,
                )
            }
            BasicTextField(
                value = text,
                onValueChange = { next ->
                    text = trimToCodePoints(next.replace("\n", ""))
                    if (errorMessage.isNotBlank()) errorMessage = ""
                },
                enabled = !isSubmitting,
                singleLine = true,
                textStyle = TextStyle(
                    color = colors.ink,
                    fontFamily = fonts.demibold,
                    fontSize = 15.sp,
                ),
                cursorBrush = SolidColor(colors.amber),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (errorMessage.isNotBlank()) errorMessage else if (unchanged) "名称未变化" else "将同步至账号并校验写入回执",
                color = if (errorMessage.isNotBlank()) colors.amber else colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.5.sp,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "$codePoints / $MAX_PLAYLIST_NAME_CODEPOINTS",
                color = if (codePoints >= MAX_PLAYLIST_NAME_CODEPOINTS) colors.amber else colors.muted,
                fontFamily = fonts.regular,
                fontSize = 10.sp,
            )
        }

        Spacer(Modifier.weight(1f))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .glassCard(colors, cornerRadius = 12.dp, opacity = 0.52f)
                    .clickable(enabled = !isSubmitting, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "取消",
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 14.sp,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1.6f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (canSubmit) colors.amber else colors.raised,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable(enabled = canSubmit) {
                        isSubmitting = true
                        errorMessage = ""
                        scope.launch {
                            val result = onSubmit(trimmed)
                            isSubmitting = false
                            result.onSuccess {
                                onClose()
                            }.onFailure { err ->
                                errorMessage = err.message?.ifBlank { "保存失败，请稍后重试" } ?: "保存失败，请稍后重试"
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when {
                        isSubmitting -> "正在写入…"
                        mode == PlaylistNameEditMode.CREATE -> "创建歌单"
                        else -> "保存名称"
                    },
                    color = if (canSubmit) colors.paper else colors.muted,
                    fontFamily = fonts.bold,
                    fontSize = 14.sp,
                )
            }
        }
    }
}
