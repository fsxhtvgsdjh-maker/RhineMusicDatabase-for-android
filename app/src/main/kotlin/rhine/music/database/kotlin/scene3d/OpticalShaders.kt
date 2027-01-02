package rhine.music.database.kotlin.scene3d

/**
 * 纯 GLSL ES 3.00（#version 300 es）着色器源码。
 * 直接由 opticalCommon.glsl / opticalGeometry.vert / opticalSurfaceNoMrt.frag / opticalFinalFragment.frag 重写，
 * 保留同一套烘焙三维光场、法线响应解码、磨砂光学外壳与 ACES 色调映射公式。
 */
object OpticalShaders {
    private const val COMMON_BLOCK = """
const float PI = 3.141592653589793;
struct Globals {
    mat4 view;
    mat4 projection;
    mat4 shadow;
    mat4 inverseProjection;
    mat4 aoProjection;
    mat4 aoInverseProjection;
    vec4 eye;
    vec4 fogColor;
    vec4 fog;
    vec4 viewport;
    vec4 clip;
};
struct Surface {
    vec4 color;
    vec4 physical;
    vec4 optics;
    vec4 attenuation;
    vec4 extra;
    vec4 flags;
    vec4 darkColor;
    vec4 emission;
};
layout(std140) uniform GlobalBlock {
    Globals g;
    mat4 correction;
    vec4 backend;
    mat4 emitterWorld;
    mat4 emitterInverse;
    vec4 opticalLight;
    vec4 emissionColor;
    vec4 normalParams;
    vec4 archiveHoverLight;
};
vec3 archiveHoverGlow(vec3 color, vec3 world) {
    if (archiveHoverLight.z <= 0.0001) {
        return color;
    }
    vec2 offset = world.xz - archiveHoverLight.xy;
    float edge = 1.0 - smoothstep(2.3, 2.65, abs(offset.x));
    float halo = exp2(-dot(offset * vec2(0.07, 0.14), offset));
    vec3 tint = mix(vec3(1.0, 0.76, 0.46), vec3(0.46, 0.75, 1.0), archiveHoverLight.w);
    float luminance = max(dot(color, vec3(0.2126, 0.7152, 0.0722)), 0.0);
    vec3 night = color + tint * (0.14 + 0.85 * luminance) / (1.0 + 2.0 * luminance);
    vec3 day = color * vec3(1.0, 0.70, 0.32) + vec3(0.62, 0.28, 0.08);
    return mix(color, mix(day, night, g.viewport.z), archiveHoverLight.z * edge * halo);
}
vec2 rtUV(vec2 uv) {
    return backend.x > 0.5 ? vec2(uv.x, 1.0 - uv.y) : uv;
}
#define saturate(x) clamp(x, 0.0, 1.0)
float srgb(float v) {
    return v <= 0.04045 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4);
}
vec3 linearColor(vec3 v) {
    return vec3(srgb(v.x), srgb(v.y), srgb(v.z));
}
vec3 outputColor(vec3 x) {
    return mix(1.055 * pow(max(x, 0.0), vec3(1.0 / 2.4)) - 0.055, 12.92 * x, lessThanEqual(x, vec3(0.0031308)));
}
vec3 aces(vec3 c, float exposure) {
    c *= exposure / 0.6;
    mat3 acesInput = mat3(
        vec3(0.59719, 0.076, 0.02840),
        vec3(0.35458, 0.90834, 0.13383),
        vec3(0.04823, 0.01566, 0.83777)
    );
    mat3 acesOutput = mat3(
        vec3(1.60475, -0.10208, -0.00327),
        vec3(-0.53108, 1.10813, -0.07276),
        vec3(-0.07367, -0.00605, 1.07602)
    );
    c = acesInput * c;
    vec3 a = c * (c + 0.0245786) - 0.000090537;
    vec3 b = c * (0.983729 * c + 0.4329510) + 0.238081;
    return saturate(acesOutput * (a / b));
}
float getFace(vec3 d) {
    vec3 a = abs(d);
    if (a.x > a.z) {
        return a.x > a.y ? (d.x > 0.0 ? 0.0 : 3.0) : (d.y > 0.0 ? 1.0 : 4.0);
    }
    return a.z > a.y ? (d.z > 0.0 ? 2.0 : 5.0) : (d.y > 0.0 ? 1.0 : 4.0);
}
"""

    const val SURFACE_VERT = """#version 300 es
precision highp float;
$COMMON_BLOCK
layout(location = 0) in vec3 position;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 uv;
layout(location = 3) in vec4 model0;
layout(location = 4) in vec4 model1;
layout(location = 5) in vec4 model2;
layout(location = 6) in vec4 model3;
layout(location = 7) in vec4 state;

out vec2 v_surfaceUv;
out vec2 v_uv;
out vec3 v_lightUv;
flat out float v_theme;
out float v_viewZ;
out float v_quality;
out float v_lightMask;
out vec2 v_normalUv;
out float v_clarity;
out vec3 v_world;
out vec3 v_normal;
out float v_mode;

void main() {
    mat4 model = mat4(model0, model1, model2, model3);
    vec4 world = model * vec4(position, 1.0);
    vec4 eye = g.view * world;
    gl_Position = correction * g.projection * eye;

    float face = getFace(normal);
    vec2 surfaceUv = vec2((position.x + 2.5) / 5.0, position.y / 3.7);
    if (face == 0.0 || face == 3.0) {
        surfaceUv.x = (position.z + 0.25) / 0.5;
    } else if (face == 1.0 || face == 4.0) {
        surfaceUv.y = (position.z + 0.25) / 0.5;
    }
    surfaceUv = saturate(surfaceUv);
    vec2 rectOrigin = vec2(0.0, 0.0);
    vec2 rectSize = vec2(448.0, 448.0);
    if (face == 0.0) {
        rectOrigin = vec2(904.0, 0.0);
        rectSize = vec2(56.0, 448.0);
    } else if (face == 1.0) {
        rectOrigin = vec2(0.0, 452.0);
        rectSize = vec2(448.0, 56.0);
    } else if (face == 2.0) {
        rectOrigin = vec2(0.0, 0.0);
        rectSize = vec2(448.0, 448.0);
    } else if (face == 3.0) {
        rectOrigin = vec2(964.0, 0.0);
        rectSize = vec2(56.0, 448.0);
    } else if (face == 4.0) {
        rectOrigin = vec2(452.0, 452.0);
        rectSize = vec2(448.0, 56.0);
    } else {
        rectOrigin = vec2(452.0, 0.0);
        rectSize = vec2(448.0, 448.0);
    }
    // Atlas edge follows the CD-face atlas option: normalParams.w = 1 (1024) or 2 (2048).
    float atlasScale = max(normalParams.w, 1.0);
    rectOrigin *= atlasScale;
    rectSize *= atlasScale;
    vec2 texelUv = (surfaceUv * (rectSize - 1.0) + 0.5) / rectSize;
    v_surfaceUv = (rectOrigin + texelUv * rectSize) / (1024.0 * atlasScale);

    vec3 localPos = (emitterInverse * world).xyz;
    vec3 localNormal = normalize((emitterInverse * model * vec4(normal, 0.0)).xyz);
    float lightFace = getFace(localNormal);
    vec2 fieldUv = saturate(vec2((localPos.x + 9.0) / 18.0, (localPos.z + 7.0) / 14.0));
    fieldUv = (fieldUv * 95.0 + 0.5) / 96.0;
    v_lightUv = vec3(
        (lightFace + fieldUv.x) / 6.0,
        fieldUv.y,
        (saturate((localPos.y + 0.4) / 5.2) * 23.0 + 0.5) / 24.0
    );
    v_lightMask = step(abs(localPos.x), 9.0) * step(abs(localPos.z), 7.0);
    v_uv = uv;
    v_theme = state.z;
    v_viewZ = -eye.z;
    v_quality = state.x;
    v_clarity = state.y;
    v_world = world.xyz;
    v_normal = normalize((model * vec4(normal, 0.0)).xyz);
    v_mode = state.w;

    vec3 direction = normalize(normal);
    vec2 encoded = direction.xy / (abs(direction.x) + abs(direction.y) + abs(direction.z));
    if (direction.z < 0.0) {
        encoded = (1.0 - abs(encoded.yx)) * step(vec2(0.0), encoded) * 2.0 - (1.0 - abs(encoded.yx));
    }
    v_normalUv = ((encoded * 0.5 + 0.5) * 127.0 + 0.5) / 128.0;
    v_normalUv.y *= 0.5;
}
"""

