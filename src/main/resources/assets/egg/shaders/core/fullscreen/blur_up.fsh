#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) flat in float blurOffset;

layout(location = 0) out vec4 fragColor;

// Dual-Kawase UP: цель вдвое больше источника (подъём по пирамиде, UV 1:1).
// Tent-фильтр из 8 тапов сглаживает билинейный апскейл без блочности.
void main() {
    vec2 halfpixel = 0.5 / vec2(textureSize(Sampler0, 0));

    vec3 sum = texture(Sampler0, texCoord0 + vec2(-halfpixel.x * 2.0, 0.0) * blurOffset).rgb;
    sum += texture(Sampler0, texCoord0 + vec2(-halfpixel.x, halfpixel.y) * blurOffset).rgb * 2.0;
    sum += texture(Sampler0, texCoord0 + vec2(0.0, halfpixel.y * 2.0) * blurOffset).rgb;
    sum += texture(Sampler0, texCoord0 + vec2(halfpixel.x, halfpixel.y) * blurOffset).rgb * 2.0;
    sum += texture(Sampler0, texCoord0 + vec2(halfpixel.x * 2.0, 0.0) * blurOffset).rgb;
    sum += texture(Sampler0, texCoord0 + vec2(halfpixel.x, -halfpixel.y) * blurOffset).rgb * 2.0;
    sum += texture(Sampler0, texCoord0 + vec2(0.0, -halfpixel.y * 2.0) * blurOffset).rgb;
    sum += texture(Sampler0, texCoord0 + vec2(-halfpixel.x, -halfpixel.y) * blurOffset).rgb * 2.0;

    fragColor = vec4(sum / 12.0, 1.0);
}
