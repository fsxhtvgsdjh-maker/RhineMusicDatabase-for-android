package rhine.music.database.kotlin.protocol

import kotlin.math.abs

/**
 * 歌词解析器：把 LRC / YRC / KRC / QRC 四种歌词格式统一解析为 [LyricDocument]。
 * 纯函数实现，不依赖任何 Android API，便于单元测试。
 *
 * 支持的格式：
 *  - LRC：标准逐行歌词，可一行多时间标签，容忍 [ti:] / [ar:] / [offset:] 等元信息标签
 *  - YRC：网易云逐字歌词，`[行起始毫秒,行时长毫秒](字起始毫秒,字时长毫秒,0)字...`
 *  - KRC：酷狗逐字歌词，`[行起始毫秒,行时长毫秒]<字起始毫秒,字时长毫秒,0>字...`
 *  - QRC：QQ 逐字歌词，`[行起始毫秒,行时长毫秒]字(字起始毫秒,字结束毫秒)...`
 */
object LyricsParser {

    /** 翻译行与主行的时间戳匹配容差（毫秒）。 */
    private const val TRANSLATION_TOLERANCE_MS = 500L

    private val YRC_HEAD = Regex("""^\[(\d+),(\d+)]""")
    private val KRC_HEAD = Regex("""^\[(\d+),(\d+)]""")
    private val QRC_HEAD = Regex("""^\[(\d+),(\d+)]""")
    private val YRC_WORD = Regex("""\((\d+),(\d+)(?:,-?\d+)?\)""")
    private val KRC_WORD = Regex("""<(\d+),(\d+)(?:,\d+)?>""")
    private val QRC_WORD = Regex("""\((\d+),(\d+)\)""")
    private val YRC_LIKE = Regex("""\[\d+,\d+]\(""")
    private val KRC_LIKE = Regex("""\[\d+,\d+]<""")

    /**
     * 解析歌词文档：主时间轴 + 翻译 + 逐字时间轴。
     *
     * 当 [karaokeRaw] 非空且能解析出逐字行时，用逐字行作为主时间轴（自带 endMs 与 words），
     * 否则退化为 [raw] 的 LRC 时间轴；翻译按时间戳就近匹配（容差 500 毫秒），
     * 两侧行数相同时按序号匹配；文本为空的行会被丢弃。
     */
    fun parse(raw: String, translationRaw: String = "", karaokeRaw: String = ""): LyricDocument {
        val lrcLines = parseLrc(raw)
        val karaokeLines = parseKaraoke(karaokeRaw)
        val mainLines = if (karaokeLines.isNotEmpty()) karaokeLines else lrcLines
        val translationLines = parseLrc(translationRaw)
        val merged = attachTranslations(mainLines, translationLines)
        return LyricDocument(
            lines = merged.filter { it.text.isNotBlank() },
            raw = raw,
            translationRaw = translationRaw,
            karaokeRaw = karaokeRaw,
        )
    }

