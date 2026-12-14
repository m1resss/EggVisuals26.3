#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

float segment(vec2 q,vec2 a,vec2 b) {
    vec2 v=b-a;
    return length(q-a-v*clamp(dot(q-a,v)/dot(v,v),0.0,1.0));
}

float hash(vec2 p) {
    vec3 a=fract(p.xyx*vec3(.1031,.11369,.13787));
    a+=dot(a,a.yzx+19.19);
    return fract((a.x+a.y)*a.z);
}

float snowNoise(vec2 p) {
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.0-2.0*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
               mix(hash(i+vec2(0,1)),hash(i+1.),f.x),f.y);
}

void main() {
    vec3 tint=vertexColor.rgb;
    float alpha;
    if(texCoord.x < 0.0) {
        // All phases tile over 32 units, including the path's index wrap.
        float x=texCoord.x*0.19634954;
        float y=texCoord.y*2.0-1.0;
        float aa=clamp(0.55*fwidth(y),0.012,0.65);
        float gust=0.5+0.32*sin(x*11.)+0.18*cos(x*23.);
        float axis=.17*sin(x*21.)+.085*sin(x*43.);
        float d=abs(y-axis);
        float core=1.0-smoothstep(0.0,.084+aa,d);
        float veil=exp(-4.4*d*d);
        float filament=abs(y+.31*sin(x*17.)-.16*cos(x*31.));
        float wisp=1.0-smoothstep(0.,.047+aa,filament);
        // Herringbone ice needles break up into streaks between gusts.
        float tooth=texCoord.x*6.0+d*1.52;
        float thin=1.-smoothstep(.0,.11+aa,abs(fract(tooth)-.5));
        float needles=thin*(1.-smoothstep(.12,.79,d))*(1.-smoothstep(.12,.56,fwidth(tooth)));
        float glint=pow(max(0.,cos(37.*x)),14.)*exp(-19.*d*d);
        tint=mix(tint,vec3(.93,.99,1.),clamp(core*.66+needles*.32+glint,0.,1.));
        alpha=(veil*.29+core*.59+needles*.32+wisp*.32+glint*.52)
                *(.20+.80*gust)*(1.-smoothstep(.62,1.,abs(y)));
    } else {
        float kind=floor(texCoord.x*0.5);
        vec2 p=vec2(texCoord.x-kind*2.0,texCoord.y)*2.0-1.0;
        float r=length(p);
        if(kind>3.5) {
            float drift=snowNoise(p*2.9);
            float powder=snowNoise(p*7.+drift*2.);
            alpha=(1.-smoothstep(.05,1.,r))*smoothstep(.18,.79,.53*drift+.47*powder);
        } else if(kind>2.5) {
            vec2 q=abs(p);
            float star=min(q.x,q.y)*12.+max(q.x,q.y)*1.8;
            alpha=min(1.,exp(-r*r*22.)+exp(-star)*1.63);
            tint=mix(tint,vec3(1),.85);
        } else if(kind>1.5) {
            alpha=exp(-4.5*r*r);
        } else if(kind>0.5) {
            // Mirror each of six ice-crystal arms into a single sector.
            float a=abs(mod(atan(p.y,p.x+0.00001)+0.523599,1.047198)-0.523599);
            vec2 q=r*vec2(cos(a),sin(a));
            float d=segment(q,vec2(0),vec2(0.87,0));
            d=min(d,segment(q,vec2(0.48,0),vec2(0.69,0.21)));
            d=min(d,segment(q,vec2(0.24,0),vec2(0.38,0.14)));
            float aa=clamp(0.54*max(fwidth(p.x),fwidth(p.y)),0.012,0.21);
            alpha=1.0-smoothstep(0.042-aa,0.042+aa,d);
            tint=mix(tint,vec3(1),0.65*exp(-r*r*5.0));
        } else {
            alpha=1.0-smoothstep(0.22,0.92,r);
            tint=mix(tint,vec3(1),0.55);
        }
        alpha*=1.0-smoothstep(0.91,1.0,r);
    }
    fragColor=vec4(tint,min(1.,alpha)*vertexColor.a);
}
