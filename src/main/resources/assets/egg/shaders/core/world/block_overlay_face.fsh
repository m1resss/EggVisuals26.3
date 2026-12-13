#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

void main() {
    if (texCoord.x > 2.5) {
        vec2 p = texCoord - vec2(4.0, 0.0);
        float edge = max(abs(p.x), abs(p.y));
        float aa = max(fwidth(edge), 0.015);
        float rim = smoothstep(0.55, 0.98, edge);
        float mask = 1.0 - smoothstep(0.98 - aa, 1.0, edge);
        float a = (0.04 + 0.14 * rim * rim) * mask * vertexColor.a;
        vec3 col = mix(vertexColor.rgb, vec3(1.0), 0.12 * rim);
        fragColor = vec4(col, a);
        return;
    }

    vec2 p = texCoord;
    float edge = max(abs(p.x), abs(p.y));
    float aa = max(fwidth(edge), 0.012);
    float outerMask = 1.0 - smoothstep(0.99 - aa, 1.0, edge);

    float dBox = sdRoundedBox(p, vec2(0.84), 0.12);
    float innerWash = (1.0 - smoothstep(-0.02, 0.02, dBox)) * (0.07 + 0.10 * smoothstep(0.15, 0.95, edge));
    float frameLine = (1.0 - smoothstep(0.0, 0.022 + aa, abs(dBox)));

    float cornerBias = smoothstep(0.42, 1.18, length(p));
    float edgeGlow = smoothstep(0.70, 0.99, edge) * (0.14 + 0.18 * cornerBias);

    float radialCenter = exp(-dot(p, p) * 3.8) * 0.10;
    float alpha = (innerWash + frameLine * (0.34 + 0.36 * cornerBias) + edgeGlow + radialCenter) * outerMask * vertexColor.a;

    float bright = clamp(frameLine * 0.45 + radialCenter * 1.4, 0.0, 0.65);
    vec3 col = mix(vertexColor.rgb, vec3(1.0), bright);
    fragColor = vec4(col, clamp(alpha, 0.0, 1.0));
}
