package rhine.music.database.kotlin.scene3d

import rhine.music.database.kotlin.protocol.CdDetailScope
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class CellCoord(val lane: Int, val row: Int)

data class CardActorState(
    val cell: CellCoord,
    val model: Mat4,
    val quality: Float,
    val clarity: Float,
    val theme: Float,
    val isSelected: Boolean,
    val isNeighborDetail: Boolean,
    val discAngle: Float,
    val songIndex: Int,
)

data class RackInstanceData(
    val matrices: FloatArray,
    val states: FloatArray,
    val instanceCount: Int,
)

data class SceneFrameSnapshot(
    val view: Mat4,
    val projection: Mat4,
    val aoProjection: Mat4,
    val eye: Vec3,
    val fogColor: Vec3,
    val backgroundColor: Vec3,
    val fogNear: Float,
    val fogFar: Float,
    val theme: Float,
    val detail: Float,
    val songPanelTop: Float,
    val emitterWorld: Mat4,
    val emitterInverse: Mat4,
    val lightPower: Float,
    val floorModel: Mat4,
    val floorColor: Vec3,
    val rackInstances: RackInstanceData,
    val heroActors: List<CardActorState>,
)

/**
 * 纯 Kotlin 3D 光学 CD 架控制器：
 * 等价移植 SceneMotion / NativeSceneCamera / NativeSceneUpdate 的场高波浪、
 * 焦点抽拉、同列邻卡保留完整盒体细节、纵深浏览偏移与惯性滚动物理。
 */
class OpticalSceneController {
    @Volatile
    var isPlaying: Boolean = false

    @Volatile
    var targetDarkTheme: Boolean = true

    @Volatile
    var targetDetailMode: Boolean = false

    @Volatile
    var detailScope: CdDetailScope = CdDetailScope.EXTENDED

    @Volatile
    var discRotationEnabled: Boolean = true

    @Volatile
    var reducedMotion: Boolean = false

    @Volatile
    var trackCount: Int = 30

    @Volatile
    var selectedTrackIndex: Int = 0
        private set

    var onTrackChanged: ((Int) -> Unit)? = null

    private var lastTimeNs: Long = 0L
    private var simTimeSec: Double = 0.0

    // 焦点与纵向浏览轨道
    private var selectedLane = 2
    private var selectedRow = 12
    private var rowScroll = 0.0
    private var scrollVelocity = 0.0
    private var dragging = false
    private var liftValue = 0.42
    private var detailProgress = 0.0
    private var discAngle = 0f

    private var themeValue = 1.0
    private var themeFrom = 1.0
    private var themeStartSec = -10.0

    private var eye = Vec3(-12f, 22f, 65f)
    private var aim = Vec3(0f, -1f, -2.17f)
    private var fovDeg = 18f

    fun toggleTheme() {
        val next = if (targetDarkTheme) 0.0 else 1.0
        targetDarkTheme = !targetDarkTheme
        themeFrom = themeValue
        themeStartSec = simTimeSec
        themeTarget = next
    }

    private var themeTarget = 1.0

    fun setThemeDark(dark: Boolean) {
        if (dark == targetDarkTheme) return
        targetDarkTheme = dark
        themeFrom = themeValue
        themeStartSec = simTimeSec
        themeTarget = if (dark) 1.0 else 0.0
    }

    fun selectTrack(index: Int) {
        val count = max(1, trackCount)
        val clamped = ((index % count) + count) % count
        val delta = clamped - selectedTrackIndex
        selectedTrackIndex = clamped
        rowScroll = (rowScroll + delta).coerceIn(-12.0, (count - 1).toDouble())
        scrollVelocity = 0.0
        selectedRow = 12 + clamped
        liftValue = 0.08
    }

    fun onDragStart() {
        dragging = true
        scrollVelocity = 0.0
    }

    fun onDragDelta(dyPx: Float, viewHeight: Float) {
        if (viewHeight <= 1f) return
        // 纵向手指滑动驱动 CD 队列切换
        val deltaRows = -(dyPx / viewHeight) * 14.0
        val count = max(1, trackCount)
        rowScroll = (rowScroll + deltaRows).coerceIn(0.0, (count - 1).toDouble())
        updateSelectedFromScroll()
    }

    fun onDragEnd(velocityYPxPerSec: Float, viewHeight: Float) {
        dragging = false
        if (viewHeight > 1f) {
            scrollVelocity = -(velocityYPxPerSec / viewHeight) * 10.0
        }
    }

    fun stepTrack(delta: Int) {
        val count = max(1, trackCount)
        val next = ((selectedTrackIndex + delta) % count + count) % count
        selectTrack(next)
        onTrackChanged?.invoke(next)
    }

