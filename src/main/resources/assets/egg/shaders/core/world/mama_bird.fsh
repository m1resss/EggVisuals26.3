#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

void main() {
    vec3 rgb = texture(Sampler0,texCoord).rgb;
    float other = max(rgb.r,rgb.b);
    float mask = 1.0-smoothstep(0.028,0.22,rgb.g-other);
    if (mask < 0.01) discard;
    rgb.g = min(rgb.g,other+0.012);
    fragColor = vec4(rgb,mask)*vertexColor;
}
