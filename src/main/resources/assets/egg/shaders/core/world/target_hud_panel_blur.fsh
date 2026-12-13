#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 2) in vec4 clipPos;
layout(location = 0) out vec4 fragColor;

void main() {
    vec4 card = texture(Sampler0, texCoord);
    if (card.a < 0.005) discard;

    vec2 screenUv = clamp((clipPos.xy / max(clipPos.w, 1.0e-5)) * 0.5 + 0.5, vec2(0.0), vec2(1.0));
    vec3 scene = texture(Sampler1, screenUv).rgb;
    float luminance = dot(scene, vec3(0.2126, 0.7152, 0.0722));
    vec3 tinted = mix(vec3(luminance), scene, 0.88);
    vec3 matte = mix(vec3(0.012, 0.032, 0.042), tinted, 0.86);

    // Keep blur strictly inside the rounded panel body, leaving the soft outer shadow clean
    float blurMask = smoothstep(0.14, 0.34, card.a);
    float glassA = blurMask * vertexColor.a;
    vec3 outRgb = matte * glassA * (1.0 - card.a) + card.rgb * vertexColor.a;
    float outA = max(glassA, card.a * vertexColor.a);
    fragColor = vec4(clamp(outRgb, 0.0, 1.0), clamp(outA, 0.0, 1.0));
}