    private fun updateSelectedFromScroll() {
        val count = max(1, trackCount)
        val snapped = rowScroll.roundToInt().coerceIn(0, count - 1)
        if (snapped != selectedTrackIndex) {
            selectedTrackIndex = snapped
            selectedRow = 12 + snapped
            liftValue = 0.16
            onTrackChanged?.invoke(snapped)
        }
    }

    fun replayInitAnimation() {
        simTimeSec = 0.0
        liftValue = -0.35
        discAngle = 0f
    }

    private fun smooth(value: Double): Double {
        val c = value.coerceIn(0.0, 1.0)
        return c * c * c * (10.0 + c * (-15.0 + 6.0 * c))
    }

    private fun ease(value: Double): Double {
        val c = value.coerceIn(0.0, 1.0)
        return c * c * (3.0 - 2.0 * c)
    }

    private fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t

    private fun bell(v: Double, width: Double): Double = exp(-0.5 * (v / width) * (v / width))

    private fun settlingWave(distance: Double): Double {
        val age = 26.56 - 25.05 - abs(distance) * 0.065
        val envelope = max(-0.42, 2.15 - 0.17 * (sqrt(distance * distance + 1.0) - 1.0))
        val ring = if (age > 0) sin(age * 5.1) * exp(-age * 1.3) else 0.0
        return envelope * (smooth(age / 0.62) + 0.18 * ring * smooth(age / 0.16))
    }

    private fun fieldHeight(row: Double, lane: Double): Double {
        val strength = 0.25 + 0.75 * bell(lane - selectedLane.toDouble(), 0.55)
        val shoulder = 12.0 + rowScroll
        val breathing = if (reducedMotion) 0.0 else (
            0.075 * sin(simTimeSec * 2.0 * PI / 8.0 + row * 0.3 - lane * 0.45) +
                0.027 * sin(simTimeSec * 2.0 * PI / 13.0 - row * 0.17 + lane * 0.3)
            ) * 0.45
        return settlingWave(row - shoulder) * strength + breathing
    }

    private fun themeSample(row: Int, lane: Int): Float {
        val age = simTimeSec - themeStartSec
        if (age >= 1.18) return themeTarget.toFloat()
        val delay = min(0.6, abs(row - selectedRow) * 0.034 + abs(lane - selectedLane) * 0.11)
        val t = ease((age - delay) / 0.58)
        return lerp(themeFrom, themeTarget, t).toFloat()
    }

