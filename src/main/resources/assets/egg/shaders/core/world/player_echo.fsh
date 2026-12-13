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
    float z = texelFetch(Sampler2, pixel, 0).r;
    if (skin.a < .01 || z <= 0.0) discard;
    vec2 ndc = gl_FragCoord.xy / vec2(textureSize(Sampler0, 0)) * 2.0 - 1.0;
    vec4 clip = InvViewProj * vec4(ndc, mix(z*2.0-1.0,z,ModelDepth.x),1.0);
    vec3 p = (clip.xyz / clip.w - VictimOrigin.xyz) / max(VictimOrigin.w, .4);
    // Stable model-space cells. The front peels from the destination side first.
    vec3 cell = floor(p * 24.0);
    vec3 q = fract(cell * vec3(.1031,.11369,.13787));
    q += dot(q, q.yzx + 19.19);
    float seed = fract((q.x + q.y) * q.z);
    float along = dot(p.xz, ModelDepth.yz);
    float release = .19 + .43 * (1.0 - clamp(p.y,0.0,1.0)) - .18 * along + .11 * (seed-.5);
    float d = release - BurnState.y;
    if (d < -.025) discard;
    float rim = 1.0 - smoothstep(.0,.075,abs(d));
    vec3 rgb = mix(skin.rgb, FireColor.rgb, .18 + .12 * BurnState.y);
    rgb = mix(rgb, mix(FireColor.rgb, vec3(1), .55), rim);
    gl_FragDepth = z;
    fragColor = vec4(rgb, skin.a * BurnState.w * smoothstep(-.025,.012,d));
}