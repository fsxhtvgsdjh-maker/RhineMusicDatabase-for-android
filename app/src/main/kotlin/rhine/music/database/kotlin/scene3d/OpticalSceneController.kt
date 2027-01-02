package rhine.music.database.kotlin.scene3d

import rhine.music.database.kotlin.protocol.BootAnimationStyle
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.ui.BootTimeline
import rhine.music.database.kotlin.ui.FullBootTimeline
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class CellCoord(val lane: Int, val row: Int)

data class CardActorState(
    val cell: CellCoord,
    val model: Mat4,
    val quality: Float,
    val clarity: Float,
    val theme: Float,
    val isSelected: Boolean,
    val isNeighborDetail: Boolean,
    val discAngle: Float,
    /** 封面纹理键：栏 id × 10000 + 栏内曲目序号，跨栏不冲突。 */
    val coverId: Int,
    val trackIndex: Int,
    /** 归位卡片：换格后旧主体落回架位的过渡副本。 */
    val isReturning: Boolean = false,
)

data class RackInstanceData(
    val matrices: FloatArray,
    val states: FloatArray,
    val instanceCount: Int,
)

data class OverviewHudLabelItem(
    val key: String,
    val title: String,
    val trackCount: Int,
    val number: Int,
    val isAlbum: Boolean,
    val selected: Boolean,
    val lane: Int,
    val model: Mat4,
    val fade: Float,
)

data class OverviewIndexItem(
    val model: Mat4,
    /** -3f = 中心固定全息准星，-2f = 贯穿直轨道段，>= 1f = 随排滑动的三位索引编号。 */
    val code: Float,
    val fade: Float,
    val selection: Float,
)

data class Overview3dData(
    val opacity: Float,
    val labels: List<OverviewHudLabelItem>,
    val indexItems: List<OverviewIndexItem>,
)

data class SceneFrameSnapshot(
    val view: Mat4,
    val projection: Mat4,
    val aoProjection: Mat4,
    val eye: Vec3,
    val fogColor: Vec3,
    val backgroundColor: Vec3,
    val fogNear: Float,
    val fogFar: Float,
    val theme: Float,
    val detail: Float,
    val songPanelTop: Float,
    val emitterWorld: Mat4,
    val emitterInverse: Mat4,
    val lightPower: Float,
    val floorModel: Mat4,
    val floorColor: Vec3,
    val rackInstances: RackInstanceData,
    val heroActors: List<CardActorState>,
    /** 可变分辨率低档：渲染器按输出尺寸 60% 绘制场景并交给最终合成放大。 */
    val motionRenderLow: Boolean = false,
    /** 俯瞰态贴合各列 CD 顶面的 3D 歌单标识与全息索引标尺（非俯瞰态为 null）。 */
    val overview3d: Overview3dData? = null,
    /** 相邻排悬停/焦点光晕（世界 XZ 坐标与平滑淡入淡出强度）。 */
    val archiveHoverX: Float = 0f,
    val archiveHoverZ: Float = 0f,
    val archiveHoverIntensity: Float = 0f,
)

/** 一栏对应一个歌单：key 稳定标识歌单，trackCount 为栏内曲目数；isAlbum 用于「选择专辑」俯瞰筛选。 */
data class SceneColumnSpec(
    val key: String,
    val title: String,
    val trackCount: Int,
    val isAlbum: Boolean = false,
    /** true = 歌单/专辑目录栏（「我的歌单」「收藏专辑」等），俯瞰只选具体歌单时排除。 */
    val folder: Boolean = false,
)

data class OverviewLabelEntry(
    val key: String,
    val title: String,
    val trackCount: Int,
    val number: Int,
    val isAlbum: Boolean,
    val selected: Boolean,
    val lane: Int,
    val ndcX: Float,
    val ndcY: Float,
    val fade: Float,
)

data class OverviewColumnInfo(
    val key: String,
    val title: String,
    val trackCount: Int,
    val number: Int,
    val isAlbum: Boolean,
    val selected: Boolean,
)

data class OverviewUiState(
    val playlists: Boolean,
    val albums: Boolean,
    val selectedKey: String?,
    val selectedTitle: String,
    val selectedCount: Int,
    val entries: List<OverviewLabelEntry>,
    val columns: List<OverviewColumnInfo>,
    val selectedNdcX: Float,
    val selectedNdcY: Float,
    val selectedFade: Float,
)

data class OverviewConfirm(val columnKey: String, val trackIndex: Int)

/**
 * 纯 Kotlin 3D 光学 CD 架控制器。
 *
 * 动画与交互按原项目实现移植：
 *  - SceneMotion：临界阻尼弹簧 Spring::damp、ArchiveField::sample（扫描波 / 落位波 / 呼吸 / 选中脉冲涟漪）、
 *    入场 entryZ = -28·(1-reveal)、ThemeWave 逐格续接、Decryption 解密清晰度
 *  - SceneDrag：双轴逆投影拖拽、摩擦 2.4 的惯性滑行、弹簧 10 的格位吸附
 *  - NativeSceneUpdate / NativeSceneCamera / NativeSceneInput / SceneLifetimePolicy：
 *    抬升 / 轨道 / 肩部 / 栏焦点弹簧、归位卡片、所在栏抬起、详情检视旋转与镜头（旋转时镜头保持正面不动）
 *
 * 布局约定：每一栏是一个歌单；栏方向按栏数循环，行方向按曲目数循环，坐标不设上下限，
 * 因此可以自由拖动任意距离。切歌单时选中 CD 移到新歌单所在的栏，旧歌单仍留在原栏可横向拖回。
 */
class OpticalSceneController {
    companion object {
        /** 每栏起始行（与原项目 ArchiveColumn::firstRow 一致）。 */
        const val FIRST_ROW = 12
        const val LANE_PITCH = 5.2f
        const val ROW_PITCH = 0.62f

        /** 「全视野」精模窗口：左侧 7 张、右侧 14 张，覆盖整屏左右边缘并留出滑入提前量。 */
        const val HERO_MIN = -7
        const val HERO_MAX = 14

        /** 「选择专辑」俯瞰布局（与上游 NativeScene 常量一致）。 */
        const val OVERVIEW_RACKS_PER_SIDE = 4
        private const val OVERVIEW_VISIBLE_HALF_LANES = OVERVIEW_RACKS_PER_SIDE + 2
        const val OVERVIEW_RACK_STEP = 0.8f
        const val OVERVIEW_RAIL_SHIFT_Z = 7.4
        private const val OVERVIEW_HOLD_MS = 800L
        private const val RATE_OVERVIEW_DRAG = 20.0

        private const val PREVIEW_LIFT = 0.70
        private const val DETAIL_LIFT = 4.05
        private const val LANE_LIFT = 0.28
        private const val RETURNED_LIFT = 0.05
        private const val RATE_BLEND = 2.8
        private const val RATE_REDUCED = 35.0
        private const val RATE_CAMERA = 3.7
        private const val RATE_SHOULDER = 5.0
        private const val RATE_LANE_FOCUS = 4.0
        private const val RATE_LIFT = 4.2
        private const val RATE_EYE = 5.0
        private const val RATE_LANE_LIFT = 12.0
        private const val RATE_RETURN_LIFT = 4.5
        private const val RATE_RETURN_ANGLE = 7.0
        private const val RATE_IDLE_ON = 1.4
        private const val RATE_IDLE_OFF = 4.0
        private const val RATE_PULSE_GAIN = 8.0
        private const val RATE_SNAP = 10.0
        private const val RATE_CLARITY_DECAY = 9.0
        private const val FRICTION = 2.4
        private const val COAST_MIN_VELOCITY = 0.75
        private const val COAST_END_VELOCITY = 0.6
        private const val IDLE_DELAY_SECONDS = 1.4
        private const val ENTRY_DEPTH = 28.0
        private const val CONVERGED = 0.0001
        private const val SETTLED_LIFT = 0.01

        /** 扫描波衰减到该值以下即可视为「看不见了」（exp(-3t)，约 2.3 秒）。 */
        private const val SCAN_BLEND_EPS = 0.002

        /** 脉冲增益收敛阈值（它乘在涟漪上，1e-3 远低于一个像素）。 */
        private const val PULSE_GAIN_EPS = 0.001

        /** 详情过渡（detail）收敛阈值。 */
        private const val DETAIL_EPS = 0.0005

        /** 相机眼位 / 注视点的收敛误差上限（世界单位）：只作兜底，真正判据是位移。 */
        private const val CAMERA_EPS = 0.05

        /** 相机每帧位移的收敛阈值（世界单位 / 度）：位移小于它即视为已经收敛到位。 */
        private const val CAMERA_MOVE_EPS = 2e-5
        private const val PULSE_LIFE = 3.2
        private const val MAX_PULSES = 6
        private const val MAX_RETURNING = 48
        private const val MAX_NAVIGATE_STEPS = 64
        private const val TAP_SLOP_PX = 7f
        private const val DRAG_START_PX = 10f
        private const val ROTATE_PER_PX = 0.004f
        private const val ROTATE_LIMIT = 0.8f
        private const val VELOCITY_WINDOW_MS = 120L
        private const val RELEASE_IDLE_MS = 80L
        private const val MAX_THEME_CELL_DELAY = 0.6
        private const val THEME_CELL_BLEND = 0.58
        private const val THEME_BACKGROUND_BLEND = 0.85
        private const val DECRYPTION_START = 34.12
        private const val DECRYPTION_END = 39.56
        private const val DECRYPTION_SPEED = 1.5
        private const val DECRYPTION_READY_DETAIL = 0.78
        private const val DECRYPTION_READY_LIFT = 3.3
        private const val CARD_HALF_WIDTH = 2.8f
        private const val CARD_BOTTOM = -0.3f
        private const val CARD_TOP = 4.1f
        private const val CARD_HALF_DEPTH = 1.2f
        private const val VIEW_Y_EXTENT = 6.5f
        private const val CANDIDATE_MARGIN = 1.18f
        private const val MAX_VISIBLE_LANES = 48
        private const val MAX_VISIBLE_ROWS = 400

        /** SceneMotion::Decryption 的 clarity 轨迹（reveal）。 */
        private val REVEAL_CURVE = listOf(
            38.84 to 0.0,
            38.92 to 0.28,
            39.0 to 0.51,
            39.16 to 0.74,
            39.32 to 0.94,
            39.56 to 1.0,
        )

        private val FRUSTUM_EDGES = arrayOf(
            0 to 1, 0 to 2, 0 to 4, 1 to 3, 1 to 5, 2 to 3,
            2 to 6, 3 to 7, 4 to 5, 4 to 6, 5 to 7, 6 to 7,
        )

        private val BG_LIGHT_LINEAR = BakedAssets.srgbHexToLinear(0xEAE5E1)
        private val BG_DARK_LINEAR = BakedAssets.srgbHexToLinear(0x11181B)
        private val FOG_DARK_LINEAR = BakedAssets.srgbHexToLinear(0x263136)
        private val FLOOR_LIGHT_LINEAR = BakedAssets.srgbHexToLinear(0xD8C9B9)
        private val FLOOR_DARK_LINEAR = BakedAssets.srgbHexToLinear(0x192125)
        private val EMPTY_FLOAT_ARRAY = FloatArray(0)

        /** SceneMotion::track：单调 Hermite 插值；stationaryEnds 时两端速度归零。 */
        private fun track(keys: List<Pair<Double, Double>>, time: Double, stationaryEnds: Boolean): Double {
            if (keys.isEmpty()) return 0.0
            if (time <= keys.first().first) return keys.first().second
            val last = keys.size - 1
            if (time >= keys.last().first) return keys.last().second

            fun slope(index: Int): Double =
                (keys[index + 1].second - keys[index].second) / (keys[index + 1].first - keys[index].first)

            fun tangent(index: Int): Double {
                if (index == 0 || index == last) {
                    if (stationaryEnds) return 0.0
                    return slope(if (index == 0) 0 else last - 1)
                }
                val a = slope(index - 1)
                val b = slope(index)
                if (a * b <= 0) return 0.0
                val left = keys[index].first - keys[index - 1].first
                val right = keys[index + 1].first - keys[index].first
                val w0 = 2 * right + left
                val w1 = right + 2 * left
                return (w0 + w1) / (w0 / a + w1 / b)
            }

            var index = 0
            while (index < last && keys[index + 1].first < time) index++
            val span = keys[index + 1].first - keys[index].first
            val amount = (time - keys[index].first) / span
            val square = amount * amount
            val cube = square * amount
            return (2 * cube - 3 * square + 1) * keys[index].second +
                (cube - 2 * square + amount) * span * tangent(index) +
                (-2 * cube + 3 * square) * keys[index + 1].second +
                (cube - square) * span * tangent(index + 1)
        }
    }

    // ------------------------------------------------------------------
    // 配置项：宿主直接赋值，属性名 / 类型 / 默认值保持不变，
    // 只是 setter 里额外触发一次失效（按需渲染）。
    // ------------------------------------------------------------------

    @Volatile
    private var isPlayingState: Boolean = false

    /** 播放中：唱片自转（还要 [discRotationEnabled] 为真）。 */
    var isPlaying: Boolean
        get() = isPlayingState
        set(value) {
            if (isPlayingState != value) {
                isPlayingState = value
                requestInvalidate()
            }
        }

    @Volatile
    private var targetDarkThemeState: Boolean = true

    /** 目标主题（深色）。主题波由 [toggleTheme] / [setThemeDark] 启动。 */
    var targetDarkTheme: Boolean
        get() = targetDarkThemeState
        set(value) {
            if (targetDarkThemeState != value) {
                targetDarkThemeState = value
                requestInvalidate()
            }
        }

    @Volatile
    private var targetDetailModeState: Boolean = false

    /** 详情态开关：详情页的镜头 / 抬升 / 解密过渡都跟着它走。 */
    var targetDetailMode: Boolean
        get() = targetDetailModeState
        set(value) {
            val previous = targetDetailModeState
            if (previous != value) {
                synchronized(lock) {
                    if (dynamicResolutionEnabled) {
                        // archive → detail 锁定当前档位；detail → archive 放回默认沿用上限。
                        motionResolution.beginDiscTransition(motionResolution.low(), returning = !value)
                    }
                    targetDetailModeState = value
                }
                requestInvalidate()
            }
        }

    @Volatile
    private var panelTopRatioState: Float = 0.51f

    /** 详情面板顶边占屏幕高度的比例（由 DetailSheet 布局回报；详情展开时 songPanelTop 收敛到该值）。 */
    var panelTopRatio: Float
        get() = panelTopRatioState
        set(value) {
            if (panelTopRatioState != value) {
                panelTopRatioState = value
                requestInvalidate()
            }
        }

    @Volatile
    private var archivePanelTopRatioState: Float = 0.58f

    /** 竖屏资料库底部播放队列顶边占屏幕高度的比例（随拖动边界实时同步到 3D 底部亚克力衬底）。 */
    var archivePanelTopRatio: Float
        get() = archivePanelTopRatioState
        set(value) {
            val clamped = value.coerceIn(0.25f, 0.92f)
            if (kotlin.math.abs(archivePanelTopRatioState - clamped) > 0.001f) {
                archivePanelTopRatioState = clamped
                requestInvalidate()
            }
        }

    @Volatile
    private var detailScopeState: CdDetailScope = CdDetailScope.EXTENDED

    /** 详情态取景范围：EXTENDED 保留邻卡精细盒体。 */
    var detailScope: CdDetailScope
        get() = detailScopeState
        set(value) {
            if (detailScopeState != value) {
                detailScopeState = value
                requestInvalidate()
            }
        }

    @Volatile
    private var discRotationEnabledState: Boolean = true

    /** 是否允许唱片自转。 */
    var discRotationEnabled: Boolean
        get() = discRotationEnabledState
        set(value) {
            if (discRotationEnabledState != value) {
                discRotationEnabledState = value
                requestInvalidate()
            }
        }

    @Volatile
    private var reducedMotionState: Boolean = false

    /** 减弱动效：弹簧与过渡改为瞬时收敛；唱片自转不受它影响（与原实现一致）。 */
    var reducedMotion: Boolean
        get() = reducedMotionState
        set(value) {
            if (reducedMotionState != value) {
                reducedMotionState = value
                requestInvalidate()
            }
        }

    @Volatile
    private var animationSpeedState: Float = 1f

    /** 其他动画的时间步倍率：1.0f 为默认速度（1.0×，等同原 2×），支持 0.25× ~ 4.0× 无级调节。 */
    var animationSpeed: Float
        get() = animationSpeedState
        set(value) {
            if (animationSpeedState != value) {
                animationSpeedState = value
                requestInvalidate()
            }
        }

    @Volatile
    private var cdRotationSpeedState: Float = 1f

    /** CD 内盘旋转速度倍率：与 [animationSpeed] 分开设置（0.25× ~ 4.0× 无级调节）。 */
    var cdRotationSpeed: Float
        get() = cdRotationSpeedState
        set(value) {
            if (cdRotationSpeedState != value) {
                cdRotationSpeedState = value
                requestInvalidate()
            }
        }

    @Volatile
    private var breathingAmplitudeState: Float = 1.0f

    /** CD 呼吸跃动幅度倍率：0f = 关闭，1.0f = 默认（较旧版增强 2.4×），最高 3.0f。 */
    var breathingAmplitude: Float
        get() = breathingAmplitudeState
        set(value) {
            val clamped = if (value.isFinite()) value.coerceIn(0f, 3.0f) else 1.0f
            if (kotlin.math.abs(breathingAmplitudeState - clamped) > 0.0005f) {
                breathingAmplitudeState = clamped
                requestInvalidate()
            }
        }

    @Volatile
    private var trackLoopEnabledState: Boolean = true

    /** 资料库歌曲行滚动边界：true = 首尾循环，false = 滑到底/顶停住。 */
    var trackLoopEnabled: Boolean
        get() = trackLoopEnabledState
        set(value) {
            var changed = false
            synchronized(lock) {
                if (trackLoopEnabledState != value) {
                    trackLoopEnabledState = value
                    if (!value) {
                        reanchorColumnsForClampedLocked()
                    }
                    changed = true
                }
            }
            if (changed) requestInvalidate()
        }

    /** 立即把镜头与轨道对齐到当前选中 CD，便于跨页点击播放时直接弹出 CD 进入详情。 */
    fun snapCameraToSelection() {
        synchronized(lock) {
            momentum = null
            returning.clear()
            actorReturnY = null
            columnCamera.reset((actorLane - 2) * LANE_PITCH.toDouble())
            rail.reset(-2.17 - (actorRow - 15.5) * ROW_PITCH.toDouble() - OVERVIEW_RAIL_SHIFT_Z * overview)
            shoulder.reset(actorRow.toDouble())
            laneFocus.reset(actorLane.toDouble())
            if (detail < 0.1) actorLift.reset(PREVIEW_LIFT)
        }
        requestInvalidate()
    }

