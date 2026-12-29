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

    /** 透明主题 / 普通主题共用的封条（CD 盒侧面）标题纹理尺寸：窄长条，长边沿唱片盒高度方向。 */
    const val SPINE_TEXTURE_WIDTH = 64
    const val SPINE_TEXTURE_HEIGHT = 512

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

    /**
     * CD 盒侧面（封条）曲名纹理：纸底取封面平均色，曲名从底向上竖排（旋转 -90°），
     * 底端保留与玻璃封条一致的刻度标。文字颜色按纸底明度自动取深墨或浅墨。
     */
    @Synchronized
    fun renderSpine(title: String, paper: FloatArray): Bitmap {
        val width = SPINE_TEXTURE_WIDTH
        val height = SPINE_TEXTURE_HEIGHT
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pr = (paper.getOrElse(0) { 0.82f } * 255f).toInt().coerceIn(0, 255)
        val pg = (paper.getOrElse(1) { 0.78f } * 255f).toInt().coerceIn(0, 255)
        val pb = (paper.getOrElse(2) { 0.72f } * 255f).toInt().coerceIn(0, 255)
        canvas.drawColor(Color.rgb(pr, pg, pb))

        val luminance = 0.299f * pr + 0.587f * pg + 0.114f * pb
        val ink = if (luminance > 135f) Color.rgb(18, 15, 12) else Color.rgb(250, 246, 238)
        val mark = if (luminance > 145f) Color.rgb(223, 113, 6) else Color.rgb(242, 172, 41)

        // 底端刻度标（沿宽度 22%..78%，距底约 14px）。
        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mark
            style = Paint.Style.FILL
        }
        canvas.drawRect(width * 0.22f, height - 15f, width * 0.78f, height - 10f, markPaint)

        // 曲名：自底向上竖排；字号尽量撑满封条宽度，过长时先缩字号再截断补省略号。
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.FILL
            typeface = typefaceFor(Weight.BOLD)
        }
        val raw = title.trim().ifEmpty { "未命名曲目" }
        val maxLength = height - 52f - 30f
        var size = 42f
        textPaint.textSize = size
        while (textPaint.measureText(raw) > maxLength && size > 22f) {
            size -= 1f
            textPaint.textSize = size
        }
        var shown = raw
        while (textPaint.measureText(shown) > maxLength && shown.length > 1) {
            shown = shown.dropLast(1)
        }
        if (shown != raw) {
            shown = shown.dropLast(1) + "…"
        }
        canvas.save()
        canvas.translate(width / 2f, height - 46f)
        canvas.rotate(-90f)
        val metrics = textPaint.fontMetrics
        val baseline = -(metrics.ascent + metrics.descent) / 2f
        canvas.drawText(shown, 0f, baseline, textPaint)
        canvas.restore()
        return bitmap
    }
}
