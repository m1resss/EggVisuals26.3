#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform MenuSideRaysData {
    vec4 ResTimeBlend;
    vec4 ColorA;
    vec4 ColorB;
    vec4 Params0;
    vec4 Params1;
    vec4 FrameAim;
    vec4 FocusSway;
};

layout(location = 0) in vec2 screenUv;
layout(location = 1) in vec4 tintColor;

layout(location = 0) out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = p - i;
    vec2 w = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, w.x), mix(c, d, w.x), w.y);
}

float shafts(float u, float t, float seed, float aa, float sharpness, float swayWeight) {
    float sway = (0.4 * sin(t * 0.31 + seed) + 0.24 * sin(t * 0.17 + seed * 2.3)) * swayWeight;
    float n = 0.7 * noise(vec2(u + sway + seed, t * 0.3))
            + 0.3 * noise(vec2(u * 2.4 + sway * 1.5 + seed * 1.7, t * 0.45 + 3.0));
    float width = mix(0.5, 0.1, sharpness);
    float s = mix(smoothstep(0.5 - width, 0.5 + width, n), 0.5, aa);
    return mix(0.05, 1.0, s);
}

float motes(vec2 p, float cell, float t, float seed) {
    p += vec2(t * 0.021, -t * 0.013) + seed * 7.31;
    vec2 grid = p / cell;
    vec2 id = floor(grid);
    vec2 f = grid - id;
    float h = hash(id + seed);
    if (h > 0.5) return 0.0;
    vec2 center = 0.25 + 0.5 * vec2(hash(id + 1.7 + seed), hash(id + 3.1 + seed));
    center += 0.1 * vec2(sin(t * 0.7 + h * 31.0), cos(t * 0.6 + h * 23.0));
    float size = mix(0.035, 0.09, hash(id + 5.3 + seed));
    float edge = length(fwidth(grid)) * 0.7;
    float twinkle = 0.55 + 0.45 * sin(t * 1.9 + h * 41.0);
    return (1.0 - smoothstep(size - edge, size + edge, length(f - center))) * twinkle;
}

void main() {
    vec2 res = max(ResTimeBlend.xy, vec2(1.0));
    float t = ResTimeBlend.z;
    float blendVal = ResTimeBlend.w;
    vec3 colA = ColorA.rgb;
    float intensity = ColorA.w;
    vec3 colB = ColorB.rgb;
    float spread = ColorB.w;
    float density = Params0.x;
    float sharpness = Params0.y;
    float falloff = Params0.z;
    float glow = Params0.w;
    float saturation = Params1.x;
    float dust = Params1.y;
    float opacity = Params1.z;
    float reveal = Params1.w;
    float flipX = FrameAim.x;
    float flipY = FrameAim.y;
    float sideMode = FrameAim.z;
    float aim = FrameAim.w;
    vec3 focus = FocusSway.xyz;
    float revealAlpha = FocusSway.w;
    float swayWeight = 1.0;

    float aspect = res.x / res.y;
    vec2 q = (gl_FragCoord.xy - 0.5 * res) / res.y;
    if (flipX > 0.5) q.x = -q.x;
    if (flipY > 0.5) q.y = -q.y;

    vec2 source = sideMode > 0.5 ? vec2(aspect * 0.5 + 0.42, 0.3) : vec2(aspect * 0.5 + 0.1, 0.62);
    float heading = (sideMode > 0.5 ? 3.42 : -2.48) + aim + 0.035 * sin(t * 0.21) * swayWeight;
    vec2 v = q - source;
    float r = length(v);
    float angle = mod(atan(v.y, v.x) - heading + 3.14159265, 6.28318531) - 3.14159265;
    float u = angle * density;
    float aa = smoothstep(0.12, 0.45, fwidth(u));
    float offset = spread * 0.22;
    float fanA = exp(-pow((angle + offset) / spread, 2.0) * 1.4);
    float fanB = exp(-pow((angle - offset) / (spread * 1.15), 2.0) * 1.4);
    float focusMask = 1.0 + focus.z * exp(-pow((angle - focus.x) / focus.y, 2.0));
    float lightA = fanA * shafts(u, t, 0.0, aa, sharpness, swayWeight) * focusMask;
    float lightB = fanB * shafts(u * 0.83, t * 0.6, 17.0, aa, sharpness, swayWeight) * focusMask;
    float reach = 1.0 / (1.0 + pow(r / 0.4, falloff));
    vec3 glowColor = mix(colA, colB, blendVal);
    vec3 light = (colA * lightA * (1.0 - blendVal) + colB * lightB * blendVal) * 2.0 * reach;
    light += glowColor * glow * exp(-pow(r / 0.4, 2.0));
    if (dust > 0.0) {
        float sparkle = motes(q, 0.06, t, 0.0) + 0.7 * motes(q, 0.038, t * 0.8, 9.0);
        light += mix(glowColor, vec3(1.0), 0.6) * sparkle * (lightA + lightB) * reach * dust * 2.5;
    }
    light *= intensity * (1.0 - smoothstep(reveal * 2.6 - 0.45, reveal * 2.6, r)) * smoothstep(0.0, 0.35, reveal);
    float gray = dot(light, vec3(0.2126, 0.7152, 0.0722));
    light = max(mix(vec3(gray), light, saturation), 0.0);
    float peak = max(light.r, max(light.g, light.b));
    float grain = (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5) / 255.0;

    float mapped = 1.0 - exp(-peak);
    vec3 tone = light * (mapped / max(peak, 1e-4));
    tone = mix(tone, vec3(mapped), smoothstep(0.7, 1.0, mapped) * 0.55);
    vec3 shown = clamp(tone * opacity, 0.0, 1.0);
    float alpha = max(shown.r, max(shown.g, shown.b));
    vec3 color = clamp(shown * alpha + grain, 0.0, 1.0);
    color = min(color, vec3(alpha));

    vec3 backdrop = vec3(0.020, 0.022, 0.036);
    vec3 finalRgb = color + backdrop * (1.0 - alpha);
    fragColor = vec4(finalRgb, revealAlpha * tintColor.a);
}
