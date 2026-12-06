package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.ui.BootGlyph
import rhine.music.database.kotlin.ui.BootTimeline
import rhine.music.database.kotlin.ui.SvgKind
import rhine.music.database.kotlin.ui.bootArtWidth
import rhine.music.database.kotlin.ui.parseSvgPath
import kotlin.math.PI
import kotlin.math.hypot

class BootTimelineTest {
    private fun frameAt(elapsed: Double) = BootTimeline.sample(elapsed).frame

    @Test
    fun startOfSegmentMatchesMeasuredFrame487() {
        val sample = BootTimeline.sample(0.0)
        assertEquals(0.0, sample.elapsed, 1e-9)
        assertEquals(487, sample.frame)
        assertEquals(2000.0, sample.scan.radius, 1e-9)
        assertEquals(1500.0, sample.scan.whiteRadius, 1e-9)
        assertEquals(470.0 * PI / 180.0, sample.scan.outerStart, 1e-9)
        assertEquals(30.0 * PI / 180.0, sample.scan.outerSweep, 1e-9)
        assertEquals(0.0, sample.ringOpacity, 1e-9)
        assertEquals(0.0, sample.permissionOpacity, 1e-9)
        assertEquals(40.0, sample.scanTracking, 1e-9)
        assertFalse(sample.ornament)
        assertFalse(sample.orbit.sideVisible)
        assertEquals(1.0, sample.ringScale, 1e-9)
        assertEquals(1.0, sample.backgroundOpacity, 1e-9)
        assertEquals(0.0, sample.exit, 1e-9)
        assertEquals(BootTimeline.POWERED_LETTERS, sample.poweredLetters)
        assertEquals(BootTimeline.SCAN_FONT, sample.scanFont, 1e-9)
        // 该段起点远晚于品牌入场动画：位移与不透明度都已收敛到末值。
        sample.brand.forEach { line ->
            assertEquals(0.0, line.x, 1e-9)
            assertEquals(1.0, line.opacity, 1e-9)
        }
    }

    @Test
    fun endOfSegmentIsFullyFadedOut() {
        val sample = BootTimeline.sample(BootTimeline.DURATION)
        assertEquals(BootTimeline.DURATION, sample.elapsed, 1e-9)
        assertEquals(569, sample.frame)
        assertEquals(246.0, sample.scan.radius, 1e-9)
        assertEquals(0.0, sample.backgroundOpacity, 1e-9)
        assertEquals(1.0, sample.exit, 1e-9)
        assertEquals(0.0, sample.ringOpacity, 1e-9)
        assertEquals(0.0, sample.permissionOpacity, 1e-9)
        assertEquals(0, sample.poweredLetters)
        sample.brand.forEach { line -> assertEquals(0.0, line.opacity, 1e-9) }
    }

    @Test
    fun appTimeIsClampedToSegment() {
        val head = BootTimeline.sample(0.0)
        val tail = BootTimeline.sample(BootTimeline.DURATION)
        assertEquals(head, BootTimeline.sample(-5.0))
        assertEquals(tail, BootTimeline.sample(99.0))
    }

    @Test
    fun glitchFramesScaleAndDimTheRing() {
        // 帧 525 / 526 / 528 / 529 是干扰帧。
        for (frame in listOf(525, 526, 528, 529)) {
            val sample = BootTimeline.sample(frame / 25.0 - BootTimeline.SOURCE_TIME)
            assertEquals("帧 $frame 应为干扰帧", frame, sample.frame)
            assertEquals(1.45, sample.ringScale, 1e-9)
            assertEquals(2.2, sample.ringBlur, 1e-9)
            assertEquals(0.42, sample.ringOpacity, 1e-9)
        }
        for (frame in listOf(524, 527, 530)) {
            val sample = BootTimeline.sample(frame / 25.0 - BootTimeline.SOURCE_TIME)
            assertEquals("帧 $frame 不应为干扰帧", frame, sample.frame)
            assertEquals(1.0, sample.ringScale, 1e-9)
            assertEquals(0.0, sample.ringBlur, 1e-9)
            assertEquals(1.0, sample.ringOpacity, 1e-9)
        }
    }

    @Test
    fun coreFlashOnlyOnItsFourFrames() {
        // 核心点在 546/547/549/550 改用 orbit.coreFlash（≈42.9），其余帧用 orbit.core。
        for (frame in listOf(546, 547, 549, 550)) {
            val sample = BootTimeline.sample(frame / 25.0 - BootTimeline.SOURCE_TIME)
            assertEquals(frame, sample.frame)
            assertTrue("帧 $frame 核心应放大", sample.coreRadius > 40.0)
        }
        for (frame in listOf(545, 548, 551, 568)) {
            val sample = BootTimeline.sample(frame / 25.0 - BootTimeline.SOURCE_TIME)
            assertTrue("帧 $frame 核心不应放大", sample.coreRadius < 12.0)
        }
    }

