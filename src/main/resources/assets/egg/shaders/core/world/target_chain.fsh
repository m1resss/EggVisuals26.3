#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 texCoord; // x: directional light factor (0..1), y: edge highlight / specular (0..1)
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

void main() {
    float diffuse = clamp(texCoord.x, 0.0, 1.0);
    float edgeSpec = clamp(texCoord.y, 0.0, 1.0);

    vec3 base = vertexColor.rgb;
    vec3 darkShadow = base * vec3(0.24, 0.27, 0.34);
    vec3 midMetal = base * (0.58 + 0.50 * diffuse);
    vec3 specHighlight = mix(base, vec3(1.0, 0.99, 0.97), 0.78);

    // Metallic bevel contrast: deep shadow in recesses, crisp glint on top edges
    vec3 col = mix(darkShadow, midMetal, smoothstep(0.08, 0.78, diffuse));
    float glint = pow(clamp(diffuse * 0.65 + edgeSpec * 0.55, 0.0, 1.0), 3.0);
    col = mix(col, specHighlight, glint * 0.65);

    fragColor = vec4(col, vertexColor.a);
}
