#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(std140) uniform ScreenDropletsUniforms {
    vec4 Params; // x: timeSec, y: strength (0..1), z: aspect (w/h), w: isGl (1.0=GL, 0.0=non-GL)
    vec4 Motion; // x: windShift, y: splashBoost, z: density, w: unused
};

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 tint;
layout(location = 0) out vec4 fragColor;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

// One trickling raindrop layer: mixes fast straight rivulets (~55%) with slower gently-meandering drops (~45%)
vec4 dropLayer(vec2 uv, float t, float scale, float seedOffset, float presence, bool fastStream) {
    vec2 aspectGrid = vec2(2.1, 1.0) * scale;
    vec2 st = uv * aspectGrid;
    float colId = floor(st.x);
    float colShift = hash12(vec2(colId, seedOffset));
    float baseSpeed = fastStream ? (0.46 + 0.18 * colShift) : (0.17 + 0.06 * colShift);
    st.y += t * baseSpeed + colShift * 5.7;

    vec2 cellId = floor(st);
    vec2 gv = fract(st) - 0.5;

    float n = hash12(cellId + seedOffset * 17.3);
    float activeMask = smoothstep(1.0 - presence, 1.0 - presence * 0.65, n);
    if (activeMask <= 0.001) {
        return vec4(0.0);
    }

    float phase = t * (fastStream ? (1.15 + 0.45 * fract(n * 19.1)) : (0.60 + 0.30 * fract(n * 19.1))) + n * 6.28318;
    // Fast straight drops glide swiftly with light gravity surges; slow drops use stick-slip
    float ySlide = fastStream
            ? -sin(phase + sin(phase) * 0.22) * 0.44
            : -sin(phase + sin(phase + sin(phase) * 0.5)) * 0.40;

    // Straight path for fast streams (tiny micro-deviation); gentle low-frequency curve for slow drops
    float baseX = (fract(n * 34.5) - 0.5) * 0.62;
    float waveAmp = fastStream ? 0.025 : 0.13;
    float waveFreq = fastStream ? 4.0 : 5.2;
    float wiggleX = baseX + (0.42 - abs(baseX)) * sin(uv.y * waveFreq + n * 41.0) * waveAmp;

    vec2 p = gv - vec2(wiggleX, ySlide);
    p.y *= 1.0 / 2.1;
    // Fast drops stretch slightly more vertically into a crisp teardrop
    float tear = smoothstep(-0.18, 0.22, p.y);
    p.x *= mix(1.0, fastStream ? 1.42 : 1.24, tear * 0.58);

    float d = length(p);
    float dropRadius = mix(0.072, 0.132, fract(n * 73.7)) * mix(0.76, 1.08, activeMask);
    float mainDrop = smoothstep(dropRadius, dropRadius * 0.22, d) * activeMask;

    // Micro trail beads left behind the sliding drop
    vec2 trailP = gv - vec2(wiggleX, 0.0);
    float trailFreq = fastStream ? 8.5 : 6.0;
    trailP.y = (fract(trailP.y * trailFreq) - 0.5) / trailFreq;
    trailP.y *= 1.0 / 2.1;
    float trailDist = length(trailP);
    float trailReach = fastStream ? 0.50 : 0.42;
    float aboveDrop = smoothstep(-0.02, 0.05, gv.y - ySlide) * smoothstep(trailReach, 0.06, gv.y - ySlide);
    float trailRadius = mix(0.012, fastStream ? 0.026 : 0.030, aboveDrop);
    float trailDrop = smoothstep(trailRadius, trailRadius * 0.25, trailDist) * aboveDrop * activeMask;

    vec2 nMain = -p * (mainDrop / max(dropRadius, 0.001));
    vec2 nTrail = -trailP * (trailDrop / max(trailRadius, 0.001)) * 0.55;
    float mask = clamp(mainDrop + trailDrop * 0.78, 0.0, 1.0);
    return vec4(nMain + nTrail, mask, mainDrop);
}