    // ------------------------------------------------------------------
    // 按需渲染：失效通知 + 「是否还需要下一帧」
    // ------------------------------------------------------------------

    /**
     * 请求重绘的回调（视图注册为 GLSurfaceView.requestRender()）。
     * 可能在任意线程被调用，回调自身必须线程安全；这里保证不抛异常、不阻塞。
     */
    @Volatile
    var onInvalidate: (() -> Unit)? = null

    /** 触发一次重绘；回调异常一律吞掉，避免把调用方（宿主线程）带崩。 */
    private fun requestInvalidate() {
        val callback = onInvalidate ?: return
        runCatching { callback() }
    }

    /**
     * 当前场景是否还需要继续渲染。
     *
     * 只有「非环境」动画在跑时才为真：镜头 / 主体弹簧、拖拽、惯性、详情过渡、
     * 唱片自转、开屏时间轴、脉冲、扫描衰减、主题波、解密时间轴。
     * 呼吸（[breathingPhase] / [idleGain]）与 [scanTime] 这类「没交互也在动」的环境效果不计入，
     * 它们在静止时会被原地冻结（见 [advanceLocked]）。
     */
    fun needsFrame(): Boolean = synchronized(lock) { sceneActiveLocked() }

    // ------------------------------------------------------------------
    // 可变分辨率（动态分辨率）：参考上游 MotionResolution
    // ------------------------------------------------------------------

    private var dynamicResolutionEnabled: Boolean = true
    private val motionResolution = MotionResolution()
    private var playbackScrollRequested = false

    /** 开关「可变分辨率」；切换时清空档位，下一帧按新设置渲染。 */
    fun setDynamicResolution(enabled: Boolean) {
        var changed = false
        synchronized(lock) {
            if (dynamicResolutionEnabled != enabled) {
                dynamicResolutionEnabled = enabled
                motionResolution.reset()
                playbackScrollRequested = false
                changed = true
            }
        }
        if (changed) requestInvalidate()
    }

    /** 浏览手势开始（触摸按下 / 滚轮开始）：重置滑动速度窗口。 */
    fun beginArchiveScroll(nowMs: Long = nowMs()) {
        synchronized(lock) { beginArchiveScrollLocked(nowMs) }
    }

    private fun beginArchiveScrollLocked(nowMs: Long = nowMs()) {
        if (dynamicResolutionEnabled) motionResolution.beginScroll(nowMs)
    }

    /** 记录浏览位移（单位：滑过的曲目或架位数）；达到中速阈值时降到低档。 */
    fun recordArchiveScroll(travel: Double, nowMs: Long = nowMs()) {
        var lowered = false
        synchronized(lock) {
            recordArchiveScrollLocked(travel, nowMs)
            lowered = motionResolution.low()
        }
        if (lowered) requestInvalidate()
    }

    private fun recordArchiveScrollLocked(travel: Double, nowMs: Long) {
        if (dynamicResolutionEnabled && !targetDetailMode && !bootActive) {
            motionResolution.scroll(travel, nowMs)
        }
    }

    /** 播放自动跟随滚动（切歌 / 自动对齐）下一次采样直接使用低档。 */
    fun requestArchivePlaybackScroll() {
        var queued = false
        synchronized(lock) {
            if (dynamicResolutionEnabled && columns.isNotEmpty()) {
                playbackScrollRequested = true
                queued = true
            }
        }
        if (queued) requestInvalidate()
    }

    /** 当前帧是否使用可变分辨率低档。 */
    val motionRenderLow: Boolean
        get() = synchronized(lock) { motionResolution.low() && !bootActive }

    /** 开屏时间轴（秒）：[startBoot] 归零，随场景帧推进，到 [bootDuration] 自动结束。 */
    @Volatile
    var bootElapsed: Double = 0.0
        private set

    /** 当前开屏动画总时长（秒）：完整版 21.92 秒，简短版 3.28 秒。 */
    @Volatile
    var bootDuration: Double = FullBootTimeline.DURATION
        private set

    /** 当前开屏动画放行 3D 场景渐入的时刻（秒）。 */
    @Volatile
    var bootRevealStart: Double = FullBootTimeline.REVEAL_START
        private set

    /** 是否处于开屏动画。 */
    @Volatile
    var bootActive: Boolean = false
        private set

    /** 拖拽或惯性滚动使选中格位变化：（栏 key，栏内曲目序号）。 */
    var onCellChanged: ((String, Int) -> Unit)? = null

    /** 单击某个 CD（未发生拖拽）：（栏 key，栏内曲目序号）。 */
    var onCellTapped: ((String, Int) -> Unit)? = null

    private class Column(
        val id: Int,
        val key: String,
        val title: String,
        val count: Int,
        /** 曲目 0 所在的绝对行；曲目序号 = wrap(row - firstRow, count)。 */
        var firstRow: Int,
        /** 该栏记住的焦点行。 */
        var focusRow: Int,
        val isAlbum: Boolean = false,
        val folder: Boolean = false,
    )

    /** SceneMotion::Spring：临界阻尼弹簧。 */
    private class Spring(var value: Double = 0.0, var velocity: Double = 0.0) {
        fun damp(target: Double, rate: Double, seconds: Double) {
            val delta = value - target
            val impulse = velocity + rate * delta
            val decay = exp(-rate * seconds)
            value = target + (delta + impulse * seconds) * decay
            velocity = (velocity - rate * impulse * seconds) * decay
        }

        fun reset(value: Double) {
            this.value = value
            velocity = 0.0
        }
    }

    private enum class MomentumPhase { Coasting, Snapping, Idle }

    /** SceneMotion::ArchiveMomentum：单轴惯性滑行 + 格位吸附。 */
    private class AxisMomentum(value: Double, velocity: Double) {
        val motion = Spring(value, velocity)
        var phase = if (abs(velocity) >= COAST_MIN_VELOCITY) MomentumPhase.Coasting else MomentumPhase.Snapping
        var target = floor(value + 0.5)

        fun step(seconds: Double, coasting: Boolean) {
            if (coasting) {
                val decay = exp(-FRICTION * seconds)
                motion.value += motion.velocity * (1.0 - decay) / FRICTION
                motion.velocity *= decay
                if (abs(motion.velocity) < COAST_END_VELOCITY) {
                    target = floor(motion.value + motion.velocity / FRICTION + 0.5)
                    phase = MomentumPhase.Snapping
                }
            } else if (phase == MomentumPhase.Snapping) {
                motion.damp(target, RATE_SNAP, seconds)
                if (abs(motion.value - target) < CONVERGED && abs(motion.velocity) < 0.005) {
                    motion.value = target
                    motion.velocity = 0.0
                    phase = MomentumPhase.Idle
                }
            }
        }
    }

    /** SceneMotion::ArchivePlaneMomentum：栏 + 行双轴。 */
    private class PlaneMomentum(lane: Double, row: Double, laneVelocity: Double, rowVelocity: Double) {
        val laneAxis = AxisMomentum(lane, laneVelocity)
        val rowAxis = AxisMomentum(row, rowVelocity)

        val phase: MomentumPhase
            get() = when {
                laneAxis.phase == MomentumPhase.Coasting || rowAxis.phase == MomentumPhase.Coasting ->
                    MomentumPhase.Coasting
                laneAxis.phase == MomentumPhase.Idle && rowAxis.phase == MomentumPhase.Idle ->
                    MomentumPhase.Idle
                else -> MomentumPhase.Snapping
            }

        fun step(seconds: Double) {
            val coasting = phase == MomentumPhase.Coasting
            laneAxis.step(seconds, coasting)
            rowAxis.step(seconds, coasting)
        }
    }

    private class DragSample(val timeMs: Long, val lane: Double, val row: Double)

    /** SceneMotion::ArchiveDrag：把屏幕位移同时逆投影到「栏 / 行」两条轨道。 */
    private class ArchiveDrag {
        var active = false
            private set
        var moved = false
            private set
        var valueLane = 0.0
            private set
        var valueRow = 0.0
            private set

        private var startX = 0f
        private var startY = 0f
        private var pointerX = 0f
        private var pointerY = 0f
        private var motionDirX = 0f
        private var motionDirY = 0f
        private var inverseLaneX = 0f
        private var inverseLaneY = 0f
        private var inverseRowX = 0f
        private var inverseRowY = 0f
        private var inverseValid = false
        private var lastMotionMs = Long.MIN_VALUE / 2
        private val samples = ArrayDeque<DragSample>()

        fun start(x: Float, y: Float, laneX: Float, laneY: Float, rowX: Float, rowY: Float, timeMs: Long) {
            active = false
            moved = false
            startX = x
            startY = y
            pointerX = x
            pointerY = y
            motionDirX = 0f
            motionDirY = 0f
            valueLane = 0.0
            valueRow = 0.0
            lastMotionMs = Long.MIN_VALUE / 2
            samples.clear()
            samples.add(DragSample(timeMs, 0.0, 0.0))
            val determinant = laneX * rowY - rowX * laneY
            val area = hypot(laneX, laneY) * hypot(rowX, rowY)
            inverseValid = area.isFinite() && area > 0f && abs(determinant) > area * 0.001f
            if (inverseValid) {
                inverseLaneX = rowY / determinant
                inverseLaneY = -rowX / determinant
                inverseRowX = -laneY / determinant
                inverseRowY = laneX / determinant
            }
        }

        fun move(x: Float, y: Float, timeMs: Long) {
            val dx = x - startX
            val dy = y - startY
            val distance = hypot(dx, dy)
            if (distance > TAP_SLOP_PX) moved = true
            if (!inverseValid || (!active && distance < DRAG_START_PX)) return
            active = true
            val nextLane = dx * inverseLaneX + dy * inverseLaneY
            val nextRow = dx * inverseRowX + dy * inverseRowY
            val previous = samples.lastOrNull()
            if (previous != null) {
                val deltaX = x - pointerX
                val deltaY = y - pointerY
                if (hypot(deltaX, deltaY) > 1e-9f) {
                    lastMotionMs = timeMs
                    if (deltaX * motionDirX + deltaY * motionDirY < 0f) {
                        samples.clear()
                        samples.add(previous)
                    }
                    motionDirX = deltaX
                    motionDirY = deltaY
                }
            }
            pointerX = x
            pointerY = y
            valueLane = nextLane.toDouble()
            valueRow = nextRow.toDouble()
            if (samples.lastOrNull()?.timeMs == timeMs) samples.removeLast()
            samples.add(DragSample(timeMs, valueLane, valueRow))
            while (samples.isNotEmpty() && timeMs - samples.first().timeMs > VELOCITY_WINDOW_MS) {
                samples.removeFirst()
            }
            while (samples.size > 32) samples.removeFirst()
        }

        fun releaseVelocity(nowMs: Long, reduced: Boolean): Pair<Double, Double> {
            if (reduced || samples.isEmpty() || nowMs - lastMotionMs > RELEASE_IDLE_MS) return 0.0 to 0.0
            val first = samples.first()
            val last = samples.last()
            if (last.timeMs - first.timeMs < 8L) return 0.0 to 0.0
            val scale = 1000.0 / (last.timeMs - first.timeMs)
            return (last.lane - first.lane) * scale to (last.row - first.row) * scale
        }

        fun stop() {
            active = false
        }
    }

    private class Pulse(val cell: CellCoord, val time: Double)

    /** 归位卡片：换格时旧主体的副本，按 lift / rotation 收敛后并回实例化架位。 */
    private class ReturningActor(
        val id: Int,
        val cell: CellCoord,
        val lift: Spring,
        var rotationY: Double,
        var returnY: Double?,
        var clarity: Double,
        val returningFromDetail: Boolean,
        var age: Double = 0.0,
        var position: Vec3 = Vec3(0f, 0f, 0f),
        var model: Mat4 = Mat4.identity(),
    )

    /** SceneMotion::ThemeWave：逐格续接的主题波。 */
    private class ThemeWave {
        var target = 1.0
            private set
        private var start = -10.0
        private var originLane = 0
        private var originRow = FIRST_ROW
        private var backgroundFrom = 1.0
        private val from = HashMap<Long, Double>()
        private val latest = HashMap<Long, Double>()

        fun set(dark: Boolean, time: Double, lane: Int, row: Int, immediate: Boolean = false) {
            val next = if (dark) 1.0 else 0.0
            if (next == target && !immediate) return
            backgroundFrom = if (immediate) next else background(time)
            from.clear()
            if (!immediate) from.putAll(latest)
            target = next
            start = if (immediate) time - 10.0 else time
            originLane = lane
            originRow = row
        }

        fun settled(time: Double): Boolean = time - start >= MAX_THEME_CELL_DELAY + THEME_CELL_BLEND

        fun background(time: Double): Double =
            backgroundFrom + (target - backgroundFrom) * ease((time - start) / THEME_BACKGROUND_BLEND)

        fun beginFrame() {
            latest.clear()
        }

        fun sample(lane: Int, row: Int, time: Double): Double {
            if (settled(time)) return target
            val key = (lane.toLong() shl 32) or (row.toLong() and 0xFFFFFFFFL)
            val delay = min(MAX_THEME_CELL_DELAY, abs(row - originRow) * 0.034 + abs(lane - originLane) * 0.11)
            val fromValue = from[key] ?: backgroundFrom
            val value = fromValue + (target - fromValue) * ease((time - start - delay) / THEME_CELL_BLEND)
            latest[key] = value
            return value
        }
    }

    /** SceneMotion::Decryption：详情页封面的解密清晰度。 */
    private class Decryption {
        var clarity = 0.0
            private set
        private var active = false
        private var elapsed = -1.0
        private val maxElapsed = (DECRYPTION_END - DECRYPTION_START) / DECRYPTION_SPEED

        fun enter(alreadyClear: Boolean) {
            if (active) return
            active = true
            elapsed = if (alreadyClear) maxElapsed else -1.0
            if (alreadyClear) finish()
        }

        fun leave() {
            active = false
            elapsed = -1.0
        }

        fun select(next: Double = 0.0) {
            leave()
            clarity = next
        }

        private fun finish() {
            elapsed = maxElapsed
            clarity = 1.0
        }

        /**
         * 清晰度是否还在变化：解密时间轴在跑（[active] 且已放行），
         * 或退出详情后的清晰度衰减未结束。等待放行期间画面不变，不算「在动」。
         */
        val moving: Boolean
            get() = if (active) {
                elapsed >= 0.0 && elapsed < maxElapsed - 1e-9
            } else {
                clarity > 0.0005
            }

        fun update(seconds: Double, ready: Boolean, reduced: Boolean) {
            if (!active) {
                clarity = if (reduced) 0.0 else clarity * exp(-max(0.0, seconds) * RATE_CLARITY_DECAY)
                if (clarity < 0.0001) clarity = 0.0
                return
            }
            if (reduced) {
                finish()
                return
            }
            if (elapsed < 0.0) {
                if (ready) elapsed = 0.0
            } else {
                elapsed = min(elapsed + max(0.0, seconds), maxElapsed)
            }
            if (elapsed >= 0.0) {
                val time = DECRYPTION_START + elapsed * DECRYPTION_SPEED
                val sampled = track(REVEAL_CURVE, time, true)
                clarity = when {
                    sampled > clarity -> sampled
                    time >= DECRYPTION_END -> 1.0
                    else -> clarity * exp(-max(0.0, seconds) * RATE_CLARITY_DECAY)
                }
            }
        }
    }

    private val lock = Any()
    private val columns = LinkedHashMap<String, Column>()
    private var rackMatricesScratch = FloatArray(128 * 16)
    private var rackStatesScratch = FloatArray(128 * 4)
    private var nextColumnId = 1
    private var nextActorId = 3
    private var activeKey: String = ""

    // 主体格位：绝对坐标，栏按栏数循环、行按曲目数循环
    private var actorLane = 0
    private var actorRow = FIRST_ROW

    private val columnCamera = Spring((0 - 2) * LANE_PITCH.toDouble())
    private val rail = Spring(-2.17 - (FIRST_ROW - 15.5) * ROW_PITCH.toDouble())
    private val shoulder = Spring(FIRST_ROW.toDouble())
    private val laneFocus = Spring(0.0)
    private val actorLift = Spring()
    private var actorRotation = 0.0
    private var targetRotation = 0.0
    private var actorReturnY: Double? = null
    private var actorQuality = 0.0
    private var actorClarity = 0.0
    private var detailModeApplied = false

    private var reveal = 0.0
    private var detail = 0.0
    private var scanTime = 22.0
    private var scanBlend = 1.0
    private var lastInteraction = 0.0
    private var idleGain = 0.0
    private var pulseGain = 1.0
    private var breathingPhase = 0.0
    private var clearance = 0.0
    private var canInspect = false
    private var simTimeSec = 0.0
    private var lastTimeNs = 0L
    private var discAngle = 0f

    /** 相机（眼位 / 注视点 / 视场角）是否已经收敛到目标。 */
    private var cameraSettled = false

    private val themeWave = ThemeWave()
    private val decryption = Decryption()
    private val pulses = ArrayList<Pulse>()
    private val returning = ArrayList<ReturningActor>()
    private val laneLifts = HashMap<Int, Double>()
    private val fieldCache = HashMap<Long, Double>()
    private var focusReturning: ReturningActor? = null

    private var trackX = columnCamera.value
    private var trackZ = 0.0
    private var entryZ = -ENTRY_DEPTH
    private var actorBaseY = -4.6

    private var eye = Vec3(-62.26f, 35.98f, 43.28f)
    private var aim = Vec3(-0.5f, 1.1f, 0.4f)
    private var fovDeg = 6.15f
    private var fogFar = 47.0

    private var lastProjection: Mat4 = Mat4.identity()
    private var lastView: Mat4 = Mat4.identity()
    private var lastEye: Vec3 = eye
    private var lastActorPos: Vec3 = Vec3(0f, -4.6f, -2.17f)
    private var lastActorModel: Mat4 = Mat4.identity()

    /** 详情过渡的 0..1 视觉进度（与相机 detailProgress 同一曲线）：供 Compose HUD 同步淡入淡出。 */
    @Volatile
    var detailVisualProgress: Float = 0f
        private set

    /** 俯瞰（选择专辑）过渡进度，供 HUD 使用。 */
    @Volatile
    var overviewVisualProgress: Float = 0f
        private set

    /** 长按场景打开俯瞰时通知宿主同步 Compose 状态。 */
    var onOverviewOpened: (() -> Unit)? = null

