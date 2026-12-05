package rhine.music.database.kotlin.scene3d

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent

/**
 * 3D CD 架触控视图：
 * 单指拖拽在「栏 + 行」两条轨道上跟手移动视野（松手带惯性并吸附到格位），
 * 单击拾取某个 CD，详情态横向拖拽旋转当前 CD；多指落下时结束单指手势。
 */
class OpticalArchiveGlView(
    context: Context,
    controller: OpticalSceneController,
) : GLSurfaceView(context) {
    val renderer = OpticalArchiveRenderer(context, controller)

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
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