    fun stepAndBuildFrame(width: Int, height: Int): SceneFrameSnapshot {
        val now = System.nanoTime()
        val dt = if (lastTimeNs == 0L) 0.016 else ((now - lastTimeNs) / 1e9).coerceIn(0.001, 0.05)
        lastTimeNs = now
        simTimeSec += dt

        if (!dragging) {
            if (abs(scrollVelocity) > 0.02) {
                val count = max(1, trackCount)
                rowScroll = (rowScroll + scrollVelocity * dt).coerceIn(0.0, (count - 1).toDouble())
                scrollVelocity *= exp(-dt * 6.5)
                updateSelectedFromScroll()
            } else {
                scrollVelocity = 0.0
                val snapTarget = selectedTrackIndex.toDouble()
                rowScroll = lerp(rowScroll, snapTarget, 1.0 - exp(-dt * 12.0))
            }
        }

        // 选中唱片拔起 0.42u（详情视角抬升至 4.05u）露出内盘封面
        val liftTarget = if (targetDetailMode) 4.05 else 0.42
        val animRate = if (reducedMotion) 20.0 else 7.5
        val camRate = if (reducedMotion) 20.0 else 8.0
        liftValue = lerp(liftValue, liftTarget, 1.0 - exp(-dt * animRate))
        val cameraTargetDetail = smooth((liftValue - 0.4) / (4.05 - 0.4))
        detailProgress = lerp(detailProgress, cameraTargetDetail, 1.0 - exp(-dt * camRate))
        val detail = detailProgress.toFloat()
        if (isPlaying && discRotationEnabled) {
            discAngle = ((discAngle + dt.toFloat() * 0.9f) % (2f * PI.toFloat()))
        }

        themeValue = lerp(themeFrom, themeTarget, ease((simTimeSec - themeStartSec) / 0.85))
        val bgTheme = themeValue.toFloat()

        // 相机参数对齐 NativeSceneCamera.cpp
        val w = max(1, width).toFloat()
        val h = max(1, height).toFloat()
        val aspect = w / h
        val portrait = aspect < 1.05f
        val rad = (PI / 180.0).toFloat()
        val yaw = 59.0f * rad
        val elevation = 19.0f * rad
        val archiveDir = Vec3(
            -sin(yaw) * cos(elevation),
            sin(elevation),
            cos(yaw) * cos(elevation),
        ).normalized()
        val detailDir = Vec3(0f, 0f, 1f)
        val direction = archiveDir.lerp(detailDir, detail).normalized()
        val right = Vec3(0f, 1f, 0f).cross(direction).normalized()
        val up = direction.cross(right).normalized()

        val trackX = (selectedLane - 2) * 5.2f
        val selectedBaseY = -4.6 + fieldHeight(selectedRow.toDouble(), selectedLane.toDouble())
        val actorPos = Vec3(0f, (selectedBaseY + liftValue).toFloat(), -2.17f - (rowScroll - selectedTrackIndex).toFloat() * 0.62f)
        val selectedSlope = (
            fieldHeight(selectedRow + 0.5, selectedLane.toDouble()) -
                fieldHeight(selectedRow - 0.5, selectedLane.toDouble())
            ).toFloat()
        val actorRotX = selectedSlope * 0.024f * (1f - detail)
        val actorModel = Mat4.compose(actorPos, rx = actorRotX)

        val baseSpan = lerp(7.33, 5.9, detailProgress)
        val portraitDetailSpan = max(6.3 / aspect, 3.7 * h / max(100.0, 0.54 * h - 156.0))
        val viewSpan = if (portrait) max(baseSpan, lerp(8.4 / aspect, portraitDetailSpan, detailProgress))
        else max(baseSpan, baseSpan * (16.0 / 9.0) / aspect)
        val distance = lerp(140.0, 72.0, detailProgress)
        val baseline = settlingWave(0.0)
        var cameraAim = Vec3(
            0f,
            (-4.6 + baseline + 0.4 + 1.85).toFloat(),
            -2.17f,
        )
        if (portrait) {
            val pixelScale = h / viewSpan.toFloat()
            cameraAim += up * (((0.26f - 0.5f) * h) / pixelScale)
        }
        val detailAnchorY = if (portrait) (0.27f + 34f / h) else 0.49f
        val pixelScale = h / viewSpan.toFloat()
        val detailAim = (actorPos + Vec3(0f, 1.85f, 0f)) +
            up * (((detailAnchorY - 0.5f) * h) / pixelScale)
        cameraAim = cameraAim.lerp(detailAim, detail)

        val desiredEye = cameraAim + direction * distance.toFloat()
        val camBlend = (1.0 - exp(-dt * 8.0)).toFloat()
        eye = eye.lerp(desiredEye, camBlend)
        aim = aim.lerp(cameraAim, camBlend)
        val targetFov = (2.0 * atan(viewSpan / (2.0 * distance)) / rad).toFloat()
        fovDeg = fovDeg + (targetFov - fovDeg) * camBlend

        val renderedDist = (eye - aim).length()
        val fogNear = renderedDist + lerp(5.0 - 4.0 * bgTheme, -1.0, detailProgress).toFloat()
        val fogFar = renderedDist + lerp(25.0 - 9.0 * bgTheme, 12.0, detailProgress).toFloat()

        val projection = Mat4.perspective(fovDeg, aspect, 5f, 300f)
        val archiveOffset = (1.0 - smooth((detailProgress - 0.25) / 0.55)).toFloat()
        projection.m[8] += 0.16f * archiveOffset
        projection.m[9] += 0.20f * archiveOffset
        val aoProjection = Mat4(projection.m.copyOf())
        val view = Mat4.viewLookAt(eye, aim)
        val frustum = Frustum(projection * view)

        // 构建周围 CD 槽位实例 + 前景主列完整盒体成员（选定卡 & 上下 4 张邻卡保留完整盒体与内盘细节）
        val instMatrices = ArrayList<Float>(160 * 16)
        val instStates = ArrayList<Float>(160 * 4)
        val heroActors = mutableListOf<CardActorState>()

        val minLane = -1
        val maxLane = 5
        val minRow = selectedRow - 18
        val maxRow = selectedRow + 24

        for (lane in minLane..maxLane) {
            for (row in minRow..maxRow) {
                val x = (lane - 2) * 5.2f - trackX
                val z = (row - 15.5f) * 0.62f - (rowScroll.toFloat() * 0.62f)
                val y = (-4.6 + fieldHeight(row.toDouble(), lane.toDouble())).toFloat()
                val pos = Vec3(x, y, z)
                if (!frustum.intersectsAabb(
                        Vec3(pos.x - 3.2f, pos.y - 0.5f, pos.z - 1.6f),
                        Vec3(pos.x + 3.2f, pos.y + 4.4f, pos.z + 1.6f),
                    )
                ) {
                    continue
                }
                val slope = (fieldHeight(row + 0.5, lane.toDouble()) - fieldHeight(row - 0.5, lane.toDouble())).toFloat()
                val rowDelta = row - selectedRow
                val cellTheme = themeSample(row, lane)

                if (lane == selectedLane && rowDelta == 0) {
                    heroActors += CardActorState(
                        cell = CellCoord(lane, row),
                        model = actorModel,
                        quality = 1f,
                        clarity = 1f,
                        theme = cellTheme,
                        isSelected = true,
                        isNeighborDetail = false,
                        discAngle = discAngle,
                        songIndex = selectedTrackIndex,
                    )
                    continue
                }
                // 「全视野」保留左边 4 张与右边 8 张完整盒体及封面细节；「仅显示选中 CD」仅保留焦点卡细节
                if (detailScope == CdDetailScope.EXTENDED && lane == selectedLane && rowDelta in -4..8) {
                    val idx = ((selectedTrackIndex + rowDelta) % max(1, trackCount) + max(1, trackCount)) % max(1, trackCount)
                    heroActors += CardActorState(
                        cell = CellCoord(lane, row),
                        model = Mat4.compose(pos, rx = slope * 0.024f),
                        quality = 1f,
                        clarity = 0f,
                        theme = cellTheme,
                        isSelected = false,
                        isNeighborDetail = true,
                        discAngle = 0f,
                        songIndex = idx,
                    )
                    continue
                }

                val model = Mat4.compose(pos, rx = slope * 0.024f)
                for (f in model.m) instMatrices.add(f)
                instStates.add(0f) // quality
                instStates.add(0f) // clarity
                instStates.add(cellTheme)
                instStates.add(0f) // instanced rack mode
            }
        }

        // 远 -> 近排序主列焦点与邻近卡片，确保半透明玻璃外壳叠加顺序正确
        heroActors.sortByDescending { actor ->
            val p = Vec3(actor.model.m[12], actor.model.m[13], actor.model.m[14])
            (p - eye).lengthSquared()
        }

        val (bgLightR, bgLightG, bgLightB) = BakedAssets.srgbHexToLinear(0xEAE5E1)
        val (bgDarkR, bgDarkG, bgDarkB) = BakedAssets.srgbHexToLinear(0x11181B)
        val (fogDarkR, fogDarkG, fogDarkB) = BakedAssets.srgbHexToLinear(0x263136)
        val (floorLightR, floorLightG, floorLightB) = BakedAssets.srgbHexToLinear(0xD8C9B9)
        val (floorDarkR, floorDarkG, floorDarkB) = BakedAssets.srgbHexToLinear(0x192125)

        val fogColor = Vec3(
            bgLightR + (fogDarkR - bgLightR) * bgTheme,
            bgLightG + (fogDarkG - bgLightG) * bgTheme,
            bgLightB + (fogDarkB - bgLightB) * bgTheme,
        )
        val backgroundColor = Vec3(
            bgLightR + (bgDarkR - bgLightR) * bgTheme,
            bgLightG + (bgDarkG - bgLightG) * bgTheme,
            bgLightB + (bgDarkB - bgLightB) * bgTheme,
        )
        val floorColor = Vec3(
            floorLightR + (floorDarkR - floorLightR) * bgTheme,
            floorLightG + (floorDarkG - floorLightG) * bgTheme,
            floorLightB + (floorDarkB - floorLightB) * bgTheme,
        )

        return SceneFrameSnapshot(
            view = view,
            projection = projection,
            aoProjection = aoProjection,
            eye = eye,
            fogColor = fogColor,
            backgroundColor = backgroundColor,
            fogNear = fogNear,
            fogFar = fogFar,
            theme = bgTheme,
            detail = detailProgress.toFloat(),
            songPanelTop = lerp(0.58, 0.51, detailProgress).toFloat(),
            emitterWorld = actorModel,
            emitterInverse = actorModel.inverse(),
            lightPower = 1f,
            floorModel = Mat4.compose(Vec3(0f, -4.63f, 0f), rx = (-PI / 2.0).toFloat()),
            floorColor = floorColor,
            rackInstances = RackInstanceData(
                matrices = instMatrices.toFloatArray(),
                states = instStates.toFloatArray(),
                instanceCount = instStates.size / 4,
            ),
            heroActors = heroActors,
        )
    }
}