    const val SURFACE_FRAG = """#version 300 es
precision highp float;
precision highp sampler3D;
$COMMON_BLOCK

in vec2 v_surfaceUv;
in vec2 v_uv;
in vec3 v_lightUv;
flat in float v_theme;
in float v_viewZ;
in float v_quality;
in float v_lightMask;
in vec2 v_normalUv;
in float v_clarity;
in vec3 v_world;
in vec3 v_normal;
in float v_mode;

layout(std140) uniform SurfaceBlock {
    Surface m;
};

uniform sampler2D surfaceAtlas;
uniform sampler3D lightAtlas;
uniform sampler2D label;
uniform sampler2D cover;
uniform sampler2D normalAtlas;

out vec4 fragColor;

vec3 bakedIllumination() {
    if (v_lightMask <= 0.0) {
        return vec3(0.0);
    }
    return linearColor(texture(lightAtlas, v_lightUv).rgb) * 4.0 * v_lightMask * opticalLight.x * opticalLight.y;
}

const vec3 KEY_LIGHT = normalize(vec3(0.0, 0.55, 0.84));
vec3 keyLight(vec3 base, float gloss) {
    float focus = clamp(v_mode, 0.0, 1.0);
    if (focus <= 0.0) {
        return base;
    }
    vec3 n = normalize(v_normal);
    vec3 l = KEY_LIGHT;
    vec3 v = normalize(g.eye.xyz - v_world);
    float ndl = max(dot(n, l), 0.0);
    float spec = pow(max(dot(n, normalize(l + v)), 0.0), mix(20.0, 90.0, gloss)) * mix(0.18, 0.85, gloss);
    return mix(base, base * (0.55 + 0.45 * ndl) + vec3(spec), focus);
}

// 正反面判据：不用 gl_FrontFacing。
//
// gl_FrontFacing 由 glFrontFace 设置与窗口空间绕序共同决定，而不同 GL 后端对同一份几何给出的
// 结果相反（真机 Adreno 530 上 CW 正确、MuMu 模拟器上 CCW 正确），一旦猜错就会让玻璃壳整片发白。
// 这里改用世界空间里的顶点法线与视线方向点积：结果只取决于几何与相机，与绕序约定无关。
// 资产实测（archive-cassette.bin）里除 Frosted_Polymer 中层 156 个三角形外，绕序与顶点法线方向一致；
// 零长度法线按正面处理，避免整片翻成背面。
bool frontFacing() {
    float len = length(v_normal);
    if (len < 1e-5) {
        return true;
    }
    return dot(v_normal / len, normalize(g.eye.xyz - v_world)) > 0.0;
}

void main() {
    float cardFade = clamp(1.0 - m.emission.z, 0.0, 1.0);
    vec2 surfaceUvDx = dFdx(v_surfaceUv);
    vec2 surfaceUvDy = dFdy(v_surfaceUv);

    if (m.flags.x == 1.0) {
        vec4 ink = texture(label, vec2(v_uv.x, 1.0 - v_uv.y));
        vec3 rgb = linearColor(ink.rgb);
        float amount = 1.0 - smoothstep(0.12, 0.65, dot(rgb, vec3(0.2126, 0.7152, 0.0722)));
        rgb = mix(rgb, mix(vec3(0.023, 0.032, 0.037), vec3(0.78, 0.78, 0.71), amount), v_theme);
        if (!frontFacing()) {
            vec3 paperBack = mix(vec3(0.82, 0.80, 0.76), vec3(0.15, 0.16, 0.17), v_theme);
            rgb = mix(rgb, linearColor(paperBack), clamp(v_mode, 0.0, 1.0));
        }
        fragColor = vec4(rgb, ink.a * v_quality * cardFade);
        return;
    }
    if (m.flags.x == 7.0) {
        vec4 ink = texture(label, vec2(v_uv.x, 1.0 - v_uv.y));
        fragColor = vec4(linearColor(ink.rgb), ink.a * cardFade);
        return;
    }
    if (m.flags.x == 9.0 && v_mode > 0.5) {
        vec3 n = normalize(v_normal);
        vec3 l = KEY_LIGHT;
        vec3 v = normalize(g.eye.xyz - v_world);
        float ndl = max(dot(n, l), 0.0);
        float spec = pow(max(dot(n, normalize(l + v)), 0.0), 160.0) * 1.8;
        float rim = pow(1.0 - max(dot(n, v), 0.0), 3.0) * 0.30;
        vec3 tint = mix(m.color.rgb, m.darkColor.rgb, v_theme);
        fragColor = vec4(tint * (0.12 + 0.30 * ndl) + vec3(spec + rim), m.color.a * cardFade);
        return;
    }
    if (m.flags.x == 2.0) {
        float coverage = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        if (v_quality <= coverage) {
            discard;
        }
    }

    bool shell = m.flags.x == 3.0 || m.flags.x == 4.0 || m.flags.x == 5.0;
    bool nightOnly = v_theme >= 1.0;
    vec2 surfaceUv = nightOnly ? v_surfaceUv + vec2(0.0, 0.5) : v_surfaceUv;
    vec4 baked = textureGrad(surfaceAtlas, surfaceUv, surfaceUvDx, surfaceUvDy);
    baked.rgb = linearColor(baked.rgb) * 4.0;
    vec4 normalResponse = texture(normalAtlas, nightOnly ? v_normalUv + vec2(0.0, 0.5) : v_normalUv);
    if (v_theme > 0.0 && !nightOnly) {
        vec4 night = textureGrad(surfaceAtlas, v_surfaceUv + vec2(0.0, 0.5), surfaceUvDx, surfaceUvDy);
        night.rgb = linearColor(night.rgb) * 4.0;
        baked = mix(baked, night, v_theme);
        normalResponse = mix(normalResponse, texture(normalAtlas, v_normalUv + vec2(0.0, 0.5)), v_theme);
    }
    if (normalParams.x > 0.5) {
        normalResponse *= vec4(4.0, 4.0, 4.0, 0.25);
    }
    vec3 color = baked.rgb * normalResponse.rgb + vec3(normalResponse.a);

    // 聚焦系数（0 资料库外壳 → 1 详情玻璃）：颜色、透明度与受光全部连续混合，避免在阈值处跳变。
    float focus = clamp(v_mode, 0.0, 1.0);
    float outAlpha = m.color.a * cardFade;

    if (shell) {
        if (m.flags.x == 3.0 && g.viewport.w > 0.5) {
            float frost = 1.0 - clamp(v_clarity, 0.0, 1.0);
            float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
            color = mix(color, vec3(luma) * 1.18 + vec3(0.015), frost * 0.7);
        }
        color += bakedIllumination();
        color += emissionColor.rgb * baked.a * m.emission.x * opticalLight.x * opticalLight.y;
    } else {
        color = mix(m.color.rgb, m.darkColor.rgb, v_theme) * 0.8 + baked.rgb * 0.08;
    }

    if (m.flags.x == 3.0) {
        vec3 shellColor = keyLight(color, 0.6);
        vec3 n = normalize(v_normal);
        vec3 v = normalize(g.eye.xyz - v_world);
        // abs 是兜底：正常正面片元 dot > 0，abs 为恒等；万一有片元绕过判据进入这里，
        // 也不会因为 clamp 到 0 而把 rim/fresnel 拉满成近白。
        float ndv = clamp(abs(dot(n, v)), 0.0, 1.0);
        float fresnel = pow(1.0 - ndv, 5.0);
        float rim = pow(1.0 - ndv, 2.2);
        float edge = smoothstep(0.55, 0.98, rim);
        vec3 tint = mix(m.color.rgb, m.darkColor.rgb, v_theme);
        float frost = (g.viewport.w > 0.5) ? (1.0 - clamp(v_clarity, 0.0, 1.0)) : 0.0;
        float spec = pow(max(dot(n, normalize(KEY_LIGHT + v)), 0.0), mix(90.0, 6.0, frost)) * mix(1.2, 0.30, frost);
        vec3 sheen = mix(tint, vec3(1.0), 0.30) * (0.10 + 1.15 * rim);
        vec3 clearGlass = tint * 0.06 + g.fogColor.xyz * (0.04 + 0.95 * fresnel) + vec3(spec) + sheen * 0.85 + vec3(edge * 0.55);
        vec3 milkyGlass = g.fogColor.xyz * 0.55 + tint * 0.45 + vec3(spec * 0.5);
        vec3 glass = mix(clearGlass, milkyGlass, frost * 0.35);
        float glassAlpha = clamp(0.06 + rim * 1.30 + fresnel * 0.35 + frost * 0.06, 0.0, 0.92);
        color = mix(shellColor, glass, focus);
        outAlpha = mix(m.color.a * cardFade, glassAlpha * cardFade, focus);
    } else if (m.flags.x == 4.0) {
        vec3 shellColor = keyLight(color, 0.6);
        vec3 ivory = mix(m.color.rgb, m.darkColor.rgb, v_theme) + bakedIllumination();
        ivory = keyLight(ivory, 0.35);
        color = mix(shellColor, ivory, focus);
    } else if (m.flags.x == 6.0) {
        vec2 discUv = vec2(v_uv.x, 1.0 - v_uv.y);
        vec2 centered = discUv - vec2(0.5);
        discUv = mat2(m.extra.z, -m.extra.w, m.extra.w, m.extra.z) * centered + vec2(0.5);
        float blur = (g.viewport.w > 0.5) ? (1.0 - clamp(v_clarity, 0.0, 1.0)) : 0.0;
        if (blur <= 1e-6) {
            color = linearColor(texture(cover, discUv).rgb) * 0.8;
        } else {
            vec3 art = texture(cover, discUv).rgb * 4.0;
            float total = 4.0;
            for (int ring = 1; ring <= 2; ++ring) {
                vec2 delta = vec2(blur * 0.009 * float(ring));
                art += texture(cover, discUv + vec2(delta.x, 0.0)).rgb;
                art += texture(cover, discUv - vec2(delta.x, 0.0)).rgb;
                art += texture(cover, discUv + vec2(0.0, delta.y)).rgb;
                art += texture(cover, discUv - vec2(0.0, delta.y)).rgb;
                art += texture(cover, discUv + delta).rgb;
                art += texture(cover, discUv - delta).rgb;
                art += texture(cover, discUv + vec2(delta.x, -delta.y)).rgb;
                art += texture(cover, discUv + vec2(-delta.x, delta.y)).rgb;
                total += 8.0;
            }
            color = linearColor(art / total) * 0.8;
        }
        color = keyLight(color, 1.0);
    } else if (m.flags.x == 8.0) {
        float blur = (g.viewport.w > 0.5) ? (1.0 - clamp(v_clarity, 0.0, 1.0)) : 0.0;
        float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
        color = mix(color, vec3(luma) * 1.06 + vec3(0.02), blur * 0.55);
        color = keyLight(color, 0.6);
    } else {
        color = keyLight(color, shell ? 0.6 : 0.15);
    }

    color = archiveHoverGlow(color, v_world);
    color = mix(color, g.fogColor.xyz, smoothstep(g.fog.x, g.fog.y, v_viewZ));
    if (!frontFacing()) {
        vec3 back = mix(m.color.rgb, m.darkColor.rgb, v_theme);
        back = mix(back, g.fogColor.xyz, smoothstep(g.fog.x, g.fog.y, v_viewZ));
        color = mix(color, back, focus);
    }
    fragColor = vec4(color, outAlpha);
}
"""

    /**
     * 透明（玻璃）主题的顶点着色器，移植自上游 Qt/shaders/enhancement/glassGeometry.vert。
     *
     * 与莱茵主题的 SURFACE_VERT 隔离：不输出表面图集 / 光场 / 法线响应的 UV，
     * 额外输出封条发光用的 v_emitter 与盘面视线求交用的 v_localEye。
     */
    const val GLASS_VERT = """#version 300 es
precision highp float;
$COMMON_BLOCK
layout(location = 0) in vec3 position;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 uv;
layout(location = 3) in vec4 model0;
layout(location = 4) in vec4 model1;
layout(location = 5) in vec4 model2;
layout(location = 6) in vec4 model3;
layout(location = 7) in vec4 state;

out vec2 v_uv;
flat out float v_theme;
out float v_viewZ;
out float v_quality;
out vec3 v_local;
out float v_clarity;
out vec3 v_world;
out vec3 v_normal;
out float v_mode;
out vec3 v_emitter;
flat out vec3 v_localEye;

void main() {
    mat4 model = mat4(model0, model1, model2, model3);
    vec4 world = model * vec4(position, 1.0);
    vec4 eye = g.view * world;
    gl_Position = correction * g.projection * eye;
    v_uv = uv;
    v_theme = state.z;
    v_viewZ = -eye.z;
    v_quality = state.x;
    v_local = position;
    v_clarity = state.y;
    v_world = world.xyz;
    v_normal = normalize((model * vec4(normal, 0.0)).xyz);
    v_mode = state.w;
    v_emitter = (emitterInverse * world).xyz;
    // 唱片盒使用刚体矩阵：把眼睛投影到局部基底，整个实例复用。
    v_localEye = transpose(mat3(model)) * (g.eye.xyz - model3.xyz);
}
"""

