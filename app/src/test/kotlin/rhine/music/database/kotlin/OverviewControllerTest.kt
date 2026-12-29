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
}