    /** 长按 3D 场景触发「切换专辑」：宿主接管后加载具体歌单列表，而不是直接展开栏位俯瞰。 */
    var onOverviewHold: (() -> Unit)? = null

    /** 俯瞰态单击已选中的 3D 排位时触发：宿主可直接确认进入该歌单/专辑。 */
    var onOverviewTappedSelected: (() -> Unit)? = null

    /** 详情态在 3D 唱片区域垂直上滑时触发：宿主据此打开歌词页。 */
    @Volatile
    var onDetailSwipeUp: (() -> Unit)? = null

    private var overviewTarget = false
    private var overview = 0.0
    private var overviewPlaylists = true
    private var overviewAlbums = true
    private var overviewOrder: List<Column> = emptyList()
    private var overviewIndex = 0
    /** 非空时俯瞰展示的是外部传入的临时集合（收藏歌单/专辑目录），不改动资料库栏位。 */
    private var overviewTempColumns: LinkedHashMap<String, Column>? = null
    private var overviewCanonicalKeys: List<String> = emptyList()
    private var overviewOriginColumnKey: String? = null
    private var overviewOriginLane = 0
    private var overviewOriginRow = 0
    private var overviewOpenedPending = false
    private var overviewHoldPending = false
    private var overviewDragActive = false
    private var overviewMoved = false
    private var overviewDownX = 0f
    private var overviewDownY = 0f
    private var overviewLastX = 0f
    private var overviewLastY = 0f
    private var overviewDragIndex = 0.0
    private val overviewDragSamples = ArrayDeque<Pair<Long, Double>>()
    private var overviewLastMotionMs = Long.MIN_VALUE / 2
    private var overviewLastTravelDir = 0f
    private var pressDownTimeMs = 0L
    private var lastWidth = 1
    private var lastHeight = 1
    private val drawnCells = ArrayList<CellCoord>()
    private val drawnMatrices = ArrayList<Mat4>()

    private class OverviewHitQuad(
        val model: Mat4,
        val inverseModel: Mat4,
        val lane: Int,
        val minU: Float,
        val maxU: Float,
        val minV: Float,
        val maxV: Float,
    )

    private val overviewHitQuads = ArrayList<OverviewHitQuad>()

    // 手势状态（NativeSceneInput）
    private var captured = false
    private var browsing = false
    private var inspecting = false
    private var detailSwipeActive = false
    private var detailSwipeTriggered = false
    private var holding = false
    private var moved = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var startTrackLane = 0.0
    private var startTrackRow = 0.0
    private var dragTrackActive = false
    private var dragTrackLane = 0.0
    private var dragTrackRow = 0.0
    private val drag = ArchiveDrag()
    private var momentum: PlaneMomentum? = null
    private var pendingCellChange: Pair<String, Int>? = null
    /** 上一帧 advance 之前的轨道位置，供可变分辨率判定相机是否仍在移动。 */
    private var prevFrameColumn = 0.0
    private var prevFrameRail = 0.0

    // ------------------------------------------------------------------
    // 栏位（歌单）管理
    // ------------------------------------------------------------------

    /** 当前栏曲目数（兼容旧调用；新增栏请用 [syncColumns]）。 */
    var trackCount: Int
        get() = synchronized(lock) { activeColumnLocked()?.count ?: 1 }
        set(value) {
            synchronized(lock) {
                val count = max(1, value)
                val column = activeColumnLocked() ?: Column(
                    nextColumnId++,
                    "default",
                    "默认歌单",
                    count,
                    actorRow,
                    actorRow,
                ).also {
                    columns[it.key] = it
                    activeKey = it.key
                }
                val selected = wrapIndex(actorRow - column.firstRow, count)
                columns[column.key] = Column(column.id, column.key, column.title, count, actorRow - selected, actorRow)
            }
            requestInvalidate()
        }

    val selectedTrackIndex: Int
        get() = synchronized(lock) { selectedIndexLocked() }

    val activeColumnKey: String
        get() = synchronized(lock) { activeKey }

    val columnCount: Int
        get() = synchronized(lock) { columns.size }

    /** 是否正在单指拖拽（越过拖拽阈值）。 */
    val isDragging: Boolean
        get() = synchronized(lock) { drag.active }

    /** 是否处于用户滚动中（按住浏览或惯性滑行）；期间外部不应强制对齐选中格位。 */
    val isUserScrolling: Boolean
        get() = synchronized(lock) { holding || momentum != null }

    fun columnKeys(): List<String> = synchronized(lock) { columns.keys.toList() }

    /** 某栏某曲目的封面纹理键；栏不存在时返回 -1。 */
    fun coverId(columnKey: String, trackIndex: Int): Int = synchronized(lock) {
        val column = columns[columnKey] ?: overviewTempColumns?.get(columnKey)
            ?: return@synchronized -1
        coverIdOf(column, trackIndex)
    }

    /**
     * 同步栏位表并指定当前栏。栏 id 稳定（封面纹理键不随栏序变化），新栏追加到末尾；
     * 当前栏变化时选中 CD 移到新栏（取离当前栏最近的循环副本），行取该栏记住的焦点。
     */
    fun syncColumns(specs: List<SceneColumnSpec>, activeColumnKey: String) {
        synchronized(lock) {
            val wanted = specs.filter { it.trackCount > 0 }
            val keep = wanted.map { it.key }.toSet()
            val previous = HashMap(columns)
            columns.keys.retainAll { it in keep }
            val rebuilt = LinkedHashMap<String, Column>()
            for (spec in wanted) {
                val count = max(1, spec.trackCount)
                val existing = previous[spec.key]
                rebuilt[spec.key] = if (existing == null) {
                    Column(nextColumnId++, spec.key, spec.title, count, actorRow, actorRow, spec.isAlbum, spec.folder)
                } else {
                    // 曲目数变化：记住的格位不动，重新锚定 firstRow
                    val selected = if (trackLoopEnabledState) {
                        wrapIndex(existing.focusRow - existing.firstRow, count)
                    } else {
                        (existing.focusRow - existing.firstRow).coerceIn(0, count - 1)
                    }
                    Column(existing.id, spec.key, spec.title, count, existing.focusRow - selected, existing.focusRow, spec.isAlbum, spec.folder)
                }
            }
            columns.clear()
            columns.putAll(rebuilt)
            if (columns.isEmpty()) {
                activeKey = ""
                actorLane = 0
                actorRow = FIRST_ROW
                momentum = null
                returning.clear()
                pulses.clear()
                if (overviewTarget) {
                    overviewOrder = emptyList()
                    overviewIndex = 0
                }
                return@synchronized
            }
            if (overviewTarget) {
                // 俯瞰预览中栏位数据刷新：只重建筛选顺序，不把镜头和选中拉回 Compose 当前栏。
                val selectedKey = overviewSelectedColumnLocked()?.key ?: overviewOriginColumnKey
                overviewOrder = rebuildOverviewOrderLocked()
                if (overviewOrder.isEmpty()) {
                    overviewIndex = 0
                } else {
                    val found = overviewOrder.indexOfFirst { it.key == selectedKey }
                    overviewIndex = if (found >= 0) {
                        nearestCopy(found, overviewIndex.toDouble(), overviewOrder.size)
                    } else {
                        0
                    }
                    val chosen = overviewOrder[wrapIndex(overviewIndex, overviewOrder.size)]
                    activeKey = chosen.key
                    chosen.focusRow = actorRow
                }
                return@synchronized
            }
            val target = columns[activeColumnKey] ?: columns.values.first()
            if (target.key != activeKey) {
                val previousExisted = previous.containsKey(activeKey)
                val fresh = previous[target.key] == null
                val gestureScrolling = drag.active || holding || momentum != null || dragTrackActive
                val lane = nearestCopy(laneIndexLocked(target.key), actorLane.toDouble(), columns.size)
                val row = if (trackLoopEnabledState) {
                    nearestCopy(target.focusRow, actorRow.toDouble(), target.count)
                } else {
                    val sel = (target.focusRow - target.firstRow).coerceIn(0, target.count - 1)
                    target.firstRow = actorRow - sel
                    target.focusRow = actorRow
                    actorRow
                }
                momentum = null
                dragTrackActive = false
                // 集合切换：手机竖屏直接降到低档，横屏 / 平板沿用上限档直到停稳。
                // 拖动跨栏时由滑动速度判据接管，不覆盖正在低档渲染的浏览手势。
                if (dynamicResolutionEnabled && previousExisted && !bootActive &&
                    !targetDetailMode && !gestureScrolling
                ) {
                    val phone = lastWidth < lastHeight
                    motionResolution.beginCollectionTransition(phone)
                }
                selectCellLocked(CellCoord(lane, row), notify = false)
                if (fresh) {
                    // 新出现的栏：镜头直接落到该栏，不横向滑入
                    columnCamera.reset((lane - 2) * LANE_PITCH.toDouble())
                }
            } else if (columnAtLaneLocked(actorLane)?.key != target.key) {
                // activeKey 未变但栏位增删/重排导致 actorLane 漂移：重新对齐到目标栏，避免渲染他栏封面与标签。
                val gestureScrolling = drag.active || holding || momentum != null || dragTrackActive
                val lane = nearestCopy(laneIndexLocked(target.key), actorLane.toDouble(), columns.size)
                val row = if (trackLoopEnabledState) {
                    nearestCopy(target.focusRow, actorRow.toDouble(), target.count)
                } else {
                    val sel = (target.focusRow - target.firstRow).coerceIn(0, target.count - 1)
                    target.firstRow = actorRow - sel
                    target.focusRow = actorRow
                    actorRow
                }
                if (!gestureScrolling) {
                    momentum = null
                    dragTrackActive = false
                    selectCellLocked(CellCoord(lane, row), notify = false)
                    columnCamera.reset((lane - 2) * LANE_PITCH.toDouble())
                } else {
                    actorLane = lane
                    actorRow = row
                    target.focusRow = row
                }
            }
        }
        requestInvalidate()
    }

    /** 在当前栏内选中曲目（不触发回调）。 */
    fun selectTrack(index: Int) {
        synchronized(lock) {
            val column = activeColumnLocked() ?: return@synchronized
            val row = if (trackLoopEnabledState) {
                val clamped = wrapIndex(index, column.count)
                nearestCopy(column.firstRow + clamped, actorRow.toDouble(), column.count)
            } else {
                val clamped = index.coerceIn(0, column.count - 1)
                column.firstRow + clamped
            }
            selectCellLocked(CellCoord(actorLane, row), notify = false)
        }
        requestInvalidate()
    }

    /** 在当前栏内步进曲目并回调（2D 列表滚动步进用）。 */
    fun stepTrack(delta: Int) {
        var event: Pair<String, Int>? = null
        synchronized(lock) {
            val column = activeColumnLocked() ?: return@synchronized
            val current = selectedIndexLocked()
            val next = if (trackLoopEnabledState) {
                wrapIndex(current + delta, column.count)
            } else {
                (current + delta).coerceIn(0, column.count - 1)
            }
            if (!trackLoopEnabledState && next == current) return@synchronized
            if (delta != 0) recordArchiveScrollLocked(delta.toDouble(), nowMs())
            val row = if (trackLoopEnabledState) {
                nearestCopy(column.firstRow + next, actorRow.toDouble(), column.count)
            } else {
                column.firstRow + next
            }
            selectCellLocked(CellCoord(actorLane, row), notify = false)
            event = activeKey to next
        }
        event?.let { onCellChanged?.invoke(it.first, it.second) }
        requestInvalidate()
    }

    // ------------------------------------------------------------------
    // 「选择专辑」俯瞰（原项目 archiveOverview）
    // ------------------------------------------------------------------

    val overviewActive: Boolean
        get() = synchronized(lock) { overviewTarget }

    private fun rebuildOverviewOrderLocked(): List<Column> {
        val temp = overviewTempColumns
        val source = temp?.values ?: columns.values
        // 资料库栏里的「我的歌单 / 收藏专辑」等目录栏不参与选择，只选具体歌单/专辑。
        return source.filter { column ->
            (temp != null || !column.folder) &&
                if (column.isAlbum) overviewAlbums else overviewPlaylists
        }
    }

    private fun overviewSelectedColumnLocked(): Column? {
        val n = overviewOrder.size
        if (n == 0) return null
        return overviewOrder[wrapIndex(overviewIndex, n)]
    }

    private fun overviewColumnAtLaneLocked(lane: Int): Column? {
        val n = overviewOrder.size
        if (n == 0) return null
        return overviewOrder[wrapIndex(overviewIndex + (lane - actorLane), n)]
    }

    private fun openOverviewLocked(): Boolean {
        if (columns.isEmpty() || targetDetailMode || bootActive) return false
        resetPointerLocked()
        momentum = null
        overviewPlaylists = true
        overviewAlbums = true
        overviewTempColumns = null
        overviewCanonicalKeys = columns.keys.toList()
        overviewOriginColumnKey = activeColumnLocked()?.key
        overviewOriginLane = actorLane
        overviewOriginRow = actorRow
        overviewTarget = true
        overviewOrder = rebuildOverviewOrderLocked()
        if (overviewOrder.isEmpty()) {
            overviewTarget = false
            overviewOrder = emptyList()
            overviewCanonicalKeys = emptyList()
            return false
        }
        val selectedKey = activeColumnLocked()?.key
        val found = overviewOrder.indexOfFirst { it.key == selectedKey }
        overviewIndex = if (found >= 0) found else 0
        if (overviewOrder.isNotEmpty()) {
            val column = overviewOrder[wrapIndex(overviewIndex, overviewOrder.size)]
            activeKey = column.key
            column.focusRow = actorRow
        }
        overviewDragActive = false
        overviewMoved = false
        lastInteraction = simTimeSec
        overviewOpenedPending = true
        return true
    }

    fun openOverview(): Boolean {
        val changed = synchronized(lock) {
            val opened = openOverviewLocked()
            if (opened) overviewOpenedPending = false
            opened
        }
        if (changed) requestInvalidate()
        return changed
    }

    /**
     * 用一组外部集合（收藏歌单 / 专辑目录）打开「选择专辑」俯瞰。
     * 临时栏位独立于资料库的固定栏：取消或确认后恢复资料库原有选中状态。
     */
    fun openDatasetOverview(specs: List<SceneColumnSpec>, initialKey: String? = null): Boolean {
        if (specs.isEmpty()) return false
        var opened = false
        synchronized(lock) {
            if (targetDetailMode || bootActive) return@synchronized
            resetPointerLocked()
            momentum = null
            overviewPlaylists = true
            overviewAlbums = true
            overviewOriginColumnKey = activeColumnLocked()?.key
            overviewOriginLane = actorLane
            overviewOriginRow = actorRow
            val map = LinkedHashMap<String, Column>()
            for (spec in specs) {
                val count = spec.trackCount.coerceAtLeast(1)
                map[spec.key] = Column(
                    nextColumnId++,
                    spec.key,
                    spec.title,
                    count,
                    FIRST_ROW,
                    FIRST_ROW,
                    spec.isAlbum,
                )
            }
            overviewTempColumns = map
            overviewCanonicalKeys = map.keys.toList()
            overviewTarget = true
            overviewOrder = rebuildOverviewOrderLocked()
            val chosen = initialKey?.let { map[it] } ?: overviewOrder.firstOrNull() ?: map.values.first()
            overviewIndex = overviewOrder.indexOfFirst { it.key == chosen.key }.let { if (it < 0) 0 else it }
            actorRow = FIRST_ROW
            actorLane = 0
            activeKey = chosen.key
            chosen.focusRow = actorRow
            returning.clear()
            pulses.clear()
            pulseLocked(CellCoord(actorLane, actorRow))
            overviewDragActive = false
            overviewMoved = false
            lastInteraction = simTimeSec
            overviewOpenedPending = false
            opened = true
        }
        if (opened) requestInvalidate()
        return opened
    }

    fun overviewSelectedKey(): String? = synchronized(lock) {
        if (overviewTarget) overviewSelectedColumnLocked()?.key else null
    }

    fun cancelOverview() {
        synchronized(lock) {
            if (!overviewTarget && overview <= 0.0005) return
            val originKey = overviewOriginColumnKey
            overviewTarget = false
            overviewOrder = emptyList()
            overviewTempColumns = null
            overviewCanonicalKeys = emptyList()
            overviewDragActive = false
            resetPointerLocked()
            val originColumn = originKey?.let { columns[it] } ?: activeColumnLocked()
            if (originColumn != null && columns.isNotEmpty()) {
                val laneIndex = columns.keys.indexOf(originColumn.key).coerceAtLeast(0)
                val lane = nearestCopy(laneIndex, overviewOriginLane.toDouble(), columns.size)
                val row = nearestCopy(overviewOriginRow, actorRow.toDouble(), originColumn.count)
                selectCellLocked(CellCoord(lane, row), notify = false)
                activeKey = originColumn.key
                originColumn.focusRow = row
            }
            lastInteraction = simTimeSec
        }
        requestInvalidate()
    }

    fun confirmOverview(): OverviewConfirm? {
        var result: OverviewConfirm? = null
        synchronized(lock) {
            if (!overviewTarget) return null
            val column = overviewSelectedColumnLocked()
            if (column != null) {
                val trackIndex = wrapIndex(actorRow - column.firstRow, column.count)
                result = OverviewConfirm(column.key, trackIndex)
            }
            val wasTemp = overviewTempColumns != null
            overviewTarget = false
            overviewOrder = emptyList()
            overviewTempColumns = null
            overviewCanonicalKeys = emptyList()
            overviewDragActive = false
            resetPointerLocked()
            if (columns.isNotEmpty()) {
                val restoreColumn = if (wasTemp) {
                    overviewOriginColumnKey?.let { columns[it] } ?: activeColumnLocked()
                } else {
                    columns[column?.key] ?: activeColumnLocked()
                }
                if (restoreColumn != null) {
                    val laneIndex = columns.keys.indexOf(restoreColumn.key).coerceAtLeast(0)
                    if (wasTemp) {
                        val lane = nearestCopy(laneIndex, overviewOriginLane.toDouble(), columns.size)
                        val row = nearestCopy(overviewOriginRow, actorRow.toDouble(), restoreColumn.count)
                        selectCellLocked(CellCoord(lane, row), notify = false)
                        activeKey = restoreColumn.key
                        restoreColumn.focusRow = row
                    } else {
                        val lane = nearestCopy(laneIndex, actorLane.toDouble(), columns.size)
                        selectCellLocked(CellCoord(lane, actorRow), notify = false)
                        activeKey = restoreColumn.key
                        restoreColumn.focusRow = actorRow
                    }
                }
            }
            lastInteraction = simTimeSec
        }
        requestInvalidate()
        return result
    }

