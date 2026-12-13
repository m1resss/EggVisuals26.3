#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0; // Hand + world color
uniform sampler2D Sampler1; // Hand depth

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 tint;
layout(location = 0) out vec4 fragColor;

bool isHandPixel(float d) {
    return d > 0.0001 && d < 0.9999;
}

void main() {
    vec2 px = 1.0 / max(vec2(textureSize(Sampler1, 0)), vec2(1.0));
    vec3 colSum = vec3(0.0);
    float colWeight = 0.0;
    float hits = 0.0;

    // 3x3 downsample of the hand/item silhouette + saturated color extraction
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 suv = clamp(texCoord0 + vec2(float(x), float(y)) * px * 1.5, vec2(0.001), vec2(0.999));
            if (isHandPixel(texture(Sampler1, suv).r)) {
                hits += 1.0;
                vec3 c = texture(Sampler0, suv).rgb;
                float sat = max(max(c.r, c.g), c.b) - min(min(c.r, c.g), c.b);
                float w = 0.45 + sat * 2.0;
                colSum += c * w;
                colWeight += w;
            }
        }
    }

    float mask = hits / 9.0;
    vec3 avgCol = colWeight > 0.001 ? (colSum / colWeight) : vec3(0.0);
    // Premultiplied RGB so linear filtering & blur never bleed black fringes
    fragColor = vec4(avgCol * mask, mask);
}
