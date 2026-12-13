#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform MenuAsciiFieldData {
    vec4 Config0;
    vec4 Config1;
    vec4 Config2;
    vec4 Ramp[8];
};

layout(location = 0) in vec2 screenUv;
layout(location = 1) in vec4 tintColor;

layout(location = 0) out vec4 fragColor;

float hash12(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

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

vec3 labToRgb(vec3 lab) {
    float l = lab.x + 0.3963377774 * lab.y + 0.2158037573 * lab.z;
    float m = lab.x - 0.1055613458 * lab.y - 0.0638541728 * lab.z;
    float s = lab.x - 0.0894841775 * lab.y - 1.2914855480 * lab.z;
    l = l * l * l;
    m = m * m * m;
    s = s * s * s;
    return vec3(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
    );
}

vec3 encode(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
}

vec3 horizon(vec2 p, float time, float aspect, float softness, out float order) {
    float span = 0.5 * max(aspect, 1.0);
    float x = p.x / span;
    float arch = -0.17 - 0.2 * x * x + 0.02 * sin(time * 0.6);
    float soft = mix(0.05, 0.22, softness);
    float edge = p.y - arch;
    float rim = 0.38 * smoothstep(-soft, 0.42, edge);
    vec2 sun = vec2(0.08 * sin(time * 0.31) * span, 0.58);
    float spread = length((p - sun) / vec2(0.95 * span, 0.75));
    float sky = mix(0.55, 1.0, smoothstep(0.2, 0.95, spread));
    order = clamp(edge * 1.3, 0.0, 1.0);
    return vec3(rim, sky, smoothstep(0.18, 0.62, edge));
}

vec4 tone(float t, int count) {
    float x = smoothstep(0.3, 1.0, t) * float(count - 1);
    int index = int(floor(x));
    int nextIdx = min(index + 1, count - 1);
    return vec4(mix(Ramp[index].rgb, Ramp[nextIdx].rgb, fract(x)), smoothstep(0.0, 0.38, t));
}

void main() {
    float aspect = Config0.x;
    float time = Config0.y;
    float scale = Config0.z;
    float softness = Config0.w;
    float flow = Config1.x;
    vec2 seed = Config1.yz;
    float intro = Config1.w;
    float frame = Config2.x;
    int count = int(Config2.z + 0.5);

    vec2 p = (screenUv - 0.5) * vec2(aspect, 1.0);
    vec2 q = p / scale;
    vec2 warp = vec2(
        noise(q * 1.6 + seed + vec2(0.0, time * 0.3)),
        noise(q * 1.6 + seed.yx + vec2(4.3, -time * 0.24))
    ) - 0.5;
    q += warp * flow * 0.18;

    float order = 0.0;
    vec3 shape = horizon(q, time, aspect, softness, order);

    float reveal = clamp((intro * 1.45 - order) / 0.45, 0.0, 1.0);
    reveal = reveal * reveal * (3.0 - 2.0 * reveal);

    vec2 t = clamp(shape.xy * mix(0.7, 1.0, reveal), 0.0, 1.0);
    vec4 mixed = mix(tone(t.x, count), tone(t.y, count), shape.z);
    vec3 color = encode(labToRgb(mixed.rgb));
    float alpha = mixed.a * reveal;
    float dither = (hash12(gl_FragCoord.xy + frame * 13.7) - 0.5) / 255.0;
    fragColor = clamp(vec4(color * alpha + dither, alpha + dither), 0.0, 1.0);
}
