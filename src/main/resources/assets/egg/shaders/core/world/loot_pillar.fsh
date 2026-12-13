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

void main() {
    if (texCoord.y < -0.5) {
        vec2 p = vec2(texCoord.x, texCoord.y + 2.0);
        float r = length(p);
        if (r > 1.0) discard;

        float ring = exp(-pow((r - 0.74) / 0.045, 2.0)) * 0.68;
        float dotGlow = exp(-r * r * 16.0) * 0.44;
        float pulse = 0.90 + 0.10 * sin(uTime * 2.6);
        float a = (ring + dotGlow) * pulse * vertexColor.a * uAlpha;
        if (a <= 0.004) discard;

        vec3 col = mix(vertexColor.rgb, vec3(1.0), clamp(ring * 0.45 + dotGlow * 0.55, 0.0, 0.75));
        fragColor = vec4(col, clamp(a, 0.0, 0.85));
        return;
    }

    float k = floor((texCoord.y + 0.5) * 0.25);
    float v = clamp(texCoord.y - k * 4.0, 0.0, 1.0);
    float seed = fract(k * 0.61803398875);
    float u = texCoord.x;

    float edgeFade = smoothstep(1.0, 0.62, abs(u));
    float core = exp(-abs(u) * 25.0);
    float aura = exp(-abs(u) * 7.2) * 0.26 * edgeFade;
    float vEnv = smoothstep(0.0, 0.045, v) * (1.0 - smoothstep(0.56, 0.985, v));
    float baseFlare = exp(-v * 12.0) * exp(-abs(u) * 10.0) * 0.36;
    float tipNode = exp(-((u * u) * 85.0 + pow((v - 0.965) / 0.028, 2.0))) * 0.72;
    float flow = 0.88 + 0.12 * sin(v * 8.0 - uTime * 3.0 + seed * 6.2831853);

    float sp1Y = fract(uTime * (0.38 + 0.10 * seed) + seed);
    float sp2Y = fract(uTime * (0.29 + 0.08 * seed) + seed + 0.53);
    float sparks = (exp(-((u * u) * 150.0 + pow((v - sp1Y) / 0.024, 2.0)))
                  + exp(-((u * u) * 150.0 + pow((v - sp2Y) / 0.020, 2.0))) * 0.75) * 0.55 * vEnv;

    float intensity = (core * 0.82 + aura) * vEnv * flow + baseFlare + tipNode + sparks;
    float alpha = intensity * vertexColor.a * uAlpha;
    if (alpha <= 0.004) discard;

    float whiteMix = clamp(core * 0.58 + tipNode * 0.55 + sparks * 0.65, 0.0, 0.86);
    vec3 rgb = mix(vertexColor.rgb, vec3(1.0), whiteMix);
    fragColor = vec4(rgb, clamp(alpha, 0.0, 0.88));
}
