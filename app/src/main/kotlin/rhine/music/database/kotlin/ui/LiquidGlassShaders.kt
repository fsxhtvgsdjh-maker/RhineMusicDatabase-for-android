package rhine.music.database.kotlin.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Android 13+ (API 33+) AGSL 液态玻璃着色器与全版本通用的融球几何/物理辅助函数。
 *
 * - [DOCK_BACKDROP_AGSL]：对底部主胶囊 + 右侧圆形搜索键执行 smooth-minimum (smin) 融球混合、
 *   9 抽头磨砂模糊、边缘凸面折射、微弱 RGB 色散与方向性高光焦散。
 * - [DROPLET_LENS_AGSL]：对拖动中的液滴气泡叠加真实光学凸透镜放大、弯月面折射弯曲与色散。
 * - API 28–32 自动回退至 [buildMetaballDockPath] + GLES3 3D 融球 / Compose 双层放大裁切。
 */
internal object LiquidGlassShaders {

    /** 底部主胶囊与搜索圆键的 smin 融球（配合前置原生高斯模糊链）+ 折射 + 色散 + 边缘焦散（AGSL / SkSL）。 */
    const val DOCK_BACKDROP_AGSL = """
uniform shader content;
uniform float2 uSize;
uniform float4 uPillRect;
uniform float3 uCircle;
uniform float uMergeK;
uniform float uCornerR;

float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float smin(float a, float b, float k) {
    if (k <= 0.001) {
        return min(a, b);
    }
    float h = max(k - abs(a - b), 0.0) / k;
    return min(a, b) - h * h * k * 0.25;
}

float sdDock(float2 pos) {
    float2 pCenter = (uPillRect.xy + uPillRect.zw) * 0.5;
    float2 pHalf = max((uPillRect.zw - uPillRect.xy) * 0.5, float2(1.0));
    float r = clamp(uCornerR, 0.0, min(pHalf.x, pHalf.y));
    float dPill = sdRoundBox(pos - pCenter, pHalf, r);
    if (uCircle.z > 0.5) {
        float dCirc = length(pos - uCircle.xy) - uCircle.z;
        return smin(dPill, dCirc, max(uMergeK, 0.0));
    }
    return dPill;
}

float2 sdNormal(float2 pos) {
    float eps = 1.0;
    float dx = sdDock(pos + float2(eps, 0.0)) - sdDock(pos - float2(eps, 0.0));
    float dy = sdDock(pos + float2(0.0, eps)) - sdDock(pos - float2(0.0, eps));
    float2 g = float2(dx, dy);
    return g / max(length(g), 0.0001);
}

half4 main(float2 fragCoord) {
    float d = sdDock(fragCoord);
    float dShadow = sdDock(fragCoord - float2(0.0, 4.0));
    float shadowA = (dShadow > 0.0) ? exp(-dShadow * 0.095) * 0.28 : 0.0;
    if (d > 1.5) {
        return half4(0.0, 0.0, 0.0, half(shadowA));
    }

    float2 maxP = max(uSize - float2(1.0), float2(1.0));
    float bevelBand = clamp(min(uCornerR, 28.0) * 0.82, 8.0, 28.0);
    float edge = 1.0 - smoothstep(-bevelBand, 0.0, d);
    float bevel = pow(max(edge, 0.0001), 2.3);
    float2 n = sdNormal(fragCoord);
    float2 refractOff = -n * bevel * 13.0;
    float2 disp = -n * bevel * 2.0;

    float2 basePos = clamp(fragCoord + refractOff, float2(0.0), maxP);
    half3 cR = content.eval(clamp(basePos + disp, float2(0.0), maxP)).rgb;
    half3 cG = content.eval(basePos).rgb;
    half3 cB = content.eval(clamp(basePos - disp, float2(0.0), maxP)).rgb;
    half3 refracted = half3(cR.r, cG.g, cB.b);

    float luma = dot(float3(refracted), float3(0.2126, 0.7152, 0.0722));
    refracted = mix(half3(luma), refracted, 1.25);

    half3 baseTint = half3(0.068, 0.102, 0.175);
    half3 glassRgb = mix(refracted, baseTint, mix(0.42, 0.28, edge));

    float height = max(uPillRect.w - uPillRect.y, 1.0);
    float localTop = clamp((fragCoord.y - uPillRect.y) / height, 0.0, 1.0);
    glassRgb += half3(0.90, 0.95, 1.0) * (1.0 - localTop) * 0.055;

    float rim = exp(-abs(d) * 0.78);
    float innerCaustic = smoothstep(-5.5, -1.0, d) * smoothstep(0.0, -1.4, d);
    float keyLight = pow(max(dot(n, normalize(float2(-0.68, -0.73))), 0.0), 1.8);
    float fillLight = pow(max(dot(n, normalize(float2(0.68, 0.73))), 0.0), 2.2);
    half3 rimCol = half3(0.90, 0.95, 1.0);
    glassRgb += rimCol * (rim * (0.14 + 0.56 * keyLight + 0.26 * fillLight) + innerCaustic * 0.18);

    float cov = smoothstep(1.2, -1.2, d);
    half outA = max(half(shadowA), half(cov));
    half3 outRgb = mix(half3(0.0), glassRgb, cov);
    return half4(outRgb, outA);
}
"""

