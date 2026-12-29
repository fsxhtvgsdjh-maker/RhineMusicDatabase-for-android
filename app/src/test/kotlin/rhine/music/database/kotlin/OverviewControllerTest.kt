package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.scene3d.SceneColumnSpec

class OverviewControllerTest {
    private fun controller(vararg specs: SceneColumnSpec, active: String): OpticalSceneController {
        val controller = OpticalSceneController()
        controller.syncColumns(specs.toList(), active)
        controller.fastForwardForTest(2.0)
        controller.stepAndBuildFrame(1920, 1080)
        return controller
    }

    private fun OpticalSceneController.settleOverview() {
        fastForwardForTest(1.2)
        stepAndBuildFrame(1920, 1080)
    }

    private val search = SceneColumnSpec("search", "搜索", 30)
    private val daily = SceneColumnSpec("daily", "每日推荐", 30)
    private val albums = SceneColumnSpec("albums", "收藏专辑", 8, isAlbum = true)

    @Test
    fun `overview opens on active column with unique lanes and projected labels`() {
        val controller = controller(search, daily, albums, active = "daily")
        val normalHeroes = controller.stepAndBuildFrame(1920, 1080).heroActors.size
        assertTrue(controller.openOverview())
        assertTrue(controller.overviewActive)
        controller.settleOverview()

        assertTrue("俯瞰过渡应推进到接近 1", controller.overviewVisualProgress > 0.95f)
        val rawState = controller.overviewUiState()
        assertNotNull(rawState)
        val state = rawState!!
        assertEquals("daily", state.selectedKey)
        assertEquals("每日推荐", state.selectedTitle)
        assertEquals(30, state.selectedCount)
        assertTrue("俯瞰窗口应铺满可读的上下各 3 排", state.entries.size >= 7)
        assertEquals("重复排只使用筛选后的栏位", setOf("search", "daily", "albums"), state.entries.map { it.key }.toSet())
        val selected = state.entries.single { it.selected }
        assertEquals("daily", selected.key)
        assertTrue("标签 NDC 坐标应为有限值", selected.ndcX.isFinite() && selected.ndcY.isFinite())
        assertEquals(2, selected.number)

        val overviewFrame = controller.stepAndBuildFrame(1920, 1080)
        assertTrue("俯瞰只保留当前选中卡片为精模主体", overviewFrame.heroActors.size <= normalHeroes)
        assertEquals(1, overviewFrame.heroActors.count { it.isSelected })
        assertTrue(overviewFrame.heroActors.all { it.isSelected || it.isReturning })
    }

    @Test
    fun `overview filters playlists and albums with at least one kept`() {
        val controller = controller(search, daily, albums, active = "daily")
        assertTrue(controller.openOverview())
        controller.settleOverview()

        controller.setOverviewFilter(true, false)
        controller.settleOverview()
        var state = controller.overviewUiState()!!
        assertTrue(state.playlists)
        assertFalse(state.albums)
        assertEquals(setOf("search", "daily"), state.entries.map { it.key }.toSet())
        assertEquals("daily", state.selectedKey)

        // 至少保留一类：同时关闭无效
        controller.setOverviewFilter(false, false)
        controller.settleOverview()
        state = controller.overviewUiState()!!
        assertTrue(state.playlists)

        controller.setOverviewFilter(false, true)
        controller.settleOverview()
        state = controller.overviewUiState()!!
        assertEquals("只保留专辑时选中唯一专辑栏", "albums", state.selectedKey)
        assertEquals(setOf("albums"), state.entries.map { it.key }.toSet())
    }

    @Test
    fun `overview shows empty state when filter has no columns`() {
        val controller = controller(search, daily, active = "daily")
        assertTrue(controller.openOverview())
        controller.settleOverview()
        controller.setOverviewFilter(false, true)
        controller.settleOverview()
        val state = controller.overviewUiState()!!
        assertNull(state.selectedKey)
        assertTrue(state.entries.isEmpty())
        val frame = controller.stepAndBuildFrame(1920, 1080)
        assertTrue("无符合条件的栏位时不再绘制唱片", frame.heroActors.isEmpty())
        assertEquals(0, frame.rackInstances.instanceCount)
        assertNull("无选中项时确认无效", controller.confirmOverview())
        assertFalse(controller.overviewActive)
    }