    /**
     * 透明（玻璃）主题的片元着色器，移植自上游 glassSurfaceNoMrt.frag + glassCommon.glsl。
     *
     * 材质编号沿用上游：13 = 架上 / 近景结构件，14 = 银盘，15 = 玻璃外盖，16 = 带封面的盘印，
     * 10 = 封条。封条按要求只画底色与底端刻度标，不画曲名——所有主题一致。
     */
    const val GLASS_FRAG = """#version 300 es
precision highp float;
$COMMON_BLOCK

in vec2 v_uv;
flat in float v_theme;
in float v_viewZ;
in float v_quality;
in vec3 v_local;
in float v_clarity;
in vec3 v_world;
in vec3 v_normal;
in float v_mode;
in vec3 v_emitter;
flat in vec3 v_localEye;

layout(std140) uniform SurfaceBlock {
    Surface m;
};

uniform sampler2D label;
uniform sampler2D cover;

out vec4 fragColor;

// 暗场以冷色顶光勾勒倒角，环境光只抬起内托的暗部。
vec3 glassIrradiance(vec3 n, float visibility) {
    float key = max(dot(n, normalize(vec3(-0.33, 0.86, 0.39))), 0.0);
    return vec3(0.020, 0.028, 0.045) * mix(0.48, 1.0, visibility) +
           vec3(0.12, 0.16, 0.24) * key * visibility;
}

vec3 glassSealEmission(vec3 color) {
    // 各色封条使用同一曝光标定，深色封条也有受控的边缘透光。
    return color / (0.24 + max(max(color.r, color.g), color.b));
}

// 外盖与盘印在唱片局部空间中相交，透视、倾斜和 MSAA 都使用同一条视线。
float glassCoverMask(Surface material, vec3 local, vec3 localEye) {
    vec3 ray = local - localEye;
    if (abs(ray.z) < 0.00001) {
        return 0.0;
    }
    float discZ = ray.z < 0.0 ? material.attenuation.w : material.attenuation.z;
    float depth = discZ - local.z;
    // 圆形边界两边同乘 ray.z²，可省掉斜视时的透视除法。
    vec2 radial = (local.xy - material.attenuation.xy) * ray.z + depth * ray.xy;
    float radiusSquared = material.physical.x * ray.z * ray.z;
    float radialSquared = dot(radial, radial);
    // 仅在盘印的圆环范围内省略盖面。中心衬边外半径 0.251，盘片外半径 1.718。
    const float hubRatio = 0.251 / 1.718;
    float boundary = max(radialSquared - radiusSquared, radiusSquared * hubRatio * hubRatio - radialSquared);
    float edge = max(0.0001, fwidth(boundary));
    return step(0.0, depth * ray.z) * (1.0 - smoothstep(-edge, edge, boundary)) *
           saturate(material.optics.w);
}

vec4 glassSurface(Surface material, sampler2D atlas, sampler2D coverTex, vec2 uv, vec3 normal, vec3 world,
                  float depth, float clarity, vec3 local, float neighborRgb, vec3 emitter, vec3 localEye) {
    bool glass = material.flags.x == 15.0;
    bool rim = uv.x < 0.0;
    float coverMask = 0.0;
    if (glass && !rim && material.optics.w > 0.001) {
        coverMask = glassCoverMask(material, local, localEye);
        if (coverMask >= 0.999) {
            discard;
        }
    }
    vec3 eye = normalize(g.eye.xyz - world);
    vec3 n = faceforward(normalize(normal), -eye, normalize(normal));
    float ndv = clamp(dot(n, eye), 0.0, 1.0);
    float grazing = pow(1.0 - ndv, 3.0);
    vec3 reflection = reflect(-eye, n);
    float window = max(dot(reflection, normalize(vec3(-0.48, 0.73, 0.48))), 0.0);
    float fog = smoothstep(g.fog.x, g.fog.y, depth);
    bool shelved = material.darkColor.w > 0.5;
    // 入射光从 +Z 侧跨过实际相邻盒沿；抬起或归位时，投影高度跟随盒体矩阵。
    float visibility = 1.0;
    if (shelved && !glass) {
        float clearance = world.y - clarity + 0.16;
        visibility = mix(0.32, 1.0, smoothstep(-0.34, 0.10, clearance));
        // 上表面接收天光，挡光主要发生在相邻的竖直盒面。
        visibility = mix(visibility, 1.0, smoothstep(0.42, 0.92, n.y));
    }
    vec3 illumination = glassIrradiance(n, visibility);
    if (shelved && !glass) {
        float ceiling = smoothstep(0.10, 0.92, n.y);
        illumination *= mix(0.55, 0.93, ceiling);
    }
    // 发光区域覆盖整个折到正面的封条，亮度随离开封条的距离与放入/放出进度衰减。
    vec3 toSeal = vec3(clamp(emitter.x, -2.501, -2.159), clamp(emitter.y, 0.006, 3.696), 0.13) - emitter;
    float focusLight = opticalLight.w / (1.0 + 4.2 * dot(toSeal, toSeal));
    vec3 sealLight = glassSealEmission(linearColor(emissionColor.rgb)) * focusLight;
    illumination += sealLight * 0.58;
    if (shelved && !glass) {
        float rgb = floor(neighborRgb + 0.5);
        vec3 tint = vec3(floor(rgb / 2048.0), mod(floor(rgb / 32.0), 64.0), mod(rgb, 32.0));
        float dx = local.x + 2.498;
        float dy = max(world.y - clarity, 0.0) + max(clarity - 3.59 - world.y, 0.0);
        illumination += glassSealEmission(linearColor(tint / vec3(31, 63, 31))) * opticalLight.x *
                        (0.21 / (1.0 + 5.4 * (dx * dx + dy * dy)));
    }
    float frost = g.viewport.w > 0.5 ? mix(0.90, 0.17, clamp(clarity, 0.0, 1.0)) : 0.44;
    vec3 color;
    float alpha = 1.0;
    if (glass) {
        float window2 = max(dot(reflection, normalize(vec3(0.62, 0.46, 0.64))), 0.0);
        float roughness = rim ? 0.86 : mix(0.14, 0.82, frost);
        float fresnel = 0.048 + 0.952 * pow(1.0 - ndv, 4.5);
        float windowReflection = pow(window, mix(28.0, 7.0, roughness)) * (rim ? 0.085 : 0.095);
        float window2Reflection = pow(window2, mix(22.0, 6.0, roughness)) * (rim ? 0.045 : 0.042);
        float broadLight = rim ? 0.042 + 0.028 * n.y : 0.0;
        vec3 sky = vec3(0.56, 0.72, 0.96);
        vec3 reflected = sky * (fresnel * 0.14 + windowReflection + window2Reflection + broadLight);
        reflected += vec3(0.75, 0.88, 1.0) * pow(1.0 - ndv, 5.0) * (rim ? 0.18 : 0.10);
        reflected += sealLight * (rim ? 0.22 : 0.10);
        float density = rim ? 0.46 : mix(0.09, 0.24, roughness);
        float attenuation = exp(-density / max(ndv, 0.45));
        vec3 tint = rim ? vec3(0.036, 0.048, 0.072) : vec3(0.024, 0.036, 0.062);
        vec3 scatter = tint + sealLight * 0.17;
        // 用已有背景颜色做透射混合。覆膜权重独立于透射率，保留原有薄面和倒角的明度。
        float coverage = rim ? 0.84 : mix(0.42, 0.86, roughness);
        float absorption = 1.0 - attenuation;
        color = scatter + reflected / max(absorption, 0.001);
        // emission.y：宿主「CD 盒透明度」换算出的外盖不透明度系数（1 = 默认观感）。
        alpha = saturate(coverage * absorption * (1.0 - coverMask) * m.emission.y);
    } else if (material.flags.x == 14.0 || material.flags.x == 16.0) {
        vec2 center = vec2(uv.x, 1.0 - uv.y) - 0.5;
        vec2 discUv = mat2(material.extra.z, -material.extra.w, material.extra.w, material.extra.z) * center + 0.5;
        vec2 ray = (eye - n * ndv).xy;
        vec2 transmittedUv = discUv + ray * (0.004 + 0.008 * smoothstep(0.32, 0.5, length(center)));
        vec3 base = linearColor(texture(atlas, vec2(0.0, 0.5) + clamp(transmittedUv, 0.006, 0.994) * 0.5).rgb);
        float groove = dot(center / max(length(center), 0.001), vec2(0.6, -0.8));
        float sheen = pow(1.0 - abs(groove), 3.0);
        float radius = length(center) * 2.0;
        float perimeter = smoothstep(1.0 - 0.19 * frost, 1.0, radius);
        float hub = 1.0 - smoothstep(0.16, 0.32, radius);
        vec3 silver = base * (0.77 + 0.11 * sheen);
        vec3 discColor = mix(silver, vec3(0.40, 0.46, 0.55), max(perimeter, hub) * frost) * illumination;
        color = discColor;
        if (material.flags.x == 16.0) {
            float coverFade = saturate(material.optics.w);
            vec3 printColor = linearColor(texture(coverTex, discUv).rgb) * (0.48 + 0.82 * illumination);
            // 在已有盘印采样上近似薄盖反光，随封面淡入，避免叠画一层透明片元。
            printColor += vec3(0.47, 0.58, 0.76) * (0.008 * grazing + 0.012 * window * window);
            float foil = smoothstep(0.972, 0.980, radius);
            vec3 edgeColor = vec3(0.32, 0.38, 0.46) * (0.38 + sheen + 0.48 * grazing);
            color = mix(discColor, mix(printColor, edgeColor, foil), coverFade);
        }
        // 印刷层止于孔口的窄倒角，裸露的孔壁按自身法线受光。
        if (radius < 0.136) {
            float bore = 1.0 - smoothstep(0.132, 0.136, radius);
            vec3 substrate = vec3(0.50, 0.60, 0.67) * (0.045 + illumination + 0.22 * grazing)
                             + vec3(0.52, 0.60, 0.67) * pow(window, 14.0);
            color = mix(color, substrate, bore);
        }
    } else if (material.flags.x == 17.0) {
        // 纯色盘片：透明主题资料库不画封面，颜料直接取封条底色，着色与封条同一套。
        // 详情态（material.optics.w = 封面权重 0..1）平滑过渡为盘面印花：与 16 同一套银盘 + 封面印法，
        // 随唱片角度旋转，退出详情时再淡回纯色盘。
        vec2 center = vec2(uv.x, 1.0 - uv.y) - 0.5;
        float radius = length(center) * 2.0;
        vec2 dir = center / max(length(center), 0.001);
        float sheen = pow(1.0 - abs(dot(dir, vec2(0.6, -0.8))), 3.0);
        vec3 pigment = linearColor(m.color.rgb);
        vec3 baseColor = pigment * illumination * 0.9 +
                glassSealEmission(pigment) * (0.062 + 0.36 * opticalLight.x) * (0.90 + 0.20 * sheen);
        baseColor += vec3(0.47, 0.58, 0.76) * (0.010 * grazing + 0.012 * window * window);
        float coverFade = saturate(material.optics.w);
        if (coverFade > 0.001) {
            vec2 discUv = mat2(material.extra.z, -material.extra.w, material.extra.w, material.extra.z) * center + 0.5;
            vec2 ray = (eye - n * ndv).xy;
            vec2 transmittedUv = discUv + ray * (0.004 + 0.008 * smoothstep(0.32, 0.5, length(center)));
            vec3 silverBase = linearColor(texture(atlas, vec2(0.0, 0.5) + clamp(transmittedUv, 0.006, 0.994) * 0.5).rgb);
            float perimeter = smoothstep(1.0 - 0.19 * frost, 1.0, radius);
            float hub = 1.0 - smoothstep(0.16, 0.32, radius);
            vec3 silver = silverBase * (0.77 + 0.11 * sheen);
            vec3 discColor = mix(silver, vec3(0.40, 0.46, 0.55), max(perimeter, hub) * frost) * illumination;
            vec3 printColor = linearColor(texture(coverTex, discUv).rgb) * (0.48 + 0.82 * illumination);
            // 在已有盘印采样上近似薄盖反光，随封面淡入，避免叠画一层透明片元。
            printColor += vec3(0.47, 0.58, 0.76) * (0.008 * grazing + 0.012 * window * window);
            float foil = smoothstep(0.972, 0.980, radius);
            vec3 edgeColor = vec3(0.32, 0.38, 0.46) * (0.38 + sheen + 0.48 * grazing);
            vec3 printed = mix(discColor, mix(printColor, edgeColor, foil), coverFade);
            baseColor = mix(baseColor, printed, coverFade);
        }
        color = baseColor;
        // 印刷层止于孔口的窄倒角，裸露的孔壁按自身法线受光。
        if (radius < 0.136) {
            float bore = 1.0 - smoothstep(0.132, 0.136, radius);
            vec3 substrate = vec3(0.50, 0.60, 0.67) * (0.045 + illumination + 0.22 * grazing)
                             + vec3(0.52, 0.60, 0.67) * pow(window, 14.0);
            color = mix(color, substrate, bore);
        }
    } else {
        // 架上的低多边形唱片和近景结构件从同一图集取色。
        vec3 base = linearColor(texture(atlas, uv).rgb);
        bool metal = uv.y > 0.75 && uv.x > 0.5;
        color = base * illumination;
        color += vec3(0.16, 0.21, 0.30) *
                 (metal ? 0.36 * pow(window, 18.0) : 0.09 * grazing + 0.08 * pow(window, 6.0));
        if (shelved) {
            // 厚盘的外圆在架上仍低于盒体边缘的反光。
            color *= 0.46;
        }
    }
    color = archiveHoverGlow(color, world);
    return vec4(mix(color, g.fogColor.rgb, fog), alpha);
}

// 封条：只保留底色与底端刻度标，不绘制曲名（按要求，所有主题一致）。
// 刻度标沿用上游透明主题的图块坐标：贴图像素 x ∈ [5, 19)、y ∈ [246, 248)，
// 浅底用莱茵建筑橙 #DF7106，深底用太阳金 #F2AC29。
vec4 glassSealColor(vec2 uv, vec3 normal, vec3 world, float viewDepth, float sealGlow) {
    vec3 ink;
    if (m.flags.y > 0.5) {
        // 脊背标题模式：直接采样 label 绑定的混合竖排曲名纹理，并与程序化封条共享同一套光照。
        ink = linearColor(texture(label, vec2(uv.x, 1.0 - uv.y)).rgb);
    } else {
        vec2 tile = vec2(uv.x * 23.0 + 0.5, (1.0 - uv.y) * 255.0 + 0.5);
        vec2 fw = max(fwidth(tile), vec2(1e-4));
        float barX = smoothstep(5.0 - fw.x, 5.0 + fw.x, tile.x) *
                     (1.0 - smoothstep(19.0 - fw.x, 19.0 + fw.x, tile.x));
        float barY = smoothstep(246.0 - fw.y, 246.0 + fw.y, tile.y) *
                     (1.0 - smoothstep(248.0 - fw.y, 248.0 + fw.y, tile.y));
        vec3 paper = m.color.rgb;
        float gray = dot(paper, vec3(0.299, 0.587, 0.114)) * 255.0;
        vec3 mark = gray > 145.0 ? vec3(0.8745, 0.4431, 0.0235) : vec3(0.9490, 0.6745, 0.1608);
        ink = linearColor(mix(paper, mark, barX * barY));
    }
    vec3 n = normalize(normal);
    vec3 eye = normalize(g.eye.xyz - world);
    if (dot(n, eye) < 0.0) {
        n = -n;
    }
    float focus = opticalLight.x * saturate(sealGlow);
    float luminance = dot(ink, vec3(0.2126, 0.7152, 0.0722));
    vec3 pigment = mix(vec3(luminance), ink, 0.46 + 0.54 * focus);
    vec3 shaded = pigment * glassIrradiance(n, 0.63) +
                  glassSealEmission(pigment) * (0.062 + 0.54 * focus);
    vec3 color = mix(shaded, g.fogColor.rgb, smoothstep(g.fog.x, g.fog.y, viewDepth));
    return vec4(color, 1.0);
}

void main() {
    if (m.flags.x >= 13.0) {
        fragColor = glassSurface(m, label, cover, v_uv, v_normal, v_world, v_viewZ, v_clarity,
                                 v_local, v_quality, v_emitter, v_localEye);
        if (m.flags.x == 16.0) {
            // 合成时保留高频盘印；HDR 颜色缓冲的 alpha 在这里充当清晰度标记。
            fragColor.a = -1.0;
        }
        return;
    }
    if (m.flags.x == 10.0) {
        fragColor = glassSealColor(v_uv, v_normal, v_world, v_viewZ, v_mode);
        return;
    }
    // 地面与原场景使用同一雾效和受光衰减。
    vec3 color = mix(m.color.rgb, m.darkColor.rgb, v_theme) * 0.8 + vec3(0.32);
    vec3 n = normalize(v_normal);
    vec3 v = normalize(g.eye.xyz - v_world);
    vec3 l = normalize(vec3(0.28, 0.52, 0.81));
    float ndl = max(dot(n, l), 0.0);
    float spec = pow(max(dot(n, normalize(l + v)), 0.0), mix(20.0, 90.0, 0.15)) * mix(0.18, 0.85, 0.15);
    color = color * (0.55 + 0.45 * ndl) + vec3(spec);
    color = mix(color, g.fogColor.xyz, smoothstep(g.fog.x, g.fog.y, v_viewZ));
    fragColor = vec4(color, m.color.a);
}
"""
    /**
     * 背景 CD 架（rack）专用的精简表面着色器。
     *
     * 机架实例的绘制状态是固定的：`drawRackInstances` 只画 Frosted_Polymer(3) / Ivory_Edges(4) /
     * Optical_Diffuser(5) 三只壳体，实例状态恒为 `(quality 0, clarity 0, theme, mode 0)`，
     * 并且开背面剔除、关混合、`viewport.w = 0`、`emission.x = 0`。在这个状态下，完整表面着色器里
     * 只有「表面图集 × 法线响应 + 烘焙光场 + 雾」这条主路径真正参与出图，其余分支全部恒假：
     *
     *  - `flags.x == 1 / 2 / 6 / 7 / 8 / 9` 的标签、抖动丢弃、封面模糊、薄膜分支机架永远取不到；
     *  - 玻璃透射分支与象牙壳早退分支都要求 `v_mode > 0.5`，而机架 mode 恒为 0；
     *  - `keyLight()` 在 `v_mode < 0.5` 时原样返回，`cardFade` 恒为 1，`m.color` 用不到；
     *  - `emissionColor * baked.a * m.emission.x` 因 `emission.x = 0` 恒为 0；
     *  - `m.flags.x == 2.0` 的 `discard` 让驱动不能提前写深度。
     *
     * 所以这两个变体在机架上与完整着色器**逐像素等价**：算式、结合顺序、采样坐标与 mip 梯度都保持
     * 一致，只是不再为恒假分支付出分支与 varying 代价。插值量从 20 个分量降到 9 个，稳态下没有
     * `discard`，前后排序 + early-z 可以完整生效；主题波过渡期仍走昼夜双采样，观感不变。
     *
     * 注意：变体不再读 SurfaceBlock，也不声明 label / cover 采样器。
     */
    const val RACK_VERT = """#version 300 es
precision highp float;
$COMMON_BLOCK
layout(location = 0) in vec3 position;
layout(location = 1) in vec3 normal;
layout(location = 3) in vec4 model0;
layout(location = 4) in vec4 model1;
layout(location = 5) in vec4 model2;
layout(location = 6) in vec4 model3;
layout(location = 7) in vec4 state;

out vec2 v_surfaceUv;
out vec3 v_lightUv;
flat out float v_theme;
out float v_viewZ;
out float v_lightMask;
out vec2 v_normalUv;

void main() {
    mat4 model = mat4(model0, model1, model2, model3);
    vec4 world = model * vec4(position, 1.0);
    vec4 eye = g.view * world;
    // Same projection chain as the full shader; correction is the identity here, so both
    // association orders are bit-identical.
    gl_Position = correction * (g.projection * eye);

    float face = getFace(normal);
    vec2 surfaceUv = vec2((position.x + 2.5) / 5.0, position.y / 3.7);
    if (face == 0.0 || face == 3.0) {
        surfaceUv.x = (position.z + 0.25) / 0.5;
    } else if (face == 1.0 || face == 4.0) {
        surfaceUv.y = (position.z + 0.25) / 0.5;
    }
    surfaceUv = saturate(surfaceUv);
    vec2 rectOrigin = vec2(0.0, 0.0);
    vec2 rectSize = vec2(448.0, 448.0);
    if (face == 0.0) {
        rectOrigin = vec2(904.0, 0.0);
        rectSize = vec2(56.0, 448.0);
    } else if (face == 1.0) {
        rectOrigin = vec2(0.0, 452.0);
        rectSize = vec2(448.0, 56.0);
    } else if (face == 2.0) {
        rectOrigin = vec2(0.0, 0.0);
        rectSize = vec2(448.0, 448.0);
    } else if (face == 3.0) {
        rectOrigin = vec2(964.0, 0.0);
        rectSize = vec2(56.0, 448.0);
    } else if (face == 4.0) {
        rectOrigin = vec2(452.0, 452.0);
        rectSize = vec2(448.0, 56.0);
    } else {
        rectOrigin = vec2(452.0, 0.0);
        rectSize = vec2(448.0, 448.0);
    }
    // Atlas edge follows the CD-face atlas option: normalParams.w = 1 (1024) or 2 (2048).
    float atlasScale = max(normalParams.w, 1.0);
    rectOrigin *= atlasScale;
    rectSize *= atlasScale;
    vec2 texelUv = (surfaceUv * (rectSize - 1.0) + 0.5) / rectSize;
    v_surfaceUv = (rectOrigin + texelUv * rectSize) / (1024.0 * atlasScale);

    vec3 localPos = (emitterInverse * world).xyz;
    // Vector first, then matrix: saves one 4x4 matrix product. The result only picks a
    // discrete face index, so the rounding difference cannot change the outcome.
    vec3 localNormal = normalize((emitterInverse * (model * vec4(normal, 0.0))).xyz);
    float lightFace = getFace(localNormal);
    vec2 fieldUv = saturate(vec2((localPos.x + 9.0) / 18.0, (localPos.z + 7.0) / 14.0));
    fieldUv = (fieldUv * 95.0 + 0.5) / 96.0;
    v_lightUv = vec3(
        (lightFace + fieldUv.x) / 6.0,
        fieldUv.y,
        (saturate((localPos.y + 0.4) / 5.2) * 23.0 + 0.5) / 24.0
    );
    v_lightMask = step(abs(localPos.x), 9.0) * step(abs(localPos.z), 7.0);
    v_theme = state.z;
    v_viewZ = -eye.z;

    vec3 direction = normalize(normal);
    vec2 encoded = direction.xy / (abs(direction.x) + abs(direction.y) + abs(direction.z));
    if (direction.z < 0.0) {
        encoded = (1.0 - abs(encoded.yx)) * step(vec2(0.0), encoded) * 2.0 - (1.0 - abs(encoded.yx));
    }
    v_normalUv = ((encoded * 0.5 + 0.5) * 127.0 + 0.5) / 128.0;
    v_normalUv.y *= 0.5;
}
"""

