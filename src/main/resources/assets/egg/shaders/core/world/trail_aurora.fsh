#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform CausticUniforms {
    float uProgress;
    float uTime;
    float uDispersion;
    float uBrightness;
    vec4 uAccent;
    float uAlpha;
    float uTwist;
    vec2 uPad;
};

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float hash21(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise1(float x) {
    float i = floor(x);
    float f = fract(x);
    float u = f * f * (3.0 - 2.0 * f);
    return mix(hash11(i), hash11(i + 1.0), u);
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

float auroraCurtain(float x, float t) {
    float n1 = noise1(x * 1.25 + t * 0.38);
    float n2 = noise1(x * 2.85 - t * 0.72 + 4.7);
    float n3 = noise1(x * 5.80 + t * 1.15 + 11.3);
    float pillars = n1 * 0.52 + n2 * 0.33 + n3 * 0.15;
    return smoothstep(0.18, 0.86, pillars);
}

void main() {
    float u = texCoord.x;
    float v = clamp(texCoord.y, 0.0, 1.0);
    float speed = 0.65 + 0.55 * clamp(uDispersion, 0.0, 2.5);
    float t = uTime * speed;

    // Rising 2D vapor turbulence so the upper aurora dissolves into soft drifting mist
    float topZone = smoothstep(0.24, 0.88, v);
    vec2 vaporCoord = vec2(u * 1.65 + sin(v * 3.2 - t * 0.55) * 0.35, v * 3.1 - t * 0.72);
    float vaporA = fbm2(vaporCoord);
    float vaporB = fbm2(vaporCoord * 1.85 + vec2(vaporA * 1.4, -t * 0.48));
    float vapor = mix(vaporA, vaporB, 0.52);

    // Rays stay crisp near the lower curtain, then curl & diffuse into vapor as they rise
    float rayDrift = v * (0.20 * sin(u * 0.7 - t * 0.5)) + (vaporA - 0.5) * 0.95 * topZone * topZone;
    float rayX = u + rayDrift;
    float rays = auroraCurtain(rayX, t);
    float fineRays = mix(0.55 + 0.45 * sin(rayX * 13.5 - t * 2.0 + rays * 4.0), 0.75 + 0.35 * vaporB, topZone * 0.85);

    // Organic vapor-dissolved upper crest (guaranteed zero hard cutoff before v = 0.95)
    float bottomSoft = smoothstep(0.0, 0.13, v);
    float hardTopGuard = 1.0 - smoothstep(0.76, 0.96, v);
    float vaporCrest = 0.38 + 0.36 * rays + (vapor - 0.46) * 0.44;
    float rayEnvelope = 1.0 - smoothstep(vaporCrest - 0.14, vaporCrest + 0.24, v);
    float mistyPlume = smoothstep(0.26, 0.78, vapor) * topZone * (1.0 - smoothstep(0.52, 0.94, v));

    float bottomRim = exp(-pow((v - 0.15) / 0.09, 2.0)) * (0.52 + 0.62 * rays);
    float shimmer = 0.84 + 0.16 * sin(u * 2.6 - t * 1.8 + v * 3.2);

    float curtainBody = bottomSoft * rayEnvelope * (0.28 + 0.84 * rays) * fineRays;
    float vaporTop = mistyPlume * (0.34 + 0.56 * rays);
    float energy = ((curtainBody * 0.86 + vaporTop * 0.72) * hardTopGuard + bottomRim * 0.76) * shimmer * clamp(uBrightness, 0.35, 2.6);

    float alpha = energy * vertexColor.a * uAlpha;
    if (alpha <= 0.004) discard;

    // Vertical color gradient with airy vapor lightening in the dissolving top wisps
    float colorMix = smoothstep(0.14, 0.78, v + (vapor - 0.5) * 0.24);
    vec3 baseCol = mix(vertexColor.rgb, uAccent.rgb, colorMix);
    float mistGlow = clamp(mistyPlume * 0.38 * hardTopGuard, 0.0, 0.35);
    float coreWhite = clamp(bottomRim * 0.40 + pow(rays, 2.2) * (1.0 - v) * 0.22 + mistGlow, 0.0, 0.65);
    vec3 finalCol = mix(baseCol, vec3(0.92, 0.99, 1.0), coreWhite);

    fragColor = vec4(clamp(finalCol, 0.0, 1.0), clamp(alpha, 0.0, 0.80));
}
