#version 330
#extension GL_ARB_separate_shader_objects : require

struct Ring { vec4 geometry; vec4 progress; vec4 track; vec4 fill; };
layout(std140) uniform RingData {
    vec4 screen;
    Ring rings[64];
};
layout(location = 0) out vec2 localPos;
layout(location = 1) flat out vec3 params;
layout(location = 2) flat out vec4 trackColor;
layout(location = 3) flat out vec4 fillColor;

const vec2 corners[6] = vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),
                                vec2(-1,-1),vec2(1,1),vec2(-1,1));
void main() {
    Ring ring = rings[gl_VertexIndex / 6];
    params = vec3(ring.geometry.zw, ring.progress.x);
    localPos = corners[gl_VertexIndex % 6] * (params.x + params.y + 1.5);
    vec2 uv = (ring.geometry.xy + localPos) / screen.xy;
    gl_Position = vec4(uv * vec2(2.0,-2.0) + vec2(-1.0,1.0), 0.0, 1.0);
    trackColor = ring.track;
    fillColor = ring.fill;
}
