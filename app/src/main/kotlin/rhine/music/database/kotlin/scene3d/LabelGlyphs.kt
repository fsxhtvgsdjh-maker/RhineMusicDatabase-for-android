package rhine.music.database.kotlin.scene3d

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface

/**
 * 判断字符是否应在 CD 脊背上直立竖排（汉字、假名、谚文）；
 * 其余字符（拉丁字母、数字、常用符号）按连续片段顺时针旋转 90° 排版。
 */
internal fun isUprightSpineCodePoint(codePoint: Int): Boolean =
    codePoint in 0x4E00..0x9FFF ||
        codePoint in 0x3400..0x4DBF ||
        codePoint in 0x20000..0x2CEAF ||
        codePoint in 0xF900..0xFAFF ||
        codePoint in 0x3040..0x309F ||
        codePoint in 0x30A0..0x30FF ||
        codePoint in 0x31F0..0x31FF ||
        codePoint in 0xFF66..0xFF9F ||
        codePoint in 0xAC00..0xD7AF ||
        codePoint in 0x1100..0x11FF ||
        codePoint in 0x3130..0x318F

/**
 * CD 盒正面的曲目标签（贴纸）位图。
 *
 * 与 Qt/src/Glyphs.cpp 的 `Glyphs::label()` 一一对应：1024×440 的纸面，
 * 顶部一条墨色横条，下面三行文字——标题（粗体）、歌手（中粗）、类型 + ID（常规）。
 * 每一行先按最大字号缩排（单行宽度上限 954px），放不下再逐字截断并补省略号。
 *
 * 纯 CPU 侧绘制，不碰 GL：GL 侧只负责把结果缩到 512×220 上传成纹理。
 */
object LabelGlyphs {
    /** 排版画布宽度（Qt 的 1024）。 */
    const val WIDTH = 1024

    /** 排版画布高度（Qt 的 440）。 */
    const val HEIGHT = 440

    /** 上传前的纹理宽度（Qt: scaled(512, 220, IgnoreAspectRatio, SmoothTransformation)）。 */
    const val TEXTURE_WIDTH = 512

    /** 上传前的纹理高度。 */
    const val TEXTURE_HEIGHT = 220

    /** 单行允许占用的最大宽度（Qt 的 954）。 */
    private const val MAX_TEXT_WIDTH = 954f

    /** CD 盒侧面（封条）标题纹理尺寸：接近真实脊背 1:10.7 比例，避免文字纵向拉伸。 */
    const val SPINE_TEXTURE_WIDTH = 96
    const val SPINE_TEXTURE_HEIGHT = 1024

    /** 缩排时的最小字号（Qt 的 34）。 */
    private const val MIN_TEXT_SIZE = 34f

    /** 文字左边界（Qt 的 30）。 */
    private const val TEXT_LEFT = 30f

    /** 顶部墨条：Qt 的 QRectF(12, 12, 1000, 6)，即 x=12、y=12、宽 1000、高 6。 */
    private const val BAR_LEFT = 12f
    private const val BAR_TOP = 12f
    private const val BAR_WIDTH = 1000f
    private const val BAR_HEIGHT = 6f

    /** 字重。Qt 用 "bold" / "demibold" / "regular" 三档。 */
    private enum class Weight { REGULAR, DEMIBOLD, BOLD }

    // Qt 的 QColor::fromRgbF(.902, .886, .851) / fromRgbF(.09, .09, .075)：
    // Android 没有 fromRgbF，Color.rgb(float, float, float) 的取整规则一致
    // （0.902→230、0.886→226、0.851→217；0.09→23、0.075→19）。
    private val paperColor = Color.rgb(.902f, .886f, .851f)
    private val inkColor = Color.rgb(.09f, .09f, .075f)

    private var typefaceRegular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private var typefaceDemibold: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private var typefaceBold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    private var fontsAttached = false