    const val RACK_FRAG = """#version 300 es
precision highp float;
precision highp sampler3D;
$COMMON_BLOCK

in vec2 v_surfaceUv;
in vec3 v_lightUv;
flat in float v_theme;
in float v_viewZ;
in float v_lightMask;
in vec2 v_normalUv;

uniform sampler2D surfaceAtlas;
uniform sampler3D lightAtlas;
uniform sampler2D normalAtlas;

out vec4 fragColor;

void main() {
    vec2 surfaceUvDx = dFdx(v_surfaceUv);
    vec2 surfaceUvDy = dFdy(v_surfaceUv);
    // v_theme is flat, so the day/night offset is constant per triangle; both tiles share
    // the gradient of v_surfaceUv, exactly like the full shader.
    float nightShift = step(1.0, v_theme);
    vec2 atlasUv = v_surfaceUv + vec2(0.0, 0.5) * nightShift;
    vec3 radiance = linearColor(textureGrad(surfaceAtlas, atlasUv, surfaceUvDx, surfaceUvDy).rgb) * 4.0;
    // The normal atlas has a single level with bilinear filtering, so a fixed LOD is
    // bit-identical to implicit derivatives and stays defined inside the branch below.
    vec4 normalResponse = textureLod(normalAtlas, v_normalUv + vec2(0.0, 0.5) * nightShift, 0.0);
    if (v_theme > 0.0 && nightShift < 0.5) {
        // Theme wave in flight: the night tile only differs by a fixed half-atlas offset,
        // so both share the same mip gradient.
        vec3 night = linearColor(textureGrad(surfaceAtlas, v_surfaceUv + vec2(0.0, 0.5), surfaceUvDx, surfaceUvDy).rgb) * 4.0;
        radiance = mix(radiance, night, v_theme);
        normalResponse = mix(normalResponse, textureLod(normalAtlas, v_normalUv + vec2(0.0, 0.5), 0.0), v_theme);
    }
    if (normalParams.x > 0.5) {
        normalResponse *= vec4(4.0, 4.0, 4.0, 0.25);
    }
    vec3 color = radiance * normalResponse.rgb + vec3(normalResponse.a);
    if (v_lightMask > 0.0) {
        color += linearColor(texture(lightAtlas, v_lightUv).rgb) * 4.0 * v_lightMask * opticalLight.x * opticalLight.y;
    }
    color = mix(color, g.fogColor.xyz, smoothstep(g.fog.x, g.fog.y, v_viewZ));
    fragColor = vec4(color, 1.0);
}
"""

    /** CD 盒侧面曲名覆盖层：莱茵主题专用，带边缘柔化、菲涅尔高光与雾效融合。 */
    const val SPINE_VERT = """#version 300 es
precision highp float;
$COMMON_BLOCK
layout(location = 0) in vec3 position;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 uv;
layout(location = 3) in vec4 model0;
layout(location = 4) in vec4 model1;
layout(location = 5) in vec4 model2;
layout(location = 6) in vec4 model3;
out vec2 v_uv;
out float v_viewZ;
out vec3 v_world;
out vec3 v_normal;
void main() {
    mat4 model = mat4(model0, model1, model2, model3);
    vec4 world = model * vec4(position, 1.0);
    vec4 eye = g.view * world;
    gl_Position = correction * g.projection * eye;
    v_uv = uv;
    v_viewZ = -eye.z;
    v_world = world.xyz;
    v_normal = normalize((model * vec4(normal, 0.0)).xyz);
}
"""

