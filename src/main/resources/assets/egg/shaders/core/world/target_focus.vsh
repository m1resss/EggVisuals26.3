#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec3 Position;
layout(location = 2) in vec4 Color;

layout(location = 0) flat out float strength;

void main() {
    gl_Position = vec4(Position, 1.0);
    strength = Color.a;
}
