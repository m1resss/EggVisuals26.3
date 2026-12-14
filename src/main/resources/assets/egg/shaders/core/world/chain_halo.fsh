#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

void main() {
    float d = dot(texCoord, texCoord);
    float glow = (0.67 * exp(-8.0*d) + 0.33 * exp(-3.8*d)) * (1.0-smoothstep(0.52,1.0,d));
    fragColor = vec4(vertexColor.rgb, vertexColor.a * glow);
}
