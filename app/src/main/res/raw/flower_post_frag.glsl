// The bloom plus its own light spilling around it. Premultiplied alpha throughout.

in vec2 vUv;

uniform sampler2D uScene;
uniform sampler2D uGlowMap;
uniform vec4 uGlow;  // glow strength, softness

out vec4 fragColor;

void main() {
    vec4 scene = texture(uScene, vUv);
    vec4 glow = texture(uGlowMap, vUv);
    // A touch of the blurred image softens the bloom the way a lens does; the rest is added light.
    vec3 color = mix(scene.rgb, glow.rgb, uGlow.y * scene.a) + glow.rgb * uGlow.x;
    float alpha = clamp(scene.a + glow.a * uGlow.x * 0.55, 0.0, 1.0);
    // Whatever reaches the edge of the surface (a stray, a seed, the rising bud) fades out instead of being cut.
    vec2 e = abs(vUv - 0.5) * 2.0;
    float fade = smoothstep(1.0, 0.86, max(max(e.x, e.y), length(e) * 0.8));
    fragColor = vec4(min(color, vec3(1.0)), alpha) * fade;
}
