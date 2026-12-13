#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(std140) uniform MenuAsciiBlurData {
    vec4 Step;
};

layout(location = 0) in vec2 screenUv;
layout(location = 1) in vec4 tintColor;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 sum = texture(Sampler0, screenUv) * 0.2270270270;
    sum += texture(Sampler0, screenUv + Step.xy * 1.3846153846) * 0.3162162162;
    sum += texture(Sampler0, screenUv - Step.xy * 1.3846153846) * 0.3162162162;
    sum += texture(Sampler0, screenUv + Step.xy * 3.2307692308) * 0.0702702703;
    sum += texture(Sampler0, screenUv - Step.xy * 3.2307692308) * 0.0702702703;
    fragColor = sum;
}