    const val SPINE_FRAG = """#version 300 es
precision highp float;
$COMMON_BLOCK
uniform sampler2D spineTex;
in vec2 v_uv;
in float v_viewZ;
in vec3 v_world;
in vec3 v_normal;
out vec4 fragColor;
void main() {
    vec3 paper = linearColor(texture(spineTex, vec2(v_uv.x, 1.0 - v_uv.y)).rgb);
    float rimX = smoothstep(0.36, 0.50, abs(v_uv.x - 0.5));
    float rimY = smoothstep(0.45, 0.50, abs(v_uv.y - 0.5));
    float caseEdge = max(rimX, rimY);
    vec3 n = normalize(v_normal);
    vec3 v = normalize(g.eye.xyz - v_world);
    if (dot(n, v) < 0.0) {
        n = -n;
    }
    float fresnel = pow(1.0 - clamp(dot(n, v), 0.0, 1.0), 3.0);
    float shade = mix(0.84, 1.06, saturate(v_uv.y));
    vec3 rgb = paper * shade;
    rgb += mix(vec3(0.08, 0.09, 0.10), vec3(0.24, 0.30, 0.38), g.viewport.z) * fresnel * 0.45;
    rgb = archiveHoverGlow(rgb, v_world);
    rgb = mix(rgb, g.fogColor.rgb, smoothstep(g.fog.x, g.fog.y, v_viewZ));
    float alpha = mix(1.0, 0.36, caseEdge);
    fragColor = vec4(rgb, alpha);
}
"""

    /**
     * 俯瞰态 3D 歌单标识（Archive_HUD）与 3D 全息索引标尺（Archive_Index）共用顶点着色器。
     * 与上游 opticalGeometry.vert 同一实例化布局：mat4 model + vec4 state。
     */
    const val ARCHIVE_HUD_VERT = """#version 300 es
precision highp float;
$COMMON_BLOCK
layout(location = 0) in vec3 position;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 uv;
layout(location = 3) in vec4 model0;
layout(location = 4) in vec4 model1;
layout(location = 5) in vec4 model2;
layout(location = 6) in vec4 model3;
layout(location = 7) in vec4 state;

out vec2 v_uv;
flat out float v_a;
flat out float v_b;
flat out float v_c;

void main() {
    mat4 model = mat4(model0, model1, model2, model3);
    vec4 world = model * vec4(position, 1.0);
    gl_Position = correction * g.projection * (g.view * world);
    v_uv = uv;
    v_a = state.x;
    v_b = state.y;
    v_c = state.z;
}
"""

    /**
     * 上游 `opticalCommon.glsl::archiveHudColor` 的完整移植：
     * 8 槽 R8 字形覆盖率图集 + 逐槽 mip 夹紧防串色，明暗与选中色实时着色；
     * 并在暗色/透明玻璃主题下为字形叠加极轻无边框暗晕，确保斜贴在亮面玻璃 CD 上仍锐利可读。
     */
    const val ARCHIVE_HUD_FRAG = """#version 300 es
precision highp float;
$COMMON_BLOCK
uniform sampler2D hudAtlas;
uniform float uOpacity;
uniform float uGlassMode;
in vec2 v_uv;
flat in float v_a;
flat in float v_b;
flat in float v_c;
out vec4 fragColor;

void main() {
    if (v_a < 0.0) {
        discard;
    }
    float row = mod(floor(v_a + 0.5), 8.0);
    vec2 atlasSize = vec2(textureSize(hudAtlas, 0));
    vec2 tileSize = atlasSize / vec2(1.0, 8.0);
    vec2 pixel = vec2(v_uv.x, 1.0 - v_uv.y) * tileSize;
    float footprint = max(length(dFdx(pixel)), length(dFdy(pixel)));
    float lod = clamp(log2(max(1.0, footprint)), 0.0, 6.0);
    float inset = 0.5 * exp2(ceil(lod));
    pixel = clamp(pixel, vec2(inset), tileSize - inset);
    vec2 atlasUv = (pixel + vec2(0.0, row * tileSize.y)) / atlasSize;
    float alpha = textureLod(hudAtlas, atlasUv, lod).r;
    float fade = clamp(v_b, 0.0, 1.0);
    float theme = g.viewport.z;

    vec3 rhineInk = mix(vec3(0.125, 0.169, 0.161), vec3(0.949, 0.949, 0.910), theme);
    vec3 rhineAccent = mix(vec3(128.0 / 255.0, 86.0 / 255.0, 0.0), vec3(1.0, 0.81, 0.42), theme);
    vec3 ink = mix(rhineInk, vec3(0.94, 0.96, 0.99), uGlassMode);
    vec3 accent = mix(rhineAccent, vec3(0.45, 0.74, 1.0), uGlassMode);
    vec3 textCol = linearColor(mix(ink, accent, step(7.5, v_a)));

    float haloLod = clamp(lod + 2.2, 1.5, 6.0);
    float haloInset = 0.5 * exp2(ceil(haloLod));
    vec2 haloPixel = clamp(vec2(v_uv.x, 1.0 - v_uv.y) * tileSize, vec2(haloInset), tileSize - haloInset);
    vec2 haloUv = (haloPixel + vec2(0.0, row * tileSize.y)) / atlasSize;
    float darkOrGlass = max(theme, uGlassMode);
    float halo = textureLod(hudAtlas, haloUv, haloLod).r * mix(0.32, 0.80, uGlassMode) * darkOrGlass;

    float textA = alpha;
    float outA = clamp(textA + halo * (1.0 - textA), 0.0, 1.0);
    vec3 haloCol = mix(vec3(0.012, 0.018, 0.022), vec3(0.010, 0.018, 0.036), uGlassMode);
    vec3 outRgb = outA > 0.001 ? (textCol * textA + haloCol * halo * (1.0 - textA)) / outA : textCol;
    float finalA = outA * uOpacity * fade;
    if (finalA < 0.003) {
        discard;
    }
    fragColor = vec4(outRgb, finalA);
}
"""

    /**
     * 上游 `opticalCommon.glsl::archiveIndexColor` 的完整移植：
     * - code < -2.5：中心固定全息定位准星（菱形准星 + 四角定位框 + 向右引导条与端帽）
     * - -2.5 <= code < -1.5：贯穿视口外的笔直粗轨道线 + 段内副刻度
     * - code >= 0.5：随排滑动的主刻度与三位等宽编号（0-9 数字图集）
     */
    const val ARCHIVE_INDEX_FRAG = """#version 300 es
precision highp float;
$COMMON_BLOCK
uniform sampler2D digitAtlas;
uniform float uOpacity;
uniform float uGlassMode;
in vec2 v_uv;
flat in float v_a;
flat in float v_b;
flat in float v_c;
out vec4 fragColor;

void main() {
    vec2 uvFw = max(fwidth(v_uv), vec2(1e-5));
    vec2 digitBaseUv = vec2((v_uv.x - 0.26) / (0.18 * 10.0), 1.0 - (v_uv.y - 0.24) / 0.52);
    vec2 digitDx = dFdx(digitBaseUv);
    vec2 digitDy = dFdy(digitBaseUv);

    float theme = g.viewport.z;
    vec3 rhineInk = mix(vec3(0.125, 0.169, 0.161), vec3(0.949, 0.949, 0.910), theme);
    vec3 rhineAccent = mix(vec3(128.0 / 255.0, 86.0 / 255.0, 0.0), vec3(1.0, 0.81, 0.42), theme);
    vec3 ink = mix(rhineInk, vec3(0.94, 0.96, 0.99), uGlassMode);
    vec3 accent = mix(rhineAccent, vec3(0.45, 0.74, 1.0), uGlassMode);

    float code = v_a;
    float fade = clamp(v_b, 0.0, 1.0);
    vec4 res = vec4(0.0);

    if (code < -2.5) {
        float hx = max(0.022, 1.30 * uvFw.x);
        float hy = max(0.034, 1.30 * uvFw.y);
        vec2 rDelta = vec2((v_uv.x - 0.14) / 0.056, (v_uv.y - 0.5) / 0.098);
        float diamond = abs(rDelta.x) + abs(rDelta.y);
        float diamondFw = max(uvFw.x / 0.056 + uvFw.y / 0.098, 1e-4);
        float reticleRing = 1.0 - smoothstep(0.26, 0.26 + diamondFw * 1.2, abs(diamond - 1.0));
        float reticleCore = 1.0 - smoothstep(0.44, 0.44 + diamondFw * 1.2, diamond);

        float inBoxX = step(0.22, v_uv.x) * step(v_uv.x, 0.84);
        float inBoxY = step(0.14, v_uv.y) * step(v_uv.y, 0.86);
        float cornerX = (step(0.22, v_uv.x) * step(v_uv.x, 0.33)) + (step(0.73, v_uv.x) * step(v_uv.x, 0.84));
        float cornerY = (step(0.14, v_uv.y) * step(v_uv.y, 0.32)) + (step(0.68, v_uv.y) * step(v_uv.y, 0.86));
        float frameH = (1.0 - smoothstep(hy * 0.50, hy * 1.35, min(abs(v_uv.y - 0.14), abs(v_uv.y - 0.86)))) *
                       min(cornerX, 1.0) * inBoxX;
        float frameV = (1.0 - smoothstep(hx * 0.50, hx * 1.35, min(abs(v_uv.x - 0.22), abs(v_uv.x - 0.84)))) *
                       min(cornerY, 1.0) * inBoxY;
        float bracket = max(frameH, frameV);

        float leaderLine = (1.0 - smoothstep(hy * 0.50, hy * 1.35, abs(v_uv.y - 0.5))) *
                           step(0.84, v_uv.x) * step(v_uv.x, 0.98);
        float leaderCap = step(0.955, v_uv.x) * step(v_uv.x, 0.998) * step(0.41, v_uv.y) * step(v_uv.y, 0.59);

        float cov = max(max(reticleRing, reticleCore), max(bracket, max(leaderLine, leaderCap)));
        res = vec4(linearColor(accent), cov * uOpacity);
    } else if (code < -1.5) {
        float lineHalf = max(0.068, 1.35 * uvFw.x);
        float spine = 1.0 - smoothstep(lineHalf * 0.50, lineHalf * 1.35, abs(v_uv.x - 0.5));
        float subV = fract(v_uv.y * 4.0 + 0.5) - 0.5;
        float tickHalf = max(0.022, 1.05 * uvFw.y);
        float subTickMask = step(0.10, v_uv.y) * step(v_uv.y, 0.90) * step(0.16, v_uv.x) * step(v_uv.x, 0.50);
        float subTick = (1.0 - smoothstep(tickHalf * 0.50, tickHalf * 1.35, abs(subV / 4.0))) * subTickMask * 0.85;
        float cov = max(spine * 0.92, subTick * 0.82);
        // 轨道主干与副刻度沿段内 v_uv.y 在两端衰减值之间连续插值，随最外侧 CD 盒一同平滑淡出。
        float segFade = mix(clamp(v_b, 0.0, 1.0), clamp(v_c, 0.0, 1.0), clamp(v_uv.y, 0.0, 1.0));
        res = vec4(linearColor(ink), cov * uOpacity * segFade);
    } else if (code >= 0.5) {
        float sel = clamp(v_c, 0.0, 1.0);
        float hy = max(0.032, 1.25 * uvFw.y);
        float majorTick = (1.0 - smoothstep(hy * 0.50, hy * 1.35, abs(v_uv.y - 0.5))) *
                          step(0.02, v_uv.x) * step(v_uv.x, 0.24);

        float inDigitBox = step(0.26, v_uv.x) * step(v_uv.x, 0.80) * step(0.24, v_uv.y) * step(v_uv.y, 0.76);
        float slotCoord = clamp((v_uv.x - 0.26) / 0.18, 0.0, 2.9999);
        float slot = floor(slotCoord);
        float localU = fract(slotCoord);
        float localV = clamp(1.0 - (v_uv.y - 0.24) / 0.52, 0.0, 1.0);
        float num = clamp(floor(code + 0.5), 0.0, 999.0);
        float d0 = floor(num / 100.0);
        float d1 = mod(floor(num / 10.0), 10.0);
        float d2 = mod(num, 10.0);
        float digit = slot < 0.5 ? d0 : (slot < 1.5 ? d1 : d2);
        vec2 atlasUv = vec2((digit + (localU * 95.0 + 0.5) / 96.0) / 10.0, (localV * 127.0 + 0.5) / 128.0);
        float digitAlpha = textureGrad(digitAtlas, atlasUv, digitDx, digitDy).a * inDigitBox;

        float alpha = max(majorTick * 0.92, digitAlpha);
        res = vec4(linearColor(mix(ink, accent, sel)), alpha * uOpacity * fade);
    }

    if (res.a < 0.003) {
        discard;
    }
    fragColor = res;
}
"""

