#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
layout(std140) uniform EggFlame {
    float Clock;
    float ImpactAge;
    float CenterX;
    float CenterY;
    float Scale;
    float Aspect;
    float Width;
    float Height;
    float SharpFlip;
    float Radius;
    float Seed;
};
layout(location=0) in vec2 texCoord0;
layout(location=1) in vec4 tint;
layout(location=0) out vec4 fragColor;

const float TAU = 6.28318530718;

float random1(float n) {
    float x = fract(n*.1031);
    x *= x+33.33;
    return fract(x*(x+x));
}

// Piecewise-linear displacement keeps forks angular; only the wave front moves.
float ridge(float x, float seed) {
    float i=floor(x)+seed;
    return mix(random1(i),random1(i+1.),fract(x))-.5;
}

float bell(float x) { return exp2(-x*x); }

void main() {
    vec2 uv=texCoord0;
    vec2 maskUV=vec2(uv.x,mix(uv.y,1.-uv.y,SharpFlip));
    float soft=texture(Sampler0,uv).r;
    float solid=texture(Sampler1,maskUV).a;
    if(tint.a<.004) discard;

    float scale=max(Scale,.0001);
    float px=1./(float(textureSize(Sampler1,0).y)*scale);
    vec2 p=(uv-vec2(CenterX,CenterY))*vec2(Aspect,1.)/scale;
    // Elliptical coordinates follow the proportions of the target.
    vec2 axes=vec2(max(.28,Width*.62),max(.48,Height*.52));
    vec2 q=p/axes;
    float r=length(q);
    // Sample toward the chest so each arc can clear the skin by a short, tapered tip.
    float support=smoothstep(.03,.38,soft+solid);
    float extension=0.;
    if (support<.999 && r<1.66 && r>.05) {
        float reach=clamp(Height*.085,.055,.18)*clamp(.8+.2*Radius,.85,1.22);
        vec2 stepUV=p/max(length(p),.001)*reach*scale/vec2(Aspect,1.);
        float nearMask=texture(Sampler0,uv-stepUV*.50).r;
        float farMask=texture(Sampler0,uv-stepUV).r;
        extension=(1.-support)*(.68*smoothstep(.05,.49,nearMask)+.32*smoothstep(.08,.52,farMask));
    }
    if(max(max(soft,solid),extension)<.004) discard;
    float angle=atan(q.y,q.x+.000001);
    float phase=Clock*1.12+Seed;
    float hit=1.-ImpactAge;
    float shock=bell((r-1.42*(1.-hit*hit))/.15)*smoothstep(0.,.26,hit);
    float aa=clamp(px/min(axes.x,axes.y),.002,.08);
    float lod=smoothstep(.005,.055,aa);

    // Independent pairs of electrodes rush along the projected silhouette.
    float spin=angle-Clock*2.7-.31*sin(phase*3.);
    float poles=pow(.5+.5*cos(spin*2.),5.);
    float wave=.5+.5*cos(phase*TAU-r*4.8+.55*sin(3.*angle));
    float charge=.19+.6*poles+.27*wave*wave+.55*shock;
    float coord=(q.y+.43*q.x)*13.;
    float jitter=ridge(coord+Clock*2.,Seed+19.)
                +.44*ridge(coord*3.1-Clock*5.,Seed+53.);
    float level=.40+.16*jitter*(1.-lod);
    float contour=bell((soft-level)/(.073+.073*lod));
    float corona=soft*(1.-solid);
    float ghost=bell((soft-.14-.08*jitter)/(.04+.04*lod))*(1.-solid);
    float outer=corona*(.54+charge)+ghost*poles*.39;
    float inner=solid*max(0.,1.-soft);

    // Eight independently timed channels. Change the path only in its dark interval.
    float sector=(angle/TAU+.5)*8.;
    float index=mod(floor(sector+.5),8.);
    float offset=fract(sector+.5)-.5;
    float cycle=phase*1.36+random1(index+Seed)*2.;
    float seed=Seed+index*71.+floor(cycle)*13.;
    float age=fract(cycle);
    float front=age*2.03;
    float envelope=smoothstep(0.,.09,age)*(1.-smoothstep(.66,1.,age));
    float packet=bell((r-front)/.33);
    float along=r*9.;
    float bend=.15*ridge(along,seed)+.067*ridge(along*2.4,seed+7.)
               +.024*ridge(along*6.,seed+27.);
    float lateral=sin(offset*TAU/8.)*r;
    float spine=lateral-bend*smoothstep(.0,.32,r);
    float forkAt=.24+.29*random1(seed+4.);
    float branch=spine-(r-forkAt)*(.38+.14*random1(seed+3.))*sign(random1(seed+23.)-.5)
                +.035*ridge(along*3.,seed+17.)*smoothstep(forkAt,forkAt+.14,r);
    float width=(.011+.007*packet)*(.8+.2*Radius)*(.72+.28*support)+.52*aa;
    float fork=smoothstep(forkAt,forkAt+.045,r)*(1.-smoothstep(forkAt+.22,forkAt+.46,r));
    float channel=bell(spine/width)+.54*fork*bell(branch/(width*.72));
    float field=bell(spine/(width*4.4))+.45*fork*bell(branch/(width*2.8));
    float gate=(1.-smoothstep(.34,.50,abs(offset)))*smoothstep(.055,.25,r)
             *(1.-smoothstep(1.26,1.66,r))*min(1.,support+extension);
    float stream=gate*(envelope*(.22+.94*packet)+shock*.88*envelope)*(1.-lod*.76);
    float arc=channel*stream;
    float spark=bell(spine/(width*1.7))*bell((r-front)/(.034+aa))*gate*envelope;
    float heart=bell(r/.095)*(.18+.43*pow(wave,6.)+hit*hit*.6);

    vec3 base=tint.rgb;
    vec3 ice=mix(base,vec3(1.),.66);
    float hot=contour*charge*1.04+arc*1.07+spark*1.15+heart*1.16;
    float glow=outer*1.28+.54*inner*charge+field*stream*.52+shock*solid*.32;
    float opacity=clamp(.17*hot+.09*glow,0.,.32);
    fragColor=vec4((base*glow+ice*hot)*tint.a,opacity*tint.a);
}
