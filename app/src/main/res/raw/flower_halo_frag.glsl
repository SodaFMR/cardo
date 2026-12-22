in vec2 vDisc;

uniform vec4 uLook;   // glow, desaturate, brighten, alpha
uniform vec4 uTint;   // cool (thinking), warm (speaking), current strength, level -> glow
uniform vec4 uHalo;   // halo strength, bloom, level, -

out vec4 fragColor;

void main() {
    float r = length(vDisc);
    float a = atan(vDisc.y, vDisc.x);
    float open = clamp(uHalo.y, 0.0, 1.0);
    // Ragged edge, so the dark heart never reads as a drawn circle.
    float ragged = 0.5 + 0.5 * sin(a * 31.0 + 2.5 * sin(a * 7.0)) * sin(a * 13.0 + 1.3);
    float edge = mix(0.12, 0.92, open) + 0.10 * ragged * open;
    float heart = smoothstep(edge, edge - 0.34, r);
    // Lit from inside at the core, deep purple shade further out.
    vec3 deep = mix(vec3(0.20, 0.015, 0.25), vec3(0.36, 0.05, 0.42), smoothstep(0.9, 0.35, r));
    deep = mix(deep, vec3(0.90, 0.56, 0.90), exp(-r * r * 14.0) * (0.55 + 0.35 * uLook.x) * open);

    float glow = uHalo.x * (0.55 + 0.45 * uLook.x + 0.6 * uHalo.z);
    float reach = mix(0.30, 1.0, open) * (1.0 + 0.12 * uHalo.z);
    float halo = exp(-r * r / (0.95 * reach * reach)) * glow;
    vec3 haloColor = mix(vec3(0.62, 0.20, 0.80), vec3(0.40, 0.36, 0.95), uTint.x * 0.6);
    haloColor = mix(haloColor, vec3(0.86, 0.30, 0.72), uTint.y * 0.5);

    vec4 color = vec4(haloColor * halo * 0.42, halo * 0.30);
    color = color * (1.0 - heart) + vec4(deep * heart, heart);
    float luma = dot(color.rgb, vec3(0.299, 0.587, 0.114));
    color.rgb = mix(color.rgb, vec3(luma), uLook.y);
    fragColor = color * uLook.w;
}
