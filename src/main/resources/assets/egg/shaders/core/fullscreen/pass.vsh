#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in float LineWidth;

layout(location = 0) out vec2 texCoord0;
layout(location = 1) flat out float blurOffset;

void main() {
    gl_Position = vec4(Position, 1.0);
    texCoord0 = UV0;
    blurOffset = LineWidth;
}
