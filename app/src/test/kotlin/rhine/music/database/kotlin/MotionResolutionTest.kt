package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.scene3d.MotionResolution
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.scene3d.SceneColumnSpec
import rhine.music.database.kotlin.scene3d.motionRenderViewport

/** 动态分辨率状态机与低档视口（对齐上游 RenderChecks::motionResolution）。 */
class MotionResolutionTest {
    private fun MotionResolution.step(scrolling: Boolean, settled: Boolean): Boolean {
        advance(scrolling, settled)
        return low()
    }

    @Test
    fun slowScrollingUsesCapAtDifferentInputRates() {
        for (intervalMs in intArrayOf(5, 16, 42)) {
            val resolution = MotionResolution()
            resolution.beginScroll(0)
            var ms = intervalMs
            while (ms <= 600) {
                resolution.scroll(intervalMs * 0.004, ms.toLong())
                ms += intervalMs
            }
            assertFalse("慢速输入（${intervalMs}ms 间隔）不应进入低档", resolution.low())
        }
    }

    @Test
    fun mediumSwipeDropsOnceAndHoldsUntilSettle() {
        val resolution = MotionResolution()
        val intervalMs = 16
        resolution.beginScroll(0)
        var ms = intervalMs
        while (ms <= 120) {
            resolution.scroll(intervalMs * 0.009, ms.toLong())
            ms += intervalMs
        }
        assertTrue("中速滑动应在释放前降到低档", resolution.step(false, true))
        assertTrue("滚动期间保持低档", resolution.step(true, true))
        assertTrue("未停稳前保持低档", resolution.step(false, false))
        resolution.scroll(-1.0, 130)
        assertTrue("反向也保持低档直到场景停稳", resolution.step(false, false))
        assertFalse("反向也需等停稳后才恢复上限", resolution.step(false, true))
        assertFalse(resolution.active())
    }

    @Test
    fun reversalBelowTravelThresholdUsesCap() {
        val resolution = MotionResolution()
        resolution.beginScroll(0)
        resolution.scroll(0.4, 15)
        resolution.scroll(-0.4, 20)
        resolution.scroll(0.4, 25)
        assertFalse("往返位移不足阈值不应降到低档", resolution.low())
    }

    @Test
    fun discTransitionLocksSampledTier() {
        val resolution = MotionResolution()
        resolution.beginScroll(0)
        resolution.scroll(0.8, 30)
        resolution.beginDiscTransition(false, false)
        resolution.beginScroll(30)
        resolution.scroll(0.8, 60)
        assertFalse("进入详情锁定采样到的上限档，忽略挂起的低档请求", resolution.step(false, false))
        assertFalse(resolution.step(false, true))
        assertFalse(resolution.active())

        resolution.beginDiscTransition(true, false)
        assertTrue("进入详情锁定采样到的低档", resolution.step(false, false))
        assertTrue(resolution.step(false, false))
        assertFalse("停稳后解除", resolution.step(false, true))

        resolution.beginDiscTransition(false, true)
        resolution.beginScroll(0)
        resolution.scroll(0.2, 30)
        assertFalse("返回资料库时慢速浏览保持上限", resolution.step(true, false))
        resolution.scroll(0.8, 60)
        assertTrue("返回资料库时快速浏览可接管低档", resolution.step(true, false))
        assertTrue(resolution.step(false, false))
        assertFalse(resolution.step(false, true))
        assertFalse(resolution.active())
    }

    @Test
    fun collectionTransitionUsesPhoneLowAndCapOtherwise() {
        val phone = MotionResolution()
        phone.beginCollectionTransition(true)
        assertTrue(phone.step(false, true))
        assertTrue(phone.step(false, false))
        assertFalse(phone.step(false, true))
        assertFalse(phone.active())

        val tablet = MotionResolution()
        tablet.beginScroll(0)
        tablet.scroll(0.8, 30)
        tablet.beginCollectionTransition(false)
        tablet.beginScroll(30)
        tablet.scroll(0.8, 60)
        assertFalse("非手机平台集合切换使用上限档", tablet.step(true, false))
        assertFalse(tablet.step(false, true))
        assertFalse(tablet.active())
    }

    @Test
    fun playbackScrollLocksLowTier() {
        val resolution = MotionResolution()
        resolution.beginPlaybackScroll()
        assertTrue(resolution.low())
        assertTrue(resolution.step(false, false))
        assertFalse(resolution.step(false, true))
        assertFalse(resolution.active())
    }

    @Test
    fun lowViewportUsesSixtyPercentOfOutputAndRespectsSmallerCaps() {
        assertEquals(600 to 1200, motionRenderViewport(750, 1500, 1000, 2000, true))
        assertEquals(500 to 1000, motionRenderViewport(500, 1000, 1000, 2000, true))
        assertEquals(600 to 1200, motionRenderViewport(1500, 3000, 1000, 2000, true))
        assertEquals(1179 to 2557, motionRenderViewport(1179, 2557, 1179, 2557, false))
        // 1179×2557 的 60%：707.4 → 707，1534.2 → 1534（与上游 qRound 一致）
        assertEquals(707 to 1534, motionRenderViewport(1179, 2557, 1179, 2557, true))
        // 场景纹理本来就只有输出一半时不再额外缩小
        assertEquals(500 to 1000, motionRenderViewport(500, 1000, 1000, 2000, true))
    }

    @Test
    fun controllerDropsDuringScrollAndRestoresAfterSettling() {
        val controller = OpticalSceneController()
        controller.syncColumns(
            listOf(SceneColumnSpec("a", "a", 30), SceneColumnSpec("b", "b", 20)),
            "a",
        )
        controller.fastForwardForTest(2.0)
        controller.stepAndBuildFrame(1440, 2560)
        var frames = 0
        while (frames < 4000 && controller.needsFrame()) {
            controller.stepAndBuildFrame(1440, 2560)
            frames++
        }
        assertFalse(controller.stepAndBuildFrame(1440, 2560).motionRenderLow)

        // 中速滑动：首个事件开窗，第二个事件超过阈值 → 锁定低档。
        controller.beginArchiveScroll(1_000L)
        controller.recordArchiveScroll(0.8, 1_010L)
        assertTrue("中速滑动应切到低档", controller.motionRenderLow)
        assertTrue("低档帧应标记 motionRenderLow", controller.stepAndBuildFrame(1440, 2560).motionRenderLow)
        // 场景静止时下一帧直接解除低档（本帧即按上限渲染）。
        assertFalse(controller.stepAndBuildFrame(1440, 2560).motionRenderLow)
        assertFalse(controller.motionRenderLow)

        // 关闭可变分辨率后不再降低渲染档位
        controller.setDynamicResolution(false)
        controller.beginArchiveScroll(2_000L)
        controller.recordArchiveScroll(0.8, 2_010L)
        assertFalse(controller.stepAndBuildFrame(1440, 2560).motionRenderLow)
    }
}
