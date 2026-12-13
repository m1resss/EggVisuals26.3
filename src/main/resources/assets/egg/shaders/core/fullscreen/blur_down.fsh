#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) flat in float blurOffset;

layout(location = 0) out vec4 fragColor;

// Dual-Kawase DOWN: цель вдвое меньше источника (настоящая пирамида, UV 1:1).
// Ядро меряется в текселях ИСТОЧНИКА, blurOffset — множитель ширины.
void main() {
    vec2 halfpixel = 0.5 / vec2(textureSize(Sampler0, 0));

    vec3 sum = texture(Sampler0, texCoord0).rgb * 4.0;
    sum += texture(Sampler0, texCoord0 - halfpixel * blurOffset).rgb;
    sum += texture(Sampler0, texCoord0 + halfpixel * blurOffset).rgb;
    sum += texture(Sampler0, texCoord0 + vec2(halfpixel.x, -halfpixel.y) * blurOffset).rgb;
    sum += texture(Sampler0, texCoord0 - vec2(halfpixel.x, -halfpixel.y) * blurOffset).rgb;

    fragColor = vec4(sum / 8.0, 1.0);
}
