#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec3 normal;
layout(location = 1) in vec4 tint;
layout(location = 2) in vec3 eye;
layout(location = 3) in vec2 energy;
layout(location = 0) out vec4 fragColor;

void main() {
    vec3 n = normalize(normal);
    vec3 v = normalize(eye);
    vec3 r = reflect(-v,n);
    float rim = pow(1.0-clamp(dot(n,v),0.0,1.0),3.0);
    float sky = smoothstep(-0.15,0.65,r.y);
    float strip = exp(-abs(r.y-0.44)*10.0) + 0.52*exp(-abs(r.y+0.63)*15.0);
    float key = pow(max(dot(r,normalize(vec3(-0.6,0.74,0.28))),0.0),16.0);
    vec3 metal = tint.rgb * (0.25 + 0.50*sky + 0.17*n.y) * energy.y;
    vec3 silver = mix(tint.rgb, vec3(1.0),0.72);
    metal += silver * (0.68*strip + 0.65*key + 0.35*rim);
    metal += (tint.rgb + 0.24*silver) * energy.x * (0.48 + 0.52*rim);
    fragColor = vec4(metal, tint.a);
}
