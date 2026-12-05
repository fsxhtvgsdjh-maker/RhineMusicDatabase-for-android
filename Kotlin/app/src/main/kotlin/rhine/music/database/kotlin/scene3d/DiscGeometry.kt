package rhine.music.database.kotlin.scene3d

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 纯 Kotlin 参量化生成光学 CD 盘面、银盘本体与中心透明轴心几何体。
 * 保持与 Qt/src/DiscGeometry.cpp 完全一致的圆心、半径和 UV 映射公式。
 */
object DiscGeometry {
    const val CENTER_X = 0f
    const val CENTER_Y = 1.85f
    const val RADIUS = 1.57f
    const val PRINT_RADIUS = 1.51f
    const val HUB_RADIUS = 0.23f
    const val HOLE_RADIUS = 0.085f
    const val SEGMENTS = 192

    class Mesh(val vertices: FloatArray) {
        val vertexCount: Int get() = vertices.size / 8
    }

    fun annulus(
        inner: Float,
        outer: Float,
        front: Float,
        back: Float,
        solid: Boolean = true,
    ): Mesh {
        val floatsPerSegment = if (solid) 24 * 8 else 6 * 8
        val data = FloatArray(SEGMENTS * floatsPerSegment)
        var cursor = 0

        fun emitVertex(p: Vec3, n: Vec3) {
            data[cursor++] = p.x
            data[cursor++] = p.y
            data[cursor++] = p.z
            data[cursor++] = n.x
            data[cursor++] = n.y
            data[cursor++] = n.z
            data[cursor++] = 0.5f + (p.x - CENTER_X) / (2f * PRINT_RADIUS)
            data[cursor++] = 0.5f + (p.y - CENTER_Y) / (2f * PRINT_RADIUS)
        }

        fun emitTriangle(a: Vec3, b: Vec3, c: Vec3, n: Vec3) {
            emitVertex(a, n)
            emitVertex(b, n)
            emitVertex(c, n)
        }

        fun point(radius: Float, angle: Float, z: Float): Vec3 =
            Vec3(CENTER_X + radius * cos(angle), CENTER_Y + radius * sin(angle), z)

        val frontN = Vec3(0f, 0f, 1f)
        val backN = Vec3(0f, 0f, -1f)

        for (i in 0 until SEGMENTS) {
            val a = (2.0 * PI * i / SEGMENTS).toFloat()
            val b = (2.0 * PI * (i + 1) / SEGMENTS).toFloat()
            val p = point(inner, a, front)
            val q = point(outer, a, front)
            val r = point(outer, b, front)
            val s = point(inner, b, front)
            emitTriangle(p, q, r, frontN)
            emitTriangle(p, r, s, frontN)
            if (!solid) continue

            val pb = point(inner, a, back)
            val qb = point(outer, a, back)
            val rb = point(outer, b, back)
            val sb = point(inner, b, back)
            emitTriangle(pb, rb, qb, backN)
            emitTriangle(pb, sb, rb, backN)

            val mid = (a + b) * 0.5f
            val radial = Vec3(cos(mid), sin(mid), 0f)
            emitTriangle(q, qb, rb, radial)
            emitTriangle(q, rb, r, radial)
            emitTriangle(p, sb, pb, -radial)
            emitTriangle(p, s, sb, -radial)
        }
        return Mesh(data)
    }

    fun plane(x0: Float, y0: Float, x1: Float, y1: Float, z: Float): Mesh {
        val pts = arrayOf(
            x0 to y0, x1 to y0, x1 to y1,
            x0 to y0, x1 to y1, x0 to y1,
        )
        val data = FloatArray(pts.size * 8)
        var cursor = 0
        for ((vx, vy) in pts) {
            data[cursor++] = vx
            data[cursor++] = vy
            data[cursor++] = z
            data[cursor++] = 0f
            data[cursor++] = 0f
            data[cursor++] = 1f
            data[cursor++] = 0f
            data[cursor++] = 0f
        }
        return Mesh(data)
    }
}
