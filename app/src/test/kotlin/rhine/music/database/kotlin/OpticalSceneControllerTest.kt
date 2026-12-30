package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.protocol.AnimationSpeed
import rhine.music.database.kotlin.protocol.BootAnimationStyle
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.scene3d.SceneColumnSpec
import rhine.music.database.kotlin.scene3d.Vec3
import rhine.music.database.kotlin.scene3d.isArchiveSceneOccluded
import rhine.music.database.kotlin.ui.BootTimeline
import rhine.music.database.kotlin.ui.FullBootTimeline
import rhine.music.database.kotlin.ui.MainNavTab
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
        assertEquals(AnimationSpeed.NORMAL, RhineAppSettings().cdRotationSpeed)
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
        controller.startBoot(BootAnimationStyle.SHORT)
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
    fun fullBootDefaultsToUpstream22sAndFreezesUntilRevealStart() {
        val controller = controllerWith("a" to 30)
        controller.startBoot() // 默认完整版
        assertTrue(controller.bootActive)
        assertEquals(FullBootTimeline.DURATION, controller.bootDuration, 1e-9)
        controller.fastForwardForTest(1.0)
        val frozen = controller.selectedActorZ()
        controller.fastForwardForTest(19.0)
        assertTrue("20.0 秒仍在完整开屏中", controller.bootActive)
        assertEquals("21.16 秒前 3D 场景应冻结", frozen, controller.selectedActorZ(), 1e-4f)

        controller.fastForwardForTest(2.5)
        assertFalse("超过 21.92 秒应自动结束", controller.bootActive)
        assertEquals(FullBootTimeline.DURATION, controller.bootElapsed, 1e-9)
    }

    @Test
    fun bootHoldsSceneFrozenUntilRevealStart() {
        val controller = controllerWith("a" to 30)
        controller.startBoot(BootAnimationStyle.SHORT)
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
        controller.startBoot(BootAnimationStyle.SHORT)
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

    // ------------------------------------------------------------------
    // 按需渲染：needsFrame() 与失效通知
    // ------------------------------------------------------------------

    /** 模拟真实渲染循环：连续出帧直到场景静止（相机收敛必须靠真实帧推进）。 */
    private fun OpticalSceneController.renderUntilStill(maxFrames: Int = 4000): Int {
        var frames = 0
        while (frames < maxFrames && needsFrame()) {
            stepAndBuildFrame(1440, 2560)
            frames++
        }
        return frames
    }

    /** 场景完全静止：在减弱动效模式下入场结束、所有弹簧 / 过渡收敛并停帧（正常模式会对齐上游保留资料库呼吸）。 */
    private fun OpticalSceneController.settleStill() {
        reducedMotion = true
        settleEntry()
        fastForwardForTest(6.0)
        stepAndBuildFrame(1440, 2560)
        renderUntilStill()
    }

    @Test
    fun stillSceneNeedsNoMoreFrames() {
        val controller = controllerWith("a" to 30)
        controller.settleStill()
        assertFalse("完全静止的场景不应再请求下一帧", controller.needsFrame())
    }

    @Test
    fun bootTimelineKeepsRequestingFrames() {
        val controller = controllerWith("a" to 30)
        controller.startBoot()
        controller.fastForwardForTest(1.0)
        controller.stepAndBuildFrame(1440, 2560)
        assertTrue("开屏时间轴运行期间必须持续出帧", controller.needsFrame())
    }

    @Test
    fun playingDiscKeepsRequestingFrames() {
        val controller = controllerWith("a" to 30)
        controller.settleStill()
        assertFalse(controller.needsFrame())
        controller.isPlaying = true
        assertTrue("唱片在转时必须持续出帧", controller.needsFrame())
        controller.isPlaying = false
        controller.discRotationEnabled = false
        assertFalse("唱片不再转动后可以停帧", controller.needsFrame())
    }

    @Test
    fun pointerInteractionKeepsRequestingFrames() {
        val controller = controllerWith("a" to 30)
        controller.settleStill()
        assertFalse(controller.needsFrame())
        controller.onPointerDown(720f, 1280f)
        assertTrue("指针按下期间必须持续出帧", controller.needsFrame())
        controller.onPointerCancel()
        controller.fastForwardForTest(3.0)
        controller.stepAndBuildFrame(1440, 2560)
        controller.renderUntilStill()
        assertFalse("手势结束后应收敛到静止", controller.needsFrame())
    }

    @Test
    fun unconvergedSpringKeepsRequestingFrames() {
        val controller = controllerWith("a" to 30)
        controller.settleStill()
        assertFalse(controller.needsFrame())
        controller.selectTrack(5)
        assertTrue("换格后弹簧尚未收敛，必须持续出帧", controller.needsFrame())
    }

    @Test
    fun detailTransitionKeepsRequestingFrames() {
        val controller = controllerWith("a" to 30)
        controller.settleStill()
        controller.targetDetailMode = true
        assertTrue("详情页过渡期间必须持续出帧", controller.needsFrame())
        controller.fastForwardForTest(6.0)
        controller.stepAndBuildFrame(1440, 2560)
        controller.renderUntilStill()
        assertFalse("详情过渡收敛后可以停帧", controller.needsFrame())
    }

    @Test
    fun archiveAndOverviewBreatheLikeUpstream() {
        val controller = controllerWith("a" to 30, "b" to 30, "c" to 30)
        controller.settleEntry()
        // 空闲超过 2.5s 后普通资料库开始呼吸，主体高度随时间缓慢起伏。
        controller.fastForwardForTest(3.0)
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        repeat(16) {
            val y = controller.stepAndBuildFrame(1440, 2560).heroActors.first { it.isSelected }.model.m[13]
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            controller.fastForwardForTest(0.5)
        }
        val archiveSpan = maxY - minY
        assertTrue("普通资料库空闲后应持续呼吸出帧", controller.needsFrame())
        assertTrue("普通资料库 CD 应随呼吸律动（span=$archiveSpan）", archiveSpan > 0.05f)

        // 进入俯瞰后按上游 4.2x 振幅与 1.85x 节奏持续呼吸，并保持出帧。
        assertTrue(controller.openOverview())
        controller.fastForwardForTest(2.0)
        var minOy = Float.POSITIVE_INFINITY
        var maxOy = Float.NEGATIVE_INFINITY
        repeat(16) {
            val y = controller.stepAndBuildFrame(1440, 2560).heroActors.first { it.isSelected }.model.m[13]
            if (y < minOy) minOy = y
            if (y > maxOy) maxOy = y
            controller.fastForwardForTest(0.4)
        }
        val overviewSpan = maxOy - minOy
        assertTrue("俯瞰模式应持续呼吸出帧", controller.needsFrame())
        assertTrue("俯瞰模式 CD 跃动幅度应明显大于普通模式（overview=$overviewSpan archive=$archiveSpan）", overviewSpan > archiveSpan * 2.0f)
    }

    @Test
    fun overviewFastFlingKeepsCameraCenteredRacksLabelsAndNoOrphanHero() {
        val controller = OpticalSceneController()
        val specs = (1..24).map { SceneColumnSpec("pl-$it", "歌单 $it", 20) }
        assertTrue(controller.openDatasetOverview(specs, initialKey = "pl-12"))
        controller.fastForwardForTest(2.0)
        controller.stepAndBuildFrame(1216, 2688)

        // 模拟快速甩滑跨 6 排：actorLane 立即跳走，但阻尼相机仍滞留在原处附近。
        controller.stepOverview(-6)
        val midFrame = controller.stepAndBuildFrame(1216, 2688)
        val ui = controller.overviewUiState()!!
        val overview3d = midFrame.overview3d!!
        assertTrue("camera-centered labels should stay visible during fling", overview3d.labels.isNotEmpty())
        val centerLabel = overview3d.labels.minBy { abs(it.model.m[12] + 1.85f) }
        val centerLane = centerLabel.lane
        // 相机中心两侧都应有连续的 3D 机架矩阵（不再被 actorLane ± 4 切空）。
        val rackXs = (0 until midFrame.rackInstances.instanceCount).map {
            midFrame.rackInstances.matrices[it * 16 + 12]
        }
        assertTrue("相机左侧应仍有连续 CD 机架", rackXs.any { it < -OpticalSceneController.LANE_PITCH * 0.5f })
        assertTrue("相机右侧应仍有连续 CD 机架", rackXs.any { it > OpticalSceneController.LANE_PITCH * 0.5f })
        assertTrue("相机中心右侧多排应有连续 CD 机架", rackXs.any { it > OpticalSceneController.LANE_PITCH * 2.0f })
        assertTrue("准星附近应有 3D 编号标牌", overview3d.indexItems.any { it.code >= 1f && abs(it.model.m[12] + 1.85f) < OpticalSceneController.LANE_PITCH * 0.6f })
        val railXs = overview3d.indexItems.filter { it.code == -2f }.map { it.model.m[12] + 1.85f }
        assertTrue("全息轨道应覆盖相机中心左侧", railXs.any { it < -OpticalSceneController.LANE_PITCH })
        assertTrue("全息轨道应覆盖相机中心右侧", railXs.any { it > OpticalSceneController.LANE_PITCH })
        assertTrue("UI 状态应以相机中心为锚点", ui.entries.any { it.lane == centerLane })
        midFrame.heroActors.forEach { actor ->
            assertTrue(
                "不应在视野范围外出现孤立悬浮 CD（lane=${actor.cell.lane}, center=$centerLane）",
                abs(actor.cell.lane - centerLane) <= OpticalSceneController.OVERVIEW_RACKS_PER_SIDE + 2,
            )
        }
    }

    @Test
    fun archiveIdleBreathingWakesUpInRealRenderLoopAfterScrollingWhenPaused() {
        val controller = controllerWith("a" to 30)
        controller.isPlaying = false
        controller.reducedMotion = false
        controller.settleEntry()
        // 拖滑一次后松手，模拟暂停状态下刚停止交互（lastInteraction 被刷新，idleGain 接近 0）。
        val basis = controller.dragBasisForTest()
        controller.onPointerDown(540f, 960f)
        controller.onPointerMove(540f + basis[2] * 2f, 960f + basis[3] * 2f)
        controller.onPointerUp(540f + basis[2] * 2f, 960f + basis[3] * 2f, cancelled = false)

        var stoppedEarly = false
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        // 模拟 RENDERMODE_WHEN_DIRTY：只有 needsFrame() 为真时才会继续推进下一帧（每帧 0.05s，共 6.0s）。
        for (frameIdx in 0 until 120) {
            if (!controller.needsFrame()) {
                stoppedEarly = true
                break
            }
            controller.advanceForTest(0.05, 0.05)
            val snap = controller.stepAndBuildFrame(1080, 1920)
            if (frameIdx >= 60) {
                val y = snap.heroActors.first { it.isSelected }.model.m[13]
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        assertFalse("暂停状态下等待 2.5s 呼吸冷却期时不应提前停帧死锁", stoppedEarly)
        assertTrue("暂停静止 3s~6s 后 CD 应自动恢复呼吸跃动（span=${maxY - minY}）", maxY - minY > 0.05f)
    }

    @Test
    fun stillSceneFreezesAmbientBreathing() {
        val controller = controllerWith("a" to 30)
        controller.settleStill()
        val first = controller.stepAndBuildFrame(1440, 2560).heroActors.first { it.isSelected }.model.m
        val second = controller.stepAndBuildFrame(1440, 2560).heroActors.first { it.isSelected }.model.m
        // 减弱动效静止时环境量（呼吸 / 扫描时间）冻结：主体位置一帧不动。
        assertEquals(first[12].toDouble(), second[12].toDouble(), 1e-6)
        assertEquals(first[13].toDouble(), second[13].toDouble(), 1e-6)
        assertEquals(first[14].toDouble(), second[14].toDouble(), 1e-6)
    }

    @Test
    fun ambientFreezeDoesNotJumpWhenSceneResumes() {
        val controller = controllerWith("a" to 30)
        controller.settleStill()
        val still = controller.stepAndBuildFrame(1440, 2560).heroActors.first { it.isSelected }.model.m[13]
        // 重新交互：环境量从冻结值继续，不会突然归零造成跳变。
        controller.onPointerDown(720f, 1280f)
        val resumed = controller.stepAndBuildFrame(1440, 2560).heroActors.first { it.isSelected }.model.m[13]
        assertTrue("恢复动画时主体不应跳变（实际位移 ${still - resumed}）", abs(still - resumed) < 0.05f)
        controller.onPointerCancel()
    }

    @Test
    fun sceneEntryPointsRequestRedraw() {
        val controller = controllerWith("a" to 30)
        var invalidations = 0
        controller.onInvalidate = { invalidations++ }
        fun assertInvalidated(name: String, block: () -> Unit) {
            val before = invalidations
            block()
            assertTrue("$name 必须请求重绘", invalidations > before)
        }
        assertInvalidated("syncColumns") {
            controller.syncColumns(listOf(SceneColumnSpec("a", "a", 30), SceneColumnSpec("b", "b", 20)), "b")
        }
        assertInvalidated("selectTrack") { controller.selectTrack(3) }
        assertInvalidated("stepTrack") { controller.stepTrack(1) }
        assertInvalidated("isPlaying") { controller.isPlaying = true }
        assertInvalidated("targetDarkTheme") { controller.targetDarkTheme = false }
        assertInvalidated("targetDetailMode") { controller.targetDetailMode = true }
        assertInvalidated("panelTopRatio") { controller.panelTopRatio = 0.4f }
        assertInvalidated("detailScope") { controller.detailScope = CdDetailScope.SELECTED_ONLY }
        assertInvalidated("discRotationEnabled") { controller.discRotationEnabled = false }
        assertInvalidated("reducedMotion") { controller.reducedMotion = true }
        assertInvalidated("animationSpeed") { controller.animationSpeed = 0.5f }
        assertInvalidated("cdRotationSpeed") { controller.cdRotationSpeed = 2f }
        assertInvalidated("trackCount") { controller.trackCount = 30 }
        assertInvalidated("startBoot") { controller.startBoot() }
        assertInvalidated("skipBoot") { controller.skipBoot() }
        assertInvalidated("toggleTheme") { controller.toggleTheme() }
        assertInvalidated("setThemeDark") { controller.setThemeDark(!controller.targetDarkTheme) }
        assertInvalidated("onPointerDown") { controller.onPointerDown(720f, 1280f) }
        assertInvalidated("onPointerMove") { controller.onPointerMove(730f, 1280f) }
        assertInvalidated("onPointerUp") { controller.onPointerUp(730f, 1280f, cancelled = false) }
        assertInvalidated("onPointerCancel") { controller.onPointerCancel() }
    }

    @Test
    fun unchangedPropertySettersDoNotTriggerInvalidate() {
        val controller = controllerWith("a" to 30)
        var count = 0
        controller.onInvalidate = { count++ }

        controller.isPlaying = false
        controller.targetDarkTheme = true
        controller.panelTopRatio = 0.51f
        controller.detailScope = CdDetailScope.EXTENDED
        controller.discRotationEnabled = true
        controller.reducedMotion = false
        controller.animationSpeed = 1f
        controller.cdRotationSpeed = 1f
        assertEquals("写入相同值不应触发重绘", 0, count)

        controller.isPlaying = true
        assertEquals(1, count)
        controller.isPlaying = true
        assertEquals("重复写入相同值不应再次触发重绘", 1, count)
    }

    @Test
    fun archiveSceneOcclusionPolicyCoversOpaquePagesAndPreservesVisible3d() {
        fun occluded(
            wideNow: Boolean = false,
            isGlassTheme: Boolean = false,
            activeNavTab: MainNavTab = MainNavTab.ARCHIVE,
            showInitOverlay: Boolean = false,
            showQueue: Boolean = false,
            showLyricsPage: Boolean = false,
            showCachedPage: Boolean = false,
            showComments: Boolean = false,
            showPlaylistManager: Boolean = false,
            hasPlaylistPicker: Boolean = false,
            hasArtistOverlay: Boolean = false,
            hasAlbumOverlay: Boolean = false,
            showPlatformPicker: Boolean = false,
            showLoginOverlay: Boolean = false,
            collectionOverviewActive: Boolean = false,
            detailUiProgress: Float = 0f,
        ) = isArchiveSceneOccluded(
            wideNow = wideNow,
            isGlassTheme = isGlassTheme,
            activeNavTab = activeNavTab,
            showInitOverlay = showInitOverlay,
            showQueue = showQueue,
            showLyricsPage = showLyricsPage,
            showCachedPage = showCachedPage,
            showComments = showComments,
            showPlaylistManager = showPlaylistManager,
            hasPlaylistPicker = hasPlaylistPicker,
            hasArtistOverlay = hasArtistOverlay,
            hasAlbumOverlay = hasAlbumOverlay,
            showPlatformPicker = showPlatformPicker,
            showLoginOverlay = showLoginOverlay,
            collectionOverviewActive = collectionOverviewActive,
            detailUiProgress = detailUiProgress,
        )

        assertTrue(occluded(activeNavTab = MainNavTab.SETTINGS))
        assertTrue(occluded(activeNavTab = MainNavTab.DISCOVER))
        assertTrue(occluded(activeNavTab = MainNavTab.SEARCH))
        assertFalse(occluded(activeNavTab = MainNavTab.ARCHIVE))
        assertFalse(occluded(activeNavTab = MainNavTab.SETTINGS, detailUiProgress = 0.5f))
        assertFalse(occluded(activeNavTab = MainNavTab.SETTINGS, collectionOverviewActive = true))

        assertTrue(occluded(showLyricsPage = true, isGlassTheme = false))
        assertFalse(occluded(showLyricsPage = true, isGlassTheme = true))

        assertFalse(occluded(wideNow = true, activeNavTab = MainNavTab.SETTINGS))
        assertFalse(occluded(wideNow = true, activeNavTab = MainNavTab.DISCOVER))
        assertFalse(occluded(wideNow = true, activeNavTab = MainNavTab.SEARCH))
        assertFalse(occluded(wideNow = true, showLyricsPage = true))
        assertTrue(occluded(wideNow = true, showQueue = true))

        assertFalse(occluded(showInitOverlay = true, activeNavTab = MainNavTab.SETTINGS))
        assertTrue(occluded(showCachedPage = true))
        assertTrue(occluded(showComments = true))
        assertTrue(occluded(showPlaylistManager = true))
        assertTrue(occluded(hasArtistOverlay = true))
        assertTrue(occluded(hasAlbumOverlay = true))
    }
}
