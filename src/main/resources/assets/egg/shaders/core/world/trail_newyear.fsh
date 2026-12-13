#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

void main() {
    float kind = floor(texCoord.x * 0.5);
    vec2 p = vec2(texCoord.x - 2.0 * kind, texCoord.y) * 2.0 - 1.0;
    vec3 tint = vertexColor.rgb;
    float alpha;
    if (kind > 2.5) {
        float thread = exp(-12.0 * (p.y - 0.38) * (p.y - 0.38));
        tint = mix(tint, vec3(0.91, 0.71, 0.35), 0.56 * thread);
        alpha = 1.0 - smoothstep(0.55, 1.0, abs(p.y));
    } else if (kind > 1.5) {
        alpha = exp(-5.4 * dot(p,p)) * (1.0 - smoothstep(0.72, 1.0, length(p)));
    } else if (kind > 0.5) {
        // Fold a star into ten facets and shade alternating ridges.
        float angle = mod(atan(p.x, p.y) + 0.628319, 1.256637) - 0.628319;
        vec2 q = length(p) * vec2(sin(abs(angle)), cos(angle));
        vec2 edge = normalize(vec2(0.89 - 0.38 * cos(0.628319), 0.38 * sin(0.628319)));
        float d = dot(q - vec2(0.0, 0.89), edge);
        float aa = max(fwidth(d), 0.012);
        alpha = 1.0 - smoothstep(-aa, aa, d);
        tint = mix(tint * (0.77 + 0.23 * sign(angle)), vec3(1.0, 0.98, 0.84),
                   0.75 * exp(-4.2 * length(p)) + 0.22 * exp(-28.0 * abs(d)));
    } else {
        vec2 q = (p + vec2(0.0, 0.07)) / vec2(0.38 + 0.075 * p.y, 0.65);
        float r = length(q);
        float aa = max(0.015, fwidth(r) * 0.55);
        float glass = 1.0 - smoothstep(1.0 - aa, 1.0 + aa, r);
        float cap = max(abs(p.x) - 0.21, abs(p.y - 0.58) - 0.16);
        float brass = 1.0 - smoothstep(-0.04, 0.04, cap);
        float glint = exp(-18.0 * dot(q - vec2(-0.38, 0.36), q - vec2(-0.38, 0.36)));
        tint = mix(tint, vec3(1.0, 0.98, 0.84), 0.85 * exp(-3.2*r*r) + 0.46 * glint);
        tint = mix(tint, vec3(0.84, 0.64, 0.32) * (0.8 + 0.2 * cos(31.0 * p.y)), brass);
        alpha = max(glass, brass);
    }
    fragColor = vec4(tint, alpha * vertexColor.a);
}
