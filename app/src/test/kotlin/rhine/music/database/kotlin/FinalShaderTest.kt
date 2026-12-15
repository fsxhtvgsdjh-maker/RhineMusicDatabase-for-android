package rhine.music.database.kotlin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.scene3d.OpticalShaders
import java.io.File

/**
 * 最终合成着色器（FINAL_FRAG）里被删掉的两处死工作。
 *
 * 这两处删除之所以逐位等价，靠的是 uploadGlobals 里写死的常量：
 *   backend.x = 1f        → rtUV 恒走「翻转 y」分支，所以换成分支无关的 flipY
 *   viewport.w = 0f、backend.w = 1f → soften = (1-clip.z)*(1-viewport.w)*(1-backend.w) 恒为 0，
 *                          所以那条 5 次采样的柔化分支永不执行
 * 一旦有人改了那几个常量，画面会悄悄变样而没有任何报错。所以这里把「着色器不再含死分支」
 * 和「渲染器仍然写死那几个常量」两头都钉住。
 */
class FinalShaderTest {
    private val frag = OpticalShaders.FINAL_FRAG

    @Test
    fun `final shader no longer calls the branching rtUV`() {
        // FINAL_FRAG 展开后带着公共块，公共块里保留着 rtUV 的**定义**（TAA / FSR 还在用）。
        // 所以这里按出现次数判断：只允许定义那一次，着色器自己不得再调用它。
        val calls = Regex("rtUV\\(").findAll(frag).count()
        assertTrue("FINAL_FRAG 自身不得再调用 rtUV（只剩公共块里的定义），实际出现 $calls 次", calls == 1)
        assertTrue("FINAL_FRAG 应当保留 flipY 定义", frag.contains("vec2 flipY(vec2 uv)"))
    }

    @Test
    fun `final shader no longer carries the dead soften branch`() {
        assertFalse("soften 恒为 0，柔化分支是死代码", frag.contains("distanceFromFocus"))
        assertFalse("soften 恒为 0，柔化分支是死代码", frag.contains("float soften"))
        assertFalse("k 恒等于 1，k≈1 的比较是死代码", frag.contains("1.0 - 1e-5"))
    }

    @Test
    fun `final shader keeps both live sampling paths`() {
        assertFalse("简化 FXAA 已迁到独立 FXAA_FRAG，FINAL_FRAG 里不应再残留内嵌分支", frag.contains("轻量 FXAA 亮度边缘检测平滑"))
        assertTrue("4 次采样的半纹素盒式滤波必须保留", frag.contains("vec2 halfTexel = 0.5 * texel;"))
        assertTrue("底部亚克力合成必须保留", frag.contains("vec3 acrylic = mix(frosted, tint"))
    }

    @Test
    fun `fxaa shader keeps directional edge blend`() {
        val fxaa = OpticalShaders.FXAA_FRAG
        assertTrue("FXAA 3.11 边缘方向估计必须保留", fxaa.contains("vec2 dir = vec2(-((lnw + lne) - (lsw + lse)), (lnw + lsw) - (lne + lse))"))
        assertTrue("沿边缘方向的混合采样必须保留", fxaa.contains("1.0 / 3.0 - 0.5"))
    }

    @Test
    fun `renderer still hardcodes the constants the removal depends on`() {
        val src = File("src/main/kotlin/rhine/music/database/kotlin/scene3d/OpticalArchiveRenderer.kt")
        if (!src.isFile) return // 单测工作目录不是模块根时跳过，不做假失败
        val text = src.readText()
        assertTrue("viewport.w 必须是 0f，否则 soften 不再恒为 0", text.contains("putVec(viewWidth.toFloat(), viewHeight.toFloat(), snap.theme, 0f)"))
        assertTrue("backend 必须仍是 (1f, songPanelTop, 0.14f, 1f)", text.contains("putVec(1f, snap.songPanelTop, 0.14f, 1f)"))
    }
}
