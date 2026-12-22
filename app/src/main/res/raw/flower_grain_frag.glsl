// Pollen grains: a handful of tiny lit spheres in each clump, soft at their edges, each with its own size and tone.

in vec2 vLocal;
in vec4 vShade;
flat in float vSeed;

uniform vec4 uLook;   // glow, desaturate, brighten, alpha
uniform vec4 uTint;   // cool (thinking), warm (speaking), current strength, level -> glow

out vec4 fragColor;

const int GRAINS = 7;

vec3 hash3(uint n) {
    n ^= n >> 16;
    n *= 0x7feb352dU;
    n ^= n >> 15;
    n *= 0x846ca68bU;
    n ^= n >> 16;
    return vec3(float(n & 1023U), float((n >> 10) & 1023U), float((n >> 20) & 1023U)) / 1023.0;
}

void main() {
    float cover = 0.0;
    vec3 normal = vec3(0.0, 0.0, 1.0);
    float tone = 0.5;
    uint seed = uint(vSeed) * 16U;
    // A grain smaller than a pixel melts into a soft speck instead of flickering.
    float pixel = fwidth(vLocal.y);
    for (int i = 0; i < GRAINS; i++) {
        vec3 h = hash3(seed + uint(i));
        // Packed towards the middle of the clump, a few strays further out.
        vec2 centre = (h.xy - 0.5) * vec2(1.7, 1.25) * (0.30 + 0.70 * h.z);
        float radius = 0.20 + 0.24 * fract(h.z * 7.31);
        vec2 d = (vLocal - centre) / radius;
        float r = length(d);
        float a = smoothstep(1.0, 1.0 - clamp(pixel / radius, 0.45, 1.0), r);
        if (a > cover) {
            cover = a;
            normal = vec3(d, sqrt(max(1.0 - r * r, 0.0)));
            tone = fract(h.x * 5.17 + h.y);
        }
    }
    if (cover < 0.01) discard;

    vec3 key = normalize(vec3(-0.38, 0.52, 0.76));
    float diffuse = clamp(dot(normalize(normal + vec3(0.0, 0.0, 0.25)), key) * 0.5 + 0.5, 0.0, 1.0);
    float occlusion = vShade.x;
    // Pale pink, never white: white specks on the magenta would read as noise.
    vec3 pink = mix(vec3(0.80, 0.54, 0.77), vec3(0.98, 0.79, 0.90), 0.30 * vShade.y + 0.70 * tone);
    vec3 color = pink * (0.60 + 0.52 * diffuse) * mix(0.62, 1.0, occlusion);
    color += vec3(0.30, 0.10, 0.34) * (1.0 - occlusion) * 0.30;
    color += vec3(0.20, 0.14, 0.22) * (vShade.z * uTint.w + vShade.w * 0.5);
    color = mix(color, color * vec3(0.80, 0.92, 1.0), uTint.x);
    color += (vec3(1.0) - color) * uLook.z * 0.3;
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(color, vec3(luma), uLook.y);
    float alpha = cover * uLook.w;
    fragColor = vec4(clamp(color, 0.0, 1.0) * alpha, alpha);
}
