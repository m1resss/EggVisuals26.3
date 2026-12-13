#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform CausticUniforms {
    vec4 uParams;      // x=countdownRatio (0..1), y=time, z=inFlight (0 or 1), w=brightness
    vec4 uAccentColor; // rgb=rift color, w=1.0
    vec4 uFade;        // x=alpha, y=openScale (0..1), z=closingFlash (0..1), w=0
};

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float starField(vec2 uv, float scale, float t) {
    vec2 gv = fract(uv * scale) - 0.5;
    vec2 id = floor(uv * scale);
    float rnd = hash21(id);
    if (rnd < 0.72) return 0.0;
    vec2 offs = vec2(hash21(id + 13.7), hash21(id + 29.1)) - 0.5;
    float d = length(gv - offs * 0.58);
    float twinkle = 0.55 + 0.45 * sin(t * 4.5 + rnd * 24.0);
    return smoothstep(0.16, 0.015, d) * twinkle;
}

void main() {
    float openScale = max(0.08, uFade.y);
    vec2 p = texCoord / openScale;
    float r = length(p);
    if (r > 1.0) discard;

    float ang = atan(p.y, p.x);
    float aa = max(fwidth(r), 0.008);

    float countdownRatio = clamp(uParams.x, 0.0, 1.0);
    float time = uParams.y;
    float inFlight = uParams.z;
    float brightness = uParams.w;
    float baseAlpha = uFade.x;
    float closingFlash = clamp(uFade.z, 0.0, 1.0);

    vec3 accent = clamp(uAccentColor.rgb, vec3(0.05), vec3(1.0));
    vec3 rimWhite = mix(accent, vec3(0.92, 0.96, 1.0), 0.52);

    // 1. Deep Ender Void Core (r < 0.68)
    float coreRadius = 0.68 + 0.014 * sin(ang * 9.0 + time * 6.5);
    float coreMask = 1.0 - smoothstep(coreRadius - aa * 1.4, coreRadius + aa * 1.4, r);

    float cs = cos(time * (0.45 + inFlight * 0.65));
    float sn = sin(time * (0.45 + inFlight * 0.65));
    vec2 rotP = mat2(cs, -sn, sn, cs) * p;

    float stars = starField(rotP + vec2(time * 0.04, 0.0), 8.5, time) * 0.85
                + starField(rotP * 1.35 - vec2(0.0, time * 0.05), 13.0, time * 1.2) * 0.65;

    float swirlArg = ang * 4.0 + log(r + 0.09) * 6.2 - time * (3.6 + inFlight * 3.0);
    float swirl = 0.5 + 0.5 * sin(swirlArg);
    float swirl2 = 0.5 + 0.5 * sin(ang * 3.0 - log(r + 0.14) * 4.5 + time * 2.4);
    float vortex = pow(swirl, 2.2) * 0.65 + pow(swirl2, 2.0) * 0.35;
    float rimFadeIn = smoothstep(0.10, 0.66, r);

    vec3 deepVoid = vec3(0.022, 0.010, 0.052);
    vec3 voidColor = deepVoid
                   + accent * (vortex * (0.30 + 0.55 * rimFadeIn) * brightness)
                   + mix(accent, vec3(1.0), 0.75) * (stars * smoothstep(0.65, 0.12, r));

    // 2. Event Horizon Glowing Rim (r ~ 0.68)
    float rimDist = abs(r - coreRadius);
    float rimGlow = exp(-rimDist * 26.0);
    float rimSharp = 1.0 - smoothstep(0.012, 0.028 + aa, rimDist);

    // 3. Outer Countdown Arc / Lock-on Brackets (r ~ 0.85)
    float arcDist = abs(r - 0.85);
    float arcBand = 1.0 - smoothstep(0.016, 0.032 + aa, arcDist);
    float normAng = fract((ang + 1.5707963) / 6.2831853);
    float outerIntensity = 0.0;
    float outerTrack = arcBand * 0.16;

    if (inFlight > 0.5) {
        // Drains clockwise toward 0 ms as pearl approaches
        float arcFill = 1.0 - smoothstep(countdownRatio - 0.02, countdownRatio + 0.02, normAng);
        if (countdownRatio <= 0.01) arcFill = 0.0;
        float arcHalo = exp(-arcDist * 24.0) * arcFill * 0.55;
        outerIntensity = max(arcBand * arcFill, max(outerTrack, arcHalo));
    } else {
        // 3 Rotating sleek lock-on brackets while aiming
        float bWave = cos((ang - time * 1.45) * 3.0);
        float bracket = smoothstep(0.32, 0.55, bWave);
        float bracketHalo = exp(-arcDist * 22.0) * bracket * 0.42;
        outerIntensity = max(arcBand * bracket * 0.85, max(outerTrack, bracketHalo));
    }

    // 4. Soft Outer Void Halo + Collapse Shockwave
    float outerHalo = exp(-max(0.0, r - coreRadius) * 7.5) * 0.48 * (1.0 - r);
    float shockDist = abs(r - (0.35 + closingFlash * 0.62));
    float shockWave = closingFlash > 0.01 ? exp(-shockDist * 22.0) * (1.0 - closingFlash) * 1.25 : 0.0;

    float alpha = max(coreMask * 0.90, max(rimGlow, max(outerIntensity, max(outerHalo, shockWave))));
    alpha = clamp(alpha, 0.0, 1.0) * baseAlpha;
    if (alpha < 0.006) discard;

    vec3 finalRgb = mix(accent * 0.72, voidColor, coreMask);
    finalRgb += rimWhite * (rimSharp * 0.92 + rimGlow * 0.58) * brightness;
    finalRgb += mix(accent, vec3(1.0), 0.35) * (outerIntensity * 0.90 * brightness);
    finalRgb += vec3(0.95, 0.90, 1.0) * shockWave;

    fragColor = vec4(clamp(finalRgb, vec3(0.0), vec3(1.0)), alpha);
}
