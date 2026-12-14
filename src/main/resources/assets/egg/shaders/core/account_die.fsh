#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location=0) in vec2 localPos;
layout(location=1) flat in vec4 angles;
layout(location=2) flat in float opacity;
layout(location=0) out vec4 fragColor;

// Local pip coordinates. Opposing sides add to seven.
float dots(vec3 p, vec3 n) {
    vec3 a = abs(n);
    vec2 q;
    int count;
    if (a.x > max(a.y,a.z)) {
        q = p.zy;
        count = n.x > 0.0 ? 2 : 5;
    } else if (a.y > a.z) {
        q = p.xz;
        count = n.y < 0.0 ? 3 : 4;
    } else {
        q = p.xy;
        count = n.z > 0.0 ? 1 : 6;
    }
    float d = (count % 2 == 1) ? length(q) : 2.0;
    if (count == 2 || count == 3)
        d = min(d, min(length(q-.46),length(q+.46)));
    if (count >= 4) d = min(d, length(abs(q)-.46));
    if (count == 6) d = min(d, length(vec2(abs(q.x)-.46,q.y)));
    return d;
}

vec4 shade(vec2 uv, mat3 inv, float aa) {
    // Orthographic rays through a single rounded solid.
    vec3 dir = inv[2];
    vec3 p = inv * vec3(uv, 1.68);
    float d = 0.0;
    for (int i=0; i<24; ++i) {
        vec3 q = abs(p)-.765;
        d = length(max(q,0.0))-.235;
        if (d < .001 || p.z*dir.z + dot(p.xy,dir.xy) < -1.7) break;
        p -= dir*d;
    }
    if (d > .008) return vec4(0.0);
    vec3 normal = normalize(p-clamp(p,vec3(-.765),vec3(.765)));
    vec3 n = normal * inv;
    vec3 light = normalize(vec3(-.46,-.84,.58));
    float diffuse = max(dot(n, light),0.0);
    float shine = pow(max(dot(n,normalize(light+vec3(0,0,1))),0.0),24.0);
    vec3 body = mix(vec3(.43,.55,.72),vec3(.98,.995,1),.18+.82*diffuse);
    body += vec3(.12,.15,.19)*shine + .1*angles.z + .07*angles.w;
    float dist = dots(p,normal);
    float pip = 1.0-smoothstep(.166-aa,.166+aa,dist);
    vec3 ink = mix(vec3(.045,.085,.16), vec3(.08,.18,.36), angles.z);
    return vec4(mix(body,ink,pip),1.0);
}

void main() {
    vec2 c = cos(angles.xy), s = sin(angles.xy);
    mat3 inv = mat3(c.y,0,s.y, 0,1,0, -s.y,0,c.y) *
               mat3(1,0,0, 0,c.x,-s.x, 0,s.x,c.x);
    vec2 px = fwidth(localPos);
    float aa = clamp(px.x*.4,.014,.08);
    vec4 sampleSum = vec4(0);
    for (int i=0; i<2; ++i)
        for (int j=0; j<2; ++j)
            sampleSum += shade(localPos + (vec2(i,j)-.5)*px*.5, inv, aa);
    if (sampleSum.a == 0.0) discard;
    fragColor = vec4(sampleSum.rgb / sampleSum.a, opacity * sampleSum.a * .25);
}