    const val QUAD_VERT = """#version 300 es
precision highp float;
$COMMON_BLOCK
out vec2 v_uv;
void main() {
    int id = gl_VertexID;
    vec2 p = vec2(id == 2 ? 3.0 : -1.0, id == 1 ? 3.0 : -1.0);
    gl_Position = correction * vec4(p, 0.0, 1.0);
    v_uv = vec2((p.x + 1.0) * 0.5, 1.0 - (p.y + 1.0) * 0.5);
}
"""

    /** 四分之一分辨率 9-tap Kawase 模糊通道（供透明主题液态玻璃面板实时折射背景使用）。 */
    const val BLUR_FRAG = """#version 300 es
precision highp float;
precision highp sampler2D;
uniform sampler2D srcTex;
uniform float uOffset;
in vec2 v_uv;
out vec4 fragColor;

vec2 flipY(vec2 uv) {
    return vec2(uv.x, 1.0 - uv.y);
}

void main() {
    vec2 texel = 1.0 / vec2(textureSize(srcTex, 0));
    vec2 uv = flipY(v_uv);
    vec2 d = texel * uOffset;
    vec3 sum = texture(srcTex, clamp(uv, texel, 1.0 - texel)).rgb * 4.0;
    sum += texture(srcTex, clamp(uv + vec2(-d.x, -d.y), texel, 1.0 - texel)).rgb * 2.0;
    sum += texture(srcTex, clamp(uv + vec2( d.x, -d.y), texel, 1.0 - texel)).rgb * 2.0;
    sum += texture(srcTex, clamp(uv + vec2(-d.x,  d.y), texel, 1.0 - texel)).rgb * 2.0;
    sum += texture(srcTex, clamp(uv + vec2( d.x,  d.y), texel, 1.0 - texel)).rgb * 2.0;
    sum += texture(srcTex, clamp(uv + vec2(-d.x * 1.5, 0.0), texel, 1.0 - texel)).rgb;
    sum += texture(srcTex, clamp(uv + vec2( d.x * 1.5, 0.0), texel, 1.0 - texel)).rgb;
    sum += texture(srcTex, clamp(uv + vec2(0.0, -d.y * 1.5), texel, 1.0 - texel)).rgb;
    sum += texture(srcTex, clamp(uv + vec2(0.0,  d.y * 1.5), texel, 1.0 - texel)).rgb;
    fragColor = vec4(sum / 16.0, 1.0);
}
"""

    const val FINAL_FRAG = """#version 300 es
precision highp float;
$COMMON_BLOCK
uniform sampler2D sceneColor;
/** TAA 历史或 FSR 输出：已经是色调映射后的 sRGB 颜色。 */
uniform sampler2D aaColor;
/** 四分之一分辨率模糊场景，供液态玻璃面板实时折射采样。 */
uniform sampler2D glassBlurTex;
/** 1 = 主色取 aaColor（TAA / FSR 的呈现阶段），0 = 走 HDR 采样 + ACES。 */
uniform float useAa;
/** 1 = 只输出色调映射结果、不做底部亚克力合成（TAA / FSR 的输入阶段）。 */
uniform float skipAcrylic;
/** 可变分辨率低档：场景有效光栅区占场景纹理的比例（1,1 = 全幅，低档按输出 60% 缩放）。 */
uniform vec2 sceneExtent;
/** 实时液态玻璃面板数量与归一化矩形（left, top, right, bottom）及参数（radiusUvY, accent, alpha, _）。 */
uniform int uGlassPanelCount;
uniform vec4 uGlassRects[12];
uniform vec4 uGlassMeta[12];
/** 底部拆分导航融球：主胶囊归一化矩形（l, t, r, b）与搜索圆键（cx, cy, radiusUvY, mergeKUvY）。 */
uniform vec4 uGlassDockPill;
uniform vec4 uGlassDockCircle;
in vec2 v_uv;
out vec4 fragColor;

vec2 flipY(vec2 uv) {
    return vec2(uv.x, 1.0 - uv.y);
}

float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float sminGlass(float a, float b, float k) {
    if (k <= 0.0001) {
        return min(a, b);
    }
    float h = max(k - abs(a - b), 0.0) / k;
    return min(a, b) - h * h * k * 0.25;
}

float sdDockGlass(vec2 pScreen, float aspect) {
    vec2 center = vec2((uGlassDockPill.x + uGlassDockPill.z) * 0.5 * aspect, (uGlassDockPill.y + uGlassDockPill.w) * 0.5);
    vec2 halfSize = vec2(max((uGlassDockPill.z - uGlassDockPill.x) * 0.5 * aspect, 0.001), max((uGlassDockPill.w - uGlassDockPill.y) * 0.5, 0.001));
    float radius = min(halfSize.x, halfSize.y);
    float dPill = sdRoundedBox(pScreen - center, halfSize, radius);
    if (uGlassDockCircle.z > 0.001) {
        vec2 cPos = vec2(uGlassDockCircle.x * aspect, uGlassDockCircle.y);
        float dCirc = length(pScreen - cPos) - uGlassDockCircle.z;
        return sminGlass(dPill, dCirc, max(uGlassDockCircle.w, 0.0));
    }
    return dPill;
}

vec2 sdRoundedBoxNormal(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    vec2 s = vec2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    if (q.x > 0.0 || q.y > 0.0) {
        vec2 g = max(q, 0.0);
        float len = max(length(g), 1e-5);
        return (g / len) * s;
    }
    return (q.x > q.y ? vec2(1.0, 0.0) : vec2(0.0, 1.0)) * s;
}

// 低档场景只栅格化在纹理左下角 origin 锚定的有效区里：按 extent 缩放采样，
// 并把过滤采样夹在有效区内，避免边缘混入清屏色或上一帧残留（参考上游 sceneColorUV）。
vec2 sceneUV(vec2 uv) {
    vec2 extent = sceneExtent;
    if (extent.x >= 0.999 && extent.y >= 0.999) {
        return flipY(uv);
    }
    vec2 texelSize = 0.5 / vec2(textureSize(sceneColor, 0));
    return clamp(flipY(uv) * extent, texelSize, extent - texelSize);
}

void main() {
    float theme = g.viewport.z;
    vec3 rgb;
    if (useAa > 0.5) {
        rgb = texture(aaColor, flipY(v_uv)).rgb;
    } else {
        // 桌面版的「远离焦点柔化」在手机端是关掉的：soften = (1-clip.z)*(1-viewport.w)*(1-backend.w)，
        // 而 uploadGlobals 把 viewport.w 写成 0、backend.w（mobileHud）写成 1，soften 恒为 0。
        // 因此 k 恒等于 1，这里只保留 k == 1 时的四点折叠（线性采样下等价 3×3 二项核）。
        vec2 texel = 1.0 / vec2(textureSize(sceneColor, 0));
        vec2 halfTexel = 0.5 * texel;
        vec3 hdr = ((texture(sceneColor, sceneUV(v_uv + vec2(halfTexel.x, halfTexel.y))).rgb
              + texture(sceneColor, sceneUV(v_uv + vec2(-halfTexel.x, halfTexel.y))).rgb
              + texture(sceneColor, sceneUV(v_uv + vec2(halfTexel.x, -halfTexel.y))).rgb
              + texture(sceneColor, sceneUV(v_uv + vec2(-halfTexel.x, -halfTexel.y))).rgb) * 4.0) / 16.0;
        // 透明主题的盘印在 HDR 缓冲里用负 alpha 标记：合成时保留原始清晰采样，不参与柔化。
        // 莱茵主题从不写负 alpha，这段对它恒不触发。
        vec4 centerTap = texture(sceneColor, sceneUV(v_uv));
        if (centerTap.a < 0.0) {
            hdr = centerTap.rgb;
        }
        rgb = outputColor(aces(hdr, mix(0.76, 0.98, theme)));
    }

    if (skipAcrylic < 0.5 && backend.w > 0.5 && backend.y > 0.0) {
        float transition = max(backend.z, 0.001);
        float fade = smoothstep(backend.y - transition, backend.y, v_uv.y);
        if (fade > 0.0) {
            // 衬底只用原始场景色做纸色混合：不再做强偏移的多抽头采样，
            // 从根源上消除「3D 内容被复制成多个错位副本」的重影。
            vec3 frosted = texture(sceneColor, sceneUV(clamp(v_uv, vec2(0.001), vec2(0.999)))).rgb;
            frosted = outputColor(aces(frosted, mix(0.76, 0.98, theme)));
            float body = smoothstep(backend.y - transition * 0.35, backend.y + transition, v_uv.y);
            float glassMode = normalParams.y;
            vec3 darkTint = mix(vec3(0.075, 0.110, 0.094), vec3(0.055, 0.078, 0.125), glassMode);
            vec3 tint = mix(vec3(0.933, 0.925, 0.894), darkTint, theme);
            float grain = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
            float maskFactor = clamp(normalParams.z * 2.0, 0.0, 1.35);
            float acrylicBlend = mix(mix(0.38, 0.80, body), mix(0.22, 0.56, body), glassMode);
            vec3 acrylic = mix(frosted, tint, acrylicBlend) + grain * 0.004;
            rgb = mix(rgb, acrylic, clamp(fade * maskFactor, 0.0, 1.0));
        }
    }

    if (skipAcrylic < 0.5 && (uGlassPanelCount > 0 || uGlassDockPill.z > uGlassDockPill.x)) {
        float aspect = g.viewport.x / max(g.viewport.y, 1.0);
        vec2 pScreen = v_uv * vec2(aspect, 1.0);
        float aa = max(1.25 / max(g.viewport.y, 1.0), 0.0008);
        for (int i = 0; i < 12; ++i) {
            if (i >= uGlassPanelCount) {
                break;
            }
            vec4 rect = uGlassRects[i];
            vec4 meta = uGlassMeta[i];
            vec2 center = vec2((rect.x + rect.z) * 0.5 * aspect, (rect.y + rect.w) * 0.5);
            vec2 halfSize = vec2(max((rect.z - rect.x) * 0.5 * aspect, 0.001), max((rect.w - rect.y) * 0.5, 0.001));
            float radius = clamp(meta.x, 0.0, min(halfSize.x, halfSize.y));
            vec2 p = pScreen - center;
            float d = sdRoundedBox(p, halfSize, radius);
            float alpha = clamp(meta.z, 0.0, 1.0);
            if (d > 0.025 || alpha <= 0.001) {
                continue;
            }
            float dShadow = sdRoundedBox(p - vec2(0.0, 0.004), halfSize, radius);
            if (dShadow > 0.0) {
                float shadow = exp(-dShadow * 88.0) * 0.24 * alpha;
                rgb *= (1.0 - shadow);
            }
            if (d < aa) {
                float bevelBand = min(0.015, min(halfSize.x, halfSize.y) * 0.65);
                float edge = 1.0 - smoothstep(-bevelBand, 0.0, d);
                float bevel = pow(edge, 2.6);
                vec2 n = sdRoundedBoxNormal(p, halfSize, radius);
                float invAspect = 1.0 / max(aspect, 0.25);
                vec2 refractOff = -n * bevel * vec2(0.011 * invAspect, 0.011);
                vec2 disp = -n * bevel * vec2(0.0018 * invAspect, 0.0018);
                vec2 uvR = clamp(v_uv + refractOff + disp, vec2(0.002), vec2(0.998));
                vec2 uvG = clamp(v_uv + refractOff, vec2(0.002), vec2(0.998));
                vec2 uvB = clamp(v_uv + refractOff - disp, vec2(0.002), vec2(0.998));
                vec3 refracted = vec3(
                    texture(glassBlurTex, flipY(uvR)).r,
                    texture(glassBlurTex, flipY(uvG)).g,
                    texture(glassBlurTex, flipY(uvB)).b
                );
                float luma = dot(refracted, vec3(0.2126, 0.7152, 0.0722));
                refracted = mix(vec3(luma), refracted, 1.32);
                vec3 baseTint = mix(vec3(0.048, 0.080, 0.142), vec3(0.10, 0.25, 0.48), meta.y * 0.60);
                vec3 glassCol = mix(refracted, baseTint, mix(0.36, 0.24, edge));
                float localTop = saturate((v_uv.y - rect.y) / max(rect.w - rect.y, 1e-4));
                glassCol += vec3(0.88, 0.94, 1.0) * (1.0 - localTop) * 0.052;
                float rim = exp(-abs(d) * 520.0);
                float innerCaustic = smoothstep(-0.007, -0.0009, d) * smoothstep(0.0, -0.0012, d);
                float keyLight = pow(max(dot(n, normalize(vec2(-0.68, -0.73))), 0.0), 1.8);
                float fillLight = pow(max(dot(n, normalize(vec2(0.68, 0.73))), 0.0), 2.2);
                vec3 rimCol = mix(vec3(0.90, 0.95, 1.0), vec3(0.44, 0.74, 1.0), meta.y * 0.65);
                glassCol += rimCol * (rim * (0.14 + 0.56 * keyLight + 0.28 * fillLight) + innerCaustic * 0.18);
                float cov = smoothstep(aa, -aa, d) * alpha;
                rgb = mix(rgb, glassCol, cov);
            }
        }
        if (uGlassDockPill.z > uGlassDockPill.x) {
            float d = sdDockGlass(pScreen, aspect);
            if (d <= 0.025) {
                float dShadow = sdDockGlass(pScreen - vec2(0.0, 0.004), aspect);
                if (dShadow > 0.0) {
                    rgb *= (1.0 - exp(-dShadow * 88.0) * 0.26);
                }
                if (d < aa) {
                    float eps = 0.0012;
                    vec2 grad = vec2(
                        sdDockGlass(pScreen + vec2(eps, 0.0), aspect) - sdDockGlass(pScreen - vec2(eps, 0.0), aspect),
                        sdDockGlass(pScreen + vec2(0.0, eps), aspect) - sdDockGlass(pScreen - vec2(0.0, eps), aspect)
                    );
                    vec2 n = grad / max(length(grad), 1e-5);
                    float edge = 1.0 - smoothstep(-0.016, 0.0, d);
                    float bevel = pow(edge, 2.5);
                    float invAspect = 1.0 / max(aspect, 0.25);
                    vec2 refractOff = -n * bevel * vec2(0.012 * invAspect, 0.012);
                    vec2 disp = -n * bevel * vec2(0.0020 * invAspect, 0.0020);
                    vec3 refracted = vec3(
                        texture(glassBlurTex, flipY(clamp(v_uv + refractOff + disp, vec2(0.002), vec2(0.998)))).r,
                        texture(glassBlurTex, flipY(clamp(v_uv + refractOff, vec2(0.002), vec2(0.998)))).g,
                        texture(glassBlurTex, flipY(clamp(v_uv + refractOff - disp, vec2(0.002), vec2(0.998)))).b
                    );
                    float luma = dot(refracted, vec3(0.2126, 0.7152, 0.0722));
                    refracted = mix(vec3(luma), refracted, 1.32);
                    vec3 baseTint = vec3(0.052, 0.086, 0.152);
                    vec3 glassCol = mix(refracted, baseTint, mix(0.38, 0.26, edge));
                    float localTop = saturate((v_uv.y - uGlassDockPill.y) / max(uGlassDockPill.w - uGlassDockPill.y, 1e-4));
                    glassCol += vec3(0.90, 0.95, 1.0) * (1.0 - localTop) * 0.058;
                    float rim = exp(-abs(d) * 520.0);
                    float innerCaustic = smoothstep(-0.007, -0.0009, d) * smoothstep(0.0, -0.0012, d);
                    float keyLight = pow(max(dot(n, normalize(vec2(-0.68, -0.73))), 0.0), 1.8);
                    float fillLight = pow(max(dot(n, normalize(vec2(0.68, 0.73))), 0.0), 2.2);
                    glassCol += vec3(0.90, 0.95, 1.0) * (rim * (0.16 + 0.56 * keyLight + 0.28 * fillLight) + innerCaustic * 0.20);
                    rgb = mix(rgb, glassCol, smoothstep(aa, -aa, d));
                }
            }
        }
    }
    fragColor = vec4(rgb, 1.0);
}
"""

