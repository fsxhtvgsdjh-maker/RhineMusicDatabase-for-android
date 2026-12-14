package rhine.music.database.kotlin.ui

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Qt 手机版 4 秒开屏时间轴（BootTimeline.cpp v1.3.25）。
 *
 * 只保留原测量时间轴 19.48s 起的圆圈扫描段（帧 487..569），按 1x 原速播放：
 * 没有运镜、没有 logo 描边、没有欢迎面板，3D 场景只在 [REVEAL_START] 之后按 archive 视角暖场渐入。
 */
object BootTimeline {
    /** 开屏总时长（秒）。 */
    const val DURATION = 3.28

    /** 3D 场景开始暖场并渐入卡片的时间点；此前场景完全冻结。 */
    const val REVEAL_START = 2.68

    /** 2D 圆圈层与背景开始淡出的时间点。 */
    const val EXIT_START = 2.92

    /** 该段在原测量时间轴上的起点。 */
    const val SOURCE_TIME = 19.48

    /** 测量帧率。 */
    const val FRAME_RATE = 25.0

    /** 「PERMISSION AUTHORIZED」字形字号。 */
    const val SCAN_FONT = 26.5

    /** 「POWERED BY RHINE LAB」可见时的字母数。 */
    const val POWERED_LETTERS = 19

    private const val RADIANS = PI / 180.0
    private const val GLITCH_RING_OPACITY = 0.42
    private const val GLITCH_RING_SCALE = 1.45
    private const val GLITCH_RING_BLUR = 2.2
    private const val PERMISSION_FADE_START = 19.48
    private const val PERMISSION_FADE_END = 19.88
    private const val PERMISSION_TRACK_END = 21.8
    private const val ORNAMENT_TIME = 21.84
    private const val POWERED_HIDE_TIME = 3.22
    private const val BRAND_ORIGIN_FRAME = 278.0
    private const val BRAND_LINE_STEP_FRAMES = 2.0
    private const val SIDE_VISIBLE_FRAME = 544.0
    private const val ORBIT_CENTER_X = 959.5
    private const val ORBIT_CENTER_Y = 539.5
    private const val SATELLITE_ORIGIN_FRAME = 548.0
    private const val SATELLITE_STEP_FRAMES = 3.0

    private val GLITCH_FRAMES = intArrayOf(525, 526, 528, 529)
    private val CORE_FLASH_FRAMES = intArrayOf(546, 547, 549, 550)

    /** brandX 以帧序号为横轴（BootTimeline 构造函数把索引当作 key）。 */
    private val brandXCurve: List<Pair<Double, Double>> =
        BootTracks.brandX.mapIndexed { index, x -> index.toDouble() to x }

    /** 品牌三行：位移与不透明度。 */
    data class BrandLine(val x: Double, val opacity: Double)

    /** 圆圈扫描层；角度字段已换算成弧度。 */
    data class ScanState(
        val radius: Double,
        val whiteRadius: Double,
        val outerStart: Double,
        val outerSweep: Double,
        val whiteStart: Double,
        val whiteSweep: Double,
        val innerRadius: Double,
        val innerStart: Double,
        val innerSweep: Double,
        val orbit: Double,
        val orbitRadius: Double,
        val dotRadius: Double,
        val blackCap: Double,
        val whiteCap: Double,
    )

    /** 两侧小弧。 */
    data class SideArc(val x: Double, val y: Double, val radius: Double, val start: Double, val sweep: Double)

    /** 轨道上的卫星点。 */
    data class Satellite(val x: Double, val y: Double, val radius: Double)

    data class OrbitState(
        val sides: List<SideArc>,
        val sideVisible: Boolean,
        val coreRadius: Double,
        val satellites: List<Satellite>,
    )

    data class Sample(
        val elapsed: Double,
        val frame: Int,
        val brand: List<BrandLine>,
        val poweredLetters: Int,
        val scan: ScanState,
        val orbit: OrbitState,
        val ringScale: Double,
        val ringOpacity: Double,
        /** 干扰帧的描边模糊量；NativeHudBoot 的 scan() 不使用该字段，仅随采样一起输出。 */
        val ringBlur: Double,
        val scanTracking: Double,
        val scanFont: Double,
        val permissionOpacity: Double,
        val ornament: Boolean,
        val coreRadius: Double,
        val backgroundOpacity: Double,
        val exit: Double,
    )

    fun sample(appTime: Double): Sample {
        val elapsed = appTime.coerceIn(0.0, DURATION)
        val time = SOURCE_TIME + elapsed
        val frame = floor(time * FRAME_RATE + 0.00001).toInt()
        val measuredFrame = time * FRAME_RATE
        val scanState = scan(measuredFrame)
        val orbitState = orbit(measuredFrame)
        val glitch = GLITCH_FRAMES.contains(frame)
        val exitFade = 1.0 - ease(progress(elapsed, EXIT_START, DURATION))
        val brand = List(3) { line ->
            val local = measuredFrame - BRAND_ORIGIN_FRAME - line * BRAND_LINE_STEP_FRAMES
            BrandLine(
                x = value(brandXCurve, local),
                opacity = value(BootTracks.brandOpacity, local) * exitFade,
            )
        }
        val baseRingOpacity =
            if (glitch) GLITCH_RING_OPACITY else value(BootTracks.ringOpacity, measuredFrame)
        val basePermissionOpacity = if (time < PERMISSION_TRACK_END) {
            progress(time, PERMISSION_FADE_START, PERMISSION_FADE_END)
        } else {
            value(BootTracks.permissionOpacity, measuredFrame)
        }
        return Sample(
            elapsed = elapsed,
            frame = frame,
            brand = brand,
            poweredLetters = if (elapsed >= POWERED_HIDE_TIME) 0 else POWERED_LETTERS,
            scan = scanState,
            orbit = orbitState,
            ringScale = if (glitch) GLITCH_RING_SCALE else 1.0,
            ringOpacity = baseRingOpacity * exitFade,
            ringBlur = if (glitch) GLITCH_RING_BLUR else 0.0,
            scanTracking = value(BootTracks.scanTracking, measuredFrame),
            scanFont = SCAN_FONT,
            permissionOpacity = basePermissionOpacity * exitFade,
            ornament = time >= ORNAMENT_TIME,
            coreRadius = orbitState.coreRadius,
            backgroundOpacity = exitFade,
            exit = 1.0 - exitFade,
        )
    }

