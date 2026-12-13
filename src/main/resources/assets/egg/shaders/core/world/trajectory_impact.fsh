#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform CausticUniforms {
    vec4 uParams;      // x=tension (0..1), y=time, z=mode (0=ARCHERY, 1=POTION), w=brightness
    vec4 uAccentColor; // rgb=effect color, w=1.0
    vec4 uFade;        // x=alpha, y=openScale (0..1), z=0, w=0
};

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    float openScale = max(0.08, uFade.y);
    vec2 p = texCoord / openScale;
    float r = length(p);
    if (r > 1.0) discard;

    float ang = atan(p.y, p.x);
    float aa = max(fwidth(r), 0.008);

    float tension = clamp(uParams.x, 0.0, 1.0);
    float time = uParams.y;
    float mode = uParams.z;
    float brightness = uParams.w;
    float baseAlpha = uFade.x;

    vec3 accent = clamp(uAccentColor.rgb, vec3(0.05), vec3(1.0));
    vec3 coreWhite = mix(accent, vec3(1.0, 0.98, 0.90), 0.65);

    if (mode < 0.5) {
        // Mode 0: Archery Bullseye Reticle (Лук / Арбалет / Трезубец)
        float ringOuter = 1.0 - smoothstep(0.015, 0.032 + aa, abs(r - 0.84));
        float ringMid = 1.0 - smoothstep(0.014, 0.030 + aa, abs(r - 0.54));
        float ringInner = 1.0 - smoothstep(0.014, 0.028 + aa, abs(r - 0.24));
        float pin = 1.0 - smoothstep(0.06, 0.09 + aa, r);

        // 4 dynamic crosshair ticks converging inward as draw tension rises
        float tickR = mix(0.72, 0.34, tension);
        float crossAxis = min(abs(p.x), abs(p.y));
        float crossMask = 1.0 - smoothstep(0.018, 0.034 + aa, crossAxis);
        float crossSpan = (1.0 - smoothstep(0.11, 0.14 + aa, abs(r - tickR))) * crossMask;

        // Rotating 8-segment outer compass ticks
        float segWave = cos((ang - time * 1.15) * 8.0);
        float compassMask = smoothstep(0.55, 0.78, segWave);
        float compass = (1.0 - smoothstep(0.016, 0.032 + aa, abs(r - 0.88))) * compassMask;

        float halo = (exp(-abs(r - 0.54) * 16.0) * 0.25 + exp(-r * r * 14.0) * 0.35) * (0.7 + 0.3 * tension);
        float fill = (1.0 - smoothstep(0.82, 0.86, r)) * 0.10;

        float chargeFlash = tension > 0.92 ? (0.18 + 0.12 * sin(time * 12.0)) : 0.0;
        float sharp = max(max(pin, crossSpan), max(ringMid, max(ringInner, max(ringOuter * 0.68, compass))));
        float alpha = clamp(max(sharp, max(halo, fill)), 0.0, 1.0) * baseAlpha;
        if (alpha < 0.006) discard;

        vec3 rgb = accent * (0.85 * brightness) + coreWhite * clamp(pin * 0.90 + crossSpan * 0.55 + chargeFlash, 0.0, 1.0);
        fragColor = vec4(clamp(rgb, vec3(0.0), vec3(1.0)), alpha);
    } else {
        // Mode 1: Alchemical Potion Splash Seal (Зелья / Опыт)
        float wobble = 0.022 * sin(ang * 8.0 + time * 2.2);
        float rimDist = abs(r - (0.84 + wobble));
        float outerRim = 1.0 - smoothstep(0.018, 0.036 + aa, rimDist);
        float rimGlow = exp(-rimDist * 18.0) * 0.52;

        // Hexagonal alchemical inner seal rotating slowly
        float hAng = mod(ang + time * 0.55, 1.0471976) - 0.5235988;
        float hexR = cos(hAng) * r;
        float hexMask = 1.0 - smoothstep(0.014, 0.030 + aa, abs(hexR - 0.44));

        // Concentric outward liquid splash ripples
        float ripPhase = fract(r * 2.6 - time * 1.15);
        float ripple = (1.0 - smoothstep(0.08, 0.24, abs(ripPhase - 0.5))) * (1.0 - smoothstep(0.78, 0.92, r)) * 0.42;

        float pool = (1.0 - smoothstep(0.76, 0.86, r)) * (0.14 + 0.06 * sin(time * 3.5 - r * 8.0));
        float centerGlow = exp(-r * r * 6.5) * 0.42;

        float alpha = clamp(max(max(outerRim, rimGlow), max(hexMask * 0.85, max(ripple, max(pool, centerGlow)))), 0.0, 1.0) * baseAlpha;
        if (alpha < 0.006) discard;

        vec3 rgb = mix(accent * (0.82 * brightness), coreWhite, clamp(hexMask * 0.45 + outerRim * 0.35 + centerGlow * 0.40, 0.0, 1.0));
        fragColor = vec4(clamp(rgb, vec3(0.0), vec3(1.0)), alpha);
    }
}