    /**
     * FXAA 3.11（移植自 Qt/shaders/aaFragment.frag）：在色调映射之后的 LDR 图像上
     * 做边缘检测与方向性混合。四角 + 中心 5 次采样求边缘方向，再沿方向补两次采样。
     */
    const val FXAA_FRAG = """#version 300 es
precision highp float;
precision highp sampler2D;
uniform sampler2D color;
in vec2 v_uv;
out vec4 fragColor;

vec2 rtUV(vec2 uv) {
    return vec2(uv.x, 1.0 - uv.y);
}

vec3 fxaa(vec2 uv) {
    vec2 rcp = 1.0 / vec2(textureSize(color, 0));
    vec3 nw = texture(color, rtUV(uv + vec2(-1, -1) * rcp)).rgb;
    vec3 ne = texture(color, rtUV(uv + vec2(1, -1) * rcp)).rgb;
    vec3 sw = texture(color, rtUV(uv + vec2(-1, 1) * rcp)).rgb;
    vec3 se = texture(color, rtUV(uv + vec2(1, 1) * rcp)).rgb;
    vec3 mid = texture(color, rtUV(uv)).rgb;
    const vec3 luma = vec3(0.299, 0.587, 0.114);
    float lnw = dot(nw, luma), lne = dot(ne, luma), lsw = dot(sw, luma), lse = dot(se, luma),
          lm = dot(mid, luma);
    float lmin = min(lm, min(min(lnw, lne), min(lsw, lse)));
    float lmax = max(lm, max(max(lnw, lne), max(lsw, lse)));
    // 对比度低于阈值时说明是平坦区域，直接返回中心像素。
    if (lmax - lmin < max(0.0312, lmax * 0.125)) {
        return mid;
    }
    vec2 dir = vec2(-((lnw + lne) - (lsw + lse)), (lnw + lsw) - (lne + lse));
    float reduce = max((lnw + lne + lsw + lse) * (0.25 * 0.03125), 1.0 / 128.0);
    float scale = 1.0 / (min(abs(dir.x), abs(dir.y)) + reduce);
    dir = clamp(dir * scale, vec2(-8.0), vec2(8.0)) * rcp;
    vec3 a = 0.5 * (texture(color, rtUV(uv + dir * (1.0 / 3.0 - 0.5))).rgb +
                    texture(color, rtUV(uv + dir * (2.0 / 3.0 - 0.5))).rgb);
    vec3 b = a * 0.5 + 0.25 * (texture(color, rtUV(uv - dir * 0.5)).rgb +
                               texture(color, rtUV(uv + dir * 0.5)).rgb);
    float lb = dot(b, luma);
    return (lb < lmin || lb > lmax) ? a : b;
}

void main() {
    fragColor = vec4(fxaa(v_uv), 1.0);
}
"""

    /**
     * TAA 时间性抗锯齿（移植自 Qt/shaders/taa.frag）。
     *
     * 当前帧带着 Halton(2,3) 亚像素抖动；上一帧的历史结果按相机运动重投影到当前帧，
     * 用当前帧 3×3 邻域夹紧后按 0.9 权重混合——抖动 + 累积相当于每个像素内多次采样。
     *
     * 与桌面版的差异：桌面版用独立的 velocity 几何通道输出运动矢量；手机端省掉这一遍
     * 几何绘制（这台机器本来就吃紧），改用深度缓冲 + 当前 / 上一帧未抖动 viewProj 做**相机**
     * 重投影（与上游 velocity 同口径：抖动只算采样相位，不算几何运动）。
     * 物体自身运动（CD 旋转、滑位）没有速度信息，靠邻域夹紧压制鬼影。
     */
    const val TAA_FRAG = """#version 300 es
precision highp float;
precision highp sampler2D;
uniform sampler2D currentColor; // 本帧色调映射结果（抖动过）
uniform sampler2D historyColor; // 上一帧的 TAA 结果
uniform sampler2D depthTex;     // 本帧深度
uniform mat4 uCurInvViewProj;   // 当前帧带抖动 viewProj 的逆（深度由抖动投影渲染）
uniform mat4 uCurViewProj;      // 当前帧未抖动 viewProj
uniform mat4 uPrevViewProj;     // 上一帧未抖动 viewProj
uniform float uHistoryValid;    // 0 = 无可用历史，直接输出当前帧
in vec2 v_uv;
out vec4 fragColor;

// 离屏 FBO 是 Y-up，与 v_uv（左上原点）相反。
vec2 rtUV(vec2 uv) {
    return vec2(uv.x, 1.0 - uv.y);
}

// 历史权重取 0.9，约等于 10 帧累积（与上游 Qt 版一致；鬼影只靠 3×3 邻域夹紧压制）。
// 不要再按色差自适应降权重：高频贴图边缘每帧抖动采样差异很大，会让权重随相位反复
// 摆动，历史永远收敛不到稳定均值，画面反而持续闪烁。
// 抖动按 16 个相位循环（长于累积窗口），相位序列不会短期重复，慢速移动时残影更弱。
const float HISTORY_WEIGHT = 0.9;

void main() {
    vec3 current = texture(currentColor, rtUV(v_uv)).rgb;
    vec3 history = current;
    if (uHistoryValid > 0.5) {
        float depth = texture(depthTex, rtUV(v_uv)).r;
        vec4 ndc = vec4(v_uv.x * 2.0 - 1.0, 1.0 - 2.0 * v_uv.y, depth * 2.0 - 1.0, 1.0);
        // 深度是带抖动投影渲染的，必须用抖动后的逆矩阵还原该像素真正采到的世界点。
        vec4 world = uCurInvViewProj * ndc;
        if (abs(world.w) > 1e-6) {
            world /= world.w;
            vec4 curClip = uCurViewProj * world;
            vec4 prevClip = uPrevViewProj * world;
            if (curClip.w > 1e-6 && prevClip.w > 1e-6) {
                vec2 curNdc = curClip.xy / curClip.w;
                vec2 prevNdc = prevClip.xy / prevClip.w;
                // 重投影落在「像素网格」上：当前像素 UV + 未抖动屏幕位移（y 向下取反）。
                // 抖动只决定当前帧的亚像素采样位置，不是几何运动——不扣掉它的话
                // historyUV 会随每帧抖动相位来回漂移最多半像素，静止相机下画面持续晃动。
                vec2 historyUV = vec2(
                    v_uv.x + (prevNdc.x - curNdc.x) * 0.5,
                    v_uv.y - (prevNdc.y - curNdc.y) * 0.5
                );
                // 位移把历史 UV 推出屏幕时没有可用历史（新露出的区域），保持当前帧。
                if (all(greaterThanEqual(historyUV, vec2(0.0))) && all(lessThanEqual(historyUV, vec2(1.0)))) {
                    vec2 texel = 1.0 / vec2(textureSize(currentColor, 0));
                    // 邻域夹紧：历史颜色必须落在当前帧 3×3 范围内，抑制遮挡/解遮挡处的鬼影。
                    vec3 low = current;
                    vec3 high = current;
                    for (int y = -1; y <= 1; ++y) {
                        for (int x = -1; x <= 1; ++x) {
                            if (x == 0 && y == 0) {
                                continue;
                            }
                            vec3 neighbour = texture(currentColor, rtUV(v_uv + vec2(x, y) * texel)).rgb;
                            low = min(low, neighbour);
                            high = max(high, neighbour);
                        }
                    }
                    history = clamp(texture(historyColor, rtUV(historyUV)).rgb, low, high);
                }
            }
        }
    }
    fragColor = vec4(mix(current, history, HISTORY_WEIGHT), 1.0);
}
"""

