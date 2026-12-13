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

float vHash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.11369, 0.13787));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 model = texelFetch(Sampler1, pixel, 0);
    float depth = texelFetch(Sampler2, pixel, 0).r;
    if (model.a <= 0.01 || depth <= 0.0) discard;

    vec2 ndc = gl_FragCoord.xy / vec2(textureSize(Sampler0, 0)) * 2.0 - 1.0;
    float ndcDepth = mix(depth * 2.0 - 1.0, depth, ModelDepth.x);
    vec4 point = InvViewProj * vec4(ndc, ndcDepth, 1.0);
    vec3 p = point.xyz / point.w - VictimOrigin.xyz;
    float h = p.y / max(VictimOrigin.w, 0.4);

    float front = BurnState.x;
    float progress = BurnState.y;
    float age = BurnState.z;

    float scanned = smoothstep(front - 0.05, front + 0.08, h);
    float scanBand = 1.0 - smoothstep(0.0, 0.09, abs(h - front));

    // Quantize the release by cell so each tile detaches as one piece.
    float cellSize = clamp(VictimOrigin.w / 20.0, 0.055, 0.14);
    vec3 grid = p / cellSize;
    vec3 voxel = floor(grid);
    float seed = vHash(voxel);
    float row = clamp((voxel.y + 0.5) * cellSize / VictimOrigin.w, 0.0, 1.0);
    float release = row * 0.86 + seed * 0.14;
    vec3 normal = normalize(cross(dFdx(p), dFdy(p)) + vec3(1e-7));
    vec3 axis = abs(normal);
    vec2 uv = axis.y > max(axis.x, axis.z) ? grid.xz : (axis.x > axis.z ? grid.zy : grid.xy);
    vec2 edge = abs(fract(uv + 0.5) - 0.5);
    vec2 aa = clamp(fwidth(uv), vec2(0.01), vec2(0.48));
    vec2 lines = 1.0 - smoothstep(vec2(0.012), vec2(0.03) + aa, edge);
    float lattice = max(lines.x, lines.y) * (1.0 - smoothstep(0.12, 0.47, max(aa.x, aa.y)));
    if (progress > 0.0 && release <= progress) discard;
    gl_FragDepth = depth;

    float frontier = smoothstep(0.0, 0.07, progress) * (1.0 - smoothstep(0.0, 0.095, release - progress));
    float sweep = 0.5 + 0.5 * sin(p.y * 78.0 - age * 23.0);
    float luma = dot(model.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 tint = FireColor.rgb;
    vec3 glass = mix(tint * 0.42, mix(tint, vec3(1.0), 0.58), 0.24 + 0.56 * luma + 0.2 * seed);
    glass *= 0.88 + 0.12 * sweep;
    glass += mix(tint, vec3(1.0), 0.38) * lattice * 0.34;
    vec3 rgb = mix(model.rgb, glass, scanned);
    rgb = mix(rgb, mix(tint, vec3(1.0), 0.88), max(scanBand, frontier));
    fragColor = vec4(rgb, BurnState.w * (1.0 - 0.12 * scanned));
}
