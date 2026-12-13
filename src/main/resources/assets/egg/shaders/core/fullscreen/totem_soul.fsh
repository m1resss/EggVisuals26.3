#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
layout(std140) uniform EggFlame {
    float Time;
    float Speed;
    float Rise;
    float Decay;
    float Sway;
    float CamShiftX;
    float CamShiftY;
    float TexColor;
    float SharpFlip;
    float ScanPhase;
    float ScanSpan;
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

float fbm(vec2 p) {
    float sum = 0.0;
    float amp = 0.55;
    for (int i = 0; i < 3; i++) {
        sum += amp * noise2(p);
        p = p * 2.03 + vec2(17.1, 31.7);
        amp *= 0.48;
    }
    return sum;
}

void main() {
    float progress = clamp(Time, 0.0, 1.0);
    float isGl = clamp(CamShiftX, 0.0, 1.0);
    float upDir = mix(-1.0, 1.0, isGl);
    float screenY = mix(texCoord0.y, 1.0 - texCoord0.y, isGl);
    vec2 pixel = 1.0 / max(vec2(textureSize(Sampler0, 0)), vec2(1.0));

    bool hasBodyMetrics = Rise > 0.015;
    float aspect = max(Sway, 0.25);
    float bodyY = hasBodyMetrics ? (Speed - screenY) / Rise : 0.55;
    float bodyX = hasBodyMetrics ? (texCoord0.x - Decay) / max(Rise * aspect, 0.02) : 0.0;

    float flow = CamShiftY * 2.6 + progress * 1.1;
    vec2 noiseCoord = vec2(bodyX * 3.4, bodyY * 3.8 - flow * 0.9);
    float wispA = fbm(noiseCoord);
    float wispB = fbm(noiseCoord * 1.7 + vec2(3.7, -flow * 0.7));
    float wisp = mix(wispA, wispB, 0.45);

    // Lower ghost-tail zone (waist down to slightly below feet)
    float lower = hasBodyMetrics ? (1.0 - smoothstep(0.02, 0.56, bodyY)) : 0.0;
    float lowerCurve = pow(lower, 1.25);
    float spanScale = min(abs(Rise), 0.50);

    // Flowing wavy ribbons & tendrils like a classic floating ghost hem
    float curvedX = bodyX
        + sin(bodyY * 9.5 - flow * 2.9) * 0.14 * lower
        + (wispA - 0.5) * 0.16 * lower;
    float ribbonA = 0.5 + 0.5 * sin(curvedX * 15.5 + bodyY * 3.5 - flow * 1.3);
    float ribbonB = 0.5 + 0.5 * sin(curvedX * 26.0 - bodyY * 4.5 + flow * 1.9 + 1.4);
    float tendrils = pow(mix(ribbonA, ribbonB, 0.42), 1.3);

    float swayWave = sin(bodyY * 11.0 - flow * 3.6 + bodyX * 2.4) * 0.65
                   + sin(bodyY * 20.0 - flow * 5.8 - bodyX * 3.6) * 0.35;

    // Horizontal wave sway + slight downward pull of the hem into wavy tails
    float dx = (swayWave * 0.075 + (wispA - 0.5) * 0.055) * spanScale * aspect * lowerCurve;
    float belowFeet = hasBodyMetrics ? max(0.0, 0.18 - bodyY) : 0.0;
    float tailPull = belowFeet * (0.45 + 0.95 * tendrils) * smoothstep(-0.22, 0.05, bodyY + 0.16 * tendrils);
    float dy = upDir * spanScale * (tailPull * 0.95 - (wisp - 0.35) * 0.022 * lower);

    vec2 vaporUv = clamp(texCoord0 + vec2(dx, dy), pixel * 0.5, 1.0 - pixel * 0.5);

    float blurScale = mix(0.8, 3.6, clamp(lower * 0.85 + 0.3 * progress, 0.0, 1.0));
    vec2 blurStep = pixel * blurScale;
    vec4 center = texture(Sampler0, vaporUv);
    vec4 mistUp = texture(Sampler0, clamp(vaporUv + vec2(0.0, upDir * blurStep.y * 1.25), pixel * 0.5, 1.0 - pixel * 0.5));
    vec4 mistDown = texture(Sampler0, clamp(vaporUv - vec2(0.0, upDir * blurStep.y * 0.85), pixel * 0.5, 1.0 - pixel * 0.5));
    vec4 mistLeft = texture(Sampler0, clamp(vaporUv - vec2(blurStep.x, 0.0), pixel * 0.5, 1.0 - pixel * 0.5));
    vec4 mistRight = texture(Sampler0, clamp(vaporUv + vec2(blurStep.x, 0.0), pixel * 0.5, 1.0 - pixel * 0.5));

    vec4 mistSample = (mistUp * 1.25 + mistDown * 0.85 + mistLeft + mistRight) / 4.1;
    float mistBlend = clamp(lower * 0.65 + progress * 0.25, 0.0, 0.82);
    vec4 snapshot = mix(center, mistSample, mistBlend);
    if (snapshot.a <= 0.002) discard;

    // Scalloped wavy bottom edge: deep flowing tails instead of a straight cut
    float hemMask = 1.0;
    if (hasBodyMetrics) {
        float dissolveRise = 0.22 * smoothstep(0.35, 1.0, progress);
        float wavyEdge = -0.14 + dissolveRise + 0.38 * (1.0 - tendrils) + 0.14 * (1.0 - wispB);
        hemMask = smoothstep(wavyEdge - 0.05, wavyEdge + 0.16, bodyY);
        // Carve airy translucent gaps between the lower ghost ribbons
        float ribbonGap = mix(1.0, 0.42 + 0.58 * tendrils, lowerCurve * 0.85);
        hemMask *= ribbonGap;
    }

    float luminance = clamp(dot(snapshot.rgb, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
    vec3 shadedTint = tint.rgb * (0.19 + 0.76 * sqrt(luminance));
    vec3 sourceColor = clamp(snapshot.rgb * 1.16, 0.0, 1.0);
    vec3 blue = mix(sourceColor, shadedTint, 0.48 + 0.24 * lower);

    // Subtle drapery fold highlights along the wavy ghost strands
    float foldLight = 1.0 + lower * (tendrils - 0.45) * 0.34;
    vec3 mistColor = mix(blue * foldLight, mix(tint.rgb, vec3(0.90, 1.0, 1.0), 0.55), lower * 0.48 + (1.0 - center.a) * 0.22);

    float innerNeighbor = min(
        min(texture(Sampler0, clamp(vaporUv + vec2(pixel.x, 0.0), pixel * 0.5, 1.0 - pixel * 0.5)).a,
            texture(Sampler0, clamp(vaporUv - vec2(pixel.x, 0.0), pixel * 0.5, 1.0 - pixel * 0.5)).a),
        min(texture(Sampler0, clamp(vaporUv + vec2(0.0, pixel.y), pixel * 0.5, 1.0 - pixel * 0.5)).a,
            texture(Sampler0, clamp(vaporUv - vec2(0.0, pixel.y), pixel * 0.5, 1.0 - pixel * 0.5)).a)
    );
    float rim = max(0.0, center.a - innerNeighbor) * (1.0 - 0.45 * lower);

    float finalAlpha = snapshot.a * hemMask * tint.a;
    if (finalAlpha <= 0.002) discard;

    vec3 finalRgb = mix(mistColor, vec3(0.88, 1.0, 1.0), 0.28 * rim);
    fragColor = vec4(clamp(finalRgb, 0.0, 1.0), clamp(finalAlpha, 0.0, 1.0));
}