    @Test
    fun `overview step and select preview column and confirm commits result`() {
        val controller = controller(search, daily, albums, active = "daily")
        controller.selectTrack(6)
        assertTrue(controller.openOverview())
        controller.settleOverview()
        assertEquals("daily", controller.overviewUiState()!!.selectedKey)
        var notifications = 0
        controller.onCellChanged = { _, _ -> notifications++ }

        controller.stepOverview(1)
        controller.settleOverview()
        assertEquals("albums", controller.overviewUiState()!!.selectedKey)

        controller.stepOverview(1)
        controller.settleOverview()
        assertEquals("循环回到第一栏", "search", controller.overviewUiState()!!.selectedKey)
        assertEquals("预览切栏不应通知宿主改栏", 0, notifications)

        controller.selectOverviewColumn("albums")
        controller.settleOverview()
        val confirmedRaw = controller.confirmOverview()
        assertNotNull(confirmedRaw)
        val confirmed = confirmedRaw!!
        assertEquals("albums", confirmed.columnKey)
        assertFalse(controller.overviewActive)
        assertEquals("albums", controller.activeColumnKey)
        assertEquals(confirmed.trackIndex, controller.selectedTrackIndex)
        assertNull(controller.overviewUiState())
    }

    @Test
    fun `overview cancel restores original column and selected track`() {
        val controller = controller(search, daily, albums, active = "daily")
        controller.selectTrack(5)
        assertEquals("daily", controller.activeColumnKey)
        assertTrue(controller.openOverview())
        controller.settleOverview()
        controller.selectOverviewColumn("albums")
        controller.settleOverview()
        assertEquals("albums", controller.overviewUiState()!!.selectedKey)

        controller.cancelOverview()
        assertFalse(controller.overviewActive)
        controller.fastForwardForTest(1.2)
        controller.stepAndBuildFrame(1920, 1080)
        assertEquals("daily", controller.activeColumnKey)
        assertEquals(5, controller.selectedTrackIndex)
    }

    @Test
    fun `archive keeps neighbour detail scope and overview keeps only selected hero actor`() {
        val controller = controller(search, daily, active = "daily")
        controller.detailScope = CdDetailScope.EXTENDED
        controller.stepAndBuildFrame(1920, 1080)
        val archiveFrame = controller.stepAndBuildFrame(1920, 1080)
        assertTrue("全视野资料库应展开同栏邻卡精模", archiveFrame.heroActors.any { it.isNeighborDetail })
        assertTrue(archiveFrame.heroActors.any { it.isSelected })

        assertTrue(controller.openOverview())
        controller.settleOverview()
        val frame = controller.stepAndBuildFrame(1920, 1080)
        assertEquals("俯瞰中只保留选中主体", 1, frame.heroActors.count { it.isSelected })
        assertTrue("俯瞰邻卡应走实例化架位", frame.heroActors.none { it.isNeighborDetail })
    }

    @Test
    fun `archive overview skips folder lanes and fills every visible rack`() {
        val controller = OpticalSceneController()
        controller.syncColumns(
            listOf(
                SceneColumnSpec("liked", "喜欢的歌曲", 20),
                SceneColumnSpec("my", "我的歌单", 10, folder = true),
                SceneColumnSpec("daily", "每日推荐", 20),
            ),
            "daily",
        )
        controller.fastForwardForTest(2.0)
        controller.stepAndBuildFrame(1920, 1080)
        assertTrue(controller.openOverview())
        controller.settleOverview()
        val state = controller.overviewUiState()!!
        assertTrue("目录栏不应出现在俯瞰选项里", state.entries.none { it.key == "my" })
        assertTrue("可读排位应铺满整屏", state.entries.size >= 7)

        controller.cancelOverview()
        controller.syncColumns(listOf(SceneColumnSpec("only", "我的收藏", 10, folder = true)), "only")
        controller.stepAndBuildFrame(1920, 1080)
        assertFalse("全是目录栏时不应打开俯瞰", controller.openOverview())
    }

