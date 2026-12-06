package rhine.music.database.kotlin.ui

import android.content.Context
import org.json.JSONObject

/** 字形美术用到的 SVG 路径指令种类。 */
enum class SvgKind { MOVE, LINE, CUBIC, CLOSE }

/**
 * 一段路径指令：CUBIC 携带 6 个值（两组控制点 + 终点），MOVE / LINE 携带 2 个值，CLOSE 不带值。
 */
class SvgSegment(val kind: SvgKind, val values: List<Double>)

/** boot-lettering-art.json 里的一个字形：1000 单位空间的轮廓 + 前进宽度（em）。 */
class BootGlyph(val advance: Double, val segments: List<SvgSegment>)

/**
 * 解析字形美术的 SVG 轮廓，语义与 Glyphs.cpp 的 parseSvgPath 一致：
 * 坐标 y 轴向下，M 之后的隐式坐标对按 L 处理，Z 回到子路径起点。
 */
fun parseSvgPath(svg: String): List<SvgSegment> {
    val out = ArrayList<SvgSegment>()
    val length = svg.length
    var pos = 0
    var command = 'M'
    var pointX = 0.0
    var pointY = 0.0
    var startX = 0.0
    var startY = 0.0

    fun isCommand(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    fun skipDelims() {
        while (pos < length) {
            val c = svg[pos]
            if (isCommand(c) || c in '0'..'9' || c == '+' || c == '-' || c == '.') break
            pos++
        }
    }

    fun isNumberStart(index: Int): Boolean {
        if (index >= length) return false
        var i = index
        var c = svg[i]
        if (c == '+' || c == '-') {
            i++
            if (i >= length) return false
            c = svg[i]
        }
        if (c in '0'..'9') return true
        return c == '.' && i + 1 < length && svg[i + 1] in '0'..'9'
    }

    fun number(): Double {
        while (true) {
            skipDelims()
            if (pos >= length) return 0.0
            val c = svg[pos]
            if (isCommand(c)) return 0.0
            if (!isNumberStart(pos)) {
                pos++
                continue
            }
            val begin = pos
            if (c == '+' || c == '-') pos++
            while (pos < length && svg[pos] in '0'..'9') pos++
            if (pos < length && svg[pos] == '.') {
                pos++
                while (pos < length && svg[pos] in '0'..'9') pos++
            }
            if (pos < length && (svg[pos] == 'e' || svg[pos] == 'E')) {
                var cursor = pos + 1
                if (cursor < length && (svg[cursor] == '+' || svg[cursor] == '-')) cursor++
                var digits = 0
                while (cursor < length && svg[cursor] in '0'..'9') {
                    cursor++
                    digits++
                }
                if (digits > 0) pos = cursor
            }
            return svg.substring(begin, pos).toDouble()
        }
    }

    while (true) {
        skipDelims()
        if (pos >= length) break
        val ch = svg[pos]
        if (isCommand(ch)) {
            command = ch
            pos++
            if (ch == 'Z' || ch == 'z') {
                out.add(SvgSegment(SvgKind.CLOSE, emptyList()))
                pointX = startX
                pointY = startY
                continue
            }
        } else if (!isNumberStart(pos)) {
            pos++
            continue
        }
        val relative = command in 'a'..'z'
        val originX = if (relative) pointX else 0.0
        val originY = if (relative) pointY else 0.0
        when (command.uppercaseChar()) {
            'M' -> {
                pointX = number() + originX
                pointY = number() + originY
                out.add(SvgSegment(SvgKind.MOVE, listOf(pointX, pointY)))
                startX = pointX
                startY = pointY
                command = if (relative) 'l' else 'L'
            }
            'L' -> {
                pointX = number() + originX
                pointY = number() + originY
                out.add(SvgSegment(SvgKind.LINE, listOf(pointX, pointY)))
            }
            'H' -> {
                pointX = number() + originX
                out.add(SvgSegment(SvgKind.LINE, listOf(pointX, pointY)))
            }
            'V' -> {
                pointY = number() + originY
                out.add(SvgSegment(SvgKind.LINE, listOf(pointX, pointY)))
            }
            'C' -> {
                val x1 = number() + originX
                val y1 = number() + originY
                val x2 = number() + originX
                val y2 = number() + originY
                pointX = number() + originX
                pointY = number() + originY
                out.add(SvgSegment(SvgKind.CUBIC, listOf(x1, y1, x2, y2, pointX, pointY)))
            }
            else -> {
                // 字形美术不含其它指令；直接跳到下一条指令字母，避免原地空转。
                while (pos < length && !isCommand(svg[pos])) pos++
            }
        }
    }
    return out
}

/** Glyphs::artWidth：可见字形的前进宽度之和，末尾不留字距。 */
fun bootArtWidth(glyphs: List<BootGlyph>, size: Double, tracking: Double): Double {
    if (glyphs.isEmpty()) return 0.0
    var result = 0.0
    for (glyph in glyphs) result += glyph.advance * size + tracking
    return result - tracking
}

/** boot-lettering-art.json 的字形美术目录，按 key 缓存整份解析结果。 */
object BootLettering {
    private const val ASSET = "boot-lettering-art.json"

    @Volatile
    private var cache: Map<String, List<BootGlyph>>? = null

    fun load(context: Context): Map<String, List<BootGlyph>> {
        cache?.let { return it }
        synchronized(this) {
            cache?.let { return it }
            val text = context.assets.open(ASSET).use { stream ->
                stream.readBytes().toString(Charsets.UTF_8)
            }
            val root = JSONObject(text)
            val result = HashMap<String, List<BootGlyph>>()
            for (key in root.keys()) {
                val letters = root.getJSONObject(key).getJSONArray("letters")
                val glyphs = ArrayList<BootGlyph>(letters.length())
                for (index in 0 until letters.length()) {
                    val letter = letters.getJSONObject(index)
                    glyphs.add(
                        BootGlyph(
                            advance = letter.getDouble("width"),
                            segments = parseSvgPath(letter.getString("path")),
                        ),
                    )
                }
                result[key] = glyphs
            }
            cache = result
            return result
        }
    }
}