    fun setOverviewFilter(playlists: Boolean, albums: Boolean) {
        if (!playlists && !albums) return
        var changed = false
        synchronized(lock) {
            if (!overviewTarget) return
            if (playlists == overviewPlaylists && albums == overviewAlbums) return
            val selectedKey = overviewSelectedColumnLocked()?.key ?: overviewOriginColumnKey
            overviewPlaylists = playlists
            overviewAlbums = albums
            overviewOrder = rebuildOverviewOrderLocked()
            if (overviewOrder.isEmpty()) {
                overviewIndex = 0
                overviewDragActive = false
            } else {
                val found = overviewOrder.indexOfFirst { it.key == selectedKey }
                overviewIndex = if (found >= 0) {
                    nearestCopy(found, overviewIndex.toDouble(), overviewOrder.size)
                } else {
                    0
                }
                val column = overviewOrder[wrapIndex(overviewIndex, overviewOrder.size)]
                val targetRow = nearestCopy(column.focusRow, actorRow.toDouble(), column.count)
                selectCellLocked(CellCoord(actorLane, targetRow), notify = false)
                activeKey = column.key
                column.focusRow = targetRow
            }
            lastInteraction = simTimeSec
            changed = true
        }
        if (changed) requestInvalidate()
    }

    private fun previewOverviewIndexLocked(index: Int) {
        val n = overviewOrder.size
        if (n <= 0) return
        val oldLane = actorLane
        val oldRow = actorRow
        val column = overviewOrder[wrapIndex(index, n)]
        val delta = index - overviewIndex
        overviewIndex = index
        val targetLane = oldLane + delta
        val targetRow = nearestCopy(column.focusRow, oldRow.toDouble(), column.count)
        if (targetLane == oldLane && targetRow == oldRow) {
            activeKey = column.key
            column.focusRow = oldRow
        } else {
            selectCellLocked(CellCoord(targetLane, targetRow), notify = false)
        }
        lastInteraction = simTimeSec
    }

    fun selectOverviewColumn(key: String) {
        synchronized(lock) {
            if (!overviewTarget || overviewOrder.isEmpty()) return
            val position = overviewOrder.indexOfFirst { it.key == key }
            if (position < 0) return
            val target = nearestCopy(position, overviewIndex.toDouble(), overviewOrder.size)
            previewOverviewIndexLocked(target)
        }
        requestInvalidate()
    }

    fun stepOverview(delta: Int) {
        if (delta == 0) return
        synchronized(lock) {
            if (!overviewTarget || overviewOrder.isEmpty()) return
            previewOverviewIndexLocked(overviewIndex + delta)
        }
        requestInvalidate()
    }

    /**
     * 俯瞰可见排位：始终铺满选中排上下各 4 排（对齐上游循环栏位）。
     * 收藏数少于 9 时按周期重复同一批歌单，避免屏幕大片区域没有可选的 CD 与歌单。
     */
    private fun overviewLaneBoundsLocked(): Pair<Int, Int> {
        if (overviewOrder.isEmpty()) return 0 to -1
        return -OVERVIEW_RACKS_PER_SIDE to OVERVIEW_RACKS_PER_SIDE
    }

    private fun overviewRackOffset(lane: Int, cameraLane: Double): Float {
        if (overview <= 0.0001) return 0f
        val reach = OVERVIEW_VISIBLE_HALF_LANES.toDouble()
        val relative = (lane - cameraLane).coerceIn(-reach, reach)
        return (relative * OVERVIEW_RACK_STEP * overview).toFloat()
    }

    private fun overviewDragBasisLocked(): FloatArray {
        val vp = lastProjection * lastView
        val cameraLane = columnCamera.value / LANE_PITCH + 2.0
        val centerLane = floor(cameraLane + 0.5).toInt()
        val baseY = -4.6 + fieldHeight(actorRow.toDouble(), centerLane.toDouble()) +
            (laneLifts[centerLane] ?: 0.0)
        val baseZ = (actorRow - 15.5) * ROW_PITCH + trackZ
        val from = vp.transformPoint(
            Vec3(
                ((centerLane - 2) * LANE_PITCH - trackX).toFloat(),
                (baseY + 1.85 + overviewRackOffset(centerLane, cameraLane)).toFloat(),
                baseZ.toFloat(),
            ),
        )
        val to = vp.transformPoint(
            Vec3(
                ((centerLane - 1) * LANE_PITCH - trackX).toFloat(),
                (baseY + 1.85 + overviewRackOffset(centerLane + 1, cameraLane)).toFloat(),
                baseZ.toFloat(),
            ),
        )
        val dx = (to.x - from.x) * lastWidth * 0.5f
        val dy = -(to.y - from.y) * lastHeight * 0.5f
        val length = hypot(dx, dy)
        if (length < 1f) return floatArrayOf(1f, 0f, max(1f, lastWidth / 6f))
        return floatArrayOf(dx / length, dy / length, length)
    }

    /** HUD 标签布局：把每一排的 3D 名称锚点投影成 NDC，交给 Compose 叠加文字与编号标尺。 */
    fun overviewUiState(): OverviewUiState? = synchronized(lock) {
        if (!overviewTarget) return@synchronized null
        val selected = overviewSelectedColumnLocked()
        val entries = ArrayList<OverviewLabelEntry>()
        var selectedX = 0.5f
        var selectedY = 0.5f
        var selectedFade = 0f
        if (overviewOrder.isNotEmpty() && overview > 0.001) {
            val vp = lastProjection * lastView
            val cameraLane = columnCamera.value / LANE_PITCH + 2.0
            val centerLane = floor(cameraLane + 0.5).toInt()
            val rowZ = ((actorRow - 15.5) * ROW_PITCH + trackZ).toFloat()
            for (offset in -OVERVIEW_VISIBLE_HALF_LANES..OVERVIEW_VISIBLE_HALF_LANES) {
                val lane = centerLane + offset
                val column = overviewColumnAtLaneLocked(lane) ?: continue
                val distance = abs(lane - cameraLane)
                val fade = 1f - smooth((distance - 2.35) / (3.5 - 2.35)).toFloat()
                if (fade <= 0.01f) continue
                val baseY = -4.6f + fieldHeight(actorRow.toDouble(), lane.toDouble()).toFloat() +
                    (laneLifts[lane] ?: 0.0).toFloat()
                val anchorZ = rowZ + (-5.8f + (OVERVIEW_RAIL_SHIFT_Z * overview).toFloat()) + 2.4f
                val world = Vec3(
                    ((lane - 2) * LANE_PITCH - trackX).toFloat() - 1.85f,
                    baseY + overviewRackOffset(lane, cameraLane) + 3.7f + 0.92f,
                    anchorZ,
                )
                val ndc = vp.transformPoint(world)
                val canonical = overviewCanonicalKeys.indexOf(column.key).let { if (it < 0) 0 else it + 1 }
                val isSelected = lane == actorLane
                entries += OverviewLabelEntry(
                    key = column.key,
                    title = column.title,
                    trackCount = column.count,
                    number = canonical,
                    isAlbum = column.isAlbum,
                    selected = isSelected,
                    lane = lane,
                    ndcX = ndc.x,
                    ndcY = ndc.y,
                    fade = fade,
                )
                if (isSelected) {
                    selectedX = ndc.x
                    selectedY = ndc.y
                    selectedFade = fade
                }
            }
            entries.sortBy { it.lane }
        }
        val listColumns = overviewOrder.map { column ->
            OverviewColumnInfo(
                key = column.key,
                title = column.title,
                trackCount = column.count,
                number = overviewCanonicalKeys.indexOf(column.key).let { if (it < 0) 0 else it + 1 },
                isAlbum = column.isAlbum,
                selected = column.key == selected?.key,
            )
        }
        OverviewUiState(
            playlists = overviewPlaylists,
            albums = overviewAlbums,
            selectedKey = selected?.key,
            selectedTitle = selected?.title.orEmpty(),
            selectedCount = selected?.count ?: 0,
            entries = entries,
            columns = listColumns,
            selectedNdcX = selectedX,
            selectedNdcY = selectedY,
            selectedFade = selectedFade,
        )
    }

    fun toggleTheme() {
        val next = !targetDarkTheme
        targetDarkTheme = next
        synchronized(lock) { themeWave.set(next, simTimeSec, actorLane, actorRow) }
    }

    fun setThemeDark(dark: Boolean, immediate: Boolean = false) {
        var changed = false
        synchronized(lock) {
            val applyImmediate = immediate || bootActive || simTimeSec <= 0.0001
            if (dark == targetDarkThemeState && (!applyImmediate || themeWave.settled(simTimeSec))) {
                return
            }
            targetDarkThemeState = dark
            themeWave.set(dark, simTimeSec, actorLane, actorRow, immediate = applyImmediate)
            changed = true
        }
        if (changed) requestInvalidate()
    }

    /**
     * 进入开屏动画：默认上游完整版（约 21.92 秒），可选简短圆圈扫描版（约 3.28 秒）。
     * 3D 场景冻结到 [bootRevealStart] 之后才按 archive 视角暖场渐入，开屏期间不重播 3D 扫描波
     * （scanTime / scanBlend 保持归档态默认值）。
     */
    fun startBoot(style: BootAnimationStyle = BootAnimationStyle.FULL) {
        synchronized(lock) {
            bootActive = true
            bootElapsed = 0.0
            bootDuration = if (style == BootAnimationStyle.FULL) FullBootTimeline.DURATION else BootTimeline.DURATION
            bootRevealStart = if (style == BootAnimationStyle.FULL) FullBootTimeline.REVEAL_START else BootTimeline.REVEAL_START
            if (!themeWave.settled(simTimeSec)) {
                themeWave.set(targetDarkThemeState, simTimeSec, actorLane, actorRow, immediate = true)
            }
            reveal = 0.0
            scanTime = 29.1
            scanBlend = 0.0
            decryption.select()
            actorLift.reset(0.0)
            momentum = null
            returning.clear()
            pulses.clear()
            motionResolution.reset()
            playbackScrollRequested = false
            lastInteraction = simTimeSec
        }
        requestInvalidate()
    }

    /** 「ENTER SYSTEM ↗」：跳过开屏，3D 场景立刻按 archive 视角渐入。 */
    fun skipBoot() {
        synchronized(lock) {
            if (!bootActive) return@synchronized
            bootActive = false
            bootElapsed = bootDuration
            if (!themeWave.settled(simTimeSec)) {
                themeWave.set(targetDarkThemeState, simTimeSec, actorLane, actorRow, immediate = true)
            }
        }
        requestInvalidate()
    }

    // ------------------------------------------------------------------
    // 触控：双轴自由拖拽 / 惯性 / 点击拾取 / 详情旋转检视
    // ------------------------------------------------------------------

    fun onPointerDown(x: Float, y: Float) {
        synchronized(lock) {
            if (overviewTarget && !bootActive && !targetDetailMode) {
                captured = true
                browsing = false
                inspecting = false
                holding = false
                momentum = null
                overviewDragActive = true
                overviewMoved = false
                overviewDownX = x
                overviewDownY = y
                overviewLastX = x
                overviewLastY = y
                val cameraLane = columnCamera.value / LANE_PITCH + 2.0
                overviewDragIndex = overviewIndex + (cameraLane - actorLane)
                overviewDragSamples.clear()
                overviewLastMotionMs = Long.MIN_VALUE / 2
                overviewLastTravelDir = 0f
                overviewDragSamples.add(nowMs() to overviewDragIndex)
                lastInteraction = simTimeSec
                requestInvalidate()
                return@synchronized
            }
            val allowDetailSwipe = targetDetailMode && !bootActive && !overviewTarget
            if (!canBrowseLocked() && !canInspect && !allowDetailSwipe) return@synchronized
            captured = true
            moved = momentum != null
            downX = x
            downY = y
            lastX = x
            lastY = y
            browsing = canBrowseLocked()
            pressDownTimeMs = nowMs()
            momentum = null
            if (browsing) {
                columnCamera.velocity = 0.0
                rail.velocity = 0.0
            }
            holding = browsing
            inspecting = !browsing && canInspect
            detailSwipeActive = allowDetailSwipe
            detailSwipeTriggered = false
            dragTrackActive = false
            if (browsing) beginArchiveScrollLocked()
            startTrackLane = columnCamera.value
            startTrackRow = rail.value
            val basis = dragProjectionLocked()
            drag.start(x, y, basis[0], basis[1], basis[2], basis[3], nowMs())
        }
        requestInvalidate()
    }

    fun onPointerMove(x: Float, y: Float) {
        var event: Pair<String, Int>? = null
        var swipeUpLyrics = false
        synchronized(lock) {
            if (!captured) return@synchronized
            if (overviewDragActive) {
                val dx = x - overviewLastX
                val dy = y - overviewLastY
                overviewLastX = x
                overviewLastY = y
                if (hypot(x - overviewDownX, y - overviewDownY) > TAP_SLOP_PX) overviewMoved = true
                if (overviewOrder.isNotEmpty()) {
                    val basis = overviewDragBasisLocked()
                    val travel = (dx * basis[0] + dy * basis[1]) / basis[2]
                    if (abs(travel) > 1e-6f) {
                        overviewDragIndex -= travel
                        val now = nowMs()
                        if (overviewLastTravelDir != 0f && travel * overviewLastTravelDir < 0f) {
                            val keep = overviewDragSamples.lastOrNull()
                            overviewDragSamples.clear()
                            if (keep != null) overviewDragSamples.add(keep)
                        }
                        overviewLastTravelDir = travel
                        overviewLastMotionMs = now
                        if (overviewDragSamples.lastOrNull()?.first == now) {
                            overviewDragSamples.removeLast()
                        }
                        overviewDragSamples.add(now to overviewDragIndex)
                        while (overviewDragSamples.isNotEmpty() && now - overviewDragSamples.first().first > VELOCITY_WINDOW_MS) {
                            overviewDragSamples.removeFirst()
                        }
                        while (overviewDragSamples.size > 32) overviewDragSamples.removeFirst()
                        recordArchiveScrollLocked(travel.toDouble(), now)
                        val rounded = Math.round(overviewDragIndex).toInt()
                        if (rounded != overviewIndex) previewOverviewIndexLocked(rounded)
                    }
                }
                requestInvalidate()
                return@synchronized
            }
            if (hypot(x - downX, y - downY) > TAP_SLOP_PX) moved = true
            if (detailSwipeActive && !detailSwipeTriggered) {
                val dx = x - downX
                val dy = y - downY
                val threshold = (lastHeight * 0.06f).coerceIn(80f, 160f)
                if (dy <= -threshold && abs(dy) > abs(dx) * 1.4f) {
                    detailSwipeTriggered = true
                    inspecting = false
                    targetRotation = 0.0
                    swipeUpLyrics = true
                    requestInvalidate()
                    return@synchronized
                }
            }
            if (browsing) {
                if (!canBrowseLocked()) {
                    resetPointerLocked()
                    return@synchronized
                }
                moveArchiveLocked(x, y)
                event = pendingCellChange
                pendingCellChange = null
            } else if (inspecting && canInspect) {
                targetRotation = (targetRotation + (x - lastX) * ROTATE_PER_PX.toDouble())
                    .coerceIn(-ROTATE_LIMIT.toDouble(), ROTATE_LIMIT.toDouble())
                lastX = x
                lastY = y
            }
        }
        event?.let { onCellChanged?.invoke(it.first, it.second) }
        if (swipeUpLyrics) onDetailSwipeUp?.invoke()
        requestInvalidate()
    }

    fun onPointerUp(x: Float, y: Float, cancelled: Boolean) {
        var tap: Pair<String, Int>? = null
        var confirmOverviewTap = false
        synchronized(lock) {
            if (!captured) return@synchronized
            if (overviewDragActive) {
                overviewDragActive = false
                captured = false
                browsing = false
                inspecting = false
                holding = false
                moved = false
                if (!cancelled && overviewOrder.isNotEmpty()) {
                    if (!overviewMoved) {
                        val hitLane = pickOverviewQuadLocked(x, y) ?: pickLocked(x, y)?.lane
                        if (hitLane != null) {
                            if (hitLane == actorLane) {
                                confirmOverviewTap = true
                            } else {
                                previewOverviewIndexLocked(overviewIndex + (hitLane - actorLane))
                            }
                        }
                    } else if (!reducedMotion && overviewDragSamples.size >= 2 &&
                        nowMs() - overviewLastMotionMs <= RELEASE_IDLE_MS
                    ) {
                        val first = overviewDragSamples.first()
                        val last = overviewDragSamples.last()
                        val dt = last.first - first.first
                        if (dt >= 8L) {
                            val velocity = (last.second - first.second) * 1000.0 / dt
                            if (abs(velocity) >= 2.2) {
                                val flingSteps = Math.round(velocity / 4.2).toInt().coerceIn(-5, 5)
                                if (flingSteps != 0) previewOverviewIndexLocked(overviewIndex + flingSteps)
                            }
                        }
                    }
                }
                overviewDragSamples.clear()
                overviewMoved = false
                requestInvalidate()
                return@synchronized
            }
            if (browsing && canBrowseLocked() && !cancelled) {
                moveArchiveLocked(x, y)
                if (drag.active && !reducedMotion) {
                    var (laneVelocity, rowVelocity) = drag.releaseVelocity(nowMs(), false)
                    val currentRowPos = (-rail.value - 2.17) / ROW_PITCH + 15.5
                    val activeCol = activeColumnLocked()
                    if (!trackLoopEnabledState && activeCol != null) {
                        val minRow = activeCol.firstRow.toDouble()
                        val maxRow = (activeCol.firstRow + activeCol.count - 1).toDouble()
                        if ((currentRowPos <= minRow && rowVelocity < 0.0) ||
                            (currentRowPos >= maxRow && rowVelocity > 0.0) ||
                            currentRowPos < minRow || currentRowPos > maxRow
                        ) {
                            rowVelocity = 0.0
                        }
                    }
                    val created = PlaneMomentum(
                        columnCamera.value / LANE_PITCH + 2.0,
                        currentRowPos,
                        laneVelocity,
                        rowVelocity,
                    )
                    if (!trackLoopEnabledState && activeCol != null) {
                        val minRow = activeCol.firstRow.toDouble()
                        val maxRow = (activeCol.firstRow + activeCol.count - 1).toDouble()
                        created.rowAxis.target = created.rowAxis.target.coerceIn(minRow, maxRow)
                    }
                    momentum = created
                } else if (!drag.active && !moved) {
                    val cell = pickLocked(x, y)
                    if (cell != null) {
                        val same = cell.lane == actorLane && cell.row == actorRow
                        selectCellLocked(cell, notify = false)
                        // 与原项目一致：重复选中同一格也会发出涟漪
                        if (same) pulseLocked(cell)
                        tap = activeKey to selectedIndexLocked()
                    }
                }
            }
            resetPointerLocked(stopMomentum = false)
        }
        tap?.let { onCellTapped?.invoke(it.first, it.second) }
        if (confirmOverviewTap) onOverviewTappedSelected?.invoke()
        requestInvalidate()
    }