    /** 拖动液滴气泡的光学凸透镜放大 + 弯月面边缘折射 + RGB 色散 + 高光环（AGSL / SkSL）。 */
    const val DROPLET_LENS_AGSL = """
uniform shader content;
uniform float2 uSize;
uniform float4 uLensRect;
uniform float uLensR;
uniform float uLift;
uniform float uDensity;

float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float sdLens(float2 pos) {
    float2 halfSize = max(uLensRect.zw, float2(1.0));
    float r = clamp(uLensR, 0.0, min(halfSize.x, halfSize.y));
    return sdRoundBox(pos - uLensRect.xy, halfSize, r);
}

float2 sdLensNormal(float2 pos) {
    float eps = 1.0;
    float dx = sdLens(pos + float2(eps, 0.0)) - sdLens(pos - float2(eps, 0.0));
    float dy = sdLens(pos + float2(0.0, eps)) - sdLens(pos - float2(0.0, eps));
    float2 g = float2(dx, dy);
    return g / max(length(g), 0.0001);
}

half4 main(float2 fragCoord) {
    half4 base = content.eval(fragCoord);
    float d = sdLens(fragCoord);
    float dens = max(uDensity, 0.5);
    float lift = clamp(uLift, 0.0, 1.0);

    float shadowA = 0.0;
    if (d > 0.0 && lift > 0.01) {
        shadowA = exp(-d * 0.14 / dens) * 0.24 * lift;
    }
    half3 underRgb = base.rgb * (1.0 - shadowA);
    half underA = max(base.a, half(shadowA));
    if (d > 1.5) {
        return half4(underRgb, underA);
    }

    float2 maxP = max(uSize - float2(1.0), float2(1.0));
    float zoom = mix(0.96, 0.89, lift);
    float2 sampleBase = uLensRect.xy + (fragCoord - uLensRect.xy) * zoom;

    float minHalf = min(uLensRect.z, uLensRect.w);
    float bevelBand = min(18.0 * dens, minHalf * 0.85);
    float edge = 1.0 - smoothstep(-bevelBand, 0.0, d);
    float bevel = pow(max(edge, 0.0001), 2.2);
    float2 n = sdLensNormal(fragCoord);
    float2 refractOff = -n * bevel * mix(3.0, 8.5, lift) * dens;
    float2 disp = -n * bevel * mix(0.45, 1.35, lift) * dens;

    half4 cR = content.eval(clamp(sampleBase + refractOff + disp, float2(0.0), maxP));
    half4 cG = content.eval(clamp(sampleBase + refractOff, float2(0.0), maxP));
    half4 cB = content.eval(clamp(sampleBase + refractOff - disp, float2(0.0), maxP));
    half3 lensRgb = half3(cR.r, cG.g, cB.b);

    // 液滴通透冷白高光膜（抬起越明显，光学玻璃质感越强）。
    float localTop = clamp((fragCoord.y - (uLensRect.y - uLensRect.w)) / max(uLensRect.w * 2.0, 1.0), 0.0, 1.0);
    lensRgb += half3(0.88, 0.94, 1.0) * (1.0 - localTop) * mix(0.03, 0.095, lift);
    lensRgb = mix(lensRgb, lensRgb + half3(0.04, 0.08, 0.14), lift * 0.35);

    float rim = exp(-abs(d) * 0.72 / dens);
    float innerCaustic = smoothstep(-4.8 * dens, -0.8 * dens, d) * smoothstep(0.0, -1.2 * dens, d);
    float keyLight = pow(max(dot(n, normalize(float2(-0.68, -0.73))), 0.0), 1.8);
    float fillLight = pow(max(dot(n, normalize(float2(0.68, 0.73))), 0.0), 2.2);
    half3 rimCol = mix(half3(0.92, 0.96, 1.0), half3(0.54, 0.80, 1.0), 0.25 * lift);
    lensRgb += rimCol * (rim * (0.16 + 0.62 * keyLight + 0.28 * fillLight) * mix(0.55, 1.0, lift) + innerCaustic * 0.22 * lift);

    float cov = smoothstep(1.2, -1.2, d);
    half outA = max(underA, half(cG.a * cov));
    half3 outRgb = mix(underRgb, lensRgb, cov);
    return half4(outRgb, outA);
}
"""

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun compileDockBackdropShader(): RuntimeShader? = runCatching {
        RuntimeShader(DOCK_BACKDROP_AGSL)
    }.getOrNull()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun compileDropletLensShader(): RuntimeShader? = runCatching {
        RuntimeShader(DROPLET_LENS_AGSL)
    }.getOrNull()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createDockBackdropRenderEffect(
        shader: RuntimeShader,
        width: Float,
        height: Float,
        pillLeft: Float,
        pillTop: Float,
        pillRight: Float,
        pillBottom: Float,
        circleCx: Float,
        circleCy: Float,
        circleRadius: Float,
        mergeK: Float,
        cornerR: Float,
        blurStep: Float,
    ): RenderEffect? = runCatching {
        shader.setFloatUniform("uSize", max(width, 1f), max(height, 1f))
        shader.setFloatUniform("uPillRect", pillLeft, pillTop, pillRight, pillBottom)
        shader.setFloatUniform("uCircle", circleCx, circleCy, circleRadius)
        shader.setFloatUniform("uMergeK", max(mergeK, 0f))
        shader.setFloatUniform("uCornerR", max(cornerR, 0f))
        val blurR = max(blurStep, 1f)
        val shaderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
        val blurEffect = RenderEffect.createBlurEffect(blurR, blurR, Shader.TileMode.CLAMP)
        RenderEffect.createChainEffect(shaderEffect, blurEffect)
    }.getOrNull()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createDropletLensRenderEffect(
        shader: RuntimeShader,
        width: Float,
        height: Float,
        centerX: Float,
        centerY: Float,
        halfW: Float,
        halfH: Float,
        cornerR: Float,
        lift: Float,
        density: Float,
    ): RenderEffect? = runCatching {
        shader.setFloatUniform("uSize", max(width, 1f), max(height, 1f))
        shader.setFloatUniform("uLensRect", centerX, centerY, max(halfW, 1f), max(halfH, 1f))
        shader.setFloatUniform("uLensR", max(cornerR, 0f))
        shader.setFloatUniform("uLift", lift.coerceIn(0f, 1f))
        shader.setFloatUniform("uDensity", max(density, 0.5f))
        RenderEffect.createRuntimeShaderEffect(shader, "content")
    }.getOrNull()

