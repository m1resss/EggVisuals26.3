#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) noperspective in vec3 arc;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// Integral of a compact falloff along a finite segment. Adjacent segments
// contribute half the light each at a join, even for very short segments.
float coverage(float radius) {
    float x = abs(arc.x);
    return smoothstep(-radius, radius, arc.z - x)
         - smoothstep(-radius, radius, -arc.z - x);
}

void main() {
    float pixel = clamp(length(vec2(dFdx(arc.y), dFdy(arc.y))), 0.001, 1.0);
    float d = abs(arc.y);
    float aa = max(0.012, pixel * 0.52);
    float core = (1.0 - smoothstep(max(0.0, 0.041-aa), 0.048+aa, d))
               * coverage(0.065+aa);
    float rim = exp(-72.0*d*d) * coverage(0.18);
    float glow = exp(-5.4*d*d) * coverage(0.72) * (1.0-smoothstep(0.75,1.0,d));
    vec3 radiance = vec3(1.0) * (1.16 * core)
                  + mix(vertexColor.rgb,vec3(1.0),0.38) * (0.32 * rim)
                  + vertexColor.rgb * (0.23 * glow);
    fragColor = vec4(radiance * vertexColor.a, 0.0);
}