    /** 多指落下或手势被系统打断：结束单指手势（保留正在进行的惯性）。 */
    fun onPointerCancel() {
        synchronized(lock) { resetPointerLocked(stopMomentum = false) }
        requestInvalidate()
    }

    // ------------------------------------------------------------------
    // 帧推进
    // ------------------------------------------------------------------

    fun stepAndBuildFrame(width: Int, height: Int): SceneFrameSnapshot {
        var event: Pair<String, Int>? = null
        var openedOverview = false
        val snapshot: SceneFrameSnapshot
        synchronized(lock) {
            val now = System.nanoTime()
            val wallDt = if (lastTimeNs == 0L) 0.016 else (now - lastTimeNs) / 1e9
            lastTimeNs = now
            // 仿真步长仍按 0.05 秒封顶（弹簧 / 惯性不能吃大步长）；
            // 开屏是墙钟动画（NativeSceneFrame：elapsed = time - m_bootStart），
            // 帧间隔稀疏时不能跟着仿真步长一起被压到 0.05 秒，否则 3.28 秒的开屏会被拉成几十秒。
            val rawDt = wallDt.coerceIn(0.001, 0.05)
            val bootDt = wallDt.coerceIn(0.001, 1.0)
            val seconds = rawDt * animationSpeed.coerceIn(0.1f, 4f)
            if (playbackScrollRequested) {
                // 集合与唱片转场先更新档位，再由本次自动跟随决定首帧分辨率。
                if (dynamicResolutionEnabled) motionResolution.beginPlaybackScroll()
                playbackScrollRequested = false
            }
            advanceLocked(seconds, bootDt)
            event = pendingCellChange
            pendingCellChange = null
            snapshot = buildFrameLocked(width, height, seconds)
            if (overviewOpenedPending) {
                overviewOpenedPending = false
                openedOverview = true
            }
        }
        event?.let { onCellChanged?.invoke(it.first, it.second) }
        if (openedOverview) onOverviewOpened?.invoke()
        if (overviewHoldPending) {
            overviewHoldPending = false
            onOverviewHold?.invoke()
        }
        return snapshot
    }

    /** 离线用例用：直接推进仿真时钟（跳过逐帧构建）。 */
    internal fun fastForwardForTest(seconds: Double) {
        synchronized(lock) {
            val steps = max(1, (seconds / 0.016).toInt())
            val step = seconds / steps
            repeat(steps) { advanceLocked(step) }
        }
    }

    /** 离线用例用：分别指定场景步长与墙钟步长（开屏时钟跟随墙钟）。 */
    internal fun advanceForTest(seconds: Double, rawSeconds: Double) {
        synchronized(lock) { advanceLocked(seconds, rawSeconds) }
    }

    /** 离线用例用：当前帧下「移动一栏 / 一行」的屏幕位移（x0, y0, x1, y1）。 */
    internal fun dragBasisForTest(): FloatArray = synchronized(lock) { dragProjectionLocked() }

    /** NativeScene::update（非开场镜头）。 */
    private fun advanceLocked(seconds: Double, rawSeconds: Double = seconds) {
        prevFrameColumn = columnCamera.value
        prevFrameRail = rail.value
        // 环境量（呼吸 / 扫描时间）只在场景本身有非环境动画时推进：
        // 画面已经静止时它们原地冻结，重新动起来时不会出现跳变。
        // 这里刻意不含「相机收敛」：环境冻结后相机还会继续收敛到冻结后的目标，
        // 否则相机会一直追着呼吸摆动，场景永远停不下来。
        val envActive = sceneAnimatingLocked()
        if (bootActive) {
            // 开屏是固定墙钟动画（完整版 21.92 秒 / 简短版 3.28 秒），
            // 不随「其他动画播放速度」缩放；场景自身的动画仍按 seconds 推进。
            bootElapsed += rawSeconds
            if (bootElapsed >= bootDuration) {
                bootElapsed = bootDuration
                bootActive = false
            } else if (bootElapsed < bootRevealStart) {
                // 前段 3D 场景完全冻结；只按当前 reveal 刷新入场位移，避免重播时冻结帧与放行帧之间跳变。
                entryZ = -ENTRY_DEPTH * (1.0 - reveal)
                trackZ = entryZ + rail.value
                return
            }
        }
        simTimeSec += seconds
        themeWave.beginFrame()
        val blend = 1.0 - exp(-seconds * (if (reducedMotion) RATE_REDUCED else RATE_BLEND))
        reveal = lerp(reveal, 1.0, blend)
        val overviewBlend = if (reducedMotion) 1.0 else 1.0 - exp(-seconds * 10.0)
        val overviewGoal = if (overviewTarget) 1.0 else 0.0
        overview = lerp(overview, overviewGoal, overviewBlend)
        if (abs(overview - overviewGoal) < 0.0005) overview = overviewGoal

        if (captured && browsing && !overviewTarget && !moved && !drag.active && !targetDetailMode &&
            pressDownTimeMs > 0 && nowMs() - pressDownTimeMs >= OVERVIEW_HOLD_MS
        ) {
            resetPointerLocked()
            overviewHoldPending = true
        }

        if (targetDetailMode != detailModeApplied) {
            detailModeApplied = targetDetailMode
            if (targetDetailMode) {
                decryption.enter(scanBlend > 0.9 && decryption.clarity > 0.999)
                actorReturnY = null
            } else {
                decryption.leave()
                targetRotation = 0.0
                if (actorRotation != 0.0) actorReturnY = lastActorPos.y.toDouble()
            }
        }
        actorRotation = if (targetDetailMode) {
            lerp(actorRotation, targetRotation, blend)
        } else {
            returnAngleStep(actorRotation, seconds, reducedMotion)
        }
        // 扫描时间属于环境量：静止时冻结（扫描波本身靠 scanBlend 衰减收尾，衰减不冻结）。
        if (envActive) scanTime += seconds
        scanBlend *= exp(-seconds * 3.0)

        if (!canBrowseLocked() && (holding || momentum != null)) resetPointerLocked()
        momentum?.let { active ->
            active.step(seconds)
            if (!trackLoopEnabledState) {
                val activeCol = activeColumnLocked()
                if (activeCol != null) {
                    val minRow = activeCol.firstRow.toDouble()
                    val maxRow = (activeCol.firstRow + activeCol.count - 1).toDouble()
                    if (active.rowAxis.motion.value <= minRow) {
                        active.rowAxis.motion.value = minRow
                        active.rowAxis.motion.velocity = 0.0
                        active.rowAxis.target = minRow
                        active.rowAxis.phase = MomentumPhase.Idle
                    } else if (active.rowAxis.motion.value >= maxRow) {
                        active.rowAxis.motion.value = maxRow
                        active.rowAxis.motion.velocity = 0.0
                        active.rowAxis.target = maxRow
                        active.rowAxis.phase = MomentumPhase.Idle
                    } else if (active.rowAxis.phase == MomentumPhase.Snapping) {
                        active.rowAxis.target = active.rowAxis.target.coerceIn(minRow, maxRow)
                    }
                }
            }
            navigatePlaneLocked(active.laneAxis.motion.value, active.rowAxis.motion.value)
            lastInteraction = simTimeSec
        }

        // 详情态：镜头先跟随正在归位的唱片，再把轨道滑向新唱片
        val focus = focusReturningLocked()
        val previewLane = (focus?.cell?.lane ?: actorLane).toDouble()
        val previewRow = (focus?.cell?.row ?: actorRow).toDouble()
        val liftedLane = focus?.cell?.lane ?: actorLane

        // 所在栏整体抬起 0.28
        if (!laneLifts.containsKey(liftedLane)) laneLifts[liftedLane] = 0.0
        val liftBlend = if (reducedMotion) 1.0 else 1.0 - exp(-seconds * RATE_LANE_LIFT)
        for (lane in laneLifts.keys.toList()) {
            val target = if (lane == liftedLane) LANE_LIFT else 0.0
            val next = lerp(laneLifts[lane] ?: 0.0, target, liftBlend)
            if (target == 0.0 && next < 0.0001) laneLifts.remove(lane) else laneLifts[lane] = next
        }

        shoulder.damp(previewRow, if (reducedMotion) RATE_REDUCED else RATE_SHOULDER, seconds)
        laneFocus.damp(previewLane, if (reducedMotion) RATE_REDUCED else RATE_LANE_FOCUS, seconds)

        val detailColumnX = (actorLane - 2) * LANE_PITCH.toDouble()
        val detailRailZ = -2.17 - (actorRow - 15.5) * ROW_PITCH.toDouble() -
            OVERVIEW_RAIL_SHIFT_Z * overview
        if (!holding && momentum == null) {
            if (reducedMotion) {
                columnCamera.reset(detailColumnX)
                rail.reset(detailRailZ)
            } else if (overviewDragActive) {
                val dragColumnX = ((overviewDragIndex + (actorLane - overviewIndex)) - 2.0) * LANE_PITCH
                columnCamera.damp(dragColumnX, RATE_OVERVIEW_DRAG, seconds)
                rail.damp(detailRailZ, RATE_CAMERA, seconds)
            } else {
                columnCamera.damp(detailColumnX, RATE_CAMERA, seconds)
                rail.damp(detailRailZ, RATE_CAMERA, seconds)
            }
        }
        momentum?.let { active ->
            columnCamera.value = (active.laneAxis.motion.value - 2.0) * LANE_PITCH
            rail.value = -2.17 - (active.rowAxis.motion.value - 15.5) * ROW_PITCH
            columnCamera.velocity = active.laneAxis.motion.velocity * LANE_PITCH
            rail.velocity = -active.rowAxis.motion.velocity * ROW_PITCH
            if (active.phase == MomentumPhase.Idle) momentum = null
        }
        if (dragTrackActive) {
            columnCamera.reset(dragTrackLane)
            rail.reset(dragTrackRow)
        }
        trackX = columnCamera.value

        pulses.removeAll { simTimeSec - it.time >= PULSE_LIFE }
        val aligningCopy = returning.any { it.returnY != null }
        // 对齐上游 v2.3.25 NativeSceneUpdate.cpp:328-336：
        // 普通模式空闲 2.5 秒后进入唱片呼吸；俯瞰模式持续呼吸并放大振幅与节奏（4.2× / 1.85×）。
        val overviewBreathing = overviewTarget
        val idle = !reducedMotion && breathingAmplitudeState > 0.001f && reveal > 0.0 && !targetDetailMode && detail < 0.01 &&
            actorReturnY == null && !aligningCopy &&
            (overviewBreathing || simTimeSec - lastInteraction > IDLE_DELAY_SECONDS)
        val idleRate = if (idle) (if (overviewBreathing) 2.2 else RATE_IDLE_ON) else RATE_IDLE_OFF
        idleGain = lerp(idleGain, if (idle) 1.0 else 0.0, 1.0 - exp(-seconds * idleRate))
        if (!reducedMotion && breathingAmplitudeState > 0.001f) {
            breathingPhase += seconds * lerp(1.25, 1.85, overview)
        }
        pulseGain = lerp(
            pulseGain,
            if (targetDetailMode || actorReturnY != null || aligningCopy) 0.0 else 1.0,
            1.0 - exp(-seconds * RATE_PULSE_GAIN),
        )
        fieldCache.clear()
        actorBaseY = -4.6 + fieldHeight(actorRow.toDouble(), actorLane.toDouble())

        val waitingToExtract = !reducedMotion && (focus != null ||
            abs(columnCamera.value - detailColumnX) > 0.9 || abs(rail.value - detailRailZ) > 0.45)
        val holdY = actorReturnY
        if (holdY != null && actorRotation != 0.0) {
            actorLift.reset(holdY - actorBaseY)
        } else {
            actorReturnY = null
            var target = PREVIEW_LIFT
            if (targetDetailMode) {
                target = if (waitingToExtract) 0.0 else DETAIL_LIFT
            } else if (returning.any {
                    it.returnY != null && it.cell.lane == actorLane && abs(it.cell.row - actorRow) < 5
                }
            ) {
                target = 0.0
            }
            if (reducedMotion && !targetDetailMode) {
                actorLift.reset(target)
            } else {
                actorLift.damp(target, if (reducedMotion) RATE_REDUCED else RATE_LIFT, seconds)
            }
        }
        val cameraTarget = when {
            targetDetailMode -> if (waitingToExtract) 0.0 else smooth((actorLift.value - 0.8) / 2.4)
            actorReturnY != null -> detail
            else -> smooth((actorLift.value - PREVIEW_LIFT) / (DETAIL_LIFT - PREVIEW_LIFT))
        }
        detail = lerp(detail, cameraTarget, blend)
        decryption.update(
            seconds,
            detail > DECRYPTION_READY_DETAIL && actorLift.value > DECRYPTION_READY_LIFT,
            reducedMotion,
        )
        actorQuality = smooth(actorLift.value / 0.4)
        actorClarity = if (reducedMotion) (if (targetDetailMode) 1.0 else 0.0) else decryption.clarity
        entryZ = -ENTRY_DEPTH * (1.0 - reveal)
        trackZ = entryZ + rail.value

        for (index in returning.indices.reversed()) {
            val actor = returning[index]
            actor.age += seconds
            actor.rotationY = returnAngleStep(actor.rotationY, seconds, reducedMotion)
            val actorHoldY = actor.returnY
            if (actorHoldY != null) {
                val baseY = -4.6 + fieldHeight(actor.cell.row.toDouble(), actor.cell.lane.toDouble())
                actor.lift.reset(actorHoldY - baseY)
                if (actor.rotationY == 0.0) actor.returnY = null
            } else {
                actor.lift.reset(returningLiftStep(actor.lift.value, seconds, reducedMotion))
            }
            actor.clarity = if (reducedMotion) 0.0 else actor.clarity * exp(-seconds * RATE_CLARITY_DECAY)
            val settledLift = if (actor.returningFromDetail) CONVERGED else SETTLED_LIFT
            if (actor.returnY == null && abs(actor.lift.value) < settledLift &&
                abs(actor.rotationY) < CONVERGED
            ) {
                returning.removeAt(index)
            }
        }
        if (isPlaying && discRotationEnabled) {
            // 唱片旋转走自己的速度倍率，不受其他动画速度影响
            val spin = rawSeconds * cdRotationSpeed.coerceIn(0.1f, 4f)
            discAngle = (discAngle + spin.toFloat() * 0.9f) % (2f * PI.toFloat())
        }
        focusReturning = if (focus != null && returning.contains(focus)) focus else null
    }

