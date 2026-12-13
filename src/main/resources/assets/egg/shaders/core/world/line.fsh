#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in float edgePx;
layout(location = 2) in float halfPx;

layout(location = 0) out vec4 fragColor;

// Аналитическое покрытие края: линия плотная внутри halfPx и за ~1px плавно гаснет — это и
// есть сглаживание без MSAA (квад в vsh расширен на FEATHER, чтобы рамп уместился в геометрию).
void main() {
    fragColor = vec4(0.0);
    float coverage = clamp(halfPx - abs(edgePx) + 0.5, 0.0, 1.0);
    float a = vertexColor.a * coverage;
    if (a <= 0.0005) discard;
    fragColor = vec4(vertexColor.rgb, a);
}
