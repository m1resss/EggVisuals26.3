#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform CausticUniforms {
    vec4 uParams;
    vec4 uAccentColor;
    vec4 uFade;
};
uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

void main() {
    float p = uParams.x;
    float seed = uParams.y;

    // U in [2, 4] selects rising ice-crystal sparkles batched in the same draw call.
    if (texCoord.x > 1.5) {
        vec2 sp = vec2(texCoord.x - 3.0, texCoord.y);
        float r2 = dot(sp, sp);
        if (r2 > 1.0) discard;

        float diamond = max(0.0, 1.0 - (abs(sp.x) + abs(sp.y)) * 1.65);
        float core = exp(-r2 * 16.0);
        float rayX = exp(-abs(sp.y) * 14.0) * exp(-abs(sp.x) * 2.8);
        float rayY = exp(-abs(sp.x) * 14.0) * exp(-abs(sp.y) * 2.8);
        float crossGlint = (rayX + rayY) * 0.72;
        float halo = exp(-r2 * 5.0) * 0.25;

        float shape = min(1.0, core * 0.95 + diamond * 0.45 + crossGlint + halo);
        float sparkleAlpha = min(1.0, shape * vertexColor.a * (0.75 + 0.25 * min(uParams.w, 2.0)));
        if (sparkleAlpha < 0.004) discard;

        vec3 spectrum = 0.60 + 0.40 * cos(vec3(0.0, 2.094, 4.189) + seed + sp.x * 2.0 + sp.y * 2.0);
        vec3 tint = mix(spectrum, uAccentColor.rgb, uAccentColor.a);
        vec3 iceTint = mix(vec3(0.68, 0.90, 1.0), tint, 0.35);
        vec3 col = mix(iceTint, vec3(1.0, 1.0, 1.0), min(1.0, core + diamond * 0.65 + crossGlint * 0.55));
        fragColor = vec4(col, sparkleAlpha);
        return;
    }

    float c = cos(seed), s = sin(seed);
    vec2 q = mat2(c, s, -s, c) * texCoord;
    if (fract(seed * 1.73) < 0.5) q.x = -q.x;
    // Fixed zero-at-center warp so main branches always radiate from the jump origin.
    float r = min(length(q), 1.0);
    q += 0.12 * r * (1.0 - r) * sin(q.yx * 6.0 + seed);
    vec2 uv = q * 0.5 + 0.5;
    vec2 dx = dFdx(uv) * 0.28, dy = dFdy(uv) * 0.28;
    if (dot(q, q) > 1.0) discard;

    // R: crystalline needles, G: granular frost, B: branch-following freeze arrival time.
    vec3 field = texture(Sampler0, uv).rgb * 0.28;
    field += 0.18 * (texture(Sampler0, uv + dx + dy).rgb + texture(Sampler0, uv - dx - dy).rgb
                   + texture(Sampler0, uv + dx - dy).rgb + texture(Sampler0, uv - dx + dy).rgb);
    float ice = field.r;
    float dust = field.g;
    float arrival = field.b * 0.64 + 0.016 * r * sin(seed + q.y * 9.0 + q.x * 4.0);
    float age = p - arrival;
    float grown = smoothstep(-0.048, 0.036, age);
    float melt = smoothstep(0.54, 1.04, p + 0.17 * (1.0 - field.b) - 0.11 * ice);
    float edge = exp(-abs(age) * 20.0);
    float strength = (ice * 0.88 + dust * 0.55) * (1.0 + edge * 0.72);
    float alpha = min(0.95, strength * uParams.w * 0.77) * grown * (1.0 - melt) * uFade.x;
    if (alpha < 0.003) discard;

    vec3 spectrum = 0.56 + 0.44 * cos(vec3(0.0, 2.094, 4.189) + q.x * 3.1 + q.y * 2.6 + seed);
    vec3 tint = mix(spectrum, uAccentColor.rgb, uAccentColor.a);
    vec3 frost = mix(vec3(0.50, 0.78, 0.96), tint, 0.42);
    vec3 color = mix(frost, vec3(0.97, 1.0, 1.0), min(1.0, ice * 0.85 + edge * 0.55));
    fragColor = vec4(color, alpha) * vertexColor;
}