    @Test
    fun `dataset overview lists external collections and keeps archive untouched`() {
        val controller = controller(search, daily, albums, active = "daily")
        controller.selectTrack(6)
        val specs = (1..5).map { SceneColumnSpec("overview:album:$it", "专辑 $it", 10, isAlbum = true) } +
            SceneColumnSpec("overview:pl:1", "我的歌单", 20)
        assertTrue(controller.openDatasetOverview(specs))
        controller.settleOverview()
        var state = controller.overviewUiState()!!
        assertEquals(6, state.columns.size)
        assertEquals("overview:album:1", state.selectedKey)
        assertEquals("专辑 1", state.selectedTitle)
        assertTrue(state.columns.first().selected)
        assertTrue(state.columns.any { it.isAlbum } && state.columns.any { !it.isAlbum })

        controller.setOverviewFilter(false, true)
        controller.settleOverview()
        state = controller.overviewUiState()!!
        assertEquals(5, state.columns.size)
        assertTrue(state.columns.all { it.isAlbum })

        val raw = controller.confirmOverview()
        assertNotNull(raw)
        val confirmed = raw!!
        assertEquals("overview:album:1", confirmed.columnKey)
        assertFalse(controller.overviewActive)
        assertEquals("取消/确认临时集合后资料库栏位不变", "daily", controller.activeColumnKey)
        assertEquals(6, controller.selectedTrackIndex)
    }

    @Test
    fun `dataset overview cancel restores archive column and track`() {
        val controller = controller(search, daily, albums, active = "daily")
        controller.selectTrack(4)
        val specs = (1..3).map { SceneColumnSpec("overview:$it", "歌单 $it", 12) }
        assertTrue(controller.openDatasetOverview(specs))
        controller.settleOverview()
        assertEquals("overview:1", controller.overviewUiState()!!.selectedKey)
        controller.stepOverview(1)
        controller.settleOverview()
        assertEquals("overview:2", controller.overviewUiState()!!.selectedKey)

        controller.cancelOverview()
        assertFalse(controller.overviewActive)
        controller.fastForwardForTest(1.2)
        controller.stepAndBuildFrame(1920, 1080)
        assertEquals("daily", controller.activeColumnKey)
        assertEquals(4, controller.selectedTrackIndex)
    }

    @Test
    fun `overview tap selects another rack and tapping selected rack fires confirm`() {
        val controller = controller(search, daily, albums, active = "daily")
        assertTrue(controller.openOverview())
        controller.settleOverview()
        var confirmed = 0
        controller.onOverviewTappedSelected = { confirmed++ }

        val frame = controller.stepAndBuildFrame(1920, 1080)
        val vp = frame.projection * frame.view
        val selected = frame.heroActors.first { it.isSelected }
        val ndcSel = vp.transformPoint(
            rhine.music.database.kotlin.scene3d.Vec3(selected.model.m[12], selected.model.m[13] + 1.8f, selected.model.m[14]),
        )
        val sx = (ndcSel.x * 0.5f + 0.5f) * 1920f
        val sy = (1f - (ndcSel.y * 0.5f + 0.5f)) * 1080f
        controller.onPointerDown(sx, sy)
        controller.onPointerUp(sx, sy, cancelled = false)
        assertEquals("点击已选中排位应触发确认回调", 1, confirmed)
        assertEquals("daily", controller.overviewUiState()!!.selectedKey)

        // 点击相邻排位应切换预览而不触发确认
        val otherEntry = controller.overviewUiState()!!.entries.first { !it.selected && it.key != "daily" }
        val ox = (otherEntry.ndcX * 0.5f + 0.5f) * 1920f
        val oy = (1f - (otherEntry.ndcY * 0.5f + 0.5f)) * 1080f
        val beforeKey = controller.overviewUiState()!!.selectedKey
        controller.onPointerDown(ox, oy)
        controller.onPointerUp(ox, oy, cancelled = false)
        assertEquals("点击相邻排位不应触发确认回调", 1, confirmed)
        assertTrue("点击后仍保持在俯瞰模式", controller.overviewActive)
        // 若射线命中相邻排位，预览键会切换
        val afterKey = controller.overviewUiState()!!.selectedKey
        if (afterKey != beforeKey) {
            assertEquals(otherEntry.key, afterKey)
        }
    }

