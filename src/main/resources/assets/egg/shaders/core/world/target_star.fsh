#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

float bayer4(vec2 coord) {
    vec2 r = mat2(0.70710678, -0.70710678, 0.70710678, 0.70710678) * coord;
    ivec2 c = ivec2(floor(r)) & 3;
    int x = c.x;
    int y = c.y;
    int bits = (((x ^ y) & 1) << 3)
             | ((y & 1) << 2)
             | ((((x >> 1) ^ (y >> 1)) & 1) << 1)
             | ((y >> 1) & 1);
    return (float(bits) + 0.5) / 16.0;
}

void main() {
    // texCoord.x < 0 signals the thin 3D extruded metallic bevel edge
    if (texCoord.x < -0.25) {
        float rimShade = clamp(texCoord.y, 0.45, 1.0);
        vec3 chrome = mix(vec3(0.86, 0.89, 0.96), vertexColor.rgb, 0.24) * rimShade;
        fragColor = vec4(chrome, vertexColor.a);
        return;
    }

    vec2 p = texCoord * 2.0 - 1.0;

    // Bright milky center shifting out into vivid pink & darker tips via rotated halftone dithering
    float radial = length((p - vec2(0.02, -0.10)) * vec2(1.25, 0.88));
    float lum = 1.0 - smoothstep(0.04, 0.84, radial);
    float dither = bayer4(texCoord * 52.0);

    vec3 baseTint = vertexColor.rgb;
    vec3 highlightCol = mix(baseTint, vec3(1.0, 0.94, 0.97), 0.88);
    vec3 midCol = mix(baseTint, vec3(1.0, 0.16, 0.48), 0.25);
    vec3 tipCol = baseTint * vec3(0.45, 0.13, 0.42);

    float lightStep = step(dither, smoothstep(0.32, 0.90, lum));
    float tipStep = step(dither, smoothstep(0.03, 0.44, lum));
    vec3 faceCol = mix(tipCol, midCol, tipStep);
    faceCol = mix(faceCol, highlightCol, lightStep);

    fragColor = vec4(faceCol, vertexColor.a);
}
