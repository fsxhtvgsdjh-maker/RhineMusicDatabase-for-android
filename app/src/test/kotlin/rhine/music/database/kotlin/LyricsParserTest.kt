package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.KugouApiClient
import rhine.music.database.kotlin.protocol.LyricDocument
import rhine.music.database.kotlin.protocol.LyricLine
import rhine.music.database.kotlin.protocol.LyricsParser
import rhine.music.database.kotlin.ui.charHighlightFraction
import rhine.music.database.kotlin.ui.synthesizeFallbackWords
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater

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

    @Test
    fun parseKrcConvertsRelativeWordOffsetsToAbsoluteMs() {
        val raw = "[36160,2986]<0,406,0>童<406,507,0>年<913,406,0>的<1319,861,0>荡"
        val lines = LyricsParser.parseKrc(raw)
        assertEquals(1, lines.size)
        assertEquals(36_160L, lines[0].timeMs)
        assertEquals("童年的荡", lines[0].text)
        assertEquals(4, lines[0].words.size)
        assertEquals(36_160L, lines[0].words[0].startMs)
        assertEquals(36_566L, lines[0].words[0].endMs)
        assertEquals(36_566L, lines[0].words[1].startMs)
        assertEquals(37_073L, lines[0].words[1].endMs)
        assertEquals(37_479L, lines[0].words[3].startMs)
        assertEquals(38_340L, lines[0].words[3].endMs)
    }

    @Test
    fun parseYrcTrimsLineAndWordsConsistently() {
        val raw = "[1000,2000](1000,200,0)  你(1200,300,0)好  "
        val lines = LyricsParser.parseYrc(raw)
        assertEquals(1, lines.size)
        assertEquals("你好", lines[0].text)
        assertEquals(lines[0].text, lines[0].words.joinToString("") { it.text })
    }

    @Test
    fun decodeKrcPayloadDecryptsKrc1XorAndZlib() {
        val key = intArrayOf(64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, 206, 210, 110, 105)
        val plain = "[1000,1200]<0,400,0>你<400,800,0>好\n".toByteArray(Charsets.UTF_8)
        val deflater = Deflater()
        deflater.setInput(plain)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(256)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n == 0) break
            out.write(buf, 0, n)
        }
        deflater.end()
        val compressed = out.toByteArray()
        val payload = ByteArray(4 + compressed.size)
        payload[0] = 'k'.code.toByte()
        payload[1] = 'r'.code.toByte()
        payload[2] = 'c'.code.toByte()
        payload[3] = '1'.code.toByte()
        for (i in compressed.indices) {
            payload[4 + i] = (compressed[i].toInt() xor key[i % key.size]).toByte()
        }
        val decoded = KugouApiClient.decodeKrcPayload(Base64.getEncoder().encodeToString(payload))
        assertTrue(decoded.contains("<0,400,0>你"))
        val parsed = LyricsParser.parseKrc(decoded)
        assertEquals(1, parsed.size)
        assertEquals(1000L, parsed[0].words[0].startMs)
        assertEquals(1400L, parsed[0].words[1].startMs)
    }

    @Test
    fun synthesizeFallbackWordsAndCharFractionProduceSmoothSweep() {
        val line = LyricLine(timeMs = 10_000L, text = "你好 Hello", endMs = 14_000L)
        val words = synthesizeFallbackWords(line)
        assertTrue(words.isNotEmpty())
        assertEquals(line.text, words.joinToString("") { it.text })
        assertEquals(10_000L, words.first().startMs)
        assertTrue(words.last().endMs <= 14_000L)
        assertEquals(0f, charHighlightFraction(9_900L, 10_000L, 10_400L, 0, 2), 0.001f)
        assertEquals(0.5f, charHighlightFraction(10_100L, 10_000L, 10_400L, 0, 2), 0.001f)
        assertEquals(1f, charHighlightFraction(10_250L, 10_000L, 10_400L, 0, 2), 0.001f)
        assertEquals(0.25f, charHighlightFraction(10_250L, 10_000L, 10_400L, 1, 2), 0.001f)
        assertEquals(1f, charHighlightFraction(10_000L, 10_000L, 10_000L, 0, 1), 0.001f)
    }

    @Test
    fun parseQrcKeepsTrailingTextAfterLastMarker() {
        val raw = "[1000,2000]你(1000,1400)好(1400,1800)啊！"
        val lines = LyricsParser.parseQrc(raw)
        assertEquals(1, lines.size)
        assertEquals("你好啊！", lines[0].text)
        assertEquals("你好啊！", lines[0].words.joinToString("") { it.text })
        assertEquals(1800L, lines[0].words.last().startMs)
        assertEquals(3000L, lines[0].words.last().endMs)
    }

    @Test
    fun parseKrcDistinguishesRelativeAndAbsoluteWordOffsets() {
        val relative = "[5000,1500]<500,400,0>起<900,500,0>飞"
        val parsed = LyricsParser.parseKrc(relative)
        assertEquals(5500L, parsed[0].words[0].startMs)
        assertEquals(6400L, parsed[0].words[1].endMs)

        val zeroOffsetRelative = "[2000,1000]<0,500,0>你<500,500,0>好"
        val parsedZero = LyricsParser.parseKrc(zeroOffsetRelative)
        assertEquals(2000L, parsedZero[0].words[0].startMs)
        assertEquals(3000L, parsedZero[0].words[1].endMs)

        val absolute = "[1200,800]<1300,300,0>起<1600,400,0>飞"
        val absLines = LyricsParser.parseKrc(absolute)
        assertEquals(1300L, absLines[0].words[0].startMs)
        assertEquals(2000L, absLines[0].words[1].endMs)
    }

    @Test
    fun attachTranslationsConsumesEachTranslationAtMostOnce() {
        val main = "[00:01.00]第一句\n[00:01.20]第二句\n[00:02.00]第三句"
        val translation = "[00:01.10]OnlyFirst\n[00:02.00]Third"
        val doc = LyricsParser.parse(raw = main, translationRaw = translation)
        assertEquals("OnlyFirst", doc.lines[0].translation)
        assertEquals("", doc.lines[1].translation)
        assertEquals("Third", doc.lines[2].translation)
    }
}