    /**
     * 计算液滴靠近主胶囊 ↔ 搜索圆键间隙时的融球强度（像素）。
     * 静息态（lift <= 0.05）保持主胶囊与搜索圆键清晰分离；按住/拖动并靠近间隙时平滑熔接至 0.72 * circleRadiusPx。
     */
    fun computeMetaballMergePx(
        dropletRightPx: Float,
        circleLeftPx: Float,
        circleRadiusPx: Float,
        lift: Float,
    ): Float {
        if (circleRadiusPx <= 0f) return 0f
        val liftT = ((lift - 0.05f) / 0.40f).coerceIn(0f, 1f)
        if (liftT <= 0f) return 0f
        val dist = abs(circleLeftPx - dropletRightPx)
        val range = circleRadiusPx * 1.45f
        if (dist >= range) return 0f
        val t = (1f - dist / range).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        val liftGate = liftT * liftT * (3f - 2f * liftT)
        return (smooth * circleRadiusPx * 0.72f * liftGate).coerceIn(0f, circleRadiusPx * 0.72f)
    }

    /** 根据水平拖动速度（px/s）计算果冻拉伸系数，钳制在 [0f, 0.24f]。 */
    fun computeDropletVelocityStretch(velocityPxPerSec: Float, lift: Float): Float {
        val raw = (abs(velocityPxPerSec) / 2800f) * lift.coerceIn(0f, 1f) * 0.24f
        return raw.coerceIn(0f, 0.24f)
    }

