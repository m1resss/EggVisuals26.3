#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// Each sector contains a split crystal. Its two facets separate as it flies out.
vec4 shards(vec2 p, float t, float count, float turn, float scale, vec3 tint, float aa) {
    float stepAngle = 6.2831853 / count;
    float angle = atan(p.y, p.x) + turn;
    float sector = floor(angle / stepAngle + 0.5);
    float seed = fract(sin(mod(sector, count) * 47.31 + count) * 671.21);
    float a = angle - sector * stepAngle;
    float travel = 1.0 - pow(1.0 - t, 3.2);
    float middle = (0.12 + travel * (0.48 + 0.23 * seed)) * scale;
    float span = (0.13 + 0.105 * seed) * (1.0 - t * t) * scale;
    float width = (0.022 + 0.073 * seed) * scale * (1.0 - 0.65 * t);
    vec2 local = length(p) * vec2(cos(a), sin(a)) - vec2(middle, 0.0);
    local.y -= local.x * (0.27 - 0.44 * seed) + 0.025 * t * scale;
    float x = local.x / max(0.001, span);
    float limit = max(0.0, 1.0 - abs(x)) * width;
    float d = max(abs(local.y) - limit, abs(local.x) - span);
    float mask = 1.0 - smoothstep(-aa, aa, d);
    float rim = 1.0 - smoothstep(0.0, aa + 0.009, abs(d));
    float seam = 1.0 - smoothstep(0.0, aa + 0.003, abs(local.y + limit * 0.21));
    float facet = smoothstep(-aa, aa, local.y + limit * 0.21);
    vec3 pearl = mix(tint, vec3(1.0), 0.72);
    vec3 glass = mix(tint * 0.46, mix(tint, pearl, seed), facet);
    float shine = exp(-40.0 * pow(abs(x - 3.8*t + 1.1 + seed), 2.0));
    vec3 rgb = mix(glass, pearl, clamp(rim + 0.52 * seam + shine, 0.0, 1.0));
    float halo = 0.23 * exp(-max(d, 0.0) * 35.0);
    float cut = 1.0 - smoothstep(stepAngle * 0.37, stepAngle * 0.50, abs(a));
    return vec4(rgb, max(mask * (0.66 + 0.34 * rim), halo) * cut);
}

void main() {
    float bucket = floor((texCoord.x + 5.0) * 0.1);
    float t = clamp(bucket / 200.0, 0.0, 1.0);
    vec2 p = vec2(texCoord.x - bucket * 10.0, texCoord.y);
    float aa = clamp(fwidth(length(p)), 0.002, 0.045);
    float fade = 1.0 - smoothstep(0.36, 1.0, t);
    vec3 tint = vertexColor.rgb;
    vec4 outer = shards(p, t, 9.0, 0.32 * t, 1.0, tint, aa);
    vec4 inner = shards(p, t, 7.0, 0.38 - 0.42*t, 0.62, mix(tint, vec3(1.0), 0.37), aa);
    float flash = exp(-dot(p,p) * 80.0) * (1.0 - smoothstep(0.0, 0.28, t));
    float alpha = max(max(outer.a, inner.a), flash) * fade;
    if (alpha < 0.004) discard;
    vec3 rgb = mix(outer.rgb, inner.rgb, inner.a / max(0.001, inner.a + outer.a));
    fragColor = vec4(mix(rgb, vec3(1.0), flash), alpha * vertexColor.a);
}
