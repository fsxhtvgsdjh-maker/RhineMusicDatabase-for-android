package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.LyricDocument
import rhine.music.database.kotlin.protocol.LyricsParser

/**
 * 歌词解析器单元测试（不触网）。
 * LRC / YRC / KRC / QRC 四种格式 + 翻译匹配 + 时间轴平移。
 */
class LyricsParserTest {

    @Test
    fun parseLrcKeepsMultipleTagsPerLineAndSortsByTime() {
        val raw = """
            [ti:心动一半]
            [ar:周杰伦]
            [offset:+300]
            [00:12.50]第一句歌词
            [01:02.100][00:25.25]副歌重复句
            这一行没有时间标签
            [00:30]第三句歌词
        """.trimIndent()
        val lines = LyricsParser.parseLrc(raw)
        assertEquals(4, lines.size)
        assertEquals(12_500L, lines[0].timeMs)
        assertEquals("第一句歌词", lines[0].text)
        assertEquals(25_250L, lines[1].timeMs)
        assertEquals("副歌重复句", lines[1].text)
        assertEquals(30_000L, lines[2].timeMs)
        assertEquals(62_100L, lines[3].timeMs)
        // 行结束时间取下一行的时间戳
        assertEquals(25_250L, lines[0].endMs)
        assertEquals(30_000L, lines[1].endMs)
        assertEquals(0L, lines[3].endMs)
    }

    @Test
    fun parseLrcAcceptsOneToThreeDigitFractions() {
        assertEquals(12_000L, LyricsParser.parseLrc("[00:12]x")[0].timeMs)
        assertEquals(12_500L, LyricsParser.parseLrc("[00:12.5]x")[0].timeMs)
        assertEquals(12_500L, LyricsParser.parseLrc("[00:12.50]x")[0].timeMs)
        assertEquals(12_500L, LyricsParser.parseLrc("[00:12.500]x")[0].timeMs)
        assertEquals(1_234_000L, LyricsParser.parseLrc("[20:34]x")[0].timeMs)
        assertEquals(0, LyricsParser.parseLrc("[ti:只有元信息]").size)
    }

    @Test
    fun parseYrcReadsWordTimingsAndSkipsJsonMetadata() {
        // 真实网易云 yrc 响应片段（已脱敏）
        val raw = """
            {"t":0,"c":[{"tx":"作词"}]}
            [0,0](0,0,0) 作词 : 唐恬
            [4890,6250](4890,270,0)曲(5160,270,0)版(5430,270,0)编(5700,270,0)曲
        """.trimIndent()
        val lines = LyricsParser.parseYrc(raw)
        assertEquals(2, lines.size)
        assertEquals(0L, lines[0].timeMs)
        assertEquals("作词 : 唐恬", lines[0].text)
        assertEquals(4890L, lines[1].timeMs)
        assertEquals(4890L + 6250L, lines[1].endMs)
        assertEquals("曲版编曲", lines[1].text)
        assertEquals(4, lines[1].words.size)
        assertEquals(4890L, lines[1].words[0].startMs)
        assertEquals(5160L, lines[1].words[0].endMs)
        assertEquals("曲", lines[1].words[0].text)
        assertEquals(5430L, lines[1].words[2].startMs)
    }

    @Test
    fun parseKrcReadsAngleBracketWordTimings() {
        val raw = "[1000,2000]<1000,500,0>Hello<1500,500,0>World"
        val lines = LyricsParser.parseKrc(raw)
        assertEquals(1, lines.size)
        assertEquals(1000L, lines[0].timeMs)
        assertEquals(3000L, lines[0].endMs)
        assertEquals("HelloWorld", lines[0].text)
        assertEquals(2, lines[0].words.size)
        assertEquals(1000L, lines[0].words[0].startMs)
        assertEquals(1500L, lines[0].words[0].endMs)
        assertEquals(1500L, lines[0].words[1].startMs)
        assertEquals(2000L, lines[0].words[1].endMs)
    }

