#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0; // размытый слой пушинок (premultiplied: капча блендилась в чёрный)

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 tint; // a = сила свечения (bloom), rgb не используется

layout(location = 0) out vec4 fragColor;

// Композит пушинок поверх кадра (premultiplied-over, ONE / ONE_MINUS_SRC_ALPHA):
// видно ТОЛЬКО bloom — мягкое размытое пятно, цвет усиливается сверх альфы и
// складывается с фоном как свечение; резкая фигура в кадр не попадает.
void main() {
    fragColor = vec4(0.0);
    vec4 blurred = texture(Sampler0, texCoord0);
    float alpha = min(blurred.a * 1.25, 1.0);
    if (alpha <= 0.001) discard;
    fragColor = vec4(blurred.rgb * (1.0 + tint.a * 3.0), alpha);
}
