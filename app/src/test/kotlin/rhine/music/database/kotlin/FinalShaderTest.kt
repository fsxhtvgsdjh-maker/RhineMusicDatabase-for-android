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
    fun `final shader scales scene samples for low resolution viewport`() {
        assertTrue("必须声明低档有效光照区 uniform", frag.contains("uniform vec2 sceneExtent;"))
        assertTrue("场景采样必须经 sceneUV 按 extent 缩放并夹紧", frag.contains("vec2 sceneUV(vec2 uv)"))
        assertTrue("四点折叠采样必须走 sceneUV", frag.contains("texture(sceneColor, sceneUV(v_uv + vec2(halfTexel.x, halfTexel.y)))"))
        assertTrue("亚克力采样必须走 sceneUV", frag.contains("texture(sceneColor, sceneUV(clamp(v_uv, vec2(0.001), vec2(0.999))))"))
        val src = File("src/main/kotlin/rhine/music/database/kotlin/scene3d/OpticalArchiveRenderer.kt")
        if (!src.isFile) return
        val text = src.readText()
        assertTrue("渲染器必须按输出尺寸计算低档视口", text.contains("motionRenderViewport(fboWidth, fboHeight, viewWidth, viewHeight, snap.motionRenderLow)"))
        assertTrue("最终合成必须上传 sceneExtent", text.contains("setSceneExtent(extentX, extentY)"))
        assertTrue("低档裁切时 TAA / FSR 让路", text.contains("val bypassMotionPost = croppedViewport && (mode == AaMode.TAA || mode == AaMode.FSR)"))
    }

    @Test
    fun `glass shader prints cover on selected disc in detail`() {
        val glass = OpticalShaders.GLASS_FRAG
        assertTrue("纯色盘片分支必须支持封面权重淡入", glass.contains("float coverFade = saturate(material.optics.w);"))
        assertTrue("盘面需混合银盘印花与封条底色", glass.contains("vec3 printed = mix(discColor, mix(printColor, edgeColor, foil), coverFade);"))
        assertTrue("盘面印花需随封面权重淡入", glass.contains("baseColor = mix(baseColor, printed, coverFade);"))
        val src = File("src/main/kotlin/rhine/music/database/kotlin/scene3d/OpticalArchiveRenderer.kt")
        if (!src.isFile) return
        val text = src.readText()
        assertTrue("透明主题详情态盘片封面权重必须随 detail 进度淡入", text.contains("val coverFade = if (actor.isSelected) detailCoverFade(snap.detail) else 0f"))
        assertTrue("详情态盘片需绑定当前卡片封面纹理", text.contains("coverTextureFor(actor)"))
        assertTrue("详情态玻璃外盖需在盘面圆环内平滑镂空", text.contains("val coverCutout = if (actor.isSelected) detailCoverFade(snap.detail) else 0f"))
        assertTrue("外盖镂空权重需传给玻璃材质", text.contains("coverWeight = coverCutout"))
    }

    @Test
    fun `detail mode transition keeps smooth enter and exit layers`() {
        val src = File("src/main/kotlin/rhine/music/database/kotlin/MainActivity.kt")
        if (!src.isFile) return
        val text = src.readText()
        assertTrue("详情层必须按过渡进度淡入淡出", text.contains("val detailUiProgress by detailTransition.animateFloat"))
        assertTrue("详情退出后仍需保留到淡出动画结束", text.contains("if (!showLyricsPage && detailUiProgress > 0.001f)"))
        assertTrue("资料库底层需随详情过渡淡出淡入", text.contains("alpha = (1f - detailUiProgress).coerceIn(0f, 1f)"))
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
