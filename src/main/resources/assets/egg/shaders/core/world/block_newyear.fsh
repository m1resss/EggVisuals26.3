#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec4 surface;
layout(location = 1) in vec4 vertexColor;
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
    return mix(
        mix(hash21(i), hash21(i + vec2(1.0, 0.0)), u.x),
        mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

vec3 garlandColor(float idx) {
    int k = int(mod(floor(idx), 4.0));
    if (k == 0) return vec3(1.00, 0.28, 0.34); // Warm festive red
    if (k == 1) return vec3(1.00, 0.82, 0.36); // Warm gold
    if (k == 2) return vec3(0.24, 0.90, 0.58); // Pine emerald
    return vec3(0.48, 0.88, 1.00);             // Ice cyan
}

// Delicate 6-fold procedural snowflake SDF in [-1, 1] space
float snowflake(vec2 p, float angle, float aa) {
    float c = cos(angle), s = sin(angle);
    p = mat2(c, -s, s, c) * p;
    float r = length(p);
    if (r > 0.56) return 0.0;

    // Fold into 60-degree wedge (6-fold symmetry)
    float a = atan(p.y, p.x);
    float sector = 1.04719755; // pi / 3
    a = abs(mod(a + sector * 0.5, sector) - sector * 0.5);
    vec2 q = vec2(cos(a), sin(a)) * r;

    // Main crystal spine
    float d = max(abs(q.y), q.x - 0.44);
    d = max(d, -q.x);

    // Inner & outer crystalline branches at 60 degrees
    vec2 b1 = q - vec2(0.18, 0.0);
    float d1 = max(abs(b1.y * 0.5 - b1.x * 0.8660254), abs(b1.x * 0.5 + b1.y * 0.8660254) - 0.11);
    d1 = max(d1, -b1.x);

    vec2 b2 = q - vec2(0.32, 0.0);
    float d2 = max(abs(b2.y * 0.5 - b2.x * 0.8660254), abs(b2.x * 0.5 + b2.y * 0.8660254) - 0.08);
    d2 = max(d2, -b2.x);

    // Tiny hexagonal core ring
    float core = abs(r - 0.095);

    float dist = min(min(d, min(d1, d2)), core);
    float line = 1.0 - smoothstep(0.008, 0.015 + aa, dist);
    float glow = exp(-dist * 26.0) * 0.34;
    return (line * 0.85 + glow) * (1.0 - smoothstep(0.42, 0.52, r));
}

void main() {
    vec2 p = surface.xy;
    float focus = step(8.0, surface.z);
    float width = (surface.z - 1.0 - focus * 8.0) * 0.0048;
    float t = surface.w - 1.0; // 0..1 repeating phase
    float tau = t * 6.2831853;
    float aa = max(0.002, length(fwidth(p)));

    // 1. Frosted icy border & crystalline corner frost
    float edge = 1.0 - max(abs(p.x), abs(p.y));
    float rim = 1.0 - smoothstep(width, width + aa * 1.2, edge);
    float cornerFactor = smoothstep(0.62, 1.38, length(p));
    float frostNoise = noise2(p * 11.0 + vec2(3.1, 7.4)) * 0.65 + noise2(p * 23.0) * 0.35;
    float cornerFrost = cornerFactor * smoothstep(0.32, 0.82, frostNoise) * exp(-edge * 7.5);

    vec3 iceTint = mix(vec3(0.76, 0.94, 1.0), vertexColor.rgb, 0.32);
    vec3 col = iceTint * (rim * 0.82 + cornerFrost * 0.72);
    float alpha = rim * 0.74 + exp(-edge * 22.0) * 0.14 + cornerFrost * 0.42;

    // 2. Twinkling festive garland bulbs neatly spaced along all 4 edges
    float bulbInset = 0.935;
    float alongX = (p.x + 1.0) * 2.0; // 4 bulbs across top & bottom
    float alongY = (p.y + 1.0) * 2.0; // 4 bulbs across left & right

    float bx = (floor(alongX) + 0.5) * 0.5 - 1.0;
    float by = (floor(alongY) + 0.5) * 0.5 - 1.0;

    float dTop = length(p - vec2(bx,  bulbInset));
    float dBot = length(p - vec2(bx, -bulbInset));
    float dRight = length(p - vec2( bulbInset, by));
    float dLeft  = length(p - vec2(-bulbInset, by));

    float minD = dTop;
    float bulbId = floor(alongX);
    if (dBot < minD)   { minD = dBot;   bulbId = floor(alongX) + 2.0; }
    if (dRight < minD) { minD = dRight; bulbId = floor(alongY) + 1.0; }
    if (dLeft < minD)  { minD = dLeft;  bulbId = floor(alongY) + 3.0; }

    float twinkle = 0.68 + 0.32 * sin(tau * 2.0 + bulbId * 1.75);
    float bulbCore = 1.0 - smoothstep(0.022, 0.036 + aa, minD);
    float bulbHalo = exp(-minD * 22.0) * 0.55 * twinkle;
    vec3 bCol = garlandColor(bulbId);

    col += mix(bCol, vec3(1.0, 0.98, 0.92), bulbCore * 0.55) * (bulbCore * 0.95 + bulbHalo);
    alpha += bulbCore * 0.90 + bulbHalo * 0.65;

    // 3. Focused face: delicate rotating 6-point snowflake + soft snow sparkles
    if (focus > 0.5) {
        float flake = snowflake(p, tau * 0.5, aa);
        vec3 flakeCol = mix(vec3(0.86, 0.97, 1.0), vec3(1.0), 0.55);
        col += flakeCol * flake * 0.82;
        alpha += flake * 0.64;

        // Subtle falling snow sparkles inside the aimed face
        vec2 sp = p * 5.2 + vec2(sin(tau + p.y * 3.0) * 0.18, t * 4.0);
        vec2 sid = floor(sp);
        vec2 sf = fract(sp) - 0.5;
        float sr = hash21(sid);
        if (sr > 0.72) {
            vec2 off = (vec2(hash21(sid + 4.1), hash21(sid + 9.7)) - 0.5) * 0.55;
            float sd = length(sf - off);
            float spark = exp(-sd * sd * 95.0) * (0.45 + 0.55 * sin(tau * 3.0 + sr * 25.0)) * smoothstep(0.05, 0.25, edge);
            col += vec3(0.92, 0.98, 1.0) * spark * 0.75;
            alpha += spark * 0.52;
        }
    }

    float finalAlpha = clamp(alpha, 0.0, 0.95) * vertexColor.a;
    if (finalAlpha <= 0.004) discard;
    fragColor = vec4(clamp(col, 0.0, 1.0), finalAlpha);
}
