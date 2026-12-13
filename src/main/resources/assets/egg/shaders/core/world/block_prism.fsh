#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location = 0) in vec4 surface;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 p = surface.xy;
    float focus = step(8.0, surface.z);
    float width = (surface.z - 1.0 - 8.0 * focus) * 0.006;
    float phase = (surface.w - 1.0) * 6.2831853;
    vec2 q = abs(p);
    float edge = 1.0 - max(q.x, q.y);
    float aa = max(fwidth(edge), 0.001);
    float rim = 1.0 - smoothstep(width, width + aa, edge);
    float facet = abs(q.x + q.y - 1.69);
    float cut = 1.0 - smoothstep(width * 0.55, width * 0.55 + aa, facet);
    float bevel = exp(-edge * 16.0);
    float glint = pow(max(0.0, dot(p, vec2(cos(phase), sin(phase))) / max(length(p), 0.01)), 18.0);
    float light = 0.5 + 0.5 * cos(phase + dot(p, vec2(2.4, -1.65)));
    float sheen = pow(light, 14.0);
    vec3 tint = mix(vertexColor.rgb, vec3(0.62, 0.46, 1.0), 0.42 * light);
    vec3 rgb = mix(tint, vec3(1.0), min(1.0, (rim + cut) * (0.25 + glint * 0.7) + sheen * 0.24));
    float opacity = rim + cut * 0.78 + bevel * (0.29 + glint * 0.7)
                  + smoothstep(1.69, 1.99, q.x + q.y) * 0.32 + focus * (0.035 + sheen * 0.11);
    fragColor = vec4(rgb, min(1.0, opacity) * vertexColor.a * mix(0.52, 1.0, focus));
}
