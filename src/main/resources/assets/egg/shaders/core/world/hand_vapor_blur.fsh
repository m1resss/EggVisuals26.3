#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 tint;
layout(location = 0) out vec4 fragColor;

void main() {
    // tint.r encodes blur step radius in quarter-res pixels, tint.g encodes upward shift bias
    vec2 px = 1.0 / max(vec2(textureSize(Sampler0, 0)), vec2(1.0));
    float radius = max(1.0, tint.r * 16.0);
    float upShift = (tint.g - 0.5) * 2.0 * px.y * radius * 0.55;

    vec2 baseUv = texCoord0 + vec2(0.0, upShift);
    vec2 o = px * radius;

    vec4 sum = texture(Sampler0, clamp(baseUv, vec2(0.002), vec2(0.998))) * 0.22;
    sum += texture(Sampler0, clamp(baseUv + vec2( o.x,  0.0), vec2(0.002), vec2(0.998))) * 0.12;
    sum += texture(Sampler0, clamp(baseUv + vec2(-o.x,  0.0), vec2(0.002), vec2(0.998))) * 0.12;
    sum += texture(Sampler0, clamp(baseUv + vec2( 0.0,  o.y), vec2(0.002), vec2(0.998))) * 0.12;
    sum += texture(Sampler0, clamp(baseUv + vec2( 0.0, -o.y), vec2(0.002), vec2(0.998))) * 0.12;
    sum += texture(Sampler0, clamp(baseUv + vec2( o.x,  o.y) * 0.72, vec2(0.002), vec2(0.998))) * 0.075;
    sum += texture(Sampler0, clamp(baseUv + vec2(-o.x,  o.y) * 0.72, vec2(0.002), vec2(0.998))) * 0.075;
    sum += texture(Sampler0, clamp(baseUv + vec2( o.x, -o.y) * 0.72, vec2(0.002), vec2(0.998))) * 0.075;
    sum += texture(Sampler0, clamp(baseUv + vec2(-o.x, -o.y) * 0.72, vec2(0.002), vec2(0.998))) * 0.075;

    fragColor = sum;
}
