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

float ashHash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.11369, 0.13787));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

float ashNoise(vec3 p) {
    vec3 cell = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    vec4 lo = vec4(ashHash(cell), ashHash(cell + vec3(1, 0, 0)),
            ashHash(cell + vec3(0, 1, 0)), ashHash(cell + vec3(1, 1, 0)));
    vec4 hi = vec4(ashHash(cell + vec3(0, 0, 1)), ashHash(cell + vec3(1, 0, 1)),
            ashHash(cell + vec3(0, 1, 1)), ashHash(cell + vec3(1, 1, 1)));
    vec4 values = mix(lo, hi, f.z);
    return mix(mix(values.x, values.y, f.x), mix(values.z, values.w, f.x), f.y);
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
    float height = p.y / max(VictimOrigin.w, 0.4);
    vec3 q = p / max(VictimOrigin.w,0.4);
    vec3 grainAxis = p + vec3(0.35*p.y,0.16*p.z,-0.2*p.x);
    float patch = ashNoise(grainAxis*5.7);
    float grain = ashNoise(grainAxis*24.0);
    float flecks = ashNoise(p*88.0);
    float rough = 0.21*(patch-0.5)+0.085*(grain-0.5)+0.036*(flecks-0.5);
    float ignition = BurnState.x - length(q-vec3(0,0.62,0)) + rough;
    float charred = smoothstep(-0.055,0.04,ignition);
    float front = exp(-abs(ignition)*24.0);

    // Tear the shell from the downwind shoulder towards the opposite foot.
    float order = 0.16+0.68*(1.0-height)-dot(q.xz,vec2(0.36,-0.18));
    float edge = clamp(order+rough,0.014,0.985)-BurnState.y;
    if (edge < 0.0) discard;
    gl_FragDepth = depth;
    float erosion = smoothstep(0.0,0.065,BurnState.y);
    float lip = exp(-edge*31.0)*erosion;

    // Pale, flaky surface on top of dark carbon and incandescent fissures.
    float luma = dot(model.rgb,vec3(0.299,0.587,0.114));
    float bark = ashNoise(grainAxis*vec3(16,6,16)+1.55*patch+0.35*grain);
    float fissure = abs(bark-0.47+0.105*(grain-0.5));
    float vein = 1.0-smoothstep(0.004,0.030,fissure);
    float heat = ashNoise(p*4.5-vec3(0,BurnState.z*2.9,0));
    float powder = smoothstep(0.48,0.73,0.52*patch+0.28*grain+0.20*flecks+0.09*luma);
    float cooling = smoothstep(0.03,0.32,ignition);
    vec3 soot = vec3(0.028,0.026,0.032)+vec3(0.15*luma+0.065*grain);
    soot += vec3(0.54,0.51,0.48)*powder*cooling*(0.47+0.53*flecks);
    vec3 fire = FireColor.rgb;
    float glow = (vein+0.37*exp(-fissure*12.0))*(0.21+heat)*(1.0-0.67*cooling+0.75*erosion);
    vec3 body = mix(model.rgb,soot,charred);
    body += fire*(glow*charred+front+lip*1.35);
    body += mix(fire,vec3(1),0.77)*(pow(front,4.0)*0.63+pow(lip,3.0)*0.98);
    fragColor = vec4(body,BurnState.w);
}
