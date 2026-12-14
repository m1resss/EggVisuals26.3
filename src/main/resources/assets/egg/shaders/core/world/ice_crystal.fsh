#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

float hash2(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float noise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash2(i), hash2(i + vec2(1.0, 0.0)), f.x),
               mix(hash2(i + vec2(0.0, 1.0)), hash2(i + vec2(1.0, 1.0)), f.x), f.y);
}

void main() {
    float edgeDist = min(min(texCoord.x, 1.0 - texCoord.x), min(texCoord.y, 1.0 - texCoord.y));
    float aa = min(0.06,0.5*fwidth(edgeDist));
    float rim = 1.0-smoothstep(0.0,0.038+aa,edgeDist);
    vec2 q = vec2(texCoord.x-0.32*texCoord.y,texCoord.y);
    float cloud = noise2(q*vec2(4.0,2.6));
    float veins = noise2(q*vec2(26.0,4.0)+cloud*1.7);
    float silk = smoothstep(0.59,0.92,veins)*cloud;
    float glint = 1.0-smoothstep(0.0,0.046+aa,abs(q.x-0.38+0.10*cloud));
    vec3 ice = vertexColor.rgb * mix(vec3(0.44,0.70,0.86),vec3(1.0),cloud*0.55+texCoord.y*0.45);
    ice += vec3(0.71,0.91,1.0)*(0.29*silk+0.18*glint+rim*(0.18+0.40*cloud));
    fragColor = vec4(ice,vertexColor.a*(0.52+0.24*cloud+0.22*rim+0.12*silk));
}