    @Test
    fun sideArcsAndOrnamentAppearOnTheirOwnFrames() {
        val hidden = BootTimeline.sample(0.52)
        val before = BootTimeline.sample(2.2799)
        val after = BootTimeline.sample(2.28)
        assertFalse(before.orbit.sideVisible)
        assertTrue(after.orbit.sideVisible)
        assertFalse(before.ornament)
        assertTrue(BootTimeline.sample(2.36).ornament)
        // 两侧弧各一条，扫过角度随帧推进：帧 500 时还在轨道起点（0°），帧 544 之后才张开。
        assertEquals(2, after.orbit.sides.size)
        assertEquals(0.0, hidden.orbit.sides[0].sweep, 1e-9)
        assertTrue(after.orbit.sides[0].sweep > 0.0)
    }

    @Test
    fun satellitesShareOneOrbitAndGrowWithStaggeredDelay() {
        val start = BootTimeline.sample(0.0)
        start.orbit.satellites.forEach { assertEquals(0.0, it.radius, 1e-9) }

        val end = BootTimeline.sample(BootTimeline.DURATION)
        assertEquals(6, end.orbit.satellites.size)
        val radius = hypot(end.orbit.satellites[0].x - 959.5, end.orbit.satellites[0].y - 539.5)
        end.orbit.satellites.forEach { point ->
            assertEquals(radius, hypot(point.x - 959.5, point.y - 539.5), 1e-6)
        }
        // 相位按 60° 递进；点径按 frame - 548 - i*3 错开成长，第 0 颗最先生长。
        assertEquals(4.25, end.orbit.satellites[0].radius, 1e-9)
        assertTrue(end.orbit.satellites[5].radius < end.orbit.satellites[0].radius)
    }

    @Test
    fun permissionArtFadesInThenTracksItsOwnCurve() {
        assertEquals(0.0, BootTimeline.sample(0.0).permissionOpacity, 1e-9)
        assertEquals(1.0, BootTimeline.sample(0.4).permissionOpacity, 1e-9)
        assertEquals(1.0, BootTimeline.sample(2.32).permissionOpacity, 1e-9)
        assertEquals(0.4, BootTimeline.sample(2.36).permissionOpacity, 1e-9)
        // 帧 548 / 551：permissionOpacity 轨道自身的取值（此时退出淡出尚未开始）。
        assertEquals(0.25, BootTimeline.sample(2.44).permissionOpacity, 1e-9)
        assertEquals(0.0, BootTimeline.sample(2.56).permissionOpacity, 1e-9)
    }

    @Test
    fun exitFadeIsMonotonicAndHidesPoweredByLast() {
        var previous = 1.0
        var step = BootTimeline.EXIT_START
        while (step <= BootTimeline.DURATION) {
            val fade = BootTimeline.sample(step).backgroundOpacity
            assertTrue("退出淡出应单调不增", fade <= previous + 1e-12)
            previous = fade
            step += 0.02
        }
        assertEquals(1.0, BootTimeline.sample(BootTimeline.EXIT_START).backgroundOpacity, 1e-9)
        assertEquals(BootTimeline.POWERED_LETTERS, BootTimeline.sample(3.21).poweredLetters)
        assertEquals(0, BootTimeline.sample(3.22).poweredLetters)
    }

    @Test
    fun frameIndexFollowsMeasuredTime() {
        assertEquals(487, frameAt(0.0))
        assertEquals(500, frameAt(0.52))
        assertEquals(569, frameAt(BootTimeline.DURATION))
    }

    @Test
    fun svgParserHandlesTheCommandsUsedByLetteringArt() {
        val segments = parseSvgPath("M10 20L30 40H50V60C1 2 3 4 5 6Z")
        assertEquals(6, segments.size)
        assertEquals(SvgKind.MOVE, segments[0].kind)
        assertEquals(listOf(10.0, 20.0), segments[0].values)
        assertEquals(SvgKind.LINE, segments[1].kind)
        assertEquals(listOf(30.0, 40.0), segments[1].values)
        assertEquals(listOf(50.0, 40.0), segments[2].values)
        assertEquals(listOf(50.0, 60.0), segments[3].values)
        assertEquals(SvgKind.CUBIC, segments[4].kind)
        assertEquals(listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0), segments[4].values)
    }

    @Test
    fun svgParserHandlesImplicitLinetoRelativeCommandsAndClose() {
        // M 之后的隐式坐标对按 L 处理。
        val implicit = parseSvgPath("M1 2 3 4")
        assertEquals(2, implicit.size)
        assertEquals(SvgKind.LINE, implicit[1].kind)
        assertEquals(listOf(3.0, 4.0), implicit[1].values)

        // 相对指令以当前点为原点。
        val relative = parseSvgPath("m1 2l3 4h5v6z")
        assertEquals(listOf(1.0, 2.0), relative[0].values)
        assertEquals(listOf(4.0, 6.0), relative[1].values)
        assertEquals(listOf(9.0, 6.0), relative[2].values)
        assertEquals(listOf(9.0, 12.0), relative[3].values)
        assertEquals(SvgKind.CLOSE, relative[4].kind)

        assertTrue(parseSvgPath("").isEmpty())
    }

    @Test
    fun artWidthDropsTheTrailingTracking() {
        val glyphs = listOf(BootGlyph(0.5, emptyList()), BootGlyph(0.25, emptyList()))
        assertEquals(9.5, bootArtWidth(glyphs, 10.0, 2.0), 1e-9)
        assertEquals(0.0, bootArtWidth(emptyList(), 10.0, 2.0), 1e-9)
    }
}
