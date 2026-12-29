package rhine.music.database.kotlin.scene3d

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.floor
import kotlin.math.max

/**
 * 上游 `ArchiveHudLabel.h` + `ArchiveIndexDigits.h` 的纯 Kotlin 栅格化实现：
 * - 3D 歌单标签图集：8 槽 × 2048×256（总尺寸 2048×2048，GL_R8 仅存字形覆盖率），
 *   每槽独立生成 0..6 级 mip 链，杜绝相邻图块在高层 mip 串色；
 * - 3D 全息索引标尺数字条：10 格 × 96×128（960×128，RGBA_8888），只栅格化一次。
 */
object Overview3dGlyphs {
    const val TILE_WIDTH = 2048
    const val TILE_HEIGHT = 256
    const val TILE_COUNT = 8
    const val MAX_MIP_LEVEL = 6
    const val TILE_ASPECT = TILE_WIDTH.toFloat() / TILE_HEIGHT.toFloat()

    const val DIGIT_CELL_WIDTH = 96
    const val DIGIT_HEIGHT = 128
    const val DIGIT_COUNT = 10
    const val DIGIT_ATLAS_WIDTH = DIGIT_CELL_WIDTH * DIGIT_COUNT

    data class LabelKey(
        val title: String,
        val trackCount: Int,
        val number: Int,
        val isAlbum: Boolean,
    )

    class TileMipChain(
        /** 0..MAX_MIP_LEVEL 共 7 级，每级为单通道 R8 字节数组。 */
        val levels: Array<ByteArray>,
    )

    /**
     * 按上游 `ArchiveHudLabel::rasterize` 排版单条 3D 歌单标识（只存覆盖率，颜色与淡出由着色器实时控制）：
     * - 顶行：竖线微标 + `PL / 001` 或 `AL / 001`
     * - 主行：粗体歌单名（不截断省略号，超长按宽度等比缩字号）
     * - 分割线 + 底行：`N 首`
     */
    fun rasterizeLabelMips(key: LabelKey): TileMipChain {
        val bitmap = Bitmap.createBitmap(TILE_WIDTH, TILE_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            isSubpixelText = true
        }

        val left = 18f
        val right = TILE_WIDTH - left
        val maxWidth = right - left

        // 1. 顶行：竖线微标 + PL / 001
        canvas.drawRect(RectF(left, 25f, left + 8f, 57f), paint)
        paint.typeface = LabelGlyphs.demiboldTypeface()
        paint.textSize = 50f
        val metaMetrics = paint.fontMetrics
        val metaCenterY = 40f
        val metaBaseline = metaCenterY - (metaMetrics.ascent + metaMetrics.descent) * 0.5f
        val prefix = if (key.isAlbum) "AL" else "PL"
        val indexText = "$prefix / %03d".format(key.number.coerceAtLeast(1))
        canvas.drawText(indexText, left + 24f, metaBaseline, paint)

        // 2. 主标题：粗体完整名，按宽度等比缩字号，贴近分割线底对齐
        val cleanTitle = key.title.trim().replace(Regex("\\s+"), " ").ifEmpty { "未命名歌单" }
        paint.typeface = LabelGlyphs.boldTypeface()
        var titleSize = 94f
        paint.textSize = titleSize
        val measured = paint.measureText(cleanTitle)
        if (measured > maxWidth && measured > 0f) {
            titleSize = max(38f, floor(titleSize * (maxWidth / measured)))
            paint.textSize = titleSize
        }
        val titleMetrics = paint.fontMetrics
        val titleBaseline = 171f - titleMetrics.descent
        canvas.drawText(cleanTitle, left, titleBaseline, paint)

        // 3. 分割线 + 底行曲目数
        canvas.drawRect(RectF(left, 181f, left + 148f, 186f), paint)
        if (key.trackCount >= 0) {
            paint.typeface = LabelGlyphs.demiboldTypeface()
            paint.textSize = 48f
            val countMetrics = paint.fontMetrics
            val countCenterY = 220f
            val countBaseline = countCenterY - (countMetrics.ascent + countMetrics.descent) * 0.5f
            canvas.drawText("${key.trackCount} 首", left, countBaseline, paint)
        }

        val pixels = IntArray(TILE_WIDTH * TILE_HEIGHT)
        bitmap.getPixels(pixels, 0, TILE_WIDTH, 0, 0, TILE_WIDTH, TILE_HEIGHT)
        bitmap.recycle()

        val level0 = ByteArray(pixels.size) { i -> (pixels[i] ushr 24).toByte() }
        val levels = Array(MAX_MIP_LEVEL + 1) { ByteArray(0) }
        levels[0] = level0
        var prev = level0
        var w = TILE_WIDTH
        var h = TILE_HEIGHT
        for (mip in 1..MAX_MIP_LEVEL) {
            val next = downsample2x2(prev, w, h)
            levels[mip] = next
            prev = next
            w /= 2
            h /= 2
        }
        return TileMipChain(levels)
    }

    /** 与上游 `ArchiveHudLabel::nextMip` 一致的 2×2 盒式降采样（单通道覆盖率）。 */
    internal fun downsample2x2(src: ByteArray, srcW: Int, srcH: Int): ByteArray {
        val dstW = max(1, srcW / 2)
        val dstH = max(1, srcH / 2)
        val dst = ByteArray(dstW * dstH)
        for (y in 0 until dstH) {
            val topRow = (y * 2) * srcW
            val botRow = (y * 2 + 1) * srcW
            val dstRow = y * dstW
            for (x in 0 until dstW) {
                val sx = x * 2
                val a = src[topRow + sx].toInt() and 0xFF
                val b = src[topRow + sx + 1].toInt() and 0xFF
                val c = src[botRow + sx].toInt() and 0xFF
                val d = src[botRow + sx + 1].toInt() and 0xFF
                dst[dstRow + x] = ((a + b + c + d + 2) ushr 2).toByte()
            }
        }
        return dst
    }

    /** 与上游 `ArchiveIndexDigits::rasterize` 一致的 0-9 等宽工业数字图集（960×128，RGBA_8888）。 */
    fun rasterizeDigits(): Bitmap {
        val bitmap = Bitmap.createBitmap(DIGIT_ATLAS_WIDTH, DIGIT_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            typeface = LabelGlyphs.boldTypeface()
            textSize = 96f
            textAlign = Paint.Align.CENTER
            isSubpixelText = true
        }
        val metrics = paint.fontMetrics
        val baseline = DIGIT_HEIGHT * 0.5f - (metrics.ascent + metrics.descent) * 0.5f
        for (digit in 0 until DIGIT_COUNT) {
            val cx = digit * DIGIT_CELL_WIDTH + DIGIT_CELL_WIDTH * 0.5f
            canvas.drawText(digit.toString(), cx, baseline, paint)
        }
        return bitmap
    }
}
