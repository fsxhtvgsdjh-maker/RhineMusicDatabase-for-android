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
    fun heroWindowKeepsLeft7Right14Neighbours() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        controller.selectTrack(10)
        controller.snapCameraToSelection()
        controller.detailScope = CdDetailScope.EXTENDED
        val frame = controller.stepAndBuildFrame(1440, 2560)
        val neighbours = frame.heroActors.filter { it.isNeighborDetail }
        assertTrue(neighbours.isNotEmpty())
        val wrappedOffsets = neighbours.map { actor ->
            val delta = ((actor.trackIndex - 10) % 30 + 30) % 30
            if (delta > 15) delta - 30 else delta
        }
        wrappedOffsets.forEach { wrapped ->
            assertTrue(
                "邻卡偏移 $wrapped 应落在 ${OpticalSceneController.HERO_MIN}..${OpticalSceneController.HERO_MAX} 内",
                wrapped in OpticalSceneController.HERO_MIN..OpticalSceneController.HERO_MAX,
            )
        }
        assertTrue("应包含左侧扩展邻卡（偏移 <= -5），实际=$wrappedOffsets", wrappedOffsets.any { it <= -5 })
        assertTrue("应包含右侧扩展邻卡（偏移 >= 11），实际=$wrappedOffsets", wrappedOffsets.any { it >= 11 })
        assertEquals(10, frame.heroActors.first { it.isSelected }.trackIndex)
    }

    @Test
    fun heroWindowFollowsCameraRowDuringFastHorizontalDrag() {
        val controller = controllerWith("a" to 40)
        controller.settleEntry()
        controller.selectTrack(10)
        controller.snapCameraToSelection()
        controller.detailScope = CdDetailScope.EXTENDED
        controller.stepAndBuildFrame(1440, 2560)

        val basis = controller.dragBasisForTest()
        val startX = 720f
        val startY = 1280f
        controller.onPointerDown(startX, startY)
        // 快速沿曲目轨道拖动约 6 格并继续滑动
        controller.onPointerMove(startX + basis[2] * 6f, startY + basis[3] * 6f)
        controller.advanceForTest(0.016, 0.016)
        val midFrame = controller.stepAndBuildFrame(1440, 2560)
        controller.onPointerUp(startX + basis[2] * 6f, startY + basis[3] * 6f, cancelled = false)

        val heroRows = midFrame.heroActors.filter { it.isNeighborDetail || it.isSelected }.map { it.cell.row }
        val minRow = heroRows.minOrNull() ?: 0
        val maxRow = heroRows.maxOrNull() ?: 0
        assertTrue("拖动中精模窗口应覆盖镜头前方的更大行号区间（实际 $minRow..$maxRow）", maxRow - minRow >= 10)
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
    fun animationSpeedEnumAnchorsCurrentSpeedAtOneXWithFourXMax() {
        assertEquals(1.0f, RhineAppSettings().animationSpeed, 1e-6f)
        assertEquals(0.5f, RhineAppSettings().cdRotationSpeed, 1e-6f)
        assertEquals(4.0f, AnimationSpeed.MAX_SCALE, 1e-6f)
        assertEquals(4.0f, AnimationSpeed.fromFraction(1f), 1e-6f)
        assertEquals(0.25f, AnimationSpeed.fromFraction(0f), 1e-6f)
        assertEquals("1.0×", AnimationSpeed.formatLabel(1.0f))
        assertEquals("1.25×", AnimationSpeed.formatLabel(1.25f))
        assertEquals(1.0f, AnimationSpeed.parseLegacyOrFloat("2x", 0.5f), 1e-6f)
        assertEquals(0.5f, AnimationSpeed.parseLegacyOrFloat("1x", 1.0f), 1e-6f)
        assertEquals(AnimationSpeed.NORMAL, AnimationSpeed.fromId("unknown"))
        assertEquals(AnimationSpeed.FASTEST, AnimationSpeed.fromId("2x"))
    }

    @Test
    fun trackLoopDisabledClampsStepAndDragAndHidesOutOfBoundsActiveCards() {
        val controller = controllerWith("a" to 10)
        controller.trackLoopEnabled = false
        controller.settleEntry()
        val events = mutableListOf<Pair<String, Int>>()
        controller.onCellChanged = { key, idx -> events += key to idx }
        controller.stepTrack(-5)
        assertEquals(0, controller.selectedTrackIndex)
        assertTrue("首项再往上应停住且不回调", events.isEmpty())

        controller.stepTrack(100)
        assertEquals(9, controller.selectedTrackIndex)
        controller.fastForwardForTest(1.5)
        val basis = controller.dragBasisForTest()
        controller.onPointerDown(720f, 1280f)
        controller.onPointerMove(720f + basis[2] * 20f, 1280f + basis[3] * 20f)
        controller.onPointerUp(720f + basis[2] * 20f, 1280f + basis[3] * 20f, cancelled = false)
        controller.fastForwardForTest(1.5)
        assertEquals(9, controller.selectedTrackIndex)

        val frame = controller.stepAndBuildFrame(1440, 2560)
        val activeLaneCards = frame.heroActors.filter { it.cell.lane == 0 }
        assertTrue(
            "停住模式下当前栏不应出现越界循环卡片",
            activeLaneCards.all { it.cell.row in OpticalSceneController.FIRST_ROW..(OpticalSceneController.FIRST_ROW + 9) },
        )

        // 先切回循环并滚到越界位置，再关回停住应保持选中曲目索引不变
        controller.trackLoopEnabled = true
        controller.stepTrack(5)
        val beforeClamp = controller.selectedTrackIndex
        controller.trackLoopEnabled = false
        assertEquals(beforeClamp, controller.selectedTrackIndex)
    }

    @Test
    fun snapCameraToSelectionUnblocksDetailPopOutImmediately() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        val restY = controller.stepAndBuildFrame(1440, 2560).heroActors.first { it.isSelected }.model.m[13]
        controller.selectTrack(20)
        controller.targetDetailMode = true
        controller.snapCameraToSelection()
        controller.fastForwardForTest(0.6)
        val raised = controller.stepAndBuildFrame(1440, 2560)
        assertTrue("立即对齐后 CD 应开始抬起", raised.heroActors.first { it.isSelected }.model.m[13] > restY)
        assertTrue("详情过渡进度应推进", controller.detailVisualProgress > 0f)
    }

    @Test
    fun occludedReturnsFalseWhenOpeningDetailFromNonArchiveTab() {
        assertTrue(
            isArchiveSceneOccluded(
                wideNow = false,
                isGlassTheme = false,
                activeNavTab = MainNavTab.DISCOVER,
                showInitOverlay = false,
                showQueue = false,
                showLyricsPage = false,
                showCachedPage = false,
                showComments = false,
                showPlaylistManager = false,
                hasPlaylistPicker = false,
                hasArtistOverlay = false,
                hasAlbumOverlay = false,
                showPlatformPicker = false,
                showLoginOverlay = false,
                collectionOverviewActive = false,
                detailUiProgress = 0f,
                isDetail = false,
            ),
        )
        assertFalse(
            isArchiveSceneOccluded(
                wideNow = false,
                isGlassTheme = false,
                activeNavTab = MainNavTab.DISCOVER,
                showInitOverlay = false,
                showQueue = false,
                showLyricsPage = false,
                showCachedPage = false,
                showComments = false,
                showPlaylistManager = false,
                hasPlaylistPicker = false,
                hasArtistOverlay = false,
                hasAlbumOverlay = false,
                showPlatformPicker = false,
                showLoginOverlay = false,
                collectionOverviewActive = false,
                detailUiProgress = 0f,
                isDetail = true,
            ),
        )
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
    fun cdBreathingAmplitudeScalesMotionAndZeroDisablesIdleFrames() {
        fun measureSpan(amplitude: Float): Float {
            val controller = controllerWith("a" to 30)
            controller.isPlaying = false
            controller.reducedMotion = false
            controller.breathingAmplitude = amplitude
            controller.settleEntry()
            controller.fastForwardForTest(3.0)
            var minY = Float.POSITIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (frameIdx in 0 until 160) {
                controller.advanceForTest(0.05, 0.05)
                val snap = controller.stepAndBuildFrame(1080, 1920)
                if (frameIdx >= 20) {
                    val y = snap.heroActors.first { it.isSelected }.model.m[13]
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
            return maxY - minY
        }

        val span1x = measureSpan(1.0f)
        val span2x = measureSpan(2.0f)
        assertTrue("默认 100% 呼吸跃动幅度应明显增强（span1x=$span1x）", span1x > 0.20f)
        assertTrue("200% 幅度应显著大于 100%（span1x=$span1x, span2x=$span2x）", span2x > span1x * 1.6f)

        val zeroController = controllerWith("a" to 30)
        zeroController.isPlaying = false
        zeroController.reducedMotion = false
        zeroController.breathingAmplitude = 0f
        zeroController.settleEntry()
        zeroController.fastForwardForTest(6.0)
        zeroController.stepAndBuildFrame(1080, 1920)
        zeroController.renderUntilStill()
        assertFalse("呼吸跃动幅度设为 0% 后静止不应继续请求帧", zeroController.needsFrame())
        val y1 = zeroController.stepAndBuildFrame(1080, 1920).heroActors.first { it.isSelected }.model.m[13]
        zeroController.advanceForTest(0.5, 0.5)
        val y2 = zeroController.stepAndBuildFrame(1080, 1920).heroActors.first { it.isSelected }.model.m[13]
        assertEquals(y1.toDouble(), y2.toDouble(), 1e-6)
    }

    @Test
    fun skipBootInLightThemeHasNoDarkCdFrames() {
        val controller = OpticalSceneController().apply { setThemeDark(false, immediate = true) }
        controller.syncColumns(listOf(SceneColumnSpec("a", "a", 30)), "a")
        controller.startBoot(BootAnimationStyle.FULL)
        controller.fastForwardForTest(1.0)
        controller.skipBoot()
        for (dt in listOf(0.02, 0.1, 0.3, 0.6)) {
            controller.advanceForTest(dt, dt)
            val frame = controller.stepAndBuildFrame(1216, 2688)
            assertEquals("浅色跳过开屏后背景主题应立即为 0", 0f, frame.theme, 1e-5f)
            for (i in 0 until frame.rackInstances.instanceCount) {
                assertEquals(
                    "浅色跳过开屏后机架 CD #$i 不应出现黑/暗过渡",
                    0f,
                    frame.rackInstances.states[i * 4 + 2],
                    1e-5f,
                )
            }
            for (actor in frame.heroActors) {
                assertEquals("浅色跳过开屏后前景 CD 不应出现黑/暗过渡", 0f, actor.theme, 1e-5f)
            }
        }
    }

    @Test
    fun detailSwipeUpTriggersLyricsCallbackAndHorizontalDragStillRotates() {
        val controller = controllerWith("a" to 30)
        controller.settleEntry()
        controller.targetDetailMode = true
        controller.fastForwardForTest(3.0)
        controller.stepAndBuildFrame(1216, 2688)

        var swipeCount = 0
        controller.onDetailSwipeUp = { swipeCount++ }

        // 横向拖拽应旋转 CD，不触发上滑歌词
        controller.onPointerDown(608f, 900f)
        controller.onPointerMove(768f, 910f)
        controller.onPointerUp(768f, 910f, cancelled = false)
        controller.stepAndBuildFrame(1216, 2688)
        assertEquals("横向拖拽不应触发上滑进歌词", 0, swipeCount)

        // 垂直上滑应触发一次回调且不再维持旋转目标
        controller.onPointerDown(608f, 1000f)
        controller.onPointerMove(618f, 740f)
        controller.onPointerMove(620f, 680f)
        controller.onPointerUp(620f, 680f, cancelled = false)
        assertEquals("垂直上滑应触发一次歌词回调", 1, swipeCount)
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

    @Test
    fun syncColumnsRealignsActorLaneAndCoverIdWhenNewColumnsInsertedBeforeActiveKey() {
        val controller = OpticalSceneController()
        // 初始只有 "session" 一栏（actorLane 位于 0）。
        val initialSpecs = listOf(SceneColumnSpec("session", "上次播放", 10))
        controller.syncColumns(initialSpecs, "session")
        controller.selectTrack(3)
        controller.settleEntry()
        val expectedCoverId = controller.coverId("session", 3)
        assertTrue("初始 session 封面 id 应有效", expectedCoverId >= 0)

        // 冷启动数据就绪：在 "session" 之前插入新栏，同时 activeColumnKey 仍是 "session"。
        val expandedSpecs = listOf(
            SceneColumnSpec("liked", "喜欢", 10),
            SceneColumnSpec("daily", "每日推荐", 10),
            SceneColumnSpec("session", "上次播放", 10),
        )
        controller.syncColumns(expandedSpecs, "session")
        val snap = controller.stepAndBuildFrame(1216, 2688)
        val selectedActor = snap.heroActors.first { it.isSelected }
        assertEquals("主 CD 应仍指向 session 栏对应曲目的 coverId", expectedCoverId, selectedActor.coverId)
        val wrappedLane = ((selectedActor.cell.lane % expandedSpecs.size) + expandedSpecs.size) % expandedSpecs.size
        assertEquals("主 CD 应映射到重排后的 session 栏（取模 3 等于 2，实际循环副本 lane=${selectedActor.cell.lane}）", 2, wrappedLane)
    }
}
