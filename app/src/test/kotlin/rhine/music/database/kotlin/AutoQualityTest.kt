package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.AaMode
import rhine.music.database.kotlin.scene3d.AutoQuality
import rhine.music.database.kotlin.scene3d.AutoQualityPreset
import rhine.music.database.kotlin.scene3d.DiscGeometry
import rhine.music.database.kotlin.scene3d.OpticalShaders
import java.io.File

class AutoQualityTest {
    @Test
    fun picksHighestPresetWithSixtyFpsHeadroom() {
        val p100Taa = AutoQualityPreset(100, AaMode.TAA)
        val p85Taa = AutoQualityPreset(85, AaMode.TAA)
        val p100Fxaa = AutoQualityPreset(100, AaMode.FXAA)
        val chosen = AutoQuality.choose(
            listOf(p100Taa to 62.0, p85Taa to 70.0, p100Fxaa to 90.0),
            rendererInfo = "Adreno (TM) 730",
            cpuCores = 8,
            ramMb = 12000,
        )
        assertEquals("应按画质顺序选择第一档达到 60 帧余量的档位", p85Taa, chosen)
    }

    @Test
    fun cappedBenchmarkFallsBackToHardwareTier() {
        // 所有档位都停在 60 帧附近：说明关闭垂直同步仍被刷新率封顶，按硬件档位兜底。
        val allCapped = AutoQuality.presets.map { it to 60.0 }
        assertEquals(
            AutoQualityPreset(100, AaMode.TAA),
            AutoQuality.choose(allCapped, "Adreno (TM) 740", 8, 12000),
        )
        assertEquals(
            AutoQualityPreset(60, AaMode.OFF),
            AutoQuality.choose(allCapped, "Adreno (TM) 505", 4, 3000),
        )
    }

    @Test
    fun slowDevicePicksSafePreset() {
        val measured = listOf(
            AutoQuality.presets[0] to 24.0,
            AutoQuality.presets[1] to 31.0,
            AutoQuality.presets[2] to 38.0,
            AutoQuality.presets[3] to 45.0,
            AutoQuality.presets[4] to 52.0,
            AutoQuality.presets[5] to 58.0,
            AutoQuality.presets[6] to 63.0,
        )
        val chosen = AutoQuality.choose(measured, "Mali-G57", 8, 6000)
        assertEquals(AutoQualityPreset(60, AaMode.OFF), chosen)
        // 全部测速都低于 60 帧时退回最省档位。
        val allSlow = AutoQuality.presets.map { it to 30.0 }
        assertEquals(AutoQuality.presets.last(), AutoQuality.choose(allSlow, "unknown", 2, 2000))
    }

    @Test
    fun heuristicTiers() {
        assertEquals(AutoQualityPreset(100, AaMode.TAA), AutoQuality.heuristicPreset("Adreno (TM) 830", 8, 12288))
        assertEquals(AutoQualityPreset(85, AaMode.TAA), AutoQuality.heuristicPreset("Mali-G610", 8, 8192))
        assertEquals(AutoQualityPreset(85, AaMode.FXAA), AutoQuality.heuristicPreset("Mali-G57", 8, 6144))
        assertEquals(AutoQualityPreset(60, AaMode.OFF), AutoQuality.heuristicPreset("Adreno (TM) 506", 8, 4096))
    }

    @Test
    fun spineTitleGeometryCoversCaseSide() {
        val mesh = DiscGeometry.spinePlane()
        assertEquals(6, mesh.vertexCount)
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE
        var minU = Float.MAX_VALUE
        var maxU = -Float.MAX_VALUE
        var minV = Float.MAX_VALUE
        var maxV = -Float.MAX_VALUE
        var offset = 0
        while (offset < mesh.vertices.size) {
            val x = mesh.vertices[offset]
            val y = mesh.vertices[offset + 1]
            val z = mesh.vertices[offset + 2]
            val u = mesh.vertices[offset + 6]
            val v = mesh.vertices[offset + 7]
            minX = minOf(minX, x); maxX = maxOf(maxX, x)
            minY = minOf(minY, y); maxY = maxOf(maxY, y)
            minZ = minOf(minZ, z); maxZ = maxOf(maxZ, z)
            minU = minOf(minU, u); maxU = maxOf(maxU, u)
            minV = minOf(minV, v); maxV = maxOf(maxV, v)
            offset += 8
        }
        assertTrue("封条平面必须贴在盒体左侧外表面", minX == maxX && minX < -2.5f)
        assertTrue("封条高度需收在盒体上下倒角之内（对齐上游 RhiScene）", minY in 0.15f..0.25f && maxY in 3.45f..3.60f)
        assertTrue("封条深度需覆盖盒体侧面", minZ < -0.1f && maxZ > 0.15f)
        assertEquals(0f, minU, 1e-6f)
        assertEquals(1f, maxU, 1e-6f)
        assertEquals(0f, minV, 1e-6f)
        assertEquals(1f, maxV, 1e-6f)
    }

    @Test
    fun spineTitleShaderAndRendererWiring() {
        assertTrue(OpticalShaders.SPINE_FRAG.contains("uniform sampler2D spineTex;"))
        assertTrue(OpticalShaders.SPINE_FRAG.contains("linearColor(texture(spineTex, vec2(v_uv.x, 1.0 - v_uv.y)).rgb)"))
        assertTrue(OpticalShaders.SPINE_VERT.contains("mat4 model = mat4(model0, model1, model2, model3);"))
        val renderer = File("src/main/kotlin/rhine/music/database/kotlin/scene3d/OpticalArchiveRenderer.kt")
        if (!renderer.isFile) return
        val text = renderer.readText()
        assertTrue("需按设置开关生成封条曲名纹理", text.contains("if (spineTitlesEnabledState) ensureSpineTextures(snap, priorityActors, useGlass)"))
        assertTrue("需在场景内绘制封条曲名覆盖层", text.contains("if (spineTitlesEnabledState) drawSpineTitles(snap)"))
        assertTrue("曲名纹理需由标题、封条纸底色与主题生成", text.contains("LabelGlyphs.renderSpine(title, paper, isGlass = isGlass, isDark = isDark)"))
    }
}
