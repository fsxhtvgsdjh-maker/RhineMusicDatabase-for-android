package rhine.music.database.kotlin.scene3d

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.VelocityTracker

class OpticalArchiveGlView(
    context: Context,
    controller: OpticalSceneController,
) : GLSurfaceView(context) {
    val renderer = OpticalArchiveRenderer(context, controller)
    private var lastY = 0f
    private var velocityTracker: VelocityTracker? = null

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastY = event.y
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                renderer.controller.onDragStart()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dy = event.y - lastY
                lastY = event.y
                renderer.controller.onDragDelta(dy, height.toFloat())
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vy = velocityTracker?.yVelocity ?: 0f
                renderer.controller.onDragEnd(vy, height.toFloat())
                velocityTracker?.recycle()
                velocityTracker = null
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
