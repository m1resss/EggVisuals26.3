#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
layout(std140) uniform KillModelUniforms {
    mat4 InvViewProj;
    vec4 VictimOrigin;
    vec4 BurnState;
    vec4 ModelDepth;
    vec4 FireColor;
};
layout(location = 0) out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 skin = texelFetch(Sampler1, pixel, 0);
    float depth = texelFetch(Sampler2, pixel, 0).r;
    if (skin.a <= 0.01 || depth <= 0.0) discard;

    vec2 ndc = gl_FragCoord.xy / vec2(textureSize(Sampler0, 0)) * 2.0 - 1.0;
    vec4 point = InvViewProj * vec4(ndc, mix(depth * 2.0 - 1.0, depth, ModelDepth.x), 1.0);
    vec3 local = (point.xyz / point.w - VictimOrigin.xyz) / max(VictimOrigin.w, 0.4);
    float angle = atan(local.z, local.x + 0.00001);
    float phase = angle * 6.0 + local.y * 8.0 - BurnState.z * 4.0;
    // Curved overlapping lobes form the moving edge of the skin.
    float fold = cos(phase) * 0.045 + sin(phase * 2.0 + local.y * 14.0) * 0.013;
    float d = local.y + fold - BurnState.x;
    float aa = clamp(fwidth(d), 0.002, 0.032);
    if (d < -aa) discard;
    gl_FragDepth = depth;
    vec3 tint = FireColor.rgb;
    float lip = 1.0 - smoothstep(0.0, 0.014 + aa, abs(d));
    float glow = exp(-max(d, 0.0) * 12.0);
    float vein = pow(max(0.0, cos(phase + 2.5 * d)), 12.0);
    vec3 rgb = mix(skin.rgb, tint, BurnState.y * (0.08 + 0.48 * glow));
    rgb += tint * glow * (0.34 + 0.46 * vein);
    rgb = mix(rgb, mix(tint, vec3(1.0), 0.86), lip);
    fragColor = vec4(rgb, BurnState.w * smoothstep(-aa, aa, d));
}
