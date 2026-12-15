package rhine.music.database.kotlin.scene3d

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * 运动时降低 3D 渲染分辨率的档位策略（移植自上游 Qt/src/render/RenderModePolicy.h）。
 *
 * 浏览、唱片转场和集合切换共用一个分辨率档位，停稳时直接解除锁定；
 * 开启后运动中按输出尺寸的 60% 绘制场景，停稳后恢复上限分辨率。
 */
class MotionResolution {
    private enum class Tier { Idle, Cap, Low }

    private var tier = Tier.Idle
    private var firstSample = false
    private var scrollStartMs = -1L
    private var lastScrollMs = -1L
    private var scrollTravel = 0.0

    fun beginScroll(nowMs: Long) {
        scrollStartMs = nowMs
        lastScrollMs = nowMs
        scrollTravel = 0.0
    }

    /** 输入使用实际滑过的曲目或架位数，触摸、滚轮和列表惯性共用同一速度判据。 */
    fun scroll(travel: Double, nowMs: Long) {
        if (active() || travel == 0.0) return
        val windowMs = 160L
        val minimumTravel = 0.6
        val mediumSpeed = 6.0 / 1000.0
        if (lastScrollMs < 0 || nowMs - lastScrollMs > windowMs) {
            beginScroll(nowMs)
            return
        }
        if (nowMs - scrollStartMs > windowMs) {
            scrollStartMs = lastScrollMs
            scrollTravel = 0.0
        }
        lastScrollMs = nowMs
        scrollTravel += travel
        if (abs(scrollTravel) >= max(minimumTravel, (nowMs - scrollStartMs) * mediumSpeed)) {
            lock(true)
        }
    }

    fun beginDiscTransition(sampledLow: Boolean, returning: Boolean) {
        if (returning && !sampledLow) {
            // 放回默认沿用上限，让随后达到阈值的浏览手势接管分辨率。
            reset()
        } else {
            lock(sampledLow)
        }
    }

    fun beginCollectionTransition(phone: Boolean) {
        lock(phone)
    }

    fun beginPlaybackScroll() {
        lock(true)
    }

    fun advance(scrolling: Boolean, settled: Boolean) {
        if (firstSample) {
            firstSample = false
        } else if (settled && !scrolling && active()) {
            reset()
        }
    }

    fun reset() {
        tier = Tier.Idle
        firstSample = false
        scrollStartMs = -1L
        lastScrollMs = -1L
        scrollTravel = 0.0
    }

    fun active(): Boolean = tier != Tier.Idle

    fun low(): Boolean = tier == Tier.Low

    private fun lock(low: Boolean) {
        tier = if (low) Tier.Low else Tier.Cap
        firstSample = true
        beginScroll(-1L)
    }
}

/**
 * 低档以输出尺寸为基准等比缩小场景视口并保持纹理原点（移植自 motionRenderViewport）。
 * 返回场景 FBO 内有效光栅区的像素尺寸（宽, 高），视口原点固定为左下角 (0, 0)。
 */
fun motionRenderViewport(
    targetW: Int,
    targetH: Int,
    outputW: Int,
    outputH: Int,
    low: Boolean,
    percent: Int = MOTION_RENDER_PERCENT,
): Pair<Int, Int> {
    if (!low || targetW <= 0 || targetH <= 0 || outputW <= 0 || outputH <= 0) return targetW to targetH
    val lowScale = percent.coerceIn(40, 90) / 100.0
    val scale = min(1.0, min(lowScale * outputW / targetW, lowScale * outputH / targetH))
    val width = max(1, floor(targetW * scale + 0.5).toInt())
    val height = max(1, floor(targetH * scale + 0.5).toInt())
    return width to height
}

/** 低档渲染比例（百分比）。 */
const val MOTION_RENDER_PERCENT = 60
