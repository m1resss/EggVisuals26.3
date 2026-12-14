#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(std140) uniform KillModelUniforms {
    mat4 InvViewProj;
    vec4 VictimOrigin;
    vec4 FreezeState;
    vec4 FreezeDepth;
    vec4 FireColor;
};

layout(location = 0) out vec4 fragColor;

float hash3(vec3 p) {
    p = fract(p * vec3(443.897, 441.423, 437.195));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

float noise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = hash3(i);
    float n100 = hash3(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash3(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash3(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash3(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash3(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash3(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash3(i + vec3(1.0, 1.0, 1.0));
    float nx00 = mix(n000, n100, f.x);
    float nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x);
    float nx11 = mix(n011, n111, f.x);
    return mix(mix(nx00, nx10, f.y), mix(nx01, nx11, f.y), f.z);
}

vec2 fracturePattern(vec3 p) {
    vec3 grid = floor(p);
    vec3 local = fract(p);
    float nearest = 10.0;
    float second = 10.0;
    vec3 owner = grid;

    for (int z = -1; z <= 1; z++) {
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                vec3 offset = vec3(x, y, z);
                vec3 cell = grid + offset;
                vec3 jitter = vec3(hash3(cell), hash3(cell + 13.4), hash3(cell + 37.8));
                vec3 delta = offset + 0.22 + jitter * 0.56 - local;
                float dist = dot(delta, delta);
                if (dist < nearest) {
                    second = nearest;
                    nearest = dist;
                    owner = cell;
                } else {
                    second = min(second, dist);
                }
            }
        }
    }
    return vec2(second - nearest, hash3(owner + 67.1));
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 ent = texelFetch(Sampler1, pixel, 0);
    float entDepth = texelFetch(Sampler2, pixel, 0).r;
    if (ent.a <= 0.01 || entDepth <= 0.0) {
        discard;
    }

    gl_FragDepth = entDepth;

    vec2 texSize = vec2(textureSize(Sampler0, 0));
    vec2 ndc = (gl_FragCoord.xy / texSize) * 2.0 - 1.0;
    float ndcZ = mix(entDepth * 2.0 - 1.0, entDepth, FreezeDepth.x);
    vec4 rel = InvViewProj * vec4(ndc, ndcZ, 1.0);
    vec3 relPos = rel.xyz / rel.w;
    vec3 localPos = relPos - VictimOrigin.xyz;

    float hNorm = clamp(localPos.y / max(VictimOrigin.w, 0.4), -0.1, 1.3);
    vec3 p = localPos;
    vec3 dx = dFdx(relPos), dy = dFdy(relPos);
    vec3 view = normalize(-relPos);
    vec3 n = cross(dx, dy);
    n = dot(n,n) > 1e-22 ? normalize(n) : view;
    if (dot(n,view) < 0.0) n = -n;

    // Keep inclusions attached to the ice even when the camera moves.
    vec3 warp = vec3(noise3(p*6.0), noise3(p*8.0+9.3), noise3(p*15.0+2.6)) - 0.5;
    float grain = noise3(p*79.0);
    float frostLine = FreezeState.x - hNorm - dot(warp, vec3(0.094,0.043,0.032)) - 0.018*(grain-0.5);
    float frozen = smoothstep(-0.02,0.055,frostLine);
    float lip = exp(-abs(frostLine)*34.0);
    vec2 cell = fracturePattern(p*vec3(3.2,2.7,3.2) + warp*0.21 + 0.038*grain);
    float aa = clamp(fwidth(cell.x)*0.55,0.004,0.055);
    float stress = sqrt(max(0.0,FreezeState.y));
    float range = length(p/ max(VictimOrigin.w,0.4) - vec3(0,0.61,0)) + warp.z*0.10;
    float wave = stress*0.99 - range;
    float openIce = smoothstep(-0.035,0.08,wave);
    float seam = (1.0-smoothstep(0.004,0.012+aa,cell.x))*openIce;
    float bevel = (1.0-smoothstep(0.018,0.052+aa,cell.x))*openIce;
    float flash = exp(-abs(wave)*19.0)*openIce;

    n = normalize(n + warp*0.085 + (cell.y-0.5)*openIce*vec3(0.13,0.05,-0.09));
    float rim = pow(1.0-clamp(dot(view,n),0.0,1.0),3.0);
    vec3 reflected = reflect(-view,n);
    float sky = smoothstep(-0.35,0.7,reflected.y);
    float shine = pow(max(dot(reflected,normalize(vec3(0.35,0.90,0.25))),0.0),46.0);
    vec2 slope = vec2(dot(n,dx)/max(length(dx),1e-7),dot(n,dy)/max(length(dy),1e-7));
    vec2 uv = gl_FragCoord.xy/texSize;
    vec2 bend = (slope + warp.xy*0.55 + (cell.y-0.5)*openIce)*clamp(0.024/max(length(relPos),0.5),0.001,0.012);
    bend.x *= texSize.y/texSize.x;
    vec4 inner = texture(Sampler1,clamp(uv+bend,0.0,1.0));
    vec3 skin = mix(ent.rgb,inner.rgb,inner.a*0.65);
    vec3 scene = texture(Sampler0,clamp(uv-bend*1.6,0.0,1.0)).rgb;
    float light = dot(skin,vec3(0.21,0.72,0.07));
    vec3 ice = mix(vec3(0.045,0.27,0.42),vec3(0.53,0.87,0.96),clamp(light*0.78+sky*0.26+warp.x*0.24,0.0,1.0));
    ice = mix(ice,skin*vec3(0.66,0.91,1.0),0.28);
    ice = mix(ice,scene*vec3(0.68,0.94,1.0),0.15);
    float layers = noise3(vec3(p.x*7.0,(p.y+p.x*0.36-p.z*0.21)*46.0+warp.y*2.7,p.z*8.0));
    float mist = smoothstep(0.43,0.91,layers*0.6 + grain*0.4 + warp.x*0.39);
    float bubbles = smoothstep(0.78,0.94,grain)*(1.0-smoothstep(0.012,0.035,length(dx)));
    ice = mix(ice,vec3(0.83,0.96,1.0),clamp(0.42*mist+0.56*bubbles+0.63*rim+0.17*sky,0.0,1.0));
    ice *= 1.0-0.43*(bevel-seam);
    ice += vec3(0.62,0.88,1.0)*(seam*(0.62+0.36*cell.y)+flash*(bevel+0.18)+lip*0.61+shine*0.83);
    fragColor = vec4(mix(ent.rgb,ice,frozen),clamp(FreezeState.w,0.0,1.0));
}