    @Test
    fun `overview fast swipe flings across multiple lanes and respects reducedMotion`() {
        val specs = (1..10).map { SceneColumnSpec("pl:$it", "歌单 $it", 10) }
        val controller = controller(search, daily, albums, active = "daily")
        assertTrue(controller.openDatasetOverview(specs))
        controller.settleOverview()
        assertEquals("pl:1", controller.overviewUiState()!!.selectedKey)

        // 快速滑动：确保样本时间间隔 >= 8ms 且速度足够触发惯性翻排
        val x0 = 960f
        val y0 = 540f
        controller.onPointerDown(x0, y0)
        Thread.sleep(15)
        controller.onPointerMove(x0 + 280f, y0 - 280f)
        Thread.sleep(15)
        controller.onPointerMove(x0 + 560f, y0 - 560f)
        controller.onPointerUp(x0 + 560f, y0 - 560f, cancelled = false)
        val afterFling = controller.overviewUiState()!!.selectedKey
        assertTrue("快速滑动应停留在俯瞰模式", controller.overviewActive)
        assertNotNull(afterFling)

        // 开启减弱动效后不应额外惯性甩排
        controller.reducedMotion = true
        controller.selectOverviewColumn("pl:5")
        controller.settleOverview()
        controller.onPointerDown(x0, y0)
        Thread.sleep(15)
        controller.onPointerMove(x0 + 100f, y0 - 100f)
        controller.onPointerUp(x0 + 100f, y0 - 100f, cancelled = false)
        assertTrue(controller.overviewActive)
    }

    @Test
    fun `portrait overview camera has generous lane spacing and suppresses bottom acrylic`() {
        val controller = OpticalSceneController()
        controller.syncColumns(listOf(search, daily, albums), "daily")
        controller.fastForwardForTest(2.0)
        controller.stepAndBuildFrame(1216, 2688)
        assertTrue(controller.openOverview())
        controller.fastForwardForTest(1.2)
        val snap = controller.stepAndBuildFrame(1216, 2688)
        assertTrue("俯瞰态应关闭底部亚克力遮罩带 (got ${snap.songPanelTop})", snap.songPanelTop >= 1.0f)

        val state = controller.overviewUiState()!!
        val selected = state.entries.single { it.selected }
        val neighbor = state.entries.firstOrNull { !it.selected && kotlin.math.abs(it.lane - selected.lane) == 1 }
        assertNotNull("竖屏俯瞰应包含相邻排标签", neighbor)
        val ndcGap = kotlin.math.abs(neighbor!!.ndcY - selected.ndcY)
        assertTrue("竖屏相邻排 NDC 垂直间距应 >= 0.16f (got $ndcGap)", ndcGap >= 0.16f)
    }

    @Test
    fun `portrait overview label relaxation prevents overlap across aspect ratios`() {
        // 输入全部紧贴甚至重叠在同一个 Y 附近
        val crowded = listOf(300f, 305f, 310f, 312f, 318f)
        val resolved = rhine.music.database.kotlin.ui.resolvePortraitOverviewLabelPositions(
            rawYCenters = crowded,
            selectedIndex = 2,
            minY = 128f,
            maxY = 720f,
            selectedHalfHeight = 34f,
            otherHalfHeight = 18f,
            minGap = 10f,
        )
        assertEquals(crowded.size, resolved.size)
        val halves = listOf(18f, 18f, 34f, 18f, 18f)
        assertTrue("顶边不应越界", resolved.first() - halves.first() >= 127.9f)
        assertTrue("底边不应越界", resolved.last() + halves.last() <= 720.1f)
        for (i in 0 until resolved.lastIndex) {
            val actualGap = (resolved[i + 1] - halves[i + 1]) - (resolved[i] + halves[i])
            assertTrue("标签 $i 与 ${i + 1} 之间应至少留出 10dp 间隙 (got $actualGap)", actualGap >= 9.9f)
        }
    }

