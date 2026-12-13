#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 1) in vec2 pixelCoord;
layout(location = 2) in vec2 texCoord;
layout(location = 3) in vec2 rectSize;
layout(location = 4) in vec4 cornerRadii;
layout(location = 5) in vec4 fragColors[4];

layout(location = 0) out vec4 fragColor;

uniform sampler2D Sampler0;

float roundedDistance(vec2 center, vec2 halfSize, vec4 radii) {
    vec2 corners = center.x > 0.0 ? radii.yz : radii.xw;
    float radius = min(center.y > 0.0 ? corners.y : corners.x, min(halfSize.x, halfSize.y));
    vec2 q = abs(center) - halfSize + radius;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
}

void main() {
    vec2 halfSize = rectSize * 0.5;
    float distance = roundedDistance(pixelCoord - halfSize, halfSize, cornerRadii);
    float coverage = clamp(0.5 - distance / max(fwidth(distance), 0.0001), 0.0, 1.0);
    if (coverage <= 0.0) discard;

    vec3 scene = texture(Sampler0, clamp(texCoord, vec2(0.0), vec2(1.0))).rgb;
    float luminance = dot(scene, vec3(0.2126, 0.7152, 0.0722));
    vec4 material = fragColors[0];
    vec3 tint = mix(vec3(luminance), scene, 0.88);
    vec3 matte = mix(vec3(0.012, 0.032, 0.042), tint, material.r);
    fragColor = vec4(clamp(matte, 0.0, 1.0), material.a * coverage);
}
