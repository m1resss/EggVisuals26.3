#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Sampler0;
layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

void main() {
    float t = vertexColor.r;
    float angle = vertexColor.g * 6.283185;
    float c = cos(angle), s = sin(angle);
    vec2 uv = 0.5 + 0.5 * (mat2(c,s,-s,c)*texCoord);
    float r = length(texCoord);
    if (r >= 1.0) discard;
    vec3 field = texture(Sampler0,uv).rgb;
    float age = t - field.b*0.40;
    float tip = exp(-abs(age)*43.0);
    float shock = exp(-abs(vertexColor.b-r)*12.0) * smoothstep(0.0,0.04,vertexColor.b) * (1.0-smoothstep(0.91,1.0,vertexColor.b));
    float melt = 1.0-smoothstep(0.66,1.0,t+0.12*field.b);
    float alpha = (field.r*0.77+field.g*0.48)*smoothstep(-0.02,0.03,age)*melt;
    alpha *= (1.0-smoothstep(0.90,1.0,r))*(1.0+tip+shock);
    if (alpha < 0.004) discard;
    fragColor = vec4(mix(vec3(0.39,0.74,0.94),vec3(0.94,1.0,1.0),
                         min(1.0,field.r*0.65+tip+shock)),min(0.90,alpha));
}
