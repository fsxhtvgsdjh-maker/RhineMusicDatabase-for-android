package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.scene3d.LabelGlyphs
import rhine.music.database.kotlin.scene3d.OpticalShaders
import rhine.music.database.kotlin.scene3d.isUprightSpineCodePoint
import rhine.music.database.kotlin.ui.LiquidGlassShaders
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
        assertTrue(
            "渲染器必须按输出尺寸与用户倍率计算低档视口",
            text.contains("motionRenderViewport(") && text.contains("snap.motionRenderLow, motionResolutionPercentState"),
        )
        assertTrue("最终合成必须上传 sceneExtent", text.contains("setSceneExtent(extentX, extentY)"))
        assertTrue("低档裁切时 TAA / FSR 让路", text.contains("val bypassMotionPost = croppedViewport && (mode == AaMode.TAA || mode == AaMode.FSR)"))
    }

    @Test
    fun `glass shader prints cover on selected disc in detail`() {
        val glass = OpticalShaders.GLASS_FRAG
        assertTrue("纯色盘片分支必须支持封面权重淡入", glass.contains("float coverFade = saturate(material.optics.w);"))
        assertTrue("盘面需混合银盘印花与封条底色", glass.contains("vec3 printed = mix(discColor, mix(printColor, edgeColor, foil), coverFade);"))
        assertTrue("盘面印花需随封面权重淡入", glass.contains("baseColor = mix(baseColor, printed, coverFade);"))
        assertTrue("透明主题脊背需支持纹理曲名采样", glass.contains("if (m.flags.y > 0.5)"))
        val src = File("src/main/kotlin/rhine/music/database/kotlin/scene3d/OpticalArchiveRenderer.kt")
        if (!src.isFile) return
        val text = src.readText()
        assertTrue("透明主题盘片需按银盘(14)/封面印花(16)切换", text.contains("val discType = if (coverFade > 0.001f) 16f else 14f"))
        assertTrue("详情态盘片需绑定当前卡片封面纹理", text.contains("coverTextureFor(actor)"))
        assertTrue("外盖镂空权重需与盘面封面淡入权重一致", text.contains("val coverCutout = heroCoverFade(actor)"))
        assertTrue("外盖镂空权重需传给玻璃材质", text.contains("coverWeight = coverCutout"))
    }

    @Test
    fun `liquid glass blur and refraction uniforms are wired`() {
        val blur = OpticalShaders.BLUR_FRAG
        assertTrue("BLUR_FRAG 必须保留 Kawase 偏移 uniform", blur.contains("uniform float uOffset;"))
        assertTrue("FINAL_FRAG 必须声明 glassBlurTex", frag.contains("uniform sampler2D glassBlurTex;"))
        assertTrue("FINAL_FRAG 必须声明 uGlassPanelCount", frag.contains("uniform int uGlassPanelCount;"))
        assertTrue("FINAL_FRAG 必须实现 sdRoundedBox", frag.contains("float sdRoundedBox("))
        assertTrue("FINAL_FRAG 必须声明 uGlassDockPill", frag.contains("uniform vec4 uGlassDockPill;"))
        assertTrue("FINAL_FRAG 必须声明 uGlassDockCircle", frag.contains("uniform vec4 uGlassDockCircle;"))
        assertTrue("FINAL_FRAG 必须实现 sminGlass", frag.contains("float sminGlass("))
    }

    @Test
    fun `agsl metaball shaders and physics helpers stay valid`() {
        val dock = LiquidGlassShaders.DOCK_BACKDROP_AGSL
        val lens = LiquidGlassShaders.DROPLET_LENS_AGSL
        assertTrue(dock.contains("uniform shader content;"))
        assertTrue(dock.contains("float smin("))
        assertTrue(dock.contains("float sdRoundBox("))
        assertTrue(dock.contains("uniform float uMergeK;"))
        assertTrue(lens.contains("uniform shader content;"))
        assertTrue(lens.contains("uniform float4 uLensRect;"))

        assertEquals(0f, LiquidGlassShaders.computeMetaballMergePx(100f, 300f, 60f, 1f), 1e-4f)
        assertEquals(0f, LiquidGlassShaders.computeMetaballMergePx(250f, 250f, 60f, 0f), 1e-4f)
        val peak = LiquidGlassShaders.computeMetaballMergePx(250f, 250f, 60f, 1f)
        assertTrue("靠近间隙时融球强度应平滑升高，实际=$peak", peak > 30f && peak <= 60f * 0.72f + 1e-3f)
        assertEquals(0f, LiquidGlassShaders.computeDropletVelocityStretch(0f, 1f), 1e-4f)
        assertEquals(0.24f, LiquidGlassShaders.computeDropletVelocityStretch(9999f, 1f), 1e-4f)
        assertTrue(LiquidGlassShaders.computeDropletVelocityStretch(-1400f, 1f) in 0.05f..0.20f)
    }

    @Test
    fun `spine typography uses upright cjk and realistic aspect`() {
        assertEquals(96, LabelGlyphs.SPINE_TEXTURE_WIDTH)
        assertEquals(1024, LabelGlyphs.SPINE_TEXTURE_HEIGHT)
        assertTrue(isUprightSpineCodePoint('晴'.code))
        assertTrue(isUprightSpineCodePoint('あ'.code))
        assertTrue(isUprightSpineCodePoint('ア'.code))
        assertTrue(isUprightSpineCodePoint('가'.code))
        assertFalse(isUprightSpineCodePoint('A'.code))
        assertFalse(isUprightSpineCodePoint('7'.code))
    }

    @Test
    fun `detail mode transition keeps smooth enter and exit layers`() {
        val src = File("src/main/kotlin/rhine/music/database/kotlin/MainActivity.kt")
        if (!src.isFile) return
        val text = src.readText()
        assertTrue("详情 HUD 过渡需跟随 3D 控制器 detail 视觉进度", text.contains("var detailUiProgress by remember { mutableFloatStateOf(0f) }"))
        assertTrue("过渡循环需读取控制器进度", text.contains("val progress = controller.detailVisualProgress"))
        assertTrue("详情退出后仍需保留到淡出动画结束", text.contains("if (!showLyricsPage && detailUiProgress > 0.001f)"))
        assertTrue("资料库底层需随详情过渡淡出淡入", text.contains("alpha = (1f - detailUiProgress).coerceIn(0f, 1f)"))
        assertTrue("详情完全显现后才隐藏系统栏，避免淡出中的资料库顶栏跳动", text.contains("val immersivePage = showLyricsPage || wideNow || (isDetail && detailUiProgress > 0.98f)"))
    }

    @Test
    fun `surface shader blends archive shell and detail glass continuously`() {
        val surface = OpticalShaders.SURFACE_FRAG
        assertTrue("聚焦系数必须连续取值", surface.contains("float focus = clamp(v_mode, 0.0, 1.0);"))
        assertTrue("玻璃前盖颜色与透明度需按聚焦系数连续混合", surface.contains("color = mix(shellColor, glass, focus);"))
        assertTrue(surface.contains("outAlpha = mix(m.color.a * cardFade, glassAlpha * cardFade, focus);"))
        assertTrue("象牙边框需连续混合烘焙外壳与详情象牙色", surface.contains("color = mix(shellColor, ivory, focus);"))
        assertTrue("受光强度需按聚焦系数渐变", surface.contains("return mix(base, base * (0.55 + 0.45 * ndl) + vec3(spec), focus);"))
        assertFalse("不得在固定阈值处硬切玻璃前盖外观", surface.contains("if (m.flags.x == 3.0 && v_mode > 0.5)"))
        assertFalse("不得在固定阈值处硬切象牙边框外观", surface.contains("if (m.flags.x == 4.0 && v_mode > 0.5)"))
        val src = File("src/main/kotlin/rhine/music/database/kotlin/scene3d/OpticalArchiveRenderer.kt")
        if (!src.isFile) return
        val text = src.readText()
        assertTrue("渲染器需用连续聚焦系数替代 detail 阈值硬切", text.contains("val focusedMode = if (actor.isSelected) detailFocus(snap.detail) else 0f"))
        assertFalse("不应再按 detail > 0.25 硬切聚焦", text.contains("if (snap.detail > 0.25f && actor.isSelected) 1f else 0f"))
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
