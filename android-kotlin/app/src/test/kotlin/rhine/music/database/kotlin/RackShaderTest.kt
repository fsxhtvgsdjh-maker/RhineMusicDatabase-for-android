package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.scene3d.OpticalShaders

/**
 * 机架精简着色器的不变量。
 *
 * 这两个变体的全部价值都建立在「与完整表面着色器逐像素等价」上，而等价性靠的是
 * 烘焙坐标映射、法线响应解码、光场解码三段算式与完整着色器一字不差，外加
 * 「机架永远不会走到的那条分支不再存在」。这里把这几条钉住：
 * 有人只改了完整着色器而忘了同步机架变体时，测试会失败。
 */
class RackShaderTest {
    private val vert = OpticalShaders.RACK_VERT
    private val frag = OpticalShaders.RACK_FRAG

    private val varying = Regex("""(?m)^\s*(flat\s+)?(out|in)\s+(\w+)\s+(\w+)\s*;\s*$""")

    private fun varyings(src: String, qualifier: String): Map<String, String> =
        varying.findAll(src)
            .filter { it.groupValues[2] == qualifier }
            .associate { it.groupValues[4] to (if (it.groupValues[1].isNotBlank()) "flat " else "") + it.groupValues[3] }

    private fun components(type: String): Int = when (type.removePrefix("flat ")) {
        "float" -> 1
        "vec2" -> 2
        "vec3" -> 3
        "vec4" -> 4
        else -> error("unexpected varying type: " + type)
    }

    private fun slice(src: String, from: String, to: String): String {
        val a = src.indexOf(from)
        val b = if (a >= 0) src.indexOf(to, a) else -1
        assertTrue("marker not found: " + from + " .. " + to, a >= 0 && b > a)
        return src.substring(a, b)
    }

    @Test
    fun vertexAndFragmentAgreeOnVaryings() {
        assertEquals(varyings(vert, "out"), varyings(frag, "in"))
    }

    @Test
    fun interpolatesFewerComponentsThanTheFullShader() {
        val rack = varyings(vert, "out").values.sumOf { components(it) }
        val full = varyings(OpticalShaders.SURFACE_VERT, "out").values.sumOf { components(it) }
        assertTrue("rack varyings=" + rack + " full varyings=" + full, rack < full)
    }

    @Test
    fun fragmentHasNoDiscardSoEarlyDepthStaysAvailable() {
        // 完整着色器里 flags.x == 2.0 的抖动丢弃会让驱动推迟深度写入；机架永远取不到那个分支，
        // 留着 discard 等于白白放弃前后排序换来的 early-z。
        assertFalse(frag.contains("discard"))
    }

    @Test
    fun fragmentDoesNotSampleHeroOnlyTextures() {
        // 标签与封面纹理只属于焦点列（type 1 / 6 / 7），机架不该声明它们。
        assertFalse(frag.contains("sampler2D label"))
        assertFalse(frag.contains("sampler2D cover"))
    }

    @Test
    fun fragmentDoesNotReadTheSurfaceUniformBlock() {
        // 机架的三只壳体在 mode == 0 下用不到 m.color / m.darkColor，也用不到 emission。
        assertFalse(frag.contains("SurfaceBlock"))
        assertFalse(vert.contains("SurfaceBlock"))
    }

    @Test
    fun normalAtlasUsesFixedLodSoItIsDefinedInsideTheBranch() {
        assertTrue(frag.contains("textureLod(normalAtlas"))
        assertFalse(frag.contains("texture(normalAtlas"))
    }

    @Test
    fun bakeCoordinatesMatchTheFullVertexShader() {
        assertEquals(
            slice(OpticalShaders.SURFACE_VERT, "float face = getFace(normal);", "vec3 localPos = "),
            slice(vert, "float face = getFace(normal);", "vec3 localPos = "),
        )
        assertEquals(
            slice(OpticalShaders.SURFACE_VERT, "float lightFace = getFace(localNormal);", "v_lightMask = "),
            slice(vert, "float lightFace = getFace(localNormal);", "v_lightMask = "),
        )
        // 完整着色器在 v_lightMask 与 v_theme 之间还有一行 v_uv = uv;，那正是机架变体故意省掉的。
        val lightMask = "v_lightMask = step(abs(localPos.x), 9.0) * step(abs(localPos.z), 7.0);"
        assertTrue(OpticalShaders.SURFACE_VERT.contains(lightMask))
        assertTrue(vert.contains(lightMask))
        assertEquals(
            slice(OpticalShaders.SURFACE_VERT, "vec3 direction = normalize(normal);", "v_normalUv.y *= 0.5;"),
            slice(vert, "vec3 direction = normalize(normal);", "v_normalUv.y *= 0.5;"),
        )
    }

    @Test
    fun lightFieldDecodeMatchesTheFullFragmentShader() {
        val decode = "linearColor(texture(lightAtlas, v_lightUv).rgb) * 4.0 * v_lightMask * opticalLight.x * opticalLight.y"
        assertTrue(OpticalShaders.SURFACE_FRAG.contains(decode))
        assertTrue(frag.contains(decode))
    }

    @Test
    fun surfaceRadianceDecodeMatchesTheFullFragmentShader() {
        // 表面图集按 sRGB8 存放线性辐亮度 / 4，解码后乘回 4.0。
        assertTrue(OpticalShaders.SURFACE_FRAG.contains("linearColor(baked.rgb) * 4.0"))
        assertTrue(frag.contains("linearColor(textureGrad(surfaceAtlas, atlasUv, surfaceUvDx, surfaceUvDy).rgb) * 4.0"))
    }

    @Test
    fun shadersStayAsciiOnly() {
        // 着色器注释里出现非 ASCII 字符会让部分 GLSL 前端（含 NDK 的 glslc）解析失败，
        // 中文说明只能写在 Kotlin 的 KDoc 里。
        for (src in listOf(vert, frag)) {
            assertTrue(src.all { it.code in 0..127 })
        }
    }

    @Test
    fun shadersTargetGlsles300() {
        assertTrue(vert.trimStart().startsWith("#version 300 es"))
        assertTrue(frag.trimStart().startsWith("#version 300 es"))
    }
}
