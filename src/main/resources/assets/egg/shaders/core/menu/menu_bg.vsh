#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

layout(location = 0) out vec2 screenUv;
layout(location = 1) out vec4 tintColor;

void main() {
    gl_Position = vec4(Position, 1.0);
    screenUv = UV0;
    tintColor = Color;
}
