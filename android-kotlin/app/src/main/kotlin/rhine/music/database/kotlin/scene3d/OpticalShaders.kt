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
};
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
    vec2 texelUv = (surfaceUv * (rectSize - 1.0) + 0.5) / rectSize;
    v_surfaceUv = (rectOrigin + texelUv * rectSize) / 1024.0;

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
    if (v_mode < 0.5) {
        return base;
    }
    vec3 n = normalize(v_normal);
    vec3 l = KEY_LIGHT;
    vec3 v = normalize(g.eye.xyz - v_world);
    float ndl = max(dot(n, l), 0.0);
    float spec = pow(max(dot(n, normalize(l + v)), 0.0), mix(20.0, 90.0, gloss)) * mix(0.18, 0.85, gloss);
    return base * (0.55 + 0.45 * ndl) + vec3(spec);
}

void main() {
    float cardFade = clamp(1.0 - m.emission.z, 0.0, 1.0);
    vec2 surfaceUvDx = dFdx(v_surfaceUv);
    vec2 surfaceUvDy = dFdy(v_surfaceUv);

    if (m.flags.x == 1.0) {
        if (!gl_FrontFacing && v_mode > 0.5) {
            vec3 paperBack = mix(vec3(0.82, 0.80, 0.76), vec3(0.15, 0.16, 0.17), v_theme);
            fragColor = vec4(linearColor(paperBack), v_quality * cardFade);
            return;
        }
        vec4 ink = texture(label, vec2(v_uv.x, 1.0 - v_uv.y));
        vec3 rgb = linearColor(ink.rgb);
        float amount = 1.0 - smoothstep(0.12, 0.65, dot(rgb, vec3(0.2126, 0.7152, 0.0722)));
        rgb = mix(rgb, mix(vec3(0.023, 0.032, 0.037), vec3(0.78, 0.78, 0.71), amount), v_theme);
        fragColor = vec4(rgb, ink.a * v_quality * cardFade);
        return;
    }
    if (!gl_FrontFacing && v_mode > 0.5) {
        vec3 back = mix(m.color.rgb, m.darkColor.rgb, v_theme);
        back = mix(back, g.fogColor.xyz, smoothstep(g.fog.x, g.fog.y, v_viewZ));
        fragColor = vec4(back, m.color.a * cardFade);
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
    if (m.flags.x == 4.0 && v_mode > 0.5) {
        vec3 ivory = mix(m.color.rgb, m.darkColor.rgb, v_theme) + bakedIllumination();
        ivory = keyLight(ivory, 0.35);
        ivory = mix(ivory, g.fogColor.xyz, smoothstep(g.fog.x, g.fog.y, v_viewZ));
        fragColor = vec4(ivory, m.color.a * cardFade);
        return;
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

    if (m.flags.x == 3.0 && v_mode > 0.5) {
        vec3 n = normalize(v_normal);
        vec3 v = normalize(g.eye.xyz - v_world);
        float ndv = clamp(dot(n, v), 0.0, 1.0);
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
        float alpha = clamp(0.06 + rim * 1.30 + fresnel * 0.35 + frost * 0.06, 0.0, 0.92);
        fragColor = vec4(glass, alpha * cardFade);
        return;
    }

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

    if (m.flags.x == 6.0) {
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

    color = mix(color, g.fogColor.xyz, smoothstep(g.fog.x, g.fog.y, v_viewZ));
    fragColor = vec4(color, m.color.a * cardFade);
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

    const val FINAL_FRAG = """#version 300 es
precision highp float;
$COMMON_BLOCK
uniform sampler2D sceneColor;
in vec2 v_uv;
out vec4 fragColor;

void main() {
    float theme = g.viewport.z;
    float distanceFromFocus = smoothstep(0.05, 0.48, abs(v_uv.y - 0.52));
    float soften = (1.0 - g.clip.z) * (1.0 - g.viewport.w) * (1.0 - backend.w);
    vec2 texel = (1.0 + 6.0 * distanceFromFocus * soften) / vec2(textureSize(sceneColor, 0));
    float k = 1.0 + 6.0 * distanceFromFocus * soften;
    vec3 hdr;
    if (k >= 1.0 - 1e-5 && k <= 1.0 + 1e-5) {
        if (normalParams.y > 0.5) {
            // 轻量 FXAA 亮度边缘检测平滑
            vec2 px = 1.0 / vec2(textureSize(sceneColor, 0));
            vec3 cM = texture(sceneColor, rtUV(v_uv)).rgb;
            vec3 cNW = texture(sceneColor, rtUV(v_uv + vec2(-px.x, -px.y))).rgb;
            vec3 cNE = texture(sceneColor, rtUV(v_uv + vec2(px.x, -px.y))).rgb;
            vec3 cSW = texture(sceneColor, rtUV(v_uv + vec2(-px.x, px.y))).rgb;
            vec3 cSE = texture(sceneColor, rtUV(v_uv + vec2(px.x, px.y))).rgb;
            vec3 luma = vec3(0.299, 0.587, 0.114);
            float lNW = dot(cNW, luma);
            float lNE = dot(cNE, luma);
            float lSW = dot(cSW, luma);
            float lSE = dot(cSE, luma);
            float lM = dot(cM, luma);
            float lMin = min(lM, min(min(lNW, lNE), min(lSW, lSE)));
            float lMax = max(lM, max(max(lNW, lNE), max(lSW, lSE)));
            float contrast = lMax - lMin;
            hdr = contrast > 0.04 ? (cM * 4.0 + (cNW + cNE + cSW + cSE) * 2.0) / 12.0 : cM;
        } else {
            vec2 halfTexel = 0.5 * texel;
            hdr = ((texture(sceneColor, rtUV(v_uv + vec2(halfTexel.x, halfTexel.y))).rgb
                  + texture(sceneColor, rtUV(v_uv + vec2(-halfTexel.x, halfTexel.y))).rgb
                  + texture(sceneColor, rtUV(v_uv + vec2(halfTexel.x, -halfTexel.y))).rgb
                  + texture(sceneColor, rtUV(v_uv + vec2(-halfTexel.x, -halfTexel.y))).rgb) * 4.0) / 16.0;
        }
    } else {
        vec2 diag = 0.8 * texel;
        hdr = texture(sceneColor, rtUV(v_uv)).rgb * 4.0;
        hdr += (texture(sceneColor, rtUV(v_uv + vec2(diag.x, diag.y))).rgb
              + texture(sceneColor, rtUV(v_uv + vec2(-diag.x, diag.y))).rgb
              + texture(sceneColor, rtUV(v_uv + vec2(diag.x, -diag.y))).rgb
              + texture(sceneColor, rtUV(v_uv + vec2(-diag.x, -diag.y))).rgb) * 3.0;
        hdr /= 16.0;
    }
    vec3 rgb = outputColor(aces(hdr, mix(0.76, 0.98, theme)));

    if (backend.w > 0.5 && backend.y > 0.0) {
        float transition = max(backend.z, 0.001);
        float fade = smoothstep(backend.y - transition, backend.y, v_uv.y);
        if (fade > 0.0) {
            vec2 radius = vec2(20.0 * fade * g.viewport.x / 393.0) / vec2(textureSize(sceneColor, 0));
            vec3 frosted = texture(sceneColor, rtUV(clamp(v_uv, vec2(0.001), vec2(0.999)))).rgb * 0.24;
            frosted += texture(sceneColor, rtUV(clamp(v_uv + vec2(0.75, 0.35) * radius, vec2(0.001), vec2(0.999)))).rgb * 0.19;
            frosted += texture(sceneColor, rtUV(clamp(v_uv + vec2(-0.75, -0.35) * radius, vec2(0.001), vec2(0.999)))).rgb * 0.19;
            frosted += texture(sceneColor, rtUV(clamp(v_uv + vec2(-0.35, 0.75) * radius, vec2(0.001), vec2(0.999)))).rgb * 0.19;
            frosted += texture(sceneColor, rtUV(clamp(v_uv + vec2(0.35, -0.75) * radius, vec2(0.001), vec2(0.999)))).rgb * 0.19;
            frosted = outputColor(aces(frosted, mix(0.76, 0.98, theme)));
            float body = smoothstep(backend.y - transition * 0.35, backend.y + transition, v_uv.y);
            vec3 tint = mix(vec3(0.933, 0.925, 0.894), vec3(0.075, 0.110, 0.094), theme);
            float grain = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
            float maskFactor = clamp(normalParams.z * 2.0, 0.0, 1.35);
            vec3 acrylic = mix(frosted, tint, mix(0.38, 0.8, body)) + grain * 0.004;
            rgb = mix(rgb, acrylic, clamp(fade * maskFactor, 0.0, 1.0));
        }
    }
    fragColor = vec4(rgb, 1.0);
}
"""
}
