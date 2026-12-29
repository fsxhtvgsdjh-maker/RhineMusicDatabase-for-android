package rhine.music.database.kotlin.ui

import android.content.Context
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * 上游 `v2.3.25` `BootTimeline.cpp` 的完整版开屏时间轴（约 21.92 秒，源时间 5.0..26.92s）。
 * 直接从随包 `boot-tracks.json` 解析测量关键帧，覆盖全部 5 个阶段：
 *   1. access (`5.00..9.12s`)：ACCESS PERMISSION REQUIRED
 *   2. logo   (`9.12..11.12s`)：莱茵无穷符号描边 + 旋转十字/横杠 + RHINE·LAB
 *   3. auth   (`11.12..19.48s`)：ID CONFIRMED / REQUEST RECEIVED / START PROCESSING...
 *   4. scan   (`19.48..22.76s`)：圆圈扫描 + PERMISSION AUTHORIZED
 *   5. welcome(`22.76..26.92s`)：闪烁欢迎面板 + RHINE LAB 高亮扫过 + MUSIC DATABASE + 退场白闪
 */
class FullBootTimeline private constructor(
    private val tracks: Map<String, List<Pair<Double, Double>>>,
) {
    data class LogoState(
        val offsetX: Double,
        val start: Double,
        val length: Double,
        val strokeWidth: Double,
        val symbolScale: Double,
        val plusX: Double,
        val minusX: Double,
        val minusWidth: Double,
        val plusAngle: Double,
    )

    data class Sample(
        val elapsed: Double,
        val time: Double,
        val frame: Int,
        val step: String,
        val auth: String,
        val access: String,
        val accessOpacity: Double,
        val logoOpacity: Double,
        val logo: LogoState,
        val logoLetters: String,
        val authOpacity: Double,
        val brand: List<BootTimeline.BrandLine>,
        val poweredLetters: Int,
        val scanVisible: Boolean,
        val scan: BootTimeline.ScanState,
        val orbit: BootTimeline.OrbitState,
        val ringScale: Double,
        val ringOpacity: Double,
        val ringBlur: Double,
        val scanTracking: Double,
        val scanFont: Double,
        val permissionOpacity: Double,
        val ornament: Boolean,
        val coreRadius: Double,
        val welcomeVisible: Boolean,
        val welcomePanel: Double,
        val welcomeInk: Double,
        val companyVisible: Boolean,
        val companyMask: Boolean,
        val highlight: Double,
        val databaseOpacity: Double,
        val welcomeLogo: Boolean,
        val welcomeScale: Double,
        val welcomeOpacity: Double,
        val exit: Double,
        val backgroundOpacity: Double,
        val white: Double,
    )

    private fun value(key: String, frame: Double): Double {
        val curve = tracks[key] ?: return 0.0
        return track(curve, frame)
    }

    private fun sampleLogo(frame: Double): LogoState {
        val cut = value("logo.movingCut", frame)
        val start = if (frame < 420.0) value("logo.drawStart", frame) else cut + 0.0275
        val end = if (frame < 420.0) value("logo.drawEnd", frame) else cut + 1.0
        return LogoState(
            offsetX = value("logo.leftEdge", frame) - 520.0,
            start = start,
            length = (end - start).coerceIn(0.0, 1.0),
            strokeWidth = value("logo.strokeWidth", frame),
            symbolScale = value("logo.symbolScale", frame),
            plusX = value("logo.plusX", frame),
            minusX = value("logo.minusX", frame),
            minusWidth = value("logo.minusWidth", frame),
            plusAngle = value("logo.plusAngle", frame),
        )
    }

    private fun sampleScan(frame: Double): BootTimeline.ScanState = BootTimeline.ScanState(
        radius = value("scan.radius", frame),
        whiteRadius = value("scan.whiteRadius", frame),
        outerStart = value("scan.outerStart", frame) * RADIANS,
        outerSweep = value("scan.outerSweep", frame) * RADIANS,
        whiteStart = value("scan.whiteStart", frame) * RADIANS,
        whiteSweep = value("scan.whiteSweep", frame) * RADIANS,
        innerRadius = value("scan.innerRadius", frame),
        innerStart = value("scan.innerStart", frame) * RADIANS,
        innerSweep = value("scan.innerSweep", frame) * RADIANS,
        orbit = value("scan.orbit", frame) * RADIANS,
        orbitRadius = value("scan.orbitRadius", frame),
        dotRadius = value("scan.dotRadius", frame),
        blackCap = value("scan.blackCap", frame),
        whiteCap = value("scan.whiteCap", frame),
    )

    private fun sampleOrbit(frame: Double): BootTimeline.OrbitState {
        val columns = DoubleArray(9) { col -> value("orbit.column$col", frame) }
        val angle = value("orbit.angle", frame)
        val radius = value("orbit.radius", frame)
        val sourceFrame = floor(frame + 0.00001).toInt()
        val flash = CORE_FLASH_FRAMES.contains(sourceFrame)
        val core = value(if (flash) "orbit.coreFlash" else "orbit.core", frame)
        val sides = listOf(
            BootTimeline.SideArc(columns[0], columns[1], columns[4], columns[5] * RADIANS, columns[7] * RADIANS),
            BootTimeline.SideArc(columns[2], columns[3], columns[4], columns[6] * RADIANS, columns[8] * RADIANS),
        )
        val satellites = List(6) { idx ->
            val phase = angle + idx * PI / 3.0
            BootTimeline.Satellite(
                x = 959.5 + cos(phase) * radius,
                y = 539.5 + sin(phase) * radius,
                radius = value("orbit.dotGrowth", frame - 548.0 - idx * 3.0),
            )
        }
        return BootTimeline.OrbitState(
            sides = sides,
            sideVisible = frame >= 544.0,
            coreRadius = core,
            satellites = satellites,
        )
    }

    fun sample(appTime: Double): Sample {
        val elapsed = appTime.coerceIn(0.0, DURATION)
        val time = elapsed + SOURCE_TIME
        val frame = floor(time * 25.0 + 0.00001).toInt()
        val step = when {
            time < 9.12 -> "access"
            time < 11.12 -> "logo"
            time < 19.48 -> "auth"
            time < 22.76 -> "scan"
            else -> "welcome"
        }
        val auth = when {
            frame < 363 -> {
                val base = typed("ID CONFIRMED", frame, 282, 295)
                if (frame >= 320) "$base : " else base
            }
            frame < 421 -> typed("REQUEST RECEIVED", frame, 367, 389)
            at(frame, PROCESSING_GLITCH_FRAMES) -> "              SING..."
            else -> {
                val base = typed("START PROCESSING", frame, 423, 440)
                if (frame >= 449) base + ".".repeat(min(3, 1 + (frame - 449) / 4)) else base
            }
        }
        val measuredFrame = time * 25.0
        val scanState = sampleScan(measuredFrame)
        val orbitState = sampleOrbit(measuredFrame)
        val glitch = at(frame, GLITCH_FRAMES)
        val flashIndex = frame - 569
        val exit = ease(progress(time, 26.56, 26.92))
        val accessOpacity = when {
            frame in 170 until 227 -> if (frame == 226) 0.25 else 1.0
            else -> 0.0
        }
        val brand = List(3) { line ->
            val local = measuredFrame - 278.0 - line * 2.0
            BootTimeline.BrandLine(x = value("brandX", local), opacity = value("brandOpacity", local))
        }
        val accessCount = if (frame < 170) 0 else ACCESS_COUNTS[min(ACCESS_COUNTS.lastIndex, frame - 170)]
        return Sample(
            elapsed = elapsed,
            time = time,
            frame = frame,
            step = step,
            auth = auth,
            access = "ACCESS PERMISSION REQUIRED".take(accessCount),
            accessOpacity = accessOpacity,
            logoOpacity = if (time >= 9.16 && time < 19.48) 1.0 else 0.0,
            logo = sampleLogo(measuredFrame),
            logoLetters = typed("RHINE·LAB", frame, 232, 255),
            authOpacity = if (frame in 281 until 487) 1.0 else 0.0,
            brand = brand,
            poweredLetters = typed("POWERED BY RHINE LAB", frame, 279, 295).length,
            scanVisible = time >= 19.48 && time < 22.76,
            scan = scanState,
            orbit = orbitState,
            ringScale = if (glitch) 1.94 else 1.0,
            ringOpacity = if (glitch) 0.32 else value("ringOpacity", measuredFrame),
            ringBlur = if (glitch) 2.2 else 0.0,
            scanTracking = value("scanTracking", measuredFrame),
            scanFont = BootTimeline.SCAN_FONT,
            permissionOpacity = if (time < 21.8) progress(time, 19.48, 19.88) else value("permissionOpacity", measuredFrame),
            ornament = time >= 21.84,
            coreRadius = orbitState.coreRadius,
            welcomeVisible = time >= 22.76 && time < 26.92,
            welcomePanel = if (flashIndex in WELCOME_INTRO.indices) WELCOME_INTRO[flashIndex] else 0.0,
            welcomeInk = if (flashIndex in WELCOME_INK.indices) WELCOME_INK[flashIndex] else 1.0,
            companyVisible = frame >= 588 && !at(frame, COMPANY_HIDDEN_FRAMES),
            companyMask = at(frame, COMPANY_MASK_FRAMES),
            highlight = value("highlightKeys", measuredFrame) / 410.0,
            databaseOpacity = if (frame < 626 || at(frame, DATABASE_HIDDEN_FRAMES)) 0.0 else 1.0,
            welcomeLogo = frame >= 588,
            welcomeScale = 1.0 - 0.46 * exit,
            welcomeOpacity = 1.0 - exit.pow(3.0),
            exit = exit,
            backgroundOpacity = if (time < 26.92) 1.0 else 0.0,
            white = ease(progress(time, 26.16, 26.88)),
        )
    }

    companion object {
        /** 完整开屏总时长（秒）：原时间轴 5.00..26.92s。 */
        const val DURATION = 21.92

        /** 3D 场景开始暖场渐入的时间点（对应原时间轴 26.16s，白闪开始）。 */
        const val REVEAL_START = 21.16

        /** 源时间起点（秒）。 */
        const val SOURCE_TIME = 5.0

        private const val RADIANS = PI / 180.0
        private val GLITCH_FRAMES = intArrayOf(525, 526, 528, 529)
        private val CORE_FLASH_FRAMES = intArrayOf(546, 547, 549, 550)
        private val PROCESSING_GLITCH_FRAMES = intArrayOf(479, 485, 486)
        private val COMPANY_HIDDEN_FRAMES = intArrayOf(590, 591)
        private val COMPANY_MASK_FRAMES = intArrayOf(594, 595)
        private val DATABASE_HIDDEN_FRAMES = intArrayOf(628, 629, 631, 634)
        private val ACCESS_COUNTS = intArrayOf(1, 1, 3, 4, 5, 6, 9, 11, 12, 14, 17, 18, 19, 20, 22, 23, 25, 26)
        private val WELCOME_INTRO = doubleArrayOf(1.0, 0.0, 0.28, 0.0, 1.0, 0.0, 0.0)
        private val WELCOME_INK = doubleArrayOf(0.0, 0.0, 0.2, 1.0, 0.0, 0.0, 0.25)

        @Volatile
        private var cached: FullBootTimeline? = null

        fun load(context: Context): FullBootTimeline {
            cached?.let { return it }
            val json = runCatching {
                context.assets.open("boot-tracks.json").bufferedReader().use { it.readText() }
            }.getOrNull() ?: return fromJson("{}")
            return fromJson(json).also { cached = it }
        }

        fun fromJson(raw: String): FullBootTimeline {
            val root = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
            val map = HashMap<String, List<Pair<Double, Double>>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                when (key) {
                    "brandX" -> {
                        val arr = root.optJSONArray(key) ?: continue
                        map[key] = List(arr.length()) { i -> i.toDouble() to arr.optDouble(i, 0.0) }
                    }
                    "logo.draw" -> {
                        val arr = root.optJSONArray(key) ?: continue
                        val starts = ArrayList<Pair<Double, Double>>(arr.length())
                        val ends = ArrayList<Pair<Double, Double>>(arr.length())
                        for (i in 0 until arr.length()) {
                            val row = arr.optJSONArray(i) ?: continue
                            val f = row.optDouble(0, 0.0)
                            starts += f to row.optDouble(1, 0.0)
                            ends += f to row.optDouble(2, 0.0)
                        }
                        map["logo.drawStart"] = starts
                        map["logo.drawEnd"] = ends
                    }
                    "orbit.sides" -> {
                        val arr = root.optJSONArray(key) ?: continue
                        val cols = Array(9) { ArrayList<Pair<Double, Double>>(arr.length()) }
                        for (i in 0 until arr.length()) {
                            val row = arr.optJSONArray(i) ?: continue
                            val f = row.optDouble(0, 0.0)
                            for (c in 0 until 9) cols[c] += f to row.optDouble(c + 1, 0.0)
                        }
                        for (c in 0 until 9) map["orbit.column$c"] = cols[c]
                    }
                    "orbit.orbit" -> {
                        val arr = root.optJSONArray(key) ?: continue
                        val angles = ArrayList<Pair<Double, Double>>(arr.length())
                        val radii = ArrayList<Pair<Double, Double>>(arr.length())
                        for (i in 0 until arr.length()) {
                            val row = arr.optJSONArray(i) ?: continue
                            val f = row.optDouble(0, 0.0)
                            val dx = row.optDouble(1, 0.0) - 959.5
                            val dy = row.optDouble(2, 0.0) - 539.5
                            angles += f to atan2(dy, dx)
                            radii += f to hypot(dx, dy)
                        }
                        map["orbit.angle"] = angles
                        map["orbit.radius"] = radii
                    }
                    else -> {
                        val arr = root.optJSONArray(key) ?: continue
                        map[key] = List(arr.length()) { i ->
                            val row = arr.optJSONArray(i)
                            if (row == null) 0.0 to 0.0 else row.optDouble(0, 0.0) to row.optDouble(1, 0.0)
                        }
                    }
                }
            }
            return FullBootTimeline(map)
        }

        private fun typed(text: String, frame: Int, start: Int, end: Int): String {
            if (frame < start || text.isEmpty()) return ""
            val n = if (end <= start) text.length else 1 + floor((frame - start).toDouble() * (text.length - 1) / (end - start)).toInt()
            return text.take(min(text.length, n))
        }

        private fun at(frame: Int, values: IntArray): Boolean = values.contains(frame)

        private fun progress(time: Double, start: Double, end: Double): Double =
            ((time - start) / (end - start)).coerceIn(0.0, 1.0)

        private fun ease(value: Double): Double {
            val c = value.coerceIn(0.0, 1.0)
            return c * c * (3.0 - 2.0 * c)
        }

        private fun track(keys: List<Pair<Double, Double>>, time: Double): Double {
            if (keys.isEmpty()) return 0.0
            if (time <= keys[0].first) return keys[0].second
            val last = keys.size - 1
            if (time >= keys[last].first) return keys[last].second

            fun slope(i: Int): Double =
                (keys[i + 1].second - keys[i].second) / (keys[i + 1].first - keys[i].first)

            fun tangent(i: Int): Double {
                if (i == 0 || i == last) return slope(if (i == 0) 0 else last - 1)
                val a = slope(i - 1)
                val b = slope(i)
                if (a * b <= 0.0) return 0.0
                val left = keys[i].first - keys[i - 1].first
                val right = keys[i + 1].first - keys[i].first
                val w0 = 2.0 * right + left
                val w1 = right + 2.0 * left
                return (w0 + w1) / (w0 / a + w1 / b)
            }

            var index = 0
            while (index < last && keys[index + 1].first < time) index++
            val span = keys[index + 1].first - keys[index].first
            val t = (time - keys[index].first) / span
            val sq = t * t
            val cu = sq * t
            return (2 * cu - 3 * sq + 1) * keys[index].second +
                (cu - 2 * sq + t) * span * tangent(index) +
                (-2 * cu + 3 * sq) * keys[index + 1].second +
                (cu - sq) * span * tangent(index + 1)
        }
    }
}
