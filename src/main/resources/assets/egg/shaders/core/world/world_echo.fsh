#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
layout(std140) uniform EchoParams {
    mat4 InvViewProj;
    vec4 EyeFrac;
    vec4 EchoColor;
    vec4 Waves[4];
};
layout(location = 0) out vec4 fragColor;

void main() {
    float depth = texelFetch(Sampler0, ivec2(gl_FragCoord.xy), 0).r;
    vec2 ndc = gl_FragCoord.xy / vec2(textureSize(Sampler0, 0)) * 2.0 - 1.0;
    vec4 clip = InvViewProj * vec4(ndc, mix(depth * 2.0 - 1.0, depth, EyeFrac.w), 1.0);
    vec3 rel = clip.xyz / max(clip.w, 1e-6);
    vec3 dx = dFdx(rel), dy = dFdy(rel);
    float footprint = max(length(dx), length(dy));
    if (depth <= 0.000001 || clip.w <= 0.0 || footprint > 0.38) discard;

    // Project the block edges onto the dominant face, excluding its constant axis.
    vec3 n = abs(normalize(cross(dx, dy) + vec3(1e-9)));
    vec3 grid = abs(fract(rel + EyeFrac.xyz + 0.5) - 0.5);
    vec3 aa = clamp(abs(dx) + abs(dy), vec3(0.003), vec3(0.12));
    vec3 lines = 1.0 - smoothstep(vec3(0.006), vec3(0.016) + aa, grid);
    float edge = n.y >= max(n.x,n.z) ? max(lines.x,lines.z) :
                 (n.x > n.z ? max(lines.y,lines.z) : max(lines.x,lines.y));
    float face = smoothstep(0.88, 0.99, max(n.x,max(n.y,n.z)));
    float coverage = 0.0, white = 0.0;
    for (int i=0; i<4; ++i) {
        if (float(i) >= EchoColor.w) break;
        float t = clamp(Waves[i].w, 0.0, 1.0);
        float radius = 7.8 * t * (1.55 - 0.55*t);
        float d = length(rel - Waves[i].xyz) - radius;
        if (d < -1.45 || d > 0.44) continue;
        float core = 1.0 - smoothstep(0.018, 0.067 + footprint*0.68, abs(d));
        float haze = 1.0 - smoothstep(0.0, 0.42, abs(d));
        float wake = smoothstep(-1.45, 0.0, d) * (1.0 - smoothstep(0.0, 0.09, d));
        float fade = smoothstep(0.0, 0.06, t) * (1.0 - smoothstep(0.52, 1.0, t));
        float strength = (core*.51 + haze*.105 + edge*wake*.42) * fade;
        if (strength > coverage) {
            coverage = strength;
            white = .35 * core;
        }
    }
    coverage *= face * (1.0 - smoothstep(0.10, 0.38, footprint)) * smoothstep(0.55,1.35,length(rel));
    if (coverage < 0.003) discard;
    fragColor = vec4(mix(EchoColor.rgb, vec3(1), white), min(coverage, .78));
}