    @Test
    fun parseQrcUsesMillisecondWordBounds() {
        // QQ QRC：时间单位为毫秒，括号内为 (字起始, 字结束)
        val raw = "[1000,2000]Hello(1000,1500)World(1500,3000)"
        val lines = LyricsParser.parseQrc(raw)
        assertEquals(1, lines.size)
        assertEquals(1000L, lines[0].timeMs)
        assertEquals(3000L, lines[0].endMs)
        assertEquals("HelloWorld", lines[0].text)
        assertEquals(2, lines[0].words.size)
        assertEquals(1000L, lines[0].words[0].startMs)
        assertEquals(1500L, lines[0].words[0].endMs)
        assertEquals(1500L, lines[0].words[1].startMs)
        assertEquals(3000L, lines[0].words[1].endMs)
    }

    @Test
    fun parseAttachesTranslationByNearestTimestamp() {
        val main = "[00:01.00]第一句\n[00:02.00]第二句\n[00:03.00]第三句"
        val translation = "[00:01.20]First\n[00:02.10]Second"
        val document = LyricsParser.parse(raw = main, translationRaw = translation)
        assertTrue(document.hasTranslation)
        assertEquals(3, document.lines.size)
        assertEquals("First", document.lines[0].translation)
        assertEquals("Second", document.lines[1].translation)
        assertEquals("", document.lines[2].translation)
    }

    @Test
    fun parseFallsBackToIndexMatchingWhenSizesMatch() {
        val main = "[00:01.00]第一句\n[00:02.00]第二句"
        val translation = "[00:30.00]First\n[00:31.00]Second"
        val document = LyricsParser.parse(raw = main, translationRaw = translation)
        assertEquals("First", document.lines[0].translation)
        assertEquals("Second", document.lines[1].translation)
    }

    @Test
    fun parseUsesKaraokeTimelineWhenAvailable() {
        val lrc = "[00:01.00]第一句"
        val karaoke = "[1000,2000]<1000,500,0>第一<1500,500,0>句"
        val document = LyricsParser.parse(raw = lrc, karaokeRaw = karaoke)
        assertEquals(1, document.lines.size)
        assertTrue(document.hasWordTiming)
        assertFalse(document.hasTranslation)
        assertEquals(1000L, document.lines[0].timeMs)
        assertEquals(3000L, document.lines[0].endMs)
        assertEquals(2, document.lines[0].words.size)
        assertEquals(lrc, document.raw)
        assertEquals(karaoke, document.karaokeRaw)
    }

    @Test
    fun parseDropsLinesWithBlankText() {
        val document = LyricsParser.parse(raw = "[00:01.00]\n[00:02.00]有效")
        assertEquals(1, document.lines.size)
        assertEquals("有效", document.lines[0].text)
    }

    @Test
    fun withOffsetShiftsLinesAndWordsAndClampsAtZero() {
        val document = LyricsParser.parse(
            raw = "[00:01.00]第一句",
            karaokeRaw = "[1000,2000]<1000,500,0>第一<1500,500,0>句",
        )
        val shifted = document.withOffset(500L)
        assertEquals(1500L, shifted.lines[0].timeMs)
        assertEquals(3500L, shifted.lines[0].endMs)
        assertEquals(1500L, shifted.lines[0].words[0].startMs)
        assertEquals(2000L, shifted.lines[0].words[0].endMs)
        assertEquals(2000L, shifted.lines[0].words[1].startMs)
        assertEquals(2500L, shifted.lines[0].words[1].endMs)

        // 偏移为 0 时返回自身
        assertSame(document, document.withOffset(0L))

        // 负偏移不会小于 0
        val negative = document.withOffset(-5000L)
        assertEquals(0L, negative.lines[0].timeMs)
        assertEquals(0L, negative.lines[0].words[0].startMs)
        assertEquals(0L, negative.lines[0].words[0].endMs)
    }

    @Test
    fun emptyDocumentHasNoLines() {
        assertEquals(0, LyricDocument.EMPTY.lines.size)
        assertFalse(LyricDocument.EMPTY.hasTranslation)
        assertFalse(LyricDocument.EMPTY.hasWordTiming)
    }
}