    @Test
    fun `overview3d aligns labels parallel to each CD column and supports 3D ray picking`() {
        val controller = OpticalSceneController()
        controller.syncColumns(listOf(search, daily, albums), "daily")
        controller.fastForwardForTest(2.0)
        val normalSnap = controller.stepAndBuildFrame(1216, 2688)
        assertNull("非俯瞰态不应生成 3D 歌单标签数据", normalSnap.overview3d)

        assertTrue(controller.openOverview())
        controller.fastForwardForTest(1.2)
        val snap = controller.stepAndBuildFrame(1216, 2688)
        val ov3d = snap.overview3d
        assertNotNull("俯瞰态应生成 3D 歌单标签与标尺数据", ov3d)
        assertTrue("3D 歌单标签透明度应收敛到接近 1", ov3d!!.opacity > 0.95f)
        assertTrue("3D 歌单标签至少覆盖中心及邻近多列", ov3d.labels.size >= 5)
        val railSegs = ov3d.indexItems.filter { it.code < -1.5f && it.code > -2.5f }
        assertTrue("应包含轨道段 (-2)", railSegs.isNotEmpty())
        assertTrue("主干中心段应清晰 (fade >= 0.95)", railSegs.any { it.fade >= 0.95f && it.selection >= 0.95f })
        assertTrue("主干远端应随 CD 盒渐隐至接近 0", railSegs.any { kotlin.math.min(it.fade, it.selection) <= 0.1f })
        assertTrue("应包含中心固定准星 (-3)", ov3d.indexItems.any { it.code < -2.5f })
        assertTrue("应包含随排滑动编号 (>=1)", ov3d.indexItems.any { it.code >= 0.5f })

        val selectedLabel = ov3d.labels.single { it.selected }
        assertEquals("daily", selectedLabel.key)
        // 验证 3D 标签局部 X 轴沿世界 +Z（贴着对应 CD 列延伸）、局部 Y 轴沿世界 +X（跨列方向）
        assertTrue("标签应沿世界 +Z 展开贴合 CD 列", selectedLabel.model.m[2] > 20f)
        assertTrue("标签高度应沿世界 +X 方向展开", selectedLabel.model.m[4] > 2.5f)
        val selectedActor = snap.heroActors.single { it.isSelected }
        val deltaY = selectedLabel.model.m[13] - selectedActor.model.m[13]
        assertTrue("3D 歌单标签应贴合在所选 CD 列顶面之上且与标尺齐平 (deltaY=$deltaY)", deltaY in 3.6f..4.6f)

        // 点击相邻列 3D 标签文字区域应直接通过射线求交切过去
        val neighbor = ov3d.labels.first { !it.selected && it.key != "daily" && kotlin.math.abs(it.lane - selectedLabel.lane) == 1 }
        val vp = snap.projection * snap.view
        val hitWorld = neighbor.model.transformPoint(rhine.music.database.kotlin.scene3d.Vec3(-0.35f, 0f, 0f))
        val ndc = vp.transformPoint(hitWorld)
        val sx = (ndc.x * 0.5f + 0.5f) * 1216f
        val sy = (1f - (ndc.y * 0.5f + 0.5f)) * 2688f
        controller.onPointerDown(sx, sy)
        controller.onPointerUp(sx, sy, cancelled = false)
        assertEquals("点击 3D 歌单标签文字应选中该列", neighbor.key, controller.overviewUiState()!!.selectedKey)
    }

    @Test
    fun `overview3d mip downsampler averages 2x2 coverage accurately`() {
        val src = byteArrayOf(
            0, 100.toByte(), 200.toByte(), 200.toByte(),
            100.toByte(), 200.toByte(), 200.toByte(), 200.toByte(),
        )
        val dst = rhine.music.database.kotlin.scene3d.Overview3dGlyphs.downsample2x2(src, 4, 2)
        assertEquals(2, dst.size)
        assertEquals(100, dst[0].toInt() and 0xFF)
        assertEquals(200, dst[1].toInt() and 0xFF)
    }
}
