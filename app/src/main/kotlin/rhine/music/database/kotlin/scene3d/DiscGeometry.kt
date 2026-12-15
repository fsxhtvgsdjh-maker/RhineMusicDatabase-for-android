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

    /**
     * 曲目标签（贴纸）平面的卡片局部平移，对应 Qt SceneAppearance.cpp 里该部件的 localMatrix。
     */
    const val LABEL_OFFSET_X = -1.36f
    const val LABEL_OFFSET_Y = 3.04f
    const val LABEL_OFFSET_Z = 0.255f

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

    /**
     * 带 UV 的平面，与 Qt/src/RhiScene.cpp 的 plane(x0, y0, x1, y1, z, ux, uy, uw, uh) 完全一致：
     * u = (x - ux) / uw，v = (y - uy) / uh；v = 0 在下边（y0），v = 1 在上边（y1）。
     * 顶点顺序与上面的 plane() 相同：两组三角形，法线 +Z。
     */
    fun planeUv(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        z: Float,
        ux: Float,
        uy: Float,
        uw: Float,
        uh: Float,
    ): Mesh {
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
            data[cursor++] = if (uw != 0f) (vx - ux) / uw else 0f
            data[cursor++] = if (uh != 0f) (vy - uy) / uh else 0f
        }
        return Mesh(data)
    }

    /**
     * CD 盒左侧面（封条）的曲名平面：贴在盒子左侧外表面（x = -2.506，略外于盒体 -2.5 与玻璃封条），
     * 沿高度 y 0.02..3.68、深度 z -0.145..0.185 展开；u 沿深度、v 沿高度（v=0 在底端）。
     */
    fun spinePlane(): Mesh {
        val x = -2.506f
        val y0 = 0.02f
        val y1 = 3.68f
        val z0 = -0.145f
        val z1 = 0.185f
        val pts = arrayOf(
            Triple(y0, z0, floatArrayOf(0f, 0f)),
            Triple(y0, z1, floatArrayOf(1f, 0f)),
            Triple(y1, z1, floatArrayOf(1f, 1f)),
            Triple(y0, z0, floatArrayOf(0f, 0f)),
            Triple(y1, z1, floatArrayOf(1f, 1f)),
            Triple(y1, z0, floatArrayOf(0f, 1f)),
        )
        val data = FloatArray(pts.size * 8)
        var cursor = 0
        for ((vy, vz, uv) in pts) {
            data[cursor++] = x
            data[cursor++] = vy
            data[cursor++] = vz
            data[cursor++] = -1f
            data[cursor++] = 0f
            data[cursor++] = 0f
            data[cursor++] = uv[0]
            data[cursor++] = uv[1]
        }
        return Mesh(data)
    }

    /**
     * CD 盒正面的曲目标签（贴纸）平面。
     *
     * Qt 侧由两段拼成：
     *  - 网格 musicLabelPlane = plane(-.83, .07, -.03, .29, 0, -.83, .07, .8, .22)（RhiScene.cpp）；
     *  - 卡片局部平移 (-1.36, 3.04, 0.255)（SceneAppearance.cpp 里该部件的 localMatrix）。
     *
     * 合起来落在卡片局部坐标 x ∈ [-2.19, -1.39]、y ∈ [3.11, 3.33]、z = 0.255，
     * 也就是盒子正面左上角那块 0.8 × 0.22 的贴纸位置（外壳正面在 z = 0.222）。
     * 平移只改顶点位置，UV 保持 0..1 不变。
     */
    fun musicLabelPlane(): Mesh {
        val mesh = planeUv(-0.83f, 0.07f, -0.03f, 0.29f, 0f, -0.83f, 0.07f, 0.8f, 0.22f)
        val data = mesh.vertices
        var cursor = 0
        while (cursor < data.size) {
            data[cursor] += LABEL_OFFSET_X
            data[cursor + 1] += LABEL_OFFSET_Y
            data[cursor + 2] += LABEL_OFFSET_Z
            cursor += 8
        }
        return mesh
    }
}
