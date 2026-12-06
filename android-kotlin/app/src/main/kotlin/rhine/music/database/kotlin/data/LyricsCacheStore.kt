package rhine.music.database.kotlin.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import rhine.music.database.kotlin.protocol.LyricDocument
import rhine.music.database.kotlin.protocol.LyricLine
import rhine.music.database.kotlin.protocol.LyricsParser
import rhine.music.database.kotlin.protocol.WordSpan
import java.io.File
import java.security.MessageDigest

/**
 * 歌词离线缓存：每个音轨一个 JSON 文件，落在 cacheDir/lyrics 下。
 * 同时保存原始 LRC / 翻译 / 逐字文本与结构化行，读取时优先按原文重新解析。
 */
class LyricsCacheStore(context: Context) {
    private val dir = File(context.applicationContext.cacheDir, "lyrics")

    fun load(key: String): LyricDocument? = runCatching {
        val file = fileFor(key)
        if (!file.isFile) return@runCatching null
        val text = file.readText(Charsets.UTF_8)
        if (text.isBlank()) return@runCatching null
        val root = JSONObject(text)
        val raw = root.optString("raw", "")
        val translationRaw = root.optString("translationRaw", "")
        val karaokeRaw = root.optString("karaokeRaw", "")
        if (raw.isNotBlank() || translationRaw.isNotBlank() || karaokeRaw.isNotBlank()) {
            val parsed = LyricsParser.parse(raw, translationRaw, karaokeRaw)
            if (parsed.lines.isNotEmpty()) return@runCatching parsed
        }
        val stored = decodeLines(root.optJSONArray("lines"))
        if (stored.isEmpty()) null else LyricDocument(
            lines = stored,
            raw = raw,
            translationRaw = translationRaw,
            karaokeRaw = karaokeRaw,
        )
    }.getOrNull()

    fun save(key: String, doc: LyricDocument) {
        if (doc.lines.isEmpty() && doc.raw.isBlank() && doc.translationRaw.isBlank() && doc.karaokeRaw.isBlank()) return
        runCatching {
            if (!dir.isDirectory) dir.mkdirs()
            val root = JSONObject()
                .put("raw", doc.raw)
                .put("translationRaw", doc.translationRaw)
                .put("karaokeRaw", doc.karaokeRaw)
                .put("lines", encodeLines(doc.lines))
            fileFor(key).writeText(root.toString(), Charsets.UTF_8)
        }
    }

    /** 删除单曲缓存（「重新查找歌词」用：下一次读取必须回到网络）。 */
    fun remove(key: String) {
        runCatching { fileFor(key).delete() }
    }

    fun sizeBytes(): Long = runCatching {
        if (!dir.isDirectory) 0L else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)

    fun clear() {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }

    private fun fileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(dir, "$name.json")
    }

    private fun encodeLines(lines: List<LyricLine>): JSONArray {
        val arr = JSONArray()
        lines.forEach { line ->
            val words = JSONArray()
            line.words.forEach { word ->
                words.put(
                    JSONObject()
                        .put("s", word.startMs)
                        .put("e", word.endMs)
                        .put("t", word.text),
                )
            }
            arr.put(
                JSONObject()
                    .put("time", line.timeMs)
                    .put("end", line.endMs)
                    .put("text", line.text)
                    .put("tr", line.translation)
                    .put("words", words),
            )
        }
        return arr
    }

    private fun decodeLines(arr: JSONArray?): List<LyricLine> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val text = obj.optString("text", "")
            if (text.isBlank()) return@mapNotNull null
            val wordsArr = obj.optJSONArray("words")
            val words = if (wordsArr == null) {
                emptyList()
            } else {
                (0 until wordsArr.length()).mapNotNull { w ->
                    val wordObj = wordsArr.optJSONObject(w) ?: return@mapNotNull null
                    WordSpan(
                        startMs = wordObj.optLong("s", 0L),
                        endMs = wordObj.optLong("e", 0L),
                        text = wordObj.optString("t", ""),
                    )
                }
            }
            LyricLine(
                timeMs = obj.optLong("time", 0L),
                text = text,
                endMs = obj.optLong("end", 0L),
                translation = obj.optString("tr", ""),
                words = words,
            )
        }
    }
}