    private fun buildFrameLocked(width: Int, height: Int, seconds: Double): SceneFrameSnapshot {
        val w = max(1, width).toFloat()
        val h = max(1, height).toFloat()
        val aspect = w / h
        val portrait = aspect < 1.05f
        val mobile = aspect < 1f
        val rad = (PI / 180.0).toFloat()
        val detailF = detail.toFloat()
        val overviewF = overview.toFloat()
        val overviewEmpty = overviewTarget && overviewOrder.isEmpty()

        // ---- 相机：NativeSceneCamera::updateCamera（非开场镜头，orbit = settle = 1）----
        val yaw = 59.0f * rad
        val elevation = 19.0f * rad
        val span = 7.33
        val distance = lerp(140.0, 72.0, detail)
        var cameraAim = Vec3(-1.091f, -0.045f, 0.481f)
        val archiveDirection = Vec3(
            -sin(yaw) * cos(elevation),
            sin(elevation),
            cos(yaw) * cos(elevation),
        )
        val focus = focusReturning
        // 竖屏沿唱片正面法线观察；检视旋转只转 CD 盒本体，镜头保持固定（不再跟着盒面法线转）
        val detailDirection = if (mobile) {
            Vec3(0f, 0f, 1f)
        } else {
            Vec3(-0.277f, 0.238f, 0.931f)
        }
        val overviewDirection = Vec3(-0.69f, 0.66f, 0.30f)
        val direction = archiveDirection.lerp(detailDirection, detailF)
            .lerp(overviewDirection, overviewF).normalized()
        val right = Vec3(0f, 1f, 0f).cross(direction).normalized()
        val up = direction.cross(right).normalized()

        val compact = !portrait && w < 1100f
        val baseSpan = lerp(span, 5.9, detail)
        val portraitDetail = max(6.3 / aspect.toDouble(), 3.7 * h / max(100.0, 0.54 * h - 156.0))
        var viewSpan = max(baseSpan, baseSpan * (16.0 / 9.0) / aspect.toDouble())
        var anchorX = 550.0 / 1920.0
        var anchorY = 560.0 / 1080.0
        if (portrait) {
            viewSpan = max(baseSpan, lerp(8.4 / aspect.toDouble(), portraitDetail, detail))
            anchorX = 0.5
            anchorY = 0.27 + 34.0 / h
        } else if (compact) {
            anchorX = 0.27
            anchorY = 0.49
        }
        val pixelScale = h / viewSpan.toFloat()
        if (portrait) {
            // 竖屏主界面的 tab 列表占住下部，唱片锚点相应上移
            val baseline = settlingWave(0.0)
            cameraAim = Vec3(0f, (-4.6 + baseline + 0.4 + 1.85).toFloat(), -2.17f) +
                up * ((((if (mobile) 0.26 else 0.36) - 0.5).toFloat()) * h / pixelScale)
        }
        val focusPosition = focus?.let { returningPositionLocked(it) } ?: actorPositionLocked()
        var detailAim = focusPosition + Vec3(0f, 1.85f, 0f)
        detailAim += right * ((0.5 - anchorX).toFloat() * w / pixelScale)
        detailAim += up * ((anchorY - 0.5).toFloat() * h / pixelScale)
        cameraAim = cameraAim.lerp(detailAim, detailF)
        if (overviewF > 0f) {
            // 俯瞰构图（对齐上游 NativeSceneCamera.cpp:95-102）：
            // 对准所选列顶面 3D 歌单标识的视觉锚点；竖屏略向左移锚点并微调跨度，
            // 让左侧全息标尺 + 突出 CD + 贴列 3D 歌单名全部落在竖屏视野内且清晰可读。
            val overviewAim = Vec3(
                -1.85f,
                (-4.6 + settlingWave(0.0) + LANE_LIFT + 3.7 + 0.92).toFloat(),
                if (portrait) -5.8f else -2.17f,
            )
            cameraAim = cameraAim.lerp(overviewAim, overviewF)
            val overviewTargetSpan = if (portrait) {
                (17.2 / aspect.toDouble()).coerceIn(33.0, 42.0) +
                    2.0 * OVERVIEW_RACKS_PER_SIDE * OVERVIEW_RACK_STEP * up.y * 0.35
            } else {
                viewSpan * 2.6 + 2.0 * OVERVIEW_RACKS_PER_SIDE * OVERVIEW_RACK_STEP * up.y
            }
            viewSpan = lerp(viewSpan, overviewTargetSpan, overviewF.toDouble())
        }

        val prevEye = eye
        val prevAim = aim
        val prevFov = fovDeg
        val desiredEye = cameraAim + direction * distance.toFloat()
        val eyeBlend = if (reducedMotion) 1f else (1.0 - exp(-seconds * RATE_EYE)).toFloat()
        eye = eye.lerp(desiredEye, eyeBlend)
        aim = aim.lerp(cameraAim, eyeBlend)
        val targetFov = (2.0 * atan(viewSpan / (2.0 * distance)) / rad).toFloat()
        fovDeg += (targetFov - fovDeg) * eyeBlend
        // 相机是否已经收敛：看这一帧眼位 / 注视点 / 视场角实际移动了多少。
        // 眼位是 Float32：误差小到 ULP 以下后 lerp 不再改变数值（量化停滞），
        // 只看「误差阈值」会永远卡在停滞点，所以同时看位移。
        cameraSettled = (eye - prevEye).length() < CAMERA_MOVE_EPS &&
            (aim - prevAim).length() < CAMERA_MOVE_EPS &&
            abs(fovDeg - prevFov) < CAMERA_MOVE_EPS &&
            (eye - desiredEye).length() < CAMERA_EPS &&
            (aim - cameraAim).length() < CAMERA_EPS

        // 可变分辨率：场景不再移动且没有滚动输入时，在收敛的这一帧直接解除低档（本帧即按上限渲染）。
        if (bootActive) {
            motionResolution.reset()
        } else if (dynamicResolutionEnabled && motionResolution.active() && seconds > 0.0) {
            val motionThreshold = 0.002
            val scrolling = !targetDetailMode &&
                (holding || dragTrackActive || overviewDragActive || momentum != null)
            val cameraMoving =
                abs(columnCamera.value - prevFrameColumn) > motionThreshold * seconds ||
                    abs(rail.value - prevFrameRail) > motionThreshold * seconds ||
                    abs(columnCamera.velocity) > motionThreshold ||
                    abs(rail.velocity) > motionThreshold ||
                    (eye - prevEye).length() > 0.05f * seconds ||
                    (aim - prevAim).length() > 0.05f * seconds ||
                    abs(fovDeg - prevFov) > 0.02f * seconds
            val discMoving =
                abs(detail - detailTargetLocked()) > 0.001 ||
                    actorReturnY != null ||
                    abs(actorLift.velocity) > motionThreshold ||
                    abs(actorRotation - targetRotation) > 0.001 ||
                    returning.isNotEmpty()
            val settled = !cameraMoving && !discMoving && laneLiftsSettledLocked()
            motionResolution.advance(scrolling, settled)
        }

        val renderedDistance = (eye - aim).length()
        val bgTheme = themeWave.background(simTimeSec)
        val fogNear = renderedDistance + lerp(5.0 - 4.0 * bgTheme, -1.0, detail).toFloat()
        fogFar = renderedDistance + lerp(25.0 - 9.0 * bgTheme, 12.0, detail) + 9.0 * overview

        val projection = Mat4.perspective(fovDeg, aspect, 5f, 300f)
        val detailProgress = smooth((detail - 0.25) / 0.55)
        detailVisualProgress = detailProgress.toFloat()
        overviewVisualProgress = overviewF
        val archiveOffset = (1.0 - detailProgress).toFloat() * (1f - overviewF)
        projection.m[8] += 0.16f * archiveOffset
        projection.m[9] += 0.20f * archiveOffset
        if (overviewF > 0f) {
            // 俯瞰对齐可见舞台中心：横屏避开底部 96/1080 播放栏，竖屏居中。
            val visibleCenterY = if (portrait) 0.49f else 492f / 1080f
            projection.m[9] += (2f * visibleCenterY - 1f) * overviewF
        }
        val aoProjection = Mat4(projection.m.copyOf())
        val view = Mat4.viewLookAt(eye, aim)
        val coverage = Frustum(projection * view)

        lastProjection = projection
        lastView = view
        lastEye = eye
        lastWidth = max(1, width)
        lastHeight = max(1, height)

        // ---- 可见格位（NativeScene::visibleCells）----
        val cells = if (overviewEmpty) emptyList() else visibleCellsLocked(aspect, projection, view)
        val cameraLane = columnCamera.value / LANE_PITCH + 2.0
        val cameraCenterLane = floor(cameraLane + 0.5).toInt()
        val cameraCenterRow = floor((-rail.value - 2.17) / ROW_PITCH + 15.5 + 0.5).toInt()
        val heroRowMin = min(actorRow, cameraCenterRow) + HERO_MIN
        val heroRowMax = max(actorRow, cameraCenterRow) + HERO_MAX
        val actorCell = CellCoord(actorLane, actorRow)
        val returningCells = if (returning.isEmpty()) emptySet() else returning.mapTo(HashSet(returning.size)) { it.cell }
        val extended = detailScope == CdDetailScope.EXTENDED

        var rackCount = 0
        val heroActors = mutableListOf<CardActorState>()
        drawnCells.clear()
        drawnMatrices.clear()
        overviewHitQuads.clear()
        val overviewRackTransforms = if (overviewF > 0.01f && !overviewEmpty) HashMap<Int, Mat4>(12) else null

        val tilt = 0.024f * (1f - detailF)
        for (cell in cells) {
            if (cell == actorCell || cell in returningCells) continue
            val column = columnAtLaneLocked(cell.lane) ?: continue
            if (!overviewTarget && !trackLoopEnabledState && cell.lane == actorLane &&
                (cell.row < column.firstRow || cell.row >= column.firstRow + column.count)
            ) {
                continue
            }
            val position = Vec3(
                ((cell.lane - 2) * LANE_PITCH - trackX).toFloat(),
                (-4.6 + fieldHeight(cell.row.toDouble(), cell.lane.toDouble()) +
                    overviewRackOffset(cell.lane, cameraLane)).toFloat(),
                ((cell.row - 15.5) * ROW_PITCH + trackZ).toFloat(),
            )
            if (!coverage.intersectsAabb(
                    Vec3(position.x - CARD_HALF_WIDTH, position.y + CARD_BOTTOM, position.z - CARD_HALF_DEPTH),
                    Vec3(position.x + CARD_HALF_WIDTH, position.y + CARD_TOP, position.z + CARD_HALF_DEPTH),
                )
            ) {
                continue
            }
            val slope = (
                fieldHeight(cell.row + 0.5, cell.lane.toDouble()) -
                    fieldHeight(cell.row - 0.5, cell.lane.toDouble())
                ).toFloat()
            val cellTheme = themeWave.sample(cell.lane, cell.row, simTimeSec).toFloat()
            val index = wrapIndex(cell.row - column.firstRow, column.count)

            // 「全视野」：选中栏与滑动目标栏在左 7 右 14 邻卡内保留完整盒体与封面细节；「仅显示选中 CD」只留焦点卡。
            // 俯瞰选择态所有格位都走实例化架位，只有选中专辑抬升为精模主体。
            val inHeroLane = cell.lane == actorLane ||
                (cameraCenterLane != actorLane && cell.lane == cameraCenterLane)
            if (extended && overviewF < 0.5f && inHeroLane && cell.row in heroRowMin..heroRowMax) {
                val heroModel = Mat4.compose(position, rx = slope * tilt)
                // 邻卡同样参与拾取（drawnCells / drawnMatrices 只用于点击检测，不会重复绘制）
                drawnCells += cell
                drawnMatrices += heroModel
                heroActors += CardActorState(
                    cell = cell,
                    model = heroModel,
                    quality = 1f,
                    clarity = 0f,
                    theme = cellTheme,
                    isSelected = false,
                    isNeighborDetail = true,
                    discAngle = 0f,
                    coverId = coverIdOf(column, index),
                    trackIndex = index,
                )
                continue
            }

            val model = Mat4.compose(position, rx = slope * tilt)
            drawnCells += cell
            drawnMatrices += model
            if (overviewRackTransforms != null && cell.row == actorRow) {
                overviewRackTransforms[cell.lane] = model
            }
            val matOffset = rackCount * 16
            if (matOffset + 16 > rackMatricesScratch.size) {
                rackMatricesScratch = rackMatricesScratch.copyOf(max(matOffset + 16, rackMatricesScratch.size * 2))
            }
            val stateOffset = rackCount * 4
            if (stateOffset + 4 > rackStatesScratch.size) {
                rackStatesScratch = rackStatesScratch.copyOf(max(stateOffset + 4, rackStatesScratch.size * 2))
            }
            System.arraycopy(model.m, 0, rackMatricesScratch, matOffset, 16)
            rackStatesScratch[stateOffset] = 0f // quality
            rackStatesScratch[stateOffset + 1] = 0f // clarity
            rackStatesScratch[stateOffset + 2] = cellTheme
            rackStatesScratch[stateOffset + 3] = 0f // mode
            rackCount++
        }

        // ---- 主体与归位卡片 ----
        val actorColumn = activeColumnLocked() ?: columnAtLaneLocked(actorLane)
        val actorIndex = selectedIndexLocked()
        val actorSlope = (
            fieldHeight(actorRow + 0.5, actorLane.toDouble()) -
                fieldHeight(actorRow - 0.5, actorLane.toDouble())
            ).toFloat()
        val actorPositionRaw = actorPositionLocked()
        val actorPosition = if (overviewF > 0.001f) {
            Vec3(
                actorPositionRaw.x,
                actorPositionRaw.y + overviewRackOffset(actorLane, cameraLane),
                actorPositionRaw.z,
            )
        } else {
            actorPositionRaw
        }
        val actorModel = Mat4.compose(
            actorPosition,
            rx = actorSlope * tilt * (1f - actorQuality.toFloat()),
            ry = actorRotation.toFloat(),
        )
        lastActorPos = actorPosition
        lastActorModel = actorModel
        if (overviewRackTransforms != null && !overviewEmpty) {
            overviewRackTransforms[actorLane] = actorModel
        }
        if (!overviewEmpty && (!overviewTarget || abs(actorLane - cameraCenterLane) <= OVERVIEW_VISIBLE_HALF_LANES)) {
            heroActors += CardActorState(
                cell = actorCell,
                model = actorModel,
                quality = actorQuality.toFloat(),
                clarity = actorClarity.toFloat(),
                theme = themeWave.sample(actorLane, actorRow, simTimeSec).toFloat(),
                isSelected = true,
                isNeighborDetail = false,
                discAngle = discAngle,
                coverId = actorColumn?.let { coverIdOf(it, actorIndex) } ?: -1,
                trackIndex = actorIndex,
            )
        }

        for (actor in returning) {
            val position = returningPositionLocked(actor)
            val quality = smooth(actor.lift.value / 0.4)
            val slope = (
                fieldHeight(actor.cell.row + 0.5, actor.cell.lane.toDouble()) -
                    fieldHeight(actor.cell.row - 0.5, actor.cell.lane.toDouble())
                ).toFloat()
            val model = Mat4.compose(
                position,
                rx = slope * tilt * (1f - quality.toFloat()),
                ry = actor.rotationY.toFloat(),
            )
            actor.position = position
            actor.model = model
            val column = columnAtLaneLocked(actor.cell.lane)
            val index = column?.let { wrapIndex(actor.cell.row - it.firstRow, it.count) } ?: 0
            if (!overviewEmpty && (!overviewTarget || abs(actor.cell.lane - cameraCenterLane) <= OVERVIEW_VISIBLE_HALF_LANES)) {
                heroActors += CardActorState(
                    cell = actor.cell,
                    model = model,
                    quality = quality.toFloat(),
                    clarity = actor.clarity.toFloat(),
                    theme = themeWave.sample(actor.cell.lane, actor.cell.row, simTimeSec).toFloat(),
                    isSelected = false,
                    isNeighborDetail = false,
                    discAngle = 0f,
                    coverId = column?.let { coverIdOf(it, index) } ?: -1,
                    trackIndex = index,
                    isReturning = true,
                )
            }
        }

        // 远 -> 近排序主列焦点与邻近卡片，确保半透明玻璃外壳叠加顺序正确
        heroActors.sortByDescending { actor ->
            val dx = actor.model.m[12] - eye.x
            val dy = actor.model.m[13] - eye.y
            val dz = actor.model.m[14] - eye.z
            dx * dx + dy * dy + dz * dz
        }

        // ---- 可检视（详情态旋转）与净空 ----
        var neighborTop = -1e100
        for (row in actorRow - 5..actorRow + 5) {
            if (row != actorRow) {
                neighborTop = max(neighborTop, -4.6 + fieldHeight(row.toDouble(), actorLane.toDouble()) + 3.76)
            }
        }
        for (actor in returning) {
            if (actor.cell.lane == actorLane && abs(actor.cell.row - actorRow) <= 5) {
                neighborTop = max(neighborTop, actor.position.y + 3.76)
            }
        }
        clearance = actorPosition.y - neighborTop
        canInspect = targetDetailMode && detail > 0.9 && pulseGain < 0.01 && clearance > 0.3

        val (bgLightR, bgLightG, bgLightB) = BG_LIGHT_LINEAR
        val (bgDarkR, bgDarkG, bgDarkB) = BG_DARK_LINEAR
        val (fogDarkR, fogDarkG, fogDarkB) = FOG_DARK_LINEAR
        val (floorLightR, floorLightG, floorLightB) = FLOOR_LIGHT_LINEAR
        val (floorDarkR, floorDarkG, floorDarkB) = FLOOR_DARK_LINEAR

        val fogColor = Vec3(
            bgLightR + (fogDarkR - bgLightR) * bgTheme.toFloat(),
            bgLightG + (fogDarkG - bgLightG) * bgTheme.toFloat(),
            bgLightB + (fogDarkB - bgLightB) * bgTheme.toFloat(),
        )
        val backgroundColor = Vec3(
            bgLightR + (bgDarkR - bgLightR) * bgTheme.toFloat(),
            bgLightG + (bgDarkG - bgLightG) * bgTheme.toFloat(),
            bgLightB + (bgDarkB - bgLightB) * bgTheme.toFloat(),
        )
        val floorColor = Vec3(
            floorLightR + (floorDarkR - floorLightR) * bgTheme.toFloat(),
            floorLightG + (floorDarkG - floorLightG) * bgTheme.toFloat(),
            floorLightB + (floorDarkB - floorLightB) * bgTheme.toFloat(),
        )

        val overview3d = if (overviewF > 0.01f && !overviewEmpty && overviewOrder.isNotEmpty()) {
            buildOverview3dLocked(
                portrait = portrait,
                cameraLane = cameraLane,
                rackTransforms = overviewRackTransforms ?: emptyMap(),
                coverage = coverage,
            )
        } else {
            null
        }

        return SceneFrameSnapshot(
            view = view,
            projection = projection,
            aoProjection = aoProjection,
            eye = eye,
            fogColor = fogColor,
            backgroundColor = backgroundColor,
            fogNear = fogNear,
            fogFar = fogFar.toFloat(),
            theme = bgTheme.toFloat(),
            detail = detailF,
            // 底部纸色衬底：资料库态跟随播放队列顶边，详情态收敛到面板顶边；俯瞰态关闭（对齐上游 1.0 - overview）。
            songPanelTop = lerp(lerp(archivePanelTopRatio.toDouble(), panelTopRatio.toDouble(), detail), 1.2, overview).toFloat(),
            emitterWorld = actorModel,
            emitterInverse = actorModel.inverse(),
            lightPower = 1f,
            floorModel = Mat4.compose(Vec3(0f, -4.63f, 0f), rx = (-PI / 2.0).toFloat()),
            floorColor = floorColor,
            rackInstances = RackInstanceData(
                matrices = if (rackCount == 0) EMPTY_FLOAT_ARRAY else rackMatricesScratch.copyOf(rackCount * 16),
                states = if (rackCount == 0) EMPTY_FLOAT_ARRAY else rackStatesScratch.copyOf(rackCount * 4),
                instanceCount = rackCount,
            ),
            heroActors = heroActors,
            motionRenderLow = motionResolution.low() && !bootActive,
            overview3d = overview3d,
            archiveHoverX = actorModel.m[12],
            archiveHoverZ = actorModel.m[14],
            archiveHoverIntensity = (1f - detailF) * (if (overviewF > 0.05f) 0.34f else if (isPlaying) 0.16f else 0.08f) * overview3d.let { if (it != null) 1f else 0.65f },
        )
    }

    // ------------------------------------------------------------------
    // 按需渲染：活动判定
    // ------------------------------------------------------------------

    /**
     * 场景是否还有「非环境」动画在跑（调用方持有 [lock]）。
     *
     * 逐条对应会改变画面的路径：
     *  - 开屏时间轴 [bootActive]
     *  - 手指按下 / 拖拽 [captured]、惯性滑行 [momentum]
     *  - 唱片自转 [isPlaying] && [discRotationEnabled]
     *  - 主题波 [themeWave]
     *  - 选中涟漪 [pulses]
     *  - 扫描波衰减 [scanBlend]
     *  - 解密时间轴与清晰度衰减 [decryption]
     *  - 归位卡片 [returning]、主体归位保持 [actorReturnY]
     *  - 详情态唱片旋转 [actorRotation] / [targetRotation]
     *  - 脉冲增益 [pulseGain]
     *  - 入场位移 [reveal]、详情过渡 [detail]
     *  - 弹簧收敛（轨道 / 肩部 / 栏焦点 / 主体抬升）、所在栏抬升、相机收敛
     *
     * 呼吸（[breathingPhase] / [idleGain]）与 [scanTime] 属于环境效果，不计入：
     * 它们在画面静止时被原地冻结（见 [advanceLocked]），所以画面能真正停住。
     */
    private fun sceneAnimatingLocked(): Boolean {
        if (bootActive) return true
        if (captured) return true
        if (overviewDragActive) return true
        if (abs(overview - (if (overviewTarget) 1.0 else 0.0)) > 0.0005) return true
        if (momentum != null) return true
        if (isPlaying && discRotationEnabled) return true
        if (!themeWave.settled(simTimeSec)) return true
        if (pulses.isNotEmpty()) return true
        if (scanBlend > SCAN_BLEND_EPS) return true
        if (decryption.moving) return true
        if (returning.isNotEmpty()) return true
        if (actorReturnY != null) return true
        if (abs(actorRotation - targetRotation) > CONVERGED) return true
        if (abs(pulseGain - pulseGainTargetLocked()) > PULSE_GAIN_EPS) return true
        if (abs(reveal - 1.0) > CONVERGED) return true
        if (abs(detail - detailTargetLocked()) > DETAIL_EPS) return true
        if (!springsSettledLocked()) return true
        if (!laneLiftsSettledLocked()) return true
        return false
    }

