package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Test
import rhine.music.database.kotlin.ui.rhineQualityBadge
import rhine.music.database.kotlin.ui.rhineQualityKey
import rhine.music.database.kotlin.ui.rhineQualityTitle

/**
 * 音质标签归一：解析层原始标签 → Qt 音质键 → Qt 的两套显示文案。
 *
 * 参照：Qt/src/ResponsiveLyrics.cpp:11-46（歌词页徽标的 qualityLabel）、
 * Qt/src/ResponsiveHudPages.cpp:248-260（详情页槽位优先用来源的音质描述标题）。
 */
class QualityLabelsTest {
    @Test
    fun neteaseTypeAndBitrateMapToQtKeys() {
        assertEquals("flac", rhineQualityKey("FLAC · 320kbps"))
        assertEquals("exhigh", rhineQualityKey("MP3 · 320kbps"))
        assertEquals("higher", rhineQualityKey("MP3 · 192kbps"))
        assertEquals("standard", rhineQualityKey("MP3 · 128kbps"))
        assertEquals("standard", rhineQualityKey("OUTER MP3"))
        assertEquals("exhigh", rhineQualityKey("NETEASE · 320kbps"))
    }

    @Test
    fun soundQualityLabelsMapToQtKeys() {
        assertEquals("standard", rhineQualityKey("标准音质"))
        assertEquals("exhigh", rhineQualityKey("极高音质"))
        assertEquals("lossless", rhineQualityKey("无损 SQ"))
        assertEquals("hires", rhineQualityKey("Hi-Res"))
    }

    @Test
    fun foreignPlatformTagsPassThrough() {
        assertEquals("", rhineQualityKey("QQ · 128K"))
        assertEquals("QQ · 128K", rhineQualityBadge("QQ · 128K"))
        assertEquals("QQ · 128K", rhineQualityTitle("QQ · 128K"))
        assertEquals("MSR · STEREO", rhineQualityTitle("MSR · STEREO"))
        assertEquals("RESTORED", rhineQualityBadge("RESTORED"))
        assertEquals("LOCAL · PCM", rhineQualityBadge("LOCAL · PCM"))
    }

    @Test
    fun detailSlotUsesProviderDescriptionTitles() {
        // 参考图 qt_01.png：网易云 320k 在详情页显示「极高」。
        assertEquals("极高", rhineQualityTitle("MP3 · 320kbps"))
        assertEquals("无损", rhineQualityTitle("FLAC · 320kbps"))
        assertEquals("标准", rhineQualityTitle("OUTER MP3"))
        assertEquals("Hi-Res", rhineQualityTitle("Hi-Res"))
        assertEquals("较高", rhineQualityTitle("MP3 · 192kbps"))
    }

    @Test
    fun lyricsBadgeMatchesQtQualityLabel() {
        // 参考图 qt_04.png：歌词页徽标显示「高品质」。
        assertEquals("高品质", rhineQualityBadge("MP3 · 320kbps"))
        assertEquals("无损", rhineQualityBadge("FLAC · 320kbps"))
        assertEquals("标准", rhineQualityBadge("OUTER MP3"))
        assertEquals("Hi-Res", rhineQualityBadge("hires"))
        assertEquals("母带", rhineQualityBadge("master"))
        assertEquals("320k", rhineQualityBadge("320k"))
        assertEquals("128k", rhineQualityBadge("128k"))
    }
}
