#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

void main() {
    // UV.x selects the ribbon, folded wing or camera-facing sparkle.
    if (texCoord.x < 2.0) {
        float d = abs(texCoord.y);
        float aa = clamp(fwidth(texCoord.y), 0.02, 0.65);
        float core = 1.0 - smoothstep(0.05, 0.14 + aa, d);
        float silk = exp(-6.0 * d * d);
        vec3 tint = mix(vertexColor.rgb, vec3(1.0), core * 0.62);
        fragColor = vec4(tint, vertexColor.a * (0.62 * core + 0.38 * silk));
    } else if (texCoord.x < 6.0) {
        fragColor = vertexColor;
    } else if (texCoord.x > 10.0) {
        vec2 uv = vec2(texCoord.x - 12.0, texCoord.y);
        float aa = clamp(fwidth(uv.x), 0.018, 1.0);
        float shaft = 1.0 - smoothstep(0.02, 0.055 + aa, abs(uv.x));
        float vane = 0.76 + 0.22 * uv.x;
        float rim = smoothstep(0.60, 0.96, abs(uv.x));
        vec3 base = vertexColor.rgb * vane;
        vec3 tint = mix(base, vec3(1.0), (0.44 * shaft + 0.22 * rim) * (1.0 - 0.75 * aa));
        float taper = 1.0 - smoothstep(0.82, 1.0, uv.y) * abs(uv.x);
        fragColor = vec4(tint, vertexColor.a * taper);
    } else {
        vec2 p = abs(texCoord - vec2(8.0, 0.0));
        float r = length(p);
        float rays = exp(-30.0 * min(p.x, p.y)) * (1.0 - smoothstep(0.0, 0.92, r));
        float star = max(rays, exp(-65.0 * r * r));
        float glow = 0.36 * exp(-5.4 * r * r);
        fragColor = vec4(mix(vertexColor.rgb, vec3(1.0), star), vertexColor.a * min(1.0, star + glow));
    }
}