    /**
     * FSR1 EASU（Edge-Adaptive Spatial Upsampling），移植自 Qt/shaders/fsr1_easu.frag。
     * 输入渲染分辨率，输出显示分辨率；公式来自 AMD FidelityFX SDK v1.1.4。
     * 常量由 Kotlin 侧按 Fsr1Constants.h 的 4xvec4 布局算好，这里用普通 uniform 传入。
     */
    const val EASU_FRAG = """#version 300 es
precision highp float;
precision highp sampler2D;
uniform sampler2D color;
uniform vec4 uCon0; // {inputW/outputW, inputH/outputH, .5*inputW/outputW-.5, .5*inputH/outputH-.5}
uniform vec4 uCon1; // {1/inputW, 1/inputH, 1/inputW, -1/inputH}
in vec2 v_uv;
out vec4 fragColor;

#define saturate(x) clamp(x, 0.0, 1.0)
vec2 rtUV(vec2 uv) {
    return vec2(uv.x, 1.0 - uv.y);
}

// 取一个纹素。AMD 的 gather4 依赖 ClampToEdge；texelFetch 不过采样器，手动夹紧。
vec3 easuLoad(ivec2 size, ivec2 p) {
    return texelFetch(color, clamp(p, ivec2(0), size - 1), 0).rgb;
}

// fsrEasuTapFloat：偏移旋转到梯度方向、按各向异性拉伸，再乘 Lanczos2 近似权重。
void easuTap(inout vec3 colorSum, inout float weightSum, vec2 offset, vec2 dir, vec2 len2,
             float lob, float clp, vec3 tapColor) {
    vec2 r;
    r.x = offset.x * dir.x + offset.y * dir.y;
    r.y = offset.x * (-dir.y) + offset.y * dir.x;
    r *= len2;
    float d2 = r.x * r.x + r.y * r.y;
    d2 = min(d2, clp);
    float wB = (2.0 / 5.0) * d2 - 1.0;
    float wA = lob * d2 - 1.0;
    wB *= wB;
    wA *= wA;
    wB = (25.0 / 16.0) * wB - (25.0 / 16.0 - 1.0);
    float w = wB * wA;
    colorSum += tapColor * w;
    weightSum += w;
}

// fsrEasuSetFloat：累加一个双线性角的梯度方向和长度。
void easuSet(inout vec2 dir, inout float len, vec2 pp, float weight,
             float lA, float lB, float lC, float lD, float lE) {
    float dc = lD - lC;
    float cb = lC - lB;
    float lengthX = max(abs(dc), abs(cb));
    lengthX = lengthX > 0.0 ? 1.0 / lengthX : 0.0;
    float directionX = lD - lB;
    dir.x += directionX * weight;
    lengthX = saturate(abs(directionX) * lengthX);
    lengthX *= lengthX;
    len += lengthX * weight;

    float ec = lE - lC;
    float ca = lC - lA;
    float lengthY = max(abs(ec), abs(ca));
    lengthY = lengthY > 0.0 ? 1.0 / lengthY : 0.0;
    float directionY = lE - lA;
    dir.y += directionY * weight;
    lengthY = saturate(abs(directionY) * lengthY);
    lengthY *= lengthY;
    len += lengthY * weight;
}

void main() {
    vec2 uv = rtUV(v_uv);
    vec2 inputSize = 1.0 / uCon1.xy;
    vec2 outputSize = inputSize / uCon0.xy;
    ivec2 ip = ivec2(uv * outputSize);
    vec2 pp = vec2(ip) * uCon0.xy + uCon0.zw;
    vec2 fp = floor(pp);
    pp -= fp;

    ivec2 size = textureSize(color, 0);
    ivec2 p = ivec2(fp);
    vec3 tB = easuLoad(size, p + ivec2(0, -1));
    vec3 tC = easuLoad(size, p + ivec2(1, -1));
    vec3 tI = easuLoad(size, p + ivec2(-1, 1));
    vec3 tJ = easuLoad(size, p + ivec2(0, 1));
    vec3 tF = easuLoad(size, p);
    vec3 tE = easuLoad(size, p + ivec2(-1, 0));
    vec3 tK = easuLoad(size, p + ivec2(1, 1));
    vec3 tL = easuLoad(size, p + ivec2(2, 1));
    vec3 tH = easuLoad(size, p + ivec2(2, 0));
    vec3 tG = easuLoad(size, p + ivec2(1, 0));
    vec3 tO = easuLoad(size, p + ivec2(1, 2));
    vec3 tN = easuLoad(size, p + ivec2(0, 2));

    float lB = tB.b * .5 + (tB.r * .5 + tB.g);
    float lC = tC.b * .5 + (tC.r * .5 + tC.g);
    float lI = tI.b * .5 + (tI.r * .5 + tI.g);
    float lJ = tJ.b * .5 + (tJ.r * .5 + tJ.g);
    float lF = tF.b * .5 + (tF.r * .5 + tF.g);
    float lE = tE.b * .5 + (tE.r * .5 + tE.g);
    float lK = tK.b * .5 + (tK.r * .5 + tK.g);
    float lL = tL.b * .5 + (tL.r * .5 + tL.g);
    float lH = tH.b * .5 + (tH.r * .5 + tH.g);
    float lG = tG.b * .5 + (tG.r * .5 + tG.g);
    float lO = tO.b * .5 + (tO.r * .5 + tO.g);
    float lN = tN.b * .5 + (tN.r * .5 + tN.g);

    vec2 dir = vec2(0.0);
    float len = 0.0;
    // 注意：GLSL ES 3.00 不做 int→float 隐式转换，这里的 1 必须写成 1.0。
    easuSet(dir, len, pp, (1.0 - pp.x) * (1.0 - pp.y), lB, lE, lF, lG, lJ);
    easuSet(dir, len, pp, pp.x * (1.0 - pp.y), lC, lF, lG, lH, lK);
    easuSet(dir, len, pp, (1.0 - pp.x) * pp.y, lF, lI, lJ, lK, lN);
    easuSet(dir, len, pp, pp.x * pp.y, lG, lJ, lK, lL, lO);

    vec2 dir2 = dir * dir;
    float dirR = dir2.x + dir2.y;
    bool zero = dirR < 1.0 / 32768.0;
    dirR = zero ? 1.0 : inversesqrt(dirR);
    dir.x = zero ? 1.0 : dir.x;
    dir *= dirR;

    len = len * .5;
    len *= len;

    float stretch = (dir.x * dir.x + dir.y * dir.y) / max(abs(dir.x), abs(dir.y));
    vec2 len2 = vec2(1.0 + (stretch - 1.0) * len, 1.0 - .5 * len);
    float lob = .5 + ((1.0 / 4.0 - .04) - .5) * len;
    float clp = 1.0 / lob;

    vec3 min4 = min(min(tF, tG), min(tJ, tK));
    vec3 max4 = max(max(tF, tG), max(tJ, tK));

    vec3 colorSum = vec3(0.0);
    float weightSum = 0.0;
    easuTap(colorSum, weightSum, vec2(0, -1) - pp, dir, len2, lob, clp, tB);
    easuTap(colorSum, weightSum, vec2(1, -1) - pp, dir, len2, lob, clp, tC);
    easuTap(colorSum, weightSum, vec2(-1, 1) - pp, dir, len2, lob, clp, tI);
    easuTap(colorSum, weightSum, vec2(0, 1) - pp, dir, len2, lob, clp, tJ);
    easuTap(colorSum, weightSum, vec2(0, 0) - pp, dir, len2, lob, clp, tF);
    easuTap(colorSum, weightSum, vec2(-1, 0) - pp, dir, len2, lob, clp, tE);
    easuTap(colorSum, weightSum, vec2(1, 1) - pp, dir, len2, lob, clp, tK);
    easuTap(colorSum, weightSum, vec2(2, 1) - pp, dir, len2, lob, clp, tL);
    easuTap(colorSum, weightSum, vec2(2, 0) - pp, dir, len2, lob, clp, tH);
    easuTap(colorSum, weightSum, vec2(1, 0) - pp, dir, len2, lob, clp, tG);
    easuTap(colorSum, weightSum, vec2(1, 2) - pp, dir, len2, lob, clp, tO);
    easuTap(colorSum, weightSum, vec2(0, 2) - pp, dir, len2, lob, clp, tN);

    // 归一化并做 dering（夹到 4 个最近邻的范围）。
    vec3 pix = clamp(colorSum / weightSum, min4, max4);
    fragColor = vec4(pix, 1);
}
"""

    /**
     * FSR1 RCAS（Robust Contrast Adaptive Sharpening），移植自 Qt/shaders/fsr1_rcas.frag。
     * 3x3 邻域对比度自适应锐化；输入输出同分辨率。
     */
    const val RCAS_FRAG = """#version 300 es
precision highp float;
precision highp sampler2D;
uniform sampler2D color;
uniform vec4 uCon0; // {sharpness, 0, 0, 0}，sharpness 已按 exp2(-stops) 换算
in vec2 v_uv;
out vec4 fragColor;

#define saturate(x) clamp(x, 0.0, 1.0)
vec2 rtUV(vec2 uv) {
    return vec2(uv.x, 1.0 - uv.y);
}

#define FSR_RCAS_DENOISE 1
const float FSR_RCAS_LIMIT = 0.25 - (1.0 / 16.0);

vec3 rcasLoad(ivec2 size, ivec2 p) {
    return texelFetch(color, clamp(p, ivec2(0), size - 1), 0).rgb;
}

void main() {
    vec2 uv = rtUV(v_uv);
    ivec2 size = textureSize(color, 0);
    ivec2 ip = ivec2(uv * vec2(size));

    vec3 tB = rcasLoad(size, ip + ivec2(0, -1));
    vec3 tD = rcasLoad(size, ip + ivec2(-1, 0));
    vec3 tE = rcasLoad(size, ip);
    vec3 tF = rcasLoad(size, ip + ivec2(1, 0));
    vec3 tH = rcasLoad(size, ip + ivec2(0, 1));

    float lB = tB.b * .5 + (tB.r * .5 + tB.g);
    float lD = tD.b * .5 + (tD.r * .5 + tD.g);
    float lE = tE.b * .5 + (tE.r * .5 + tE.g);
    float lF = tF.b * .5 + (tF.r * .5 + tF.g);
    float lH = tH.b * .5 + (tH.r * .5 + tH.g);

    float nz = .25 * lB + .25 * lD + .25 * lF + .25 * lH - lE;
    float lMax = max(max(max(lB, lD), max(lE, lF)), lH);
    float lMin = min(min(min(lB, lD), min(lE, lF)), lH);
    float range = lMax - lMin;
    nz = saturate(abs(nz) * (range > 0.0 ? 1.0 / range : 0.0));
    nz = -.5 * nz + 1.0;

    vec3 mn4 = min(min(tB, tD), min(tF, tH));
    vec3 mx4 = max(max(tB, tD), max(tF, tH));

    const vec2 peakC = vec2(1.0, -4.0);
    vec3 hitMin = mn4 / max(4.0 * mx4, vec3(1e-8));
    vec3 hitMax = (peakC.x - mx4) / min(4.0 * mn4 + peakC.y, vec3(-1e-8));
    vec3 lobe = max(-hitMin, hitMax);
    lobe = max(vec3(-FSR_RCAS_LIMIT), min(vec3(max(max(lobe.r, lobe.g), lobe.b)), vec3(0.0))) *
           uCon0.x;
#ifdef FSR_RCAS_DENOISE
    lobe *= nz;
#endif

    vec3 rcpL = 1.0 / (4.0 * lobe + 1.0);
    vec3 pix = (lobe * (tB + tD + tF + tH) + tE) * rcpL;
    fragColor = vec4(pix, 1);
}
"""
}
