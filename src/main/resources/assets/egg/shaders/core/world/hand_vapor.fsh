#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0; // Heavily blurred, smooth quarter-res hand/item field (premult rgb + soft alpha)
uniform sampler2D Sampler1; // Full-res hand depth buffer (for crisp cutout behind hand/item)

layout(std140) uniform HandVaporUniforms {
    vec4 VaporParams;   // x: time, y: height, z: intensity, w: speed
    vec4 StyleParams;   // x: turbulence, y: glow, z: useSampledColor (0/1), w: outerAura (0/1)
    vec4 ColorPrimary;  // rgb: lower/main color, a: isOpenGl (1.0 on GL)
    vec4 ColorAccent;   // rgb: upper/accent color, a: aspect (w / h)
};

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 tint;
layout(location = 0) out vec4 fragColor;

float hash21(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm2(vec2 p) {
    float sum = 0.0;
    float amp = 0.54;
    for (int i = 0; i < 3; i++) {
        sum += amp * noise2(p);
        p = p * 2.04 + vec2(13.7, 29.3);
        amp *= 0.48;
    }
    return sum;
}

bool isHandPixel(float d) {
    return d > 0.0001 && d < 0.9999;
}

void main() {
    vec2 uv = texCoord0;
    // Strictly BEHIND the hand & held item
    if (isHandPixel(texture(Sampler1, uv).r)) {
        discard;
    }

    float isGl = clamp(ColorPrimary.a, 0.0, 1.0);
    float upDir = mix(-1.0, 1.0, isGl);
    float aspect = max(ColorAccent.a, 0.5);

    float t = VaporParams.x * max(VaporParams.w, 0.1);
    float maxH = clamp(VaporParams.y, 0.05, 0.50);
    float intensity = clamp(VaporParams.z, 0.0, 2.5);
    float turb = clamp(StyleParams.x, 0.0, 2.5);
    float glowAmt = clamp(StyleParams.y, 0.0, 2.0);
    float useSampled = clamp(StyleParams.z, 0.0, 1.0);
    float outerAura = clamp(StyleParams.w, 0.0, 1.0);

    // Fluid rising 2D curl-warped vapor field (completely organic, zero geometric corners)
    vec2 p = vec2(uv.x * aspect, mix(1.0 - uv.y, uv.y, isGl));
    vec2 q = vec2(
        fbm2(p * 3.8 + vec2(0.0, -t * 1.10)),
        fbm2(p * 3.8 + vec2(4.7, -t * 1.32 + 2.3))
    );
    vec2 r = vec2(
        fbm2(p * 5.2 + q * 1.85 + vec2(1.9, -t * 1.65)),
        fbm2(p * 5.2 + q * 1.85 + vec2(8.3, -t * 1.48))
    );
    float vaporCloud = mix(r.x, r.y, 0.5);
    float vaporTendrils = smoothstep(0.24, 0.84, fbm2(p * 7.8 + r * 1.6 + vec2(0.0, -t * 2.15)));

    // Strong curling UV offset that pulls smooth blurred vapor upward & sideways in swirling plumes
    float swirlAmt = (0.35 + 0.75 * turb);
    vec2 curlUv = vec2(
        ((q.x - 0.5) * 0.13 + (r.x - 0.5) * 0.075) * swirlAmt / aspect,
        -upDir * ((0.18 + 0.82 * vaporCloud) * maxH * 0.92 + (r.y - 0.5) * 0.045 * swirlAmt)
    );

    // 5 smooth taps along the rising curved stream from the pre-blurred silhouette field
    vec4 acc = vec4(0.0);
    float wSum = 0.0;
    float hAccum = 0.0;
    for (int i = 0; i < 5; i++) {
        float frac = (float(i) + 0.35) / 5.0;
        vec2 sampleUv = uv + vec2(curlUv.x * (0.35 + 1.15 * frac), curlUv.y * frac);
        if (sampleUv.x <= 0.002 || sampleUv.x >= 0.998 || sampleUv.y <= 0.002 || sampleUv.y >= 0.998) {
            continue;
        }
        vec4 s = texture(Sampler0, sampleUv);
        float w = (1.0 - frac * 0.55) * (0.65 + 0.35 * sin(frac * 3.14159));
        acc += s * w;
        wSum += w;
        hAccum += frac * s.a * w;
    }

    vec4 field = wSum > 0.001 ? (acc / wSum) : vec4(0.0);
    // Optional soft immediate-contour aura (from the already-blurred field, so it's round & pillowy)
    vec4 nearField = texture(Sampler0, clamp(uv + vec2(curlUv.x * 0.18, -upDir * 0.012), vec2(0.002), vec2(0.998)));

    float rawDensity = field.a;
    if (rawDensity <= 0.004 && nearField.a <= 0.004) {
        discard;
    }

    float h = rawDensity > 0.004 ? clamp(hAccum / max(acc.a, 0.001), 0.0, 1.0) : 0.0;

    // Carve smooth vapor plumes out of the soft density field so it reads as drifting steam, never a solid block
    float smoothEnvelope = smoothstep(0.04, 0.58, rawDensity);
    float plumeBreakup = smoothstep(0.22, 0.84, vaporCloud * 0.72 + vaporTendrils * 0.42);
    float verticalFade = 1.0 - smoothstep(0.32 + 0.52 * vaporCloud, 0.98, h);
    float mainSteam = smoothEnvelope * (0.22 + 1.05 * plumeBreakup) * verticalFade;
    float softContour = outerAura * smoothstep(0.06, 0.55, nearField.a) * (0.25 + 0.75 * vaporCloud) * 0.38;

    float vaporStrength = (mainSteam + softContour) * intensity;

    // Keep crosshair center completely unobstructed
    vec2 fromCenter = (uv - vec2(0.5)) * vec2(aspect, 1.0);
    float crosshairClear = smoothstep(0.06, 0.20, length(fromCenter));
    float alpha = vaporStrength * 0.66 * crosshairClear * tint.a;
    if (alpha <= 0.004) {
        discard;
    }

    vec3 lowerCol = ColorPrimary.rgb;
    vec3 upperCol = ColorAccent.rgb;
    if (useSampled > 0.01) {
        vec4 colSrc = field.a > nearField.a * 0.5 ? field : nearField;
        if (colSrc.a > 0.004) {
            vec3 rawItem = colSrc.rgb / colSrc.a;
            float luma = dot(rawItem, vec3(0.2126, 0.7152, 0.0722));
            vec3 vivid = mix(vec3(luma), rawItem, 1.38);
            vivid = clamp(vivid * 1.18 + vec3(0.06), 0.0, 1.0);
            lowerCol = mix(lowerCol, vivid, useSampled);
            upperCol = mix(upperCol, mix(vivid, vec3(0.93, 0.98, 1.0), 0.44), useSampled);
        }
    }

    float colorBlend = smoothstep(0.06, 0.80, h + (vaporCloud - 0.5) * 0.30);
    vec3 vaporCol = mix(lowerCol, upperCol, colorBlend);
    float airyHighlight = clamp((vaporTendrils * 0.42 + h * 0.35) * glowAmt * 0.48, 0.0, 0.68);
    vec3 finalRgb = mix(vaporCol, vec3(0.95, 0.99, 1.0), airyHighlight);
    finalRgb *= (0.90 + 0.42 * glowAmt);

    fragColor = vec4(clamp(finalRgb, 0.0, 1.0), clamp(alpha, 0.0, 0.74));
}
