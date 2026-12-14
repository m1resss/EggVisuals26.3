#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform AshFireUniforms {
    vec4 FireColor;
};

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

float hash(vec2 p) {
    vec3 a = fract(p.xyx * vec3(0.1031,0.11369,0.13787));
    a += dot(a,a.yzx+19.19);
    return fract((a.x+a.y)*a.z);
}

float noise(vec2 p) {
    vec2 i=floor(p), f=fract(p);
    f=f*f*(3.0-2.0*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
               mix(hash(i+vec2(0,1)),hash(i+1.0),f.x),f.y);
}

void main() {
    vec2 uv = vec2(mod(texCoord.x,2.0),texCoord.y);
    float mode = floor(texCoord.x*0.5);
    vec2 p = uv*2.0-1.0;
    float r = length(p);
    vec3 fire = FireColor.rgb;
    if (mode < 0.5) {
        fragColor = vertexColor;
    } else if (mode < 1.5) {
        // Buoyant, turbulent plume. R is the seed, G the local age.
        float t = vertexColor.g;
        vec2 q = p*1.7 + vec2(vertexColor.r*27.0,-t*2.6);
        float a = noise(q);
        float b = noise(q*2.8+a*2.2);
        float density = 0.54*a+0.31*b+0.15*noise(q*7.0+b);
        float mask = (1.0-smoothstep(0.13,1.0,r))*smoothstep(0.17,0.78,density);
        vec3 smoke = mix(vec3(0.075,0.07,0.085),vec3(0.56,0.53,0.51),density);
        smoke += fire*pow(1.0-t,3.0)*0.52;
        fragColor = vec4(smoke,vertexColor.a*mask);
    } else if (mode < 2.5) {
        fragColor = vec4(vertexColor.rgb,vertexColor.a*exp(-5.2*r*r)*(1.0-smoothstep(0.66,1.0,r)));
    } else if (mode < 3.5) {
        float grit = noise(p*48.0);
        float clump = noise(p*6.0+grit*0.4);
        float dust = 1.0-smoothstep(0.08,0.94,r+0.34*(clump-0.5)+0.15*grit);
        vec3 soot = vec3(0.042,0.036,0.04)+vec3(0.31)*grit*clump;
        float coal = smoothstep(0.68,0.86,grit)*smoothstep(0.48,0.76,clump);
        fragColor = vec4(soot+coal*fire*vertexColor.r,dust*vertexColor.a);
    } else {
        // Torn flakes, tapered at both ends.
        float cut = abs(p.x+0.26*p.y)+0.57*abs(p.y)+0.24*noise(p*4.0);
        float alpha = (1.0-smoothstep(0.7,0.91,cut))*(1.0-smoothstep(0.68,1.0,abs(p.y)));
        fragColor = vec4(vertexColor.rgb*(0.82+0.18*p.x),vertexColor.a*alpha);
    }
    if (fragColor.a < 0.005) discard;
}
