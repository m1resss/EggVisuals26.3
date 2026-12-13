#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

layout(std140) uniform EggAccumBlur {
    vec4 Params;
};

layout(location = 0) in vec2 texCoord0;

layout(location = 0) out vec4 fragColor;

void main() {
    vec3 current = texture(Sampler0, texCoord0).rgb;
    vec3 prev = texture(Sampler1, texCoord0).rgb;
    fragColor = vec4(mix(current, prev, Params.x), 1.0);
}
