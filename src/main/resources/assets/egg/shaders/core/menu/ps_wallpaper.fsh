#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform PsWallpaperUniforms {
    vec4 Params; // x: time, y: mode (0=Dusk, 1=Orbit, 2=Gold), z: alpha, w: aspect (w/h)
    vec4 Mouse;  // x: normMouseX (-1..1), y: normMouseY (-1..1), z: isGl (1.0), w: unused
    vec4 Accent; // rgb: custom tint color for "Сияние" (mode 2)
};

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 tint;
layout(location = 0) out vec4 fragColor;

float hash21(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

vec3 orbit(vec2 uv, float aspect, float t, vec2 mouse) {
    vec2 p = (uv-vec2(.91,-.28))*vec2(aspect,1.) + .014*mouse;
    float angle = atan(p.y,p.x);
    float d = length(p)-.92-.012*sin(.19*t);
    float sun = exp(-abs(angle-2.04-.14*sin(.18*t))*4.);
    vec3 blue = vec3(.19,.52,1.);
    vec3 c = vec3(.009,.018,.048) + blue*(.06+.34*sun)*exp(-abs(d)*6.);
    if (d<0.) c *= .24;
    c += blue*(.12+.65*sun)*exp(-abs(d)*53.);
    c += vec3(.69,.87,1.)*(.25+sun)*exp(-abs(d)*400.);
    c += vec3(.41,.72,1.)*sun*sun*exp(-abs(d)*15.);
    vec2 g = (p+vec2(.002*t,0))*19.;
    float seed = hash21(floor(g));
    float star = length(fract(g)-.18-.64*vec2(seed,hash21(floor(g)+4.)));
    c += smoothstep(0.,.04,d)*smoothstep(.72,1.,seed)*exp(-star*58.)*(.6+.3*sin(1.2*t+seed*80.));
    return c;
}

vec3 gold(vec2 uv,float aspect,float t,vec2 mouse,vec3 accent) {
    vec2 p = (uv-vec2(.72,.5))*vec2(aspect,1.)+.013*mouse;
    float beam = p.x-.54*p.y+.055*sin(.18*t);
    float light = exp(-abs(beam)*2.9)*(.5+uv.y);
    vec3 deep = accent * accent;
    vec3 baseCol = mix(vec3(.024,.024,.036), accent * .05, .36);
    vec3 beamCol = mix(accent * .27, deep * .30, .72);
    vec3 rayCol = mix(accent, deep, .42) * .175;
    vec3 c = baseCol + beamCol * light;
    for(int i=0;i<5;i++){
        float k=float(i);
        float ray=beam+.18*sin(2.4*k+.21*t)+p.y*(k-2.)*.065;
        c+=rayCol*exp(-abs(ray)*(10.+k*8.))*uv.y;
    }
    for(int i=0;i<3;i++){
        float k=float(i);
        vec2 g = (p-vec2(.006*t,.011*t+.004*k*t)+mouse*.009*k)*(19.-k*6.);
        vec2 id=floor(g);
        float seed=hash21(id);
        float r=length(fract(g)-.21-.58*vec2(hash21(id+1.),hash21(id+9.)));
        float dust=exp(-r*(83.-k*30.))+.16*exp(-r*13.);
        c+=accent*dust*smoothstep(.53,1.,seed)*(.45+light)*(.72+.28*sin(seed*34.+t));
    }
    return c;
}

// Silk folds are evaluated in screen-height units to keep their edges consistent.
vec3 dusk(vec2 uv, float aspect, float t, vec2 mouse) {
    vec2 p = (uv - vec2(.74, .48)) * vec2(aspect, 1.) + mouse * vec2(.012, -.008);
    float x = p.x;
    float phase = .21*t;
    vec3 col = vec3(.022, .025, .053);
    vec2 halo = p * vec2(1.38, 2.45);
    col += vec3(.115, .085, .255) * exp(-dot(halo,halo));
    col += vec3(.033,.050,.102) * exp(-6.*abs(p.y-.34+.18*x));
    float mask = smoothstep(.18,.73,uv.x);
    float aa = max(fwidth(p.y), .00025);
    for (int i=0; i<4; i++) {
        float k = float(i);
        float bend = .58*sin(phase + k*.8);
        float curve = .21*sin(3.35*x + .45*k + bend) - .072*cos(6.7*x-.74*k+phase*.6)
                    + .19*x + .08 - k*.056;
        float width = .055 + .16 * (.5+.5*cos(4.5*x + k*1.35 - phase));
        float d = (p.y-curve) * (i==1 ? -1. : 1.);
        float v = d/width;
        float sheen = .52+.48*cos(5.2*x-.81*k+phase);
        float body = exp(-abs(v)*2.1)*smoothstep(-2.*aa,3.*aa,d);
        float thread = .5+.5*cos(140.*v+3.*sin(4.*v+x*3.));
        thread = mix(thread,.5,smoothstep(.011,.043,aa/width));
        float edge = exp(-abs(d)/(.001+aa)) * .0014/(.001+aa);
        float bloom = exp(-abs(d)*46.);
        vec3 hue = mix(vec3(.25,.42,1.),vec3(.76,.38,1.),.5+.5*sin(k*2.+3.*x-phase));
        vec3 silk = hue*(body*(.34+.055*thread)+bloom*.115)
                  + mix(hue,vec3(.91,.93,1.),.64)*edge*.78;
        col = col*(1.-body*.32*mask) + silk*mask*(.3+.7*sheen);
    }
    vec2 grid = (p + vec2(t*.0015,-t*.002)+mouse*.004)*13.;
    vec2 id = floor(grid);
    float seed = hash21(id);
    vec2 offset = fract(grid)-.16-.68*vec2(hash21(id+3.1),hash21(id+8.7));
    float r = length(offset);
    float radius = max(.009+.011*seed,aa*7.);
    float spark = 1.-smoothstep(.0,radius*1.65,r);
    col += vec3(.72,.79,1.) * (spark+.11*exp(-r*22.)) * smoothstep(.53,1.,seed)
         * (.61+.32*sin(phase*4.+seed*92.));
    col += (hash21(floor(gl_FragCoord.xy))-.5)/255.;
    return col;
}

void main() {
    float t = Params.x;
    int mode = int(floor(Params.y + 0.5));
    float alpha = clamp(Params.z, 0.0, 1.0);
    float aspect = max(Params.w, 0.5);
    float isGl = clamp(Mouse.z, 0.0, 1.0);
    vec2 uv = vec2(texCoord0.x, mix(1.0 - texCoord0.y, texCoord0.y, isGl));
    vec2 parallax = Mouse.xy;

    vec3 col;
    if (mode == 1) col = orbit(uv,aspect,t,parallax);
    else if (mode == 2) col = gold(uv,aspect,t,parallax,clamp(Accent.rgb,0.0,1.0));
    else col = dusk(uv,aspect,t,parallax);
    fragColor = vec4(clamp(col, 0.0, 1.0), alpha * tint.a);
}
