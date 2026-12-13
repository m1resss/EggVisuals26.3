#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;

layout(std140) uniform MenuBgData {
    vec4 ResCell;
    vec4 OffsetGrid;
    vec4 GlyphParams;
    vec4 StyleParams;
    vec4 ExtraParams;
    vec4 EggFocus;
    vec4 TitleFocus;
    vec4 FocusStrength;
};

layout(location = 0) in vec2 screenUv;
layout(location = 1) in vec4 tintColor;

layout(location = 0) out vec4 fragColor;

float hash12(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float sampleGlyph(float index, vec2 local, vec2 coord, float soft) {
    float column = mod(index, OffsetGrid.z);
    float row = floor(index / OffsetGrid.z);
    vec2 atlasUv = vec2((column + local.x) / OffsetGrid.z, (row + 1.0 - local.y) / OffsetGrid.w);
    vec2 continuous = coord / OffsetGrid.zw;
    float sc = exp2(soft);
    return textureGrad(Sampler2, atlasUv, dFdx(continuous) * sc, dFdy(continuous) * sc).a;
}

vec4 glyphAt(vec2 px) {
    vec2 coord = (px - OffsetGrid.xy) / ResCell.zw;
    vec2 cell = floor(coord);
    vec2 local = coord - cell;
    vec2 uv = clamp(((cell + 0.5) * ResCell.zw + OffsetGrid.xy) / ResCell.xy, vec2(0.0), vec2(1.0));
    vec4 field = texture(Sampler0, uv);
    vec4 aux = texture(Sampler1, uv);
    float luma = dot(field.rgb, vec3(0.2126, 0.7152, 0.0722));
    float value = luma;
    float seedVal = StyleParams.y;
    float pick = hash12(cell + seedVal * 7.31);
    float level = hash12(cell * 1.73 + 4.1 + seedVal);
    float glyphTime = StyleParams.x;
    float tick = floor(glyphTime * 9.0 + level * 9.0);
    float wobble = (hash12(cell * 2.31 + tick * 17.7) - 0.5) * GlyphParams.w * 0.4 + (level - 0.5) * 0.1;
    float tone = clamp(pow(value, 0.75) + wobble, 0.0, 1.0);
    float count = GlyphParams.x;
    float index = floor(tone * (count - 1.0) + 0.5);
    float decode = max(aux.g, 1.0 - aux.r);
    if (decode > 0.02) {
        float frame = floor(glyphTime * 20.0);
        if (hash12(cell * 3.7 + frame * 5.3) < decode * 1.25) {
            index = 1.0 + floor(hash12(cell + frame * 1.37) * (count - 1.0));
        }
    }
    float present = step(pick, GlyphParams.y * mix(1.0, 0.3 + tone * 1.1, 0.55));
    float cutoff = smoothstep(0.03, 0.1, value);
    float focus = step(hash12(cell * 0.71 + 9.2 + seedVal), ExtraParams.z);
    float coverage = sampleGlyph(index, local, coord, focus * 1.2);
    float alpha = GlyphParams.z * present * cutoff * coverage * mix(1.0, 0.35 + 0.65 * level, 0.55) * (1.0 - focus * 0.5);
    vec3 light = field.rgb * 0.55 + vec3(0.03) * field.a;
    return vec4(light * alpha, 0.6 * field.a * alpha);
}

void main() {
    vec4 base = texture(Sampler0, screenUv) * StyleParams.w;
    vec4 glyph = glyphAt(gl_FragCoord.xy);
    vec4 halo = texture(Sampler3, screenUv) * StyleParams.z;

    float eggDist = length((screenUv - EggFocus.xy) / max(EggFocus.zw, vec2(0.01)));
    float eggDim = (1.0 - smoothstep(0.20, 1.45, eggDist)) * FocusStrength.x;

    glyph *= 1.0 - eggDim * 0.55;
    halo *= 1.0 - eggDim * 0.45;

    vec4 color = base + glyph + halo;

    float frame = ExtraParams.y;
    float grain = (hash12(gl_FragCoord.xy + frame * vec2(17.0, 59.0))
                 + hash12(gl_FragCoord.xy * 1.31 + frame * 7.0) - 1.0) * ExtraParams.x;
    float body = clamp(color.a, 0.0, 1.0);
    color.rgb += grain * (0.25 + body) * 0.5;
    color.a = clamp(color.a, 0.0, 1.0);
    color.rgb = clamp(color.rgb, 0.0, color.a);

    vec3 backdrop = vec3(0.020, 0.022, 0.036);
    vec3 finalRgb = color.rgb + backdrop * (1.0 - color.a);
    fragColor = vec4(finalRgb, ExtraParams.w * tintColor.a);
}