    /**
     * API 28–32 降级用：通过布尔并集（UNION）构造主胶囊 + 右侧圆形搜索键 + 可选贝塞尔液桥的单轮廓路径，
     * 避免描边时出现内部交叉线。
     */
    fun buildMetaballDockPath(
        pillRect: Rect,
        circleCenter: Offset,
        circleRadius: Float,
        mergePx: Float,
    ): Path {
        val pillR = min(pillRect.width, pillRect.height) * 0.5f
        val pillPath = Path().apply {
            addRoundRect(RoundRect(pillRect, CornerRadius(pillR, pillR)))
        }
        if (circleRadius <= 0.5f) return pillPath
        val circlePath = Path().apply {
            addOval(
                Rect(
                    left = circleCenter.x - circleRadius,
                    top = circleCenter.y - circleRadius,
                    right = circleCenter.x + circleRadius,
                    bottom = circleCenter.y + circleRadius,
                ),
            )
        }
        var result = Path.combine(PathOperation.Union, pillPath, circlePath)
        if (mergePx > 1f) {
            val gapHalf = (circleCenter.x - circleRadius - pillRect.right) * 0.5f
            val midX = pillRect.right + gapHalf
            val neckFactor = (mergePx / max(circleRadius * 0.72f, 1f)).coerceIn(0f, 1f)
            val neckHalfH = circleRadius * (0.28f + 0.34f * neckFactor)
            val anchorXLeft = (pillRect.right - circleRadius * 0.45f).coerceAtLeast(pillRect.left + pillR * 0.5f)
            val anchorXRight = circleCenter.x - circleRadius * 0.42f
            val topEdgeY = circleCenter.y - circleRadius * 0.62f
            val bottomEdgeY = circleCenter.y + circleRadius * 0.62f
            val bridge = Path().apply {
                moveTo(anchorXLeft, topEdgeY)
                quadraticTo(midX, circleCenter.y - neckHalfH, anchorXRight, topEdgeY)
                lineTo(anchorXRight, bottomEdgeY)
                quadraticTo(midX, circleCenter.y + neckHalfH, anchorXLeft, bottomEdgeY)
                close()
            }
            result = Path.combine(PathOperation.Union, result, bridge)
        }
        return result
    }
}
