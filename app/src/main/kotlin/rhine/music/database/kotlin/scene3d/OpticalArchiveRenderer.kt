package rhine.music.database.kotlin.scene3d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.EGL14
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.util.Log
import rhine.music.database.kotlin.protocol.AaMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 纯 Kotlin OpenGL ES 3.0 3D 光学 CD 架渲染器。
 * 不依赖任何 C++ 渲染封装或 Qt，直接驱动 EGL / GLES30：
 *   1. RGBA16F（回退 RGBA8）HDR 离屏帧缓冲 + 深度缓冲
 *   2. 实例化背景 CD 槽位 + 前景聚焦列完整透光盒体与旋转封面圆盘
 *   3. 1024^2 Mip 图集 + 3D 烘焙光场纹理 + 法线响应图集
 *   4. 全屏 ACES Filmic 色调映射 + sRGB 输出与底部亚克力渐变过渡
 */
class OpticalArchiveRenderer(
    private val context: Context,
    val controller: OpticalSceneController,
) : GLSurfaceView.Renderer {
    companion object {
        private const val TAG = "RhineOpticalGLES3"

        /** 每帧最多上传的封面 / 标签 / 封条纹理数：既保证快速滑过时及时跟上，又控制单帧上传上限。 */
        private const val MAX_COVER_UPLOADS_PER_FRAME = 6
        private const val MAX_LABEL_UPLOADS_PER_FRAME = 6
        private const val MAX_SPINE_UPLOADS_PER_FRAME = 6
        private const val SONG_TEXTURE_CACHE_LIMIT = 128
        private const val MAX_GLASS_PANELS = 12
        private const val FLOATS_PER_VERTEX = 8
        private const val VERTEX_STRIDE_BYTES = FLOATS_PER_VERTEX * 4
        private const val FLOATS_PER_INSTANCE = 20
        private const val INSTANCE_STRIDE_BYTES = FLOATS_PER_INSTANCE * 4

        /** 背景 CD 架只画这三只壳体部件（完整表面着色器里的 type 3 / 4 / 5）。 */
        private val RACK_SHELL_PARTS = setOf("Frosted_Polymer", "Ivory_Edges", "Optical_Diffuser")

        /** 「当前曲目」标签在请求队列里的保留键：真实封面键都是 ≥ 0。 */
        private const val ACTIVE_LABEL_ID = -1
        /** TAA 输出锐化强度（RCAS con0 = 2^-stops，0.5 对应 FSR 50% 档）。 */
        private const val TAA_SHARPEN_CON0 = 0.5f

        /** 透明（玻璃）主题背景与雾色（对齐上游 NativeSceneFrame.cpp:179-186 的 #0E1420 / #182132）。 */
        private val GLASS_BG_LINEAR = BakedAssets.srgbHexToLinear(0x0E1420)
        private val GLASS_FOG_LINEAR = BakedAssets.srgbHexToLinear(0x182132)
    }

    // ------------------------------------------------------------------
    // 按需渲染：重绘请求
    // ------------------------------------------------------------------

    /**
     * 请求重绘的回调（视图注册为 GLSurfaceView.requestRender()）。
     * 可从任意线程调用；这里保证不抛异常、不阻塞。
     */
    @Volatile
    var onInvalidate: (() -> Unit)? = null

    /** 可变分辨率运动档倍率（百分比，40..90）：越低越省电，运动中画面越软。 */
    @Volatile
    private var motionResolutionPercentState: Int = 60

    var motionResolutionPercent: Int
        get() = motionResolutionPercentState
        set(value) {
            val next = value.coerceIn(40, 90)
            if (motionResolutionPercentState != next) {
                motionResolutionPercentState = next
                requestRedraw()
            }
        }

    /** 触发一次重绘：封面是异步到达的，不触发就会出现「封面不刷新」。 */
    private fun requestRedraw() {
        val callback = onInvalidate ?: return
        runCatching { callback() }
    }

    // ------------------------------------------------------------------
    // 渲染设置项：改动后必须重绘一帧才生效（视图按需渲染，不会有「下一帧」兜底）。
    // ------------------------------------------------------------------

    @Volatile
    private var renderScalePercentState: Int = 85

    /** 渲染分辨率倍率（百分比）。 */
    var renderScalePercent: Int
        get() = renderScalePercentState
        set(value) {
            if (renderScalePercentState != value) {
                renderScalePercentState = value
                requestRedraw()
            }
        }

    @Volatile
    private var aaModeState: AaMode = AaMode.OFF

    /** 抗锯齿模式（OFF / FXAA / SSAA / TAA / FSR）。 */
    var aaMode: AaMode
        get() = aaModeState
        set(value) {
            if (aaModeState != value) {
                aaModeState = value
                requestRedraw()
            }
        }

    @Volatile
    private var aaScalePercentState: Int = 125

    /** SSAA 倍率（百分比）。 */
    var aaScalePercent: Int
        get() = aaScalePercentState
        set(value) {
            if (aaScalePercentState != value) {
                aaScalePercentState = value
                requestRedraw()
            }
        }

    @Volatile
    private var fsrSharpnessPercentState: Int = 50

    /** FSR 的 RCAS 锐化强度（百分比）。 */
    var fsrSharpnessPercent: Int
        get() = fsrSharpnessPercentState
        set(value) {
            if (fsrSharpnessPercentState != value) {
                fsrSharpnessPercentState = value
                requestRedraw()
            }
        }

    @Volatile
    private var profilingEnabledState: Boolean = false

    /** 渲染剖析开关：开启后在每个绘制段后调用 glFinish()，把每段的
     * 「CPU 提交」与「等待 GPU 完成」拆开计时，每 30 帧往 logcat 输出一行汇总。
     * glFinish 会明显拖慢帧率，只在测量时打开。 */
    var profilingEnabled: Boolean
        get() = profilingEnabledState
        set(value) {
            if (profilingEnabledState != value) {
                profilingEnabledState = value
                requestRedraw()
            }
        }

    /** 最近一次剖析汇总，供界面读取。 */
    @Volatile
    var lastProfileSummary: String = ""
        private set

    private val profileNames = arrayOf("prep", "floor", "rack", "hero", "post")
    private val profileSubmitNs = LongArray(profileNames.size)
    private val profileFinishNs = LongArray(profileNames.size)
    private var profileFrames = 0
    private var profileFrameNs = 0L
    private var profileLastFrameAt = 0L

    @Volatile
    private var glassThemeState: Boolean = false

    /**
     * 归档场景主题：false = 莱茵，true = 透明（玻璃）。
     * 独立于「界面配色」；资产或着色器缺失时自动退回莱茵。
     */
    var glassTheme: Boolean
        get() = glassThemeState
        set(value) {
            if (glassThemeState != value) {
                glassThemeState = value
                requestRedraw()
            }
        }

    @Volatile
    private var glassBoxOpacityState: Float = 1f

    /**
     * 透明主题 CD 盒外盖的不透明度系数：1 = 默认观感，0 = 完全通透，越大盒体越实。
     * 宿主按「CD 盒透明度」设置换算：60% → 1，0% → 2.5，100% → 0。
     */
    var glassBoxOpacity: Float
        get() = glassBoxOpacityState
        set(value) {
            if (glassBoxOpacityState != value) {
                glassBoxOpacityState = value
                requestRedraw()
            }
        }

    @Volatile
    private var archiveMaskAlphaState: Float = 0.50f

    /** 归档遮罩透明度。 */
    var archiveMaskAlpha: Float
        get() = archiveMaskAlphaState
        set(value) {
            if (archiveMaskAlphaState != value) {
                archiveMaskAlphaState = value
                requestRedraw()
            }
        }

    @Volatile
    private var vsyncEnabledState: Boolean = true

    /** 垂直同步开关。 */
    var vsyncEnabled: Boolean
        get() = vsyncEnabledState
        set(value) {
            if (vsyncEnabledState != value) {
                vsyncEnabledState = value
                requestRedraw()
            }
        }

    @Volatile
    private var renderPausedState: Boolean = false

    @Volatile
    private var resetFpsWindow: Boolean = false

    /** 场景被不透明上层页面完全覆盖时暂停续帧（不销毁 EGL 上下文）。 */
    var renderPaused: Boolean
        get() = renderPausedState
        set(value) {
            if (renderPausedState != value) {
                renderPausedState = value
                if (!value) {
                    resetFpsWindow = true
                }
            }
        }

    private var appliedVsync: Boolean? = null

    @Volatile
    private var clearCoversRequested = false

    /** 上一次实际使用的可变分辨率档位（仅用于切换时输出一条日志）。 */
    private var lastLowViewport: Boolean? = null

    // ---- 自动画质检测（首次启动基准测速用）----

    /** 基准测速期间强制持续出帧（场景静止时也会请求下一帧）。 */
    @Volatile
    var autoBenchmarkActive: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                requestRedraw()
            }
        }

    /** 已完成的 onDrawFrame 帧数：供首次启动自动画质检测按墙钟采样帧率。 */
    @Volatile
    var renderedFrameCount: Long = 0L
        private set

    // ---- CD 盒侧面（封条）曲名覆盖层 ----

    @Volatile
    private var spineTitlesEnabledState: Boolean = false

    /** 是否在 CD 盒侧面显示歌曲标题（设置项「CD 盒侧面显示歌曲标题」）。 */
    var spineTitlesEnabled: Boolean
        get() = spineTitlesEnabledState
        set(value) {
            if (spineTitlesEnabledState != value) {
                spineTitlesEnabledState = value
                requestRedraw()
            }
        }

    private var spineProgram = 0
    private var spineVao = 0
    private var spineVbo = 0
    private var spineVertCount = 0

    // ---- 俯瞰态 3D 歌单标识（Archive_HUD）与 3D 全息索引标尺（Archive_Index）----

    private class OverviewTileSlot(
        var key: Overview3dGlyphs.LabelKey? = null,
        var lastUsed: Long = 0L,
    )

    private var overviewHudProgram = 0
    private var overviewHudOpacityLoc = -1
    private var overviewHudGlassLoc = -1
    private var overviewIndexProgram = 0
    private var overviewIndexOpacityLoc = -1
    private var overviewIndexGlassLoc = -1
    private var overviewQuadVao = 0
    private var overviewQuadVbo = 0
    private var overviewInstanceVbo = 0
    private var overviewHudAtlasTex = 0
    private var overviewDigitAtlasTex = 0
    private var overviewTileGen = 0L
    private val overviewTiles = Array(Overview3dGlyphs.TILE_COUNT) { OverviewTileSlot() }
    private var overviewInstanceBuf: FloatBuffer =
        ByteBuffer.allocateDirect(48 * INSTANCE_STRIDE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var overviewTileUploadBuf: ByteBuffer =
        ByteBuffer.allocateDirect(Overview3dGlyphs.TILE_WIDTH * Overview3dGlyphs.TILE_HEIGHT)

    /** 封面键 → 封条曲名纹理。超过上限淘汰最久未用的并释放纹理。 */
    private val spineTexBySong = object : LinkedHashMap<Int, Int>(144, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Int>): Boolean {
            if (size > SONG_TEXTURE_CACHE_LIMIT) {
                GLES30.glDeleteTextures(1, intArrayOf(eldest.value), 0)
                spineKeyBySong.remove(eldest.key)
                return true
            }
            return false
        }
    }

    /** 封面键 → 生成该封条纹理时使用的 标题|纸底色|主题 键，用于判断是否需要重绘。 */
    private val spineKeyBySong = HashMap<Int, String>()

    // ---- 实时液态玻璃面板（GPU Kawase 模糊 + SDF 折射 / 色散 / 高光边缘）----

    data class GlassPanel(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val cornerRadiusUvY: Float,
        val accent: Float,
        val alpha: Float,
    )

    data class GlassDockMetaball(
        val pillLeft: Float,
        val pillTop: Float,
        val pillRight: Float,
        val pillBottom: Float,
        val circleCx: Float,
        val circleCy: Float,
        val circleRadiusUvY: Float,
        val mergeKUvY: Float,
    )

    private val glassPanels = ConcurrentHashMap<String, GlassPanel>()
    @Volatile
    private var glassDockMetaball: GlassDockMetaball? = null
    private val glassRectsFloats = FloatArray(MAX_GLASS_PANELS * 4)
    private val glassMetaFloats = FloatArray(MAX_GLASS_PANELS * 4)
    private val glassBlurTargets = arrayOf(ColorTarget(), ColorTarget())
    private var blurProgram = 0
    private var blurProgramFailed = false
    private var blurOffsetLoc = -1
    private var finalGlassPanelCountLoc = -1
    private var finalGlassRectsLoc = -1
    private var finalGlassMetaLoc = -1
    private var finalGlassDockPillLoc = -1
    private var finalGlassDockCircleLoc = -1

    fun updateGlassPanel(
        id: String,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cornerRadiusUvY: Float,
        accent: Float = 0f,
        alpha: Float = 1f,
    ) {
        if (right - left <= 0.002f || bottom - top <= 0.002f || alpha <= 0.001f) {
            removeGlassPanel(id)
            return
        }
        val next = GlassPanel(
            left = left.coerceIn(-0.15f, 1.15f),
            top = top.coerceIn(-0.15f, 1.15f),
            right = right.coerceIn(-0.15f, 1.15f),
            bottom = bottom.coerceIn(-0.15f, 1.15f),
            cornerRadiusUvY = cornerRadiusUvY.coerceAtLeast(0f),
            accent = accent.coerceIn(0f, 1f),
            alpha = alpha.coerceIn(0f, 1f),
        )
        val prev = glassPanels.put(id, next)
        val changed = prev == null ||
            kotlin.math.abs(prev.left - next.left) > 0.0015f ||
            kotlin.math.abs(prev.top - next.top) > 0.0015f ||
            kotlin.math.abs(prev.right - next.right) > 0.0015f ||
            kotlin.math.abs(prev.bottom - next.bottom) > 0.0015f ||
            kotlin.math.abs(prev.cornerRadiusUvY - next.cornerRadiusUvY) > 0.0015f ||
            kotlin.math.abs(prev.accent - next.accent) > 0.01f ||
            kotlin.math.abs(prev.alpha - next.alpha) > 0.01f
        if (changed) requestRedraw()
    }

    fun removeGlassPanel(id: String) {
        if (glassPanels.remove(id) != null) requestRedraw()
    }

    fun updateGlassDockMetaball(
        pillLeft: Float,
        pillTop: Float,
        pillRight: Float,
        pillBottom: Float,
        circleCx: Float,
        circleCy: Float,
        circleRadiusUvY: Float,
        mergeKUvY: Float,
    ) {
        if (pillRight - pillLeft <= 0.002f || pillBottom - pillTop <= 0.002f) {
            clearGlassDockMetaball()
            return
        }
        val next = GlassDockMetaball(
            pillLeft = pillLeft.coerceIn(-0.15f, 1.15f),
            pillTop = pillTop.coerceIn(-0.15f, 1.15f),
            pillRight = pillRight.coerceIn(-0.15f, 1.15f),
            pillBottom = pillBottom.coerceIn(-0.15f, 1.15f),
            circleCx = circleCx.coerceIn(-0.15f, 1.15f),
            circleCy = circleCy.coerceIn(-0.15f, 1.15f),
            circleRadiusUvY = circleRadiusUvY.coerceAtLeast(0f),
            mergeKUvY = mergeKUvY.coerceAtLeast(0f),
        )
        val prev = glassDockMetaball
        glassDockMetaball = next
        val changed = prev == null ||
            kotlin.math.abs(prev.pillLeft - next.pillLeft) > 0.001f ||
            kotlin.math.abs(prev.pillTop - next.pillTop) > 0.001f ||
            kotlin.math.abs(prev.pillRight - next.pillRight) > 0.001f ||
            kotlin.math.abs(prev.pillBottom - next.pillBottom) > 0.001f ||
            kotlin.math.abs(prev.circleCx - next.circleCx) > 0.001f ||
            kotlin.math.abs(prev.circleCy - next.circleCy) > 0.001f ||
            kotlin.math.abs(prev.circleRadiusUvY - next.circleRadiusUvY) > 0.001f ||
            kotlin.math.abs(prev.mergeKUvY - next.mergeKUvY) > 0.001f
        if (changed) requestRedraw()
    }

    fun clearGlassDockMetaball() {
        if (glassDockMetaball != null) {
            glassDockMetaball = null
            requestRedraw()
        }
    }

    fun clearGlassPanels() {
        var changed = false
        if (glassPanels.isNotEmpty()) {
            glassPanels.clear()
            changed = true
        }
        if (glassDockMetaball != null) {
            glassDockMetaball = null
            changed = true
        }
        if (changed) requestRedraw()
    }

    @Volatile
    var lastHeroCount: Int = 0
        private set

    @Volatile
    var lastRackCount: Int = 0
        private set

    @Volatile
    var lastRenderWidth: Int = 0
        private set

    @Volatile
    var lastRenderHeight: Int = 0
        private set

    private var assets: BakedAssets? = null

    private var surfaceProgram = 0
    private var finalProgram = 0
    /** 背景 CD 架的精简表面着色器；创建失败时为 0，机架退回完整表面着色器。 */
    private var rackProgram = 0
    private var taaProgram = 0
    private var fxaaProgram = 0
    private var easuProgram = 0
    private var rcasProgram = 0
    private var globalUbo = 0
    private var surfaceUbo = 0

    private var cassetteVao = 0
    private var cassetteVbo = 0
    private var cassetteEbo = 0
    private var cassetteInstanceVbo = 0

    private var heroSingleInstanceVbo = 0
    private var floorVao = 0
    private var floorVbo = 0
    private var discPrintVao = 0
    private var discPrintVbo = 0
    private var discPrintCount = 0
    private var discBodyVao = 0
    private var discBodyVbo = 0
    private var discBodyCount = 0
    private var discHubVao = 0
    private var discHubVbo = 0
    private var discHubCount = 0
    private var quadVao = 0

    // ---- 透明（玻璃）主题：与莱茵主题完全隔离的一套资产 / 着色器 / 缓冲 ----

    private var glassAssets: GlassAssets? = null
    private var glassProgram = 0
    private var glassVao = 0
    private var glassVbo = 0
    private var glassEbo = 0
    private var glassAtlasTex = 0

    /** 封条默认底色（上游透明主题的 defaultSpineColor）。 */
    private val defaultSealColor = floatArrayOf(239f / 255f, 236f / 255f, 231f / 255f)

    /** 封面键 → 由封面平均色算出的封条底色；与 coverTexBySong 同步淘汰。 */
    private val sealColorBySong = object : LinkedHashMap<Int, FloatArray>(144, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, FloatArray>): Boolean =
            size > SONG_TEXTURE_CACHE_LIMIT
    }

    /** 「当前曲目」封面的封条底色。 */
    private var activeSealColor: FloatArray? = null

    private var surfaceAtlasTex = 0
    private var lightAtlasTex = 0
    private var normalAtlasTex = 0
    private var whiteTex = 0
    private var placeholderCoverTex = 0
    private var activeCoverTex = 0
    private val coverTexBySong = object : LinkedHashMap<Int, Int>(144, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Int>): Boolean {
            if (size > SONG_TEXTURE_CACHE_LIMIT) {
                GLES30.glDeleteTextures(1, intArrayOf(eldest.value), 0)
                uploadedCoverRefs.remove(eldest.key)
                submittedCoverRefs.remove(eldest.key)
                return true
            }
            return false
        }
    }

    @Volatile
    private var pendingCoverBitmap: Bitmap? = null
    private val pendingSongCovers = ConcurrentHashMap<Int, Bitmap>()
    private val submittedCoverRefs = ConcurrentHashMap<Int, java.lang.ref.WeakReference<Bitmap>>()

    /** 封面键 → 已上传位图的弱引用：同一张位图重复投递时不再重传（切换栏位时会重复投递几十张）。 */
    private val uploadedCoverRefs = HashMap<Int, java.lang.ref.WeakReference<Bitmap>>()
    private var activeCoverRef: java.lang.ref.WeakReference<Bitmap>? = null

    // ---- 曲目标签（CD 盒正面的贴纸）----

    private var labelPlaneVao = 0
    private var labelPlaneVbo = 0
    private var labelPlaneCount = 0

    /** 「当前曲目」的标签纹理：选中卡片缺自己的标签时回落到它。 */
    private var activeLabelTex = 0

    /** 封面键 → 最近一次登记的标签内容；上下文重建后据此重新生成纹理。 */
    private val labelContentBySong = LinkedHashMap<Int, LabelContent>()

    /** 封面键 → 该曲目的标签纹理。超过上限时淘汰最久未用的，并释放对应 GL 纹理。 */
    private val labelTexBySong = object : LinkedHashMap<Int, Int>(144, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Int>): Boolean {
            if (size > SONG_TEXTURE_CACHE_LIMIT) {
                GLES30.glDeleteTextures(1, intArrayOf(eldest.value), 0)
                labelContentBySong.remove(eldest.key)
                submittedLabelRevisions.remove(eldest.key)
                return true
            }
            return false
        }
    }

    /** 最近一次登记的「当前曲目」标签内容。 */
    private var activeLabelContent: LabelContent? = null

    @Volatile
    private var clearLabelsRequested = false

    /** UI 线程投递、GL 线程消费的标签生成请求（按 coverId 去重合并）。 */
    private val pendingLabels = ConcurrentHashMap<Int, LabelRequest>()
    private val submittedLabelRevisions = ConcurrentHashMap<Int, String>()

    /** 一条标签内容：封面键 + 四段文字。 */
    private class LabelContent(
        val coverId: Int,
        val title: String,
        val artist: String,
        val kind: String,
        val id: String,
    ) {
        /** 修订号：内容没变就不重新生成位图（对应 Qt 的 labelRevision）。 */
        val revision: String get() = "$title|$artist|$kind|$id"
    }

    /** UI 线程投递的一条标签生成请求。 */
    private class LabelRequest(
        val coverId: Int,
        val title: String,
        val artist: String,
        val kind: String,
        val id: String,
    )

    private var fboId = 0
    private var fboColorTex = 0
    private var fboDepthRb = 0
    private var fboWidth = 0
    private var fboHeight = 0
    private var viewWidth = 1
    private var viewHeight = 1

    /** 一张颜色纹理 + 它的 FBO，按需重建。 */
    private class ColorTarget {
        var fbo = 0
        var tex = 0
        var width = 0
        var height = 0
    }

    /** HDR 场景经色调映射后的中间结果，TAA / FSR 的输入。 */
    private val ldrTarget = ColorTarget()

    /** TAA 历史双缓冲。 */
    private val taaHistory = arrayOf(ColorTarget(), ColorTarget())
    private var taaIndex = 0
    private var taaHistoryValid = false

    /** FSR 的 EASU 输出与 RCAS 输出（都是显示分辨率）。 */
    private val fsrTargets = arrayOf(ColorTarget(), ColorTarget())

    /** FXAA 输出目标：FXAA / SSAA 为显示分辨率，FSR 直通前为渲染分辨率。 */
    private val fxaaTarget = ColorTarget()

    /** 深度拷贝：TAA 用它做相机重投影，避免把场景 FBO 的深度换成纹理。 */
    private var depthCopyFbo = 0
    private var depthCopyTex = 0
    private var depthCopyWidth = 0
    private var depthCopyHeight = 0

    private var jitterPhase = 0

    /** TAA / FSR 后处理着色器是否已创建；创建失败后不再重试。 */
    private var postProgramsReady = false
    private var postProgramsFailed = false

    private var finalUseAaLoc = -1
    private var finalSkipAcrylicLoc = -1
    private var finalSceneExtentLoc = -1
    private var taaCurInvViewProjLoc = -1
    private var taaCurViewProjLoc = -1
    private var taaPrevViewProjLoc = -1
    private var taaHistoryValidLoc = -1
    private var easuCon0Loc = -1
    private var easuCon1Loc = -1
    private var rcasCon0Loc = -1

    private var cassetteInstanceBoundVbo = 0
    private var glassInstanceBoundVbo = 0
    private val identityMat = Mat4.identity()

    /** 上一帧未抖动的 viewProj；null 表示没有可用历史。 */
    private var prevViewProj: Mat4? = null

    private val globalFloats = FloatArray(184)
    private val globalBuffer: FloatBuffer =
        ByteBuffer.allocateDirect(184 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val surfaceFloats = FloatArray(32)
    private val surfaceBuffer: FloatBuffer =
        ByteBuffer.allocateDirect(32 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val singleInstanceFloats = FloatArray(FLOATS_PER_INSTANCE)
    private val singleInstanceBuffer: FloatBuffer =
        ByteBuffer.allocateDirect(INSTANCE_STRIDE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var rackInstanceBuffer: FloatBuffer =
        ByteBuffer.allocateDirect(256 * INSTANCE_STRIDE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()

    /** 背景实例排序用的 (距离位模式 << 32 | 序号) 键，复用避免每帧分配。 */
    private var rackSortKeys = LongArray(256)

    // FPS 采样供界面 HUD 展示
    @Volatile
    private var fpsValue: Int = 0

    /** 最近一次出帧的时刻（纳秒）。 */
    @Volatile
    private var lastFrameAtNs: Long = 0L

    /**
     * 当前帧率（最近 500 ms 采样）。
     * 按需渲染下超过 1 秒没有出帧就报 0，避免 HUD 一直显示停帧前的旧值。
     */
    val currentFps: Int
        get() {
            if (renderPausedState && !autoBenchmarkActive) return 0
            val last = lastFrameAtNs
            if (last == 0L) return 0
            return if (System.nanoTime() - last > 1_000_000_000L) 0 else fpsValue
        }

    @Volatile
    var rendererInfo: String = "GLES 3.0"
        private set

    private var fpsFrames = 0
    private var fpsTimerNs = System.nanoTime()

    private val darkColors: Map<String, Triple<Float, Float, Float>> by lazy {
        mapOf(
            "Frosted_Polymer" to BakedAssets.srgbHexToLinear(0x626B70),
            "Ivory_Edges" to BakedAssets.srgbHexToLinear(0x687277),
            "Optical_Diffuser" to BakedAssets.srgbHexToLinear(0x192226),
            "Titanium_Fasteners" to BakedAssets.srgbHexToLinear(0xB1B9BB),
            "Index_Inlay" to BakedAssets.srgbHexToLinear(0xC6A36B),
            "Printed_Label" to BakedAssets.srgbHexToLinear(0x303A3E),
            "Subsurface_Optics" to BakedAssets.srgbHexToLinear(0x939E9F),
            "Optical_Edges" to BakedAssets.srgbHexToLinear(0xBBC3BC),
            "Carbon_Ink" to BakedAssets.srgbHexToLinear(0xB6BDB8),
        )
    }
    private val fallbackDarkColor = BakedAssets.srgbHexToLinear(0x969F9F)

    private val highFrostedColor = BakedAssets.srgbHexToLinear(0xFFFDFA)
    private val highIvoryColor = BakedAssets.srgbHexToLinear(0xF0E7DF)
    private val highDiffuserColor = BakedAssets.srgbHexToLinear(0xE2DAD4)
    private val lowFrostedColor = BakedAssets.srgbHexToLinear(0xFFF7ED)
    private val lowIvoryColor = BakedAssets.srgbHexToLinear(0xFFF5E9)
    private val lowDiffuserColor = BakedAssets.srgbHexToLinear(0x806447)

    fun setCoverBitmap(bitmap: Bitmap?) {
        pendingCoverBitmap = bitmap
        requestRedraw()
    }

    /** 按封面键（栏 id × 10000 + 栏内曲目序号）缓存封面纹理，跨栏不冲突。 */
    fun setCoverForId(coverId: Int, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        if (!clearCoversRequested && submittedCoverRefs[coverId]?.get() === bitmap) return
        submittedCoverRefs[coverId] = java.lang.ref.WeakReference(bitmap)
        pendingSongCovers[coverId] = bitmap
        requestRedraw()
    }

    fun clearCoverTextures() {
        submittedCoverRefs.clear()
        clearCoversRequested = true
        requestRedraw()
    }

    /** GL 上下文重建后封面纹理句柄全部失效（位图在宿主手里，这里没有副本）。 */
    @Volatile
    private var coverTexturesLost = false

    /**
     * 宿主轮询用：上下文重建过就返回一次 true（只返回一次）。
     * 宿主据此把可见封面重新送一遍；在那之前唱盘退回占位封面。
     */
    fun consumeCoverTexturesLost(): Boolean {
        val lost = coverTexturesLost
        coverTexturesLost = false
        return lost
    }

    /**
     * GL 上下文重建后所有 GL 对象句柄都失效：封面纹理只清句柄、不按旧编号删除
     * （旧编号在新上下文里可能已经属于别的纹理，删掉会把别人的纹理删坏）。
     */
    private fun resetCoverTexturesForNewContext() {
        activeCoverTex = 0
        coverTexBySong.clear()
        uploadedCoverRefs.clear()
        submittedCoverRefs.clear()
        sealColorBySong.clear()
        activeSealColor = null
        activeCoverRef = null
        clearCoversRequested = false
        coverTexturesLost = true
    }

    private fun labelRevisionOf(title: String, artist: String, kind: String, id: String): String =
        "$title|$artist|$kind|$id"

    /**
     * 登记某个封面键（栏 id × 10000 + 栏内曲目序号）对应的曲目标签。
     *
     * 可从 UI 线程任意时刻调用（包括 GL 表面还没建好的时候）：
     * 这里只入队，真正的位图生成与纹理上传在 GL 线程的 onDrawFrame 里做。
     */
    fun setLabelForId(coverId: Int, title: String, artist: String, kind: String, id: String) {
        val rev = labelRevisionOf(title, artist, kind, id)
        if (!clearLabelsRequested && submittedLabelRevisions[coverId] == rev) return
        submittedLabelRevisions[coverId] = rev
        pendingLabels[coverId] = LabelRequest(coverId, title, artist, kind, id)
        requestRedraw()
    }

    /**
     * 登记「当前曲目」的标签：选中卡片没有自己的标签时回落到它。
     * 其余卡片没有自己的标签就整块不画，绝不借用别人的文字。
     */
    fun setActiveLabel(title: String, artist: String, kind: String, id: String) {
        val rev = labelRevisionOf(title, artist, kind, id)
        if (!clearLabelsRequested && submittedLabelRevisions[ACTIVE_LABEL_ID] == rev) return
        submittedLabelRevisions[ACTIVE_LABEL_ID] = rev
        pendingLabels[ACTIVE_LABEL_ID] = LabelRequest(ACTIVE_LABEL_ID, title, artist, kind, id)
        requestRedraw()
    }

    /** 清空全部标签纹理（换歌单 / 清缓存时调用）。 */
    fun clearLabelTextures() {
        submittedLabelRevisions.clear()
        clearLabelsRequested = true
        requestRedraw()
    }

    private fun desiredRenderDimensions(): Pair<Int, Int> {
        val base = renderScalePercent.coerceIn(50, 100) / 100f
        val aaMult = if (aaMode == AaMode.SSAA) aaScalePercent.coerceIn(100, 200) / 100f else 1f
        val effective = (base * aaMult).coerceIn(0.45f, 2.0f)
        val rw = max(1, (viewWidth * effective).toInt())
        val rh = max(1, (viewHeight * effective).toInt())
        return rw to rh
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        rendererInfo = buildString {
            append(GLES30.glGetString(GLES30.GL_RENDERER) ?: "OpenGL ES 3.0")
        }
        Log.i(TAG, "Surface created: $rendererInfo | ${GLES30.glGetString(GLES30.GL_VERSION)}")

        val atlasHighRes = runCatching {
            rhine.music.database.kotlin.data.RhineSettingsStore.loadArchiveAtlasHighRes(context)
        }.getOrDefault(false)
        val loaded = BakedAssets.load(context.assets, atlasHighRes)
        assets = loaded
        if (loaded.slotCount > 0 && controller.trackCount <= 0) {
            controller.trackCount = 30
        }

        // 透明主题资产：任何一项缺失都只让透明主题不可用，绝不让启动路径硬失败。
        glassAssets = GlassAssets.load(context.assets)
        glassProgram = 0
        glassVao = 0
        glassVbo = 0
        glassEbo = 0
        glassAtlasTex = 0
        sealColorBySong.clear()
        activeSealColor = null

        // 标签位图要用随包字体（RhineMiSans）：先装字体。
        LabelGlyphs.attach(context)
        // 上下文重建后所有纹理句柄都失效，按已登记的内容重新生成一遍。
        resetLabelTexturesForNewContext()

        surfaceProgram = createProgram(OpticalShaders.SURFACE_VERT, OpticalShaders.SURFACE_FRAG)
        finalProgram = createProgram(OpticalShaders.QUAD_VERT, OpticalShaders.FINAL_FRAG)
        // 封条曲名覆盖层着色器：失败时仅关闭侧面曲名，不影响其它渲染。
        spineProgram = 0
        runCatching {
            spineProgram = createProgram(OpticalShaders.SPINE_VERT, OpticalShaders.SPINE_FRAG)
        }.onFailure { error ->
            Log.e(TAG, "封条曲名着色器创建失败，侧面曲名不可用", error)
            spineProgram = 0
        }
        spineVao = 0
        spineVbo = 0
        spineVertCount = 0
        spineTexBySong.clear()
        spineKeyBySong.clear()
        // 俯瞰态 3D 歌单标识与全息标尺着色器（失败时静默降级，不阻断启动）。
        overviewHudProgram = 0
        overviewIndexProgram = 0
        overviewHudOpacityLoc = -1
        overviewHudGlassLoc = -1
        overviewIndexOpacityLoc = -1
        overviewIndexGlassLoc = -1
        overviewQuadVao = 0
        overviewQuadVbo = 0
        overviewInstanceVbo = 0
        overviewHudAtlasTex = 0
        overviewDigitAtlasTex = 0
        overviewTileGen = 0L
        overviewTiles.forEach {
            it.key = null
            it.lastUsed = 0L
        }
        runCatching {
            overviewHudProgram = createProgram(OpticalShaders.ARCHIVE_HUD_VERT, OpticalShaders.ARCHIVE_HUD_FRAG)
            GLES30.glUseProgram(overviewHudProgram)
            val hudGlobalIdx = GLES30.glGetUniformBlockIndex(overviewHudProgram, "GlobalBlock")
            if (hudGlobalIdx >= 0) GLES30.glUniformBlockBinding(overviewHudProgram, hudGlobalIdx, 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(overviewHudProgram, "hudAtlas"), 4)
            overviewHudOpacityLoc = GLES30.glGetUniformLocation(overviewHudProgram, "uOpacity")
            overviewHudGlassLoc = GLES30.glGetUniformLocation(overviewHudProgram, "uGlassMode")

            overviewIndexProgram = createProgram(OpticalShaders.ARCHIVE_HUD_VERT, OpticalShaders.ARCHIVE_INDEX_FRAG)
            GLES30.glUseProgram(overviewIndexProgram)
            val idxGlobalIdx = GLES30.glGetUniformBlockIndex(overviewIndexProgram, "GlobalBlock")
            if (idxGlobalIdx >= 0) GLES30.glUniformBlockBinding(overviewIndexProgram, idxGlobalIdx, 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(overviewIndexProgram, "digitAtlas"), 4)
            overviewIndexOpacityLoc = GLES30.glGetUniformLocation(overviewIndexProgram, "uOpacity")
            overviewIndexGlassLoc = GLES30.glGetUniformLocation(overviewIndexProgram, "uGlassMode")
        }.onFailure { error ->
            Log.e(TAG, "俯瞰 3D 标签/标尺着色器创建失败", error)
            overviewHudProgram = 0
            overviewIndexProgram = 0
        }
        // 机架精简着色器是可降级路径：个别驱动上编译失败时只让机架退回完整表面着色器，
        // 不能连带让整个应用起不来。
        rackProgram = 0
        runCatching {
            rackProgram = createProgram(OpticalShaders.RACK_VERT, OpticalShaders.RACK_FRAG)
        }.onFailure { error ->
            Log.e(TAG, "机架精简着色器创建失败，机架退回完整表面着色器", error)
            rackProgram = 0
        }
        glassAssets?.let { glass ->
            runCatching {
                glassProgram = createProgram(OpticalShaders.GLASS_VERT, OpticalShaders.GLASS_FRAG)
            }.onFailure { error ->
                Log.e(TAG, "透明主题着色器创建失败，退回莱茵主题", error)
                glassProgram = 0
            }
            if (glassProgram != 0) {
                runCatching { createGlassResources(glass) }.onFailure { error ->
                    Log.e(TAG, "透明主题资源创建失败，退回莱茵主题", error)
                    glassProgram = 0
                }
            }
        }
        // TAA / FSR / FXAA 的着色器按需创建（见 ensurePostPrograms），不在启动时无条件编译：

        // 某个后处理着色器在个别驱动上编译失败时，不能连带让整个应用起不来。
        taaProgram = 0
        fxaaProgram = 0
        easuProgram = 0
        rcasProgram = 0
        postProgramsReady = false
        postProgramsFailed = false
        finalUseAaLoc = -1
        finalSkipAcrylicLoc = -1
        finalSceneExtentLoc = -1
        finalGlassPanelCountLoc = -1
        finalGlassRectsLoc = -1
        finalGlassMetaLoc = -1
        finalGlassDockPillLoc = -1
        finalGlassDockCircleLoc = -1
        blurProgram = 0
        blurProgramFailed = false
        blurOffsetLoc = -1
        taaCurInvViewProjLoc = -1
        taaCurViewProjLoc = -1
        taaPrevViewProjLoc = -1
        taaHistoryValidLoc = -1
        easuCon0Loc = -1
        easuCon1Loc = -1
        rcasCon0Loc = -1
        cassetteInstanceBoundVbo = 0
        glassInstanceBoundVbo = 0

        // 上下文重建后所有离屏目标都要重新分配：fbo 与 tex 必须一起清零。
        // 只清 fbo 不清 tex 的话，重建时 deleteColorTarget 会按旧编号去删，
        // 而旧编号在新上下文里可能已经属于别的纹理。
        for (target in arrayOf(ldrTarget, *taaHistory, *fsrTargets, fxaaTarget, *glassBlurTargets)) {
            target.fbo = 0
            target.tex = 0
            target.width = 0
            target.height = 0
        }
        depthCopyFbo = 0
        depthCopyTex = 0
        depthCopyWidth = 0
        depthCopyHeight = 0
        // HDR 场景目标同理：rebuildHdrFbo 在「尺寸没变」时会直接返回，
        // 不把句柄清零就会继续用旧上下文里的 fboColorTex 编号——最终合成那一遍
        // 会采到别的纹理，表现为整屏被拉花的贴图（上下文重建后必现）。
        fboId = 0
        fboColorTex = 0
        fboDepthRb = 0
        fboWidth = 0
        fboHeight = 0
        taaHistoryValid = false
        prevViewProj = null
        lastLowViewport = null
        resetCoverTexturesForNewContext()

        bindUniformAndSamplers()
        createBuffersAndGeometry(loaded)
        createBakedTextures(loaded)

        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        quadVao = vaos[0]

        // 上下文重建后至少要出一帧（按需渲染模式下不会有「自动的下一帧」）。
        requestRedraw()
    }

    /**
     * 首次用到 TAA / FSR / FXAA / SSAA 时才编译它们的后处理着色器。
     * 任一程序编译失败都只让这些模式降级为「关闭」，不抛异常、不影响启动。
     */
    private fun ensurePostPrograms(): Boolean {
        if (postProgramsReady) return true
        if (postProgramsFailed) return false
        val ok = runCatching {
            taaProgram = createProgram(OpticalShaders.QUAD_VERT, OpticalShaders.TAA_FRAG)
            fxaaProgram = createProgram(OpticalShaders.QUAD_VERT, OpticalShaders.FXAA_FRAG)
            easuProgram = createProgram(OpticalShaders.QUAD_VERT, OpticalShaders.EASU_FRAG)
            rcasProgram = createProgram(OpticalShaders.QUAD_VERT, OpticalShaders.RCAS_FRAG)
            bindPostSamplers()
        }.onFailure { error ->
            Log.e(TAG, "TAA / FSR / FXAA 着色器创建失败，抗锯齿降级为关闭", error)
        }.isSuccess
        if (ok) {
            postProgramsReady = true
        } else {
            postProgramsFailed = true
            taaProgram = 0
            fxaaProgram = 0
            easuProgram = 0
            rcasProgram = 0
        }
        return ok
    }

    private fun bindPostSamplers() {
        GLES30.glUseProgram(taaProgram)
        val tgIdx = GLES30.glGetUniformBlockIndex(taaProgram, "GlobalBlock")
        if (tgIdx >= 0) GLES30.glUniformBlockBinding(taaProgram, tgIdx, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(taaProgram, "currentColor"), 2)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(taaProgram, "historyColor"), 3)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(taaProgram, "depthTex"), 4)
        taaCurInvViewProjLoc = GLES30.glGetUniformLocation(taaProgram, "uCurInvViewProj")
        taaCurViewProjLoc = GLES30.glGetUniformLocation(taaProgram, "uCurViewProj")
        taaPrevViewProjLoc = GLES30.glGetUniformLocation(taaProgram, "uPrevViewProj")
        taaHistoryValidLoc = GLES30.glGetUniformLocation(taaProgram, "uHistoryValid")

        GLES30.glUseProgram(fxaaProgram)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(fxaaProgram, "color"), 2)

        GLES30.glUseProgram(easuProgram)
        val egIdx = GLES30.glGetUniformBlockIndex(easuProgram, "GlobalBlock")
        if (egIdx >= 0) GLES30.glUniformBlockBinding(easuProgram, egIdx, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(easuProgram, "color"), 2)
        easuCon0Loc = GLES30.glGetUniformLocation(easuProgram, "uCon0")
        easuCon1Loc = GLES30.glGetUniformLocation(easuProgram, "uCon1")

        GLES30.glUseProgram(rcasProgram)
        val rgIdx = GLES30.glGetUniformBlockIndex(rcasProgram, "GlobalBlock")
        if (rgIdx >= 0) GLES30.glUniformBlockBinding(rcasProgram, rgIdx, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(rcasProgram, "color"), 2)
        rcasCon0Loc = GLES30.glGetUniformLocation(rcasProgram, "uCon0")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = max(1, width)
        viewHeight = max(1, height)
        val (rw, rh) = desiredRenderDimensions()
        rebuildHdrFbo(rw, rh)
        // 渲染分辨率可能变了：重绘一帧让新尺寸生效。
        requestRedraw()
    }

    override fun onDrawFrame(gl: GL10?) {
        val loaded = assets ?: return
        if (appliedVsync != vsyncEnabled) {
            appliedVsync = vsyncEnabled
            runCatching {
                EGL14.eglSwapInterval(EGL14.eglGetCurrentDisplay(), if (vsyncEnabled) 1 else 0)
            }
        }
        val (rw, rh) = desiredRenderDimensions()
        if (rw != fboWidth || rh != fboHeight) {
            rebuildHdrFbo(rw, rh)
        }
        lastRenderWidth = rw
        lastRenderHeight = rh

        val snap = controller.stepAndBuildFrame(viewWidth, viewHeight)
        val priorityActors = prioritizeHeroActorsCenterOut(snap.heroActors)
        uploadPendingCoverIfAny(priorityActors)
        uploadPendingLabelsIfAny(priorityActors)
        lastHeroCount = snap.heroActors.size
        lastRackCount = snap.rackInstances.instanceCount
        val glass = glassAssets
        val useGlass = glassTheme && glass != null && glassProgram != 0
        if (spineTitlesEnabledState) ensureSpineTextures(snap, priorityActors, useGlass)
        val mode = aaMode
        // 可变分辨率低档：场景视口按输出尺寸的 60% 等比缩小并锚定在场景纹理左下角原点。
        val (sceneW, sceneH) = motionRenderViewport(
            fboWidth, fboHeight, viewWidth, viewHeight, snap.motionRenderLow, motionResolutionPercentState,
        )
        val croppedViewport = sceneW != fboWidth || sceneH != fboHeight
        if (lastLowViewport != croppedViewport) {
            lastLowViewport = croppedViewport
            Log.i(TAG, "motion resolution low=$croppedViewport viewport=${sceneW}x${sceneH} fbo=${fboWidth}x$fboHeight")
        }
        val extentX = sceneW.toFloat() / fboWidth
        val extentY = sceneH.toFloat() / fboHeight
        // 依赖运动历史的 TAA / FSR 在低档裁切期间让路：跳过其解析 pass，
        // 由最终合成直接放大有效区；恢复上限后历史从当前帧重新累积。
        val bypassMotionPost = croppedViewport && (mode == AaMode.TAA || mode == AaMode.FSR)
        // 后处理着色器按需创建；创建失败时相关模式自动退回「关闭」路径（SSAA 仍保留超采样降采样）。
        val postReady = (mode == AaMode.TAA || mode == AaMode.FSR || mode == AaMode.FXAA ||
            mode == AaMode.SSAA) && ensurePostPrograms()
        val useTaa = postReady && mode == AaMode.TAA && !bypassMotionPost
        val useFsr = postReady && mode == AaMode.FSR && !bypassMotionPost
        val useFxaa = postReady && (mode == AaMode.FXAA || mode == AaMode.SSAA)
        // TAA 靠亚像素抖动换采样密度；其余模式都是纯空间滤波，不需要抖动。
        // 低档裁切期间不抖动：视口缩小本身就不该再叠亚像素偏移。
        val projection = if (useTaa) {
            val (jx, jy) = nextJitter()
            applyJitter(snap.projection, jx, jy)
        } else {
            jitterPhase = 0
            snap.projection
        }
        uploadGlobals(snap, projection, useGlass)
        val unjitteredViewProj = snap.projection * snap.view
        // 深度缓冲由抖动投影渲染：TAA 重建世界坐标必须用抖动后的逆矩阵。
        val jitteredViewProj = projection * snap.view
        val prof = profilingEnabled
        var tp = if (prof) System.nanoTime() else 0L
        if (prof) tp = profileMark(0, tp)

        // 1. 离屏 HDR 场景绘制
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glViewport(0, 0, sceneW, sceneH)
        // 清屏色必须与雾色一致：远处背景架会淡入雾色，若清屏用更暗的 background，
        // 深色主题下架体轮廓会在天空上露出一圈锯齿状黑块（上游 Qt 的黑块同源）。
        // 透明主题的玻璃场景沿用原来的 background 清屏。
        // 透明主题使用专属深海蓝背景 #0E1420（对齐上游 NativeSceneFrame），不再沿用莱茵偏绿底色。
        val clear = if (useGlass) {
            Vec3(GLASS_BG_LINEAR.first, GLASS_BG_LINEAR.second, GLASS_BG_LINEAR.third)
        } else {
            snap.fogColor
        }
        GLES30.glClearColor(clear.x, clear.y, clear.z, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        if (useGlass) {
            // 透明主题：独立的一套模型 / 着色器 / 图集，脊背曲名在 Glass_Spine 分支内直接着色。
            drawGlassScene(glass!!, snap)
        } else {
            GLES30.glUseProgram(surfaceProgram)
            GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
            GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 1, surfaceUbo)

            bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, surfaceAtlasTex)
            bindTexture(GLES30.GL_TEXTURE3, GLES30.GL_TEXTURE_3D, lightAtlasTex)
            bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, whiteTex)
            bindTexture(GLES30.GL_TEXTURE5, GLES30.GL_TEXTURE_2D, placeholderCoverTex)
            bindTexture(GLES30.GL_TEXTURE6, GLES30.GL_TEXTURE_2D, normalAtlasTex)

            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthFunc(GLES30.GL_LEQUAL)
            GLES30.glFrontFace(GLES30.GL_CW)

            // 1a. 地板
            drawFloor(snap)
            if (prof) tp = profileMark(1, tp)

            // 1b. 背景密集 CD 架实例化不透明绘制（Frosted / Ivory / Diffuser）
            drawRackInstances(loaded, snap)
            if (prof) tp = profileMark(2, tp)

            // 1c. 前景焦点列 CD 盒（保留完整细节 + 半透明磨砂玻璃 + 旋转封面圆盘）
            drawHeroActors(loaded, snap)

            // 1c+. 莱茵主题脊背曲名贴纸：画在焦点卡之后并做边缘渐隐 + 多边形偏移防 z-fighting。
            if (spineTitlesEnabledState) drawSpineTitles(snap)
        }
        // 1d. 俯瞰态贴列 3D 歌单文字（Archive_HUD）与 3D 全息索引标尺（Archive_Index）
        snap.overview3d?.let { drawOverview3d(it, useGlass) }
        if (prof) tp = profileMark(3, tp)

        // 2. 后处理与呈现
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        val dockMeta = if (useGlass) glassDockMetaball else null
        val blurReady = useGlass && (glassPanels.isNotEmpty() || dockMeta != null) && ensureBlurProgram()
        val activePanels = if (blurReady) glassPanels.values.take(MAX_GLASS_PANELS) else emptyList()
        val activeDock = if (blurReady) dockMeta else null
        val hasLivePanels = activePanels.isNotEmpty() || activeDock != null
        if (useTaa || useFsr || useFxaa) {
            // 2a. HDR 场景 → 色调映射后的 LDR 中间结果。
            // SSAA 在这一步直接降采样到显示分辨率（场景 FBO 里存的是高分辨率画面）。
            val ldrW = if (mode == AaMode.SSAA) viewWidth else fboWidth
            val ldrH = if (mode == AaMode.SSAA) viewHeight else fboHeight
            ensureColorTarget(ldrTarget, ldrW, ldrH)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ldrTarget.fbo)
            GLES30.glViewport(0, 0, ldrW, ldrH)
            GLES30.glUseProgram(finalProgram)
            GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
            bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, fboColorTex)
            bindTexture(GLES30.GL_TEXTURE7, GLES30.GL_TEXTURE_2D, whiteTex)
            bindTexture(GLES30.GL_TEXTURE8, GLES30.GL_TEXTURE_2D, whiteTex)
            if (finalUseAaLoc >= 0) GLES30.glUniform1f(finalUseAaLoc, 0f)
            if (finalSkipAcrylicLoc >= 0) GLES30.glUniform1f(finalSkipAcrylicLoc, 1f)
            uploadGlassPanels(emptyList(), null)
            setSceneExtent(extentX, extentY)
            drawFullscreenQuad()

            // 2b. AA 解析：TAA（时域累积 + 轻量锐化）/ FSR（FXAA 预滤波 + EASU + RCAS）/
            // FXAA 与 SSAA（同一 pass：SSAA 已降采样到显示分辨率，FXAA 直接按显示分辨率采样）。
            val aaTex = when {
                useTaa -> sharpenTaa(resolveTaa(unjitteredViewProj, jitteredViewProj))
                useFsr -> resolveFsr(resolveFxaa(fxaaTarget, fboWidth, fboHeight, ldrTarget.tex))
                else -> resolveFxaa(fxaaTarget, viewWidth, viewHeight, ldrTarget.tex)
            }
            val glassBlurTex = if (hasLivePanels) renderGlassBlur(aaTex) else whiteTex

            // 2c. 呈现：主色取 AA 结果，底部亚克力过渡仍然采 HDR 场景，并叠加实时液态玻璃面板与融球折射。
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewWidth, viewHeight)
            GLES30.glUseProgram(finalProgram)
            GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
            bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, fboColorTex)
            bindTexture(GLES30.GL_TEXTURE7, GLES30.GL_TEXTURE_2D, aaTex)
            bindTexture(GLES30.GL_TEXTURE8, GLES30.GL_TEXTURE_2D, glassBlurTex)
            if (finalUseAaLoc >= 0) GLES30.glUniform1f(finalUseAaLoc, 1f)
            if (finalSkipAcrylicLoc >= 0) GLES30.glUniform1f(finalSkipAcrylicLoc, 0f)
            uploadGlassPanels(activePanels, activeDock)
            setSceneExtent(extentX, extentY)
            drawFullscreenQuad()
            // 只有 TAA 维护历史：其他模式清掉有效标记，之后切回 TAA 时从当前帧重新积累。
            prevViewProj = if (useTaa) unjitteredViewProj else null
            taaHistoryValid = useTaa
        } else {
            if (hasLivePanels) {
                // 无 AA 路径下若存在实时玻璃面板或融球：先将 HDR 色调映射写入 ldrTarget，再做 4 遍 Kawase 模糊供折射采样。
                ensureColorTarget(ldrTarget, fboWidth, fboHeight)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ldrTarget.fbo)
                GLES30.glViewport(0, 0, fboWidth, fboHeight)
                GLES30.glUseProgram(finalProgram)
                GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
                bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, fboColorTex)
                bindTexture(GLES30.GL_TEXTURE7, GLES30.GL_TEXTURE_2D, whiteTex)
                bindTexture(GLES30.GL_TEXTURE8, GLES30.GL_TEXTURE_2D, whiteTex)
                if (finalUseAaLoc >= 0) GLES30.glUniform1f(finalUseAaLoc, 0f)
                if (finalSkipAcrylicLoc >= 0) GLES30.glUniform1f(finalSkipAcrylicLoc, 1f)
                uploadGlassPanels(emptyList(), null)
                setSceneExtent(extentX, extentY)
                drawFullscreenQuad()

                val glassBlurTex = renderGlassBlur(ldrTarget.tex)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glViewport(0, 0, viewWidth, viewHeight)
                GLES30.glUseProgram(finalProgram)
                GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
                bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, fboColorTex)
                bindTexture(GLES30.GL_TEXTURE7, GLES30.GL_TEXTURE_2D, ldrTarget.tex)
                bindTexture(GLES30.GL_TEXTURE8, GLES30.GL_TEXTURE_2D, glassBlurTex)
                if (finalUseAaLoc >= 0) GLES30.glUniform1f(finalUseAaLoc, 1f)
                if (finalSkipAcrylicLoc >= 0) GLES30.glUniform1f(finalSkipAcrylicLoc, 0f)
                uploadGlassPanels(activePanels, activeDock)
                setSceneExtent(extentX, extentY)
                drawFullscreenQuad()
            } else {
                // 关闭（或后处理着色器创建失败时的降级）：单次全屏 pass 直接合成到屏幕。
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glViewport(0, 0, viewWidth, viewHeight)
                GLES30.glUseProgram(finalProgram)
                GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
                bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, fboColorTex)
                bindTexture(GLES30.GL_TEXTURE7, GLES30.GL_TEXTURE_2D, whiteTex)
                bindTexture(GLES30.GL_TEXTURE8, GLES30.GL_TEXTURE_2D, whiteTex)
                if (finalUseAaLoc >= 0) GLES30.glUniform1f(finalUseAaLoc, 0f)
                if (finalSkipAcrylicLoc >= 0) GLES30.glUniform1f(finalSkipAcrylicLoc, 0f)
                uploadGlassPanels(emptyList(), null)
                setSceneExtent(extentX, extentY)
                drawFullscreenQuad()
            }
            prevViewProj = null
            taaHistoryValid = false
        }
        if (prof) {
            tp = profileMark(4, tp)
            val now2 = System.nanoTime()
            if (profileLastFrameAt != 0L) profileFrameNs += now2 - profileLastFrameAt
            profileLastFrameAt = now2
            profileFrames++
            if (profileFrames >= 30) {
                profileFlush()
                profileLastFrameAt = 0L
            }
        }

        val now = System.nanoTime()
        if (resetFpsWindow) {
            resetFpsWindow = false
            fpsFrames = 0
            fpsTimerNs = now
        }
        fpsFrames++
        renderedFrameCount++
        lastFrameAtNs = now
        if (now - fpsTimerNs >= 500_000_000L) {
            fpsValue = ((fpsFrames * 1_000_000_000.0) / (now - fpsTimerNs)).toInt()
            fpsFrames = 0
            fpsTimerNs = now
        }

        // 场景还在动且未被上层不透明界面覆盖时才继续要下一帧；静止或被覆盖时进入 0 FPS。
        // 首次启动自动画质检测期间强制持续出帧以采样帧率。
        if ((!renderPausedState && controller.needsFrame()) || autoBenchmarkActive) {
            requestRedraw()
        }
    }

    private fun uploadBitmapToGlTexture(existingTex: Int, bmp: Bitmap): Int {
        val texId = if (existingTex != 0) existingTex else IntArray(1).also {
            GLES30.glGenTextures(1, it, 0)
        }[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return texId
    }

    /** 将可见前景卡片按「选中项 → 同栏由近及远 → 邻栏」排序，让纹理上传优先落在视觉焦点。 */
    private fun prioritizeHeroActorsCenterOut(actors: List<CardActorState>): List<CardActorState> {
        if (actors.size <= 1) return actors
        val selected = actors.firstOrNull { it.isSelected }
        val centerRow = selected?.cell?.row ?: 0
        val centerLane = selected?.cell?.lane ?: 0
        return actors.sortedWith(
            compareBy<CardActorState>(
                { if (it.isSelected) 0 else 1 },
                { if (it.cell.lane == centerLane) 0 else 1 },
                { kotlin.math.abs(it.cell.row - centerRow) },
            ),
        )
    }

    private fun uploadPendingCoverIfAny(priorityActors: List<CardActorState>) {
        if (clearCoversRequested) {
            clearCoversRequested = false
            pendingSongCovers.clear()
            pendingCoverBitmap = null
            if (activeCoverTex != 0) {
                GLES30.glDeleteTextures(1, intArrayOf(activeCoverTex), 0)
                activeCoverTex = 0
            }
            if (coverTexBySong.isNotEmpty()) {
                val ids = coverTexBySong.values.toIntArray()
                GLES30.glDeleteTextures(ids.size, ids, 0)
                coverTexBySong.clear()
            }
            uploadedCoverRefs.clear()
            submittedCoverRefs.clear()
            sealColorBySong.clear()
            activeSealColor = null
            activeCoverRef = null
            // 封条曲名纹理的纸底色取自封面平均色：封面清空后旧封条纹理一并失效。
            if (spineTexBySong.isNotEmpty()) {
                val ids = spineTexBySong.values.toIntArray()
                GLES30.glDeleteTextures(ids.size, ids, 0)
                spineTexBySong.clear()
            }
            spineKeyBySong.clear()
        }
        pendingCoverBitmap?.let { bmp ->
            pendingCoverBitmap = null
            if (!bmp.isRecycled) {
                // 同一张位图（宿主封面缓存命中）重复投递时不重传，也不重复采样平均色。
                val isNew = activeCoverTex == 0 || activeCoverRef?.get() !== bmp
                if (isNew) {
                    activeCoverTex = uploadBitmapToGlTexture(activeCoverTex, bmp)
                    activeCoverRef = java.lang.ref.WeakReference(bmp)
                    activeSealColor = averageColor(bmp)
                } else if (activeSealColor == null) {
                    activeSealColor = averageColor(bmp)
                }
            }
        }
        var uploads = 0
        fun uploadOne(coverId: Int, bmp: Bitmap): Boolean {
            if (bmp.isRecycled) return false
            if (coverTexBySong.containsKey(coverId) && uploadedCoverRefs[coverId]?.get() === bmp) return false
            val existing = coverTexBySong[coverId] ?: 0
            coverTexBySong[coverId] = uploadBitmapToGlTexture(existing, bmp)
            uploadedCoverRefs[coverId] = java.lang.ref.WeakReference(bmp)
            sealColorBySong[coverId] = averageColor(bmp)
            return true
        }
        // 第一优先级：当前视野精模 CD 由中心向外上传
        for (actor in priorityActors) {
            if (uploads >= MAX_COVER_UPLOADS_PER_FRAME) break
            if (actor.coverId < 0) continue
            val bmp = pendingSongCovers.remove(actor.coverId) ?: continue
            if (uploadOne(actor.coverId, bmp)) uploads++
        }
        // 第二优先级：剩余预取封面
        if (uploads < MAX_COVER_UPLOADS_PER_FRAME && pendingSongCovers.isNotEmpty()) {
            val iterator = pendingSongCovers.entries.iterator()
            while (uploads < MAX_COVER_UPLOADS_PER_FRAME && iterator.hasNext()) {
                val entry = iterator.next()
                val bmp = pendingSongCovers.remove(entry.key) ?: continue
                if (uploadOne(entry.key, bmp)) uploads++
            }
        }
        if (pendingSongCovers.isNotEmpty()) requestRedraw()
    }

    /**
     * 消费 UI 线程投递的标签请求：修订号没变就跳过，否则重新生成位图并上传纹理。
     * 全部在 GL 线程做，避免 UI 线程被位图生成与纹理上传卡住。
     */
    private fun uploadPendingLabelsIfAny(priorityActors: List<CardActorState>) {
        if (clearLabelsRequested) {
            clearLabelsRequested = false
            pendingLabels.clear()
            if (activeLabelTex != 0) {
                GLES30.glDeleteTextures(1, intArrayOf(activeLabelTex), 0)
                activeLabelTex = 0
            }
            if (labelTexBySong.isNotEmpty()) {
                val ids = labelTexBySong.values.toIntArray()
                GLES30.glDeleteTextures(ids.size, ids, 0)
                labelTexBySong.clear()
            }
            activeLabelContent = null
            labelContentBySong.clear()
            submittedLabelRevisions.clear()
            if (spineTexBySong.isNotEmpty()) {
                val ids = spineTexBySong.values.toIntArray()
                GLES30.glDeleteTextures(ids.size, ids, 0)
                spineTexBySong.clear()
            }
            spineKeyBySong.clear()
        }
        var renders = 0
        fun renderOne(request: LabelRequest): Boolean {
            val content = LabelContent(request.coverId, request.title, request.artist, request.kind, request.id)
            return if (request.coverId == ACTIVE_LABEL_ID) {
                val previous = activeLabelContent
                if (previous != null && previous.revision == content.revision && activeLabelTex != 0) return false
                activeLabelContent = content
                activeLabelTex = renderLabelTexture(activeLabelTex, content)
                true
            } else {
                val previous = labelContentBySong[request.coverId]
                if (previous != null && previous.revision == content.revision && labelTexBySong.containsKey(request.coverId)) {
                    return false
                }
                labelContentBySong[request.coverId] = content
                val existing = labelTexBySong[request.coverId] ?: 0
                labelTexBySong[request.coverId] = renderLabelTexture(existing, content)
                true
            }
        }
        // 最优先处理当前曲目标签
        pendingLabels.remove(ACTIVE_LABEL_ID)?.let { activeReq ->
            if (renderOne(activeReq)) renders++
        }
        // 第一优先级：当前视野精模 CD 由中心向外生成标签
        for (actor in priorityActors) {
            if (renders >= MAX_LABEL_UPLOADS_PER_FRAME) break
            if (actor.coverId < 0) continue
            val req = pendingLabels.remove(actor.coverId) ?: continue
            if (renderOne(req)) renders++
        }
        // 第二优先级：剩余预取标签
        if (renders < MAX_LABEL_UPLOADS_PER_FRAME && pendingLabels.isNotEmpty()) {
            val iterator = pendingLabels.entries.iterator()
            while (renders < MAX_LABEL_UPLOADS_PER_FRAME && iterator.hasNext()) {
                val entry = iterator.next()
                val req = pendingLabels.remove(entry.key) ?: continue
                if (renderOne(req)) renders++
            }
        }
        if (pendingLabels.isNotEmpty()) requestRedraw()
    }

    /**
     * 生成标签位图并上传成纹理（512×220，RGBA，带 mip 链）。
     * 失败时保留原纹理，画面不因此变花。
     */
    private fun renderLabelTexture(existingTex: Int, content: LabelContent): Int {
        return runCatching {
            val bitmap = LabelGlyphs.render(content.title, content.artist, content.kind, content.id)
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                LabelGlyphs.TEXTURE_WIDTH,
                LabelGlyphs.TEXTURE_HEIGHT,
                true,
            )
            if (scaled !== bitmap) bitmap.recycle()
            val texId = if (existingTex != 0) {
                existingTex
            } else {
                IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, scaled, 0)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            scaled.recycle()
            texId
        }.getOrElse { error ->
            Log.w(TAG, "标签纹理生成失败", error)
            existingTex
        }
    }

    /**
     * 标签纹理的绑定规则（对应 Qt 的 prepare）：
     * 自己的标签优先；选中卡片可以回落到「当前曲目」的标签；
     * 其他卡片绝不借用别人的标签——没有就整块不画。
     */
    private fun labelTextureFor(actor: CardActorState): Int {
        if (actor.coverId >= 0) {
            val own = labelTexBySong[actor.coverId] ?: 0
            if (own != 0) return own
        }
        if (actor.isSelected) return activeLabelTex
        return 0
    }

    /**
     * GL 上下文重建后纹理句柄全部失效：清掉句柄，
     * 按已经登记过的内容重新入队，让标签在新的上下文里重画一遍。
     */
    private fun resetLabelTexturesForNewContext() {
        activeLabelTex = 0
        labelTexBySong.clear()
        // 保留上下文建好前刚入队的新标签请求，避免冷启动初期的 setActiveLabel / setLabelForId 被清空丢失。
        val earlyRequests = HashMap(pendingLabels)
        pendingLabels.clear()
        submittedLabelRevisions.clear()
        // 旧 GL 上下文里的封条曲名纹理句柄与缓存全部作废，由后续标签/封面请求重新生成。
        spineTexBySong.clear()
        spineKeyBySong.clear()
        labelContentBySong.values.forEach { content ->
            pendingLabels[content.coverId] =
                LabelRequest(content.coverId, content.title, content.artist, content.kind, content.id)
        }
        activeLabelContent?.let { content ->
            pendingLabels[ACTIVE_LABEL_ID] =
                LabelRequest(ACTIVE_LABEL_ID, content.title, content.artist, content.kind, content.id)
        }
        earlyRequests.forEach { (id, req) -> pendingLabels[id] = req }
    }

    private fun ensureOverview3dResources(): Boolean {
        if (overviewHudProgram == 0 || overviewIndexProgram == 0) return false
        if (overviewQuadVao == 0) {
            val l = -0.5f
            val r = 0.5f
            val verts = floatArrayOf(
                l, l, 0f, 0f, 0f, 1f, 0f, 0f,
                r, l, 0f, 0f, 0f, 1f, 1f, 0f,
                r, r, 0f, 0f, 0f, 1f, 1f, 1f,
                l, l, 0f, 0f, 0f, 1f, 0f, 0f,
                r, r, 0f, 0f, 0f, 1f, 1f, 1f,
                l, r, 0f, 0f, 0f, 1f, 0f, 1f,
            )
            val vaos = IntArray(1)
            val vbos = IntArray(2)
            GLES30.glGenVertexArrays(1, vaos, 0)
            GLES30.glGenBuffers(2, vbos, 0)
            overviewQuadVao = vaos[0]
            overviewQuadVbo = vbos[0]
            overviewInstanceVbo = vbos[1]

            GLES30.glBindVertexArray(overviewQuadVao)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overviewQuadVbo)
            val vBuf = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            vBuf.put(verts).position(0)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, VERTEX_STRIDE_BYTES, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, VERTEX_STRIDE_BYTES, 12)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, VERTEX_STRIDE_BYTES, 24)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overviewInstanceVbo)
            for (c in 0 until 4) {
                val loc = 3 + c
                GLES30.glEnableVertexAttribArray(loc)
                GLES30.glVertexAttribPointer(loc, 4, GLES30.GL_FLOAT, false, INSTANCE_STRIDE_BYTES, c * 16)
                GLES30.glVertexAttribDivisor(loc, 1)
            }
            GLES30.glEnableVertexAttribArray(7)
            GLES30.glVertexAttribPointer(7, 4, GLES30.GL_FLOAT, false, INSTANCE_STRIDE_BYTES, 64)
            GLES30.glVertexAttribDivisor(7, 1)
            GLES30.glBindVertexArray(0)
        }
        if (overviewDigitAtlasTex == 0) {
            val bmp = Overview3dGlyphs.rasterizeDigits()
            overviewDigitAtlasTex = uploadBitmapToGlTexture(0, bmp)
            bmp.recycle()
        }
        if (overviewHudAtlasTex == 0) {
            val tex = IntArray(1)
            GLES30.glGenTextures(1, tex, 0)
            overviewHudAtlasTex = tex[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, overviewHudAtlasTex)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            val fullW = Overview3dGlyphs.TILE_WIDTH
            val fullH = Overview3dGlyphs.TILE_HEIGHT * Overview3dGlyphs.TILE_COUNT
            for (mip in 0..Overview3dGlyphs.MAX_MIP_LEVEL) {
                val mw = max(1, fullW shr mip)
                val mh = max(1, fullH shr mip)
                GLES30.glTexImage2D(
                    GLES30.GL_TEXTURE_2D,
                    mip,
                    GLES30.GL_R8,
                    mw,
                    mh,
                    0,
                    GLES30.GL_RED,
                    GLES30.GL_UNSIGNED_BYTE,
                    null,
                )
            }
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_BASE_LEVEL, 0)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAX_LEVEL, Overview3dGlyphs.MAX_MIP_LEVEL)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        }
        return overviewQuadVao != 0 && overviewHudAtlasTex != 0 && overviewDigitAtlasTex != 0
    }

    private fun assignOverviewHudSlots(labels: List<OverviewHudLabelItem>): IntArray {
        overviewTileGen++
        val keys = Array(labels.size) { i ->
            val l = labels[i]
            Overview3dGlyphs.LabelKey(l.title, l.trackCount, l.number, l.isAlbum)
        }
        // 保护本帧可见的图块，避免被新标签淘汰。
        for (slot in overviewTiles) {
            val existing = slot.key ?: continue
            if (keys.any { it == existing }) slot.lastUsed = overviewTileGen
        }
        val slots = IntArray(labels.size) { -1 }
        var uploaded = false
        for (i in labels.indices) {
            val key = keys[i]
            val cached = overviewTiles.indexOfFirst { it.key == key }
            if (cached >= 0) {
                overviewTiles[cached].lastUsed = overviewTileGen
                slots[i] = cached
                continue
            }
            var victim = 0
            for (s in 1 until overviewTiles.size) {
                if (overviewTiles[s].lastUsed < overviewTiles[victim].lastUsed) victim = s
            }
            if (overviewTiles[victim].lastUsed == overviewTileGen) continue
            overviewTiles[victim].key = key
            overviewTiles[victim].lastUsed = overviewTileGen
            slots[i] = victim

            val mips = Overview3dGlyphs.rasterizeLabelMips(key)
            if (!uploaded) {
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, overviewHudAtlasTex)
                GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
                uploaded = true
            }
            for (mip in 0..Overview3dGlyphs.MAX_MIP_LEVEL) {
                val data = mips.levels[mip]
                val mw = max(1, Overview3dGlyphs.TILE_WIDTH shr mip)
                val mh = max(1, Overview3dGlyphs.TILE_HEIGHT shr mip)
                overviewTileUploadBuf.clear()
                overviewTileUploadBuf.put(data, 0, data.size)
                overviewTileUploadBuf.flip()
                GLES30.glTexSubImage2D(
                    GLES30.GL_TEXTURE_2D,
                    mip,
                    0,
                    victim * mh,
                    mw,
                    mh,
                    GLES30.GL_RED,
                    GLES30.GL_UNSIGNED_BYTE,
                    overviewTileUploadBuf,
                )
            }
        }
        if (uploaded) {
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        }
        return slots
    }

    private fun uploadOverviewInstances(count: Int, fill: (FloatBuffer) -> Unit) {
        val required = count * FLOATS_PER_INSTANCE
        if (overviewInstanceBuf.capacity() < required) {
            overviewInstanceBuf =
                ByteBuffer.allocateDirect(max(required, count * 2) * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
        }
        overviewInstanceBuf.clear()
        fill(overviewInstanceBuf)
        overviewInstanceBuf.flip()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overviewInstanceVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            required * 4,
            overviewInstanceBuf,
            GLES30.GL_DYNAMIC_DRAW,
        )
    }

    private fun drawOverview3d(data: Overview3dData, useGlass: Boolean) {
        if (data.opacity <= 0.002f) return
        if (!ensureOverview3dResources()) return

        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
        val glassFlag = if (useGlass) 1f else 0f

        // 1. 全息索引标尺（order = 99）：轨道线 -> 随排滑动编号 -> 中心固定定位准星
        if (data.indexItems.isNotEmpty()) {
            uploadOverviewInstances(data.indexItems.size) { buf ->
                for (item in data.indexItems) {
                    buf.put(item.model.m, 0, 16)
                    buf.put(item.code)
                    buf.put(item.fade)
                    buf.put(item.selection)
                    buf.put(0f)
                }
            }
            GLES30.glUseProgram(overviewIndexProgram)
            if (overviewIndexOpacityLoc >= 0) GLES30.glUniform1f(overviewIndexOpacityLoc, data.opacity)
            if (overviewIndexGlassLoc >= 0) GLES30.glUniform1f(overviewIndexGlassLoc, glassFlag)
            bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, overviewDigitAtlasTex)
            GLES30.glBindVertexArray(overviewQuadVao)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, 6, data.indexItems.size)
        }

        // 2. 贴合各列 CD 顶面的 3D 歌单文字（order = 100）
        if (data.labels.isNotEmpty()) {
            val slots = assignOverviewHudSlots(data.labels)
            uploadOverviewInstances(data.labels.size) { buf ->
                for (i in data.labels.indices) {
                    val label = data.labels[i]
                    val slot = slots[i]
                    val stateA = if (slot < 0) -1f else slot.toFloat() + (if (label.selected) 8f else 0f)
                    buf.put(label.model.m, 0, 16)
                    buf.put(stateA)
                    buf.put(label.fade)
                    buf.put(0f)
                    buf.put(0f)
                }
            }
            GLES30.glUseProgram(overviewHudProgram)
            if (overviewHudOpacityLoc >= 0) GLES30.glUniform1f(overviewHudOpacityLoc, data.opacity)
            if (overviewHudGlassLoc >= 0) GLES30.glUniform1f(overviewHudGlassLoc, glassFlag)
            bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, overviewHudAtlasTex)
            GLES30.glBindVertexArray(overviewQuadVao)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, 6, data.labels.size)
        }

        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(true)
    }

    private fun drawFloor(snap: SceneFrameSnapshot) {
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        uploadSingleInstance(snap.floorModel, 0f, 0f, snap.theme, 0f)
        uploadSurface(
            r = snap.floorColor.x,
            g = snap.floorColor.y,
            b = snap.floorColor.z,
            a = 1f,
            roughness = 0.95f,
            type = 0f,
            floorFlag = 1f,
            darkR = snap.floorColor.x,
            darkG = snap.floorColor.y,
            darkB = snap.floorColor.z,
        )
        GLES30.glBindVertexArray(floorVao)
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, 6, 1)
    }

    /**
     * 把背景架实例按「到相机由近到远」排序后写进实例缓冲并上传，返回实例数。
     * 莱茵主题与透明主题共用这一份排序结果。
     */
    private fun packSealRgb(rgb: FloatArray): Int {
        val r = (rgb.getOrElse(0) { defaultSealColor[0] }.coerceIn(0f, 1f) * 31f).toInt()
        val g = (rgb.getOrElse(1) { defaultSealColor[1] }.coerceIn(0f, 1f) * 63f).toInt()
        val b = (rgb.getOrElse(2) { defaultSealColor[2] }.coerceIn(0f, 1f) * 31f).toInt()
        return (r shl 11) or (g shl 5) or b
    }

    /**
     * 上传背景架实例。[modeOverride] 非空时把实例 mode 通道整批改写——透明主题的封条
     * 需要上游那套「mode 传递封条明灭」的取值；[glassActive] 为真时写入打包封条色与盒顶高度，
     * 供玻璃着色器计算邻盒遮挡与封条漫射补光。
     */
    private fun uploadRackInstances(
        snap: SceneFrameSnapshot,
        modeOverride: Float? = null,
        glassActive: Boolean = false,
    ): Int {
        val count = snap.rackInstances.instanceCount
        if (count <= 0) return 0

        val requiredFloats = count * FLOATS_PER_INSTANCE
        if (rackInstanceBuffer.capacity() < requiredFloats) {
            rackInstanceBuffer =
                ByteBuffer.allocateDirect(max(requiredFloats, count * 2) * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
        }
        rackInstanceBuffer.clear()
        val packedSeal = if (glassActive) packSealRgb(defaultSealColor).toFloat() else 0f
        // 按到相机的距离从近到远提交实例：片元着色器很贵（3D 光场 + 法线图集），
        // 不排序时远处的卡片先画、近处的再把它整片盖掉，等于白算一遍。
        // 排序后靠深度测试的 early-z 直接丢弃被遮挡的片元。
        // 距离平方非负，直接用 float 位模式当高位键、实例序号当低位键，排序无需装箱。
        val matrices = snap.rackInstances.matrices
        val states = snap.rackInstances.states
        fun writeState(i: Int) {
            if (glassActive) {
                rackInstanceBuffer.put(packedSeal)
                rackInstanceBuffer.put(matrices[i * 16 + 13] + 3.69f * matrices[i * 16 + 5])
                rackInstanceBuffer.put(states[i * 4 + 2])
                rackInstanceBuffer.put(modeOverride ?: states[i * 4 + 3])
            } else if (modeOverride == null) {
                rackInstanceBuffer.put(states, i * 4, 4)
            } else {
                rackInstanceBuffer.put(states, i * 4, 3)
                rackInstanceBuffer.put(modeOverride)
            }
        }
        if (count > 1) {
            if (rackSortKeys.size < count) rackSortKeys = LongArray(max(count, rackSortKeys.size * 2))
            for (i in 0 until count) {
                val dx = matrices[i * 16 + 12] - snap.eye.x
                val dy = matrices[i * 16 + 13] - snap.eye.y
                val dz = matrices[i * 16 + 14] - snap.eye.z
                val distance = dx * dx + dy * dy + dz * dz
                rackSortKeys[i] = (java.lang.Float.floatToRawIntBits(distance).toLong() shl 32) or i.toLong()
            }
            java.util.Arrays.sort(rackSortKeys, 0, count)
            for (k in 0 until count) {
                val i = (rackSortKeys[k] and 0xFFFFFFFFL).toInt()
                rackInstanceBuffer.put(matrices, i * 16, 16)
                writeState(i)
            }
        } else {
            for (i in 0 until count) {
                rackInstanceBuffer.put(matrices, i * 16, 16)
                writeState(i)
            }
        }
        rackInstanceBuffer.flip()

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cassetteInstanceVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            requiredFloats * 4,
            rackInstanceBuffer,
            GLES30.GL_DYNAMIC_DRAW,
        )
        return count
    }

    private fun drawRackInstances(loaded: BakedAssets, snap: SceneFrameSnapshot) {
        val count = uploadRackInstances(snap)
        if (count <= 0) return

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        bindCassetteVaoWithInstance(cassetteInstanceVbo)

        if (rackProgram != 0) {
            // 精简变体只读 GlobalBlock 与三张烘焙图集：不需要逐部件上传材质，
            // 稳态下也没有 discard，前后排序的 early-z 可以完整生效。
            GLES30.glUseProgram(rackProgram)
            for (part in loaded.parts) {
                if (part.name !in RACK_SHELL_PARTS) continue
                GLES30.glDrawElementsInstanced(
                    GLES30.GL_TRIANGLES,
                    part.count,
                    GLES30.GL_UNSIGNED_INT,
                    part.start * 4,
                    count,
                )
            }
            // 地板与焦点列仍然用完整表面着色器。
            GLES30.glUseProgram(surfaceProgram)
            return
        }

        for (part in loaded.parts) {
            val type = when (part.name) {
                "Frosted_Polymer" -> 3f
                "Ivory_Edges" -> 4f
                "Optical_Diffuser" -> 5f
                else -> continue
            }
            val (cr, cg, cb) = when (part.name) {
                "Frosted_Polymer" -> lowFrostedColor
                "Ivory_Edges" -> lowIvoryColor
                else -> lowDiffuserColor
            }
            val dark = darkColors[part.name] ?: fallbackDarkColor
            uploadSurface(
                r = cr,
                g = cg,
                b = cb,
                a = 1f,
                roughness = if (part.name == "Frosted_Polymer") 0.28f else if (part.name == "Ivory_Edges") 0.38f else 0.70f,
                metalness = 0f,
                clearcoat = if (part.name == "Frosted_Polymer") 0.3f else 0f,
                clearcoatRoughness = if (part.name == "Frosted_Polymer") 0.25f else 0f,
                type = type,
                instancedFlag = 1f,
                darkR = dark.first,
                darkG = dark.second,
                darkB = dark.third,
            )
            GLES30.glDrawElementsInstanced(
                GLES30.GL_TRIANGLES,
                part.count,
                GLES30.GL_UNSIGNED_INT,
                part.start * 4,
                count,
            )
        }
    }

    private fun drawHeroActors(loaded: BakedAssets, snap: SceneFrameSnapshot) {
        if (snap.heroActors.isEmpty()) return

        // 1) 不透明内部部件（外壳背板、螺钉刻纹、CD 封面与银盘）
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)

        for (actor in snap.heroActors) {
            val focusedMode = if (actor.isSelected) detailFocus(snap.detail) else 0f
            uploadSingleInstance(actor.model, actor.quality, actor.clarity, actor.theme, focusedMode)
            val heroFlag = if (actor.isSelected) 1f else 0f

            // Opaque cassette parts
            bindCassetteVaoWithInstance(heroSingleInstanceVbo)
            for (part in loaded.parts) {
                if (part.name == "Frosted_Polymer" || part.name.startsWith("Optical_Film")) continue
                setCullForDoubleSided(true) // 焦点 & 邻壳保留双面内壁细节
                val (cr, cg, cb) = when (part.name) {
                    "Ivory_Edges" -> highIvoryColor
                    "Optical_Diffuser" -> highDiffuserColor
                    "Titanium_Fasteners" -> Triple(0.065f, 0.075f, 0.08f)
                    else -> Triple(part.colorR, part.colorG, part.colorB)
                }
                val type = when (part.name) {
                    "Ivory_Edges" -> 4f
                    "Optical_Diffuser" -> 5f
                    else -> 2f
                }
                val dark = darkColors[part.name] ?: fallbackDarkColor
                uploadSurface(
                    r = cr,
                    g = cg,
                    b = cb,
                    a = 1f,
                    roughness = if (part.name == "Ivory_Edges") 0.31f else if (part.name == "Optical_Diffuser") 0.7f else part.roughness,
                    metalness = part.metalness,
                    indexInlay = if (part.name == "Index_Inlay") 1f else 0f,
                    type = type,
                    side = 2f,
                    darkR = dark.first,
                    darkG = dark.second,
                    darkB = dark.third,
                    heroFlag = heroFlag,
                )
                GLES30.glDrawElementsInstanced(
                    GLES30.GL_TRIANGLES,
                    part.count,
                    GLES30.GL_UNSIGNED_INT,
                    part.start * 4,
                    1,
                )
            }

            // Disc print & silver body
            val coverTexToUse = coverTextureFor(actor)
            bindTexture(GLES30.GL_TEXTURE5, GLES30.GL_TEXTURE_2D, coverTexToUse)
            setCullForDoubleSided(true)

            uploadSurface(
                r = 1f, g = 1f, b = 1f, a = 1f,
                roughness = 0.36f, metalness = 0f,
                clearcoat = 0.12f, clearcoatRoughness = 0.25f,
                cosDisc = cos(actor.discAngle), sinDisc = sin(actor.discAngle),
                type = 6f, side = 2f, heroFlag = heroFlag,
            )
            GLES30.glBindVertexArray(discPrintVao)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, discPrintCount, 1)

            uploadSurface(
                r = 0.68f, g = 0.72f, b = 0.74f, a = 1f,
                roughness = 0.22f, metalness = 0.82f,
                clearcoat = 0.12f, clearcoatRoughness = 0.25f,
                type = 8f, side = 2f, heroFlag = heroFlag,
            )
            GLES30.glBindVertexArray(discBodyVao)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, discBodyCount, 1)
        }

        // 2) 半透明部件（轴心透明环、光学薄膜、Frosted_Polymer 玻璃前盖）
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(
            GLES30.GL_SRC_ALPHA,
            GLES30.GL_ONE_MINUS_SRC_ALPHA,
            GLES30.GL_ONE,
            GLES30.GL_ONE_MINUS_SRC_ALPHA,
        )
        setCullForDoubleSided(true)

        for (actor in snap.heroActors) {
            val focusedMode = if (actor.isSelected) detailFocus(snap.detail) else 0f
            uploadSingleInstance(actor.model, actor.quality, actor.clarity, actor.theme, focusedMode)
            val heroFlag = if (actor.isSelected) 1f else 0f

            // Hub
            uploadSurface(
                r = 0.96f, g = 0.97f, b = 0.96f, a = 1f,
                roughness = 0.13f, metalness = 0f, transmission = 0.65f, thickness = 0.02f,
                clearcoat = 0.12f, clearcoatRoughness = 0.25f,
                type = 8f, side = 2f, heroFlag = heroFlag,
            )
            GLES30.glBindVertexArray(discHubVao)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, discHubCount, 1)

            // Optical_Film & Frosted_Polymer
            bindCassetteVaoWithInstance(heroSingleInstanceVbo)
            val frostedAlpha = 0.62f + (0.20f - 0.62f) * snap.detail
            for (part in loaded.parts) {
                if (part.name != "Frosted_Polymer" && !part.name.startsWith("Optical_Film")) continue
                val dark = darkColors[part.name] ?: fallbackDarkColor
                val isFilm = part.name.startsWith("Optical_Film")
                uploadSurface(
                    r = if (isFilm) part.colorR else highFrostedColor.first,
                    g = if (isFilm) part.colorG else highFrostedColor.second,
                    b = if (isFilm) part.colorB else highFrostedColor.third,
                    a = if (isFilm) 0.35f else frostedAlpha,
                    roughness = if (isFilm) part.roughness else 0.21f,
                    metalness = part.metalness,
                    type = 3f,
                    side = 2f,
                    darkR = dark.first,
                    darkG = dark.second,
                    darkB = dark.third,
                    heroFlag = heroFlag,
                )
                GLES30.glDrawElementsInstanced(
                    GLES30.GL_TRIANGLES,
                    part.count,
                    GLES30.GL_UNSIGNED_INT,
                    part.start * 4,
                    1,
                )
            }

            // 曲目标签（贴纸）：盒子正面左上角那块 0.8 × 0.22 的纸面。
            // 放在光学薄膜 / 磨砂前盖之后画，和 Qt 里 label 的绘制顺序一致。
            // 没有标签纹理的卡片整块跳过：暗色主题下白色占位会被反相成一块空白深色板。
            val labelTex = labelTextureFor(actor)
            if (labelTex != 0) {
                bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, labelTex)
                uploadSurface(
                    r = 1f, g = 1f, b = 1f, a = 1f,
                    roughness = 1f, metalness = 0f,
                    type = 1f, side = 2f, heroFlag = heroFlag,
                )
                GLES30.glBindVertexArray(labelPlaneVao)
                GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, labelPlaneCount, 1)
                // 纹理单元 4 还原成白占位，别让后面的部件误采到标签纹理。
                bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, whiteTex)
            }
        }
        GLES30.glDepthMask(true)
    }

    // ------------------------------------------------------------------
    // 透明（玻璃）主题
    // ------------------------------------------------------------------

    /** 封条底色：封面 8×8 网格的平均色（sRGB 0..1）。 */
    private fun averageColor(bitmap: Bitmap): FloatArray {
        val steps = 8
        var r = 0f
        var g = 0f
        var b = 0f
        var count = 0
        for (iy in 0 until steps) {
            val y = (((iy + 0.5f) / steps) * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
            for (ix in 0 until steps) {
                val x = (((ix + 0.5f) / steps) * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                val px = bitmap.getPixel(x, y)
                r += Color.red(px)
                g += Color.green(px)
                b += Color.blue(px)
                count++
            }
        }
        if (count == 0) return defaultSealColor
        return floatArrayOf(r / count / 255f, g / count / 255f, b / count / 255f)
    }

    /** 该卡片的封条底色：自己的封面优先，选中卡片回落到「当前曲目」。 */
    private fun sealColorFor(actor: CardActorState): FloatArray {
        if (actor.coverId >= 0) sealColorBySong[actor.coverId]?.let { return it }
        if (actor.isSelected) activeSealColor?.let { return it }
        return defaultSealColor
    }

    /** 该卡片可用的封面纹理：自己的封面优先，选中卡片回落到当前播放曲目封面。 */
    private fun coverTextureFor(actor: CardActorState): Int {
        val cachedSongTex = if (actor.coverId >= 0) coverTexBySong[actor.coverId] ?: 0 else 0
        return when {
            cachedSongTex != 0 -> cachedSongTex
            actor.isSelected && activeCoverTex != 0 -> activeCoverTex
            else -> placeholderCoverTex
        }
    }

    /** 详情进度（0..1）对应的选中卡片聚焦系数（资料库外壳 → 详情透明玻璃的连续过渡权重）。 */
    private fun detailFocus(detail: Float): Float {
        val c = ((detail - 0.25f) / 0.55f).coerceIn(0f, 1f)
        return c * c * c * (10f + c * (-15f + 6f * c))
    }

    /** 详情进度（0..1）对应的透明主题盘面封面淡入系数（与聚焦系数同一曲线）。 */
    private fun detailCoverFade(detail: Float): Float = detailFocus(detail)

    /**
     * 为当前视野前景卡片按需生成封条曲名纹理（每帧最多 2 张，避免切栏时卡顿）。
     * 标题来自已登记的曲目标签内容，纸底色取封面平均色（与封条底色保持一致）。
     */
    private fun ensureSpineTextures(
        snap: SceneFrameSnapshot,
        priorityActors: List<CardActorState>,
        useGlass: Boolean,
    ) {
        val isDark = snap.theme >= 0.5f
        var generated = 0
        var pending = false
        for (actor in priorityActors) {
            if (actor.coverId < 0) continue
            val title = labelContentBySong[actor.coverId]?.title
                ?: (if (actor.isSelected) activeLabelContent?.title else null)
                ?: continue
            val paper = sealColorFor(actor)
            val key = "$title|$useGlass|$isDark|${(paper[0] * 255f).toInt()}|${(paper[1] * 255f).toInt()}|${(paper[2] * 255f).toInt()}"
            val existing = spineTexBySong[actor.coverId]
            if (existing != null && spineKeyBySong[actor.coverId] == key) continue
            if (generated >= MAX_SPINE_UPLOADS_PER_FRAME) {
                pending = true
                continue
            }
            val tex = renderSpineTexture(existing ?: 0, title, paper, useGlass, isDark)
            if (tex != 0) {
                spineTexBySong[actor.coverId] = tex
                spineKeyBySong[actor.coverId] = key
                generated++
            }
        }
        if (generated > 0 || pending) requestRedraw()
    }

    private fun renderSpineTexture(existingTex: Int, title: String, paper: FloatArray, isGlass: Boolean, isDark: Boolean): Int {
        return runCatching {
            val bitmap = LabelGlyphs.renderSpine(title, paper, isGlass = isGlass, isDark = isDark)
            val texId = uploadBitmapToGlTexture(existingTex, bitmap)
            bitmap.recycle()
            texId
        }.getOrElse { error ->
            Log.w(TAG, "封条曲名纹理生成失败", error)
            existingTex
        }
    }

    /** 在莱茵主题前景盒体之上绘制柔和边缘混合的 CD 盒侧面曲名覆盖层。 */
    private fun drawSpineTitles(snap: SceneFrameSnapshot) {
        if (spineProgram == 0 || spineVertCount <= 0) return
        var began = false
        for (actor in snap.heroActors) {
            if (actor.coverId < 0) continue
            val tex = spineTexBySong[actor.coverId] ?: continue
            if (!began) {
                GLES30.glUseProgram(spineProgram)
                GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
                GLES30.glEnable(GLES30.GL_DEPTH_TEST)
                GLES30.glDepthFunc(GLES30.GL_LEQUAL)
                GLES30.glDepthMask(false)
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
                GLES30.glPolygonOffset(-1f, -1f)
                GLES30.glDisable(GLES30.GL_CULL_FACE)
                GLES30.glBindVertexArray(spineVao)
                began = true
            }
            uploadSingleInstance(actor.model, 0f, 0f, actor.theme, 0f)
            bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, tex)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, spineVertCount, 1)
        }
        if (began) {
            GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glDepthMask(true)
        }
    }

    private fun createGlassResources(glass: GlassAssets) {
        val ids = IntArray(3)
        GLES30.glGenVertexArrays(1, ids, 0)
        glassVao = ids[0]
        GLES30.glGenBuffers(2, ids, 1)
        glassVbo = ids[1]
        glassEbo = ids[2]
        GLES30.glBindVertexArray(glassVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, glassVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, glass.vertices.remaining(), glass.vertices, GLES30.GL_STATIC_DRAW)
        setupVertexAttribs()
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, glassEbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, glass.indices.remaining(), glass.indices, GLES30.GL_STATIC_DRAW)
        GLES30.glBindVertexArray(0)

        val atlas = BitmapFactory.decodeByteArray(glass.atlasPng, 0, glass.atlasPng.size)
            ?: throw IllegalStateException("glass-surface.png 解码失败")
        // GLUtils.texImage2D 不翻转：位图顶行落在 v = 0，与玻璃着色器的图集布局一致。
        glassAtlasTex = uploadBitmapToGlTexture(0, atlas)
        atlas.recycle()
    }

    /**
     * 透明主题的材质块。玻璃材质（type 15）按上游约定复用空闲参数：
     * physical.x 存盘面外半径平方，attenuation 存盘面圆心 xy 与后 / 前 z，optics.w 存封面权重；
     * emission.y 存 CD 盒外盖的不透明度系数（1 = 默认观感）。
     */
    private fun uploadGlassSurface(
        part: PartMeta,
        type: Float,
        coverWeight: Float = 0f,
        discPlane: FloatArray? = null,
        discRadiusSquared: Float = 0f,
        cosDisc: Float = 1f,
        sinDisc: Float = 0f,
        instanced: Float = 0f,
        heroFlag: Float = 0f,
        sealColor: FloatArray? = null,
        boxOpacity: Float = 1f,
        useSpineTex: Float = 0f,
    ) {
        surfaceFloats[0] = sealColor?.get(0) ?: part.colorR
        surfaceFloats[1] = sealColor?.get(1) ?: part.colorG
        surfaceFloats[2] = sealColor?.get(2) ?: part.colorB
        surfaceFloats[3] = part.alpha
        surfaceFloats[4] = if (type == 15f) discRadiusSquared else part.roughness
        surfaceFloats[5] = part.metalness
        surfaceFloats[6] = part.transmission
        surfaceFloats[7] = part.thickness
        surfaceFloats[8] = part.ior
        surfaceFloats[9] = 2f
        surfaceFloats[10] = 0f
        surfaceFloats[11] = coverWeight
        if (discPlane != null) {
            surfaceFloats[12] = discPlane[0]
            surfaceFloats[13] = discPlane[1]
            surfaceFloats[14] = discPlane[2]
            surfaceFloats[15] = discPlane[3]
        } else {
            surfaceFloats[12] = 1f
            surfaceFloats[13] = 1f
            surfaceFloats[14] = 1f
            surfaceFloats[15] = 0f
        }
        surfaceFloats[16] = 0f
        surfaceFloats[17] = 0f
        surfaceFloats[18] = cosDisc
        surfaceFloats[19] = sinDisc
        surfaceFloats[20] = type
        surfaceFloats[21] = useSpineTex
        surfaceFloats[22] = 0f
        surfaceFloats[23] = 0f
        surfaceFloats[24] = part.colorR
        surfaceFloats[25] = part.colorG
        surfaceFloats[26] = part.colorB
        surfaceFloats[27] = instanced
        surfaceFloats[28] = heroFlag
        surfaceFloats[29] = boxOpacity
        surfaceFloats[30] = 0f
        surfaceFloats[31] = 0f

        surfaceBuffer.clear()
        surfaceBuffer.put(surfaceFloats)
        surfaceBuffer.flip()
        GLES30.glBindBuffer(GLES30.GL_UNIFORM_BUFFER, surfaceUbo)
        GLES30.glBufferSubData(GLES30.GL_UNIFORM_BUFFER, 0, 32 * 4, surfaceBuffer)
    }

    private fun drawGlassPart(part: PartMeta, instances: Int) {
        GLES30.glDrawElementsInstanced(
            GLES30.GL_TRIANGLES,
            part.count,
            GLES30.GL_UNSIGNED_INT,
            part.start * 4,
            instances,
        )
    }

    /**
     * 透明主题的整段场景绘制：地板 → 背景架不透明部件 → 焦点列不透明部件 → 玻璃外盖。
     * 封条只画底色与底端刻度标，不画曲名；盘片同样只画封条底色，不画封面。
     */
    private fun drawGlassScene(glass: GlassAssets, snap: SceneFrameSnapshot) {
        GLES30.glUseProgram(glassProgram)
        GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
        GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 1, surfaceUbo)
        bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, glassAtlasTex)
        bindTexture(GLES30.GL_TEXTURE5, GLES30.GL_TEXTURE_2D, placeholderCoverTex)

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glFrontFace(GLES30.GL_CW)

        // 1a. 地板：玻璃着色器里 flags.x < 13 的分支。
        drawFloor(snap)

        // 上游把封条的明灭放在实例 mode 通道：详情页恒为 1，资料库取主题混合值（透明主题固定暗色，≈1）。
        // 只有封条（flags.x == 10）读 mode，盘片 / 外盖都不读，所以整批实例共用这一个值即可。
        val spineMode = if (snap.detail > 0.25f) 1f else snap.theme.coerceIn(0f, 1f)
        val rackCount = uploadRackInstances(snap, spineMode, glassActive = true)

        // 1b. 背景架不透明部件：低多边形盘片 + 封条。
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        if (rackCount > 0) {
            bindGlassVaoWithInstance(cassetteInstanceVbo)
            for (part in glass.parts) {
                when (part.name) {
                    "Glass_Rack" -> {
                        uploadGlassSurface(part, type = 13f, instanced = 1f)
                        drawGlassPart(part, rackCount)
                    }
                    "Glass_Spine" -> {
                        // 封条是开放薄片：关掉背面剔除，正反两面都要看得见。
                        GLES30.glDisable(GLES30.GL_CULL_FACE)
                        uploadGlassSurface(part, type = 10f, instanced = 1f, sealColor = defaultSealColor)
                        drawGlassPart(part, rackCount)
                        GLES30.glEnable(GLES30.GL_CULL_FACE)
                    }
                }
            }
        }

        fun heroCoverFade(actor: CardActorState): Float {
            val hasOwnCover = (actor.coverId >= 0 && coverTexBySong.containsKey(actor.coverId)) ||
                (actor.isSelected && activeCoverTex != 0)
            if (!hasOwnCover) return 0f
            return if (actor.isSelected) {
                max(actor.quality, detailCoverFade(snap.detail)).coerceIn(0f, 1f)
            } else {
                (actor.quality * 0.85f).coerceIn(0f, 1f)
            }
        }

        // 1c. 焦点列不透明部件：银盘/封面印花（14/16）、轴心、螺钉、封条（可选混合竖排曲名纹理）。
        for (actor in snap.heroActors) {
            uploadSingleInstance(actor.model, actor.quality, actor.clarity, actor.theme, spineMode)
            val heroFlag = if (actor.isSelected) 1f else 0f
            val coverFade = heroCoverFade(actor)
            val discType = if (coverFade > 0.001f) 16f else 14f
            bindGlassVaoWithInstance(heroSingleInstanceVbo)
            for (part in glass.parts) {
                when (part.name) {
                    "Glass_Disc" -> {
                        if (coverFade > 0.001f) {
                            bindTexture(GLES30.GL_TEXTURE5, GLES30.GL_TEXTURE_2D, coverTextureFor(actor))
                        } else {
                            bindTexture(GLES30.GL_TEXTURE5, GLES30.GL_TEXTURE_2D, placeholderCoverTex)
                        }
                        uploadGlassSurface(
                            part,
                            type = discType,
                            coverWeight = coverFade,
                            sealColor = sealColorFor(actor),
                            cosDisc = cos(actor.discAngle),
                            sinDisc = sin(actor.discAngle),
                            heroFlag = heroFlag,
                        )
                        drawGlassPart(part, 1)
                    }
                    "Glass_Hub", "Glass_Fasteners" -> {
                        uploadGlassSurface(part, type = 13f, heroFlag = heroFlag)
                        drawGlassPart(part, 1)
                    }
                    "Glass_Spine" -> {
                        val spineTex = if (spineTitlesEnabledState && actor.coverId >= 0) {
                            spineTexBySong[actor.coverId] ?: 0
                        } else {
                            0
                        }
                        if (spineTex != 0) {
                            bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, spineTex)
                        }
                        GLES30.glDisable(GLES30.GL_CULL_FACE)
                        uploadGlassSurface(
                            part,
                            type = 10f,
                            heroFlag = heroFlag,
                            sealColor = sealColorFor(actor),
                            useSpineTex = if (spineTex != 0) 1f else 0f,
                        )
                        drawGlassPart(part, 1)
                        GLES30.glEnable(GLES30.GL_CULL_FACE)
                        if (spineTex != 0) {
                            bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, glassAtlasTex)
                        }
                    }
                }
            }
        }

        // 1d. 半透明玻璃外盖：先背景架，再焦点列。
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(
            GLES30.GL_SRC_ALPHA,
            GLES30.GL_ONE_MINUS_SRC_ALPHA,
            GLES30.GL_ONE,
            GLES30.GL_ONE_MINUS_SRC_ALPHA,
        )
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        if (rackCount > 0) {
            bindGlassVaoWithInstance(cassetteInstanceVbo)
            glass.parts.firstOrNull { it.name == "Glass_RackGlass" }?.let { part ->
                uploadGlassSurface(
                    part,
                    type = 15f,
                    coverWeight = 0f,
                    discPlane = glass.discPlane,
                    discRadiusSquared = glass.discRadiusSquared,
                    instanced = 1f,
                    boxOpacity = glassBoxOpacity,
                )
                drawGlassPart(part, rackCount)
            }
        }
        for (actor in snap.heroActors) {
            uploadSingleInstance(actor.model, actor.quality, actor.clarity, actor.theme, spineMode)
            val heroFlag = if (actor.isSelected) 1f else 0f
            // 盘面显示封面印花时，外盖在圆环内平滑镂空，让封面清晰透出。
            val coverCutout = heroCoverFade(actor)
            bindGlassVaoWithInstance(heroSingleInstanceVbo)
            glass.parts.firstOrNull { it.name == "Glass_Glass" }?.let { part ->
                uploadGlassSurface(
                    part,
                    type = 15f,
                    coverWeight = coverCutout,
                    discPlane = glass.discPlane,
                    discRadiusSquared = glass.discRadiusSquared,
                    heroFlag = heroFlag,
                    boxOpacity = glassBoxOpacity,
                )
                drawGlassPart(part, 1)
            }
        }
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }
    private fun setCullForDoubleSided(doubleSided: Boolean) {
        if (doubleSided) {
            GLES30.glDisable(GLES30.GL_CULL_FACE)
        } else {
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glCullFace(GLES30.GL_BACK)
        }
    }

    private fun bindCassetteVaoWithInstance(vbo: Int) {
        GLES30.glBindVertexArray(cassetteVao)
        if (cassetteInstanceBoundVbo != vbo) {
            setupInstanceAttribs(vbo)
            cassetteInstanceBoundVbo = vbo
        }
    }

    private fun bindGlassVaoWithInstance(vbo: Int) {
        GLES30.glBindVertexArray(glassVao)
        if (glassInstanceBoundVbo != vbo) {
            setupInstanceAttribs(vbo)
            glassInstanceBoundVbo = vbo
        }
    }

    private fun uploadGlobals(snap: SceneFrameSnapshot, projection: Mat4, glassActive: Boolean) {
        val projInv = projection.inverse()
        val aoInv = if (projection === snap.projection) projInv else snap.aoProjection.inverse()
        val id = identityMat

        var i = 0
        fun putMat(mat: Mat4) {
            System.arraycopy(mat.m, 0, globalFloats, i, 16)
            i += 16
        }
        fun putVec(x: Float, y: Float, z: Float, w: Float) {
            globalFloats[i++] = x
            globalFloats[i++] = y
            globalFloats[i++] = z
            globalFloats[i++] = w
        }

        putMat(snap.view)
        putMat(projection)
        putMat(id)
        putMat(projInv)
        putMat(snap.aoProjection)
        putMat(aoInv)
        putVec(snap.eye.x, snap.eye.y, snap.eye.z, 0f)
        if (glassActive) {
            putVec(GLASS_FOG_LINEAR.first, GLASS_FOG_LINEAR.second, GLASS_FOG_LINEAR.third, 0f)
        } else {
            putVec(snap.fogColor.x, snap.fogColor.y, snap.fogColor.z, 0f)
        }
        putVec(snap.fogNear, snap.fogFar, 0f, 0f)
        putVec(viewWidth.toFloat(), viewHeight.toFloat(), snap.theme, 0f)
        putVec(5f, 300f, snap.detail, 0f)
        putMat(id) // correction (OpenGL native NDC)
        // backend.x = 1.0 (FBO is Y-up), songPanelTop 动态随 detail 进度插值, transition=0.14, mobileHud=1.0
        putVec(1f, snap.songPanelTop, 0.14f, 1f)
        putMat(snap.emitterWorld)
        putMat(snap.emitterInverse)
        if (glassActive) {
            // 透明主题：opticalLight.w 是封条聚光强度，emissionColor 是选中封条的底色。
            val seal = snap.heroActors.firstOrNull { it.isSelected }?.let { sealColorFor(it) } ?: defaultSealColor
            val glow = if (snap.heroActors.any { it.isSelected }) snap.lightPower else 0f
            putVec(snap.lightPower, 1f, 0.62f, glow)
            putVec(seal[0], seal[1], seal[2], 1f)
        } else {
            putVec(snap.lightPower, 1f, 0.62f, 0f)
            putVec(1f, 0.72f, 0.38f, 1f)
        }
        val atlasScale = (assets?.surfaceAtlasSize ?: 1024) / 1024f
        // normalParams.y：透明主题标志（1 = 玻璃深海蓝亚克力底色与透光混合，0 = 莱茵主题）。
        putVec(if (assets?.normalRgba8 == true) 1f else 0f, if (glassActive) 1f else 0f, archiveMaskAlpha, atlasScale)
        // archiveHoverLight：世界 XZ 位置、平滑强度、玻璃主题开关（对齐上游 88b320c / e4fe59b）。
        putVec(snap.archiveHoverX, snap.archiveHoverZ, snap.archiveHoverIntensity, if (glassActive) 1f else 0f)

        globalBuffer.clear()
        globalBuffer.put(globalFloats)
        globalBuffer.flip()
        GLES30.glBindBuffer(GLES30.GL_UNIFORM_BUFFER, globalUbo)
        GLES30.glBufferSubData(GLES30.GL_UNIFORM_BUFFER, 0, 184 * 4, globalBuffer)
    }

    private fun uploadSingleInstance(model: Mat4, quality: Float, clarity: Float, theme: Float, mode: Float) {
        System.arraycopy(model.m, 0, singleInstanceFloats, 0, 16)
        singleInstanceFloats[16] = quality
        singleInstanceFloats[17] = clarity
        singleInstanceFloats[18] = theme
        singleInstanceFloats[19] = mode
        singleInstanceBuffer.clear()
        singleInstanceBuffer.put(singleInstanceFloats)
        singleInstanceBuffer.flip()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, heroSingleInstanceVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, INSTANCE_STRIDE_BYTES, singleInstanceBuffer)
    }

    private fun uploadSurface(
        r: Float,
        g: Float,
        b: Float,
        a: Float,
        roughness: Float = 0.5f,
        metalness: Float = 0f,
        transmission: Float = 0f,
        thickness: Float = 0f,
        ior: Float = 1.46f,
        attenuationDist: Float = 2f,
        indexInlay: Float = 0f,
        clearcoat: Float = 0f,
        clearcoatRoughness: Float = 0f,
        cosDisc: Float = 1f,
        sinDisc: Float = 0f,
        type: Float = 0f,
        side: Float = 0f,
        floorFlag: Float = 0f,
        darkR: Float = 0.5f,
        darkG: Float = 0.5f,
        darkB: Float = 0.5f,
        instancedFlag: Float = 0f,
        heroFlag: Float = 0f,
    ) {
        surfaceFloats[0] = r; surfaceFloats[1] = g; surfaceFloats[2] = b; surfaceFloats[3] = a
        surfaceFloats[4] = roughness; surfaceFloats[5] = metalness; surfaceFloats[6] = transmission; surfaceFloats[7] = thickness
        surfaceFloats[8] = ior; surfaceFloats[9] = attenuationDist; surfaceFloats[10] = indexInlay; surfaceFloats[11] = 0f
        surfaceFloats[12] = 1f; surfaceFloats[13] = 1f; surfaceFloats[14] = 1f; surfaceFloats[15] = 0f
        surfaceFloats[16] = clearcoat; surfaceFloats[17] = clearcoatRoughness; surfaceFloats[18] = cosDisc; surfaceFloats[19] = sinDisc
        surfaceFloats[20] = type; surfaceFloats[21] = side; surfaceFloats[22] = 0f; surfaceFloats[23] = floorFlag
        surfaceFloats[24] = darkR; surfaceFloats[25] = darkG; surfaceFloats[26] = darkB; surfaceFloats[27] = instancedFlag
        surfaceFloats[28] = heroFlag; surfaceFloats[29] = 0f; surfaceFloats[30] = 0f; surfaceFloats[31] = 0f

        surfaceBuffer.clear()
        surfaceBuffer.put(surfaceFloats)
        surfaceBuffer.flip()
        GLES30.glBindBuffer(GLES30.GL_UNIFORM_BUFFER, surfaceUbo)
        GLES30.glBufferSubData(GLES30.GL_UNIFORM_BUFFER, 0, 32 * 4, surfaceBuffer)
    }

    private fun bindUniformAndSamplers() {
        GLES30.glUseProgram(surfaceProgram)
        val gIdx = GLES30.glGetUniformBlockIndex(surfaceProgram, "GlobalBlock")
        if (gIdx >= 0) GLES30.glUniformBlockBinding(surfaceProgram, gIdx, 0)
        val sIdx = GLES30.glGetUniformBlockIndex(surfaceProgram, "SurfaceBlock")
        if (sIdx >= 0) GLES30.glUniformBlockBinding(surfaceProgram, sIdx, 1)

        GLES30.glUniform1i(GLES30.glGetUniformLocation(surfaceProgram, "surfaceAtlas"), 2)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(surfaceProgram, "lightAtlas"), 3)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(surfaceProgram, "label"), 4)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(surfaceProgram, "cover"), 5)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(surfaceProgram, "normalAtlas"), 6)

        GLES30.glUseProgram(finalProgram)
        val fgIdx = GLES30.glGetUniformBlockIndex(finalProgram, "GlobalBlock")
        if (fgIdx >= 0) GLES30.glUniformBlockBinding(finalProgram, fgIdx, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(finalProgram, "sceneColor"), 2)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(finalProgram, "aaColor"), 7)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(finalProgram, "glassBlurTex"), 8)
        finalUseAaLoc = GLES30.glGetUniformLocation(finalProgram, "useAa")
        finalSkipAcrylicLoc = GLES30.glGetUniformLocation(finalProgram, "skipAcrylic")
        finalSceneExtentLoc = GLES30.glGetUniformLocation(finalProgram, "sceneExtent")
        finalGlassPanelCountLoc = GLES30.glGetUniformLocation(finalProgram, "uGlassPanelCount")
        finalGlassRectsLoc = GLES30.glGetUniformLocation(finalProgram, "uGlassRects[0]")
        finalGlassMetaLoc = GLES30.glGetUniformLocation(finalProgram, "uGlassMeta[0]")
        finalGlassDockPillLoc = GLES30.glGetUniformLocation(finalProgram, "uGlassDockPill")
        finalGlassDockCircleLoc = GLES30.glGetUniformLocation(finalProgram, "uGlassDockCircle")

        if (glassProgram != 0) {
            GLES30.glUseProgram(glassProgram)
            val ggIdx = GLES30.glGetUniformBlockIndex(glassProgram, "GlobalBlock")
            if (ggIdx >= 0) GLES30.glUniformBlockBinding(glassProgram, ggIdx, 0)
            val gsIdx = GLES30.glGetUniformBlockIndex(glassProgram, "SurfaceBlock")
            if (gsIdx >= 0) GLES30.glUniformBlockBinding(glassProgram, gsIdx, 1)
            // 透明主题不读原版表面图集 / 光场 / 法线响应图集；label 采样器绑玻璃图集。
            GLES30.glUniform1i(GLES30.glGetUniformLocation(glassProgram, "label"), 4)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(glassProgram, "cover"), 5)
        }

        if (rackProgram != 0) {
            GLES30.glUseProgram(rackProgram)
            val rgIdx = GLES30.glGetUniformBlockIndex(rackProgram, "GlobalBlock")

            if (rgIdx >= 0) GLES30.glUniformBlockBinding(rackProgram, rgIdx, 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(rackProgram, "surfaceAtlas"), 2)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(rackProgram, "lightAtlas"), 3)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(rackProgram, "normalAtlas"), 6)
        }

        if (spineProgram != 0) {
            GLES30.glUseProgram(spineProgram)
            val sgIdx = GLES30.glGetUniformBlockIndex(spineProgram, "GlobalBlock")
            if (sgIdx >= 0) GLES30.glUniformBlockBinding(spineProgram, sgIdx, 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(spineProgram, "spineTex"), 4)
        }
    }

    private fun createBuffersAndGeometry(loaded: BakedAssets) {
        val ubos = IntArray(2)
        GLES30.glGenBuffers(2, ubos, 0)
        globalUbo = ubos[0]
        surfaceUbo = ubos[1]
        GLES30.glBindBuffer(GLES30.GL_UNIFORM_BUFFER, globalUbo)
        GLES30.glBufferData(GLES30.GL_UNIFORM_BUFFER, 184 * 4, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_UNIFORM_BUFFER, surfaceUbo)
        GLES30.glBufferData(GLES30.GL_UNIFORM_BUFFER, 32 * 4, null, GLES30.GL_DYNAMIC_DRAW)

        val instBufs = IntArray(2)
        GLES30.glGenBuffers(2, instBufs, 0)
        cassetteInstanceVbo = instBufs[0]
        heroSingleInstanceVbo = instBufs[1]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, heroSingleInstanceVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, INSTANCE_STRIDE_BYTES, null, GLES30.GL_DYNAMIC_DRAW)

        // Cassette VAO
        val cIds = IntArray(3)
        GLES30.glGenVertexArrays(1, cIds, 0)
        cassetteVao = cIds[0]
        GLES30.glGenBuffers(2, cIds, 1)
        cassetteVbo = cIds[1]
        cassetteEbo = cIds[2]
        GLES30.glBindVertexArray(cassetteVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cassetteVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, loaded.vertices.remaining(), loaded.vertices, GLES30.GL_STATIC_DRAW)
        setupVertexAttribs()
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, cassetteEbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, loaded.indices.remaining(), loaded.indices, GLES30.GL_STATIC_DRAW)
        GLES30.glBindVertexArray(0)

        fun createStaticMeshVao(mesh: DiscGeometry.Mesh): Triple<Int, Int, Int> {
            val ids = IntArray(2)
            GLES30.glGenVertexArrays(1, ids, 0)
            GLES30.glGenBuffers(1, ids, 1)
            val fb = ByteBuffer.allocateDirect(mesh.vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            fb.put(mesh.vertices).flip()
            GLES30.glBindVertexArray(ids[0])
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[1])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.vertices.size * 4, fb, GLES30.GL_STATIC_DRAW)
            setupVertexAttribs()
            setupInstanceAttribs(heroSingleInstanceVbo)
            GLES30.glBindVertexArray(0)
            return Triple(ids[0], ids[1], mesh.vertexCount)
        }

        val (fVao, fVbo, _) = createStaticMeshVao(DiscGeometry.plane(-100f, -100f, 100f, 100f, 0f))
        floorVao = fVao; floorVbo = fVbo

        val printMesh = DiscGeometry.annulus(DiscGeometry.HUB_RADIUS, DiscGeometry.PRINT_RADIUS, 0.105f, 0.105f, solid = false)
        val (pVao, pVbo, pCnt) = createStaticMeshVao(printMesh)
        discPrintVao = pVao; discPrintVbo = pVbo; discPrintCount = pCnt

        val bodyMesh = DiscGeometry.annulus(DiscGeometry.HOLE_RADIUS, DiscGeometry.RADIUS, 0.10f, 0.055f, solid = true)
        val (bVao, bVbo, bCnt) = createStaticMeshVao(bodyMesh)
        discBodyVao = bVao; discBodyVbo = bVbo; discBodyCount = bCnt

        val hubMesh = DiscGeometry.annulus(DiscGeometry.HOLE_RADIUS, DiscGeometry.HUB_RADIUS, 0.112f, 0.055f, solid = true)
        val (hVao, hVbo, hCnt) = createStaticMeshVao(hubMesh)
        discHubVao = hVao; discHubVbo = hVbo; discHubCount = hCnt

        // CD 盒正面的曲目标签（贴纸）：与封面圆盘一样，单实例 + 独立 VAO，自带 UV。
        val (lVao, lVbo, lCnt) = createStaticMeshVao(DiscGeometry.musicLabelPlane())
        labelPlaneVao = lVao; labelPlaneVbo = lVbo; labelPlaneCount = lCnt

        // CD 盒侧面的曲名覆盖平面（仅当设置开启时绘制）。
        val (sVao, sVbo, sCnt) = createStaticMeshVao(DiscGeometry.spinePlane())
        spineVao = sVao; spineVbo = sVbo; spineVertCount = sCnt
    }

    private fun setupVertexAttribs() {
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, VERTEX_STRIDE_BYTES, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, VERTEX_STRIDE_BYTES, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, VERTEX_STRIDE_BYTES, 24)
    }

    private fun setupInstanceAttribs(vbo: Int) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        for (slot in 0 until 5) {
            val loc = 3 + slot
            GLES30.glEnableVertexAttribArray(loc)
            GLES30.glVertexAttribPointer(loc, 4, GLES30.GL_FLOAT, false, INSTANCE_STRIDE_BYTES, slot * 16)
            GLES30.glVertexAttribDivisor(loc, 1)
        }
    }

    private fun createBakedTextures(loaded: BakedAssets) {
        val textures = IntArray(5)
        GLES30.glGenTextures(5, textures, 0)
        surfaceAtlasTex = textures[0]
        lightAtlasTex = textures[1]
        normalAtlasTex = textures[2]
        whiteTex = textures[3]
        placeholderCoverTex = textures[4]

        // 1. Surface Atlas (1024 -> 1, 11 levels)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, surfaceAtlasTex)
        loaded.surfaceAtlasMipBytes.forEachIndexed { level, (dim, bytes) ->
            val buf = ByteBuffer.allocateDirect(bytes.size).put(bytes)
            buf.position(0)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, level, GLES30.GL_RGBA8, dim, dim, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        }
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_BASE_LEVEL, 0)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAX_LEVEL, loaded.surfaceAtlasMipBytes.size - 1)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        // 2. 3D Light Volume
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lightAtlasTex)
        val lightBuf = ByteBuffer.allocateDirect(loaded.lightBytes.size).put(loaded.lightBytes)
        lightBuf.position(0)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D,
            0,
            GLES30.GL_RGBA8,
            loaded.lightFieldSize * 6,
            loaded.lightFieldSize,
            24,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            lightBuf,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)

        // 3. Normal Atlas
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, normalAtlasTex)
        val normBuf = ByteBuffer.allocateDirect(loaded.normalBytes.size).put(loaded.normalBytes)
        normBuf.position(0)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 128, 256, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, normBuf)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        // 4. White fallback
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, whiteTex)
        val wBuf = ByteBuffer.allocateDirect(4).put(byteArrayOf(-1, -1, -1, -1))
        wBuf.position(0)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, wBuf)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        // 5. Placeholder Rhine Lab Disc Print Cover
        val placeholderBmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(placeholderBmp)
        canvas.drawColor(Color.rgb(42, 50, 52))
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(140, 212, 165, 92)
        }
        canvas.drawCircle(256f, 256f, 198f, ringPaint)
        canvas.drawCircle(256f, 256f, 148f, Paint(ringPaint).apply { color = Color.argb(80, 224, 220, 210) })
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(228, 222, 208)
            textSize = 36f
            letterSpacing = 0.15f
        }
        canvas.drawText("RHINE LAB", 142f, 170f, textPaint)
        canvas.drawText("KT ARCHIVE", 140f, 366f, Paint(textPaint).apply { color = Color.rgb(212, 165, 92); textSize = 26f })

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, placeholderCoverTex)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, placeholderBmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        placeholderBmp.recycle()
    }

    private fun rebuildHdrFbo(w: Int, h: Int) {
        if (fboId != 0 && fboWidth == w && fboHeight == h) return
        if (fboId != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
            GLES30.glDeleteTextures(1, intArrayOf(fboColorTex), 0)
            GLES30.glDeleteRenderbuffers(1, intArrayOf(fboDepthRb), 0)
        }
        fboWidth = w
        fboHeight = h
        // 渲染尺寸变了，历史帧与上一帧矩阵都失效。
        taaHistoryValid = false
        prevViewProj = null

        val fb = IntArray(1); GLES30.glGenFramebuffers(1, fb, 0); fboId = fb[0]
        val tex = IntArray(1); GLES30.glGenTextures(1, tex, 0); fboColorTex = tex[0]
        val rb = IntArray(1); GLES30.glGenRenderbuffers(1, rb, 0); fboDepthRb = rb[0]

        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, fboDepthRb)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, w, h)

        fun attachColor(internalFormat: Int, type: Int): Boolean {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboColorTex)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internalFormat, w, h, 0, GLES30.GL_RGBA, type, null)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, fboColorTex, 0)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, fboDepthRb)
            return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        }

        if (!attachColor(GLES30.GL_RGBA16F, GLES30.GL_HALF_FLOAT)) {
            Log.w(TAG, "RGBA16F FBO incomplete; falling back to RGBA8")
            check(attachColor(GLES30.GL_RGBA8, GLES30.GL_UNSIGNED_BYTE)) { "FBO setup failed" }
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun bindTexture(unit: Int, target: Int, texId: Int) {
        GLES30.glActiveTexture(unit)
        GLES30.glBindTexture(target, texId)
    }

    private fun setSceneExtent(x: Float, y: Float) {
        if (finalSceneExtentLoc >= 0) GLES30.glUniform2f(finalSceneExtentLoc, x, y)
    }

    private fun ensureBlurProgram(): Boolean {
        if (blurProgram != 0) return true
        if (blurProgramFailed) return false
        val ok = runCatching {
            val prog = createProgram(OpticalShaders.QUAD_VERT, OpticalShaders.BLUR_FRAG)
            GLES30.glUseProgram(prog)
            val bgIdx = GLES30.glGetUniformBlockIndex(prog, "GlobalBlock")
            if (bgIdx >= 0) GLES30.glUniformBlockBinding(prog, bgIdx, 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(prog, "srcTex"), 2)
            blurOffsetLoc = GLES30.glGetUniformLocation(prog, "uOffset")
            blurProgram = prog
        }.onFailure { error ->
            Log.e(TAG, "液态玻璃模糊着色器创建失败，退回纯合成模式", error)
        }.isSuccess
        if (!ok) {
            blurProgramFailed = true
            blurProgram = 0
            blurOffsetLoc = -1
        }
        return ok
    }

    private fun renderGlassBlur(sourceLdrTex: Int): Int {
        val bw = max(1, viewWidth / 4)
        val bh = max(1, viewHeight / 4)
        ensureColorTarget(glassBlurTargets[0], bw, bh)
        ensureColorTarget(glassBlurTargets[1], bw, bh)
        GLES30.glUseProgram(blurProgram)
        GLES30.glViewport(0, 0, bw, bh)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, glassBlurTargets[0].fbo)
        bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, sourceLdrTex)
        if (blurOffsetLoc >= 0) GLES30.glUniform1f(blurOffsetLoc, 1.5f)
        drawFullscreenQuad()

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, glassBlurTargets[1].fbo)
        bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, glassBlurTargets[0].tex)
        if (blurOffsetLoc >= 0) GLES30.glUniform1f(blurOffsetLoc, 2.5f)
        drawFullscreenQuad()

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, glassBlurTargets[0].fbo)
        bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, glassBlurTargets[1].tex)
        if (blurOffsetLoc >= 0) GLES30.glUniform1f(blurOffsetLoc, 3.75f)
        drawFullscreenQuad()

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, glassBlurTargets[1].fbo)
        bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, glassBlurTargets[0].tex)
        if (blurOffsetLoc >= 0) GLES30.glUniform1f(blurOffsetLoc, 5.0f)
        drawFullscreenQuad()

        return glassBlurTargets[1].tex
    }

    private fun uploadGlassPanels(panels: List<GlassPanel>, dock: GlassDockMetaball?) {
        if (finalGlassDockPillLoc >= 0 && finalGlassDockCircleLoc >= 0) {
            if (dock != null) {
                GLES30.glUniform4f(finalGlassDockPillLoc, dock.pillLeft, dock.pillTop, dock.pillRight, dock.pillBottom)
                GLES30.glUniform4f(finalGlassDockCircleLoc, dock.circleCx, dock.circleCy, dock.circleRadiusUvY, dock.mergeKUvY)
            } else {
                GLES30.glUniform4f(finalGlassDockPillLoc, 0f, 0f, 0f, 0f)
                GLES30.glUniform4f(finalGlassDockCircleLoc, 0f, 0f, 0f, 0f)
            }
        }
        if (finalGlassPanelCountLoc < 0) return
        val count = panels.size.coerceAtMost(MAX_GLASS_PANELS)
        GLES30.glUniform1i(finalGlassPanelCountLoc, count)
        if (count == 0) return
        for (i in 0 until count) {
            val p = panels[i]
            val o = i * 4
            glassRectsFloats[o] = p.left
            glassRectsFloats[o + 1] = p.top
            glassRectsFloats[o + 2] = p.right
            glassRectsFloats[o + 3] = p.bottom
            glassMetaFloats[o] = p.cornerRadiusUvY
            glassMetaFloats[o + 1] = p.accent
            glassMetaFloats[o + 2] = p.alpha
            glassMetaFloats[o + 3] = 0f
        }
        if (finalGlassRectsLoc >= 0) {
            GLES30.glUniform4fv(finalGlassRectsLoc, count, glassRectsFloats, 0)
        }
        if (finalGlassMetaLoc >= 0) {
            GLES30.glUniform4fv(finalGlassMetaLoc, count, glassMetaFloats, 0)
        }
    }

    private fun drawFullscreenQuad() {
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)
    }

    /**
     * 剖析打点：先取「本段 GL 调用提交完」的时刻，再 glFinish 等 GPU 跑完，
     * 两者之差就是 GPU 段耗时；返回新的时间基准。调用前的时间基准由上一段返回。
     */
    private fun profileMark(index: Int, previous: Long): Long {
        val submitted = System.nanoTime()
        GLES30.glFinish()
        val finished = System.nanoTime()
        profileSubmitNs[index] += submitted - previous
        profileFinishNs[index] += finished - submitted
        return finished
    }

    private fun profileFlush() {
        val frames = profileFrames
        if (frames <= 0) return
        val summary = buildString {
            append("profile ")
            append(fboWidth).append('x').append(fboHeight)
            append(" aa=").append(aaMode.label)
            append(" frame=").append(String.format("%.1f", profileFrameNs / 1_000_000.0 / frames)).append("ms")
            var cpuTotal = 0L
            var gpuTotal = 0L
            for (i in profileNames.indices) {
                val cpu = profileSubmitNs[i] / 1_000_000.0 / frames
                val gpu = profileFinishNs[i] / 1_000_000.0 / frames
                cpuTotal += profileSubmitNs[i]
                gpuTotal += profileFinishNs[i]
                append(" | ").append(profileNames[i])
                append(" cpu=").append(String.format("%.2f", cpu))
                append(" gpu=").append(String.format("%.2f", gpu))
            }
            append(" | cpuTotal=").append(String.format("%.2f", cpuTotal / 1_000_000.0 / frames))
            append(" gpuTotal=").append(String.format("%.2f", gpuTotal / 1_000_000.0 / frames))
        }
        lastProfileSummary = summary
        Log.i(TAG, summary)
        for (i in profileNames.indices) {
            profileSubmitNs[i] = 0
            profileFinishNs[i] = 0
        }
        profileFrames = 0
        profileFrameNs = 0L
    }

    /** Halton(2,3) 低差异序列：8 个相位平移到 [-0.5, 0.5) 像素（与 Engine::haltonJitter 一致）。 */
    private fun halton(index: Int, base: Int): Float {
        var fraction = 1f
        var result = 0f
        var i = index
        while (i > 0) {
            fraction /= base
            result += fraction * (i % base)
            i /= base
        }
        return result
    }

    private fun nextJitter(): Pair<Float, Float> {
        // 16 个相位：比 ~10 帧的历史累积窗口长，相位序列不会短期重复，
        // 慢速运动时的周期性残影（抖动感）更弱。
        val index = (jitterPhase % 16) + 1
        jitterPhase = (jitterPhase + 1) % 16
        return (halton(index, 2) - 0.5f) to (halton(index, 3) - 0.5f)
    }

    /** 与 RhineRender::applyJitter 一致：投影矩阵第 3 列加亚像素偏移。 */
    private fun applyJitter(projection: Mat4, jx: Float, jy: Float): Mat4 {
        val m = projection.m.copyOf()
        m[8] -= 2f * jx / max(1, fboWidth)
        m[9] += 2f * jy / max(1, fboHeight)
        return Mat4(m)
    }

    private fun ensureColorTarget(target: ColorTarget, w: Int, h: Int) {
        if (target.fbo != 0 && target.width == w && target.height == h) return
        deleteColorTarget(target)
        target.width = w
        target.height = h
        val fb = IntArray(1)
        GLES30.glGenFramebuffers(1, fb, 0)
        target.fbo = fb[0]
        val tx = IntArray(1)
        GLES30.glGenTextures(1, tx, 0)
        target.tex = tx[0]

        fun attach(internalFormat: Int, type: Int): Boolean {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, target.tex)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internalFormat, w, h, 0, GLES30.GL_RGBA, type, null)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.fbo)
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER,
                GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_TEXTURE_2D,
                target.tex,
                0,
            )
            return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        }

        if (!attach(GLES30.GL_RGBA16F, GLES30.GL_HALF_FLOAT)) {
            Log.w(TAG, "RGBA16F 目标不完整，回退 RGBA8 (${w}x$h)")
            check(attach(GLES30.GL_RGBA8, GLES30.GL_UNSIGNED_BYTE)) { "离屏颜色目标创建失败" }
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun deleteColorTarget(target: ColorTarget) {
        if (target.fbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(target.fbo), 0)
        if (target.tex != 0) GLES30.glDeleteTextures(1, intArrayOf(target.tex), 0)
        target.fbo = 0
        target.tex = 0
        target.width = 0
        target.height = 0
    }

    private fun ensureDepthCopyTarget(w: Int, h: Int) {
        if (depthCopyFbo != 0 && depthCopyWidth == w && depthCopyHeight == h) return
        if (depthCopyFbo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(depthCopyFbo), 0)
            GLES30.glDeleteTextures(1, intArrayOf(depthCopyTex), 0)
        }
        depthCopyWidth = w
        depthCopyHeight = h
        val fb = IntArray(1)
        GLES30.glGenFramebuffers(1, fb, 0)
        depthCopyFbo = fb[0]
        val tx = IntArray(1)
        GLES30.glGenTextures(1, tx, 0)
        depthCopyTex = tx[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, depthCopyTex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            GLES30.GL_DEPTH_COMPONENT24,
            w,
            h,
            0,
            GLES30.GL_DEPTH_COMPONENT,
            GLES30.GL_UNSIGNED_INT,
            null,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_COMPARE_MODE, GLES30.GL_NONE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, depthCopyFbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_TEXTURE_2D,
            depthCopyTex,
            0,
        )
        // 只有深度附件的 FBO：显式关掉颜色读写，否则部分驱动判定不完整。
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            Log.w(TAG, "深度拷贝 FBO 不完整，TAA 将退化为无历史")
            GLES30.glDeleteFramebuffers(1, intArrayOf(depthCopyFbo), 0)
            GLES30.glDeleteTextures(1, intArrayOf(depthCopyTex), 0)
            depthCopyFbo = 0
            depthCopyTex = 0
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /**
     * TAA 解析：当前帧 LDR + 上一帧历史 → 新历史，返回新历史的纹理。
     * 历史按相机运动重投影（深度 + 上一帧 viewProj），再用当前帧 3×3 邻域夹紧。
     */
    private fun resolveTaa(unjitteredViewProj: Mat4, jitteredViewProj: Mat4): Int {
        taaHistory.forEach { ensureColorTarget(it, fboWidth, fboHeight) }
        // 深度拷贝目标必须在这里按渲染尺寸建好：没有它 valid 恒为 false，
        // 历史永远不参与混合，TAA 就退化成「每帧直接输出抖动帧」，画面全程在晃。
        ensureDepthCopyTarget(fboWidth, fboHeight)
        val previous = prevViewProj
        val valid = taaHistoryValid && previous != null && depthCopyFbo != 0

        if (depthCopyFbo != 0) {
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fboId)
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, depthCopyFbo)
            GLES30.glBlitFramebuffer(
                0, 0, fboWidth, fboHeight,
                0, 0, fboWidth, fboHeight,
                GLES30.GL_DEPTH_BUFFER_BIT,
                GLES30.GL_NEAREST,
            )
        }

        val next = 1 - taaIndex
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, taaHistory[next].fbo)
        GLES30.glViewport(0, 0, fboWidth, fboHeight)
        GLES30.glUseProgram(taaProgram)
        GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
        bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, ldrTarget.tex)
        bindTexture(GLES30.GL_TEXTURE3, GLES30.GL_TEXTURE_2D, taaHistory[taaIndex].tex)
        bindTexture(GLES30.GL_TEXTURE4, GLES30.GL_TEXTURE_2D, if (depthCopyTex != 0) depthCopyTex else whiteTex)
        // 深度是带抖动投影渲染的：先用抖动后的逆矩阵还原像素真正采到的世界点，
        // 再分别用当前 / 上一帧的未抖动 viewProj 求屏幕位移（与上游 Qt 的 velocity 同口径）。
        if (taaCurInvViewProjLoc >= 0) {
            GLES30.glUniformMatrix4fv(taaCurInvViewProjLoc, 1, false, jitteredViewProj.inverse().m, 0)
        }
        if (taaCurViewProjLoc >= 0) {
            GLES30.glUniformMatrix4fv(taaCurViewProjLoc, 1, false, unjitteredViewProj.m, 0)
        }
        if (taaPrevViewProjLoc >= 0) {
            GLES30.glUniformMatrix4fv(taaPrevViewProjLoc, 1, false, (previous ?: unjitteredViewProj).m, 0)
        }
        if (taaHistoryValidLoc >= 0) {
            GLES30.glUniform1f(taaHistoryValidLoc, if (valid) 1f else 0f)
        }
        drawFullscreenQuad()

        taaIndex = next
        taaHistoryValid = true
        return taaHistory[next].tex
    }

    /** FXAA 3.11：把 LDR 输入画面写到指定尺寸的目标里，返回输出纹理。 */
    private fun resolveFxaa(target: ColorTarget, outW: Int, outH: Int, inputTex: Int): Int {
        ensureColorTarget(target, outW, outH)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.fbo)
        GLES30.glViewport(0, 0, outW, outH)
        GLES30.glUseProgram(fxaaProgram)
        bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, inputTex)
        drawFullscreenQuad()
        return target.tex
    }

    /**
     * TAA 解析后的轻量锐化（复用 FSR 的 RCAS，3×3 对比度自适应）：抵消时域累积
     * 带来的高频柔化。输入与输出同尺寸，结果写回 ldrTarget（当前帧 LDR 已消费完）。
     */
    private fun sharpenTaa(resolvedTex: Int): Int {
        ensureColorTarget(ldrTarget, fboWidth, fboHeight)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ldrTarget.fbo)
        GLES30.glViewport(0, 0, fboWidth, fboHeight)
        GLES30.glUseProgram(rcasProgram)
        GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
        bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, resolvedTex)
        if (rcasCon0Loc >= 0) GLES30.glUniform4f(rcasCon0Loc, TAA_SHARPEN_CON0, 0f, 0f, 0f)
        drawFullscreenQuad()
        return ldrTarget.tex
    }

    /**
     * FSR1：EASU 把渲染分辨率放大到显示分辨率，RCAS 做对比度自适应锐化。
     * 输入是渲染分辨率的 LDR 纹理（调用方已先过 FXAA）。返回 RCAS 输出纹理。
     * 锐度按 FsrSharpness.h 的规则随放大倍数衰减。
     */
    private fun resolveFsr(inputTex: Int): Int {
        ensureColorTarget(fsrTargets[0], viewWidth, viewHeight)
        ensureColorTarget(fsrTargets[1], viewWidth, viewHeight)
        val iw = max(1, fboWidth).toFloat()
        val ih = max(1, fboHeight).toFloat()
        val ow = max(1, viewWidth).toFloat()
        val oh = max(1, viewHeight).toFloat()

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fsrTargets[0].fbo)
        GLES30.glViewport(0, 0, viewWidth, viewHeight)
        GLES30.glUseProgram(easuProgram)
        GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
        bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, inputTex)
        if (easuCon0Loc >= 0) {
            GLES30.glUniform4f(
                easuCon0Loc,
                iw / ow,
                ih / oh,
                0.5f * iw / ow - 0.5f,
                0.5f * ih / oh - 0.5f,
            )
        }
        if (easuCon1Loc >= 0) {
            GLES30.glUniform4f(
                easuCon1Loc,
                1f / iw,
                1f / ih,
                1f / iw,
                -1f / ih,
            )
        }
        drawFullscreenQuad()

        // 锐化档位：设置百分比 → 档（0 = 最锐），再按 1/√放大倍数 衰减。
        val ratio = ow / iw
        val scale = if (ratio <= 1f) 1f else (1f / sqrt(ratio)).coerceIn(0.25f, 1f)
        val effective = fsrSharpnessPercent.coerceIn(0, 100) * scale
        val stops = (100f - effective) / 100f * 2f

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fsrTargets[1].fbo)
        GLES30.glUseProgram(rcasProgram)
        GLES30.glBindBufferBase(GLES30.GL_UNIFORM_BUFFER, 0, globalUbo)
        bindTexture(GLES30.GL_TEXTURE2, GLES30.GL_TEXTURE_2D, fsrTargets[0].tex)
        if (rcasCon0Loc >= 0) GLES30.glUniform4f(rcasCon0Loc, 2f.pow(-stops), 0f, 0f, 0f)
        drawFullscreenQuad()
        return fsrTargets[1].tex
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            error("Shader compile failed ($type): $log")
        }
        return shader
    }

    private fun createProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, ok, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (ok[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            GLES30.glDeleteProgram(prog)
            error("Program link failed: $log")
        }
        return prog
    }
}
