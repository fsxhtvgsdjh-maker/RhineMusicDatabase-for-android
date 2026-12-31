package rhine.music.database.kotlin.scene3d

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import rhine.music.database.kotlin.ui.MainNavTab

/**
 * 判断 3D 光学资料库场景是否已被上层不透明界面完全遮挡。
 * 遮挡时暂停触发 GL 出帧（保留 EGL 上下文与 Surface，切回零黑屏），消除设置/发现/检索等页面滑动时的 GPU 竞争与掉帧。
 */
internal fun isArchiveSceneOccluded(
    wideNow: Boolean,
    isGlassTheme: Boolean,
    activeNavTab: MainNavTab,
    showInitOverlay: Boolean,
    showQueue: Boolean,
    showLyricsPage: Boolean,
    showCachedPage: Boolean,
    showComments: Boolean,
    showPlaylistManager: Boolean,
    hasPlaylistPicker: Boolean,
    hasArtistOverlay: Boolean,
    hasAlbumOverlay: Boolean,
    showPlatformPicker: Boolean,
    showLoginOverlay: Boolean,
    collectionOverviewActive: Boolean,
    detailUiProgress: Float,
    isDetail: Boolean = false,
): Boolean {
    if (showInitOverlay) return false
    if (showQueue) return true
    if (showCachedPage || showComments || showPlaylistManager || hasPlaylistPicker ||
        hasArtistOverlay || hasAlbumOverlay || showPlatformPicker || showLoginOverlay
    ) {
        return true
    }
    if (showLyricsPage) return !wideNow && !isGlassTheme
    if (!wideNow && !collectionOverviewActive && !isDetail && detailUiProgress <= 0.001f && activeNavTab != MainNavTab.ARCHIVE) {
        return true
    }
    return false
}

/**
 * 3D CD 架触控视图：
 * 单指拖拽在「栏 + 行」两条轨道上跟手移动视野（松手带惯性并吸附到格位），
 * 单击拾取某个 CD，详情态横向拖拽可旋转检视 CD 盒（镜头保持固定不跟转）；多指落下时结束单指手势。
 *
 * 渲染按需触发（RENDERMODE_WHEN_DIRTY）：只有场景还在动、或封面 / 标签等资源发生变化
 * 才会要下一帧；完全静止时进入 0 FPS。宿主在后台调 [onPause] 暂停渲染，
 * 回到前台调 [onResume] 恢复并至少重绘一帧。
 *
 * 续帧链不能断：控制器与渲染器都靠失效回调向本视图要下一帧（见 [attachInvalidate]）。
 * 暂停时**不**解除回调——暂停态下 `requestRender()` 只是置位，GL 线程不会出帧，
 * 解除反而会让「场景还在动 → 要下一帧」断链（开屏时间轴会永远停在半路）。
 * 只有视图真正离开窗口才解除，并且只解除本视图自己注册的那一个，
 * 避免旧视图把新视图刚注册的回调抹掉。
 */
class OpticalArchiveGlView(
    context: Context,
    controller: OpticalSceneController,
) : GLSurfaceView(context) {
    val renderer = OpticalArchiveRenderer(context, controller)

    /** 本视图自己的失效回调：每次构造都新建，解除时按身份比对。 */
    private val invalidate: () -> Unit = {
        if (sceneOccludedState && !renderer.autoBenchmarkActive) {
            dirtyWhileOccluded = true
        } else {
            requestRender()
        }
    }

    @Volatile
    private var sceneOccludedState: Boolean = false

    @Volatile
    private var dirtyWhileOccluded: Boolean = false

    /** 3D 场景是否被不透明上层页面完全覆盖：为真时阻止触发新帧，解除时立即补绘一帧恢复动画。 */
    var sceneOccluded: Boolean
        get() = sceneOccludedState
        set(value) {
            if (sceneOccludedState == value) return
            sceneOccludedState = value
            renderer.renderPaused = value
            if (!value) {
                dirtyWhileOccluded = false
                requestRender()
            }
        }

    private fun requestRenderIfVisible() {
        if (sceneOccludedState && !renderer.autoBenchmarkActive) {
            dirtyWhileOccluded = true
        } else {
            requestRender()
        }
    }

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        // 暂停时保留 EGL 上下文：回到前台不必重建纹理 / 着色器，恢复更快。
        // 真的丢了上下文也没关系：渲染器在 onSurfaceCreated 里会把所有句柄作废重建。
        setPreserveEGLContextOnPause(true)
        setRenderer(renderer)
        // 按需渲染：场景静止时不再出帧（闲置 0 FPS）。
        renderMode = RENDERMODE_WHEN_DIRTY
        attachInvalidate()
        requestRender()
    }

    /** 注册失效回调：控制器与渲染器的任何改动都只触发一次重绘。 */
    private fun attachInvalidate() {
        renderer.controller.onInvalidate = invalidate
        renderer.onInvalidate = invalidate
    }

    /** 解除失效回调：只清掉仍然是本视图注册的那一个。 */
    private fun detachInvalidate() {
        if (renderer.controller.onInvalidate === invalidate) renderer.controller.onInvalidate = null
        if (renderer.onInvalidate === invalidate) renderer.onInvalidate = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attachInvalidate()
        requestRenderIfVisible()
    }

    override fun onDetachedFromWindow() {
        detachInvalidate()
        super.onDetachedFromWindow()
    }

    override fun onResume() {
        super.onResume()
        attachInvalidate()
        // 恢复后至少重绘一帧（若当前未被上层不透明页面遮挡）。
        requestRenderIfVisible()
    }

    override fun onPause() {
        // 刻意不解除失效回调：暂停态下 requestRender() 只是置位，不会让 GL 线程出帧；
        // 解除会让续帧链断掉，回到前台前场景就再也拿不到下一帧。
        super.onPause()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) {
            // 兜底：万一宿主只调了 onPause 没有调 onResume，窗口重新获得焦点时补回回调。
            attachInvalidate()
            requestRenderIfVisible()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sceneOccludedState) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                renderer.controller.onPointerDown(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                renderer.controller.onPointerCancel()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                renderer.controller.onPointerMove(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP -> {
                renderer.controller.onPointerUp(event.x, event.y, cancelled = false)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                renderer.controller.onPointerUp(event.x, event.y, cancelled = true)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
