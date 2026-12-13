#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform MenuAsciiAuxData {
    vec4 Config0;
    vec4 Config1;
    vec4 Config2;
    vec4 Trail[24];
    vec4 Clicks[4];
};

layout(location = 0) in vec2 screenUv;
layout(location = 1) in vec4 tintColor;

layout(location = 0) out vec4 fragColor;

vec2 hash22(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.103, 0.0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.xx + q.yz) * q.zy) * 2.0 - 1.0;
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = dot(hash22(i), f);
    float b = dot(hash22(i + vec2(1.0, 0.0)), f - vec2(1.0, 0.0));
    float c = dot(hash22(i + vec2(0.0, 1.0)), f - vec2(0.0, 1.0));
    float d = dot(hash22(i + vec2(1.0, 1.0)), f - vec2(1.0, 1.0));
    return 0.5 + 0.5 * mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

void main() {
    float aspect = Config0.x;
    float time = Config0.y;
    float scale = Config0.z;
    float flow = Config0.w;
    vec2 seed = Config1.xy;
    float intro = Config1.z;
    float radius = Config1.w;
    int clickEffect = int(Config2.x + 0.5);

    vec2 p = (screenUv - 0.5) * vec2(aspect, 1.0);
    vec2 q = p / scale;
    vec2 warp = vec2(
        noise(q * 1.6 + seed + vec2(0.0, time * 0.3)),
        noise(q * 1.6 + seed.yx + vec2(4.3, -time * 0.24))
    ) - 0.5;
    q += warp * flow * 0.18;

    float span = 0.5 * max(aspect, 1.0);
    float x = q.x / span;
    float arch = -0.17 - 0.2 * x * x + 0.02 * sin(time * 0.6);
    float order = clamp((q.y - arch) * 1.3, 0.0, 1.0);

    float reveal = clamp((intro * 1.45 - order) / 0.45, 0.0, 1.0);
    reveal = reveal * reveal * (3.0 - 2.0 * reveal);

    float scramble = 0.0;
    for (int i = 0; i < 24; i++) {
        vec4 point = Trail[i];
        if (point.z <= 0.0) continue;
        vec2 d = p - point.xy;
        scramble = max(scramble, point.z * exp(-dot(d, d) / (radius * radius)));
    }
    for (int i = 0; i < 4; i++) {
        vec4 c = Clicks[i];
        if (c.w <= 0.0) continue;
        float d = length(p - c.xy);
        if (clickEffect == 1) {
            scramble = max(scramble, exp(-pow((d - c.z * 0.75) / 0.06, 2.0)) * c.w);
        } else if (clickEffect == 2) {
            float size = 0.08 + 0.22 * (1.0 - exp(-c.z * 5.0));
            scramble = max(scramble, (1.0 - smoothstep(size * 0.6, size, d)) * c.w);
        }
    }

    fragColor = vec4(reveal, clamp(scramble, 0.0, 1.0), 0.0, 1.0);
}
