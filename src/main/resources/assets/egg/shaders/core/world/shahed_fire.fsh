#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        v += amp * noise(p);
        p = p * 2.07 + vec2(13.1, 7.7);
        amp *= 0.5;
    }
    return v;
}

void main() {
    if (texCoord.x > 6.5 && texCoord.x < 10.5) {
        vec2 p = texCoord - vec2(8.0, 0.0);
        float angle = atan(p.y, p.x);
        float r = length(p);
        float jag = 0.12 * sin(angle * 7.0) + 0.07 * cos(angle * 11.0 + 1.4);
        float d = r + jag;
        float core = 1.0 - smoothstep(0.18, 0.88, d);
        float inner = 1.0 - smoothstep(0.0, 0.45, r);
        vec3 col = mix(vec3(0.05, 0.04, 0.035), vec3(0.02, 0.015, 0.012), inner);
        fragColor = vec4(col, core * vertexColor.a);
        return;
    }

    if (texCoord.x > 2.5 && texCoord.x < 6.5) {
        vec2 p = texCoord - vec2(4.0, 0.0);
        float r = length(p);
        float n = fbm(p * 2.6 + vec2(texCoord.y * 0.3, r * 2.1));
        float d = r + (n - 0.5) * 0.48;
        float mask = 1.0 - smoothstep(0.32, 0.92, d);
        if (mask <= 0.004) discard;
        vec3 soot = mix(vec3(0.055, 0.05, 0.046), vec3(0.14, 0.125, 0.115), n);
        float emberGlow = clamp(1.0 - r * 1.4, 0.0, 1.0) * max(0.0, -p.y + 0.35);
        vec3 col = mix(soot, vertexColor.rgb, clamp(emberGlow * 0.45, 0.0, 0.45));
        fragColor = vec4(col, mask * vertexColor.a);
        return;
    }

    float cell = floor((texCoord.x + 2.0) / 4.0);
    vec2 p = vec2(texCoord.x - cell * 4.0, texCoord.y);
    float seed = fract(sin(cell * 12.9898) * 43758.5453);

    float yNorm = clamp(p.y * 0.5 + 0.5, 0.0, 1.0);
    float taper = mix(0.74, 0.18, yNorm);
    float sway = (fbm(vec2(p.y * 2.5 - seed * 6.0, seed * 11.0)) - 0.5) * 0.52 * yNorm;
    vec2 warped = vec2((p.x - sway) / max(0.12, taper), (p.y + 0.16) * 0.92);

    float turb = fbm(p * 3.2 + vec2(seed * 7.3, -seed * 4.1));
    float dFlame = length(warped) + (turb - 0.5) * 0.44;
    float outer = 1.0 - smoothstep(0.36, 0.88, dFlame);
    if (outer <= 0.004) discard;

    float mid = 1.0 - smoothstep(0.18, 0.56, dFlame);
    float core = 1.0 - smoothstep(0.04, 0.30, dFlame);

    vec3 baseCol = vertexColor.rgb;
    vec3 darkEdge = baseCol * vec3(0.42, 0.28, 0.28);
    vec3 hotCore = mix(baseCol, vec3(1.0, 0.96, 0.84), 0.72);

    vec3 col = mix(darkEdge, baseCol, clamp(mid * 1.15, 0.0, 1.0));
    col = mix(col, hotCore, clamp(core * 1.1, 0.0, 1.0));
    float alpha = outer * (1.0 - smoothstep(0.84, 1.0, length(p))) * vertexColor.a;
    fragColor = vec4(col, clamp(alpha, 0.0, 1.0));
}
