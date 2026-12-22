in vec2 vLocal;
in vec2 vCell;
in vec4 vShade;

uniform vec4 uLook;   // glow, desaturate, brighten, alpha
uniform vec4 uTint;   // cool (thinking), warm (speaking), current strength, level -> glow

out vec4 fragColor;

vec3 cell(vec2 p) {
    ivec2 i = ivec2(floor(p));
    uint h = uint(i.x) * 73856093U ^ uint(i.y) * 19349663U;
    h ^= h >> 16;
    h *= 0x7feb352dU;
    h ^= h >> 15;
    h *= 0x846ca68bU;
    h ^= h >> 16;
    return vec3(float(h & 1023U), float((h >> 10) & 1023U), float((h >> 20) & 1023U)) / 1023.0;
}

// One layer of grains: xyz = normal of the grain under the pixel, w = its coverage.
vec4 grains(vec2 p, float density) {
    vec3 h = cell(p);
    vec2 centre = 0.5 + (h.xy - 0.5) * 0.45;
    float radius = 0.30 + 0.20 * h.z;
    vec2 d = (fract(p) - centre) / radius;
    float r2 = dot(d, d);
    float there = step(1.0 - density, fract(h.z * 7.13 + h.x));
    return vec4(d, sqrt(max(1.0 - r2, 0.0)), there * smoothstep(1.0, 0.55, r2));
}

void main() {
    // A solid crust in the middle of the clump, breaking up into stray grains at its ragged edge.
    float r2 = dot(vLocal, vLocal);
    float density = clamp(1.35 - r2 * 1.35, 0.0, 1.0);
    vec4 a = grains(vCell, density);
    vec4 b = grains(vCell * 1.37 + 19.7, density * 0.85);
    vec4 g = a.w >= b.w ? a : b;
    float crust = smoothstep(0.55, 0.15, r2 + (cell(vCell * 0.5).x - 0.5) * 0.5);
    g = vec4(mix(vec3(0.0, 0.0, 1.0), g.xyz, 0.75), max(g.w, crust * 0.92));
    if (g.w < 0.02) discard;

    vec3 key = normalize(vec3(-0.38, 0.52, 0.76));
    float diffuse = clamp(dot(normalize(g.xyz), key) * 0.5 + 0.5, 0.0, 1.0);
    float occlusion = vShade.x;
    vec3 white = mix(vec3(0.95, 0.86, 0.97), vec3(1.0, 0.985, 1.0), vShade.y);
    vec3 color = white * (0.62 + 0.46 * diffuse) * mix(0.50, 1.0, occlusion);
    color += vec3(0.30, 0.10, 0.34) * (1.0 - occlusion) * 0.30;
    color += vec3(0.20, 0.14, 0.22) * (vShade.z * uTint.w + vShade.w * 0.5);
    color = mix(color, color * vec3(0.80, 0.92, 1.0), uTint.x);
    color += (vec3(1.0) - color) * uLook.z * 0.3;
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(color, vec3(luma), uLook.y);
    float alpha = g.w * uLook.w;
    fragColor = vec4(clamp(color, 0.0, 1.0) * alpha, alpha);
}
