package rhine.music.database.kotlin.ui

/**
 * 资料库栏位落点规则。
 *
 * 载入歌单后回到资料库，页面应停在「我的歌单」栏并高亮它：
 * 这一栏只在第 2 栏选了「我的歌单」时才可见（见 [buildArchiveTabs]）。
 * 没有这一栏时，只有「搜索结果」栏会被歌单内容顶掉，才需要换栏；
 * 其余情况留在原栏，避免播放队列之类的操作把用户踢到别的栏。
 */
fun archiveSlotAfterPlaylistLoad(
    tabs: List<ArchiveTabSlot>,
    current: ArchiveSlotKey,
    searchSlotIsResults: Boolean,
): ArchiveSlotKey {
    tabs.firstOrNull { it.dataSource == "my_playlists" }?.let { return it.key }
    if (current == ArchiveSlotKey.SEARCH && searchSlotIsResults) {
        return tabs.firstOrNull { it.key != ArchiveSlotKey.SEARCH }?.key ?: current
    }
    return current
}
