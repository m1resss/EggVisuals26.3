#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location = 0) in vec4 surface;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

// Slice one 3D fracture field with all six faces, so seams match across edges.
float seams(vec3 p) {
    vec3 cell = floor(p);
    vec3 local = fract(p);
    vec2 nearest = vec2(10.0);
    for (int i = -1; i <= 1; ++i)
    for (int j = -1; j <= 1; ++j)
    for (int k = -1; k <= 1; ++k) {
        vec3 grid = vec3(i,j,k);
        vec3 h = fract((cell + grid) * vec3(0.1031, 0.1030, 0.0973));
        h += dot(h, h.yzx + 33.33);
        vec3 point = grid + 0.15 + 0.7 * fract((h.xxy + h.yxx) * h.zyx);
        vec3 delta = point - local;
        float d = dot(delta, delta);
        nearest = vec2(min(nearest.x,d), min(nearest.y,max(nearest.x,d)));
    }
    return sqrt(nearest.y) - sqrt(nearest.x);
}

void main() {
    vec3 p = surface.xyz;
    float dist = length(p);
    float front = vertexColor.a - dist;
    float aa = clamp(length(fwidth(p)), 0.001, 0.032);
    if (front < -0.085) discard;
    float reveal = smoothstep(-0.085, 0.04, front);
    float surge = exp(-abs(front) * 15.0);
    // Plane intersections form short rays around the impact.
    vec3 a = abs(p);
    float rays = min(min(abs(a.x-a.y)+a.z, abs(a.y-a.z)+a.x), abs(a.z-a.x)+a.y);
    rays = min(rays, min(min(a.x+a.y, a.y+a.z), a.z+a.x));
    float seam = min(seams(p * 4.7 + vec3(2.41,5.29,1.31)) * 0.12,
                     rays * 0.55 + max(0.0, dist-0.21)*0.27);
    float line = 1.0 - smoothstep(0.002, 0.004 + aa * 0.48, seam);
    float bloom = exp(-seam * 79.0) * surface.w;
    float flash = exp(-dist * 24.0) + surge * 0.72;
    vec3 rgb = mix(vertexColor.rgb, vec3(1.0), min(1.0, line * (0.34 + flash)));
    fragColor = vec4(rgb, reveal * min(1.0, line * 0.88 + bloom * (0.32 + flash) + flash * 0.08));
}
