#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform MenuLightRaysData {
    vec4 ResScaleTime;
    vec4 SourceAim;
    vec4 ColorReach;
    vec4 Params0;
    vec4 Params1;
    vec4 Params2;
    vec4 Params3;
    vec4 Shadow;
    vec4 AlphaPad;
    vec4 Pulses[4];
};

layout(location = 0) in vec2 screenUv;
layout(location = 1) in vec4 tintColor;

layout(location = 0) out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = p - i;
    vec2 w = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(
        mix(hash(i), hash(i + vec2(1.0, 0.0)), w.x),
        mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), w.x),
        w.y
    );
}

float shape(float strength, float width, float sharpness) {
    float edge = max(mix(0.5, 0.08, sharpness), width);
    return mix(strength, smoothstep(0.62 - edge, 0.62 + edge, strength), sharpness);
}

void main() {
    vec2 res = max(ResScaleTime.xy, vec2(1.0));
    float scale = max(ResScaleTime.z, 0.01);
    float uTime = ResScaleTime.w;
    vec2 uSource = SourceAim.xy;
    vec2 uAim = SourceAim.zw;
    vec3 uColor = ColorReach.rgb;
    float uReach = max(ColorReach.w, 1.0);
    float uSpread = Params0.x;
    float uLength = Params0.y;
    float uFade = Params0.z;
    float uSaturation = Params0.w;
    float uPulsating = Params1.x;
    float uNoise = Params1.y;
    float uDistortion = Params1.z;
    float uDensity = Params1.w;
    float uSharpness = Params2.x;
    float uGlow = Params2.y;
    float uHaze = Params2.z;
    float uAtmosphere = Params2.w;
    float uIntensity = Params3.x;
    float uOpacity = Params3.y;
    vec2 uIntro = Params3.zw;
    float revealAlpha = AlphaPad.x;

    vec2 coord = vec2(gl_FragCoord.x, res.y - gl_FragCoord.y) / scale;
    vec2 delta = coord - uSource;
    float dist = length(delta);
    vec2 dir = delta / max(dist, 1e-4);
    float cosAngle = dot(dir, uAim);
    float angle = cosAngle + uDistortion * sin(uTime * 2.0 + dist * 0.02) * 0.2;
    float slope = fwidth(angle);
    float depth = dist / uReach;

    float source = exp(-depth * depth * 9.0) * 0.9 + exp(-depth * 3.2) * 0.25;
    float glowLight = uGlow * source * smoothstep(-0.2, 0.6, cosAngle);
    float spread = pow(max(angle, 0.0), 1.0 / uSpread);
    float lengthFalloff = clamp(1.0 - dist / (uReach * uLength), 0.0, 1.0);
    float fadeFalloff = clamp(1.0 - dist / (uReach * uFade), 0.5, 1.0);
    float envelope = spread * lengthFalloff * fadeFalloff;
    float reveal = uIntensity * uIntro.y * (1.0 - smoothstep(uIntro.x - 0.35, uIntro.x, depth));

    vec3 backdrop = vec3(0.020, 0.022, 0.036);
    if ((envelope * 1.6 + glowLight) * reveal < 0.0015) {
        fragColor = vec4(backdrop, revealAlpha * tintColor.a);
        return;
    }

    float phaseA = angle * 36.2214 * uDensity + uTime * 1.5;
    float phaseB = -angle * 21.11349 * uDensity + uTime * 1.5;
    float phaseC = angle * 22.3991 * uDensity + uTime * 1.1;
    float phaseD = -angle * 18.0234 * uDensity + uTime * 1.1;
    float strengthA = clamp(0.75 + 0.15 * sin(phaseA) + 0.2 * cos(phaseB), 0.0, 1.0);
    float strengthB = clamp(0.75 + 0.15 * sin(phaseC) + 0.2 * cos(phaseD), 0.0, 1.0);
    float widthA = abs(0.15 * 36.2214 * cos(phaseA) + 0.2 * 21.11349 * sin(phaseB)) * uDensity * slope;
    float widthB = abs(0.15 * 22.3991 * cos(phaseC) + 0.2 * 18.0234 * sin(phaseD)) * uDensity * slope;
    float pulseA = uPulsating > 0.5 ? 0.8 + 0.2 * sin(uTime * 4.5) : 1.0;
    float pulseB = uPulsating > 0.5 ? 0.8 + 0.2 * sin(uTime * 3.3) : 1.0;
    float rayLight = envelope * (0.5 * shape(strengthA, widthA, uSharpness) * pulseA
                               + 0.4 * shape(strengthB, widthB, uSharpness) * pulseB);

    if (uHaze > 0.0) {
        float around = atan(uAim.x * dir.y - uAim.y * dir.x, cosAngle);
        vec2 drift = vec2(around * 2.2 + uTime * 0.035, depth * 2.6 - uTime * 0.11);
        float fog = 0.65 * valueNoise(drift * vec2(3.0, 1.0)) + 0.35 * valueNoise(drift * vec2(7.0, 2.3) + 4.1);
        rayLight *= mix(1.0, 0.25 + 1.2 * fog, uHaze);
    }

    if (Shadow.z > 0.0) {
        vec2 toCursor = Shadow.xy - uSource;
        float cursorDist = length(toCursor);
        float along = dot(delta, toCursor) / max(cursorDist * cursorDist, 1e-4);
        float side = abs(delta.x * toCursor.y - delta.y * toCursor.x) / max(cursorDist, 1e-4);
        float trail = max(along - 1.0, 0.0);
        float w = Shadow.w * along + 0.22 * trail * cursorDist;
        float behind = smoothstep(0.97, 1.25, along) * exp(-trail * 1.1);
        float shade = (1.0 - smoothstep(w * 0.3, w * 1.6, side)) * behind;
        rayLight *= 1.0 - Shadow.z * 0.62 * shade;
    }

    float boost = 0.0;
    for (int i = 0; i < 4; i++) {
        vec4 wave = Pulses[i];
        if (wave.z <= 0.0) continue;
        float x = (depth - wave.x) / wave.y;
        boost += wave.z * exp(-x * x);
    }
    float light = (rayLight * (1.0 + boost) + glowLight) * reveal;

    if (uNoise > 0.0) {
        float n = fract(sin(dot(coord * 0.02 + uTime * 0.1, vec2(12.9898, 78.233))) * 43758.5453123);
        light *= 1.0 - uNoise + uNoise * n;
    }

    float near = clamp(1.2 - dist / (res.y / scale), 0.0, 1.0);
    vec3 tint = mix(vec3(0.9), vec3(0.1, 0.3, 0.5) + near * vec3(0.8, 0.6, 0.5), uAtmosphere);
    float gray = dot(tint, vec3(0.299, 0.587, 0.114));
    vec3 hue = max(mix(vec3(gray), tint, uSaturation), 0.0) * uColor;

    float grain = (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5) / 255.0;
    float level = light < 0.75 ? light : 0.75 + 0.25 * (1.0 - exp(-(light - 0.75) / 0.25));
    float top = max(hue.r, max(hue.g, hue.b));
    hue = mix(hue, vec3(top), smoothstep(0.8, 1.0, level) * 0.45);
    vec3 shown = clamp(hue * level, 0.0, 1.0) * level;
    float outAlpha = clamp(level * uOpacity, 0.0, 1.0);
    vec3 rayColor = clamp(shown + grain, 0.0, level) * uOpacity;

    vec3 finalRgb = rayColor + backdrop * (1.0 - outAlpha);
    fragColor = vec4(finalRgb, revealAlpha * tintColor.a);
}
