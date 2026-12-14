package rhine.music.database.kotlin.ui

import rhine.music.database.kotlin.protocol.ArchiveSearchSlotMode

/**
 * 资料库栏位落点规则。
 *
 * 载入歌单后回到资料库，停在「当前歌单」栏（资料库第 0 栏）：歌单内容归这一栏，
 * 不再覆盖用户当时停留的那一栏；该栏被隐藏时上层会临时补出它（见 [buildArchiveTabs]）。
 */
fun archiveSlotAfterPlaylistLoad(): ArchiveSlotKey = ArchiveSlotKey.SEARCH

/**
 * 载入歌单时把「搜索结果」栏换成「当前歌单」栏：既然要从资料库看这首歌单，
 * 就不必让用户再去设置里改一次。已设为「隐藏此栏」的保持不变（临时补出，不写回设置）。
 */
fun searchSlotModeOnPlaylistLoad(mode: ArchiveSearchSlotMode): ArchiveSearchSlotMode =
    if (mode == ArchiveSearchSlotMode.SEARCH) ArchiveSearchSlotMode.CURRENT_PLAYLIST else mode