    /**
     * 解析标准 LRC：一行可带多个 `[mm:ss.xx]` 时间标签（元信息标签会被忽略），
     * 结果按时间升序排列；没有时间标签的行会被丢弃。
     * 行的 endMs 取下一行的时间戳（最后一行为 0）。
     */
    fun parseLrc(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val collected = ArrayList<LyricLine>()
        raw.split('\n').forEach { rawLine ->
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) return@forEach
            val stamps = ArrayList<Long>()
            var cursor = 0
            while (cursor < line.length && line[cursor] == '[') {
                val close = line.indexOf(']', cursor + 1)
                if (close < 0) break
                val stamp = parseLrcTimestamp(line.substring(cursor + 1, close))
                if (stamp != null) stamps += stamp
                cursor = close + 1
            }
            if (stamps.isEmpty()) return@forEach
            val text = line.substring(cursor).trim()
            stamps.forEach { stamp -> collected += LyricLine(timeMs = stamp, text = text) }
        }
        if (collected.isEmpty()) return emptyList()
        collected.sortBy { it.timeMs }
        return collected.mapIndexed { index, line ->
            val next = collected.getOrNull(index + 1)?.timeMs ?: 0L
            if (next > line.timeMs) line.copy(endMs = next) else line
        }
    }

    /**
     * 解析网易云 YRC 逐字歌词：`[行起始毫秒,行时长毫秒](字起始毫秒,字时长毫秒,0)字...`。
     * 以 '{' 开头的 JSON 元信息行会被跳过；字时间戳为绝对毫秒。
     */
    fun parseYrc(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<LyricLine>()
        raw.split('\n').forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("{")) return@forEach
            val head = YRC_HEAD.find(line) ?: return@forEach
            val lineStart = head.groupValues[1].toLongOrNull() ?: return@forEach
            val lineDuration = head.groupValues[2].toLongOrNull() ?: 0L
            val body = line.substring(head.range.last + 1)
            val words = ArrayList<WordSpan>()
            val builder = StringBuilder()
            val markers = YRC_WORD.findAll(body).toList()
            markers.forEachIndexed { index, marker ->
                val wordStart = marker.groupValues[1].toLongOrNull() ?: 0L
                val wordDuration = marker.groupValues[2].toLongOrNull() ?: 0L
                val textStart = marker.range.last + 1
                val textEnd = markers.getOrNull(index + 1)?.range?.first ?: body.length
                if (textStart >= textEnd) return@forEachIndexed
                val wordText = body.substring(textStart, textEnd)
                builder.append(wordText)
                words += WordSpan(startMs = wordStart, endMs = wordStart + wordDuration, text = wordText)
            }
            val (trimmedText, trimmedWords) = trimLineAndWords(words)
            out += LyricLine(
                timeMs = lineStart,
                text = trimmedText,
                endMs = lineStart + lineDuration,
                words = trimmedWords,
            )
        }
        out.sortBy { it.timeMs }
        return out
    }

    /**
     * 解析酷狗 KRC 逐字歌词：`[行起始毫秒,行时长毫秒]<字起始毫秒,字时长毫秒,0>字...`。
     * 真实酷狗 KRC 的字起始时间为相对行起点的偏移（首个字通常从 0 开始），
     * 若首个标记小于 lineStart 则自动叠加 lineStart 转为绝对毫秒；同时兼容绝对时间写法。
     */
    fun parseKrc(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<LyricLine>()
        raw.split('\n').forEach { rawLine ->
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty() || line.startsWith("{")) return@forEach
            val head = KRC_HEAD.find(line) ?: return@forEach
            val lineStart = head.groupValues[1].toLongOrNull() ?: return@forEach
            val lineDuration = head.groupValues[2].toLongOrNull() ?: 0L
            val body = line.substring(head.range.last + 1)
            val words = ArrayList<WordSpan>()
            val markers = KRC_WORD.findAll(body).toList()
            val firstRaw = markers.firstOrNull()?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val lastRaw = markers.lastOrNull()?.groupValues?.get(1)?.toLongOrNull() ?: firstRaw
            val isRelative = when {
                lineStart <= 0L -> false
                firstRaw < lineStart -> true
                lineDuration > 0L && lastRaw <= lineDuration && lineStart > lineDuration -> true
                else -> false
            }
            markers.forEachIndexed { index, marker ->
                val wordStartRaw = marker.groupValues[1].toLongOrNull() ?: 0L
                val wordDuration = marker.groupValues[2].toLongOrNull() ?: 0L
                val textStart = marker.range.last + 1
                val textEnd = markers.getOrNull(index + 1)?.range?.first ?: body.length
                if (textStart >= textEnd) return@forEachIndexed
                val wordText = body.substring(textStart, textEnd)
                val absStart = if (isRelative) lineStart + wordStartRaw else wordStartRaw
                words += WordSpan(startMs = absStart, endMs = absStart + wordDuration, text = wordText)
            }
            val (trimmedText, trimmedWords) = trimLineAndWords(words)
            out += LyricLine(
                timeMs = lineStart,
                text = trimmedText,
                endMs = lineStart + lineDuration,
                words = trimmedWords,
            )
        }
        out.sortBy { it.timeMs }
        return out
    }

    /**
     * 解析 QQ QRC 逐字歌词：`[行起始毫秒,行时长毫秒]字(字起始毫秒,字结束毫秒)...`。
     *
     * 时间单位假设：毫秒（与 QQ 官方 Lyricify 标准一致，官方文档标注 "start/duration 单位为 ms"）。
     * 括号内的第二个数值按契约解释为“字的结束毫秒”；若该值小于起始值，则退化为“字的时长”
     * （兼容官方 Lyricify 标准里 (start, duration) 的写法）。
     */
    fun parseQrc(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<LyricLine>()
        raw.split('\n').forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("{")) return@forEach
            val head = QRC_HEAD.find(line) ?: return@forEach
            val lineStart = head.groupValues[1].toLongOrNull() ?: return@forEach
            val lineDuration = head.groupValues[2].toLongOrNull() ?: 0L
            val body = line.substring(head.range.last + 1)
            val words = ArrayList<WordSpan>()
            val builder = StringBuilder()
            val markers = QRC_WORD.findAll(body).toList()
            var cursor = 0
            markers.forEach { marker ->
                val wordStart = marker.groupValues[1].toLongOrNull() ?: 0L
                val wordEndRaw = marker.groupValues[2].toLongOrNull() ?: 0L
                val textStart = cursor
                val textEnd = marker.range.first
                cursor = marker.range.last + 1
                if (textStart >= textEnd) return@forEach
                val wordText = body.substring(textStart, textEnd)
                val wordEnd = if (wordEndRaw >= wordStart) wordEndRaw else wordStart + wordEndRaw
                builder.append(wordText)
                words += WordSpan(startMs = wordStart, endMs = wordEnd, text = wordText)
            }
            if (cursor < body.length) {
                val trailing = body.substring(cursor)
                if (trailing.isNotEmpty()) {
                    val tailStart = words.lastOrNull()?.endMs ?: lineStart
                    val tailEnd = maxOf(tailStart, lineStart + lineDuration)
                    builder.append(trailing)
                    words += WordSpan(startMs = tailStart, endMs = tailEnd, text = trailing)
                }
            }
            val (trimmedText, trimmedWords) = trimLineAndWords(words)
            out += LyricLine(
                timeMs = lineStart,
                text = trimmedText,
                endMs = lineStart + lineDuration,
                words = trimmedWords,
            )
        }
        out.sortBy { it.timeMs }
        return out
    }

    /**
     * 去除整行首尾空白，并同步裁剪首尾 [WordSpan] 的文本，保证拼接结果与行文本严格一致。
     */
    private fun trimLineAndWords(words: List<WordSpan>): Pair<String, List<WordSpan>> {
        if (words.isEmpty()) return "" to emptyList()
        val list = words.toMutableList()
        while (list.isNotEmpty()) {
            val first = list.first()
            val trimmed = first.text.trimStart()
            if (trimmed.isEmpty()) {
                list.removeAt(0)
            } else {
                list[0] = if (trimmed.length == first.text.length) first else first.copy(text = trimmed)
                break
            }
        }
        while (list.isNotEmpty()) {
            val lastIdx = list.lastIndex
            val last = list[lastIdx]
            val trimmed = last.text.trimEnd()
            if (trimmed.isEmpty()) {
                list.removeAt(lastIdx)
            } else {
                list[lastIdx] = if (trimmed.length == last.text.length) last else last.copy(text = trimmed)
                break
            }
        }
        val text = list.joinToString("") { it.text }
        return text to list
    }

    /**
     * 按内容自动选择逐字歌词解析器：YRC（JSON 开头或括号标记）/ KRC（尖括号标记）/ QRC（其余）。
     */
    private fun parseKaraoke(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val trimmed = raw.trimStart()
        if (trimmed.startsWith("{") || YRC_LIKE.containsMatchIn(trimmed)) return parseYrc(raw)
        if (KRC_LIKE.containsMatchIn(trimmed)) return parseKrc(raw)
        return parseQrc(raw)
    }

    /**
     * 翻译匹配：优先按时间戳就近匹配（容差 500 毫秒）；
     * 时间戳对不上时，若两侧行数相同则按序号兜底匹配。
     */
    private fun attachTranslations(main: List<LyricLine>, translation: List<LyricLine>): List<LyricLine> {
        if (main.isEmpty() || translation.isEmpty()) return main
        val sameSize = main.size == translation.size
        val used = BooleanArray(translation.size)
        return main.mapIndexed { index, line ->
            var bestIdx = -1
            var bestDiff = Long.MAX_VALUE
            for (tIdx in translation.indices) {
                if (used[tIdx]) continue
                val diff = abs(translation[tIdx].timeMs - line.timeMs)
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIdx = tIdx
                }
            }
            when {
                bestIdx >= 0 && bestDiff <= TRANSLATION_TOLERANCE_MS -> {
                    used[bestIdx] = true
                    line.copy(translation = translation[bestIdx].text)
                }
                sameSize && !used[index] -> {
                    used[index] = true
                    line.copy(translation = translation[index].text)
                }
                else -> line
            }
        }
    }

    /**
     * 解析 LRC 时间标签：`mm:ss`、`mm:ss.x`、`mm:ss.xx`、`mm:ss.xxx`（毫秒精度）。
     * 非时间标签（ti/ar/al/by/offset 等）返回 null。
     */
    private fun parseLrcTimestamp(tag: String): Long? {
        val clean = tag.trim()
        val colon = clean.indexOf(':')
        if (colon <= 0) return null
        val minutes = clean.substring(0, colon).trim().toIntOrNull() ?: return null
        val secondsPart = clean.substring(colon + 1).trim()
        val dot = secondsPart.indexOf('.')
        val seconds = (if (dot >= 0) secondsPart.substring(0, dot) else secondsPart).trim().toIntOrNull() ?: return null
        var fractionMs = 0L
        if (dot >= 0) {
            val digits = secondsPart.substring(dot + 1).filter { it.isDigit() }
            if (digits.isNotEmpty()) {
                val normalized = when (digits.length) {
                    1 -> "${digits}00"
                    2 -> "${digits}0"
                    else -> digits.take(3)
                }
                fractionMs = normalized.toLongOrNull() ?: 0L
            }
        }
        return minutes * 60_000L + seconds * 1000L + fractionMs
    }
}
