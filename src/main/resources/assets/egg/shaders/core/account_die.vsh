#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DieData {
    vec4 screen;
    vec4 rect;
    vec4 motion;
};
layout(location=0) out vec2 localPos;
layout(location=1) flat out vec4 angles;
layout(location=2) flat out float opacity;
const vec2 corners[6] = vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),
                                vec2(-1,-1),vec2(1,1),vec2(-1,1));
void main() {
    localPos = corners[gl_VertexIndex % 6] * 1.8;
    vec2 uv = (rect.xy + localPos*rect.z) / screen.xy;
    gl_Position = vec4(uv*vec2(2,-2) + vec2(-1,1),0,1);
    angles = motion;
    opacity = rect.w;
}
