package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.protocol.AnimationSpeed
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.scene3d.SceneColumnSpec
import rhine.music.database.kotlin.scene3d.Vec3
import rhine.music.database.kotlin.ui.BootTimeline
import kotlin.math.abs

class OpticalSceneControllerTest {
    private fun controllerWith(vararg columns: Pair<String, Int>): OpticalSceneController {
        val controller = OpticalSceneController()
        controller.syncColumns(
            columns.map { SceneColumnSpec(it.first, it.first, it.second) },
            columns.first().first,
        )
        return controller
    }

    /** 入场（reveal ≥ 0.8）之后才允许拖拽：把仿真时钟推到入场结束并建立一帧投影。 */
    private fun OpticalSceneController.settleEntry() {
        fastForwardForTest(2.0)
        stepAndBuildFrame(1440, 2560)
    }

    @Test
    fun heroWindowKeepsLeft4Right10Neighbours() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        controller.selectTrack(10)
        controller.detailScope = CdDetailScope.EXTENDED
        val frame = controller.stepAndBuildFrame(1440, 2560)
        val neighbours = frame.heroActors.filter { it.isNeighborDetail }
        assertTrue(neighbours.isNotEmpty())
        neighbours.forEach { actor ->
            val delta = ((actor.trackIndex - 10) % 30 + 30) % 30
            val wrapped = if (delta > 15) delta - 30 else delta
            assertTrue("邻卡偏移 $wrapped 应落在 -4..10 内", wrapped in -4..10)
        }
        assertEquals(10, frame.heroActors.first { it.isSelected }.trackIndex)
    }

    @Test
    fun horizontalDragMovesSelectionToNextColumn() {
        val controller = controllerWith("a" to 30, "b" to 20)
        controller.selectTrack(5)
        controller.settleEntry()
        val events = mutableListOf<Pair<String, Int>>()
        controller.onCellChanged = { key, idx -> events += key to idx }
        // 沿「移动一栏」的屏幕方向拖恰好一栏
        val basis = controller.dragBasisForTest()
        val startX = 720f
        val startY = 1280f
        controller.onPointerDown(startX, startY)
        controller.onPointerMove(startX + basis[0], startY + basis[1])
        controller.onPointerUp(startX + basis[0], startY + basis[1], cancelled = false)
        assertEquals("b", controller.activeColumnKey)
        assertTrue(events.any { it.first == "b" })
    }

    @Test
    fun verticalDragLoopsRowsWithoutClamp() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        val basis = controller.dragBasisForTest()
        val startX = 720f
        val startY = 1280f
        val rows = 40
        controller.onPointerDown(startX, startY)
        controller.onPointerMove(startX + basis[2] * rows, startY + basis[3] * rows)
        controller.onPointerUp(startX + basis[2] * rows, startY + basis[3] * rows, cancelled = false)
        val frame = controller.stepAndBuildFrame(1440, 2560)
        val selected = frame.heroActors.first { it.isSelected }
        // 行坐标不夹紧：40 行之后仍在同一栏内循环到第 10 首
        assertEquals(40, selected.cell.row - OpticalSceneController.FIRST_ROW)
        assertEquals(10, selected.trackIndex)
        assertEquals(10, controller.selectedTrackIndex)
    }

    @Test
    fun selectionChangeSpawnsReturningCardThatSettles() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        controller.selectTrack(5)
        var frame = controller.stepAndBuildFrame(1440, 2560)
        assertTrue("换格后旧主体应留下归位卡片", frame.heroActors.any { it.isReturning })
        controller.fastForwardForTest(3.0)
        frame = controller.stepAndBuildFrame(1440, 2560)
        assertTrue("归位卡片应在约 1 秒内并回架位", frame.heroActors.none { it.isReturning })
    }

    @Test
    fun releaseSnapsRailsBackToSelectedCell() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        val basis = controller.dragBasisForTest()
        val startX = 720f
        val startY = 1280f
        controller.onPointerDown(startX, startY)
        controller.onPointerMove(startX + basis[2] * 3.4f, startY + basis[3] * 3.4f)
        controller.onPointerUp(startX + basis[2] * 3.4f, startY + basis[3] * 3.4f, cancelled = false)
        controller.fastForwardForTest(3.0)
        val frame = controller.stepAndBuildFrame(1440, 2560)
        val selected = frame.heroActors.first { it.isSelected }
        // 轨道吸附回选中格位：主体回到相机锚点 (x = 0, z = -2.17)
        assertEquals(0f, selected.model.m[12], 0.02f)
        assertEquals(-2.17f, selected.model.m[14], 0.02f)
    }

    @Test
    fun selectedCardRisesWithItsLane() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        val frame = controller.stepAndBuildFrame(1440, 2560)
        val actor = frame.heroActors.first { it.isSelected }
        val neighbour = frame.heroActors
            .filter { it.isNeighborDetail }
            .minBy { abs(it.cell.row - actor.cell.row) }
        // 主体与同栏邻卡都含所在栏抬升 0.28，差值只剩主体抬升 0.70（±相邻格场高差）
        val gap = actor.model.m[13] - neighbour.model.m[13]
        assertTrue("选中 CD 应随所在栏一起抬起 0.28，实际差值 $gap", gap > 0.65f)
    }

    @Test
    fun reverseSelectionResumesReturningCard() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        controller.selectTrack(5)
        controller.stepAndBuildFrame(1440, 2560)
        assertTrue(frameHasReturningAt(controller, 12))
        // 立刻选回仍在归位的卡片：应接管其真实抬升，而不是从架位重新弹起
        controller.selectTrack(0)
        val frame = controller.stepAndBuildFrame(1440, 2560)
        assertTrue("原格不应再有归位副本", frame.heroActors.none { it.isReturning && it.cell.row == 12 })
        assertTrue("应接管归位卡片的抬升", frame.heroActors.first { it.isSelected }.quality > 0.9f)
    }

    private fun frameHasReturningAt(controller: OpticalSceneController, row: Int): Boolean =
        controller.stepAndBuildFrame(1440, 2560).heroActors.any { it.isReturning && it.cell.row == row }

    @Test
    fun neighbourCardsInDetailWindowArePickable() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        controller.detailScope = CdDetailScope.EXTENDED
        var hit = false
        // 3/4 视角下邻栏卡片会挡住窗口卡的正面；在卡片上沿取点，视线可越过邻栏卡片顶部
        for (offset in listOf(3.9f, 3.2f, 2.5f)) {
            for (shift in listOf(0f, 1.8f, -1.8f)) {
                controller.selectTrack(10)
                val frame = controller.stepAndBuildFrame(1440, 2560)
                val neighbour = frame.heroActors.filter { it.isNeighborDetail }.maxBy { it.cell.row }
                val vp = frame.projection * frame.view
                val ndc = vp.transformPoint(
                    Vec3(neighbour.model.m[12] + shift, neighbour.model.m[13] + offset, neighbour.model.m[14]),
                )
                val px = (ndc.x * 0.5f + 0.5f) * 1440f
                val py = (1f - (ndc.y * 0.5f + 0.5f)) * 2560f
                controller.onPointerDown(px, py)
                controller.onPointerUp(px, py, cancelled = false)
                val picked = controller.stepAndBuildFrame(1440, 2560)
                    .heroActors.first { it.isSelected }.cell
                if (picked.lane == neighbour.cell.lane && picked.row == neighbour.cell.row) {
                    hit = true
                    break
                }
            }
            if (hit) break
        }
        assertTrue("窗口邻卡应可点选（点在卡片上沿时不应被邻栏实例卡挡住）", hit)
    }

    @Test
    fun coverIdsAreStablePerColumn() {
        val controller = controllerWith("a" to 30, "b" to 20)
        val a0 = controller.coverId("a", 0)
        val b0 = controller.coverId("b", 0)
        assertTrue(a0 >= 0 && b0 >= 0)
        assertTrue(a0 != b0)
        controller.syncColumns(
            listOf(SceneColumnSpec("a", "a", 30), SceneColumnSpec("b", "b", 20)),
            "b",
        )
        assertEquals(a0, controller.coverId("a", 0))
        assertEquals(b0, controller.coverId("b", 0))
        assertEquals("b", controller.activeColumnKey)
        assertEquals(-1, controller.coverId("missing", 0))
    }

    @Test
    fun cdRotationSpeedScalesDiscRotationIndependently() {
        fun firstDiscAngle(cdSpeed: Float, animationSpeed: Float): Float {
            val controller = controllerWith("a" to 30)
            controller.isPlaying = true
            controller.discRotationEnabled = true
            controller.cdRotationSpeed = cdSpeed
            controller.animationSpeed = animationSpeed
            val frame = controller.stepAndBuildFrame(1440, 2560)
            return frame.heroActors.first { it.isSelected }.discAngle
        }
        val current = firstDiscAngle(1f, 1f)
        val half = firstDiscAngle(0.5f, 1f)
        assertTrue(current > 0f)
        assertEquals(current / 2f, half, 1e-4f)
        // 其他动画速度不再影响唱片旋转
        assertEquals(current, firstDiscAngle(1f, 0.5f), 1e-6f)
    }

    @Test
    fun animationSpeedEnumAnchorsCurrentSpeedAtTwoX() {
        assertEquals(AnimationSpeed.FASTEST, RhineAppSettings().animationSpeed)
        assertEquals(AnimationSpeed.HALF, RhineAppSettings().cdRotationSpeed)
        assertEquals(1f, AnimationSpeed.FASTEST.scale, 1e-6f)
        assertEquals(0.5f, AnimationSpeed.NORMAL.scale, 1e-6f)
        assertEquals(AnimationSpeed.NORMAL, AnimationSpeed.fromId("unknown"))
        assertEquals(AnimationSpeed.FASTEST, AnimationSpeed.fromId("2x"))
    }

    private fun OpticalSceneController.selectedActorZ(): Float =
        stepAndBuildFrame(1440, 2560).heroActors.first { it.isSelected }.model.m[14]

    @Test
    fun bootClockRunsAndStopsAtDuration() {
        val controller = controllerWith("a" to 30)
        controller.startBoot()
        assertTrue(controller.bootActive)
        assertEquals(0.0, controller.bootElapsed, 1e-9)

        controller.fastForwardForTest(2.0)
        assertTrue("2.0 秒仍在开屏前段", controller.bootActive)
        assertTrue("开屏时间轴应推进到 2.0 秒", controller.bootElapsed in 1.99..2.01)

        controller.fastForwardForTest(2.0)
        assertFalse("超过 3.28 秒应切回 archive", controller.bootActive)
        assertEquals(BootTimeline.DURATION, controller.bootElapsed, 1e-9)
    }

    @Test
    fun bootHoldsSceneFrozenUntilRevealStart() {
        val controller = controllerWith("a" to 30)
        controller.startBoot()
        controller.fastForwardForTest(1.0)
        val frozen = controller.selectedActorZ()
        controller.fastForwardForTest(1.0)
        assertEquals("2.68 秒前 3D 场景应完全冻结", frozen, controller.selectedActorZ(), 1e-4f)

        // 跨过 2.68 秒后按 archive 视角暖场，卡片从入场深度飞入。
        controller.fastForwardForTest(1.0)
        assertTrue("放行后卡片应开始入场", controller.selectedActorZ() > frozen + 8f)
    }

    @Test
    fun skipBootEndsTheAnimationImmediately() {
        val controller = controllerWith("a" to 30)
        controller.startBoot()
        controller.fastForwardForTest(1.0)
        val frozen = controller.selectedActorZ()
        controller.skipBoot()
        assertFalse(controller.bootActive)
        assertEquals(BootTimeline.DURATION, controller.bootElapsed, 1e-9)
        controller.fastForwardForTest(1.0)
        assertTrue("跳过后应立即入场", controller.selectedActorZ() > frozen + 8f)
    }

    @Test
    fun bootClockFollowsWallTimeNotAnimationSpeed() {
        val controller = controllerWith("a" to 30)
        controller.animationSpeed = 0.25f
        controller.startBoot()
        // 场景步长 0.25 秒对应墙钟 1 秒：开屏固定 3.28 秒墙钟，不随动画速度缩放。
        controller.advanceForTest(seconds = 0.25, rawSeconds = 1.0)
        assertEquals(1.0, controller.bootElapsed, 1e-9)
        assertTrue(controller.bootActive)
    }

    @Test
    fun bootBlocksBrowsingWhileTheSceneIsFrozen() {
        val controller = controllerWith("a" to 30)
        var taps = 0
        controller.onCellTapped = { _, _ -> taps++ }
        controller.startBoot()
        controller.fastForwardForTest(1.0)
        controller.stepAndBuildFrame(1440, 2560)
        controller.onPointerDown(720f, 1280f)
        controller.onPointerUp(720f, 1280f, cancelled = false)
        assertEquals("冻结期间点击不应被拾取", 0, taps)
    }
}
