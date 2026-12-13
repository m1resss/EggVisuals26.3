#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location = 0) in vec2 localPos;
layout(location = 1) flat in vec3 params;
layout(location = 2) flat in vec4 trackColor;
layout(location = 3) flat in vec4 fillColor;
layout(location = 0) out vec4 fragColor;

const float TAU = 6.28318530718;
void main() {
    float radius = params.x;
    float halfWidth = params.y;
    float sweep = params.z * TAU;
    float aa = max(0.0001, 0.75 * length(fwidth(localPos)) * 0.707107);
    float radial = abs(length(localPos) - radius);
    float coverage = 1.0 - smoothstep(halfWidth - aa, halfWidth + aa, radial);
    if (coverage <= 0.0) discard;

    // Clockwise from twelve. Outside the sweep, measure to the nearest round cap.
    float angle = mod(atan(localPos.x, -localPos.y), TAU);
    float dist = radial;
    if (angle > sweep) {
        vec2 endPos = radius * vec2(sin(sweep), -cos(sweep));
        dist = min(length(localPos - vec2(0.0, -radius)), length(localPos - endPos));
    }
    float fill = 1.0 - smoothstep(halfWidth - aa, halfWidth + aa, dist);
    fill *= smoothstep(0.0, halfWidth, sweep * radius);
    // Share edge coverage so overlapping track and arc do not thicken the stroke.
    float amount = clamp(fill / coverage, 0.0, 1.0);
    fragColor = mix(trackColor, fillColor, amount);
    fragColor.a *= coverage;
}