    /** 文字画笔：抗锯齿 + 墨色；字形与字号在每次绘制前重设。 */
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        style = Paint.Style.FILL
    }

    /**
     * 装上随包字体（RhineMiSans，与 MainActivity 里给 Compose 用的同一套）。
     * 字体缺失时保持系统回落（sans-serif / sans-serif-medium），不抛异常：
     * 标签只是外观，缺字体不该让应用起不来。
     */
    @Synchronized
    fun attach(context: Context) {
        if (fontsAttached) return
        fontsAttached = true
        val assets: AssetManager? = runCatching { context.applicationContext.assets }.getOrNull()
        typefaceRegular = loadAsset(assets, "RhineMiSans-regular.otf") ?: typefaceRegular
        typefaceDemibold = loadAsset(assets, "RhineMiSans-demibold.otf") ?: typefaceDemibold
        typefaceBold = loadAsset(assets, "RhineMiSans-bold.otf") ?: typefaceBold
    }

    private fun loadAsset(assets: AssetManager?, name: String): Typeface? {
        if (assets == null) return null
        return runCatching { Typeface.createFromAsset(assets, name) }.getOrNull()
    }

    private fun typefaceFor(weight: Weight): Typeface = when (weight) {
        Weight.REGULAR -> typefaceRegular
        Weight.DEMIBOLD -> typefaceDemibold
        Weight.BOLD -> typefaceBold
    }

    @Synchronized
    internal fun boldTypeface(): Typeface = typefaceBold

    @Synchronized
    internal fun demiboldTypeface(): Typeface = typefaceDemibold

    /**
     * 按 Qt 的 `Glyphs::label()` 画一张标签位图（1024×440，ARGB_8888，全不透明）。
     */
    @Synchronized
    fun render(title: String, artist: String, kind: String, id: String): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(paperColor)

        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.FILL
        }
        // Qt: c.fillRect(QRectF(12, 12, 1000, 6), ink)。
        // QRectF 的参数是 (x, y, w, h)，Android 的 RectF 是 (left, top, right, bottom)，
        // 所以这里换算成 12,12 → 1012,18；照抄 (12, 12, 1000, 6) 会画成空矩形。
        canvas.drawRect(RectF(BAR_LEFT, BAR_TOP, BAR_LEFT + BAR_WIDTH, BAR_TOP + BAR_HEIGHT), inkPaint)

        fit(canvas, title.ifEmpty { "音乐资料库" }, 40f, 125f, Weight.BOLD)
        fit(canvas, artist.ifEmpty { "暂无歌手" }, 210f, 78f, Weight.DEMIBOLD)
        fit(canvas, (kind.ifEmpty { "MUSIC" }).uppercase() + " ID " + id.ifEmpty { "—" }, 340f, 40f, Weight.REGULAR)
        return bitmap
    }

    /**
     * 一行文字的缩排 + 绘制。
     *
     * Qt 的 `fit` 顺序：先按最大字号每次减 2 直到放得下；仍放不下就逐字截断；
     * 只要截断过就再砍掉一个字符并补「…」。
     *
     * `y` 是行盒顶而不是基线：Qt 的 `Glyphs::text()` 把基线放在 `y + size * 1.044`，
     * 换到 Canvas 就是「行盒顶往下走 -fontMetrics.ascent」（ascent 为负值）。
     */
    private fun fit(canvas: Canvas, text: String, y: Float, maximumSize: Float, weight: Weight) {
        val paint = textPaint
        paint.typeface = typefaceFor(weight)

        var size = maximumSize
        while (measure(text, size, paint) > MAX_TEXT_WIDTH && size > MIN_TEXT_SIZE) {
            size -= 2f
        }
        var shown = text
        while (measure(shown, size, paint) > MAX_TEXT_WIDTH && shown.length > 1) {
            shown = shown.dropLast(1)
        }
        if (shown != text) {
            shown = shown.dropLast(1) + "…"
        }

        paint.textSize = size
        val baseline = y - paint.fontMetrics.ascent
        canvas.drawText(shown, TEXT_LEFT, baseline, paint)
    }

    /** 量文字宽度：必须和绘制用同一支画笔（同一字形 + 同一次量测时的字号）。 */
    private fun measure(text: String, size: Float, paint: Paint): Float {
        paint.textSize = size
        return paint.measureText(text)
    }

    internal fun isUprightSpineCodePoint(codePoint: Int): Boolean =
        rhine.music.database.kotlin.scene3d.isUprightSpineCodePoint(codePoint)

    private data class SpineRun(val text: String, val upright: Boolean)

    private fun splitSpineRuns(text: String): List<SpineRun> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<SpineRun>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charLen = Character.charCount(cp)
            if (isUprightSpineCodePoint(cp)) {
                out += SpineRun(String(Character.toChars(cp)), true)
                i += charLen
            } else {
                val start = i
                i += charLen
                while (i < text.length) {
                    val nextCp = text.codePointAt(i)
                    if (isUprightSpineCodePoint(nextCp)) break
                    i += Character.charCount(nextCp)
                }
                out += SpineRun(text.substring(start, i), false)
            }
        }
        return out
    }

    private fun measureSpineRuns(runs: List<SpineRun>, paint: Paint, fontSize: Float, gap: Float): Float {
        if (runs.isEmpty()) return 0f
        paint.textSize = fontSize
        var total = 0f
        for (idx in runs.indices) {
            val run = runs[idx]
            val advance = if (run.upright) fontSize * 1.06f else paint.measureText(run.text)
            total += advance
            if (idx < runs.lastIndex) {
                val next = runs[idx + 1]
                total += if (run.upright && next.upright) gap * 0.35f else gap
            }
        }
        return total
    }

    private fun trimToCodePoints(text: String, dropLastCount: Int): String {
        val count = text.codePointCount(0, text.length)
        val keep = (count - dropLastCount).coerceAtLeast(0)
        val endIdx = text.offsetByCodePoints(0, keep)
        return text.substring(0, endIdx)
    }

    /**
     * CD 盒侧面（封条）曲名纹理：对齐上游 RhiScene 混合竖排规格。
     * - 左右各保留 12% 纯净纸底边距，避免 Glass_Spine 折叠边沿出现文字串色；
     * - 汉字/假名/谚文直立自上而下排布，拉丁片段顺时针旋转 90°；
     * - 底端保留与透明封条一致的刻度标（莱茵橙 / 太阳金），莱茵主题补充印刷细线与微弱压暗阴影。
     */
    @Synchronized
    fun renderSpine(title: String, paper: FloatArray, isGlass: Boolean = false, isDark: Boolean = true): Bitmap {
        val width = SPINE_TEXTURE_WIDTH
        val height = SPINE_TEXTURE_HEIGHT
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pr = (paper.getOrElse(0) { 0.86f } * 255f).toInt().coerceIn(0, 255)
        val pg = (paper.getOrElse(1) { 0.83f } * 255f).toInt().coerceIn(0, 255)
        val pb = (paper.getOrElse(2) { 0.78f } * 255f).toInt().coerceIn(0, 255)
        val basePaper = Color.rgb(pr, pg, pb)
        canvas.drawColor(basePaper)

        val luminance = 0.299f * pr + 0.587f * pg + 0.114f * pb
        val ink = if (luminance > 135f) Color.rgb(18, 16, 13) else Color.rgb(250, 246, 238)
        val mark = if (luminance > 145f) Color.rgb(223, 113, 6) else Color.rgb(242, 172, 41)

        // 左右 12% 纯净留白，确保折叠面（u≈0.025）只采样到干净底色。
        val marginX = width * 0.12f
        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mark
            style = Paint.Style.FILL
        }

        if (!isGlass) {
            // 莱茵档案印刷风：极细纸张侧边线与顶部锚点（仍严格落在 12% 留白内侧）。
            val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (luminance > 135f) Color.argb(46, 24, 22, 18) else Color.argb(56, 245, 242, 235)
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            }
            canvas.drawLine(marginX + 2f, 20f, marginX + 2f, height - 20f, edgePaint)
            canvas.drawLine(width - marginX - 2f, 20f, width - marginX - 2f, height - 20f, edgePaint)
            val topTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (isDark) 130 else 110, Color.red(ink), Color.green(ink), Color.blue(ink))
                style = Paint.Style.FILL
            }
            canvas.drawRect(width * 0.24f, 18f, width * 0.76f, 22f, topTickPaint)
            canvas.drawRect(width * 0.22f, height - 42f, width * 0.78f, height - 33f, markPaint)
        } else {
            // 透明封条刻度标与 glassSealColor 坐标一致（x∈[5/23, 19/23], y∈[246/255, 248/255]）。
            canvas.drawRect(
                width * (5f / 23f),
                height * (245.5f / 255f),
                width * (19f / 23f),
                height * (249f / 255f),
                markPaint,
            )
        }

        val raw = title.trim().ifEmpty { "未命名曲目" }
        val insetTop = 44f
        val insetBottom = 72f
        val maxHeight = height - insetTop - insetBottom
        val gap = 10f
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.FILL
            typeface = typefaceFor(Weight.BOLD)
            textAlign = Paint.Align.CENTER
        }

        var fontSize = 46f
        var shown = raw
        var runs = splitSpineRuns(shown)
        while (fontSize > 26f && measureSpineRuns(runs, textPaint, fontSize, gap) > maxHeight) {
            fontSize -= 2f
        }
        if (measureSpineRuns(runs, textPaint, fontSize, gap) > maxHeight) {
            val totalCp = raw.codePointCount(0, raw.length)
            var keep = totalCp - 1
            while (keep > 1) {
                val candidate = trimToCodePoints(raw, totalCp - keep).trimEnd() + "…"
                val candRuns = splitSpineRuns(candidate)
                if (measureSpineRuns(candRuns, textPaint, fontSize, gap) <= maxHeight) {
                    shown = candidate
                    runs = candRuns
                    break
                }
                keep--
            }
            if (shown == raw) {
                shown = trimToCodePoints(raw, totalCp - 1) + "…"
                runs = splitSpineRuns(shown)
            }
        }

        textPaint.textSize = fontSize
        val totalSpan = measureSpineRuns(runs, textPaint, fontSize, gap)
        // 短标题略偏上居中，视觉重心更稳；长标题从 insetTop 向下展开。
        var yCursor = insetTop + ((maxHeight - totalSpan).coerceAtLeast(0f) * 0.16f)
        val cx = width / 2f
        val metrics = textPaint.fontMetrics
        val baselineShift = -(metrics.ascent + metrics.descent) / 2f
        val shadowColor = if (luminance > 135f) Color.argb(38, 255, 255, 255) else Color.argb(95, 0, 0, 0)
        val shadowPaint = Paint(textPaint).apply { color = shadowColor }

        for (idx in runs.indices) {
            val run = runs[idx]
            if (run.upright) {
                val cellH = fontSize * 1.06f
                val centerY = yCursor + cellH * 0.5f
                if (!isGlass) {
                    canvas.drawText(run.text, cx + 1f, centerY + baselineShift + 1.5f, shadowPaint)
                }
                canvas.drawText(run.text, cx, centerY + baselineShift, textPaint)
                yCursor += cellH
            } else {
                val runLen = textPaint.measureText(run.text)
                val centerY = yCursor + runLen * 0.5f
                canvas.save()
                canvas.translate(cx, centerY)
                canvas.rotate(90f)
                if (!isGlass) {
                    canvas.drawText(run.text, 1.5f, baselineShift - 1f, shadowPaint)
                }
                canvas.drawText(run.text, 0f, baselineShift, textPaint)
                canvas.restore()
                yCursor += runLen
            }
            if (idx < runs.lastIndex) {
                val next = runs[idx + 1]
                yCursor += if (run.upright && next.upright) gap * 0.35f else gap
            }
        }
        return bitmap
    }
}
