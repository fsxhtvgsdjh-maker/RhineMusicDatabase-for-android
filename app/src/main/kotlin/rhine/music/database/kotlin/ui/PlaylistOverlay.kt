package rhine.music.database.kotlin.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary

/**
 * 莱茵生命竖屏歌单选择浮层：新建歌单输入行 + 我的歌单列表。
 */
@Composable
fun PlaylistPickerOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    trackTitle: String,
    playlists: List<MusicPlaylistSummary>,
    isBusy: Boolean,
    onSelect: (MusicPlaylistSummary) -> Unit,
    onCreate: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (colors.isGlass) Modifier.glassBackdrop(colors) else Modifier.background(colors.paper.copy(alpha = 0.96f)))
            .rhineStatusBarsPadding()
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
                    text = "ADD TO PLAYLIST / 添加到歌单",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.6.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "添加到歌单",
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 20.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = trackTitle.ifBlank { "未选择曲目" },
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            PlaylistCreateRow(colors = colors, fonts = fonts, isBusy = isBusy, onCreate = onCreate)
        }

        Spacer(Modifier.height(10.dp))

        if (isBusy) {
            Text(
                text = "正在处理…",
                color = colors.amber,
                fontFamily = fonts.regular,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            if (playlists.isEmpty()) {
                item {
                    Text(
                        text = "还没有歌单，先创建一个",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
            }
            itemsIndexed(playlists) { _, playlist ->
                PlaylistPickRow(
                    colors = colors,
                    fonts = fonts,
                    playlist = playlist,
                    onSelect = { onSelect(playlist) },
                )
            }
        }
    }
}

/**
 * 莱茵生命竖屏歌单管理浮层：新建 / 打开 / 重命名（行内编辑）/ 删除（两步确认）。
 */
@Composable
fun PlaylistManagerOverlay(
    colors: RhineColors,
    fonts: RhineFonts,
    playlists: List<MusicPlaylistSummary>,
    isBusy: Boolean,
    onOpen: (MusicPlaylistSummary) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (MusicPlaylistSummary, String) -> Unit,
    onDelete: (MusicPlaylistSummary) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingKey by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingKey by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (colors.isGlass) Modifier.glassBackdrop(colors) else Modifier.background(colors.paper.copy(alpha = 0.96f)))
            .rhineStatusBarsPadding()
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
                    text = "MY PLAYLIST / 我的歌单",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 9.sp,
                    letterSpacing = 0.6.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "我的歌单",
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 20.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "共 ${playlists.size} 个歌单",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 11.sp,
                )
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

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            PlaylistCreateRow(colors = colors, fonts = fonts, isBusy = isBusy, onCreate = onCreate)
        }

        Spacer(Modifier.height(10.dp))

        if (isBusy) {
            Text(
                text = "正在处理…",
                color = colors.amber,
                fontFamily = fonts.regular,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            if (playlists.isEmpty()) {
                item {
                    Text(
                        text = "还没有歌单，先创建一个",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
            }
            itemsIndexed(playlists) { index, playlist ->
                val key = "${playlist.id}#${index}"
                PlaylistManageRow(
                    colors = colors,
                    fonts = fonts,
                    playlist = playlist,
                    isEditing = editingKey == key,
                    renameText = renameText,
                    isDeleting = deletingKey == key,
                    onOpen = { onOpen(playlist) },
                    onStartRename = {
                        renameText = playlist.title
                        editingKey = key
                        deletingKey = null
                    },
                    onRenameTextChange = { renameText = it },
                    onCommitRename = {
                        val newName = renameText.trim()
                        if (newName.isNotEmpty() && newName != playlist.title) {
                            onRename(playlist, newName)
                        }
                        editingKey = null
                    },
                    onCancelRename = { editingKey = null },
                    onStartDelete = {
                        deletingKey = key
                        editingKey = null
                    },
                    onConfirmDelete = {
                        onDelete(playlist)
                        deletingKey = null
                    },
                    onCancelDelete = { deletingKey = null },
                )
            }
        }
    }
}

@Composable
private fun PlaylistCreateRow(
    colors: RhineColors,
    fonts: RhineFonts,
    isBusy: Boolean,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val trimmed = name.trim()
    val canCreate = trimmed.isNotEmpty() && !isBusy

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassCard(colors, cornerRadius = 12.dp, opacity = 0.56f)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (name.isEmpty()) {
                Text(
                    text = "新歌单名称",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 12.5.sp,
                )
            }
            BasicTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                textStyle = TextStyle(
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 13.sp,
                ),
                cursorBrush = SolidColor(colors.amber),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.width(10.dp))
        val createShape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .clip(createShape)
                .background(if (canCreate) colors.amber else colors.raised, createShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        if (canCreate) {
                            onCreate(trimmed)
                            name = ""
                        }
                    },
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(
                text = "创建",
                color = if (canCreate) colors.paper else colors.muted,
                fontFamily = fonts.bold,
                fontSize = 11.5.sp,
            )
        }
    }
}

@Composable
private fun PlaylistPickRow(
    colors: RhineColors,
    fonts: RhineFonts,
    playlist: MusicPlaylistSummary,
    onSelect: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.title.ifBlank { "未命名歌单" },
                    color = colors.ink,
                    fontFamily = fonts.bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${playlist.creator.ifBlank { playlist.platform.displayName }} · ${playlist.trackCount} 首",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            RhineArrowRightIcon(color = colors.muted, size = 14.dp)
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
private fun PlaylistManageRow(
    colors: RhineColors,
    fonts: RhineFonts,
    playlist: MusicPlaylistSummary,
    isEditing: Boolean,
    renameText: String,
    isDeleting: Boolean,
    onOpen: () -> Unit,
    onStartRename: () -> Unit,
    onRenameTextChange: (String) -> Unit,
    onCommitRename: () -> Unit,
    onCancelRename: () -> Unit,
    onStartDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
) {
    val trimmed = renameText.trim()
    val canSave = trimmed.isNotEmpty() && trimmed != playlist.title

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    ) {
        if (isEditing) {
            val renameShape = RoundedCornerShape(8.dp)
            BasicTextField(
                value = renameText,
                onValueChange = onRenameTextChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 13.sp,
                ),
                cursorBrush = SolidColor(colors.amber),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(renameShape)
                    .background(colors.raised, renameShape)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "保存",
                    color = if (canSave) colors.amber else colors.muted,
                    fontFamily = fonts.bold,
                    fontSize = 11.5.sp,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { if (canSave) onCommitRename() },
                        )
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "取消",
                    color = colors.muted,
                    fontFamily = fonts.regular,
                    fontSize = 11.5.sp,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onCancelRename,
                        )
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpen,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.title.ifBlank { "未命名歌单" },
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${playlist.creator.ifBlank { playlist.platform.displayName }} · ${playlist.trackCount} 首",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                when {
                    isDeleting -> {
                        Text(
                            text = if (playlist.subscribed) "确认取消收藏？" else "确认删除？",
                            color = colors.amber,
                            fontFamily = fonts.bold,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onConfirmDelete,
                                )
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "取消",
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onCancelDelete,
                                )
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                    playlist.subscribed -> Text(
                        text = "取消收藏",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onStartDelete,
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                    playlist.special -> Text(
                        text = "系统歌单",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                    else -> {
                        Text(
                            text = "重命名",
                            color = colors.amber,
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onStartRename,
                                )
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "删除",
                            color = colors.muted,
                            fontFamily = fonts.regular,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onStartDelete,
                                )
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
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