// Fine static dew beads that appear & softly evaporate
vec3 staticBeads(vec2 uv, float t, float scale, float presence) {
    vec2 st = uv * scale;
    vec2 id = floor(st);
    vec2 gv = fract(st) - 0.5;
    vec2 rnd = hash22(id + 11.7);

    float life = sin(t * (0.45 + rnd.x * 0.55) + rnd.y * 6.28318);
    float vis = smoothstep(0.35 - presence * 0.45, 0.95, life);
    if (vis <= 0.001) return vec3(0.0);

    vec2 p = gv - (rnd - 0.5) * 0.62;
    float r = mix(0.045, 0.095, rnd.x) * (0.65 + 0.35 * vis);
    float d = length(p);
    float m = smoothstep(r, r * 0.25, d) * vis;
    return vec3(-p * (m / max(r, 0.001)) * 0.55, m);
}

void main() {
    float t = Params.x;
    float strength = clamp(Params.y, 0.0, 1.0);
    float aspect = max(Params.z, 0.5);
    float isGl = clamp(Params.w, 0.0, 1.0);
    float windShift = Motion.x;
    float splash = clamp(Motion.y, 0.0, 1.0);
    float density = clamp(Motion.z, 0.2, 1.5);

    vec2 sampleUv = texCoord0;
    // Canonical top-down screen UV (y=0 bottom, y=1 top)
    vec2 uv = vec2(sampleUv.x, mix(1.0 - sampleUv.y, sampleUv.y, isGl));
    vec2 centered = (uv - 0.5) * vec2(aspect, 1.0);

    // Keep the immediate crosshair area clean for PvP readability, stronger toward mid/outer lens
    float radial = length(centered);
    float centerGuard = smoothstep(0.09, 0.36, radial);
    float edgeWeight = mix(0.32, 1.0, centerGuard);
    float presence = clamp((0.36 + 0.32 * splash) * density * strength * edgeWeight, 0.0, 0.85);

    vec2 dropUv = centered + vec2(windShift * 0.04 * (0.5 - uv.y), 0.0);

    // Layer 1: fast straight heavy drops; Layer 2: slower gently-curving drops; Layer 3: fine static dew
    vec4 layer1 = dropLayer(dropUv, t * 0.95, 3.8, 1.0, presence * 0.92, true);
    vec4 layer2 = dropLayer(dropUv * 1.15 + vec2(1.73, 0.41), t * 1.05 + 9.2, 5.2, 2.0, presence * 0.65, false);
    vec3 beads = staticBeads(dropUv + vec2(3.1, 1.4), t, 14.0, presence * 0.85);

    vec2 normal2d = layer1.xy * 1.15 + layer2.xy * 0.82 + beads.xy * 0.55;
    float mask = clamp(max(max(layer1.z, layer2.z * 0.92), beads.z * 0.72), 0.0, 1.0) * strength;

    if (mask <= 0.002) {
        discard;
    }

    // Optical refraction (flip Y offset when OpenGL origin is bottom-left)
    float ySign = mix(-1.0, 1.0, isGl);
    vec2 refractDelta = vec2(normal2d.x / aspect, normal2d.y * ySign) * (0.044 * strength);
    vec2 uvR = clamp(sampleUv + refractDelta * 1.06, vec2(0.001), vec2(0.999));
    vec2 uvG = clamp(sampleUv + refractDelta, vec2(0.001), vec2(0.999));
    vec2 uvB = clamp(sampleUv + refractDelta * 0.94, vec2(0.001), vec2(0.999));

    vec3 refracted = vec3(
        texture(Sampler0, uvR).r,
        texture(Sampler0, uvG).g,
        texture(Sampler0, uvB).b
    );

    // Subtle 3D liquid lighting: top-left specular glint + bottom-right rim + faint meniscus shadow
    vec2 nDir = normalize(normal2d + vec2(1e-4));
    float rim = clamp(length(normal2d) * 1.35, 0.0, 1.0);
    float specTop = pow(max(0.0, dot(nDir, normalize(vec2(-0.35, 0.85)))), 4.0) * rim;
    float specBot = pow(max(0.0, dot(nDir, normalize(vec2(0.30, -0.85)))), 3.0) * rim;
    float shade = max(0.0, dot(nDir, normalize(vec2(0.25, -0.92)))) * rim * 0.14;

    vec3 col = refracted * (1.0 - shade);
    col += vec3(0.86, 0.94, 1.0) * (specTop * 0.42 + specBot * 0.18) * strength;
    col = mix(col, col * vec3(0.96, 0.99, 1.03) + vec3(0.015, 0.025, 0.04), rim * 0.22 * strength);

    fragColor = vec4(clamp(col, 0.0, 1.0), clamp(mask * 0.96, 0.0, 1.0));
}
