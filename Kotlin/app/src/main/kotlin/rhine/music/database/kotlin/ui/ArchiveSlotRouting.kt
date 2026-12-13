package rhine.music.database.kotlin.ui

/**
 * 资料库栏位落点规则。
 *
 * 载入歌单后回到资料库，第 2 栏按「我的歌单」呈现（见 [buildArchiveTabs]），
 * 落点就停在这一栏并高亮它；该栏被隐藏时上层会回退到首个可见栏。
 */
fun archiveSlotAfterPlaylistLoad(): ArchiveSlotKey = ArchiveSlotKey.LANE2