    /** 资料库 / 俯瞰呼吸是否处于活跃期（详情态或减弱动效时不持续出帧）。 */
    private fun ambientBreathingActiveLocked(): Boolean =
        !reducedMotion && breathingAmplitudeState > 0.001f && !bootActive && !targetDetailMode && detail < 0.01 && reveal > 0.0 &&
            actorReturnY == null && !returning.any { it.returnY != null }

    /**
     * 场景是否还需要出下一帧。
     *
     * 除了自身动画，相机（眼位 / 注视点 / 视场角）也必须收敛到位：
     * 环境量冻结后相机会继续收敛到冻结后的目标，收敛完才算真正静止。
     */
    private fun sceneActiveLocked(): Boolean =
        sceneAnimatingLocked() || ambientBreathingActiveLocked() || !cameraSettled ||
            (dynamicResolutionEnabled && motionResolution.active())

    /** 详情态镜头跟随的归位卡片（[advanceLocked] 与收敛判定共用同一判定）。 */
    private fun focusReturningLocked(): ReturningActor? {
        if (reducedMotion || !targetDetailMode) return null
        for (index in returning.indices.reversed()) {
            val candidate = returning[index]
            if (candidate.returningFromDetail &&
                (candidate.returnY != null || candidate.lift.value > RETURNED_LIFT)
            ) {
                return candidate
            }
        }
        return null
    }

    /** 轨道 / 肩部 / 栏焦点 / 主体抬升是否都已收敛到目标。 */
    private fun springsSettledLocked(): Boolean {
        val laneTarget = (actorLane - 2) * LANE_PITCH.toDouble()
        val rowTarget = -2.17 - (actorRow - 15.5) * ROW_PITCH.toDouble() -
            OVERVIEW_RAIL_SHIFT_Z * overview
        if (abs(columnCamera.value - laneTarget) > CONVERGED) return false
        if (abs(columnCamera.velocity) > CONVERGED) return false
        if (abs(rail.value - rowTarget) > CONVERGED) return false
        if (abs(rail.velocity) > CONVERGED) return false
        val focus = focusReturningLocked()
        val previewRow = (focus?.cell?.row ?: actorRow).toDouble()
        val previewLane = (focus?.cell?.lane ?: actorLane).toDouble()
        if (abs(shoulder.value - previewRow) > CONVERGED) return false
        if (abs(shoulder.velocity) > CONVERGED) return false
        if (abs(laneFocus.value - previewLane) > CONVERGED) return false
        if (abs(laneFocus.velocity) > CONVERGED) return false
        if (abs(actorLift.value - actorLiftTargetLocked()) > CONVERGED) return false
        if (abs(actorLift.velocity) > CONVERGED) return false
        return true
    }

    /** 所在栏抬升是否已收敛（抬起的栏 0.28，其余 0）。 */
    private fun laneLiftsSettledLocked(): Boolean {
        val lifted = focusReturningLocked()?.cell?.lane ?: actorLane
        for ((lane, value) in laneLifts) {
            val target = if (lane == lifted) LANE_LIFT else 0.0
            if (abs(value - target) > CONVERGED) return false
        }
        return true
    }

    /** 主体抬升目标（与 [advanceLocked] 同一判定）。 */
    private fun actorLiftTargetLocked(): Double {
        val detailColumnX = (actorLane - 2) * LANE_PITCH.toDouble()
        val detailRailZ = -2.17 - (actorRow - 15.5) * ROW_PITCH.toDouble() -
            OVERVIEW_RAIL_SHIFT_Z * overview
        val waitingToExtract = !reducedMotion && (focusReturningLocked() != null ||
            abs(columnCamera.value - detailColumnX) > 0.9 || abs(rail.value - detailRailZ) > 0.45)
        if (targetDetailMode) return if (waitingToExtract) 0.0 else DETAIL_LIFT
        val aligning = returning.any {
            it.returnY != null && it.cell.lane == actorLane && abs(it.cell.row - actorRow) < 5
        }
        return if (aligning) 0.0 else PREVIEW_LIFT
    }

    /** 详情过渡目标（与 [advanceLocked] 的 cameraTarget 同一判定）。 */
    private fun detailTargetLocked(): Double {
        val detailColumnX = (actorLane - 2) * LANE_PITCH.toDouble()
        val detailRailZ = -2.17 - (actorRow - 15.5) * ROW_PITCH.toDouble() -
            OVERVIEW_RAIL_SHIFT_Z * overview
        val waitingToExtract = !reducedMotion && (focusReturningLocked() != null ||
            abs(columnCamera.value - detailColumnX) > 0.9 || abs(rail.value - detailRailZ) > 0.45)
        return when {
            targetDetailMode -> if (waitingToExtract) 0.0 else smooth((actorLift.value - 0.8) / 2.4)
            actorReturnY != null -> detail
            else -> smooth((actorLift.value - PREVIEW_LIFT) / (DETAIL_LIFT - PREVIEW_LIFT))
        }
    }

    /** 脉冲增益目标（与 [advanceLocked] 同一判定）。 */
    private fun pulseGainTargetLocked(): Double =
        if (targetDetailMode || actorReturnY != null || returning.any { it.returnY != null }) 0.0 else 1.0

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private fun activeColumnLocked(): Column? {
        if (overviewTarget && overviewTempColumns != null) {
            return overviewSelectedColumnLocked() ?: overviewTempColumns?.get(activeKey)
        }
        return columns[activeKey] ?: columns.values.firstOrNull()
    }

    private fun laneIndexLocked(key: String): Int = columns.keys.indexOf(key).coerceAtLeast(0)

    private fun columnAtLaneLocked(lane: Int): Column? = when {
        overviewTarget -> overviewColumnAtLaneLocked(lane)
        columns.isEmpty() -> null
        else -> columns.values.elementAtOrNull(wrapIndex(lane, columns.size))
    }

    private fun rowIndexForColumnLocked(row: Int, column: Column): Int =
        if (trackLoopEnabledState) {
            wrapIndex(row - column.firstRow, column.count)
        } else {
            (row - column.firstRow).coerceIn(0, column.count - 1)
        }

    private fun reanchorColumnsForClampedLocked() {
        for (column in columns.values) {
            val sel = wrapIndex(column.focusRow - column.firstRow, column.count)
            column.firstRow = column.focusRow - sel
        }
        val active = activeColumnLocked()
        if (active != null) {
            val sel = wrapIndex(actorRow - active.firstRow, active.count)
            active.firstRow = actorRow - sel
            active.focusRow = actorRow
        }
    }

    private fun selectedIndexLocked(): Int {
        val column = activeColumnLocked() ?: return 0
        return rowIndexForColumnLocked(actorRow, column)
    }

    private fun coverIdOf(column: Column, trackIndex: Int): Int = column.id * 10000 + trackIndex

    private fun wrapIndex(value: Int, count: Int): Int {
        val safe = max(1, count)
        return ((value % safe) + safe) % safe
    }

    /** NativeScene.cpp 的 nearestCopy：取离 center 最近的循环副本。 */
    private fun nearestCopy(value: Int, center: Double, period: Int): Int {
        if (period <= 0) return value
        val quotient = (center - value) / period
        val rounded = if (quotient >= 0) floor(quotient + 0.5) else -floor(-quotient + 0.5)
        return value + rounded.toInt() * period
    }

    private fun canBrowseLocked(): Boolean =
        !overviewTarget && overview < 0.01 && !targetDetailMode && detail < 0.2 && reveal >= 0.8

    private fun resetPointerLocked(stopMomentum: Boolean = true) {
        captured = false
        browsing = false
        inspecting = false
        detailSwipeActive = false
        detailSwipeTriggered = false
        holding = false
        dragTrackActive = false
        overviewDragActive = false
        overviewMoved = false
        pressDownTimeMs = 0L
        drag.stop()
        if (stopMomentum && momentum != null) {
            columnCamera.velocity = 0.0
            rail.velocity = 0.0
            momentum = null
        }
    }

    /** NativeScene::moveArchive：拖拽直接驱动轨道（不夹紧），选中格位持续跟随。 */
    private fun moveArchiveLocked(x: Float, y: Float) {
        val pending = !drag.active
        drag.move(x, y, nowMs())
        moved = moved || drag.moved
        if (!drag.active) return
        if (pending) {
            startTrackLane = columnCamera.value
            startTrackRow = rail.value
        }
        lastInteraction = simTimeSec
        dragTrackLane = startTrackLane + drag.valueLane * LANE_PITCH
        dragTrackRow = startTrackRow - drag.valueRow * ROW_PITCH
        if (!trackLoopEnabledState) {
            val activeCol = activeColumnLocked()
            if (activeCol != null) {
                val rawRow = (-dragTrackRow - 2.17) / ROW_PITCH + 15.5
                val minRow = activeCol.firstRow.toDouble()
                val maxRow = (activeCol.firstRow + activeCol.count - 1).toDouble()
                val boundedRow = when {
                    rawRow < minRow -> minRow - (1.0 - exp(-(minRow - rawRow) * 1.2)) * 0.55
                    rawRow > maxRow -> maxRow + (1.0 - exp(-(rawRow - maxRow) * 1.2)) * 0.55
                    else -> rawRow
                }
                dragTrackRow = -2.17 - (boundedRow - 15.5) * ROW_PITCH
            }
        }
        dragTrackActive = true
        val laneTravel = (dragTrackLane - columnCamera.value) / LANE_PITCH
        val rowTravel = (rail.value - dragTrackRow) / ROW_PITCH
        recordArchiveScrollLocked(
            if (abs(laneTravel) > abs(rowTravel)) laneTravel else rowTravel,
            nowMs(),
        )
        columnCamera.reset(dragTrackLane)
        rail.reset(dragTrackRow)
        navigatePlaneLocked(
            columnCamera.value / LANE_PITCH + 2.0,
            (-rail.value - 2.17) / ROW_PITCH + 15.5,
        )
    }

    /** NativeScene::navigatePlane：沿途逐格切换主体，旧格留下归位卡片与脉冲。 */
    private fun navigatePlaneLocked(lane: Double, row: Double) {
        val goalLane = floor(lane + 0.5).toInt()
        val goalRow = floor(row + 0.5).toInt()
        val fromLane = actorLane
        val fromRow = actorRow
        if (goalLane == fromLane && goalRow == fromRow) return
        val steps = min(MAX_NAVIGATE_STEPS, max(abs(goalLane - fromLane), abs(goalRow - fromRow)))
        for (index in 1..steps) {
            val cellLane = floor(fromLane + (goalLane - fromLane).toDouble() * index / steps + 0.5).toInt()
            var cellRow = floor(fromRow + (goalRow - fromRow).toDouble() * index / steps + 0.5).toInt()
            if (!trackLoopEnabledState && cellLane == actorLane) {
                val activeCol = activeColumnLocked()
                if (activeCol != null) {
                    cellRow = cellRow.coerceIn(activeCol.firstRow, activeCol.firstRow + activeCol.count - 1)
                }
            }
            if (cellLane != actorLane || cellRow != actorRow) {
                selectCellLocked(CellCoord(cellLane, cellRow), notify = true)
            }
        }
    }

    /** NativeScene::selectCell：复制旧主体为归位卡片、接管同格归位状态、发出脉冲。 */
    private fun selectCellLocked(cell: CellCoord, notify: Boolean) {
        val destCol = columnAtLaneLocked(cell.lane)
        var effectiveRow = cell.row
        if (!trackLoopEnabledState && destCol != null) {
            if (destCol.key != activeKey) {
                val sel = (destCol.focusRow - destCol.firstRow).coerceIn(0, destCol.count - 1)
                destCol.firstRow = cell.row - sel
                destCol.focusRow = cell.row
            } else {
                effectiveRow = cell.row.coerceIn(destCol.firstRow, destCol.firstRow + destCol.count - 1)
            }
        }
        val effectiveCell = CellCoord(cell.lane, effectiveRow)
        val changed = effectiveCell.lane != actorLane || effectiveCell.row != actorRow
        if (changed && actorLift.value > 0.0001) {
            // 同一格只留一份归位：去掉旧格已有的副本，再追加本次副本
            returning.removeAll { it.cell.lane == actorLane && it.cell.row == actorRow }
            returning.add(
                ReturningActor(
                    id = nextActorId++,
                    cell = CellCoord(actorLane, actorRow),
                    lift = Spring(actorLift.value, actorLift.velocity),
                    rotationY = actorRotation,
                    returnY = if (actorRotation != 0.0) lastActorPos.y.toDouble() else null,
                    clarity = actorClarity,
                    returningFromDetail = actorLift.value > PREVIEW_LIFT,
                ),
            )
            while (returning.size > MAX_RETURNING) returning.removeAt(0)
            actorLift.reset(0.0)
        }
        actorLane = effectiveCell.lane
        actorRow = effectiveCell.row
        val column = columnAtLaneLocked(effectiveCell.lane)
        if (column != null) {
            activeKey = column.key
            column.focusRow = effectiveCell.row
        }
        if (!changed) return
        lastInteraction = simTimeSec
        decryption.select()
        actorRotation = 0.0
        actorReturnY = null
        val resumedIndex = returning.indexOfFirst { it.cell == effectiveCell }
        if (resumedIndex >= 0) {
            // 反向选中尚在归位的卡片：继续其真实抬升与角度
            val resumed = returning.removeAt(resumedIndex)
            actorLift.value = resumed.lift.value
            actorLift.velocity = resumed.lift.velocity
            actorRotation = resumed.rotationY
            actorReturnY = resumed.returnY
            decryption.select(resumed.clarity)
        }
        if (targetDetailMode) decryption.enter(false)
        pulseLocked(effectiveCell)
        targetRotation = 0.0
        if (notify) pendingCellChange = activeKey to selectedIndexLocked()
    }

    private fun pulseLocked(cell: CellCoord) {
        pulses.add(Pulse(cell, simTimeSec))
        while (pulses.size > MAX_PULSES) pulses.removeAt(0)
    }

    private fun actorPositionLocked(): Vec3 = Vec3(
        ((actorLane - 2) * LANE_PITCH - trackX).toFloat(),
        (actorBaseY + actorLift.value).toFloat(),
        ((actorRow - 15.5) * ROW_PITCH + trackZ).toFloat(),
    )

    private fun returningPositionLocked(actor: ReturningActor): Vec3 {
        val cameraLane = columnCamera.value / LANE_PITCH + 2.0
        return Vec3(
            ((actor.cell.lane - 2) * LANE_PITCH - trackX).toFloat(),
            (-4.6 + fieldHeight(actor.cell.row.toDouble(), actor.cell.lane.toDouble()) +
                actor.lift.value + overviewRackOffset(actor.cell.lane, cameraLane)).toFloat(),
            ((actor.cell.row - 15.5) * ROW_PITCH + trackZ).toFloat(),
        )
    }

    /** NativeScene::dragProjection：当前帧下「移动一栏 / 一行」的屏幕位移。 */
    private fun dragProjectionLocked(): FloatArray {
        val center = Mat4.compose(lastActorPos, ry = actorRotation.toFloat())
            .transformPoint(Vec3(0f, 1.85f, 0f))
        val vp = lastProjection * lastView
        val lane = projectMotion(vp, center, Vec3(-LANE_PITCH, 0f, 0f))
        val row = projectMotion(vp, center, Vec3(0f, 0f, -ROW_PITCH))
        return floatArrayOf(lane.first, lane.second, row.first, row.second)
    }

    private fun projectMotion(vp: Mat4, center: Vec3, motion: Vec3): Pair<Float, Float> {
        val from = vp.transformPoint(center + motion * -0.5f)
        val to = vp.transformPoint(center + motion * 0.5f)
        return Pair(
            (to.x - from.x) * lastWidth / 2f,
            -(to.y - from.y) * lastHeight / 2f,
        )
    }

    /** NativeScene::visibleCells：由视锥反推可见格位范围，再逐格做视锥剔除。 */
    private fun visibleCellsLocked(aspect: Float, projection: Mat4, view: Mat4): List<CellCoord> {
        val candidate = Mat4.perspective(fovDeg, aspect, 5f, min(300.0, max(6.0, fogFar + 8.0)).toFloat())
        candidate.m[0] /= CANDIDATE_MARGIN
        candidate.m[5] /= CANDIDATE_MARGIN
        candidate.m[8] = projection.m[8]
        candidate.m[9] = projection.m[9]
        val matrix = candidate * view
        val frustum = Frustum(matrix)
        val inverse = matrix.inverse()
        val vertices = Array(8) { index ->
            inverse.transformPoint(
                Vec3(
                    if (index and 1 != 0) 1f else -1f,
                    if (index and 2 != 0) 1f else -1f,
                    if (index and 4 != 0) 1f else -1f,
                ),
            )
        }
        var minX = 1e30f
        var minY = 1e30f
        var minZ = 1e30f
        var maxX = -1e30f
        var maxY = -1e30f
        var maxZ = -1e30f
        fun include(point: Vec3) {
            minX = min(minX, point.x)
            minY = min(minY, point.y)
            minZ = min(minZ, point.z)
            maxX = max(maxX, point.x)
            maxY = max(maxY, point.y)
            maxZ = max(maxZ, point.z)
        }
        val yExtent = VIEW_Y_EXTENT + OVERVIEW_VISIBLE_HALF_LANES * OVERVIEW_RACK_STEP * overview.toFloat()
        for (vertex in vertices) {
            if (vertex.y >= -yExtent && vertex.y <= yExtent) include(vertex)
        }
        for (edge in FRUSTUM_EDGES) {
            val start = vertices[edge.first]
            val end = vertices[edge.second]
            val dy = end.y - start.y
            if (abs(dy) < 1e-9f) continue
            for (level in floatArrayOf(-yExtent, yExtent)) {
                val amount = (level - start.y) / dy
                if (amount >= 0f && amount <= 1f) include(start.lerp(end, amount))
            }
        }
        if (maxX < minX) return emptyList()

        val cameraCenterLane = floor(trackX / LANE_PITCH + 2.0 + 0.5).toInt()
        val minLane = max(
            cameraCenterLane - MAX_VISIBLE_LANES,
            floor((minX - CARD_HALF_WIDTH + trackX) / LANE_PITCH + 2.0).toInt() - 1,
        )
        val maxLane = min(
            cameraCenterLane + MAX_VISIBLE_LANES,
            ceil((maxX + CARD_HALF_WIDTH + trackX) / LANE_PITCH + 2.0).toInt() + 1,
        )
        val minRow = max(
            actorRow - MAX_VISIBLE_ROWS,
            floor((minZ - 0.6 - trackZ) / ROW_PITCH + 15.5).toInt() - 2,
        )
        val maxRow = min(
            actorRow + MAX_VISIBLE_ROWS,
            ceil((maxZ + 0.6 - trackZ) / ROW_PITCH + 15.5).toInt() + 2,
        )
        val result = ArrayList<CellCoord>()
        for (lane in minLane..maxLane) {
            if (overviewTarget && (overviewOrder.isEmpty() || abs(lane - cameraCenterLane) > OVERVIEW_VISIBLE_HALF_LANES)) continue
            val x = ((lane - 2) * LANE_PITCH - trackX).toFloat()
            for (row in minRow..maxRow) {
                val z = ((row - 15.5) * ROW_PITCH + trackZ).toFloat()
                if (frustum.intersectsAabb(
                        Vec3(x - CARD_HALF_WIDTH, -yExtent, z - CARD_HALF_DEPTH),
                        Vec3(x + CARD_HALF_WIDTH, yExtent, z + CARD_HALF_DEPTH),
                    )
                ) {
                    result.add(CellCoord(lane, row))
                }
            }
        }
        return result
    }

