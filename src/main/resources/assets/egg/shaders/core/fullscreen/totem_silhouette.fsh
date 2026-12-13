#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(std140) uniform EggFlame {
    float Time;
    float Speed;
    float Rise;
    float Decay;
    float Sway;
    float CamShiftX;
    float CamShiftY;
    float TexColor;
    float SharpFlip;
    float ScanPhase;
    float ScanSpan;
};

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 tint;
layout(location = 0) out vec4 fragColor;

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float hash21(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

void main() {
    float progress = clamp(Speed, 0.0, 1.0);
    float glitchAmt = clamp(Rise, 0.0, 1.5);
    float glowAmt = clamp(Decay, 0.0, 1.5);

    vec2 uv = texCoord0;
    vec2 pixel = 1.0 / max(vec2(textureSize(Sampler0, 0)), vec2(1.0));

    // Glitch tear + chromatic split (ramps up as ghost dissolves, plus brief pop burst)
    float burst = exp(-progress * 10.0) * 0.65;
    float dissolveRamp = smoothstep(0.18, 0.95, progress);
    float glitchPower = glitchAmt * (burst + dissolveRamp * 1.15);

    float rowBand = floor(uv.y * 54.0);
    float timeBucket = floor(Time * 18.0);
    float rowRand = hash21(vec2(rowBand, timeBucket));
    float rowGate = step(0.76 - 0.24 * dissolveRamp, rowRand);
    float shift = (hash11(rowBand + timeBucket * 1.37) - 0.5) * pixel.x * (18.0 + 36.0 * dissolveRamp) * rowGate * glitchPower;

    vec2 sampleUv = clamp(uv + vec2(shift, 0.0), pixel * 0.5, 1.0 - pixel * 0.5);
    float chromaOffset = pixel.x * (2.5 + 8.0 * glitchPower);

    vec4 center = texture(Sampler0, sampleUv);
    float redCh = texture(Sampler0, clamp(sampleUv + vec2(chromaOffset, 0.0), pixel * 0.5, 1.0 - pixel * 0.5)).r;
    float blueCh = texture(Sampler0, clamp(sampleUv - vec2(chromaOffset, 0.0), pixel * 0.5, 1.0 - pixel * 0.5)).b;
    float alphaR = texture(Sampler0, clamp(sampleUv + vec2(chromaOffset, 0.0), pixel * 0.5, 1.0 - pixel * 0.5)).a;
    float alphaB = texture(Sampler0, clamp(sampleUv - vec2(chromaOffset, 0.0), pixel * 0.5, 1.0 - pixel * 0.5)).a;

    // Outer halo + rim detection around silhouette edges
    float haloNear = max(
        max(texture(Sampler0, sampleUv + vec2(pixel.x * 2.0, 0.0)).a,
            texture(Sampler0, sampleUv - vec2(pixel.x * 2.0, 0.0)).a),
        max(texture(Sampler0, sampleUv + vec2(0.0, pixel.y * 2.0)).a,
            texture(Sampler0, sampleUv - vec2(0.0, pixel.y * 2.0)).a)
    );
    float haloFar = max(
        max(texture(Sampler0, sampleUv + vec2(pixel.x * 4.5, pixel.y * 2.5)).a,
            texture(Sampler0, sampleUv - vec2(pixel.x * 4.5, pixel.y * 2.5)).a),
        max(texture(Sampler0, sampleUv + vec2(-pixel.x * 4.5, pixel.y * 2.5)).a,
            texture(Sampler0, sampleUv + vec2(pixel.x * 4.5, -pixel.y * 2.5)).a)
    );
    float innerMin = min(
        min(texture(Sampler0, sampleUv + vec2(pixel.x * 1.5, 0.0)).a,
            texture(Sampler0, sampleUv - vec2(pixel.x * 1.5, 0.0)).a),
        min(texture(Sampler0, sampleUv + vec2(0.0, pixel.y * 1.5)).a,
            texture(Sampler0, sampleUv - vec2(0.0, pixel.y * 1.5)).a)
    );

    float rim = max(0.0, center.a - innerMin);
    float outerBloom = max(0.0, max(haloNear * 0.85, haloFar * 0.45) - center.a) * glowAmt;

    float baseAlpha = max(center.a, max(alphaR, alphaB) * 0.42 * min(glitchPower, 1.0));
    if (baseAlpha <= 0.002 && outerBloom <= 0.002) {
        discard;
    }

    // Smooth holographic pixel-cell dissolve
    float cellNoise = hash21(floor(gl_FragCoord.xy / 3.0));
    float verticalBias = clamp(uv.y * 0.28, 0.0, 0.28);
    float threshold = smoothstep(0.30, 0.99, progress) * 1.18 - verticalBias;
    float dissolveMask = mix(1.0, smoothstep(threshold - 0.14, threshold + 0.04, cellNoise), step(0.01, glitchAmt + glowAmt));

    float burnEdge = glitchAmt > 0.01
        ? smoothstep(threshold - 0.14, threshold - 0.02, cellNoise) * (1.0 - smoothstep(threshold - 0.02, threshold + 0.08, cellNoise))
        : 0.0;

    vec3 rgbSource = mix(center.rgb, vec3(redCh, center.g, blueCh), clamp(glitchPower * 0.85, 0.0, 1.0));
    float luma = clamp(dot(rgbSource, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
    vec3 ghostBody = mix(rgbSource * 0.85, tint.rgb * (0.32 + 0.78 * sqrt(luma)), 0.68);

    // Subtle hologram scanlines
    float scanline = 0.88 + 0.12 * sin(gl_FragCoord.y * 0.85 - Time * 8.0);
    ghostBody *= scanline;

    vec3 glowColor = mix(tint.rgb, vec3(1.0), 0.45);
    vec3 finalRgb = ghostBody
        + glowColor * (rim * (0.55 + 0.85 * glowAmt))
        + vec3(0.95, 1.0, 1.0) * (burnEdge * 0.85 * glitchAmt);
    finalRgb = mix(glowColor, finalRgb, clamp(center.a * 4.0, 0.0, 1.0));

    float finalAlpha = (baseAlpha * dissolveMask + outerBloom * 0.55 * (1.0 - smoothstep(0.42, 1.0, progress))) * tint.a;
    if (finalAlpha <= 0.003) {
        discard;
    }
    fragColor = vec4(clamp(finalRgb, 0.0, 1.0), clamp(finalAlpha, 0.0, 1.0));
}
