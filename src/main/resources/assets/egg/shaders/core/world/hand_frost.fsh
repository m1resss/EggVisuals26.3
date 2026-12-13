#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(std140) uniform HandFrostUniforms {
    mat4 InvProj;
    mat4 ViewToItem0;
    mat4 ViewToItem1;
    vec4 ItemCenter0;
    vec4 ItemCenter1;
    vec4 FrostState;
    vec4 LightState;
    vec4 MaskState;
};

layout(location = 0) out vec4 fragColor;

float hash3(vec3 p) {
    p = fract(p * vec3(443.897, 441.423, 437.195));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

vec3 hash33(vec3 p) {
    p = vec3(
        dot(p, vec3(127.1, 311.7, 74.7)),
        dot(p, vec3(269.5, 183.3, 246.1)),
        dot(p, vec3(113.5, 271.9, 124.6))
    );
    return fract(sin(p) * 43758.5453123);
}

float noise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = hash3(i);
    float n100 = hash3(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash3(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash3(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash3(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash3(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash3(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash3(i + vec3(1.0, 1.0, 1.0));
    float nx00 = mix(n000, n100, f.x);
    float nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x);
    float nx11 = mix(n011, n111, f.x);
    return mix(mix(nx00, nx10, f.y), mix(nx01, nx11, f.y), f.z);
}

float fbm3(vec3 p) {
    float v = 0.0;
    float a = 0.50;
    for (int i = 0; i < 4; i++) {
        v += a * noise3(p);
        p = p * 2.13 + vec3(7.3, 13.1, 19.7);
        a *= 0.48;
    }
    return v;
}

float depthBoundaryAt(ivec2 pixel, float centerDepth, int r) {
    float n1 = abs(texelFetch(Sampler1, pixel + ivec2(r, 0), 0).r - centerDepth);
    float n2 = abs(texelFetch(Sampler1, pixel - ivec2(r, 0), 0).r - centerDepth);
    float n3 = abs(texelFetch(Sampler1, pixel + ivec2(0, r), 0).r - centerDepth);
    float n4 = abs(texelFetch(Sampler1, pixel - ivec2(0, r), 0).r - centerDepth);
    float d1 = abs(texelFetch(Sampler1, pixel + ivec2(r, r), 0).r - centerDepth);
    float d2 = abs(texelFetch(Sampler1, pixel + ivec2(-r, r), 0).r - centerDepth);
    float d3 = abs(texelFetch(Sampler1, pixel + ivec2(r, -r), 0).r - centerDepth);
    float d4 = abs(texelFetch(Sampler1, pixel + ivec2(-r, -r), 0).r - centerDepth);
    float m = max(max(max(n1, n2), max(n3, n4)), max(max(d1, d2), max(d3, d4)));
    return smoothstep(0.0009, 0.0095, m);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(Sampler1, pixel, 0).r;
    if (depth >= 0.9999) {
        discard;
    }
    if (MaskState.x > 0.5) {
        float armDepth = texelFetch(Sampler2, pixel, 0).r;
        if (armDepth <= depth + 0.00025) {
            discard;
        }
    }

    vec2 texSize = vec2(textureSize(Sampler0, 0));
    vec2 ndc = (gl_FragCoord.xy / texSize) * 2.0 - 1.0;
    float ndcZ = mix(depth * 2.0 - 1.0, depth, FrostState.w);
    vec4 vp = InvProj * vec4(ndc, ndcZ, 1.0);
    vec3 viewPos = vp.xyz / vp.w;

    vec3 dPdx = dFdx(viewPos);
    vec3 dPdy = dFdy(viewPos);
    vec3 rawN = cross(dPdx, dPdy);
    float nLen = length(rawN);
    vec3 N = nLen > 1e-6 ? rawN / nLen : vec3(0.0, 0.0, 1.0);
    vec3 V = normalize(-viewPos);
    if (dot(N, V) < 0.0) {
        N = -N;
    }

    float fresnel = pow(1.0 - clamp(dot(N, V), 0.0, 1.0), 2.1);

    float resScale = clamp(texSize.y / 1080.0, 0.65, 2.2);
    float b1 = depthBoundaryAt(pixel, depth, max(1, int(round(1.5 * resScale))));
    float b2 = depthBoundaryAt(pixel, depth, max(2, int(round(4.0 * resScale))));
    float b3 = depthBoundaryAt(pixel, depth, max(4, int(round(8.5 * resScale))));
    float b4 = depthBoundaryAt(pixel, depth, max(6, int(round(15.0 * resScale))));

    vec3 baseCol = texelFetch(Sampler0, pixel, 0).rgb;
    float baseLuma = dot(baseCol, vec3(0.299, 0.587, 0.114));

    vec3 cL = texelFetch(Sampler0, pixel - ivec2(1, 0), 0).rgb;
    vec3 cR = texelFetch(Sampler0, pixel + ivec2(1, 0), 0).rgb;
    vec3 cU = texelFetch(Sampler0, pixel + ivec2(0, 1), 0).rgb;
    vec3 cD = texelFetch(Sampler0, pixel - ivec2(0, 1), 0).rgb;
    float texEdge = smoothstep(0.03, 0.18, length(cL - cR) + length(cU - cD));

    float rimZone = clamp(b1 * 0.42 + b2 * 0.34 + b3 * 0.24 + b4 * 0.15 + fresnel * 0.44 + texEdge * 0.18, 0.0, 1.0);

    vec3 localPos = viewPos;
    float localScale = 36.0;
    if (ItemCenter0.w > 0.5) {
        if (ItemCenter1.w > 0.5) {
            vec3 d0 = viewPos - ItemCenter0.xyz;
            vec3 d1 = viewPos - ItemCenter1.xyz;
            localPos = dot(d0, d0) <= dot(d1, d1)
                ? (ViewToItem0 * vec4(viewPos, 1.0)).xyz
                : (ViewToItem1 * vec4(viewPos, 1.0)).xyz;
        } else {
            localPos = (ViewToItem0 * vec4(viewPos, 1.0)).xyz;
        }
        localScale = 24.0;
    }

    vec3 sp = localPos * localScale;
    vec3 warp = (vec3(
        noise3(sp * 0.48),
        noise3(sp * 0.48 + 13.7),
        noise3(sp * 0.48 + 27.4)
    ) - 0.5) * 1.15;

    float baseFbm = fbm3(sp * 0.72 + warp * 0.55);
    float fineFbm = fbm3(sp * 2.15 + warp * 0.85);

    vec3 dp = sp * 1.15 + warp * 0.90;
    float ridgeA = 1.0 - abs(noise3(dp + vec3(dp.y * 0.65, -dp.x * 0.65, 0.0)) * 2.0 - 1.0);
    float ridgeB = 1.0 - abs(noise3(dp * 1.42 + vec3(-dp.y * 0.70, dp.x * 0.70, 11.3)) * 2.0 - 1.0);
    float fineVeins = pow(clamp(max(ridgeA, ridgeB), 0.0, 1.0), 4.2);

    float frostGrain = noise3(localPos * (localScale * 4.5) + warp * 0.25);
    float microCrust = smoothstep(0.42, 0.86, fineFbm * 0.68 + frostGrain * 0.32);

    float frostP = clamp(FrostState.x, 0.0, 1.0);
    float growth = smoothstep(0.02, 1.0, frostP);

    float creepField = rimZone * (0.58 + 0.52 * baseFbm) + fineVeins * (0.24 + 0.42 * rimZone) + max(0.0, baseFbm - 0.56) * 0.26;
    float threshold = mix(1.02, 0.22, growth);
    float mask = smoothstep(threshold - 0.16, threshold + 0.20, creepField);

    float branchDetail = fineVeins * smoothstep(mix(0.88, 0.10, growth), mix(1.02, 0.52, growth), rimZone * 0.80 + baseFbm * 0.38);
    float rimeDensity = clamp(mask * (0.35 + 0.65 * microCrust) + branchDetail * 0.48 + b1 * smoothstep(0.05, 0.5, frostP) * 0.28, 0.0, 1.0);

    float frostAlpha = clamp(rimeDensity * (0.10 + 0.36 * rimZone + 0.16 * branchDetail) * smoothstep(0.01, 0.24, frostP), 0.0, 0.46);
    if (frostAlpha <= 0.005) {
        discard;
    }

    vec3 L = normalize(LightState.xyz);
    vec3 H = normalize(L + V);
    vec3 microN = normalize(N + (hash33(floor(localPos * (localScale * 3.3))) - 0.5) * 0.65);
    float wrapDiff = clamp(dot(microN, L) * 0.40 + 0.60, 0.30, 1.0);

    vec3 gPos = localPos * (localScale * 3.0);
    vec3 gCell = floor(gPos);
    vec3 gLocal = fract(gPos);
    vec3 gJitter = hash33(gCell);
    float gDist = length(gLocal - (0.25 + 0.50 * gJitter));
    vec3 glintN = normalize(N + (gJitter - 0.5) * 1.45);
    float glintAlign = pow(max(dot(glintN, H), 0.0), 22.0);
    float shimmer = 0.60 + 0.40 * sin(FrostState.z * 1.9 + gJitter.x * 27.0);
    float sparkle = step(0.72, hash3(gCell + 61.7)) * (1.0 - smoothstep(0.05, 0.25, gDist)) * glintAlign * shimmer * mask;

    float surfaceLight = clamp(mix(LightState.w * 0.52, 0.92, clamp(baseLuma * 2.2 + LightState.w * 0.35, 0.0, 1.0)), 0.28, 0.96);
    vec3 cooledBase = mix(baseCol, vec3(baseLuma) * vec3(0.84, 0.92, 1.03), 0.48);
    vec3 hoarfrost = mix(vec3(0.68, 0.80, 0.91), vec3(0.86, 0.93, 0.99), microCrust * 0.70 + branchDetail * 0.30) * surfaceLight * wrapDiff;

    vec3 resultColor = mix(cooledBase, hoarfrost, clamp(0.45 + 0.40 * microCrust + 0.25 * branchDetail, 0.0, 0.88));
    resultColor += vec3(0.90, 0.96, 1.00) * sparkle * 0.55 * surfaceLight;

    float meltWarm = FrostState.y * rimZone * (1.0 - smoothstep(0.0, 0.40, frostAlpha));
    resultColor += vec3(0.95, 0.54, 0.22) * meltWarm * 0.18;

    fragColor = vec4(resultColor, frostAlpha);
}