    /**
     * 构造上游 `NativeScene::emitArchiveMetadata` 的 3D 歌单文字与全息索引标尺：
     * 每条歌单文字平铺贴合在对应 CD 列的顶面（沿 +Z 展开、贴近 -X 唱片脊），
     * 左侧贯通全息直轨道 + 随排滑动的三位编号 + 固定于中心焦点槽的菱形/四角定位准星。
     */
    private fun buildOverview3dLocked(
        portrait: Boolean,
        cameraLane: Double,
        rackTransforms: Map<Int, Mat4>,
        coverage: Frustum,
    ): Overview3dData? {
        val overviewFade = smooth((overview - 0.06) / 0.84).toFloat()
        if (overviewFade <= 0.002f) return null
        val topY = 3.7f
        val bottomAlignX = -1.85f
        val labelHeight = if (portrait) 3.45f else 2.9f
        val labelWidth = labelHeight * Overview3dGlyphs.TILE_ASPECT
        val anchorLeftZ = (if (portrait) -6.25f else -5.8f) + (OVERVIEW_RAIL_SHIFT_Z * overview).toFloat()
        val localLabel = Mat4(
            floatArrayOf(
                0f, 0f, labelWidth, 0f,
                labelHeight, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                bottomAlignX, topY + 0.92f, anchorLeftZ + labelWidth * 0.5f, 1f,
            ),
        )
        val indexWidth = if (portrait) 2.95f else 3.6f
        val indexHeight = 2.2f
        val indexLocalCenterZ = if (portrait) -2.65f else -3.27f
        val indexRailU = 0.14f - 0.5f
        val railY = (-4.6 + settlingWave(0.0) + LANE_LIFT + topY + 0.92).toFloat()
        val cameraCenterLane = floor(cameraLane + 0.5).toInt()
        val rackBaseZ = rackTransforms[cameraCenterLane]?.m?.get(14)
            ?: rackTransforms[actorLane]?.m?.get(14)
            ?: (((actorRow - 15.5) * ROW_PITCH + trackZ).toFloat())
        val badgeCenterZ = rackBaseZ + indexLocalCenterZ
        val railZ = badgeCenterZ + indexRailU * indexWidth

        val minLane = cameraCenterLane - 4
        val maxLane = cameraCenterLane + 4

        val labels = ArrayList<OverviewHudLabelItem>(8)
        val badgeItems = ArrayList<OverviewIndexItem>(8)
        val radius = hypot(labelWidth, labelHeight) * 0.5f

        for (lane in minLane..maxLane) {
            val column = overviewColumnAtLaneLocked(lane) ?: continue
            val dist = abs(lane - cameraLane)
            val t = ((dist - 2.35) / (3.50 - 2.35)).coerceIn(0.0, 1.0)
            val fade = (1.0 - t * t * (3.0 - 2.0 * t)).toFloat()
            if (fade <= 0.01f) continue

            // 选中列只有单张抽出 CD 抬升了 actorLift；整列 CD 顶面仍在列基准高度，
            // 去掉 actorLift 后歌单文字严丝合缝贴在自己这列 CD 顶面，并与左侧 [003] 准星完全齐平。
            val rack = if (lane == actorLane) {
                Mat4.compose(
                    Vec3(
                        lastActorPos.x,
                        lastActorPos.y - actorLift.value.toFloat(),
                        lastActorPos.z,
                    ),
                )
            } else {
                rackTransforms[lane] ?: Mat4.compose(
                    Vec3(
                        ((lane - 2) * LANE_PITCH - trackX).toFloat(),
                        (-4.6 + fieldHeight(actorRow.toDouble(), lane.toDouble()) +
                            overviewRackOffset(lane, cameraLane)).toFloat(),
                        ((actorRow - 15.5) * ROW_PITCH + trackZ).toFloat(),
                    ),
                )
            }
            val labelModel = rack * localLabel
            val center = labelModel.transformPoint(Vec3(0f, 0f, 0f))
            if (!coverage.intersectsAabb(
                    Vec3(center.x - radius, center.y - 1f, center.z - radius),
                    Vec3(center.x + radius, center.y + 1f, center.z + radius),
                )
            ) {
                continue
            }
            val canonical = overviewCanonicalKeys.indexOf(column.key).let { if (it < 0) 1 else it + 1 }
            val selected = lane == actorLane
            labels += OverviewHudLabelItem(
                key = column.key,
                title = column.title,
                trackCount = column.count,
                number = canonical,
                isAlbum = column.isAlbum,
                selected = selected,
                lane = lane,
                model = labelModel,
                fade = fade,
            )

            val badgeX = ((lane - 2) * LANE_PITCH - trackX).toFloat() + bottomAlignX
            val indexModel = Mat4(
                floatArrayOf(
                    0f, 0f, indexWidth, 0f,
                    indexHeight, 0f, 0f, 0f,
                    0f, 1f, 0f, 0f,
                    badgeX, railY, badgeCenterZ, 1f,
                ),
            )
            badgeItems += OverviewIndexItem(
                model = indexModel,
                code = canonical.toFloat(),
                fade = fade,
                selection = if (selected) 1f else 0f,
            )

            if (fade > 0.05f) {
                overviewHitQuads += OverviewHitQuad(
                    model = indexModel,
                    inverseModel = indexModel.inverse(),
                    lane = lane,
                    minU = -0.54f,
                    maxU = 0.54f,
                    minV = -0.58f,
                    maxV = 0.58f,
                )
                var logicalAdvance = 64f
                for (ch in column.title.trim()) {
                    logicalAdvance += if (ch.code > 0x7f) 94f else 54f
                }
                val spanFraction = (max(440f, logicalAdvance) / Overview3dGlyphs.TILE_WIDTH.toFloat())
                    .coerceIn(0.18f, 1f)
                overviewHitQuads += OverviewHitQuad(
                    model = labelModel,
                    inverseModel = labelModel.inverse(),
                    lane = lane,
                    minU = -0.52f,
                    maxU = -0.5f + spanFraction,
                    minV = -0.52f,
                    maxV = 0.52f,
                )
            }
        }

        if (labels.isEmpty() && badgeItems.isEmpty()) return null

        val indexItems = ArrayList<OverviewIndexItem>(badgeItems.size + 14)
        val ribbonWidth = if (portrait) 0.78f else 0.90f
        fun railFadeAt(lanePos: Int): Float {
            val d = abs(lanePos - cameraLane)
            val t = ((d - 2.35) / (4.15 - 2.35)).coerceIn(0.0, 1.0)
            return (1.0 - t * t * (3.0 - 2.0 * t)).toFloat()
        }
        val railHalfSpan = OVERVIEW_VISIBLE_HALF_LANES
        for (segLane in (cameraCenterLane - railHalfSpan) until (cameraCenterLane + railHalfSpan)) {
            val fade0 = railFadeAt(segLane)
            val fade1 = railFadeAt(segLane + 1)
            if (fade0 <= 0.002f && fade1 <= 0.002f) continue
            val fromX = ((segLane - 2) * LANE_PITCH - trackX).toFloat() + bottomAlignX
            val toX = ((segLane + 1 - 2) * LANE_PITCH - trackX).toFloat() + bottomAlignX
            val segModel = Mat4(
                floatArrayOf(
                    0f, 0f, ribbonWidth, 0f,
                    toX - fromX, 0f, 0f, 0f,
                    0f, 1f, 0f, 0f,
                    (fromX + toX) * 0.5f, railY, railZ, 1f,
                ),
            )
            indexItems += OverviewIndexItem(
                model = segModel,
                code = -2f,
                fade = fade0,
                selection = fade1,
            )
        }
        indexItems.addAll(badgeItems)
        // 固定于中心焦点槽位的全息定位准星（菱形准星 + 四角定位框 + 引导条），滚动时编号平滑滑入框内。
        val fixedReticle = Mat4(
            floatArrayOf(
                0f, 0f, indexWidth, 0f,
                indexHeight, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                bottomAlignX, railY, badgeCenterZ, 1f,
            ),
        )
        indexItems += OverviewIndexItem(
            model = fixedReticle,
            code = -3f,
            fade = 1f,
            selection = 1f,
        )

        return Overview3dData(
            opacity = overviewFade,
            labels = labels,
            indexItems = indexItems,
        )
    }

    /** 上游 `NativeScene::archiveIndexPick`：三维射线与 3D 歌单名 / 编号标牌平面求交。 */
    private fun pickOverviewQuadLocked(x: Float, y: Float): Int? {
        if (!overviewTarget || overview <= 0.01 || overviewHitQuads.isEmpty()) return null
        val inverse = (lastProjection * lastView).inverse()
        val direction = (
            inverse.transformPoint(
                Vec3(
                    x / lastWidth * 2f - 1f,
                    -(y / lastHeight * 2f - 1f),
                    0.5f,
                ),
            ) - lastEye
            ).normalized()
        var nearest = Float.MAX_VALUE
        var hitLane: Int? = null
        for (entry in overviewHitQuads) {
            val localOrigin = entry.inverseModel.transformPoint(lastEye)
            val localDir = Vec3(
                entry.inverseModel.m[0] * direction.x + entry.inverseModel.m[4] * direction.y + entry.inverseModel.m[8] * direction.z,
                entry.inverseModel.m[1] * direction.x + entry.inverseModel.m[5] * direction.y + entry.inverseModel.m[9] * direction.z,
                entry.inverseModel.m[2] * direction.x + entry.inverseModel.m[6] * direction.y + entry.inverseModel.m[10] * direction.z,
            )
            if (abs(localDir.z) < 1e-7f) continue
            val t = -localOrigin.z / localDir.z
            if (t <= 0f) continue
            val u = localOrigin.x + localDir.x * t
            val v = localOrigin.y + localDir.y * t
            if (u < entry.minU || u > entry.maxU || v < entry.minV || v > entry.maxV) continue
            val worldHit = entry.model.transformPoint(Vec3(u, v, 0f))
            val distance = (worldHit - lastEye).length()
            if (distance in 5f..300f && distance < nearest) {
                nearest = distance
                hitLane = entry.lane
            }
        }
        return hitLane
    }

    /** 屏幕点拾取：反投影射线与可见实例 + 主体 + 归位卡片的包围盒求最近交点。 */
    private fun pickLocked(x: Float, y: Float): CellCoord? {
        if (columns.isEmpty() && overviewTempColumns.isNullOrEmpty()) return null
        val inverse = (lastProjection * lastView).inverse()
        val direction = (
            inverse.transformPoint(
                Vec3(
                    x / lastWidth * 2f - 1f,
                    -(y / lastHeight * 2f - 1f),
                    0.5f,
                ),
            ) - lastEye
            ).normalized()
        var nearest = Float.MAX_VALUE
        var result: CellCoord? = null
        for (index in drawnCells.indices) {
            val distance = rayCard(drawnMatrices[index], lastEye, direction) ?: continue
            if (distance < nearest) {
                nearest = distance
                result = drawnCells[index]
            }
        }
        val actorHit = rayCard(lastActorModel, lastEye, direction)
        if (actorHit != null && actorHit < nearest) {
            nearest = actorHit
            result = CellCoord(actorLane, actorRow)
        }
        for (actor in returning) {
            val hit = rayCard(actor.model, lastEye, direction) ?: continue
            if (hit < nearest) {
                nearest = hit
                result = actor.cell
            }
        }
        return result
    }

    /** 卡片局部包围盒（-2.8..2.8, -0.3..4.1, -1.2..1.2）的射线求交，返回射线参数。 */
    private fun rayCard(model: Mat4, origin: Vec3, direction: Vec3): Float? {
        val inverse = model.inverse()
        val localOrigin = inverse.transformPoint(origin)
        val localDirection = inverse.transformDirection(direction)
        var low = -1e30f
        var high = 1e30f
        val starts = floatArrayOf(localOrigin.x, localOrigin.y, localOrigin.z)
        val dirs = floatArrayOf(localDirection.x, localDirection.y, localDirection.z)
        val mins = floatArrayOf(-CARD_HALF_WIDTH, CARD_BOTTOM, -CARD_HALF_DEPTH)
        val maxs = floatArrayOf(CARD_HALF_WIDTH, CARD_TOP, CARD_HALF_DEPTH)
        for (axis in 0..2) {
            if (abs(dirs[axis]) < 1e-8f) {
                if (starts[axis] < mins[axis] || starts[axis] > maxs[axis]) return null
                continue
            }
            var first = (mins[axis] - starts[axis]) / dirs[axis]
            var last = (maxs[axis] - starts[axis]) / dirs[axis]
            if (first > last) {
                val swap = first
                first = last
                last = swap
            }
            low = max(low, first)
            high = min(high, last)
        }
        if (low > high || high < 0f) return null
        return max(low, 0f)
    }

    private fun nowMs(): Long = System.currentTimeMillis()

    private fun smooth(value: Double): Double {
        val c = value.coerceIn(0.0, 1.0)
        return c * c * c * (10.0 + c * (-15.0 + 6.0 * c))
    }

    private fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t

    private fun bell(v: Double, width: Double): Double = exp(-0.5 * (v / width) * (v / width))

    /** SceneMotion::settlingWave(distance, 26.56)。 */
    private fun settlingWave(distance: Double): Double {
        val age = 26.56 - 25.05 - abs(distance) * 0.065
        val envelope = max(-0.42, 2.15 - 0.17 * (sqrt(distance * distance + 1.0) - 1.0))
        val ring = if (age > 0) sin(age * 5.1) * exp(-age * 1.3) else 0.0
        return envelope * (smooth(age / 0.62) + 0.18 * ring * smooth(age / 0.16))
    }

    /** SceneMotion::archiveWave：开场扫描波。 */
    private fun archiveWave(row: Double, lane: Double, time: Double): Double {
        val elapsed = time - 22.0
        if (elapsed <= 0 || elapsed >= 4.35) return 0.0
        val phase = row + (lane - 2) * 0.65
        fun packet(distance: Double): Double = 2.5 * bell(distance, 3.8) - 0.58 * bell(distance - 6.0, 3.5)
        return smooth(elapsed / 0.32) * (
            packet(phase - (3.0 + elapsed * 19.0)) * (1.0 - smooth((elapsed - 2.15) / 0.65)) +
                packet(phase - (32.0 - (elapsed - 2.3) * 24.0)) * smooth((elapsed - 2.17) / 0.32) *
                (1.0 - smooth((elapsed - 3.5) / 0.85))
            )
    }

    /** SceneLifetime::returnAngleStep。 */
    private fun returnAngleStep(angle: Double, seconds: Double, reduced: Boolean): Double {
        if (seconds <= 0) return angle
        val next = angle * exp(-seconds * (if (reduced) RATE_REDUCED else RATE_RETURN_ANGLE))
        return if (abs(next) <= 0.001) 0.0 else next
    }

    /** SceneLifetime::returningLiftStep。 */
    private fun returningLiftStep(value: Double, seconds: Double, reduced: Boolean): Double {
        if (seconds <= 0) return value
        val next = value * exp(-seconds * (if (reduced) RATE_REDUCED else RATE_RETURN_LIFT))
        return if (abs(next) < CONVERGED) 0.0 else next
    }

    /**
     * NativeScene::field = SceneMotion::ArchiveField::sample（origin = 0，无俯瞰）+ 所在栏抬起。
     * 主体、归位卡片、实例卡与净空判定都走这里，保证同一栏的抬升一致。
     */
    private fun fieldHeight(row: Double, lane: Double): Double {
        val key = (lane.toLong() shl 32) or ((row * 2).toLong() and 0xFFFFFFFFL)
        fieldCache[key]?.let { return it }
        val height = archiveWave(row, lane, scanTime) * scanBlend
        val strength = lerp(0.25 + 0.75 * bell(lane - laneFocus.value, 0.55), 1.0, overview)
        val amp = breathingAmplitudeState.toDouble().coerceIn(0.0, 3.0)
        val overviewAmp = if (amp <= 1.0) amp else 1.0 + (amp - 1.0) * 0.6
        val breathingScale = lerp(2.4 * amp, 4.2 * overviewAmp, overview)
        val breathing = (
            0.075 * sin(breathingPhase * 2.0 * PI / 8.0 + row * 0.3 - lane * 0.45) +
                0.027 * sin(breathingPhase * 2.0 * PI / 13.0 - row * 0.17 + lane * 0.3)
            ) * idleGain * breathingScale
        var ripple = 0.0
        if (!reducedMotion) {
            for (pulse in pulses) {
                val age = simTimeSec - pulse.time
                if (age < 0 || age > PULSE_LIFE) continue
                val distance = hypot(row - pulse.cell.row, (lane - pulse.cell.lane) * 2.2)
                val phase = distance - age * 8.0
                ripple += 0.8 * smooth(age / 0.2) * exp(-age * 1.15) * cos(phase * 0.58) * bell(phase, 3.4)
            }
        }
        val value = height + settlingWave(row - shoulder.value) * strength + breathing +
            ripple.coerceIn(-0.6, 0.6) * pulseGain + (laneLifts[lane.toInt()] ?: 0.0)
        fieldCache[key] = value
        return value
    }
}

/** SceneMotion::ease（顶层：ThemeWave 等嵌套类也要用）。 */
private fun ease(value: Double): Double {
    val c = value.coerceIn(0.0, 1.0)
    return c * c * (3.0 - 2.0 * c)
}