    private fun scan(frame: Double) = ScanState(
        radius = value(BootTracks.scanRadius, frame),
        whiteRadius = value(BootTracks.scanWhiteRadius, frame),
        outerStart = value(BootTracks.scanOuterStart, frame) * RADIANS,
        outerSweep = value(BootTracks.scanOuterSweep, frame) * RADIANS,
        whiteStart = value(BootTracks.scanWhiteStart, frame) * RADIANS,
        whiteSweep = value(BootTracks.scanWhiteSweep, frame) * RADIANS,
        innerRadius = value(BootTracks.scanInnerRadius, frame),
        innerStart = value(BootTracks.scanInnerStart, frame) * RADIANS,
        innerSweep = value(BootTracks.scanInnerSweep, frame) * RADIANS,
        orbit = value(BootTracks.scanOrbit, frame) * RADIANS,
        orbitRadius = value(BootTracks.scanOrbitRadius, frame),
        dotRadius = value(BootTracks.scanDotRadius, frame),
        blackCap = value(BootTracks.scanBlackCap, frame),
        whiteCap = value(BootTracks.scanWhiteCap, frame),
    )

    private fun orbit(frame: Double): OrbitState {
        val columns = DoubleArray(9) { column -> value(BootTracks.orbitColumns[column], frame) }
        val angle = value(BootTracks.orbitAngle, frame)
        val radius = value(BootTracks.orbitRadius, frame)
        val sourceFrame = floor(frame + 0.00001).toInt()
        val flash = CORE_FLASH_FRAMES.contains(sourceFrame)
        val core = value(if (flash) BootTracks.orbitCoreFlash else BootTracks.orbitCore, frame)
        val sides = listOf(
            SideArc(columns[0], columns[1], columns[4], columns[5] * RADIANS, columns[7] * RADIANS),
            SideArc(columns[2], columns[3], columns[4], columns[6] * RADIANS, columns[8] * RADIANS),
        )
        val satellites = List(6) { index ->
            val phase = angle + index * PI / 3.0
            Satellite(
                x = ORBIT_CENTER_X + cos(phase) * radius,
                y = ORBIT_CENTER_Y + sin(phase) * radius,
                radius = value(
                    BootTracks.orbitDotGrowth,
                    frame - SATELLITE_ORIGIN_FRAME - index * SATELLITE_STEP_FRAMES,
                ),
            )
        }
        return OrbitState(
            sides = sides,
            sideVisible = frame >= SIDE_VISIBLE_FRAME,
            coreRadius = core,
            satellites = satellites,
        )
    }

    private fun value(keys: List<Pair<Double, Double>>, frame: Double): Double = track(keys, frame)

    private fun progress(time: Double, start: Double, end: Double): Double =
        ((time - start) / (end - start)).coerceIn(0.0, 1.0)

    private fun ease(value: Double): Double {
        val clamped = value.coerceIn(0.0, 1.0)
        return clamped * clamped * (3.0 - 2.0 * clamped)
    }

    /** SceneMotion::track：单调 Hermite 插值，开场保留端点斜率。 */
    private fun track(keys: List<Pair<Double, Double>>, time: Double): Double {
        if (keys.isEmpty()) return 0.0
        if (time <= keys[0].first) return keys[0].second
        val last = keys.size - 1
        if (time >= keys[last].first) return keys[last].second

        fun slope(index: Int): Double =
            (keys[index + 1].second - keys[index].second) / (keys[index + 1].first - keys[index].first)

        fun tangent(index: Int): Double {
            if (index == 0 || index == last) return slope(if (index == 0) 0 else last - 1)
            val a = slope(index - 1)
            val b = slope(index)
            if (a * b <= 0) return 0.0
            val left = keys[index].first - keys[index - 1].first
            val right = keys[index + 1].first - keys[index].first
            val w0 = 2 * right + left
            val w1 = right + 2 * left
            return (w0 + w1) / (w0 / a + w1 / b)
        }

        var index = 0
        while (index < last && keys[index + 1].first < time) index++
        val span = keys[index + 1].first - keys[index].first
        val amount = (time - keys[index].first) / span
        val square = amount * amount
        val cube = square * amount
        return (2 * cube - 3 * square + 1) * keys[index].second +
            (cube - 2 * square + amount) * span * tangent(index) +
            (-2 * cube + 3 * square) * keys[index + 1].second +
            (cube - square) * span * tangent(index + 1)
    }
}
